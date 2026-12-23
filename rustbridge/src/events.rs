use std::collections::HashMap;
use std::sync::atomic::Ordering;
use std::sync::Arc;

use serde_json::{json, Value};
use whatsapp_rust::client::Client;
use whatsapp_rust::types::events::{DecryptFailMode, Event, LazyHistorySync, ServerAck, UnavailableType};
use whatsapp_rust::wacore::types::presence::{ChatActivity, PresenceStatus, ReceiptType};
use whatsapp_rust::wacore_binary::{Jid, JidExt};
use whatsapp_rust::waproto::whatsapp as wa;

use crate::contacts_groups::{fetch_and_cache_avatar_if_needed, resolve_dm_chat_pair_local};
use crate::jid_helpers::canonical_jid_str;
use crate::meta_db::{clear_avatar_miss, get_contact_meta, list_contact_lid_pn_pairs, upsert_contact_meta};
use crate::messaging::{
    clean_member_label, format_call_record_body, member_label_ts_ms, normalize_message,
    NormalizedItem,
};
use crate::runtime::{now_millis, now_secs, BridgeRuntime};

async fn resolve_chat_alt_jid(client: &Client, jid: &Jid) -> String {
    let Ok(Some(entry)) = client.get_lid_pn_entry(jid).await else {
        return String::new();
    };
    if jid.is_lid() && !entry.phone_number.is_empty() {
        format!("{}@s.whatsapp.net", entry.phone_number)
    } else if jid.is_pn() && !entry.lid.is_empty() {
        format!("{}@lid", entry.lid)
    } else {
        String::new()
    }
}

/// What a delete or clear covers: everything up to a time (calls and notices can have a later one),
/// plus the messages it names. Newer messages stay. Without a range it means "all so far".
fn delete_range_json(
    range: Option<&wa::sync_action_value::SyncActionMessageRange>,
    made_at_ms: Option<i64>,
) -> Value {
    let Some(range) = range else {
        return made_at_ms.map_or(Value::Null, |ms| json!({ "upToMs": ms, "noticesUpToMs": ms, "messageIds": [] }));
    };
    let up_to = range.last_message_timestamp.map_or(0, end_of_second_ms);
    let notices_up_to = range.last_system_message_timestamp.map_or(0, end_of_second_ms).max(up_to);
    let ids: Vec<&str> = range
        .messages
        .iter()
        .filter_map(|m| m.key.as_option()?.id.as_deref())
        .filter(|id| !id.is_empty())
        .collect();
    json!({ "upToMs": up_to, "noticesUpToMs": notices_up_to, "messageIds": ids })
}

/// Last millisecond of a unix second. Some apps put milliseconds in these fields; those stay.
fn end_of_second_ms(ts: i64) -> i64 {
    const FIRST_MS_VALUE: i64 = 100_000_000_000;
    if ts >= FIRST_MS_VALUE {
        ts
    } else {
        ts * 1000 + 999
    }
}

fn format_wire_node_summary(node: Option<&whatsapp_rust::wacore_binary::Node>) -> String {
    let Some(node) = node else {
        return String::new();
    };
    let top_attrs = node
        .attrs
        .iter()
        .map(|(k, v)| format!("{k}={v}"))
        .collect::<Vec<_>>()
        .join(",");
    let children = node
        .children()
        .map(|items| {
            items
                .iter()
                .map(|c| {
                    let c_attrs = c
                        .attrs
                        .iter()
                        .map(|(k, v)| format!("{k}={v}"))
                        .collect::<Vec<_>>()
                        .join(",");
                    if c_attrs.is_empty() {
                        c.tag.to_string()
                    } else {
                        format!("{}({c_attrs})", c.tag)
                    }
                })
                .collect::<Vec<_>>()
                .join(",")
        })
        .unwrap_or_default();
    match (top_attrs.is_empty(), children.is_empty()) {
        (true, true) => node.tag.to_string(),
        (false, true) => format!("{}[{top_attrs}]", node.tag),
        (true, false) => format!("{} children=[{children}]", node.tag),
        (false, false) => format!("{}[{top_attrs}] children=[{children}]", node.tag),
    }
}

/// Translates `whatsapp-rust` SDK events into Wupp's JSON event stream.
pub async fn handle_sdk_event(runtime: Arc<BridgeRuntime>, event: Arc<Event>, client: Arc<Client>) {
    if runtime.shutting_down.load(Ordering::Acquire) || !runtime.is_current_client(&client) {
        return;
    }
    match &*event {
        Event::PairingQrCode(qr) => {
            runtime.set_handshake_stage("QR_WAIT");
            runtime.emit_log(format!(
                "[DIAG] QR_ISSUED timeoutSecs={}",
                qr.timeout.as_secs()
            ));
            runtime.emit_json_async(
                "QR",
                json!({
                    "code": qr.code,
                }),
            ).await;
        }
        Event::PairingQrCodesExhausted(ex) => {
            runtime.set_handshake_stage("QR_EXPIRED");
            runtime.connected.store(false, Ordering::SeqCst);
            runtime.emit_log(format!(
                "[DIAG] QR_EXPIRED disconnected={}",
                ex.disconnected
            ));
            runtime.emit_json_async(
                "CONNECTION_STATE",
                json!({
                    "state": "QR_EXPIRED",
                    "disconnected": ex.disconnected,
                    "isLoggedIn": false,
                }),
            ).await;
        }
        Event::PairingCode(pc) => {
            runtime.set_handshake_stage("PAIR_CODE_WAIT");
            runtime.emit_log("[DIAG] PAIR_CODE_ISSUED");
            runtime.emit_json_async(
                "PAIR_CODE",
                json!({
                    "code": pc.code,
                    "validForMs": pc.timeout.as_millis() as u64,
                }),
            ).await;
        }
        Event::PairingCodeRefresh(refresh) => {
            // The code on screen can't finish any more. Take it down so nobody types it in; a new
            // one is only asked for when the person taps the button.
            runtime.emit_log(format!("[DIAG] PAIR_CODE_RETIRED forceManual={}", refresh.force_manual));
            runtime.emit_json_async("PAIR_CODE", json!({ "code": "" })).await;
        }
        Event::PairingCodeError(err) => {
            runtime.emit_log(format!("Pairing code error: {}", err.error));
        }
        Event::PairSuccess(ok) => {
            // Do NOT mark `connected` or emit `CONNECTED` yet — WhatsApp still needs to send
            // `515` (restart required) and complete the authenticated login (`gen=2`). Emitting
            // `PAIRED` keeps the UI on "Finishing link..." and prevents premature HomeScreen
            // or background IQ traffic from hitting the unauthenticated pairing socket.
            runtime.set_handshake_stage("PAIR_SUCCESS_AWAITING_515");
            runtime.logged_in.store(true, Ordering::SeqCst);
            runtime.emit_log(format!(
                "[DIAG] PAIR_SUCCESS mode={} platform={} deviceSlot={}",
                runtime.mode_label(),
                ok.platform,
                ok.id.device
            ));
            let own_jid = canonical_jid_str(&ok.id.to_string());
            runtime.emit_json_async(
                "CONNECTION_STATE",
                json!({
                    "state": "PAIRED",
                    "ownJid": own_jid,
                    "isLoggedIn": false,
                }),
            ).await;
        }
        Event::PairError(err) => {
            runtime.set_handshake_stage("PAIR_ERROR");
            runtime.connected.store(false, Ordering::SeqCst);
            runtime.logged_in.store(false, Ordering::SeqCst);
            runtime.emit_log(format!(
                "[DIAG] PAIR_ERROR mode={} platform={} err={}",
                runtime.mode_label(),
                err.platform,
                err.error
            ));
            runtime.emit_json_async(
                "CONNECTION_STATE",
                json!({
                    "state": "CONNECT_FAILURE",
                    "reason": err.error,
                    "isLoggedIn": false,
                }),
            ).await;
        }
        Event::Connected(conn) => {
            // A new connection starts with no online status of ours on the server.
            runtime.own_presence_sent.store(0, Ordering::Release);
            runtime.set_handshake_stage("AUTHENTICATED");
            runtime.connected.store(true, Ordering::SeqCst);
            {
                // Own scheduled messages whose time passed while offline; local only.
                let rt = Arc::clone(&runtime);
                runtime.rt.spawn(async move { crate::scheduled::release_due_and_prune(&rt).await });
            }
            runtime.terminal_stop.store(false, Ordering::SeqCst);
            runtime.rate_limit_until_unix.store(0, Ordering::SeqCst);
            let snap = client.persistence_manager().get_device_snapshot();
            let logged = snap.pn.is_some() || snap.lid.is_some();
            runtime.logged_in.store(logged, Ordering::SeqCst);
            let device_slot = snap.pn.as_ref().map(|j| j.device).unwrap_or(0);
            let version_str = runtime
                .android_app_version
                .read()
                .unwrap_or_else(|e| e.into_inner())
                .clone()
                .unwrap_or_else(|| {
                    format!(
                        "{}.{}.{}",
                        snap.app_version_primary,
                        snap.app_version_secondary,
                        snap.app_version_tertiary,
                    )
                });
            runtime.emit_log(format!(
                "[DIAG] CONNECTED loggedIn={logged} deviceSlot={device_slot} version={version_str} fallback={:?}",
                conn.app_version_fallback
                    .as_ref()
                    .map(|f| format!("{:?}", f.reason)),
            ));
            let own_pn = snap
                .pn
                .as_ref()
                .map(|j| canonical_jid_str(&j.to_string()))
                .unwrap_or_default();
            let own_lid = snap
                .lid
                .as_ref()
                .map(|j| canonical_jid_str(&j.to_string()))
                .unwrap_or_default();
            let own_jid = if !own_pn.is_empty() {
                own_pn.clone()
            } else {
                own_lid.clone()
            };

            runtime.emit_json_async(
                "CONNECTION_STATE",
                json!({
                    "state": "CONNECTED",
                    "ownJid": own_jid,
                    "ownLid": own_lid,
                    "isLoggedIn": logged,
                }),
            ).await;

            if let Some(shared) = runtime.shared_db_arc() {
                if own_pn.ends_with("@s.whatsapp.net") && own_lid.ends_with("@lid") {
                    let _ = upsert_contact_meta(&shared, &own_pn, &own_lid, "", "", "").await;
                }
                let mut pairs = list_contact_lid_pn_pairs(&shared).await;
                if own_pn.ends_with("@s.whatsapp.net")
                    && own_lid.ends_with("@lid")
                    && !pairs.iter().any(|(p, l)| p == &own_pn && l == &own_lid)
                {
                    pairs.push((own_pn, own_lid));
                }
                if !pairs.is_empty() {
                    let mappings: Vec<Value> = pairs
                        .into_iter()
                        .map(|(pn, lid)| json!({ "pn": pn, "lid": lid }))
                        .collect();
                    runtime.emit_json_async("LID_PN_MAPPINGS", json!({ "mappings": mappings })).await;
                }
            }

            if runtime.ghost_presence.load(Ordering::Relaxed) {
                crate::client::send_own_presence(&runtime, &client, true).await;
            }
        }
        Event::Disconnected(disc) => {
            runtime.last_disconnect_ms.store(crate::runtime::now_millis(), Ordering::Release);
            runtime.own_presence_sent.store(0, Ordering::Release);
            let prev_stage = runtime.handshake_stage();
            runtime.set_handshake_stage(if prev_stage == "PAIR_SUCCESS_AWAITING_515" {
                "POST_PAIR_RECONNECTING"
            } else {
                "DISCONNECTED"
            });
            runtime.connected.store(false, Ordering::SeqCst);
            runtime.emit_log(format!(
                "[DIAG] DISCONNECTED mode={} prevStage={} reason={:?}",
                runtime.mode_label(),
                prev_stage,
                disc.reason
            ));
            runtime.emit_json_async(
                "CONNECTION_STATE",
                json!({
                    "state": "DISCONNECTED",
                    "reason": format!("{:?}", disc.reason),
                    "stage": prev_stage,
                    "mode": runtime.mode_label(),
                    "isLoggedIn": runtime.logged_in.load(Ordering::Relaxed),
                }),
            ).await;
        }
        Event::LoggedOut(out) => {
            let prev_stage = runtime.handshake_stage();
            runtime.set_handshake_stage("LOGGED_OUT");
            runtime.connected.store(false, Ordering::SeqCst);
            runtime.logged_in.store(false, Ordering::SeqCst);
            runtime.terminal_stop.store(true, Ordering::SeqCst);
            runtime.bump_session_gen();
            let device_slot = client
                .persistence_manager()
                .get_device_snapshot()
                .pn
                .as_ref()
                .map(|j| j.device)
                .unwrap_or(0);
            let wire_code = out
                .raw
                .as_ref()
                .and_then(|n| n.attrs.get("code"))
                .map(|v| v.to_string())
                .unwrap_or_default();
            let node_summary = format_wire_node_summary(out.raw.as_ref());
            runtime.emit_log(format!(
                "[DIAG] LOGGED_OUT mode={} stage={} deviceSlot={} reason={:?} code={} onConnect={} node=[{}]",
                runtime.mode_label(),
                prev_stage,
                device_slot,
                out.reason,
                wire_code,
                out.on_connect,
                node_summary
            ));
            runtime.emit_json_async(
                "CONNECTION_STATE",
                json!({
                    "state": "LOGGED_OUT",
                    "reason": format!("{:?}", out.reason),
                    "code": wire_code,
                    "stage": prev_stage,
                    "mode": runtime.mode_label(),
                    "isLoggedIn": false,
                }),
            ).await;
        }
        Event::StreamReplaced(_) => {
            runtime.connected.store(false, Ordering::SeqCst);
            runtime.emit_log("[DIAG] STREAM_REPLACED");
            runtime.emit_json_async(
                "CONNECTION_STATE",
                json!({
                    "state": "STREAM_REPLACED",
                    "isLoggedIn": runtime.logged_in.load(Ordering::Relaxed),
                }),
            ).await;
        }
        Event::TemporaryBan(ban) => {
            runtime.connected.store(false, Ordering::SeqCst);
            runtime.terminal_stop.store(true, Ordering::SeqCst);
            runtime.bump_session_gen();
            let expire_secs = ban.expire.as_secs();
            runtime.emit_log(format!(
                "[DIAG] TEMPORARY_BAN code={} expireSecs={} msg={}",
                ban.code,
                expire_secs,
                ban.message.as_deref().unwrap_or("")
            ));
            runtime.emit_json_async(
                "CONNECTION_STATE",
                json!({
                    "state": "TEMPORARY_BAN",
                    "reason": format!("{}", ban.code),
                    "expireSecs": expire_secs,
                    "isLoggedIn": runtime.logged_in.load(Ordering::Relaxed),
                }),
            ).await;
        }
        Event::ClientOutdated(_) => {
            runtime.connected.store(false, Ordering::SeqCst);
            runtime.terminal_stop.store(true, Ordering::SeqCst);
            if !runtime.is_android_companion() {
                if let Some(shared) = runtime.shared_db_arc() {
                    if let Ok(true) =
                        crate::meta_db::reset_stale_web_version_cache(&shared, true).await
                    {
                        runtime.emit_log("[DIAG] WEB_VERSION_CACHE_INVALIDATED reason=405");
                    }
                }
            }
            runtime.emit_log("[DIAG] CLIENT_OUTDATED code=405");
            runtime.emit_json_async(
                "CONNECTION_STATE",
                json!({
                    "state": "CLIENT_OUTDATED",
                    "reason": "405",
                    "isLoggedIn": runtime.logged_in.load(Ordering::Relaxed),
                }),
            ).await;
        }
        Event::ConnectFailure(cf) => {
            runtime.connected.store(false, Ordering::SeqCst);
            if cf.reason.is_logged_out() {
                runtime.logged_in.store(false, Ordering::SeqCst);
            }
            if !cf.reason.should_reconnect() {
                runtime.terminal_stop.store(true, Ordering::SeqCst);
            }
            runtime.emit_log(format!(
                "[DIAG] CONNECT_FAILURE reason={:?} shouldReconnect={} msg={}",
                cf.reason,
                cf.reason.should_reconnect(),
                cf.message.as_deref().unwrap_or("")
            ));
            let st = if cf.reason.is_logged_out() {
                "LOGGED_OUT"
            } else {
                "CONNECT_FAILURE"
            };
            runtime.emit_json_async(
                "CONNECTION_STATE",
                json!({
                    "state": st,
                    "reason": format!("{:?}", cf.reason),
                    "message": cf.message.as_deref().unwrap_or(""),
                    "shouldReconnect": cf.reason.should_reconnect(),
                    "isLoggedIn": runtime.logged_in.load(Ordering::Relaxed),
                }),
            ).await;
        }
        Event::StreamError(se) => {
            runtime.emit_log(format!(
                "[DIAG] STREAM_ERROR mode={} stage={} code={} node=[{}]",
                runtime.mode_label(),
                runtime.handshake_stage(),
                se.code,
                format_wire_node_summary(se.raw.as_ref())
            ));
            if se.code == "429" || se.code == "503" {
                let wait_secs = if se.code == "429" { 180 } else { 60 };
                runtime
                    .rate_limit_until_unix
                    .store(now_secs() + wait_secs, Ordering::SeqCst);
                runtime.connected.store(false, Ordering::SeqCst);
                runtime.emit_log(format!(
                    "[DIAG] RATE_LIMITED code={} backoffSecs={wait_secs}",
                    se.code
                ));
                runtime.emit_json_async(
                    "CONNECTION_STATE",
                    json!({
                        "state": "RATE_LIMITED",
                        "reason": se.code,
                        "backoffSecs": wait_secs,
                        "isLoggedIn": runtime.logged_in.load(Ordering::Relaxed),
                    }),
                ).await;
            }
        }
        Event::Messages(batch) => {
            use whatsapp_rust::wacore::proto_helpers::MessageExt;
            for inbound in batch.iter() {
                if inbound.message.is_view_once() {
                    runtime.emit_log(format!(
                        "[DIAG] VIEW_ONCE_RECEIVED fromMe={} isGroup={}",
                        inbound.info.source.is_from_me,
                        inbound.info.source.chat.is_group()
                    ));
                }
                let _ = normalize_message(&runtime, &inbound.info, &inbound.message, false).await;
            }
        }
        Event::HistorySync(lazy) => {
            process_history_sync(runtime, (**lazy).clone()).await;
        }
        Event::Receipt(receipt) => {
            let rtype = match receipt.r#type {
                ReceiptType::Delivered => "DELIVERED",
                ReceiptType::Read => "READ",
                ReceiptType::ReadSelf => "READ_SELF",
                ReceiptType::Played => "PLAYED",
                ReceiptType::PlayedSelf => "PLAYED_SELF",
                ReceiptType::Sender => "SENDER",
                ReceiptType::Retry => "RETRY",
                _ => receipt.r#type.as_wire_str(),
            };
            let ids: Vec<String> = receipt.message_ids.iter().map(ToString::to_string).collect();
            let is_primary_active = matches!(receipt.r#type, ReceiptType::ReadSelf | ReceiptType::PlayedSelf);
            let raw_chat = canonical_jid_str(&receipt.source.chat.to_string());
            let alt_hint = receipt
                .source
                .recipient_alt
                .as_ref()
                .map(|j| canonical_jid_str(&j.to_string()))
                .unwrap_or_default();
            let sender_hint = receipt
                .source
                .sender_alt
                .as_ref()
                .map(|j| canonical_jid_str(&j.to_string()))
                .unwrap_or_default();
            let (chat_jid, alt_chat_jid) = if receipt.source.chat.is_group() || receipt.source.chat.is_status_broadcast() {
                (raw_chat, alt_hint)
            } else {
                resolve_dm_chat_pair_local(&runtime, &raw_chat, &[&alt_hint, &sender_hint]).await
            };
            let raw_sender = canonical_jid_str(&receipt.source.sender.to_string());
            let (sender_jid, alt_sender_jid) =
                resolve_dm_chat_pair_local(&runtime, &raw_sender, &[&sender_hint]).await;
            runtime.emit_json_async(
                "RECEIPT",
                json!({
                    "chatJid": chat_jid,
                    "altChatJid": alt_chat_jid,
                    "senderJid": sender_jid,
                    "altSenderJid": alt_sender_jid,
                    "receiptType": rtype,
                    "timestamp": receipt.timestamp.as_millis(),
                    "isPrimaryActive": is_primary_active,
                    "messageIds": ids,
                }),
            ).await;
        }
        Event::Presence(p) => {
            let raw_jid = canonical_jid_str(&p.from.to_string());
            let (jid, alt_jid) = resolve_dm_chat_pair_local(&runtime, &raw_jid, &[]).await;
            runtime.emit_json_async(
                "PRESENCE",
                json!({
                    "jid": jid,
                    "altJid": alt_jid,
                    "isOnline": p.status == PresenceStatus::Available,
                    "lastSeen": p.last_seen.map(|t| t.as_millis()).unwrap_or(0),
                    "timestamp": now_millis(),
                }),
            ).await;
        }
        Event::ChatPresence(cp) => {
            let (state, media) = match cp.state {
                ChatActivity::Typing => ("composing", ""),
                ChatActivity::RecordingAudio => ("composing", "audio"),
                ChatActivity::Idle | _ => ("paused", ""),
            };
            let raw_chat = canonical_jid_str(&cp.source.chat.to_string());
            let alt_hint = cp
                .source
                .recipient_alt
                .as_ref()
                .map(|j| canonical_jid_str(&j.to_string()))
                .unwrap_or_default();
            let sender_hint = cp
                .source
                .sender_alt
                .as_ref()
                .map(|j| canonical_jid_str(&j.to_string()))
                .unwrap_or_default();
            let (chat_jid, alt_chat_jid) = if cp.source.chat.is_group() {
                (raw_chat, alt_hint)
            } else {
                resolve_dm_chat_pair_local(&runtime, &raw_chat, &[&alt_hint, &sender_hint]).await
            };
            let raw_sender = canonical_jid_str(&cp.source.sender.to_string());
            let (sender_jid, alt_sender_jid) =
                resolve_dm_chat_pair_local(&runtime, &raw_sender, &[&sender_hint]).await;
            runtime.emit_json_async(
                "CHAT_PRESENCE",
                json!({
                    "chatJid": chat_jid,
                    "altChatJid": alt_chat_jid,
                    "senderJid": sender_jid,
                    "altSenderJid": alt_sender_jid,
                    "state": state,
                    "media": media,
                }),
            ).await;
        }
        Event::PictureUpdate(pic) => {
            let raw_jid = canonical_jid_str(&pic.jid.to_string());
            let (jid_str, alt_jid) = resolve_dm_chat_pair_local(&runtime, &raw_jid, &[]).await;
            if let Some(shared) = runtime.shared_db_arc() {
                clear_avatar_miss(&shared, &jid_str).await;
            }
            if pic.removed {
                runtime.emit_json_async(
                    "PROFILE_UPDATE",
                    json!({
                        "jid": jid_str,
                        "altJid": alt_jid,
                        "pictureId": "",
                        "avatarPath": "",
                        "aboutText": "",
                        "removed": true,
                        "timestamp": pic.timestamp.as_millis(),
                    }),
                ).await;
            } else {
                let rt_c = Arc::clone(&runtime);
                let jid_c = pic.jid.clone();
                let session_gen = runtime.current_session_gen();
                runtime.rt.spawn(async move {
                    if !rt_c.is_session_authenticated(session_gen) {
                        return;
                    }
                    let _ = fetch_and_cache_avatar_if_needed(&rt_c, &jid_c, true).await;
                });
            }
        }
        Event::UserAboutUpdate(about) => {
            let raw_jid = canonical_jid_str(&about.jid.to_string());
            let (jid_str, alt_jid) = resolve_dm_chat_pair_local(&runtime, &raw_jid, &[]).await;
            runtime.emit_json_async(
                "PROFILE_UPDATE",
                json!({
                    "jid": jid_str,
                    "altJid": alt_jid,
                    "avatarPath": "",
                    "aboutText": about.status,
                    "removed": false,
                    "timestamp": about.timestamp.as_millis(),
                }),
            ).await;
        }
        Event::GroupUpdate(gp) => {
            let g_jid = canonical_jid_str(&gp.group_jid.to_string());
            let ts = gp.timestamp.as_millis();
            match &*gp.action {
                whatsapp_rust::wacore::stanza::groups::GroupNotificationAction::Subject {
                    subject,
                    ..
                } => {
                    runtime.emit_json_async(
                        "CHAT_META_UPDATE",
                        json!({
                            "kind": "GROUP_NAME",
                            "jid": g_jid,
                            "altJid": "",
                            "name": subject,
                            "timestamp": ts,
                        }),
                    ).await;
                }
                // Someone joined, left, was promoted or demoted, or changed number. The app keeps
                // the member list in its own database and only asks WhatsApp again when it is
                // stale, so tell it this group's list is out of date (Part A3.11).
                whatsapp_rust::wacore::stanza::groups::GroupNotificationAction::Add { .. }
                | whatsapp_rust::wacore::stanza::groups::GroupNotificationAction::Remove { .. }
                | whatsapp_rust::wacore::stanza::groups::GroupNotificationAction::Promote { .. }
                | whatsapp_rust::wacore::stanza::groups::GroupNotificationAction::Demote { .. }
                | whatsapp_rust::wacore::stanza::groups::GroupNotificationAction::Modify { .. } => {
                    runtime.emit_json_async(
                        "CHAT_META_UPDATE",
                        json!({ "kind": "GROUP_MEMBERS_CHANGED", "jid": g_jid, "timestamp": ts }),
                    ).await;
                }
                whatsapp_rust::wacore::stanza::groups::GroupNotificationAction::Announce => {
                    runtime.emit_json_async(
                        "CHAT_META_UPDATE",
                        json!({ "kind": "GROUP_ANNOUNCE", "jid": g_jid, "locked": true, "timestamp": ts }),
                    ).await;
                }
                whatsapp_rust::wacore::stanza::groups::GroupNotificationAction::NotAnnounce => {
                    runtime.emit_json_async(
                        "CHAT_META_UPDATE",
                        json!({ "kind": "GROUP_ANNOUNCE", "jid": g_jid, "locked": false, "timestamp": ts }),
                    ).await;
                }
                _ => {}
            }
        }
        Event::ContactUpdate(cu) => {
            let mut jid_str = canonical_jid_str(&cu.jid.to_string());
            let full_name = cu.action.full_name.as_deref().unwrap_or("");
            let first_name = cu.action.first_name.as_deref().unwrap_or("");
            let name = if !full_name.is_empty() { full_name } else { first_name };
            let lid_from_action = cu
                .action
                .lid_jid
                .as_deref()
                .map(canonical_jid_str)
                .unwrap_or_default();
            let pn_from_action = cu
                .action
                .pn_jid
                .as_deref()
                .map(canonical_jid_str)
                .unwrap_or_default();
            let mut alt_jid = if jid_str.ends_with("@lid") {
                if !pn_from_action.is_empty() && pn_from_action != jid_str {
                    pn_from_action
                } else if let Ok(Some(entry)) = client.get_lid_pn_entry(&cu.jid).await {
                    if !entry.phone_number.is_empty() {
                        format!("{}@s.whatsapp.net", entry.phone_number)
                    } else {
                        String::new()
                    }
                } else {
                    String::new()
                }
            } else if !lid_from_action.is_empty() && lid_from_action != jid_str {
                lid_from_action
            } else if let Ok(Some(entry)) = client.get_lid_pn_entry(&cu.jid).await {
                if !entry.lid.is_empty() {
                    format!("{}@lid", entry.lid)
                } else {
                    String::new()
                }
            } else {
                String::new()
            };
            if jid_str.ends_with("@lid") && alt_jid.ends_with("@s.whatsapp.net") {
                std::mem::swap(&mut jid_str, &mut alt_jid);
            }
            if let Some(shared) = runtime.shared_db_arc() {
                let lid_col = if alt_jid.ends_with("@lid") {
                    alt_jid.as_str()
                } else if jid_str.ends_with("@lid") {
                    jid_str.as_str()
                } else {
                    ""
                };
                let _ = upsert_contact_meta(&shared, &jid_str, lid_col, name, "", "").await;
            }
            runtime.emit_json_async(
                "CHAT_META_UPDATE",
                json!({
                    "kind": "CONTACT",
                    "jid": jid_str,
                    "altJid": alt_jid,
                    "name": name,
                    "timestamp": cu.timestamp.as_millis(),
                }),
            ).await;
        }
        Event::FavoriteStickerUpdate(fav) => {
            crate::sticker_sync::handle_favorite_update(&runtime, fav).await;
        }
        Event::PinUpdate(pin) => {
            let alt_jid = resolve_chat_alt_jid(&client, &pin.jid).await;
            runtime.emit_json_async(
                "CHAT_META_UPDATE",
                json!({
                    "kind": "PIN",
                    "jid": canonical_jid_str(&pin.jid.to_string()),
                    "altJid": alt_jid,
                    "pinned": pin.action.pinned.unwrap_or(false),
                    "timestamp": pin.timestamp.as_millis(),
                }),
            ).await;
        }
        Event::MuteUpdate(mute) => {
            let alt_jid = resolve_chat_alt_jid(&client, &mute.jid).await;
            let muted = mute.action.muted.unwrap_or(false);
            runtime.emit_json_async(
                "CHAT_META_UPDATE",
                json!({
                    "kind": "MUTE",
                    "jid": canonical_jid_str(&mute.jid.to_string()),
                    "altJid": alt_jid,
                    "muted": muted,
                    "muteEnd": mute.action.mute_end_timestamp.unwrap_or(0) * 1000,
                    "timestamp": mute.timestamp.as_millis(),
                }),
            ).await;
        }
        Event::ArchiveUpdate(arch) => {
            let alt_jid = resolve_chat_alt_jid(&client, &arch.jid).await;
            runtime.emit_json_async(
                "CHAT_META_UPDATE",
                json!({
                    "kind": "ARCHIVE",
                    "jid": canonical_jid_str(&arch.jid.to_string()),
                    "altJid": alt_jid,
                    "archived": arch.action.archived.unwrap_or(false),
                    "timestamp": arch.timestamp.as_millis(),
                }),
            ).await;
        }
        Event::MarkChatAsReadUpdate(read) => {
            let alt_jid = resolve_chat_alt_jid(&client, &read.jid).await;
            runtime.emit_json_async(
                "CHAT_META_UPDATE",
                json!({
                    "kind": "MARK_READ",
                    "jid": canonical_jid_str(&read.jid.to_string()),
                    "altJid": alt_jid,
                    "read": read.action.read.unwrap_or(true),
                    "timestamp": read.timestamp.as_millis(),
                }),
            ).await;
        }
        Event::DeleteChatUpdate(del) => {
            let alt_jid = resolve_chat_alt_jid(&client, &del.jid).await;
            runtime.emit_json_async(
                "CHAT_META_UPDATE",
                json!({
                    "kind": "DELETE_CHAT",
                    "jid": canonical_jid_str(&del.jid.to_string()),
                    "altJid": alt_jid,
                    "timestamp": del.timestamp.as_millis(),
                    "range": delete_range_json(
                        del.action.message_range.as_option(),
                        del.action_timestamp.map(|t| t.as_millis()),
                    ),
                }),
            ).await;
        }
        Event::ClearChatUpdate(clr) => {
            let alt_jid = resolve_chat_alt_jid(&client, &clr.jid).await;
            runtime.emit_json_async(
                "CHAT_META_UPDATE",
                json!({
                    "kind": "CLEAR_CHAT",
                    "jid": canonical_jid_str(&clr.jid.to_string()),
                    "altJid": alt_jid,
                    "timestamp": clr.timestamp.as_millis(),
                    "deleteStarred": clr.delete_starred,
                    "range": delete_range_json(
                        clr.action.message_range.as_option(),
                        clr.action_timestamp.map(|t| t.as_millis()),
                    ),
                }),
            ).await;
        }
        Event::StarUpdate(star) => {
            runtime.emit_json_async(
                "CHAT_META_UPDATE",
                json!({
                    "kind": "STAR",
                    "jid": canonical_jid_str(&star.chat_jid.to_string()),
                    "id": star.message_id,
                    "starred": star.action.starred.unwrap_or(false),
                }),
            ).await;
        }
        Event::FavoriteStickerUpdate(fav) => {
            let fhash = fav
                .action
                .file_enc_sha256
                .as_deref()
                .map(|b| b.iter().map(|x| format!("{x:02x}")).collect::<String>())
                .unwrap_or_else(|| fav.filehash.clone());
            runtime.emit_json_async(
                "STICKER_ACTION",
                json!({
                    "fileEncSha256": fhash,
                    "isFavorite": fav.action.is_favorite.unwrap_or(false),
                }),
            ).await;
        }
        Event::ScheduledMessageRevealed(revealed) => {
            crate::scheduled::on_revealed(&runtime, revealed).await;
        }
        Event::UndecryptableMessage(und) => {
            let raw_chat = canonical_jid_str(&und.info.source.chat.to_string());
            let alt_hint = und
                .info
                .source
                .recipient_alt
                .as_ref()
                .map(|j| canonical_jid_str(&j.to_string()))
                .unwrap_or_default();
            let sender_hint = und
                .info
                .source
                .sender_alt
                .as_ref()
                .map(|j| canonical_jid_str(&j.to_string()))
                .unwrap_or_default();
            let (chat_jid, alt_chat_jid) = if und.info.source.chat.is_group() || und.info.source.chat.is_status_broadcast() {
                (raw_chat, alt_hint)
            } else {
                resolve_dm_chat_pair_local(&runtime, &raw_chat, &[&alt_hint, &sender_hint]).await
            };
            let raw_sender = canonical_jid_str(&und.info.source.sender.to_string());
            let (sender_jid, alt_sender_jid) =
                resolve_dm_chat_pair_local(&runtime, &raw_sender, &[&sender_hint]).await;
            if und.unavailable_type == UnavailableType::ViewOnce {
                runtime.emit_json_async(
                    "VIEW_ONCE_STRIPPED",
                    json!({
                        "id": und.info.id.to_string(),
                        "chatJid": chat_jid,
                        "altChatJid": alt_chat_jid,
                        "senderJid": sender_jid,
                        "altSenderJid": alt_sender_jid,
                        "pushName": und.info.push_name.as_str(),
                        "isFromMe": und.info.source.is_from_me,
                        "timestamp": und.info.timestamp.as_millis(),
                        "mediaType": "VIEW_ONCE_STUB",
                        "isUnavailableStub": true,
                        "viewOnceState": "AVAILABLE",
                        "reason": "",
                    }),
                ).await;
            } else if !und.is_unavailable {
                if und.decrypt_fail_mode == DecryptFailMode::Hide {
                    runtime.emit_log(format!(
                        "Undecryptable message {} in {chat_jid} hidden per decrypt-fail=hide (type={:?})",
                        und.info.id, und.unavailable_type
                    ));
                } else {
                    let unavailable_type = match und.unavailable_type {
                        UnavailableType::Bot => "bot",
                        UnavailableType::Hosted => "hosted",
                        UnavailableType::ViewOnce => "view_once",
                        UnavailableType::Unknown => "unknown",
                    };
                    runtime.emit_log(format!(
                        "Undecryptable message {} in {chat_jid} (type={:?})",
                        und.info.id, und.unavailable_type
                    ));
                    runtime.emit_json_async(
                        "UNDECRYPTABLE_STUB",
                        json!({
                            "id": und.info.id.to_string(),
                            "chatJid": chat_jid,
                            "altChatJid": alt_chat_jid,
                            "senderJid": sender_jid,
                            "altSenderJid": alt_sender_jid,
                            "pushName": und.info.push_name.as_str(),
                            "isFromMe": und.info.source.is_from_me,
                            "timestamp": und.info.timestamp.as_millis(),
                            "unavailableType": unavailable_type,
                        }),
                    ).await;
                }
            }
        }
        Event::SelfPushNameUpdated(update) => {
            if runtime.ghost_presence.load(Ordering::Relaxed) {
                // Setting the name announces you online, so "offline" has to go out again.
                runtime.own_presence_sent.store(1, Ordering::Release);
                crate::client::send_own_presence(&runtime, &client, true).await;
            }
            // The app keeps its own profile in its database (Part A3.11); update the saved name
            // so the profile screen shows it without asking WhatsApp again.
            runtime.emit_json_async(
                "CHAT_META_UPDATE",
                json!({ "kind": "OWN_PUSH_NAME", "jid": "self", "name": update.new_name }),
            ).await;
        }
        Event::DeleteMessageForMeUpdate(del) => {
            let target_id = del.message_id.clone();
            if !target_id.is_empty() {
                let raw_chat = canonical_jid_str(&del.chat_jid.to_string());
                let (chat_jid, alt_chat_jid) = if del.chat_jid.is_group() || del.chat_jid.is_status_broadcast() {
                    (raw_chat, String::new())
                } else {
                    resolve_dm_chat_pair_local(&runtime, &raw_chat, &[]).await
                };
                let raw_part = del
                    .participant_jid
                    .as_ref()
                    .map(|j| canonical_jid_str(&j.to_string()))
                    .unwrap_or_default();
                let (sender_jid, alt_sender_jid) = if raw_part.is_empty() {
                    (String::new(), String::new())
                } else {
                    resolve_dm_chat_pair_local(&runtime, &raw_part, &[]).await
                };
                runtime.emit_json_async(
                    "MESSAGE_REVOKE",
                    json!({
                        "chatJid": chat_jid,
                        "altChatJid": alt_chat_jid,
                        "targetMessageId": target_id,
                        "senderJid": sender_jid,
                        "altSenderJid": alt_sender_jid,
                        "revokedAt": del.timestamp.as_millis(),
                        "isStatus": false,
                        "isDeleteForMe": true,
                    }),
                ).await;
            }
        }
        Event::DisappearingModeChanged(dm) => {
            let raw_jid = canonical_jid_str(&dm.from.to_string());
            let (jid_s, alt_jid) = resolve_dm_chat_pair_local(&runtime, &raw_jid, &[]).await;
            runtime.set_chat_ephemeral(&jid_s, dm.duration);
            runtime.emit_json_async(
                "CHAT_META_UPDATE",
                json!({
                    "kind": "EPHEMERAL",
                    "jid": jid_s,
                    "altJid": alt_jid,
                    "ephemeralSec": dm.duration,
                    "timestamp": dm.setting_timestamp.as_millis(),
                }),
            ).await;
        }
        Event::IncomingCall(call) => {
            runtime.voip.on_incoming_call_event(call, &runtime);
        }
        Event::MissedCall(missed) => {
            runtime.voip.on_missed_call(missed, &runtime);
        }
        Event::CallEndedElsewhere(ended) => {
            runtime.voip.on_call_ended_elsewhere(ended, &runtime);
        }
        Event::CallLogSync(sync) => {
            emit_call_log_record(
                &runtime,
                &client,
                &sync.record,
                Some(sync.from_me),
                Some(&sync.call_creator_jid),
                Some(sync.call_id.as_str()),
                sync.timestamp.as_millis(),
                sync.from_full_sync,
            )
            .await;
        }
        Event::CallLogHistory(hist) => {
            let fallback_ms = hist
                .timestamp
                .map(|t| t.as_millis())
                .unwrap_or_else(now_millis);
            emit_call_log_record(
                &runtime,
                &client,
                &hist.record,
                hist.from_me,
                hist.call_creator_jid.as_ref(),
                hist.record.call_id.as_deref(),
                fallback_ms,
                true,
            )
            .await;
        }
        Event::ServerAck(ack) => {
            if let Some(payload) = server_ack_payload(&ack) {
                runtime.emit_json_async("SERVER_ACK", payload).await;
            }
        }
        _ => {}
    }
}

/// WhatsApp's answer to a message this device sent: it has the message (one tick), or it turned
/// it down (`error` holds the code). Acks for receipts, notifications and calls are left out, as
/// are acks without an id. Nothing is sent to WhatsApp for this: the engine already reads the ack.
fn server_ack_payload(ack: &ServerAck) -> Option<Value> {
    if ack.class.as_deref() != Some("message") || ack.id.is_empty() {
        return None;
    }
    Some(json!({
        "id": ack.id,
        "error": ack.error.clone().unwrap_or_default(),
        "t": ack.timestamp.map(|t| t.as_millis()).unwrap_or(0),
    }))
}

async fn emit_call_log_record(
    runtime: &Arc<BridgeRuntime>,
    client: &Arc<Client>,
    record: &wa::CallLogRecord,
    from_me_hint: Option<bool>,
    creator_hint: Option<&Jid>,
    call_id_hint: Option<&str>,
    fallback_ts_ms: i64,
    is_sync: bool,
) {
    let snap = client.persistence_manager().get_device_snapshot();
    let own_pn = snap
        .pn
        .as_ref()
        .map(|j| canonical_jid_str(&j.to_string()))
        .unwrap_or_default();
    let own_lid = snap
        .lid
        .as_ref()
        .map(|j| canonical_jid_str(&j.to_string()))
        .unwrap_or_default();
    let is_self_jid = |j: &str| {
        !j.is_empty()
            && ((!own_pn.is_empty() && j == own_pn) || (!own_lid.is_empty() && j == own_lid))
    };

    let creator_canon = creator_hint
        .map(|j| canonical_jid_str(&j.to_string()))
        .filter(|s| !s.is_empty())
        .or_else(|| {
            record
                .call_creator_jid
                .as_deref()
                .map(canonical_jid_str)
                .filter(|s| !s.is_empty())
        })
        .unwrap_or_default();

    let from_me = from_me_hint.unwrap_or_else(|| is_self_jid(&creator_canon));
    let group_canon = record
        .group_jid
        .as_deref()
        .map(canonical_jid_str)
        .filter(|s| !s.is_empty())
        .unwrap_or_default();

    let peer_from_participants = record
        .participants
        .iter()
        .filter_map(|p| p.user_jid.as_deref())
        .map(canonical_jid_str)
        .find(|s| !s.is_empty() && !is_self_jid(s))
        .unwrap_or_default();

    let chat_jid = if !group_canon.is_empty() {
        group_canon.clone()
    } else if !from_me && !creator_canon.is_empty() && !is_self_jid(&creator_canon) {
        creator_canon.clone()
    } else if !peer_from_participants.is_empty() {
        peer_from_participants
    } else if !creator_canon.is_empty() && !is_self_jid(&creator_canon) {
        creator_canon.clone()
    } else {
        return;
    };

    let alt_chat_jid = if let Ok(parsed) = chat_jid.parse::<Jid>() {
        if parsed.is_lid() || parsed.is_pn() {
            if let Ok(Some(entry)) = client.get_lid_pn_entry(&parsed).await {
                if parsed.is_lid() && !entry.phone_number.is_empty() {
                    format!("{}@s.whatsapp.net", entry.phone_number)
                } else if parsed.is_pn() && !entry.lid.is_empty() {
                    format!("{}@lid", entry.lid)
                } else {
                    String::new()
                }
            } else {
                String::new()
            }
        } else {
            String::new()
        }
    } else {
        String::new()
    };

    let ts_ms = record
        .start_time
        .filter(|&s| s > 0)
        .map(|s| s * 1000)
        .unwrap_or(fallback_ts_ms);
    let call_id_raw = call_id_hint
        .filter(|s| !s.is_empty())
        .or(record.call_id.as_deref())
        .unwrap_or("");
    let msg_id = if !call_id_raw.is_empty() {
        format!("call_{call_id_raw}")
    } else {
        format!("call_{}_{}", chat_jid.split('@').next().unwrap_or("peer"), ts_ms / 1000)
    };
    let raw_sender_jid = if !creator_canon.is_empty() {
        creator_canon
    } else if from_me {
        own_pn.clone()
    } else {
        chat_jid.clone()
    };
    let (sender_jid, alt_sender_jid) =
        resolve_dm_chat_pair_local(runtime, &raw_sender_jid, &[]).await;
    let (body, duration_sec) = format_call_record_body(record, from_me);

    runtime.emit_json_async(
        "CALL_LOG_UPSERT",
        json!({
            "id": msg_id,
            "chatJid": chat_jid,
            "altChatJid": alt_chat_jid,
            "senderJid": sender_jid,
            "altSenderJid": alt_sender_jid,
            "isFromMe": from_me,
            "isGroup": !group_canon.is_empty(),
            "timestamp": ts_ms,
            "body": body,
            "durationSec": duration_sec,
            "msgType": "CALL",
            "isSync": is_sync,
        }),
    ).await;
}

fn pick_individual_sender<'a>(candidates: &[Option<&'a str>]) -> Option<&'a str> {
    candidates.iter().flatten().map(|s| s.trim()).find(|s| {
        !s.is_empty()
            && !s.ends_with("@g.us")
            && !s.ends_with("@broadcast")
            && *s != "status@broadcast"
    })
}

async fn normalize_history_status_item(
    runtime: &Arc<BridgeRuntime>,
    web_msg: &wa::WebMessageInfo,
    lid_to_pn: &HashMap<String, String>,
    pn_to_lid: &HashMap<String, String>,
    cutoff_ms: i64,
    statuses_batch: &mut Vec<Value>,
    revokes_batch: &mut Vec<Value>,
) {
    let Some(key) = web_msg.key.as_option() else { return };
    let msg_id = key.id.as_deref().unwrap_or("");
    if msg_id.is_empty() {
        return;
    }
    let ts_ms = web_msg
        .message_timestamp
        .map(|s| (s as i64) * 1000)
        .unwrap_or(0);
    if ts_ms > 0 && ts_ms < cutoff_ms {
        return;
    }

    let from_me = key.from_me.unwrap_or(false);
    let sender_raw = pick_individual_sender(&[
        key.participant.as_deref(),
        web_msg.participant.as_deref(),
        web_msg.original_self_author_user_jid_string.as_deref(),
    ])
    .unwrap_or(if from_me { "me@s.whatsapp.net" } else { "" });
    if sender_raw.is_empty() {
        return;
    }

    let stub_is_revoke = web_msg.message_stub_type
        == Some(wa::web_message_info::StubType::REVOKE.into())
        || web_msg.message_stub_type
            == Some(wa::web_message_info::StubType::ADMIN_REVOKE.into());
    if stub_is_revoke {
        revokes_batch.push(json!({
            "chatJid": "status@broadcast",
            "altChatJid": "",
            "targetMessageId": msg_id,
            "senderJid": canonical_jid_str(sender_raw),
            "revokedAt": if ts_ms > 0 { ts_ms } else { now_millis() },
            "isStatus": true,
            "isDeleteForMe": false,
        }));
        return;
    }

    let Some(msg_body) = web_msg.message.as_option() else { return };
    let Ok(sender_jid) = canonical_jid_str(sender_raw).parse::<Jid>() else {
        return;
    };
    let Ok(status_chat) = "status@broadcast".parse::<Jid>() else {
        return;
    };

    let sender_canon = canonical_jid_str(&sender_jid.to_string());
    let mut alt_jid_opt: Option<Jid> = if sender_jid.is_lid() {
        lid_to_pn.get(&sender_canon).and_then(|s| s.parse().ok())
    } else if sender_jid.is_pn() {
        pn_to_lid.get(&sender_canon).and_then(|s| s.parse().ok())
    } else {
        None
    };
    if alt_jid_opt.is_none() && (sender_jid.is_lid() || sender_jid.is_pn()) {
        if let Some(client) = runtime.client_arc() {
            if let Ok(Some(entry)) = client.get_lid_pn_entry(&sender_jid).await {
                let alt_s = if sender_jid.is_lid() && !entry.phone_number.is_empty() {
                    format!("{}@s.whatsapp.net", entry.phone_number)
                } else if sender_jid.is_pn() && !entry.lid.is_empty() {
                    format!("{}@lid", entry.lid)
                } else {
                    String::new()
                };
                if !alt_s.is_empty() {
                    alt_jid_opt = alt_s.parse().ok();
                }
            }
        }
    }

    let mut info = whatsapp_rust::types::message::MessageInfo::default();
    info.id = msg_id.to_string().into();
    info.source.chat = status_chat;
    info.source.sender = sender_jid;
    info.source.sender_alt = alt_jid_opt;
    info.source.is_from_me = from_me;
    info.source.is_group = false;
    info.is_status_stanza = true;
    info.push_name = web_msg.push_name.as_deref().unwrap_or("").into();
    if let Some(secs) = web_msg.message_timestamp {
        if let Some(ts) = whatsapp_rust::wacore::time::Timestamp::from_secs(secs as i64) {
            info.timestamp = ts;
        }
    }

    if let NormalizedItem::Message(mut payload) =
        normalize_message(runtime, &info, msg_body, true).await
    {
        let already_viewed = !from_me
            && matches!(
                web_msg.status,
                Some(wa::web_message_info::Status::READ | wa::web_message_info::Status::PLAYED)
            );
        payload["isViewed"] = json!(already_viewed);
        statuses_batch.push(payload);
    }
}

/// Group member labels from a history-sync conversation's member list (#403). This is how a
/// new link learns the labels the official app already knows, without waiting for each member
/// to send a message. Only members whose entry carries a label say anything about it.
async fn history_member_labels(
    participants: &[wa::GroupParticipant],
    lid_to_pn: &HashMap<String, String>,
    pn_to_lid: &HashMap<String, String>,
    shared: Option<&whatsapp_rust_sqlite_storage::SharedSqlite>,
) -> Vec<Value> {
    let mut out = Vec::new();
    for p in participants {
        let Some(ml) = p.member_label.as_option() else { continue };
        let jid = canonical_jid_str(&p.user_jid);
        if jid.is_empty() {
            continue;
        }
        // Store the label under both ids (phone number and @lid) so the chat finds it whichever
        // one a message arrives with. History member lists often use only the @lid.
        let mut alt = lid_to_pn
            .get(&jid)
            .or_else(|| pn_to_lid.get(&jid))
            .cloned()
            .unwrap_or_default();
        if alt.is_empty()
            && let Some(sdb) = shared
            && let Some(row) = get_contact_meta(sdb, &jid).await
        {
            alt = if jid.ends_with("@lid") { row.jid } else { row.lid };
            if alt == jid {
                alt.clear();
            }
        }
        out.push(json!({
            "memberJids": [jid, alt],
            "label": clean_member_label(ml.label.as_deref().unwrap_or("")),
            // No message time here; an unknown time never beats a known newer one.
            "labelTsMs": member_label_ts_ms(ml.label_timestamp, 0),
        }));
    }
    out
}

async fn process_history_sync(runtime: Arc<BridgeRuntime>, lazy: LazyHistorySync) {
    let sync_type = format!("{}", lazy.sync_type());
    let progress = lazy.progress().unwrap_or(0);
    let shared = runtime.shared_db_arc();

    let parsed_res = tokio::task::spawn_blocking(move || {
        let mut conversations = Vec::new();
        let mut stream = lazy.stream();
        while let Ok(Some(conv)) = stream.next_conversation() {
            conversations.push(conv);
        }
        let remainder = stream.remainder().ok();
        (conversations, remainder)
    })
    .await;

    let Ok((conversations, remainder)) = parsed_res else {
        return;
    };

    let mut pushnames: Vec<Value> = Vec::new();
    let mut history_pushnames: HashMap<String, String> = HashMap::new();
    let mut rem_status_messages: Vec<wa::WebMessageInfo> = Vec::new();
    let mut lid_to_pn: HashMap<String, String> = HashMap::new();
    let mut pn_to_lid: HashMap<String, String> = HashMap::new();
    if let Some(rem) = remainder {
        // Stickers starred on the phone, for the sticker panel's favorites.
        crate::sticker_sync::remember_history_favorites(&runtime, &rem.favorite_stickers).await;
        let mut history_lid_mappings: Vec<Value> = Vec::new();
        for mapping in &rem.phone_number_to_lid_mappings {
            if let (Some(pn), Some(lid)) = (mapping.pn_jid.as_deref(), mapping.lid_jid.as_deref()) {
                let c_pn = canonical_jid_str(pn);
                let c_lid = canonical_jid_str(lid);
                if !c_pn.is_empty() && !c_lid.is_empty() {
                    if c_pn.ends_with("@s.whatsapp.net") && c_lid.ends_with("@lid") {
                        if let Some(ref sdb) = shared {
                            let _ = upsert_contact_meta(sdb, &c_pn, &c_lid, "", "", "").await;
                        }
                        history_lid_mappings.push(json!({ "pn": c_pn, "lid": c_lid }));
                    }
                    lid_to_pn.insert(c_lid.clone(), c_pn.clone());
                    pn_to_lid.insert(c_pn, c_lid);
                }
            }
        }
        if !history_lid_mappings.is_empty() {
            runtime.emit_json_async("LID_PN_MAPPINGS", json!({ "mappings": history_lid_mappings })).await;
        }
        for p in &rem.pushnames {
            let Some(jid_s) = p.id.as_deref() else { continue };
            let name = p.pushname.as_deref().unwrap_or("").trim();
            if name.is_empty() || !name.chars().any(|c| c.is_alphanumeric()) {
                continue;
            }
            let norm_jid = canonical_jid_str(jid_s);
            let alt_jid = lid_to_pn
                .get(&norm_jid)
                .or_else(|| pn_to_lid.get(&norm_jid))
                .cloned()
                .unwrap_or_default();
            history_pushnames.insert(norm_jid.clone(), name.to_string());
            if !alt_jid.is_empty() {
                history_pushnames.insert(alt_jid.clone(), name.to_string());
            }
            if let Some(ref sdb) = shared {
                let (row_jid, row_lid) = if norm_jid.ends_with("@lid") {
                    (
                        if alt_jid.ends_with("@s.whatsapp.net") { alt_jid.as_str() } else { norm_jid.as_str() },
                        norm_jid.as_str(),
                    )
                } else {
                    (
                        norm_jid.as_str(),
                        if alt_jid.ends_with("@lid") { alt_jid.as_str() } else { "" },
                    )
                };
                let _ = upsert_contact_meta(sdb, row_jid, row_lid, "", name, "").await;
            }
            pushnames.push(json!({
                "jid": norm_jid,
                "altJid": alt_jid,
                "name": name,
            }));
        }
        rem_status_messages = rem.status_v3_messages;
    }

    const BATCH_LIMIT: usize = 250;
    let status_cutoff_ms = now_millis() - 86_400_000;
    let mut chats_batch: Vec<Value> = Vec::new();
    let mut msgs_batch: Vec<Value> = Vec::new();
    let mut statuses_batch: Vec<Value> = Vec::new();
    let mut rx_batch: Vec<Value> = Vec::new();
    let mut pins_batch: Vec<Value> = Vec::new();
    let mut revokes_batch: Vec<Value> = Vec::new();

    for conv in conversations {
        let chat_jid = canonical_jid_str(&conv.id);
        let Ok(parsed_chat_jid) = chat_jid.parse::<Jid>() else {
            continue;
        };
        if parsed_chat_jid.is_status_broadcast() {
            for hmsg in conv.messages {
                let Some(web_msg) = hmsg.message.into_option() else { continue };
                normalize_history_status_item(
                    &runtime,
                    &web_msg,
                    &lid_to_pn,
                    &pn_to_lid,
                    status_cutoff_ms,
                    &mut statuses_batch,
                    &mut revokes_batch,
                )
                .await;
            }
            continue;
        }
        if parsed_chat_jid.is_broadcast_list() {
            continue;
        }
        if parsed_chat_jid.is_group() {
            let labels =
                history_member_labels(&conv.participant, &lid_to_pn, &pn_to_lid, shared.as_ref())
                    .await;
            if !labels.is_empty() {
                runtime.emit_json_async(
                    "MEMBER_LABELS_SYNC",
                    json!({ "groupJid": chat_jid, "labels": labels }),
                ).await;
            }
        }
        let conv_eph = conv.ephemeral_expiration.unwrap_or(0);
        if conv_eph > 0 {
            runtime.set_chat_ephemeral(&chat_jid, conv_eph);
        }
        let name = conv
            .name
            .as_deref()
            .or(conv.display_name.as_deref())
            .unwrap_or("")
            .to_string();

        let conv_pn = conv
            .pn_jid
            .as_deref()
            .map(canonical_jid_str)
            .filter(|s| s.ends_with("@s.whatsapp.net"))
            .unwrap_or_default();
        let conv_lid = conv
            .lid_jid
            .as_deref()
            .map(canonical_jid_str)
            .filter(|s| s.ends_with("@lid"))
            .unwrap_or_default();
        if !conv_pn.is_empty() && !conv_lid.is_empty() {
            lid_to_pn.entry(conv_lid.clone()).or_insert_with(|| conv_pn.clone());
            pn_to_lid.entry(conv_pn.clone()).or_insert_with(|| conv_lid.clone());
        }

        let alt_chat_jid = if parsed_chat_jid.is_lid() {
            if !conv_pn.is_empty() {
                conv_pn.clone()
            } else if let Some(pn) = lid_to_pn.get(&chat_jid) {
                pn.clone()
            } else if let Some(client) = runtime.client_arc() {
                client
                    .get_lid_pn_entry(&parsed_chat_jid)
                    .await
                    .ok()
                    .flatten()
                    .filter(|e| !e.phone_number.is_empty())
                    .map(|e| format!("{}@s.whatsapp.net", e.phone_number))
                    .unwrap_or_default()
            } else {
                String::new()
            }
        } else if parsed_chat_jid.is_pn() {
            if !conv_lid.is_empty() {
                conv_lid.clone()
            } else if let Some(lid) = pn_to_lid.get(&chat_jid) {
                lid.clone()
            } else if let Some(client) = runtime.client_arc() {
                client
                    .get_lid_pn_entry(&parsed_chat_jid)
                    .await
                    .ok()
                    .flatten()
                    .filter(|e| !e.lid.is_empty())
                    .map(|e| format!("{}@lid", e.lid))
                    .unwrap_or_default()
            } else {
                String::new()
            }
        } else {
            String::new()
        };

        chats_batch.push(json!({
            "jid": chat_jid,
            "altJid": alt_chat_jid,
            "name": name,
            "isGroup": parsed_chat_jid.is_group(),
            "isCommunityParent": conv.is_parent_group.unwrap_or(false),
            "parentGroupJid": conv.parent_group_id.as_deref().unwrap_or(""),
            "isDefaultSubgroup": conv.is_default_subgroup.unwrap_or(false),
            "unreadCount": conv.unread_count,
            "markedUnread": conv.marked_as_unread.unwrap_or(false),
            "archived": conv.archived.unwrap_or(false),
            "locked": conv.locked.unwrap_or(false),
            "pinned": conv.pinned.unwrap_or(0),
            "muteEndTime": conv.mute_end_time.unwrap_or(0),
            "lastTimestampMs": conv.conversation_timestamp.map(|t| (t as i64) * 1000).unwrap_or(0),
            "ephemeralSec": conv_eph,
        }));

        for hmsg in conv.messages {
            let Some(web_msg) = hmsg.message.into_option() else { continue };
            let Some(key) = web_msg.key.as_option() else { continue };
            let msg_id = key.id.as_deref().unwrap_or("").to_string();
            if msg_id.is_empty() {
                continue;
            }
            let stub_is_revoke = web_msg.message_stub_type
                == Some(wa::web_message_info::StubType::REVOKE.into())
                || web_msg.message_stub_type
                    == Some(wa::web_message_info::StubType::ADMIN_REVOKE.into());
            if stub_is_revoke {
                let ts_ms = web_msg
                    .message_timestamp
                    .map(|s| (s as i64) * 1000)
                    .unwrap_or_else(now_millis);
                revokes_batch.push(json!({
                    "chatJid": chat_jid,
                    "altChatJid": alt_chat_jid,
                    "targetMessageId": msg_id,
                    "senderJid": key.participant.as_deref().map(canonical_jid_str).unwrap_or_default(),
                    "revokedAt": ts_ms,
                    "isStatus": false,
                    "isDeleteForMe": false,
                }));
                continue;
            }
            if let Some(call_stub_body) = match web_msg.message_stub_type {
                Some(t) if t == wa::web_message_info::StubType::CALL_MISSED_VOICE.into() => {
                    Some("Missed voice call|Tap to call back")
                }
                Some(t) if t == wa::web_message_info::StubType::CALL_MISSED_VIDEO.into() => {
                    Some("Missed video call|Tap to call back")
                }
                Some(t) if t == wa::web_message_info::StubType::CALL_MISSED_GROUP_VOICE.into() => {
                    Some("Missed group voice call|Tap to join")
                }
                Some(t) if t == wa::web_message_info::StubType::CALL_MISSED_GROUP_VIDEO.into() => {
                    Some("Missed group video call|Tap to join")
                }
                Some(t)
                    if t == wa::web_message_info::StubType::SILENCED_UNKNOWN_CALLER_AUDIO.into() =>
                {
                    Some("Silenced voice call|Unknown caller")
                }
                Some(t)
                    if t == wa::web_message_info::StubType::SILENCED_UNKNOWN_CALLER_VIDEO.into() =>
                {
                    Some("Silenced video call|Unknown caller")
                }
                _ => None,
            } {
                let ts_ms = web_msg
                    .message_timestamp
                    .map(|s| (s as i64) * 1000)
                    .unwrap_or_else(now_millis);
                let from_me = key.from_me.unwrap_or(false);
                let raw_call_sender = pick_individual_sender(&[
                    key.participant.as_deref(),
                    web_msg.participant.as_deref(),
                    web_msg.original_self_author_user_jid_string.as_deref(),
                ])
                .map(canonical_jid_str)
                .unwrap_or_else(|| if parsed_chat_jid.is_group() { String::new() } else { chat_jid.clone() });
                let call_hint = lid_to_pn
                    .get(&raw_call_sender)
                    .or_else(|| pn_to_lid.get(&raw_call_sender))
                    .map(String::as_str)
                    .unwrap_or("");
                let (call_sender, call_alt_sender) = if raw_call_sender.is_empty() {
                    (String::new(), String::new())
                } else {
                    resolve_dm_chat_pair_local(&runtime, &raw_call_sender, &[call_hint]).await
                };
                msgs_batch.push(json!({
                    "id": msg_id,
                    "chatJid": chat_jid,
                    "altChatJid": alt_chat_jid,
                    "senderJid": call_sender,
                    "altSenderJid": call_alt_sender,
                    "senderName": web_msg.push_name.as_deref().unwrap_or(""),
                    "isFromMe": from_me,
                    "isGroup": parsed_chat_jid.is_group(),
                    "timestamp": ts_ms,
                    "body": call_stub_body,
                    "caption": "",
                    "msgType": "CALL",
                    "mimeType": "",
                    "fileName": "",
                    "mediaPath": "",
                    "durationSec": 0,
                    "fileSize": 0,
                    "waveformCsv": "",
                    "deliveryStatus": if from_me { "SENT" } else { "READ" },
                    "isViewOnce": false,
                    "viewOnceState": "NONE",
                    "isEphemeral": false,
                    "ephemeralDuration": 0,
                    "quotedId": "",
                    "quotedSender": "",
                    "quotedBody": "",
                    "mentionsCsv": "",
                    "reactionSummary": "",
                    "isSync": true,
                }));
                continue;
            }
            let Some(msg_body) = web_msg.message.as_option() else { continue };
            let from_me = key.from_me.unwrap_or(false);
            let sender_raw = pick_individual_sender(&[
                key.participant.as_deref(),
                web_msg.participant.as_deref(),
                web_msg.original_self_author_user_jid_string.as_deref(),
            ])
            .or_else(|| if !from_me && !parsed_chat_jid.is_group() { Some(chat_jid.as_str()) } else { None })
            .unwrap_or("");
            let sender_jid = sender_raw
                .parse::<Jid>()
                .unwrap_or_default();
            let sender_canon = if sender_raw.is_empty() {
                String::new()
            } else {
                canonical_jid_str(&sender_jid.to_string())
            };
            let mut sender_alt_opt: Option<Jid> = if sender_canon.is_empty() {
                None
            } else if sender_jid.is_lid() {
                lid_to_pn.get(&sender_canon).and_then(|s| s.parse().ok())
            } else if sender_jid.is_pn() {
                pn_to_lid.get(&sender_canon).and_then(|s| s.parse().ok())
            } else {
                None
            };
            if sender_alt_opt.is_none() && (sender_jid.is_lid() || sender_jid.is_pn()) {
                if let Some(client) = runtime.client_arc() {
                    if let Ok(Some(entry)) = client.get_lid_pn_entry(&sender_jid).await {
                        let alt_s = if sender_jid.is_lid() && !entry.phone_number.is_empty() {
                            format!("{}@s.whatsapp.net", entry.phone_number)
                        } else if sender_jid.is_pn() && !entry.lid.is_empty() {
                            format!("{}@lid", entry.lid)
                        } else {
                            String::new()
                        };
                        if !alt_s.is_empty() {
                            sender_alt_opt = alt_s.parse().ok();
                        }
                    }
                }
            }
            let alt_sender_canon = sender_alt_opt
                .as_ref()
                .map(|j| canonical_jid_str(&j.to_string()))
                .unwrap_or_default();
            let raw_push = web_msg
                .push_name
                .as_deref()
                .map(str::trim)
                .filter(|s| !s.is_empty())
                .or_else(|| web_msg.verified_biz_name.as_deref().map(str::trim))
                .unwrap_or("");
            let usable_web_push = (!raw_push.is_empty() && raw_push.chars().any(|c| c.is_alphanumeric()))
                .then_some(raw_push);
            if let (Some(p), false) = (usable_web_push, sender_canon.is_empty()) {
                history_pushnames.entry(sender_canon.clone()).or_insert_with(|| p.to_string());
                if !alt_sender_canon.is_empty() {
                    history_pushnames.entry(alt_sender_canon.clone()).or_insert_with(|| p.to_string());
                }
            }
            let resolved_push: String = if let Some(p) = usable_web_push {
                p.to_string()
            } else if !from_me && !sender_canon.is_empty() {
                let cached_hist = history_pushnames
                    .get(&sender_canon)
                    .or_else(|| history_pushnames.get(&alt_sender_canon))
                    .cloned();
                if let Some(name) = cached_hist {
                    name
                } else if let Some(ref sdb) = shared {
                    let meta = match get_contact_meta(sdb, &sender_canon).await {
                        Some(m) => Some(m),
                        None if !alt_sender_canon.is_empty() => get_contact_meta(sdb, &alt_sender_canon).await,
                        None => None,
                    };
                    meta.map(|m| {
                        if !m.full_name.is_empty() {
                            m.full_name
                        } else if !m.business_name.is_empty() {
                            m.business_name
                        } else {
                            m.push_name
                        }
                    })
                    .unwrap_or_default()
                } else {
                    String::new()
                }
            } else {
                String::new()
            };

            let mut info = whatsapp_rust::types::message::MessageInfo::default();
            info.id = msg_id.clone().into();
            info.source.chat = parsed_chat_jid.clone();
            if !alt_chat_jid.is_empty() {
                info.source.recipient_alt = alt_chat_jid.parse().ok();
            }
            info.source.sender = sender_jid;
            info.source.sender_alt = sender_alt_opt;
            info.source.is_from_me = from_me;
            info.source.is_group = parsed_chat_jid.is_group();
            info.push_name = resolved_push.into();
            if let Some(secs) = web_msg.message_timestamp {
                if let Some(ts) = whatsapp_rust::wacore::time::Timestamp::from_secs(secs as i64) {
                    info.timestamp = ts;
                }
            }

            // History keeps the tick state WhatsApp saved for our own messages. Without this every
            // synced message from us showed a single grey tick.
            let synced_own_status = if !from_me {
                None
            } else if matches!(web_msg.status, Some(wa::web_message_info::Status::PLAYED)) {
                Some("PLAYED")
            } else if matches!(web_msg.status, Some(wa::web_message_info::Status::READ)) {
                Some("READ")
            } else if matches!(web_msg.status, Some(wa::web_message_info::Status::DELIVERY_ACK)) {
                Some("DELIVERED")
            } else {
                None
            };

            // A poll from history keeps its key on the history record, not inside the message,
            // and the votes already cast come along with it. Save the key so the poll can be
            // voted on and new votes read, and show the earlier votes. Nothing is sent.
            {
                use whatsapp_rust::wacore::proto_helpers::MessageExt;
                if let Some(def) = crate::polls::extract_poll(msg_body.get_base_message()) {
                    let poll_chat = info.source.chat.to_string();
                    if let Some(secret) = web_msg.message_secret.as_ref().filter(|s| s.len() == 32) {
                        crate::polls::remember_poll(
                            &runtime,
                            &msg_id,
                            &poll_chat,
                            &info.source.sender.to_non_ad().to_string(),
                            secret,
                            &def,
                        )
                        .await;
                    }
                    let def = crate::polls::known_options(&runtime, &msg_id)
                        .await
                        .filter(|known| known.len() > def.options.len())
                        .map(|options| crate::polls::PollDefinition { options, selectable: def.selectable })
                        .unwrap_or(def);
                    crate::polls::apply_history_votes(&runtime, &poll_chat, &msg_id, &def, &web_msg.poll_updates).await;
                }
            }

            match normalize_message(&runtime, &info, msg_body, true).await {
                NormalizedItem::Message(mut m) => {
                    if let Some(st) = synced_own_status {
                        m["deliveryStatus"] = json!(st);
                    }
                    msgs_batch.push(m)
                }
                NormalizedItem::Reaction(r) => rx_batch.push(r),
                NormalizedItem::Pin(p) => pins_batch.push(p),
                NormalizedItem::Revoke(rev) => revokes_batch.push(rev),
                NormalizedItem::None => {}
            }

            if msgs_batch.len() + statuses_batch.len() >= BATCH_LIMIT {
                runtime.emit_json_async(
                    "HISTORY_SYNC_BATCH",
                    json!({
                        "syncType": sync_type,
                        "progress": progress,
                        "pushnames": std::mem::take(&mut pushnames),
                        "chats": std::mem::take(&mut chats_batch),
                        "messages": std::mem::take(&mut msgs_batch),
                        "statuses": std::mem::take(&mut statuses_batch),
                        "reactions": std::mem::take(&mut rx_batch),
                        "pins": std::mem::take(&mut pins_batch),
                        "revokes": std::mem::take(&mut revokes_batch),
                        "isFinal": false,
                    }),
                ).await;
            }
        }
    }

    for web_msg in rem_status_messages {
        normalize_history_status_item(
            &runtime,
            &web_msg,
            &lid_to_pn,
            &pn_to_lid,
            status_cutoff_ms,
            &mut statuses_batch,
            &mut revokes_batch,
        )
        .await;
    }

    runtime.emit_json_async(
        "HISTORY_SYNC_BATCH",
        json!({
            "syncType": sync_type,
            "progress": progress,
            "pushnames": pushnames,
            "chats": chats_batch,
            "messages": msgs_batch,
            "statuses": statuses_batch,
            "reactions": rx_batch,
            "pins": pins_batch,
            "revokes": revokes_batch,
            "isFinal": true,
        }),
    ).await;
}

#[cfg(test)]
mod member_label_tests {
    use super::*;
    use whatsapp_rust::waproto::protobuf::MessageField;

    fn participant(jid: &str, label: Option<(&str, i64)>) -> wa::GroupParticipant {
        let mut p = wa::GroupParticipant::default();
        p.user_jid = jid.to_string();
        if let Some((l, ts)) = label {
            let mut ml = wa::MemberLabel::default();
            ml.label = Some(l.to_string());
            ml.label_timestamp = Some(ts);
            p.member_label = MessageField::some(ml);
        }
        p
    }

    #[tokio::test]
    async fn history_member_list_yields_labels_under_both_ids() {
        let lid_to_pn: HashMap<String, String> =
            [("111@lid".to_string(), "222@s.whatsapp.net".to_string())].into();
        let pn_to_lid: HashMap<String, String> =
            [("222@s.whatsapp.net".to_string(), "111@lid".to_string())].into();
        let out = history_member_labels(
            &[
                participant("111@lid", Some(("Moderator", 1_700_000_000))),
                participant("333@lid", None),
            ],
            &lid_to_pn,
            &pn_to_lid,
            None,
        )
        .await;
        assert_eq!(out.len(), 1, "members without a label entry say nothing");
        assert_eq!(out[0]["memberJids"], json!(["111@lid", "222@s.whatsapp.net"]));
        assert_eq!(out[0]["label"], "Moderator");
        assert_eq!(out[0]["labelTsMs"], 1_700_000_000_000_i64);
    }

    #[test]
    fn wire_node_summary_formats_attrs_and_children() {
        use whatsapp_rust::wacore_binary::builder::NodeBuilder;

        let node = NodeBuilder::new("stream:error")
            .attr("code", "516")
            .children([NodeBuilder::new("conflict")
                .attr("type", "device_removed")
                .build()])
            .build();
        let summary = format_wire_node_summary(Some(&node));
        assert!(summary.contains("stream:error[code=516]"));
        assert!(summary.contains("conflict(type=device_removed)"));
        assert_eq!(format_wire_node_summary(None), "");
    }
}

#[cfg(test)]
mod server_ack_tests {
    use super::*;

    fn ack(id: &str, class: Option<&str>, error: Option<&str>) -> ServerAck {
        ServerAck::builder()
            .id(id.to_string())
            .maybe_class(class.map(str::to_string))
            .maybe_error(error.map(str::to_string))
            .build()
    }

    #[test]
    fn a_message_ack_goes_to_the_app() {
        let payload = server_ack_payload(&ack("3EB0ABC", Some("message"), None)).expect("message ack");
        assert_eq!(payload["id"], "3EB0ABC");
        assert_eq!(payload["error"], "");
        assert_eq!(payload["t"], 0);
    }

    #[test]
    fn a_nack_carries_its_code() {
        let payload = server_ack_payload(&ack("3EB0ABC", Some("message"), Some("479"))).expect("message nack");
        assert_eq!(payload["error"], "479");
    }

    #[test]
    fn other_acks_stay_in_the_bridge() {
        assert!(server_ack_payload(&ack("R1", Some("receipt"), None)).is_none());
        assert!(server_ack_payload(&ack("N1", Some("notification"), None)).is_none());
        assert!(server_ack_payload(&ack("C1", Some("call"), None)).is_none());
        assert!(server_ack_payload(&ack("X1", None, None)).is_none());
        assert!(server_ack_payload(&ack("", Some("message"), None)).is_none());
    }
}

#[cfg(test)]
mod delete_range_tests {
    use super::*;
    use wa::sync_action_value::{SyncActionMessage, SyncActionMessageRange};

    fn named(id: &str) -> SyncActionMessage {
        let mut key = wa::MessageKey::default();
        key.id = Some(id.to_string());
        let mut message = SyncActionMessage::default();
        message.key = whatsapp_rust::waproto::protobuf::MessageField::some(key);
        message
    }

    #[test]
    fn a_range_keeps_its_time_and_messages() {
        let mut range = SyncActionMessageRange::default();
        range.last_message_timestamp = Some(1_700_000_000);
        range.last_system_message_timestamp = Some(1_700_000_060);
        range.messages = vec![named("M1"), named("")];
        assert_eq!(
            delete_range_json(Some(&range), Some(1_800_000_000_000)),
            json!({ "upToMs": 1_700_000_000_999_i64, "noticesUpToMs": 1_700_000_060_999_i64, "messageIds": ["M1"] })
        );
    }

    #[test]
    fn notices_never_stop_before_the_messages() {
        let mut range = SyncActionMessageRange::default();
        range.last_message_timestamp = Some(1_700_000_000);
        assert_eq!(delete_range_json(Some(&range), None)["noticesUpToMs"], 1_700_000_000_999_i64);
    }

    #[test]
    fn milliseconds_are_not_multiplied_again() {
        assert_eq!(end_of_second_ms(1_700_000_000_123), 1_700_000_000_123);
    }

    #[test]
    fn without_a_range_it_covers_what_was_there_when_it_was_made() {
        assert_eq!(delete_range_json(None, Some(5_000))["upToMs"], 5_000);
        assert!(delete_range_json(None, None).is_null());
    }
}
