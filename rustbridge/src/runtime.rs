use std::borrow::Cow;
use std::collections::{HashMap, HashSet};
use std::sync::atomic::{AtomicBool, AtomicI64, AtomicU64, AtomicU8, Ordering};
use std::sync::{Arc, Mutex, OnceLock, RwLock};
use std::time::{Duration, SystemTime, UNIX_EPOCH};

use jni::objects::{GlobalRef, JByteArray, JClass, JObject, JValue};
use jni::JavaVM;
use tokio::runtime::Runtime;
use tokio::sync::Semaphore;
use whatsapp_rust::client::Client;
use whatsapp_rust_sqlite_storage::SharedSqlite;

use crate::event_lanes::{
    encode_event_batch_json, lane_for_event, BatchConfig, EnqueueOutcome, EventLane,
    EventLaneQueue, LaneCapacities, LaneMetricsSnapshot, QueuedEvent,
};
use crate::voip::VoipRegistry;

static BRIDGE: OnceLock<Arc<BridgeRuntime>> = OnceLock::new();

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum ConnectionMode {
    Web,
    AndroidCompanion,
}

/// Process-wide singleton managing Tokio tasks, SQLite shared handles, VoIP calls, and JNI callbacks.
pub struct BridgeRuntime {
    pub rt: Runtime,
    jvm: JavaVM,
    callback: RwLock<Option<GlobalRef>>,
    http_bridge_class: RwLock<Option<GlobalRef>>,
    event_queue: Arc<EventLaneQueue>,

    pub files_dir: RwLock<String>,
    pub client: RwLock<Option<Arc<Client>>>,
    pub shared_db: RwLock<Option<SharedSqlite>>,
    pub bot_abort: RwLock<Option<tokio::task::AbortHandle>>,

    pub shutting_down: AtomicBool,
    pub session_gen: AtomicU64,
    pub runner_alive: AtomicBool,
    pub last_init_ms: AtomicI64,
    /// When the last network-switch reconnect ran (unix ms), for its cooldown.
    pub last_network_switch_ms: AtomicI64,
    /// Last follow-up reconnect after a network change (A7.2), and the last time the connection
    /// dropped, so a follow-up never cuts off an attempt that is still dialing.
    pub last_recovery_kick_ms: AtomicI64,
    pub last_disconnect_ms: AtomicI64,
    pub connected: AtomicBool,
    pub logged_in: AtomicBool,
    pub terminal_stop: AtomicBool,
    pub rate_limit_until_unix: AtomicI64,

    pub ghost_presence: AtomicBool,
    /// Own online status already sent on this connection (Part A5): 0 none yet, 1 available,
    /// 2 unavailable. Lets a repeat of the same status be skipped.
    pub own_presence_sent: AtomicU8,
    pub allow_photo: AtomicBool,
    pub allow_audio: AtomicBool,
    pub allow_video: AtomicBool,
    pub allow_doc: AtomicBool,
    /// Voice messages download on their own whatever the media settings say, like WhatsApp
    /// (A6.2). Off only when auto-download is switched off altogether.
    pub allow_ptt: AtomicBool,

    pub auto_dl_sem: Arc<Semaphore>,
    pub express_dl_sem: Arc<Semaphore>,
    pub download_inflight: Mutex<HashSet<String>>,
    pub wanted_media_ids: Mutex<HashSet<String>>,
    pub peer_media_req_ms: Mutex<HashMap<String, i64>>,
    pub chat_ephemeral: RwLock<HashMap<String, u32>>,
    pub chat_auto_dl: RwLock<HashMap<String, u32>>,
    pub contact_sync_active: AtomicBool,
    pub last_sync_unix: AtomicI64,
    pub last_verify_unix: AtomicI64,
    /// Last @username search (#98), for its cooldown.
    pub last_username_lookup_unix: AtomicI64,
    pub active_mode: RwLock<ConnectionMode>,
    pub handshake_stage: RwLock<&'static str>,
    /// The last linking code and the number it is for (#818).
    pub issued_pair_code: Mutex<Option<(String, String)>>,
    pub android_media_ua: RwLock<Option<String>>,
    pub android_app_version: RwLock<Option<String>>,

    pub voip: Arc<VoipRegistry>,
}

impl BridgeRuntime {
    /// Initializes or returns the singleton bridge runtime and updates the JNI callback target.
    pub fn init_global(jvm: JavaVM, callback: GlobalRef) -> Result<Arc<Self>, String> {
        if let Some(existing) = BRIDGE.get() {
            *existing
                .callback
                .write()
                .unwrap_or_else(|e| e.into_inner()) = Some(callback);
            existing.shutting_down.store(false, Ordering::SeqCst);
            // A new app callback means fresh app-side lanes: never start out holding Bulk.
            existing.event_queue.set_bulk_paused(false);
            return Ok(Arc::clone(existing));
        }

        let rt = tokio::runtime::Builder::new_multi_thread()
            .worker_threads(4)
            .thread_name("wupp-wa-rs")
            .enable_all()
            .build()
            .map_err(|e| format!("failed to build tokio runtime: {e}"))?;

        let event_queue = Arc::new(EventLaneQueue::new(LaneCapacities::default()));
        let pump_queue = Arc::clone(&event_queue);

        let runtime = Arc::new(Self {
            rt,
            jvm,
            callback: RwLock::new(Some(callback)),
            http_bridge_class: RwLock::new(None),
            event_queue,
            files_dir: RwLock::new(String::new()),
            client: RwLock::new(None),
            shared_db: RwLock::new(None),
            bot_abort: RwLock::new(None),
            shutting_down: AtomicBool::new(false),
            session_gen: AtomicU64::new(1),
            runner_alive: AtomicBool::new(false),
            last_init_ms: AtomicI64::new(0),
            last_network_switch_ms: AtomicI64::new(0),
            last_recovery_kick_ms: AtomicI64::new(0),
            last_disconnect_ms: AtomicI64::new(0),
            connected: AtomicBool::new(false),
            logged_in: AtomicBool::new(false),
            terminal_stop: AtomicBool::new(false),
            rate_limit_until_unix: AtomicI64::new(0),
            ghost_presence: AtomicBool::new(false),
            own_presence_sent: AtomicU8::new(0),
            allow_photo: AtomicBool::new(true),
            allow_audio: AtomicBool::new(true),
            allow_video: AtomicBool::new(false),
            allow_doc: AtomicBool::new(false),
            allow_ptt: AtomicBool::new(true),
            auto_dl_sem: Arc::new(Semaphore::new(4)),
            express_dl_sem: Arc::new(Semaphore::new(6)),
            download_inflight: Mutex::new(HashSet::new()),
            wanted_media_ids: Mutex::new(HashSet::new()),
            peer_media_req_ms: Mutex::new(HashMap::new()),
            chat_ephemeral: RwLock::new(HashMap::new()),
            chat_auto_dl: RwLock::new(HashMap::new()),
            contact_sync_active: AtomicBool::new(false),
            last_sync_unix: AtomicI64::new(0),
            last_verify_unix: AtomicI64::new(0),
            last_username_lookup_unix: AtomicI64::new(0),
            active_mode: RwLock::new(ConnectionMode::Web),
            handshake_stage: RwLock::new("INIT"),
            issued_pair_code: Mutex::new(None),
            android_media_ua: RwLock::new(None),
            android_app_version: RwLock::new(None),
            voip: Arc::new(VoipRegistry::new()),
        });

        // Dedicated JVM-attached event pump avoids per-event attach/detach overhead.
        let pump_ref = Arc::clone(&runtime);
        std::thread::Builder::new()
            .name("wupp-jni-events".to_string())
            .spawn(move || pump_events(pump_ref, pump_queue))
            .map_err(|e| format!("failed to spawn JNI event pump: {e}"))?;

        let _ = BRIDGE.set(Arc::clone(&runtime));
        Ok(Arc::clone(BRIDGE.get().expect("BRIDGE initialized")))
    }

    pub fn is_android_companion(&self) -> bool {
        *self.active_mode.read().unwrap_or_else(|e| e.into_inner())
            == ConnectionMode::AndroidCompanion
    }

    pub fn mode_label(&self) -> &'static str {
        if self.is_android_companion() {
            "android_companion"
        } else {
            "web"
        }
    }

    pub fn set_handshake_stage(&self, stage: &'static str) {
        *self
            .handshake_stage
            .write()
            .unwrap_or_else(|e| e.into_inner()) = stage;
    }

    pub fn handshake_stage(&self) -> &'static str {
        *self
            .handshake_stage
            .read()
            .unwrap_or_else(|e| e.into_inner())
    }

    pub fn remember_pair_code(&self, digits: &str, code: &str) {
        *self.issued_pair_code.lock().unwrap_or_else(|e| e.into_inner()) =
            Some((digits.to_string(), code.to_string()));
    }

    pub fn pair_code_for(&self, digits: &str) -> Option<String> {
        let issued = self.issued_pair_code.lock().unwrap_or_else(|e| e.into_inner());
        issued.as_ref().filter(|(number, _)| number == digits).map(|(_, code)| code.clone())
    }

    pub fn set_http_bridge_class(&self, cls: GlobalRef) {
        *self
            .http_bridge_class
            .write()
            .unwrap_or_else(|e| e.into_inner()) = Some(cls);
    }

    pub fn has_http_bridge_class(&self) -> bool {
        self.http_bridge_class
            .read()
            .unwrap_or_else(|e| e.into_inner())
            .is_some()
    }

    /// Executes an HTTPS request through Android's native `Whatsbridge.executeNativeHttp`
    /// (Conscrypt/BoringSSL). Returns `Ok((status_code, body))` or `Err((is_timeout, msg))`.
    pub fn execute_android_http(
        &self,
        method: &str,
        url: &str,
        headers_json: &str,
        body: Option<&[u8]>,
        upload_token: Option<u64>,
    ) -> Result<(u16, Vec<u8>), (bool, String)> {
        let cls_ref = self
            .http_bridge_class
            .read()
            .unwrap_or_else(|e| e.into_inner())
            .clone()
            .ok_or_else(|| (false, "Android HTTP bridge class not initialized".to_string()))?;

        let mut env = self
            .jvm
            .attach_current_thread()
            .map_err(|e| (false, format!("JNI attach failed: {e}")))?;

        let raw: Vec<u8> = env
            .with_local_frame(16, |env| {
                let j_method = env.new_string(method)?;
                let j_url = env.new_string(url)?;
                let j_headers = env.new_string(headers_json)?;
                let j_body: JObject = match body {
                    Some(bytes) => env.byte_array_from_slice(bytes)?.into(),
                    None => JObject::null(),
                };

                let cls: &JClass = cls_ref.as_obj().into();
                // Part A6.5: an upload goes through the variant that reports its progress.
                let ret_val = match upload_token {
                    Some(token) => env.call_static_method(
                        cls,
                        "executeNativeUpload",
                        "(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;[BJ)[B",
                        &[
                            JValue::Object(&j_method),
                            JValue::Object(&j_url),
                            JValue::Object(&j_headers),
                            JValue::Object(&j_body),
                            JValue::Long(token as i64),
                        ],
                    )?,
                    None => env.call_static_method(
                        cls,
                        "executeNativeHttp",
                        "(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;[B)[B",
                        &[
                            JValue::Object(&j_method),
                            JValue::Object(&j_url),
                            JValue::Object(&j_headers),
                            JValue::Object(&j_body),
                        ],
                    )?,
                };
                let ret_obj = ret_val.l()?;
                if ret_obj.is_null() {
                    return Err(jni::errors::Error::NullPtr("executeNativeHttp returned null"));
                }
                let arr = JByteArray::from(ret_obj);
                env.convert_byte_array(arr)
            })
            .map_err(|e| {
                if env.exception_check().unwrap_or(false) {
                    let _ = env.exception_clear();
                    (
                        false,
                        format!("Android executeNativeHttp threw a Java exception: {e}"),
                    )
                } else {
                    (false, format!("JNI executeNativeHttp failed: {e}"))
                }
            })?;

        if raw.len() < 2 {
            return Err((
                false,
                "Android executeNativeHttp returned truncated frame".to_string(),
            ));
        }
        let code = u16::from_be_bytes([raw[0], raw[1]]);
        let payload = raw[2..].to_vec();
        if code == 0xFFFF {
            let msg = String::from_utf8_lossy(&payload).into_owned();
            return Err((true, msg));
        }
        if code == 0x0000 {
            let msg = String::from_utf8_lossy(&payload).into_owned();
            return Err((false, msg));
        }
        Ok((code, payload))
    }

    /// Returns the initialized global runtime if `initClient` has already run.
    pub fn get() -> Option<Arc<Self>> {
        BRIDGE.get().cloned()
    }

    pub fn client_arc(&self) -> Option<Arc<Client>> {
        self.client
            .read()
            .unwrap_or_else(|e| e.into_inner())
            .clone()
    }

    pub fn is_current_client(&self, client: &Arc<Client>) -> bool {
        self.client
            .read()
            .unwrap_or_else(|e| e.into_inner())
            .as_ref()
            .is_some_and(|cur| Arc::ptr_eq(cur, client))
    }

    pub fn bump_session_gen(&self) -> u64 {
        self.session_gen.fetch_add(1, Ordering::SeqCst) + 1
    }

    pub fn current_session_gen(&self) -> u64 {
        self.session_gen.load(Ordering::Acquire)
    }

    /// Returns `true` only when the bridge is fully authenticated (`Event::Connected`) on a live
    /// runner and not shutting down — prevents background tasks from firing IQs onto unlinked or
    /// mid-pairing sockets.
    pub fn is_authenticated_now(&self) -> bool {
        !self.shutting_down.load(Ordering::Acquire)
            && self.runner_alive.load(Ordering::Acquire)
            && self.connected.load(Ordering::Acquire)
            && self.logged_in.load(Ordering::Acquire)
    }

    /// Session-fenced variant of [`Self::is_authenticated_now`] that also guarantees the task
    /// still belongs to the exact client session (`expected_gen`) that spawned it.
    pub fn is_session_authenticated(&self, expected_gen: u64) -> bool {
        self.current_session_gen() == expected_gen && self.is_authenticated_now()
    }

    pub fn shared_db_arc(&self) -> Option<SharedSqlite> {
        self.shared_db
            .read()
            .unwrap_or_else(|e| e.into_inner())
            .clone()
    }

    pub fn files_dir_string(&self) -> String {
        self.files_dir
            .read()
            .unwrap_or_else(|e| e.into_inner())
            .clone()
    }

    pub fn is_auto_download_enabled(&self, msg_type: &str) -> bool {
        self.is_auto_download_enabled_for_chat(msg_type, "")
    }

    pub fn is_auto_download_enabled_for_chat(&self, msg_type: &str, chat_jid: &str) -> bool {
        if msg_type.eq_ignore_ascii_case("ptt") {
            // A chat's own rule still wins; otherwise voice messages always come down.
            if !chat_jid.is_empty() {
                let guard = self.chat_auto_dl.read().unwrap_or_else(|e| e.into_inner());
                if let Some(&mask) = guard.get(chat_jid) {
                    return (mask & 2) != 0;
                }
            }
            return self.allow_ptt.load(Ordering::Relaxed);
        }
        let bit = if msg_type.eq_ignore_ascii_case("image") || msg_type.eq_ignore_ascii_case("sticker") {
            1u32
        } else if msg_type.eq_ignore_ascii_case("audio") || msg_type.eq_ignore_ascii_case("ptt") {
            2u32
        } else if msg_type.eq_ignore_ascii_case("video")
            || msg_type.eq_ignore_ascii_case("gif")
            || msg_type.eq_ignore_ascii_case("ptv")
        {
            4u32
        } else if msg_type.eq_ignore_ascii_case("document") {
            8u32
        } else {
            return false;
        };

        if !chat_jid.is_empty() {
            let guard = self.chat_auto_dl.read().unwrap_or_else(|e| e.into_inner());
            if let Some(&mask) = guard.get(chat_jid) {
                return (mask & bit) != 0;
            }
        }

        match bit {
            1 => self.allow_photo.load(Ordering::Relaxed),
            2 => self.allow_audio.load(Ordering::Relaxed),
            4 => self.allow_video.load(Ordering::Relaxed),
            8 => self.allow_doc.load(Ordering::Relaxed),
            _ => false,
        }
    }

    pub fn set_chat_auto_download(&self, chat_jid: &str, mask: i32) {
        if chat_jid.is_empty() {
            return;
        }
        let mut guard = self.chat_auto_dl.write().unwrap_or_else(|e| e.into_inner());
        if mask < 0 {
            guard.remove(chat_jid);
        } else {
            guard.insert(chat_jid.to_string(), mask as u32);
        }
    }

    pub fn set_per_chat_auto_download_json(&self, json_str: &str) {
        let mut guard = self.chat_auto_dl.write().unwrap_or_else(|e| e.into_inner());
        guard.clear();
        if let Ok(map) = serde_json::from_str::<HashMap<String, u32>>(json_str) {
            *guard = map;
        }
    }

    pub fn set_chat_ephemeral(&self, chat_jid: &str, secs: u32) {
        if chat_jid.is_empty() {
            return;
        }
        let mut guard = self.chat_ephemeral.write().unwrap_or_else(|e| e.into_inner());
        if secs == 0 {
            guard.remove(chat_jid);
        } else {
            guard.insert(chat_jid.to_string(), secs);
        }
    }

    pub fn chat_ephemeral_secs(&self, chat_jid: &str) -> u32 {
        self.chat_ephemeral
            .read()
            .unwrap_or_else(|e| e.into_inner())
            .get(chat_jid)
            .copied()
            .unwrap_or(0)
    }

    /// Enqueues a JSON event onto its default lane with async backpressure (`Critical`/`Normal`/`Bulk`
    /// wait when full; `Merge` coalesces in place). Prefer this from all `async fn` callers.
    pub async fn emit_json_async(&self, event_type: &'static str, payload: serde_json::Value) {
        self.emit_json_in_lane_async(lane_for_event(event_type), event_type, payload)
            .await;
    }

    /// Enqueues a JSON event onto an explicit [`EventLane`] with async backpressure.
    pub async fn emit_json_in_lane_async(
        &self,
        lane: EventLane,
        event_type: &'static str,
        payload: serde_json::Value,
    ) {
        let merge_key = if lane == EventLane::Merge {
            extract_merge_chat_key(event_type, &payload)
        } else {
            None
        };
        if let Ok(raw_json) = serde_json::to_string(&payload) {
            let json_str = if crate::event_journal::is_durable_event(event_type)
                && let Some(shared) = self.shared_db_arc()
            {
                match crate::event_journal::append_event(&shared, lane, event_type, &raw_json).await
                {
                    Ok(seq) => crate::event_journal::inject_journal_seq_raw(&raw_json, seq),
                    Err(err) => {
                        log::warn!("Event journal append failed for {event_type}: {err}");
                        raw_json
                    }
                }
            } else {
                raw_json
            };
            let outcome = self
                .event_queue
                .send(
                    lane,
                    Cow::Borrowed(event_type),
                    json_str,
                    merge_key.as_deref(),
                )
                .await;
            if let EnqueueOutcome::Dropped {
                lane: drop_lane,
                lane_dropped_total,
            } = outcome
            {
                if event_type != "BRIDGE_LOG" {
                    log::warn!(
                        "Dropping event {event_type} on lane {} (queue closed, total dropped={lane_dropped_total})",
                        drop_lane.as_str()
                    );
                }
            }
        }
    }

    /// Replays any unacknowledged durable events left in `wa_event_journal` after a mid-sync
    /// process kill, in exact `seq ASC` order (Part A2.9).
    pub async fn replay_unacked_journal_events(&self) -> usize {
        let Some(shared) = self.shared_db_arc() else {
            return 0;
        };
        let pending = crate::event_journal::load_unacked_events(&shared).await;
        if pending.is_empty() {
            return 0;
        }
        let count = pending.len();
        log::info!("[A2.9] Replaying {count} unacknowledged durable bridge events from journal");
        for ev in pending {
            let json_with_seq =
                crate::event_journal::inject_journal_seq_raw(&ev.payload_json, ev.seq);
            let _ = self
                .event_queue
                .send(ev.lane, Cow::Owned(ev.event_type), json_with_seq, None)
                .await;
        }
        count
    }

    /// Deletes acknowledged `wa_event_journal` rows after Kotlin commits them to Room (Part A2.9).
    pub fn ack_journal_events(&self, seqs: Vec<i64>) {
        if seqs.is_empty() {
            return;
        }
        let Some(shared) = self.shared_db_arc() else {
            return;
        };
        self.rt.spawn(async move {
            let _ = crate::event_journal::ack_events(&shared, &seqs).await;
        });
    }

    /// Non-blocking enqueue onto its default lane for synchronous callers that cannot `.await`
    /// (logger, real-time audio callbacks). Drops are counted in `event_lane_metrics()`.
    pub fn emit_json(&self, event_type: &'static str, payload: serde_json::Value) {
        self.emit_json_in_lane(lane_for_event(event_type), event_type, payload);
    }

    /// Non-blocking enqueue onto an explicit [`EventLane`] for synchronous callers.
    pub fn emit_json_in_lane(
        &self,
        lane: EventLane,
        event_type: &'static str,
        payload: serde_json::Value,
    ) {
        let merge_key = if lane == EventLane::Merge {
            extract_merge_chat_key(event_type, &payload)
        } else {
            None
        };
        if let Ok(json_str) = serde_json::to_string(&payload) {
            let outcome = self.event_queue.try_enqueue(
                lane,
                Cow::Borrowed(event_type),
                json_str,
                merge_key.as_deref(),
            );
            if let EnqueueOutcome::Dropped {
                lane: drop_lane,
                lane_dropped_total,
            } = outcome
            {
                // Never log a drop of BRIDGE_LOG itself or DualBridgeLogger would re-enter.
                if event_type != "BRIDGE_LOG" {
                    log::warn!(
                        "Dropping event {event_type} on lane {} (total dropped={lane_dropped_total})",
                        drop_lane.as_str()
                    );
                }
            }
        }
    }

    /// Sends a pre-serialized JSON string to its default lane (non-blocking).
    #[allow(dead_code)]
    pub fn emit_raw_json(&self, event_type: &'static str, json_str: String) {
        self.emit_raw_json_in_lane(lane_for_event(event_type), event_type, json_str);
    }

    /// Sends a pre-serialized JSON string onto an explicit [`EventLane`] (non-blocking).
    #[allow(dead_code)]
    pub fn emit_raw_json_in_lane(
        &self,
        lane: EventLane,
        event_type: &'static str,
        json_str: String,
    ) {
        let merge_key = if lane == EventLane::Merge {
            serde_json::from_str::<serde_json::Value>(&json_str)
                .ok()
                .and_then(|v| extract_merge_chat_key(event_type, &v))
        } else {
            None
        };
        let outcome = self.event_queue.try_enqueue(
            lane,
            Cow::Borrowed(event_type),
            json_str,
            merge_key.as_deref(),
        );
        if let EnqueueOutcome::Dropped {
            lane: drop_lane,
            lane_dropped_total,
        } = outcome
        {
            if event_type != "BRIDGE_LOG" {
                log::warn!(
                    "Dropping event {event_type} on lane {} (total dropped={lane_dropped_total})",
                    drop_lane.as_str()
                );
            }
        }
    }

    /// Snapshot of current Rust event lane depths, dropped counts, and backpressure waits.
    pub fn event_lane_metrics(&self) -> LaneMetricsSnapshot {
        self.event_queue.metrics_snapshot()
    }

    /// Holds or resumes Bulk delivery to the app (its own Bulk lane is full / has room again).
    pub fn set_bulk_delivery_paused(&self, paused: bool) {
        self.event_queue.set_bulk_paused(paused);
    }

    /// JSON string of current Rust event lane diagnostics for JNI / AppLogManager (A2.2–A2.4).
    pub fn event_lane_stats_json(&self) -> String {
        let m = self.event_lane_metrics();
        serde_json::json!({
            "totalDropped": m.total_dropped(),
            "criticalDropped": m.critical_dropped,
            "normalDropped": m.normal_dropped,
            "mergeEvicted": m.merge_evicted,
            "bulkDropped": m.bulk_dropped,
            "mergeCoalesced": m.merge_coalesced,
            "backpressureWaits": m.backpressure_waits,
            "criticalPreemptions": m.critical_preemptions,
            "bulkBudgetYields": m.bulk_budget_yields,
            "jniBatchesSent": m.jni_batches_sent,
            "jniEventsSent": m.jni_events_sent,
            "criticalLen": m.critical_len,
            "normalLen": m.normal_len,
            "mergeLen": m.merge_len,
            "bulkLen": m.bulk_len,
            "bulkPaused": m.bulk_paused,
            "bulkPauses": m.bulk_pauses,
        })
        .to_string()
    }

    /// Emits a bridge diagnostic log line both to logcat and the JVM UI console.
    pub fn emit_log(&self, message: impl AsRef<str>) {
        let msg = message.as_ref();
        log::info!("[WuppRust] {msg}");
        self.emit_json(
            "BRIDGE_LOG",
            serde_json::json!({
                "level": "INFO",
                "module": "Rust",
                "msg": msg,
            }),
        );
    }

    pub fn try_begin_download(&self, message_id: &str) -> bool {
        if message_id.is_empty() {
            return false;
        }
        let mut guard = self
            .download_inflight
            .lock()
            .unwrap_or_else(|e| e.into_inner());
        guard.insert(message_id.to_string())
    }

    /// Whether a download of this item is still running (or waiting for its turn).
    pub fn is_download_in_flight(&self, message_id: &str) -> bool {
        self.download_inflight
            .lock()
            .unwrap_or_else(|e| e.into_inner())
            .contains(message_id)
    }

    pub fn finish_download(&self, message_id: &str) {
        let mut guard = self
            .download_inflight
            .lock()
            .unwrap_or_else(|e| e.into_inner());
        guard.remove(message_id);
    }

    pub fn mark_wanted_media(&self, message_id: &str) {
        if message_id.is_empty() {
            return;
        }
        let mut guard = self
            .wanted_media_ids
            .lock()
            .unwrap_or_else(|e| e.into_inner());
        if guard.len() > 2048 {
            guard.clear();
        }
        guard.insert(message_id.to_string());
    }

    pub fn take_wanted_media(&self, message_id: &str) -> bool {
        if message_id.is_empty() {
            return false;
        }
        let mut guard = self
            .wanted_media_ids
            .lock()
            .unwrap_or_else(|e| e.into_inner());
        guard.remove(message_id)
    }

    pub fn should_throttle_peer_media_req(&self, key: &str, now_ms: i64, cooldown_ms: i64) -> bool {
        if key.is_empty() {
            return true;
        }
        let mut guard = self
            .peer_media_req_ms
            .lock()
            .unwrap_or_else(|e| e.into_inner());
        if let Some(&prev) = guard.get(key) {
            if now_ms.saturating_sub(prev) < cooldown_ms {
                return true;
            }
        }
        if guard.len() > 1024 {
            guard.retain(|_, ts| now_ms.saturating_sub(*ts) < cooldown_ms);
            if guard.len() > 1024 {
                guard.clear();
            }
        }
        guard.insert(key.to_string(), now_ms);
        false
    }

    /// Forgets a cooldown entry, so the next request for `key` isn't throttled. Used when the
    /// request that started the cooldown failed.
    pub fn clear_peer_media_req(&self, key: &str) {
        self.peer_media_req_ms
            .lock()
            .unwrap_or_else(|e| e.into_inner())
            .remove(key);
    }

    pub fn is_rate_limited(&self) -> bool {
        self.rate_limit_until_unix.load(Ordering::Relaxed) > now_secs()
    }

    pub fn trip_rate_limit(&self, cooldown_secs: i64) {
        let secs = cooldown_secs.max(15);
        let until = now_secs().saturating_add(secs);
        let prev = self.rate_limit_until_unix.fetch_max(until, Ordering::SeqCst);
        if prev < until {
            self.emit_log(format!("Rate limit backoff active for {secs}s"));
        }
    }
}

pub fn is_express_media_download(msg_type: &str, is_historical: bool, user_express: bool) -> bool {
    !is_historical
        && (user_express
            || msg_type.eq_ignore_ascii_case("PTT")
            || msg_type.eq_ignore_ascii_case("AUDIO")
            // Stickers are a few KB; they should never wait behind big photos and videos.
            || msg_type.eq_ignore_ascii_case("STICKER"))
}

pub fn jitter_ms(min_ms: u64, max_ms: u64) -> Duration {
    if max_ms <= min_ms {
        return Duration::from_millis(min_ms);
    }
    static JITTER_CTR: AtomicU64 = AtomicU64::new(1);
    let nanos = SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|d| d.subsec_nanos() as u64)
        .unwrap_or(0);
    let seq = JITTER_CTR.fetch_add(1, Ordering::Relaxed);
    let mut x = nanos ^ seq.wrapping_mul(0x9E3779B97F4A7C15);
    x ^= x >> 30;
    x = x.wrapping_mul(0xBF58476D1CE4E5B9);
    x ^= x >> 27;
    x = x.wrapping_mul(0x94D049BB133111EB);
    x ^= x >> 31;
    let span = max_ms - min_ms + 1;
    Duration::from_millis(min_ms + (x % span))
}

pub fn looks_like_rate_limit_error(err: &str) -> bool {
    let low = err.to_ascii_lowercase();
    low.contains("429")
        || low.contains("503")
        || low.contains("rate")
        || low.contains("too many")
        || low.contains("overlimit")
        || low.contains("throttl")
}

pub fn now_secs() -> i64 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|d| d.as_secs() as i64)
        .unwrap_or(0)
}

pub fn now_millis() -> i64 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|d| d.as_millis() as i64)
        .unwrap_or(0)
}

/// Extracts the chat/contact coalescing key for `Merge`-lane events (`PRESENCE`, `CHAT_PRESENCE`)
/// directly from the JSON value before serialization (zero extra parsing).
pub(crate) fn extract_merge_chat_key(event_type: &str, payload: &serde_json::Value) -> Option<String> {
    let field = |name: &str| payload.get(name)?.as_str().map(str::trim).filter(|s| !s.is_empty());
    match event_type {
        "PRESENCE" => field("jid").or_else(|| field("altJid")).map(str::to_owned),
        // Typing is per person: in a group, one member's "paused" must never overwrite another
        // member's "composing", so the key is chat + sender. 1:1 chats have one sender anyway.
        "CHAT_PRESENCE" => {
            let chat = field("chatJid").or_else(|| field("altChatJid"))?;
            match field("senderJid").or_else(|| field("altSenderJid")) {
                Some(sender) => Some(format!("{chat}|{sender}")),
                None => Some(chat.to_owned()),
            }
        }
        // Only the latest progress of each upload matters (Part A6.5).
        "UPLOAD_PROGRESS" => field("uploadKey").map(|k| format!("upload|{k}")),
        _ => field("chatJid")
            .or_else(|| field("jid"))
            .or_else(|| field("altChatJid"))
            .or_else(|| field("altJid"))
            .map(str::to_owned),
    }
}

fn dispatch_event_to_jvm(runtime: &BridgeRuntime, env: &mut jni::JNIEnv<'_>, event: &QueuedEvent) {
    let cb_opt = runtime
        .callback
        .read()
        .unwrap_or_else(|e| e.into_inner())
        .clone();
    let Some(cb_ref) = cb_opt else {
        return;
    };

    let res: jni::errors::Result<()> = env.with_local_frame(16, |env| {
        let j_type = env.new_string(event.event_type.as_ref())?;
        let j_payload = env.new_string(&event.payload_json)?;
        let obj: &JObject = cb_ref.as_obj();
        env.call_method(
            obj,
            "onJsonEvent",
            "(Ljava/lang/String;Ljava/lang/String;)V",
            &[JValue::Object(&j_type), JValue::Object(&j_payload)],
        )?;
        Ok(())
    });

    if let Err(err) = res {
        let _ = env.exception_clear();
        log::error!("JNI callback error on {}: {err}", event.event_type);
    }
}

fn dispatch_batch_to_jvm(
    runtime: &BridgeRuntime,
    env: &mut jni::JNIEnv<'_>,
    batch: &[QueuedEvent],
) {
    if batch.is_empty() {
        return;
    }
    if batch.len() == 1 {
        dispatch_event_to_jvm(runtime, env, &batch[0]);
        return;
    }

    let cb_opt = runtime
        .callback
        .read()
        .unwrap_or_else(|e| e.into_inner())
        .clone();
    let Some(cb_ref) = cb_opt else {
        return;
    };

    let batch_json = encode_event_batch_json(batch);
    let res: jni::errors::Result<()> = env.with_local_frame(16, |env| {
        let j_batch = env.new_string(&batch_json)?;
        let obj: &JObject = cb_ref.as_obj();
        env.call_method(
            obj,
            "onJsonEventBatch",
            "(Ljava/lang/String;)V",
            &[JValue::Object(&j_batch)],
        )?;
        Ok(())
    });

    if let Err(err) = res {
        let _ = env.exception_clear();
        log::error!(
            "JNI batch callback error ({} events): {err}; falling back to single dispatch",
            batch.len()
        );
        for ev in batch {
            dispatch_event_to_jvm(runtime, env, ev);
        }
    }
}

fn pump_events(runtime: Arc<BridgeRuntime>, queue: Arc<EventLaneQueue>) {
    let mut env = match runtime.jvm.attach_current_thread_permanently() {
        Ok(env) => env,
        Err(e) => {
            log::error!("Failed to permanently attach JNI event pump thread: {e}");
            return;
        }
    };

    let batch_cfg = BatchConfig::default();
    while queue
        .run_batched_drain_round(batch_cfg, |batch| {
            dispatch_batch_to_jvm(&runtime, &mut env, batch);
        })
        .is_some()
    {}
}

#[cfg(test)]
mod tests {
    use super::{extract_merge_chat_key, is_express_media_download};

    #[test]
    fn live_voice_notes_and_user_requests_use_express_lane() {
        assert!(is_express_media_download("PTT", false, false));
        assert!(is_express_media_download("AUDIO", false, false));
        assert!(is_express_media_download("IMAGE", false, true));
        assert!(!is_express_media_download("IMAGE", false, false));
        assert!(!is_express_media_download("PTT", true, false));
        assert!(is_express_media_download("STICKER", false, false));
        assert!(!is_express_media_download("STICKER", true, false));
    }

    #[test]
    fn upload_progress_keeps_only_the_latest_per_upload() {
        let a = crate::upload_progress::progress_payload("image:aa", &["M1".into()], 10, 100);
        let b = crate::upload_progress::progress_payload("image:bb", &["M2".into()], 10, 100);
        assert_eq!(
            extract_merge_chat_key("UPLOAD_PROGRESS", &a).as_deref(),
            Some("upload|image:aa")
        );
        assert_ne!(
            extract_merge_chat_key("UPLOAD_PROGRESS", &a),
            extract_merge_chat_key("UPLOAD_PROGRESS", &b)
        );
        assert_eq!(
            crate::event_lanes::lane_for_event("UPLOAD_PROGRESS"),
            crate::event_lanes::EventLane::Merge
        );
    }

    #[test]
    fn merge_chat_key_extracts_jid_and_chat_jid_with_fallbacks() {
        let key = |e: &str, v: serde_json::Value| extract_merge_chat_key(e, &v);

        let p = serde_json::json!({ "jid": "111@s.whatsapp.net", "altJid": "222@lid" });
        assert_eq!(key("PRESENCE", p).as_deref(), Some("111@s.whatsapp.net"));

        let p_alt = serde_json::json!({ "jid": "", "altJid": "222@lid" });
        assert_eq!(key("PRESENCE", p_alt).as_deref(), Some("222@lid"));

        let cp = serde_json::json!({ "chatJid": "grp@g.us", "senderJid": "111@s.whatsapp.net" });
        assert_eq!(
            key("CHAT_PRESENCE", cp).as_deref(),
            Some("grp@g.us|111@s.whatsapp.net")
        );

        let cp_alt = serde_json::json!({ "chatJid": "   ", "altChatJid": "333@s.whatsapp.net" });
        assert_eq!(key("CHAT_PRESENCE", cp_alt).as_deref(), Some("333@s.whatsapp.net"));

        let cp_alt_sender = serde_json::json!({
            "chatJid": "grp@g.us", "senderJid": "", "altSenderJid": "444@lid"
        });
        assert_eq!(key("CHAT_PRESENCE", cp_alt_sender).as_deref(), Some("grp@g.us|444@lid"));

        let empty = serde_json::json!({});
        assert_eq!(key("PRESENCE", empty), None);
    }

    #[test]
    fn group_typing_from_two_members_never_coalesces() {
        use crate::event_lanes::{EnqueueOutcome, EventLane, EventLaneQueue, LaneCapacities};
        use std::borrow::Cow;

        let q = EventLaneQueue::new(LaneCapacities::default());
        let alice = serde_json::json!({
            "chatJid": "grp@g.us", "senderJid": "alice@s.whatsapp.net", "state": "composing"
        });
        let bob = serde_json::json!({
            "chatJid": "grp@g.us", "senderJid": "bob@s.whatsapp.net", "state": "paused"
        });
        let alice_again = serde_json::json!({
            "chatJid": "grp@g.us", "senderJid": "alice@s.whatsapp.net", "state": "paused"
        });
        for (payload, expected) in [
            (&alice, EnqueueOutcome::Enqueued),
            (&bob, EnqueueOutcome::Enqueued),
            (&alice_again, EnqueueOutcome::Coalesced),
        ] {
            let k = extract_merge_chat_key("CHAT_PRESENCE", payload);
            let out = q.try_enqueue(
                EventLane::Merge,
                Cow::Borrowed("CHAT_PRESENCE"),
                payload.to_string(),
                k.as_deref(),
            );
            assert_eq!(out, expected);
        }
        assert_eq!(q.metrics_snapshot().merge_len, 2);
    }
}
