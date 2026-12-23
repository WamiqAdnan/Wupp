use std::collections::HashMap;
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::{Arc, Mutex, RwLock};
use std::time::{Duration, Instant};

use async_channel::{Receiver, Sender};
use whatsapp_rust::voip::{
    AudioSink, AudioSource, CallEvent, CallHandle, KeyframeUrgency, TimedVideoFrame, VideoFrame,
    VideoSink, VideoSource, VideoState, VideoUpgradeToken,
};
use whatsapp_rust::wacore::types::call::{CallAction, ElsewhereOutcome, IncomingCall, MissedCall, CallEndedElsewhere};
use whatsapp_rust::wacore::voip_control::signaling::CallPhase as SdkCallPhase;
use whatsapp_rust::wacore_binary::JidExt;

use crate::jid_helpers::{canonical_jid_str, parse_jid_flexible};
use crate::runtime::{now_secs, BridgeRuntime};

#[allow(dead_code)]
pub const VOIP_SAMPLE_RATE: usize = 16_000;
#[allow(dead_code)]
pub const VOIP_FRAME_SAMPLES: usize = 960; // 60 ms @ 16 kHz mono

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
enum EnableVideoAction {
    AcceptPeerUpgrade,
    AlreadySending,
    ReRequestUpgrade,
    Resume,
    StartUpgrade,
}

/// Maps `(has_upgrade_token, handle.video_states())` onto the exact `whatsapp-rust` video
/// transition method required by `CallRegistry`. Note `video_states()` returns `Some((Disabled, Disabled))`
/// on active audio-only calls (it is only `None` after the call ends), so inspecting the tuple is essential.
fn resolve_enable_video_action(
    has_upgrade_token: bool,
    states: Option<(VideoState, VideoState)>,
) -> EnableVideoAction {
    if has_upgrade_token {
        return EnableVideoAction::AcceptPeerUpgrade;
    }
    match states {
        Some((VideoState::Enabled, _)) => EnableVideoAction::AlreadySending,
        Some((self_state, _)) if self_state.is_upgrade_request() => {
            EnableVideoAction::ReRequestUpgrade
        }
        Some((self_state, peer_state))
            if self_state == VideoState::Stopped
                || (self_state.is_inactive_for_call_mode()
                    && !peer_state.is_inactive_for_call_mode()) =>
        {
            EnableVideoAction::Resume
        }
        _ => EnableVideoAction::StartUpgrade,
    }
}

/// Computes a strictly monotonic 90 kHz RTP video timestamp for a call so camera flips or
/// camera off/on cycles can never send a backwards timestamp that `VideoRtpSequencer::set_timestamp`
/// would silently drop.
fn next_monotonic_video_ts_90k(last_ts: Option<u32>, elapsed_90k: u32) -> u32 {
    match last_ts {
        None => elapsed_90k,
        Some(prev) => {
            let delta = elapsed_90k.wrapping_sub(prev);
            if delta > 0 && delta < 0x8000_0000 {
                elapsed_90k
            } else {
                prev.wrapping_add(90) // +1 ms strictly forward fallback
            }
        }
    }
}

struct NativeAudioSource {
    rx: Receiver<Vec<i16>>,
}

impl AudioSource for NativeAudioSource {
    fn frames(&self) -> Receiver<Vec<i16>> {
        self.rx.clone()
    }
}

/// Most 20 ms playout slices left waiting for the app before the oldest are dropped (#715).
const PLAYOUT_BACKLOG_MAX_FRAMES: usize = 8;

struct NativeAudioSink {
    tx: Sender<Vec<i16>>,
}

impl AudioSink for NativeAudioSink {
    fn playout(&self) -> Sender<Vec<i16>> {
        self.tx.clone()
    }
}

struct NativeVideoSource {
    legacy_rx: Receiver<Vec<u8>>,
    timed_rx: Receiver<TimedVideoFrame>,
}

impl VideoSource for NativeVideoSource {
    fn frames(&self) -> Receiver<Vec<u8>> {
        self.legacy_rx.clone()
    }

    fn timed_frames(&self) -> Option<Receiver<TimedVideoFrame>> {
        Some(self.timed_rx.clone())
    }

    fn rtp_timestamp_stride(&self) -> u32 {
        3000 // 30 fps @ 90 kHz default fallback
    }
}

struct NativeVideoSink {
    tx: Sender<VideoFrame>,
}

impl VideoSink for NativeVideoSink {
    fn playout(&self) -> Sender<VideoFrame> {
        self.tx.clone()
    }
}

#[derive(Clone)]
struct PendingIncomingOffer {
    offer: Arc<IncomingCall>,
    peer_jid: String,
    is_video: bool,
    is_group: bool,
    received_at: Instant,
}

struct ActiveCall {
    call_id: String,
    peer_jid: String,
    is_outgoing: bool,
    is_video: AtomicBool,
    is_group: AtomicBool,
    ended: AtomicBool,
    ringing_emitted: AtomicBool,
    accepted_emitted: AtomicBool,
    connected_emitted: AtomicBool,
    handle: Arc<CallHandle>,
    audio_capture_tx: Sender<Vec<i16>>,
    audio_playout_rx: Receiver<Vec<i16>>,
    video_capture_tx: RwLock<Option<Sender<TimedVideoFrame>>>,
    video_playout_rx: RwLock<Option<Receiver<VideoFrame>>>,
    video_op_lock: tokio::sync::Mutex<()>,
    video_clock_start: Instant,
    last_video_ts_90k: Mutex<Option<u32>>,
    upgrade_token: Mutex<Option<VideoUpgradeToken>>,
    /// Our camera's send rate, set from the peer's reports (see `video_rate`).
    video_rate: Arc<crate::video_rate::RateShare>,
}

impl ActiveCall {
    fn emit_ringing_once(&self, runtime: &BridgeRuntime) {
        if !self.is_outgoing
            || self.ended.load(Ordering::Relaxed)
            || self.accepted_emitted.load(Ordering::Relaxed)
            || self.connected_emitted.load(Ordering::Relaxed)
        {
            return;
        }
        if self
            .ringing_emitted
            .compare_exchange(false, true, Ordering::SeqCst, Ordering::Relaxed)
            .is_ok()
        {
            runtime.emit_json(
                "CALL_STATE_UPDATE",
                serde_json::json!({
                    "callId": self.call_id,
                    "peerJid": self.peer_jid,
                    "state": "ringing",
                }),
            );
        }
    }

    fn emit_accepted_once(&self, runtime: &BridgeRuntime) {
        if self.ended.load(Ordering::Relaxed) || self.connected_emitted.load(Ordering::Relaxed) {
            return;
        }
        if self
            .accepted_emitted
            .compare_exchange(false, true, Ordering::SeqCst, Ordering::Relaxed)
            .is_ok()
        {
            runtime.emit_json(
                "CALL_STATE_UPDATE",
                serde_json::json!({
                    "callId": self.call_id,
                    "peerJid": self.peer_jid,
                    "state": "accepted",
                }),
            );
        }
    }

    fn emit_connected_once(&self, runtime: &BridgeRuntime) {
        if self.ended.load(Ordering::Relaxed) {
            return;
        }
        if self
            .connected_emitted
            .compare_exchange(false, true, Ordering::SeqCst, Ordering::Relaxed)
            .is_ok()
        {
            runtime.emit_json(
                "CALL_STATE_UPDATE",
                serde_json::json!({
                    "callId": self.call_id,
                    "peerJid": self.peer_jid,
                    "state": "connected",
                    "isVideo": self.is_video.load(Ordering::Relaxed),
                    "isGroup": self.is_group.load(Ordering::Relaxed),
                }),
            );
        }
    }
}

fn resolve_call_handle_snapshot_signals(
    is_outgoing: bool,
    phase: Option<SdkCallPhase>,
    media_connected: bool,
    audio_frames_decoded: u32,
    foreign_frames_decoded: u32,
) -> (bool, bool, bool) {
    let has_decoded_peer_audio = audio_frames_decoded > 0 || foreign_frames_decoded > 0;
    let emit_connected = media_connected
        || phase == Some(SdkCallPhase::Active)
        || has_decoded_peer_audio;
    let emit_accepted = !emit_connected && is_outgoing && phase == Some(SdkCallPhase::Connecting);
    let emit_ringing =
        !emit_connected && !emit_accepted && is_outgoing && phase == Some(SdkCallPhase::Ringing);
    (emit_ringing, emit_accepted, emit_connected)
}

pub struct VoipRegistry {
    pending_offers: Mutex<HashMap<String, PendingIncomingOffer>>,
    active_calls: Mutex<HashMap<String, Arc<ActiveCall>>>,
}

impl VoipRegistry {
    pub fn new() -> Self {
        Self {
            pending_offers: Mutex::new(HashMap::new()),
            active_calls: Mutex::new(HashMap::new()),
        }
    }

    pub fn clear_all(&self) {
        self.pending_offers
            .lock()
            .unwrap_or_else(|e| e.into_inner())
            .clear();
        self.active_calls
            .lock()
            .unwrap_or_else(|e| e.into_inner())
            .clear();
    }

    pub fn on_incoming_call_event(&self, call: &IncomingCall, runtime: &BridgeRuntime) {
        let from_jid = canonical_jid_str(&call.from.to_string());
        match &call.action {
            CallAction::Offer {
                call_id,
                call_creator,
                caller_pn,
                is_video,
                group_jid,
                ..
            } => {
                let effective_from = caller_pn
                    .as_ref()
                    .map(|j| canonical_jid_str(&j.to_string()))
                    .filter(|s| !s.is_empty())
                    .unwrap_or_else(|| from_jid.clone());
                let is_group = group_jid.is_some();
                let target_chat = group_jid
                    .as_ref()
                    .map(|g| canonical_jid_str(&g.to_string()))
                    .unwrap_or_else(|| effective_from.clone());

                {
                    let mut guard = self.pending_offers.lock().unwrap_or_else(|e| e.into_inner());
                    let now = Instant::now();
                    if guard.len() >= 16 {
                        guard.retain(|_, v| now.duration_since(v.received_at) < Duration::from_secs(300));
                    }
                    guard.insert(
                        call_id.clone(),
                        PendingIncomingOffer {
                            offer: Arc::new(call.clone()),
                            peer_jid: target_chat.clone(),
                            is_video: *is_video,
                            is_group,
                            received_at: now,
                        },
                    );
                }

                let ts_secs = call
                    .timestamp
                    .map(|t| t.as_millis() / 1000)
                    .unwrap_or_else(now_secs);

                runtime.emit_json(
                    "CALL_INCOMING",
                    serde_json::json!({
                        "callId": call_id,
                        "fromJid": effective_from,
                        "callerJid": effective_from,
                        "callerAltJid": from_jid,
                        "chatJid": target_chat,
                        "callCreator": canonical_jid_str(&call_creator.to_string()),
                        "timestamp": ts_secs,
                        "isVideo": is_video,
                        "isGroup": is_group,
                        "isNotice": false,
                    }),
                );
            }
            CallAction::OfferNotice {
                call_id,
                call_creator,
                is_video,
                is_group,
            } => {
                runtime.emit_json(
                    "CALL_INCOMING",
                    serde_json::json!({
                        "callId": call_id,
                        "fromJid": from_jid,
                        "callerJid": from_jid,
                        "callerAltJid": "",
                        "chatJid": from_jid,
                        "callCreator": canonical_jid_str(&call_creator.to_string()),
                        "timestamp": now_secs(),
                        "isVideo": is_video,
                        "isGroup": is_group,
                        "isNotice": true,
                    }),
                );
            }
            CallAction::Terminate { call_id, reason, .. } => {
                self.pending_offers
                    .lock()
                    .unwrap_or_else(|e| e.into_inner())
                    .remove(call_id);
                let r = reason.clone().unwrap_or_else(|| "terminated".to_string());
                if r == "accepted_elsewhere" {
                    runtime.emit_json(
                        "CALL_ACCEPTED_ELSEWHERE",
                        serde_json::json!({
                            "fromJid": from_jid,
                            "callId": call_id,
                            "reason": r,
                        }),
                    );
                } else {
                    runtime.emit_json(
                        "CALL_TERMINATED",
                        serde_json::json!({
                            "fromJid": from_jid,
                            "callId": call_id,
                            "reason": r,
                        }),
                    );
                }
            }
            CallAction::Reject { call_id, reason, .. } => {
                self.pending_offers
                    .lock()
                    .unwrap_or_else(|e| e.into_inner())
                    .remove(call_id);
                runtime.emit_json(
                    "CALL_TERMINATED",
                    serde_json::json!({
                        "fromJid": from_jid,
                        "callId": call_id,
                        "reason": reason.clone().unwrap_or_else(|| "rejected".to_string()),
                    }),
                );
            }
            CallAction::Accept { call_id, .. } => {
                if let Some(call) = self.get_active_call(call_id) {
                    call.emit_accepted_once(runtime);
                } else {
                    runtime.emit_json(
                        "CALL_STATE_UPDATE",
                        serde_json::json!({
                            "callId": call_id,
                            "peerJid": from_jid,
                            "state": "accepted",
                        }),
                    );
                }
            }
            CallAction::PreAccept { call_id, .. } => {
                if let Some(call) = self.get_active_call(call_id) {
                    call.emit_ringing_once(runtime);
                } else {
                    runtime.emit_json(
                        "CALL_STATE_UPDATE",
                        serde_json::json!({
                            "callId": call_id,
                            "peerJid": from_jid,
                            "state": "ringing",
                        }),
                    );
                }
            }
            _ => {}
        }
    }

    pub fn on_missed_call(&self, missed: &MissedCall, runtime: &BridgeRuntime) {
        self.pending_offers
            .lock()
            .unwrap_or_else(|e| e.into_inner())
            .remove(&missed.call_id);
        runtime.emit_json(
            "CALL_TERMINATED",
            serde_json::json!({
                "fromJid": canonical_jid_str(&missed.from.to_string()),
                "callId": missed.call_id,
                "reason": "missed",
            }),
        );
    }

    pub fn on_call_ended_elsewhere(&self, ev: &CallEndedElsewhere, runtime: &BridgeRuntime) {
        self.pending_offers
            .lock()
            .unwrap_or_else(|e| e.into_inner())
            .remove(&ev.call_id);
        let from_s = canonical_jid_str(&ev.from.to_string());
        match ev.outcome {
            ElsewhereOutcome::Accepted => {
                runtime.emit_json(
                    "CALL_ACCEPTED_ELSEWHERE",
                    serde_json::json!({
                        "fromJid": from_s,
                        "callId": ev.call_id,
                        "reason": "accepted_elsewhere",
                    }),
                );
            }
            ElsewhereOutcome::Rejected => {
                runtime.emit_json(
                    "CALL_TERMINATED",
                    serde_json::json!({
                        "fromJid": from_s,
                        "callId": ev.call_id,
                        "reason": "rejected_elsewhere",
                    }),
                );
            }
            _ => {
                runtime.emit_json(
                    "CALL_TERMINATED",
                    serde_json::json!({
                        "fromJid": from_s,
                        "callId": ev.call_id,
                        "reason": "ended_elsewhere",
                    }),
                );
            }
        }
    }

    pub async fn start_outgoing_call(
        &self,
        runtime: &Arc<BridgeRuntime>,
        peer_jid_str: &str,
        is_video: bool,
        is_group: bool,
    ) -> Result<String, String> {
        let client = runtime
            .client_arc()
            .ok_or_else(|| "client not initialized".to_string())?;
        let target = parse_jid_flexible(peer_jid_str)?;

        // The engine needs the callee's LID to derive call keys, and only asks the server once
        // ("no known LID for the PN callee; cannot derive media keys"). Hand it the LID we already
        // know from history, contacts or earlier chats, so calls to a phone number go through.
        if !is_group && !target.is_group() && peer_jid_str.ends_with("@s.whatsapp.net") {
            let (pn, lid) = crate::contacts_groups::resolve_dm_chat_pair_local(runtime, peer_jid_str, &[]).await;
            if let (Some(pn_user), Some(lid_user)) = (
                pn.strip_suffix("@s.whatsapp.net"),
                lid.strip_suffix("@lid"),
            ) {
                if !pn_user.is_empty() && !lid_user.is_empty() {
                    if let Err(e) = client
                        .add_lid_pn_mapping(
                            lid_user,
                            pn_user,
                            whatsapp_rust::wacore::types::lid_pn::LearningSource::Other,
                        )
                        .await
                    {
                        log::warn!("call: couldn't teach the engine the callee's LID: {e:?}");
                    }
                }
            }
        }

        let (cap_tx, cap_rx) = async_channel::bounded::<Vec<i16>>(8);
        let (play_tx, play_rx) = async_channel::bounded::<Vec<i16>>(16);
        let audio_src = NativeAudioSource { rx: cap_rx };
        let audio_sink = NativeAudioSink { tx: play_tx };

        let (vtx_opt, vrx_opt, vsrc_opt, vsink_opt) = if is_video {
            let (vtx, vrx, vsrc, vsink) = new_video_channels();
            (Some(vtx), Some(vrx), Some(vsrc), Some(vsink))
        } else {
            (None, None, None, None)
        };

        let voip = client.voip();
        let handle = if is_group || target.is_group() {
            let mut builder = voip
                .group_call_by_id(&target)
                .audio(audio_src, audio_sink);
            if let (Some(vsrc), Some(vsink)) = (vsrc_opt, vsink_opt) {
                builder = builder.video(vsrc, vsink);
            }
            builder
                .start()
                .await
                .map_err(|e| format!("group call start failed: {e}"))?
        } else {
            let mut builder = voip.call(&target).audio(audio_src, audio_sink);
            if let (Some(vsrc), Some(vsink)) = (vsrc_opt, vsink_opt) {
                builder = builder.video(vsrc, vsink);
            }
            builder
                .start()
                .await
                .map_err(|e| format!("call start failed: {e}"))?
        };

        let call_id = handle.call_id().to_string();
        let entry = Arc::new(ActiveCall {
            call_id: call_id.clone(),
            peer_jid: canonical_jid_str(&target.to_string()),
            is_outgoing: true,
            is_video: AtomicBool::new(is_video),
            is_group: AtomicBool::new(is_group || target.is_group()),
            ended: AtomicBool::new(false),
            ringing_emitted: AtomicBool::new(false),
            accepted_emitted: AtomicBool::new(false),
            connected_emitted: AtomicBool::new(false),
            handle: Arc::new(handle),
            audio_capture_tx: cap_tx,
            audio_playout_rx: play_rx,
            video_capture_tx: RwLock::new(vtx_opt),
            video_playout_rx: RwLock::new(vrx_opt),
            video_op_lock: tokio::sync::Mutex::new(()),
            video_clock_start: Instant::now(),
            last_video_ts_90k: Mutex::new(None),
            upgrade_token: Mutex::new(None),
            video_rate: Arc::new(crate::video_rate::RateShare::default()),
        });

        self.active_calls
            .lock()
            .unwrap_or_else(|e| e.into_inner())
            .insert(call_id.clone(), Arc::clone(&entry));

        spawn_call_monitor(Arc::clone(runtime), Arc::clone(&entry));
        Ok(call_id)
    }

    pub async fn accept_incoming_call(
        &self,
        runtime: &Arc<BridgeRuntime>,
        call_id: &str,
        with_video: bool,
    ) -> Result<String, String> {
        let client = runtime
            .client_arc()
            .ok_or_else(|| "client not initialized".to_string())?;
        let pending = {
            self.pending_offers
                .lock()
                .unwrap_or_else(|e| e.into_inner())
                .remove(call_id)
        }
        .ok_or_else(|| format!("no pending call offer found for {call_id}"))?;

        let (cap_tx, cap_rx) = async_channel::bounded::<Vec<i16>>(8);
        let (play_tx, play_rx) = async_channel::bounded::<Vec<i16>>(16);
        let audio_src = NativeAudioSource { rx: cap_rx };
        let audio_sink = NativeAudioSink { tx: play_tx };

        let attach_video = with_video && pending.is_video;
        let (vtx_opt, vrx_opt, vsrc_opt, vsink_opt) = if attach_video {
            let (vtx, vrx, vsrc, vsink) = new_video_channels();
            (Some(vtx), Some(vrx), Some(vsrc), Some(vsink))
        } else {
            (None, None, None, None)
        };

        let voip = client.voip();
        let mut builder = voip.accept(&pending.offer).audio(audio_src, audio_sink);
        if let (Some(vsrc), Some(vsink)) = (vsrc_opt, vsink_opt) {
            builder = builder.video(vsrc, vsink);
        }

        let handle = builder
            .start()
            .await
            .map_err(|e| format!("accept call failed: {e}"))?;

        let call_id_owned = handle.call_id().to_string();
        let entry = Arc::new(ActiveCall {
            call_id: call_id_owned.clone(),
            peer_jid: pending.peer_jid,
            is_outgoing: false,
            is_video: AtomicBool::new(pending.is_video),
            is_group: AtomicBool::new(pending.is_group),
            ended: AtomicBool::new(false),
            ringing_emitted: AtomicBool::new(false),
            accepted_emitted: AtomicBool::new(true),
            connected_emitted: AtomicBool::new(false),
            handle: Arc::new(handle),
            audio_capture_tx: cap_tx,
            audio_playout_rx: play_rx,
            video_capture_tx: RwLock::new(vtx_opt),
            video_playout_rx: RwLock::new(vrx_opt),
            video_op_lock: tokio::sync::Mutex::new(()),
            video_clock_start: Instant::now(),
            last_video_ts_90k: Mutex::new(None),
            upgrade_token: Mutex::new(None),
            video_rate: Arc::new(crate::video_rate::RateShare::default()),
        });

        self.active_calls
            .lock()
            .unwrap_or_else(|e| e.into_inner())
            .insert(call_id_owned.clone(), Arc::clone(&entry));

        spawn_call_monitor(Arc::clone(runtime), Arc::clone(&entry));
        Ok(call_id_owned)
    }

    pub async fn reject_call(
        &self,
        runtime: &BridgeRuntime,
        from_jid_str: &str,
        call_id: &str,
    ) -> Result<(), String> {
        let client = runtime
            .client_arc()
            .ok_or_else(|| "client not initialized".to_string())?;
        let pending = self
            .pending_offers
            .lock()
            .unwrap_or_else(|e| e.into_inner())
            .remove(call_id);

        if let Some(offer) = pending {
            client
                .voip()
                .reject(&offer.offer)
                .await
                .map_err(|e| format!("reject failed: {e}"))
        } else {
            let from_jid = parse_jid_flexible(from_jid_str)?;
            client
                .voip()
                .reject_call(call_id, &from_jid, &from_jid)
                .await
                .map_err(|e| format!("reject_call failed: {e}"))
        }
    }

    pub async fn terminate_call(&self, call_id: &str) {
        self.pending_offers
            .lock()
            .unwrap_or_else(|e| e.into_inner())
            .remove(call_id);

        let entry = self
            .active_calls
            .lock()
            .unwrap_or_else(|e| e.into_inner())
            .remove(call_id);

        if let Some(call) = entry {
            call.ended.store(true, Ordering::SeqCst);
            call.audio_capture_tx.close();
            call.audio_playout_rx.close();
            if let Some(tx) = call
                .video_capture_tx
                .write()
                .unwrap_or_else(|e| e.into_inner())
                .take()
            {
                tx.close();
            }
            if let Some(rx) = call
                .video_playout_rx
                .write()
                .unwrap_or_else(|e| e.into_inner())
                .take()
            {
                rx.close();
            }
            let _ = call.handle.terminate().await;
        }
    }

    pub async fn set_muted(&self, call_id: &str, muted: bool) -> Result<(), String> {
        let call = self
            .get_active_call(call_id)
            .ok_or_else(|| format!("unknown call {call_id}"))?;
        call.handle
            .set_muted(muted)
            .await
            .map_err(|e| format!("set_muted failed: {e}"))
    }

    pub async fn set_video_enabled(&self, call_id: &str, enabled: bool) -> Result<(), String> {
        let call = self
            .get_active_call(call_id)
            .ok_or_else(|| format!("unknown call {call_id}"))?;
        if call.ended.load(Ordering::Relaxed) {
            return Err("call already ended".to_string());
        }
        let _video_op_guard = call.video_op_lock.lock().await;
        if call.ended.load(Ordering::Relaxed) {
            return Err("call already ended".to_string());
        }

        if !enabled {
            if let Some(tx) = call
                .video_capture_tx
                .write()
                .unwrap_or_else(|e| e.into_inner())
                .take()
            {
                tx.close();
            }
            call.handle
                .stop_video()
                .await
                .map_err(|e| format!("stop_video failed: {e}"))?;
            let still_video = call
                .handle
                .video_states()
                .is_some_and(|(s, p)| !s.is_inactive_for_call_mode() || !p.is_inactive_for_call_mode());
            call.is_video.store(still_video, Ordering::SeqCst);
            return Ok(());
        }

        let mut token = call
            .upgrade_token
            .lock()
            .unwrap_or_else(|e| e.into_inner())
            .take();
        let action = resolve_enable_video_action(token.is_some(), call.handle.video_states());

        match action {
            EnableVideoAction::AlreadySending => {
                // Local video is already enabled and streaming; preserve existing channels cleanly.
                call.is_video.store(true, Ordering::SeqCst);
                return Ok(());
            }
            EnableVideoAction::ReRequestUpgrade => {
                call.handle
                    .re_request_video_upgrade()
                    .await
                    .map_err(|e| format!("re_request_video_upgrade failed: {e}"))?;
                call.is_video.store(true, Ordering::SeqCst);
                return Ok(());
            }
            EnableVideoAction::AcceptPeerUpgrade
            | EnableVideoAction::Resume
            | EnableVideoAction::StartUpgrade => {}
        }

        let (vtx, vrx, vsrc, vsink) = new_video_channels();
        let prev_tx = call
            .video_capture_tx
            .write()
            .unwrap_or_else(|e| e.into_inner())
            .replace(vtx);
        let prev_rx = call
            .video_playout_rx
            .write()
            .unwrap_or_else(|e| e.into_inner())
            .replace(vrx);

        let res = match action {
            EnableVideoAction::AcceptPeerUpgrade => {
                if let Some(tok) = token.take() {
                    match call.handle.accept_video(tok, vsrc, vsink).await {
                        Ok(()) => Ok(()),
                        Err(first_err) => {
                            // If the peer's upgrade token expired while the user tapped, fall back cleanly
                            // to resuming or initiating a fresh video upgrade with fresh channels.
                            let fallback = resolve_enable_video_action(false, call.handle.video_states());
                            match fallback {
                                EnableVideoAction::AlreadySending => Ok(()),
                                EnableVideoAction::Resume | EnableVideoAction::StartUpgrade => {
                                    let (vtx2, vrx2, vsrc2, vsink2) = new_video_channels();
                                    *call
                                        .video_capture_tx
                                        .write()
                                        .unwrap_or_else(|e| e.into_inner()) = Some(vtx2);
                                    *call
                                        .video_playout_rx
                                        .write()
                                        .unwrap_or_else(|e| e.into_inner()) = Some(vrx2);
                                    if fallback == EnableVideoAction::Resume {
                                        call.handle.resume_video(vsrc2, vsink2).await
                                    } else {
                                        call.handle.start_video(vsrc2, vsink2).await
                                    }
                                }
                                _ => Err(first_err),
                            }
                        }
                    }
                } else {
                    call.handle.start_video(vsrc, vsink).await
                }
            }
            EnableVideoAction::Resume => call.handle.resume_video(vsrc, vsink).await,
            EnableVideoAction::StartUpgrade => call.handle.start_video(vsrc, vsink).await,
            EnableVideoAction::AlreadySending | EnableVideoAction::ReRequestUpgrade => Ok(()),
        };

        if let Err(e) = res {
            // Restore previous video channels so a failed upgrade/resume does not break active playout.
            *call
                .video_capture_tx
                .write()
                .unwrap_or_else(|e| e.into_inner()) = prev_tx;
            *call
                .video_playout_rx
                .write()
                .unwrap_or_else(|e| e.into_inner()) = prev_rx;
            return Err(format!("enable_video failed: {e}"));
        }

        if let Some(old_tx) = prev_tx {
            old_tx.close();
        }
        call.is_video.store(true, Ordering::SeqCst);
        Ok(())
    }

    pub async fn set_video_orientation(&self, call_id: &str, orientation: u8) -> Result<(), String> {
        let call = self
            .get_active_call(call_id)
            .ok_or_else(|| format!("unknown call {call_id}"))?;
        call.handle
            .set_video_orientation(orientation.min(3))
            .await
            .map_err(|e| format!("set_video_orientation failed: {e}"))
    }

    pub fn request_peer_keyframe(&self, call_id: &str) {
        if let Some(call) = self.get_active_call(call_id) {
            call.handle.request_peer_keyframe(KeyframeUrgency::Immediate);
        }
    }

    /// The bitrate the app's video encoder should run at right now, in bits per second, from the
    /// peer's reports (see `video_rate`). `encoder_max_bps` is the top rate the encoder was opened
    /// with, so the rate never goes past it. `-1` when there is no such call.
    pub fn video_target_bitrate(&self, call_id: &str, encoder_max_bps: u32) -> i32 {
        let Some(call) = self.get_active_call(call_id) else {
            return -1;
        };
        if call.ended.load(Ordering::Relaxed) {
            return -1;
        }
        if encoder_max_bps > 0 {
            call.video_rate.set_encoder_max(encoder_max_bps);
        }
        call.video_rate.encoder_bitrate().min(i32::MAX as u32) as i32
    }

    pub fn push_audio_capture(&self, call_id: &str, pcm: &[i16]) -> i32 {
        let Some(call) = self.get_active_call(call_id) else {
            return -1;
        };
        if call.ended.load(Ordering::Relaxed) {
            return -1;
        }
        match call.audio_capture_tx.try_send(pcm.to_vec()) {
            Ok(()) => pcm.len() as i32,
            Err(_) => 0,
        }
    }

    pub fn pull_audio_playout(&self, runtime: &BridgeRuntime, call_id: &str, out: &mut [i16]) -> i32 {
        let Some(call) = self.get_active_call(call_id) else {
            return -1;
        };
        if call.ended.load(Ordering::Relaxed) {
            return -1;
        }

        // Drain stale backlog so speech never drifts seconds behind. The engine hands over 20 ms
        // slices; keep up to 8 (160 ms) so a slow phone that stalls briefly loses nothing (#715).
        while call.audio_playout_rx.len() > PLAYOUT_BACKLOG_MAX_FRAMES {
            let _ = call.audio_playout_rx.try_recv();
        }

        if let Ok(frame) = call.audio_playout_rx.try_recv() {
            let n = frame.len().min(out.len());
            out[..n].copy_from_slice(&frame[..n]);
            return n as i32;
        }

        let rx = call.audio_playout_rx.clone();
        match runtime.rt.block_on(async move {
            tokio::time::timeout(Duration::from_millis(25), rx.recv()).await
        }) {
            Ok(Ok(frame)) => {
                let n = frame.len().min(out.len());
                out[..n].copy_from_slice(&frame[..n]);
                n as i32
            }
            Ok(Err(_)) => -1, // Channel closed
            Err(_) => 0,      // Timeout — caller plays silence cleanly
        }
    }

    pub fn push_video_au(&self, call_id: &str, data: Vec<u8>, _ts_90k: u32) -> i32 {
        let Some(call) = self.get_active_call(call_id) else {
            return -1;
        };
        if call.ended.load(Ordering::Relaxed) {
            return -1;
        }
        let tx_opt = call
            .video_capture_tx
            .read()
            .unwrap_or_else(|e| e.into_inner())
            .clone();
        let Some(tx) = tx_opt else {
            return 0;
        };
        // Drive RTP timestamps from a single per-call monotonic 90 kHz clock so flipping cameras or
        // toggling camera off/on can never jump backwards and cause whatsapp-rust's RTP sequencer to drop frames.
        let elapsed_90k = ((call.video_clock_start.elapsed().as_micros() * 90) / 1000) as u32;
        let monotonic_ts = {
            let mut guard = call
                .last_video_ts_90k
                .lock()
                .unwrap_or_else(|e| e.into_inner());
            let next = next_monotonic_video_ts_90k(*guard, elapsed_90k);
            *guard = Some(next);
            next
        };
        let bytes = data.len();
        let frame = TimedVideoFrame::builder()
            .data(data)
            .timestamp(monotonic_ts)
            .build();
        match tx.try_send(frame) {
            Ok(()) => {
                call.video_rate.note_sent(bytes);
                1
            }
            Err(async_channel::TrySendError::Full(_)) => {
                // The engine is behind: the path carries less than we send.
                call.video_rate.note_queue_drop();
                0
            }
            Err(_) => 0,
        }
    }

    /// Returns one received picture as an 8-byte header, the sender, then the Annex-B H.264 access
    /// unit, or `None` when timed out/unavailable.
    ///
    /// Header: `[flags (bit 0 = keyframe), orientation, sender length (u16 LE), timestamp (u32 LE)]`.
    /// The sender is the group member's JID in UTF-8 (no device part), so the app can give each
    /// person their own decoder and tile. A 1:1 call has no sender: length 0.
    pub fn pull_video_frame(&self, runtime: &BridgeRuntime, call_id: &str) -> Option<Vec<u8>> {
        let call = self.get_active_call(call_id)?;
        if call.ended.load(Ordering::Relaxed) {
            return None;
        }
        let rx_opt = call
            .video_playout_rx
            .read()
            .unwrap_or_else(|e| e.into_inner())
            .clone();
        let Some(rx) = rx_opt else {
            // Video playout isn't attached yet (call starting, voice-to-video switch, or a video
            // call answered as voice). Wait a moment so the decoder thread doesn't busy-spin.
            // A plain thread sleep: this is the app's own thread, outside the Tokio runtime, so
            // building a Tokio timer here panics ("no reactor running") and aborts the app (#637).
            std::thread::sleep(VIDEO_IDLE_WAIT);
            return None;
        };

        let frame = if let Ok(f) = rx.try_recv() {
            f
        } else {
            match runtime.rt.block_on(async move {
                tokio::time::timeout(Duration::from_millis(30), rx.recv()).await
            }) {
                Ok(Ok(f)) => f,
                _ => return None,
            }
        };

        let sender = video_frame_sender(&frame);
        let mut packet = Vec::with_capacity(8 + sender.len() + frame.data.len());
        let flags: u8 = if frame.keyframe { 1 } else { 0 };
        let orientation: u8 = frame.orientation;
        packet.push(flags);
        packet.push(orientation);
        packet.extend_from_slice(&(sender.len() as u16).to_le_bytes());
        packet.extend_from_slice(&frame.timestamp.to_le_bytes());
        packet.extend_from_slice(sender.as_bytes());
        packet.extend_from_slice(&frame.data);
        Some(packet)
    }

    /// True while a call is set up or running. Used to leave the main connection alone during a
    /// call, since its signalling runs over that connection.
    pub fn has_active_call(&self) -> bool {
        !self
            .active_calls
            .lock()
            .unwrap_or_else(|e| e.into_inner())
            .is_empty()
    }

    fn get_active_call(&self, call_id: &str) -> Option<Arc<ActiveCall>> {
        self.active_calls
            .lock()
            .unwrap_or_else(|e| e.into_inner())
            .get(call_id)
            .cloned()
    }
}

/// The group member a received picture came from, as `user@server` with no device part. Empty on
/// a 1:1 call, and for a JID too long to be real (the header gives it two bytes).
fn video_frame_sender(frame: &VideoFrame) -> String {
    let sender = frame
        .sender
        .as_ref()
        .map(|jid| jid.to_non_ad_string())
        .unwrap_or_default();
    if sender.len() > 255 { String::new() } else { sender }
}

fn new_video_channels() -> (
    Sender<TimedVideoFrame>,
    Receiver<VideoFrame>,
    NativeVideoSource,
    NativeVideoSink,
) {
    let (_legacy_tx, legacy_rx) = async_channel::bounded::<Vec<u8>>(4);
    let (timed_tx, timed_rx) = async_channel::bounded::<TimedVideoFrame>(4);
    let (play_tx, play_rx) = async_channel::bounded::<VideoFrame>(16);
    (
        timed_tx,
        play_rx,
        NativeVideoSource { legacy_rx, timed_rx },
        NativeVideoSink { tx: play_tx },
    )
}

fn sync_call_handle_state(runtime: &BridgeRuntime, call: &ActiveCall) {
    let phase = call.handle.phase();
    let media_connected = call.handle.media_connected();
    let stats = call.handle.media_stats();
    let (emit_ringing, emit_accepted, emit_connected) = resolve_call_handle_snapshot_signals(
        call.is_outgoing,
        phase,
        media_connected,
        stats.audio_frames_decoded,
        stats.foreign_frames_decoded,
    );
    if emit_connected {
        call.emit_connected_once(runtime);
    } else if emit_accepted {
        call.emit_accepted_once(runtime);
    } else if emit_ringing {
        call.emit_ringing_once(runtime);
    }
}

/// Every call tick: FEC's share of our video, and camera frames the engine could not take.
fn tend_video_rate(call: &ActiveCall, rate: &mut crate::video_rate::RateControl) {
    if !call.is_video.load(Ordering::Relaxed) {
        return;
    }
    rate.on_fec_sent(call.handle.media_stats().video_fec_bytes_sent);
    // Taken every tick, but only counted once the call is up: while the phone rings nothing
    // drains the queue yet, and what overflows then says nothing about the path.
    if call.video_rate.take_queue_drops() > 0
        && call.connected_emitted.load(Ordering::Relaxed)
        && let Some(change) = rate.on_capture_drops(Instant::now())
    {
        log_video_rate(&call.call_id, change);
    }
}

/// Logs a cut in our camera's rate (to logcat only). Rises come about once a second on a clean
/// call and are left out.
fn log_video_rate(call_id: &str, change: crate::video_rate::Change) {
    if change.to < change.from {
        log::info!(
            "[WuppRust] call {call_id} video rate {} -> {} kbps ({:?})",
            change.from / 1000,
            change.to / 1000,
            change.reason
        );
    }
}

fn spawn_call_monitor(runtime: Arc<BridgeRuntime>, call: Arc<ActiveCall>) {
    let mut events_opt = call.handle.take_events();
    let rt_clone = Arc::clone(&runtime);
    let call_clone = Arc::clone(&call);

    runtime.rt.spawn(async move {
        let started_at = Instant::now();
        let ended_fut = call_clone.handle.wait_ended();
        tokio::pin!(ended_fut);
        let mut ended_already = false;
        let mut tick = tokio::time::interval_at(
            tokio::time::Instant::now() + Duration::from_millis(200),
            Duration::from_millis(200),
        );
        tick.set_missed_tick_behavior(tokio::time::MissedTickBehavior::Skip);

        sync_call_handle_state(&rt_clone, &call_clone);
        let mut video_rate =
            crate::video_rate::RateControl::new(Arc::clone(&call_clone.video_rate));

        loop {
            let recv_fut = async {
                if let Some(ref mut events) = events_opt {
                    events.recv().await.ok()
                } else {
                    std::future::pending::<Option<CallEvent>>().await
                }
            };
            tokio::select! {
                _ = &mut ended_fut => {
                    ended_already = true;
                    break;
                }
                _ = tick.tick() => {
                    sync_call_handle_state(&rt_clone, &call_clone);
                    tend_video_rate(&call_clone, &mut video_rate);
                }
                maybe_ev = recv_fut => {
                    let Some(ev) = maybe_ev else {
                        events_opt = None;
                        continue;
                    };
                    match ev {
                        CallEvent::MediaConnected => {
                            call_clone.emit_connected_once(&rt_clone);
                        }
                        CallEvent::PeerVideoStateChanged {
                            state,
                            orientation,
                            upgrade_token,
                            ..
                        } => {
                            let has_token = upgrade_token.is_some();
                            if let Some(tok) = upgrade_token {
                                *call_clone
                                    .upgrade_token
                                    .lock()
                                    .unwrap_or_else(|e| e.into_inner()) = Some(tok);
                            }
                            let either_video = call_clone
                                .handle
                                .video_states()
                                .map(|(s, p)| !s.is_inactive_for_call_mode() || !p.is_inactive_for_call_mode())
                                .unwrap_or_else(|| {
                                    matches!(state, VideoState::Enabled | VideoState::UpgradeAccept)
                                });
                            call_clone.is_video.store(either_video, Ordering::SeqCst);
                            let normalized_orientation =
                                orientation.map(|o| (o & 0x03).wrapping_neg() & 0x03);
                            rt_clone
                                .emit_json_async(
                                    "CALL_VIDEO_STATE",
                                    serde_json::json!({
                                        "callId": call_clone.call_id,
                                        "state": format!("{state:?}"),
                                        "orientation": normalized_orientation,
                                        "hasToken": has_token,
                                        "isVideo": either_video,
                                    }),
                                )
                                .await;
                        }
                        CallEvent::VideoKeyframeNeeded => {
                            rt_clone
                                .emit_json_async(
                                    "CALL_KEYFRAME_NEEDED",
                                    serde_json::json!({
                                        "callId": call_clone.call_id,
                                    }),
                                )
                                .await;
                        }
                        // The peer's reports on what it received: what our camera's rate follows.
                        CallEvent::RtcpReceived {
                            reports_audio,
                            reports_video,
                            report_blocks,
                            feedback,
                            ..
                        } => {
                            if let Some(change) = crate::video_rate::on_rtcp_event(
                                &mut video_rate,
                                reports_audio,
                                reports_video,
                                &report_blocks,
                                &feedback,
                                Instant::now(),
                            ) {
                                log_video_rate(&call_clone.call_id, change);
                            }
                        }
                        // The engine's send queue could not take all our video.
                        CallEvent::OutboundMediaDropped {
                            video_access_units, ..
                        } if video_access_units > 0 => {
                            if let Some(change) = video_rate.on_send_drops(Instant::now()) {
                                log_video_rate(&call_clone.call_id, change);
                            }
                        }
                        CallEvent::MediaSetupFailed(reason) => {
                            rt_clone.emit_log(format!("Call setup failed ({}): {reason}", call_clone.call_id));
                        }
                        CallEvent::Closed(_) => break,
                        _ => {}
                    }
                    sync_call_handle_state(&rt_clone, &call_clone);
                }
            }
        }

        if !ended_already {
            ended_fut.await;
        }
        let stats = call_clone.handle.media_stats();
        // The engine forgets this once the call has ended, so use what was seen during the call.
        let media_connected = call_clone.connected_emitted.load(Ordering::Relaxed);
        let dur_sec = started_at.elapsed().as_secs();
        rt_clone.emit_log(format!(
            "[DIAG] CALL_STATS mode={} dir={} video={} group={} dur={}s mediaConnected={} rtpRx={} decoded={} concealed={} srtpFail={} sframeFail={} videoKbps={} rttMs={}/{}",
            if rt_clone.is_android_companion() { "android" } else { "web" },
            if call_clone.is_outgoing { "out" } else { "in" },
            call_clone.is_video.load(Ordering::Relaxed),
            call_clone.is_group.load(Ordering::Relaxed),
            dur_sec,
            media_connected,
            stats.rtp_received,
            stats.audio_frames_decoded,
            stats.audio_frames_concealed,
            stats.srtp_unprotect_failed,
            stats.sframe_decrypt_failed,
            video_rate.bitrate() / 1000,
            video_rate.round_trips().0.map_or(-1, |d| d.as_millis() as i64),
            video_rate.round_trips().1.map_or(-1, |d| d.as_millis() as i64),
        ));
        call_clone.ended.store(true, Ordering::SeqCst);
        rt_clone
            .voip
            .active_calls
            .lock()
            .unwrap_or_else(|e| e.into_inner())
            .remove(&call_clone.call_id);

        rt_clone
            .emit_json_async(
                "CALL_TERMINATED",
                serde_json::json!({
                    "fromJid": call_clone.peer_jid,
                    "callId": call_clone.call_id,
                    "reason": "ended",
                }),
            )
            .await;
    });
}

/// How long `pull_video_frame` waits when no video is attached yet.
const VIDEO_IDLE_WAIT: Duration = Duration::from_millis(25);

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn enable_video_action_distinguishes_audio_upgrade_from_resume_and_already_sending() {
        // Audio-only call upgrading to video must use start_video(), NOT resume_video()
        assert_eq!(
            resolve_enable_video_action(false, Some((VideoState::Disabled, VideoState::Disabled))),
            EnableVideoAction::StartUpgrade
        );
        // Video call after turning local camera off -> on uses resume_video()
        assert_eq!(
            resolve_enable_video_action(false, Some((VideoState::Stopped, VideoState::Enabled))),
            EnableVideoAction::Resume
        );
        assert_eq!(
            resolve_enable_video_action(false, Some((VideoState::Stopped, VideoState::Stopped))),
            EnableVideoAction::Resume
        );
        // Peer already sending video while our camera started off -> resume_video()
        assert_eq!(
            resolve_enable_video_action(false, Some((VideoState::Disabled, VideoState::Enabled))),
            EnableVideoAction::Resume
        );
        // Already sending -> no-op so existing channels stay intact
        assert_eq!(
            resolve_enable_video_action(false, Some((VideoState::Enabled, VideoState::Enabled))),
            EnableVideoAction::AlreadySending
        );
        // Upgrade already in flight -> re-request
        assert_eq!(
            resolve_enable_video_action(false, Some((VideoState::UpgradeRequestV2, VideoState::Disabled))),
            EnableVideoAction::ReRequestUpgrade
        );
        // Pending peer upgrade token -> accept_video()
        assert_eq!(
            resolve_enable_video_action(true, Some((VideoState::Disabled, VideoState::UpgradeRequestV2))),
            EnableVideoAction::AcceptPeerUpgrade
        );
    }

    #[test]
    fn monotonic_video_timestamp_never_goes_backwards_or_repeats() {
        let first = next_monotonic_video_ts_90k(None, 0);
        assert_eq!(first, 0);
        let second = next_monotonic_video_ts_90k(Some(first), 3_000);
        assert_eq!(second, 3_000);
        // Duplicate or backwards timestamp (e.g. encoder restart) steps strictly forward
        let dup = next_monotonic_video_ts_90k(Some(900_000), 900_000);
        assert_eq!(dup, 900_090);
        let backwards = next_monotonic_video_ts_90k(Some(900_000), 0);
        assert_eq!(backwards, 900_090);
        // Normal forward jump after pause preserves wall-clock progression
        let resumed = next_monotonic_video_ts_90k(Some(900_000), 3_600_000);
        assert_eq!(resumed, 3_600_000);
    }

    #[test]
    fn call_handle_snapshot_signals_advance_outgoing_calls_cleanly() {
        assert_eq!(
            resolve_call_handle_snapshot_signals(true, Some(SdkCallPhase::Calling), false, 0, 0),
            (false, false, false)
        );
        assert_eq!(
            resolve_call_handle_snapshot_signals(true, Some(SdkCallPhase::Ringing), false, 0, 0),
            (true, false, false)
        );
        assert_eq!(
            resolve_call_handle_snapshot_signals(true, Some(SdkCallPhase::Connecting), false, 0, 0),
            (false, true, false)
        );
        assert_eq!(
            resolve_call_handle_snapshot_signals(true, Some(SdkCallPhase::Active), false, 0, 0),
            (false, false, true)
        );
        assert_eq!(
            resolve_call_handle_snapshot_signals(true, Some(SdkCallPhase::Calling), true, 0, 0),
            (false, false, true)
        );
        assert_eq!(
            resolve_call_handle_snapshot_signals(true, Some(SdkCallPhase::Calling), false, 1, 0),
            (false, false, true)
        );
        assert_eq!(
            resolve_call_handle_snapshot_signals(false, Some(SdkCallPhase::Connecting), false, 0, 0),
            (false, false, false)
        );
        assert_eq!(
            resolve_call_handle_snapshot_signals(false, Some(SdkCallPhase::Connecting), false, 0, 2),
            (false, false, true)
        );
    }

    /// #637: `rt.block_on(tokio::time::sleep(..))` builds the timer before entering the runtime.
    /// On an app thread that panics with "there is no reactor running" and kills the app. Tokio
    /// timers, sockets and spawns handed to `block_on` must be built inside an `async` block.
    #[test]
    fn no_tokio_future_is_built_outside_block_on() {
        let dir = std::path::Path::new(env!("CARGO_MANIFEST_DIR")).join("src");
        let mut offenders = Vec::new();
        for entry in std::fs::read_dir(&dir).unwrap() {
            let path = entry.unwrap().path();
            if path.extension().and_then(|e| e.to_str()) != Some("rs") {
                continue;
            }
            let text = std::fs::read_to_string(&path).unwrap();
            let code: String = text
                .lines()
                .filter(|l| !l.trim_start().starts_with("//"))
                .collect::<Vec<_>>()
                .join("\n");
            let squashed: String = code.split_whitespace().collect();
            if squashed.contains(&["block_on(", "tokio::"].concat()) {
                offenders.push(path.display().to_string());
            }
        }
        assert!(offenders.is_empty(), "block_on given a Tokio future built outside it: {offenders:?}");
    }
}
