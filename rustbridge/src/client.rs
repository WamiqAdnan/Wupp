use std::path::Path;
use std::sync::atomic::Ordering;
use std::sync::Arc;
use std::time::Duration;

use whatsapp_rust::bot::Bot;
use whatsapp_rust::features::{PresencePolicy, PresenceStatus};
use whatsapp_rust::pair_code::PairCodeOptions;
use whatsapp_rust::runtime_impl::TokioRuntime;
use whatsapp_rust::store::{SqliteDatabase, SqliteDatabaseConfig};
use whatsapp_rust::wacore::client_profile::ClientProfile;
use whatsapp_rust::wacore::store::DevicePropsOverride;
use whatsapp_rust::wacore::time::{Clock, GlobalClock};
use whatsapp_rust::waproto::whatsapp::device_props::{AppVersion, PlatformType};
use whatsapp_rust::{ClockedRuntime, Runtime};

use crate::android_http::AndroidNativeHttpClient;
use crate::events::handle_sdk_event;
use crate::jid_helpers::canonical_jid_str;
use crate::meta_db::{init_storage, reset_stale_web_version_cache};
use crate::mobile_companion::{
    load_android_companion_config, prepare_mobile_companion_session, CompanionPrepareOutcome,
    WHATSAPP_MOBILE_TCP_HOST, WHATSAPP_MOBILE_TCP_PORT_FALLBACK, WHATSAPP_MOBILE_TCP_PORT_PRIMARY,
};
use crate::runtime::{now_millis, now_secs, BridgeRuntime, ConnectionMode};
use crate::voip_net::ResilientRelayDialer;

/// Opens `filesDir/wa_rust.db`, initializes bridge metadata tables, builds either the Standard
/// WhatsApp Web `Bot` (default) or the isolated Native Android Companion `Bot` via upstream
/// `MobileCompanionSession` (only when `filesDir/android_companion_mode.json` has `"enabled": true`),
/// and spawns the event/socket loop.
/// The engine's default HTTP client, with media uploads counted for the bubble's progress ring
/// (Part A6.5). Everything else goes through unchanged.
fn tracked_ureq() -> crate::upload_progress::TrackedHttp {
    crate::upload_progress::TrackedHttp::new(Arc::new(whatsapp_rust::http::UreqHttpClient::new()))
}

pub async fn init_client(runtime: Arc<BridgeRuntime>, files_dir: String) -> Result<(), String> {
    if runtime.client_arc().is_some() {
        if runtime.runner_alive.load(Ordering::Acquire) {
            return Ok(());
        }
        shutdown_client(&runtime).await;
    }

    *runtime.files_dir.write().unwrap_or_else(|e| e.into_inner()) = files_dir.clone();

    let db_path = Path::new(&files_dir).join("wa_rust.db");
    let db_url = db_path.to_string_lossy().into_owned();
    let db = SqliteDatabase::open(&db_url, SqliteDatabaseConfig::default().with_read_pool_size(1))
        .await
        .map_err(|e| format!("failed to open SQLite store {db_url}: {e}"))?;

    let android_companion = load_android_companion_config(&files_dir);
    let use_android_http = android_companion.is_some() && runtime.has_http_bridge_class();
    let rt_events = Arc::clone(&runtime);
    let mut prepare_outcome: Option<CompanionPrepareOutcome> = None;

    let bot = if let Some(ref cfg) = android_companion {
        let clock: Arc<dyn Clock> = Arc::new(GlobalClock);
        let backend = Arc::new(db.store(1).with_clock(Arc::clone(&clock)));
        let shared = backend.shared();
        init_storage(&files_dir, &shared).await?;
        *runtime.shared_db.write().unwrap_or_else(|e| e.into_inner()) = Some(shared);
        let _ = runtime.replay_unacked_journal_events().await;

        let (session, outcome) =
            prepare_mobile_companion_session(Arc::clone(&backend), cfg, &*clock).await?;
        prepare_outcome = Some(outcome);

        let clocked_runtime: Arc<dyn Runtime> = Arc::new(ClockedRuntime::new(
            Arc::new(TokioRuntime),
            Arc::clone(&clock),
        ));
        let tcp_factory = cfg.build_tcp_transport_factory(Arc::clone(&clocked_runtime))?;

        let base_builder = Bot::builder()
            .with_backend_arc(backend)
            .with_runtime_arc(clocked_runtime)
            .with_presence_policy(PresencePolicy::Manual)
            .with_mobile_companion_session(session, tcp_factory);

        if use_android_http {
            base_builder
                .with_http_client(AndroidNativeHttpClient::new(Arc::clone(&runtime)))
                .on_event(move |event, client| {
                    let rt_clone = Arc::clone(&rt_events);
                    async move {
                        handle_sdk_event(rt_clone, event, client).await;
                    }
                })
                .build()
                .await
                .map_err(|e| format!("failed to build Android companion bot: {e}"))?
        } else {
            base_builder
                .with_http_client(tracked_ureq())
                .on_event(move |event, client| {
                    let rt_clone = Arc::clone(&rt_events);
                    async move {
                        handle_sdk_event(rt_clone, event, client).await;
                    }
                })
                .build()
                .await
                .map_err(|e| format!("failed to build Android companion bot: {e}"))?
        }
    } else {
        let backend = db.store(1);
        let shared = backend.shared();
        init_storage(&files_dir, &shared).await?;
        *runtime.shared_db.write().unwrap_or_else(|e| e.into_inner()) = Some(shared);
        let _ = runtime.replay_unacked_journal_events().await;

        if let Some(shared_arc) = runtime.shared_db_arc()
            && let Ok(true) = reset_stale_web_version_cache(&shared_arc, false).await
        {
            runtime.emit_log("[DIAG] WEB_VERSION_CACHE_HEALED reason=non_web_version_in_store");
        }

        let mut device_os_ver = AppVersion::default();
        device_os_ver.primary = Some(10);
        device_os_ver.secondary = Some(0);
        device_os_ver.tertiary = Some(0);
        Bot::builder()
            .with_backend(backend)
            .with_http_client(tracked_ureq())
            .with_presence_policy(PresencePolicy::Manual)
            .with_device_props(
                DevicePropsOverride::new()
                    .with_os("Windows")
                    .with_version(device_os_ver)
                    .with_platform_type(PlatformType::CHROME),
            )
            .on_event(move |event, client| {
                let rt_clone = Arc::clone(&rt_events);
                async move {
                    handle_sdk_event(rt_clone, event, client).await;
                }
            })
            .build()
            .await
            .map_err(|e| format!("failed to build whatsapp bot: {e}"))?
    };

    let client = bot.client();
    // Calls ride out short network drops instead of hanging up (see `voip_net`).
    client.set_relay_datagram_dialer(Arc::new(ResilientRelayDialer::new(Arc::new(|reconnecting| {
        if let Some(rt) = BridgeRuntime::get() {
            rt.emit_json("CALL_NETWORK", serde_json::json!({ "reconnecting": reconnecting }));
        }
    }))));
    let snap = client.persistence_manager().get_device_snapshot();
    let is_logged_in = snap.pn.is_some() || snap.lid.is_some();
    let device_slot = snap.pn.as_ref().map(|j| j.device).unwrap_or(0);
    let is_android_mode = android_companion.is_some();
    if let Some(ref cfg) = android_companion {
        let app_ver_str = cfg.app_version_string();
        *runtime
            .active_mode
            .write()
            .unwrap_or_else(|e| e.into_inner()) = ConnectionMode::AndroidCompanion;
        *runtime
            .android_media_ua
            .write()
            .unwrap_or_else(|e| e.into_inner()) = Some(cfg.media_user_agent.clone());
        *runtime
            .android_app_version
            .write()
            .unwrap_or_else(|e| e.into_inner()) = Some(app_ver_str.clone());
        let phone_id_prefix: String = cfg.phone_id.chars().take(8).collect();
        let http_stack = if use_android_http {
            "ANDROID_BORINGSSL"
        } else {
            "RUSTLS_FALLBACK"
        };
        let store_state = match prepare_outcome {
            Some(CompanionPrepareOutcome::ProvisionedFresh) => "provisioned_fresh",
            Some(CompanionPrepareOutcome::RestoredNative) => "restored_native",
            Some(CompanionPrepareOutcome::MigratedLegacy { paired }) => {
                if paired {
                    "migrated_legacy_paired"
                } else {
                    "migrated_legacy_unpaired"
                }
            }
            None => "unknown",
        };
        runtime.emit_log(format!(
            "[DIAG] INIT mode=NATIVE_MOBILE_COMPANION_XX host={WHATSAPP_MOBILE_TCP_HOST}:{WHATSAPP_MOBILE_TCP_PORT_PRIMARY}|{WHATSAPP_MOBILE_TCP_PORT_FALLBACK} version={app_ver_str} os=Android/{} build={} device={}/{} board={} mcc={} mnc={} http={http_stack} store={store_state} phoneId={phone_id_prefix}... loggedIn={is_logged_in} deviceSlot={device_slot}",
            cfg.os_version,
            cfg.os_build_number,
            cfg.manufacturer,
            cfg.device,
            cfg.device_board.as_deref().unwrap_or("-"),
            cfg.mcc,
            cfg.mnc,
        ));
    } else {
        *runtime
            .active_mode
            .write()
            .unwrap_or_else(|e| e.into_inner()) = ConnectionMode::Web;
        *runtime
            .android_media_ua
            .write()
            .unwrap_or_else(|e| e.into_inner()) = None;
        *runtime
            .android_app_version
            .write()
            .unwrap_or_else(|e| e.into_inner()) = None;
        let mut profile = ClientProfile::web();
        profile.os_version = "10.0.0".to_string();
        client.set_client_profile(profile).await;
        runtime.emit_log(format!(
            "[DIAG] INIT mode=WEB_COMPANION_WS loggedIn={is_logged_in} deviceSlot={device_slot}"
        ));
    }

    runtime.logged_in.store(is_logged_in, Ordering::SeqCst);
    runtime.set_handshake_stage(if is_logged_in {
        "INIT_RESTORE"
    } else {
        "INIT_UNLINKED"
    });
    let own_jid = snap
        .pn
        .as_ref()
        .map(|j| canonical_jid_str(&j.to_string()))
        .or_else(|| snap.lid.as_ref().map(|j| canonical_jid_str(&j.to_string())))
        .unwrap_or_default();

    runtime.terminal_stop.store(false, Ordering::SeqCst);
    runtime.rate_limit_until_unix.store(0, Ordering::SeqCst);
    runtime.shutting_down.store(false, Ordering::SeqCst);
    runtime.bump_session_gen();
    runtime.runner_alive.store(true, Ordering::SeqCst);
    runtime.last_init_ms.store(now_millis(), Ordering::SeqCst);
    *runtime.client.write().unwrap_or_else(|e| e.into_inner()) = Some(Arc::clone(&client));

    let handle = bot.spawn();

    let rt_watch = Arc::clone(&runtime);
    let client_watch = Arc::clone(&client);
    let join_handle = runtime.rt.spawn(async move {
        let reason = handle.await;
        if rt_watch.is_current_client(&client_watch) {
            rt_watch.runner_alive.store(false, Ordering::SeqCst);
            rt_watch.connected.store(false, Ordering::SeqCst);
        }
        rt_watch.emit_log(format!("Bot runner exited: {reason:?}"));
    });

    *runtime.bot_abort.write().unwrap_or_else(|e| e.into_inner()) = Some(join_handle.abort_handle());
    runtime.emit_json_async(
        "ENGINE_READY",
        serde_json::json!({
            "ready": true,
            "isLoggedIn": is_logged_in,
            "ownJid": own_jid,
            "isAndroidCompanion": is_android_mode,
        }),
    ).await;
    runtime.emit_log("Rust whatsapp-rust client initialized");
    Ok(())
}

pub async fn connect_client(runtime: &BridgeRuntime) -> Result<(), String> {
    if runtime.terminal_stop.load(Ordering::Acquire) {
        return Err("session halted by server verdict — re-link or update client".into());
    }
    let until = runtime.rate_limit_until_unix.load(Ordering::Acquire);
    if until > 0 && now_secs() < until {
        return Err("rate limited — waiting out server backoff".into());
    }
    if !runtime.runner_alive.load(Ordering::Acquire) {
        return Err("bot runner exited — reinitialize required".into());
    }
    let client = runtime
        .client_arc()
        .ok_or_else(|| "client not initialized".to_string())?;
    client.resume();
    let elapsed_since_init = now_millis().saturating_sub(runtime.last_init_ms.load(Ordering::Acquire));
    if !client.is_socket_connected() && elapsed_since_init >= 4_000 {
        client.reconnect_immediately().await;
    }
    Ok(())
}

pub async fn disconnect_client(runtime: &BridgeRuntime) {
    if let Some(client) = runtime.client_arc() {
        client.pause().await;
    }
    runtime.connected.store(false, Ordering::SeqCst);
}

/// Cleanly logs out the current linked session on WhatsApp servers (bounded by a short timeout)
/// and shuts down the active Bot so the account can re-link cleanly.
/// Marks `shutting_down = true` and bumps `session_gen` BEFORE calling `client.logout()` so
/// queued background tasks halt immediately and voluntary `Event::LoggedOut` cannot race.
pub async fn logout_client(runtime: &BridgeRuntime) {
    runtime.shutting_down.store(true, Ordering::SeqCst);
    runtime.bump_session_gen();
    if let Some(client) = runtime.client_arc() {
        match tokio::time::timeout(Duration::from_secs(4), client.logout()).await {
            Ok(report) => {
                runtime.emit_log(format!(
                    "[DIAG] LOGOUT_RESULT deregistration={:?}",
                    report.deregistration
                ));
            }
            Err(_) => {
                runtime.emit_log("[DIAG] LOGOUT_RESULT timeout_after_4s");
            }
        }
    }
    shutdown_client(runtime).await;
}

/// Opens a superseded session directory (e.g. an old Standard Web `wa_rust.db` moved aside after
/// the same account successfully linked in Android View Once mode) in a standalone temporary Bot,
/// briefly connects, sends WhatsApp's `RemoveCompanionDevice` logout IQ so the old device slot is
/// deregistered on WhatsApp's backend, and shuts the temporary client down without touching the
/// active `BridgeRuntime` client or emitting any UI events.
pub async fn logout_session_at_dir(runtime: &BridgeRuntime, session_dir: String) -> bool {
    let trimmed = session_dir.trim();
    if trimmed.is_empty() {
        return true;
    }
    let db_path = Path::new(trimmed).join("wa_rust.db");
    if !db_path.exists() {
        return true;
    }
    let db_url = db_path.to_string_lossy().into_owned();
    let db = match SqliteDatabase::open(
        &db_url,
        SqliteDatabaseConfig::default().with_read_pool_size(1),
    )
    .await
    {
        Ok(db) => db,
        Err(e) => {
            runtime.emit_log(format!(
                "[DIAG] BACKEND_LOGOUT open_failed err={e}"
            ));
            return false;
        }
    };
    let android_companion = load_android_companion_config(trimmed);

    enum TempReady {
        Connected,
        AlreadyLoggedOut,
        Failed,
    }
    let (ready_tx, ready_rx) = tokio::sync::oneshot::channel::<TempReady>();
    let ready_tx = Arc::new(std::sync::Mutex::new(Some(ready_tx)));
    let on_temp_event = move |event: Arc<whatsapp_rust::types::events::Event>,
                              _client: Arc<whatsapp_rust::client::Client>| {
        let tx_arc = Arc::clone(&ready_tx);
        async move {
            let signal = match &*event {
                whatsapp_rust::types::events::Event::Connected(_) => Some(TempReady::Connected),
                whatsapp_rust::types::events::Event::LoggedOut(_) => {
                    Some(TempReady::AlreadyLoggedOut)
                }
                whatsapp_rust::types::events::Event::ConnectFailure(cf) => {
                    if cf.reason.is_logged_out() {
                        Some(TempReady::AlreadyLoggedOut)
                    } else if !cf.reason.should_reconnect() {
                        Some(TempReady::Failed)
                    } else {
                        None
                    }
                }
                _ => None,
            };
            if let Some(sig) = signal
                && let Some(tx) = tx_arc.lock().unwrap_or_else(|e| e.into_inner()).take()
            {
                let _ = tx.send(sig);
            }
        }
    };

    let bot_res = if let Some(ref cfg) = android_companion {
        use whatsapp_rust::wacore::store::traits::DeviceStore as _;
        let clock: Arc<dyn Clock> = Arc::new(GlobalClock);
        let backend = Arc::new(db.store(1).with_clock(Arc::clone(&clock)));
        match backend.load().await {
            Ok(Some(existing)) if existing.pn.is_some() || existing.lid.is_some() => {}
            Ok(_) => return true,
            Err(e) => {
                runtime.emit_log(format!(
                    "[DIAG] BACKEND_LOGOUT load_failed err={e}"
                ));
                return false;
            }
        }
        let session = match prepare_mobile_companion_session(Arc::clone(&backend), cfg, &*clock).await {
            Ok((session, _)) => session,
            Err(e) => {
                runtime.emit_log(format!(
                    "[DIAG] BACKEND_LOGOUT android_cfg_failed err={e}"
                ));
                return false;
            }
        };
        let clocked_runtime: Arc<dyn Runtime> = Arc::new(ClockedRuntime::new(
            Arc::new(TokioRuntime),
            Arc::clone(&clock),
        ));
        let tcp_factory = match cfg.build_tcp_transport_factory(Arc::clone(&clocked_runtime)) {
            Ok(factory) => factory,
            Err(e) => {
                runtime.emit_log(format!(
                    "[DIAG] BACKEND_LOGOUT tcp_factory_failed err={e}"
                ));
                return false;
            }
        };
        Bot::builder()
            .with_backend_arc(backend)
            .with_runtime_arc(clocked_runtime)
            .with_presence_policy(PresencePolicy::Manual)
            .with_mobile_companion_session(session, tcp_factory)
            .on_event(on_temp_event)
            .build()
            .await
    } else {
        let backend = db.store(1);
        let mut device_os_ver = AppVersion::default();
        device_os_ver.primary = Some(10);
        device_os_ver.secondary = Some(0);
        device_os_ver.tertiary = Some(0);
        Bot::builder()
            .with_backend(backend)
            .with_http_client(tracked_ureq())
            .with_presence_policy(PresencePolicy::Manual)
            .with_device_props(
                DevicePropsOverride::new()
                    .with_os("Windows")
                    .with_version(device_os_ver)
                    .with_platform_type(PlatformType::CHROME),
            )
            .on_event(on_temp_event)
            .build()
            .await
    };

    let bot = match bot_res {
        Ok(b) => b,
        Err(e) => {
            runtime.emit_log(format!("[DIAG] BACKEND_LOGOUT build_failed err={e}"));
            return false;
        }
    };

    let temp_client = bot.client();
    let snap = temp_client.persistence_manager().get_device_snapshot();
    if snap.pn.is_none() && snap.lid.is_none() {
        let _ = tokio::time::timeout(Duration::from_secs(2), temp_client.shutdown()).await;
        return true;
    }
    if android_companion.is_none() {
        let mut profile = ClientProfile::web();
        profile.os_version = "10.0.0".to_string();
        temp_client.set_client_profile(profile).await;
    }

    let device_slot = snap.pn.as_ref().map(|j| j.device).unwrap_or(0);
    let handle = bot.spawn();
    let result = match tokio::time::timeout(Duration::from_secs(12), ready_rx).await {
        Ok(Ok(TempReady::Connected)) => {
            match tokio::time::timeout(Duration::from_secs(6), temp_client.logout()).await {
                Ok(report) => {
                    runtime.emit_log(format!(
                        "[DIAG] BACKEND_LOGOUT_RESULT oldDeviceSlot={device_slot} deregistration={:?}",
                        report.deregistration
                    ));
                    true
                }
                Err(_) => {
                    runtime.emit_log(format!(
                        "[DIAG] BACKEND_LOGOUT_RESULT oldDeviceSlot={device_slot} logout_timeout_6s"
                    ));
                    false
                }
            }
        }
        Ok(Ok(TempReady::AlreadyLoggedOut)) => {
            runtime.emit_log(format!(
                "[DIAG] BACKEND_LOGOUT_RESULT oldDeviceSlot={device_slot} already_logged_out"
            ));
            true
        }
        Ok(Ok(TempReady::Failed)) => {
            runtime.emit_log(format!(
                "[DIAG] BACKEND_LOGOUT_RESULT oldDeviceSlot={device_slot} connect_failed"
            ));
            false
        }
        Ok(Err(_)) | Err(_) => {
            runtime.emit_log(format!(
                "[DIAG] BACKEND_LOGOUT_RESULT oldDeviceSlot={device_slot} connect_timeout_12s"
            ));
            false
        }
    };

    let _ = tokio::time::timeout(Duration::from_secs(2), temp_client.shutdown()).await;
    handle.abort();
    result
}

/// Cleanly halts the active account's Bot loop and releases SQLite handles + mode state so another
/// account directory or connection mode can be opened cleanly inside the same process.
pub async fn shutdown_client(runtime: &BridgeRuntime) {
    runtime.shutting_down.store(true, Ordering::SeqCst);
    runtime.bump_session_gen();
    runtime.runner_alive.store(false, Ordering::SeqCst);
    runtime.last_init_ms.store(0, Ordering::SeqCst);
    if let Some(abort) = runtime
        .bot_abort
        .write()
        .unwrap_or_else(|e| e.into_inner())
        .take()
    {
        abort.abort();
    }
    let taken_client = runtime
        .client
        .write()
        .unwrap_or_else(|e| e.into_inner())
        .take();
    if let Some(client) = taken_client {
        let _ = tokio::time::timeout(Duration::from_secs(2), client.shutdown()).await;
    }
    let _ = runtime
        .shared_db
        .write()
        .unwrap_or_else(|e| e.into_inner())
        .take();
    *runtime.files_dir.write().unwrap_or_else(|e| e.into_inner()) = String::new();
    *runtime
        .active_mode
        .write()
        .unwrap_or_else(|e| e.into_inner()) = ConnectionMode::Web;
    *runtime
        .android_media_ua
        .write()
        .unwrap_or_else(|e| e.into_inner()) = None;
    *runtime
        .android_app_version
        .write()
        .unwrap_or_else(|e| e.into_inner()) = None;
    runtime.voip.clear_all();
    runtime.connected.store(false, Ordering::SeqCst);
    runtime.logged_in.store(false, Ordering::SeqCst);
    runtime.terminal_stop.store(false, Ordering::SeqCst);
    runtime.rate_limit_until_unix.store(0, Ordering::SeqCst);
    runtime.contact_sync_active.store(false, Ordering::SeqCst);
    runtime.last_sync_unix.store(0, Ordering::SeqCst);
    runtime.last_verify_unix.store(0, Ordering::SeqCst);
    runtime
        .download_inflight
        .lock()
        .unwrap_or_else(|e| e.into_inner())
        .clear();
    runtime
        .wanted_media_ids
        .lock()
        .unwrap_or_else(|e| e.into_inner())
        .clear();
    runtime
        .peer_media_req_ms
        .lock()
        .unwrap_or_else(|e| e.into_inner())
        .clear();
    runtime
        .chat_ephemeral
        .write()
        .unwrap_or_else(|e| e.into_inner())
        .clear();
    runtime
        .chat_auto_dl
        .write()
        .unwrap_or_else(|e| e.into_inner())
        .clear();
}

pub async fn reset_socket(runtime: &BridgeRuntime) {
    if runtime.terminal_stop.load(Ordering::Acquire)
        || !runtime.runner_alive.load(Ordering::Acquire)
    {
        return;
    }
    let until = runtime.rate_limit_until_unix.load(Ordering::Acquire);
    if until > 0 && now_secs() < until {
        return;
    }
    let elapsed_since_init = now_millis().saturating_sub(runtime.last_init_ms.load(Ordering::Acquire));
    if elapsed_since_init < 4_000 {
        return;
    }
    if let Some(client) = runtime.client_arc() {
        if client.is_socket_connected() {
            return;
        }
        client.resume();
        client.reconnect_immediately().await;
    }
}

/// Shortest gap between two network-switch reconnects, so a flapping Wi-Fi or VPN can never turn
/// into a reconnect storm.
const NETWORK_SWITCH_RECONNECT_GAP_MS: i64 = 20_000;

/// Whether a network-switch reconnect may run now. Pure, so the guards can be tested without a
/// client.
pub(crate) fn may_reconnect_after_network_switch(
    now_ms: i64,
    last_switch_ms: i64,
    last_init_ms: i64,
    socket_connected: bool,
    call_active: bool,
) -> bool {
    socket_connected
        && !call_active
        && now_ms.saturating_sub(last_init_ms) >= 4_000
        && (last_switch_ms <= 0 || now_ms.saturating_sub(last_switch_ms) >= NETWORK_SWITCH_RECONNECT_GAP_MS)
}

/// The phone moved its default network (Wi-Fi to mobile data, or back, or a VPN came up). A socket
/// opened on the old network can stay "connected" while nothing reaches it, until the engine's
/// keepalive gives up on it, which can take up to about a minute. Reconnect on the new network now,
/// as the official app does. The old socket would have died anyway, so this doesn't add
/// reconnects, it only makes the one that was coming happen sooner.
///
/// Only acts on a live socket: a socket that is already down is [`reset_socket`]'s job. Never runs
/// during a call (its signalling uses this connection), while rate limited, right after init, or
/// within [`NETWORK_SWITCH_RECONNECT_GAP_MS`] of the last one. Returns whether it reconnected.
pub async fn reconnect_after_network_switch(runtime: &BridgeRuntime) -> bool {
    if runtime.terminal_stop.load(Ordering::Acquire)
        || !runtime.is_authenticated_now()
        || runtime.is_rate_limited()
    {
        return false;
    }
    let Some(client) = runtime.client_arc() else {
        return false;
    };
    let now = now_millis();
    let last = runtime.last_network_switch_ms.load(Ordering::Acquire);
    if !may_reconnect_after_network_switch(
        now,
        last,
        runtime.last_init_ms.load(Ordering::Acquire),
        client.is_socket_connected(),
        runtime.voip.has_active_call(),
    ) {
        return false;
    }
    // Claim the slot, so two callbacks for the same switch can't both reconnect.
    if runtime
        .last_network_switch_ms
        .compare_exchange(last, now, Ordering::AcqRel, Ordering::Acquire)
        .is_err()
    {
        return false;
    }
    runtime.emit_log("[DIAG] default network changed while connected, reconnecting on the new network");
    client.reconnect_immediately().await;
    true
}

/// How long a follow-up waits for an attempt it started before it may start another, if the
/// connection hasn't dropped since. The engine gives a dial 20 s (`TRANSPORT_CONNECT_TIMEOUT`).
const NETWORK_RECOVERY_ATTEMPT_GRACE_MS: i64 = 20_000;

/// Whether a follow-up reconnect after a network change may run now (A7.2). Pure, so it can be
/// tested without a client. It never runs while the session is up, during a call, right after
/// init, or while the attempt the last follow-up started may still be dialing (no drop since).
pub(crate) fn may_kick_for_network_recovery(
    now_ms: i64,
    last_kick_ms: i64,
    last_disconnect_ms: i64,
    last_init_ms: i64,
    session_up: bool,
    call_active: bool,
) -> bool {
    if session_up || call_active || now_ms.saturating_sub(last_init_ms) < 4_000 {
        return false;
    }
    let attempt_in_flight = last_kick_ms > 0
        && last_disconnect_ms < last_kick_ms
        && now_ms.saturating_sub(last_kick_ms) < NETWORK_RECOVERY_ATTEMPT_GRACE_MS;
    !attempt_in_flight
}

/// A follow-up after the phone changed network (A7.2): the app calls this 1, 2, 5, 10 and 30 s
/// after a switch, and every 30 s for a few minutes, until the session is back. Each call skips
/// the engine's growing wait (up to 15 minutes after many failures) and dials on the network
/// that is there now. Does nothing while the session is up or an attempt is still dialing, so
/// it only fills the gaps the engine would otherwise sit out. Returns whether it reconnected.
pub async fn reconnect_for_network_recovery(runtime: &BridgeRuntime) -> bool {
    if runtime.terminal_stop.load(Ordering::Acquire)
        || !runtime.runner_alive.load(Ordering::Acquire)
        || runtime.is_rate_limited()
    {
        return false;
    }
    let Some(client) = runtime.client_arc() else {
        return false;
    };
    let now = now_millis();
    let last_kick = runtime.last_recovery_kick_ms.load(Ordering::Acquire);
    if !may_kick_for_network_recovery(
        now,
        last_kick,
        runtime.last_disconnect_ms.load(Ordering::Acquire),
        runtime.last_init_ms.load(Ordering::Acquire),
        runtime.is_authenticated_now() && client.is_socket_connected(),
        runtime.voip.has_active_call(),
    ) {
        return false;
    }
    if runtime
        .last_recovery_kick_ms
        .compare_exchange(last_kick, now, Ordering::AcqRel, Ordering::Acquire)
        .is_err()
    {
        return false;
    }
    runtime.emit_log("[DIAG] network changed and the session isn't back yet, reconnecting now");
    client.resume();
    client.reconnect_immediately().await;
    true
}

pub async fn set_ghost_presence(runtime: &BridgeRuntime, enabled: bool) {
    runtime.ghost_presence.store(enabled, Ordering::SeqCst);
    if !runtime.is_authenticated_now() {
        return;
    }
    if let Some(client) = runtime.client_arc() {
        send_own_presence(runtime, &client, enabled).await;
    }
}

/// Sends your own online (`available`) or offline (`unavailable`) status, unless the same one was
/// already sent on this connection (Part A5: about 2 per foreground cycle). A quick app switch or
/// the app and the bridge both reacting to a connect no longer send it twice.
pub(crate) async fn send_own_presence(
    runtime: &BridgeRuntime,
    client: &whatsapp_rust::Client,
    unavailable: bool,
) {
    let code = if unavailable { 2 } else { 1 };
    if runtime.own_presence_sent.load(Ordering::Acquire) == code {
        return;
    }
    let status = if unavailable {
        PresenceStatus::Unavailable
    } else {
        PresenceStatus::Available
    };
    if client.presence().set(status).await.is_ok() {
        runtime.own_presence_sent.store(code, Ordering::Release);
    }
}

pub fn is_logged_in(runtime: &BridgeRuntime) -> bool {
    if let Some(client) = runtime.client_arc() {
        let snap = client.persistence_manager().get_device_snapshot();
        snap.pn.is_some() || snap.lid.is_some()
    } else {
        false
    }
}

pub fn is_connected(runtime: &BridgeRuntime) -> bool {
    runtime.runner_alive.load(Ordering::Acquire)
        && runtime.connected.load(Ordering::Acquire)
        && runtime
            .client_arc()
            .is_some_and(|c| c.is_socket_connected())
}

pub fn get_own_jid(runtime: &BridgeRuntime) -> String {
    let Some(client) = runtime.client_arc() else {
        return String::new();
    };
    let snap = client.persistence_manager().get_device_snapshot();
    snap.pn
        .as_ref()
        .map(|j| canonical_jid_str(&j.to_string()))
        .or_else(|| snap.lid.as_ref().map(|j| canonical_jid_str(&j.to_string())))
        .unwrap_or_default()
}

pub async fn pair_with_phone_number(runtime: &BridgeRuntime, phone: &str) -> Result<String, String> {
    if runtime.is_android_companion() {
        return Err(
            "Phone number pairing is unavailable in View Once mode — link with QR code"
                .to_string(),
        );
    }
    runtime.terminal_stop.store(false, Ordering::SeqCst);
    runtime.rate_limit_until_unix.store(0, Ordering::SeqCst);
    let client = runtime
        .client_arc()
        .ok_or_else(|| "client not initialized".to_string())?;
    let digits: String = phone.chars().filter(|c| c.is_ascii_digit()).collect();
    if digits.len() < 7 {
        return Err("invalid phone number".to_string());
    }
    let opts = PairCodeOptions {
        phone_number: digits,
        show_push_notification: true,
        custom_code: None,
        ..Default::default()
    };
    client
        .pair_with_code(opts)
        .await
        .map_err(|e| format!("pair_with_code failed: {e}"))
}

#[cfg(test)]
mod network_switch_tests {
    use super::{may_reconnect_after_network_switch, NETWORK_SWITCH_RECONNECT_GAP_MS};

    const NOW: i64 = 1_000_000_000;
    const LONG_AGO: i64 = NOW - 600_000;

    #[test]
    fn reconnects_a_live_socket_after_a_switch() {
        assert!(may_reconnect_after_network_switch(NOW, 0, LONG_AGO, true, false));
        assert!(may_reconnect_after_network_switch(
            NOW,
            NOW - NETWORK_SWITCH_RECONNECT_GAP_MS,
            LONG_AGO,
            true,
            false
        ));
    }

    #[test]
    fn leaves_a_socket_that_is_already_down_to_the_reset_path() {
        assert!(!may_reconnect_after_network_switch(NOW, 0, LONG_AGO, false, false));
    }

    #[test]
    fn never_touches_the_connection_during_a_call() {
        assert!(!may_reconnect_after_network_switch(NOW, 0, LONG_AGO, true, true));
    }

    #[test]
    fn waits_out_the_gap_between_two_switches() {
        assert!(!may_reconnect_after_network_switch(NOW, NOW - 1_000, LONG_AGO, true, false));
        assert!(!may_reconnect_after_network_switch(
            NOW,
            NOW - NETWORK_SWITCH_RECONNECT_GAP_MS + 1,
            LONG_AGO,
            true,
            false
        ));
    }

    #[test]
    fn waits_after_a_fresh_init() {
        assert!(!may_reconnect_after_network_switch(NOW, 0, NOW - 3_999, true, false));
    }
}

#[cfg(test)]
mod network_recovery_tests {
    use super::{may_kick_for_network_recovery, NETWORK_RECOVERY_ATTEMPT_GRACE_MS};

    const NOW: i64 = 1_000_000_000;
    const LONG_AGO: i64 = NOW - 600_000;

    #[test]
    fn reconnects_when_the_session_is_down() {
        assert!(may_kick_for_network_recovery(NOW, 0, 0, LONG_AGO, false, false));
    }

    #[test]
    fn leaves_a_live_session_alone() {
        assert!(!may_kick_for_network_recovery(NOW, 0, 0, LONG_AGO, true, false));
    }

    #[test]
    fn never_touches_the_connection_during_a_call_or_right_after_init() {
        assert!(!may_kick_for_network_recovery(NOW, 0, 0, LONG_AGO, false, true));
        assert!(!may_kick_for_network_recovery(NOW, 0, 0, NOW - 3_999, false, false));
    }

    #[test]
    fn does_not_cut_off_an_attempt_that_is_still_dialing() {
        // Kicked 5 s ago and no drop since: that dial is still running.
        assert!(!may_kick_for_network_recovery(NOW, NOW - 5_000, NOW - 9_000, LONG_AGO, false, false));
    }

    #[test]
    fn retries_once_the_last_attempt_failed() {
        // Kicked 5 s ago and it already dropped: try again on the network that is there now.
        assert!(may_kick_for_network_recovery(NOW, NOW - 5_000, NOW - 1_000, LONG_AGO, false, false));
    }

    #[test]
    fn retries_after_an_attempt_hangs_past_the_engine_dial_timeout() {
        let kicked = NOW - NETWORK_RECOVERY_ATTEMPT_GRACE_MS;
        assert!(may_kick_for_network_recovery(NOW, kicked, kicked - 1, LONG_AGO, false, false));
    }
}
