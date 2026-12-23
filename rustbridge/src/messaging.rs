use std::path::Path;
use std::sync::Arc;

use serde_json::{json, Value};
use whatsapp_rust::download::DownloadLimits;
use whatsapp_rust::features::{ChatActivity, MediaReuploadRequest, MediaRetryResult};
use whatsapp_rust::http::UreqHttpClient;
use whatsapp_rust::proto_helpers::MessageExt;
use whatsapp_rust::send::{EditRequest, PinDuration, RevokeType, SendOptions, SendRequest};
use whatsapp_rust::types::message::MessageInfo;
use whatsapp_rust::upload::{UploadOptions, UploadResponse};
use whatsapp_rust::wacore::download::MediaType;
use whatsapp_rust::wacore::proto_helpers::build_reaction_message;
use whatsapp_rust::wacore::types::message_ref::{MessageId, MessageRef};
use whatsapp_rust::wacore_binary::{Jid, JidExt};
use whatsapp_rust::waproto::protobuf::MessageField;
use whatsapp_rust::waproto::whatsapp as wa;

use crate::contacts_groups::{download_cdn_bytes, resolve_dm_chat_pair_local};
use crate::jid_helpers::{canonical_jid_str, parse_jid_flexible, split_csv};
use crate::meta_db::{
    find_existing_media_file, get_contact_meta, get_media_meta, mark_newsletter_synced,
    save_media_bytes, should_sync_newsletter, upsert_contact_meta, upsert_media_meta,
    MediaMetaRow,
};
use crate::recipient_lid::{learn_recipient_lid, synced_chat_jid};
use crate::runtime::{looks_like_rate_limit_error, now_millis, now_secs, BridgeRuntime};

pub enum NormalizedItem {
    Message(Value),
    Reaction(Value),
    Pin(Value),
    Revoke(Value),
    None,
}

/// Normalizes an inbound or history message into Wupp's exact JSON shape, caching contact and media metadata.
/// The `<bot edit="…">` step of a streamed Meta AI answer, or "" for an ordinary message.
fn bot_edit_kind(info: &MessageInfo) -> &'static str {
    use whatsapp_rust::types::message::BotEditType;
    match info.bot_info.as_ref().and_then(|b| b.edit_type) {
        Some(BotEditType::First) => "first",
        Some(BotEditType::Inner) => "inner",
        Some(BotEditType::Last) => "last",
        None => "",
    }
}

/// The message that opens an album: how many photos and videos will follow.
fn album_message(images: u32, videos: u32) -> wa::Message {
    let mut album = wa::message::AlbumMessage::default();
    album.expected_image_count = Some(images);
    album.expected_video_count = Some(videos);
    let mut msg = wa::Message::default();
    msg.album_message = MessageField::some(album);
    msg
}

/// The key of the album a photo or video belongs to, when it was sent as part of one.
fn album_parent_key(to: &Jid, meta: Option<&OutboundMediaMeta>, media_type: MediaType) -> Option<wa::MessageKey> {
    let parent = meta.map(|m| m.album_parent_id.as_str()).filter(|id| !id.is_empty())?;
    if !matches!(media_type, MediaType::Image | MediaType::Video) {
        return None;
    }
    let mut key = wa::MessageKey::default();
    key.remote_jid = Some(to.to_string());
    key.from_me = Some(true);
    key.id = Some(parent.to_string());
    Some(key)
}

/// The business name a sender's message carries, or "" for a regular account or your own message.
fn verified_business_name(info: &MessageInfo) -> String {
    if info.source.is_from_me {
        return String::new();
    }
    info.verified_name
        .as_ref()
        .and_then(|v| v.name.as_deref())
        .map(str::trim)
        .filter(|n| n.chars().any(|c| c.is_alphanumeric()))
        .unwrap_or_default()
        .to_string()
}

/// True for a message someone sent you through their broadcast list (not status updates,
/// and not your own list messages, which stay with the list).
fn is_received_broadcast_list(chat: &Jid, is_from_me: bool) -> bool {
    !is_from_me && chat.is_broadcast_list() && !chat.is_status_broadcast()
}

pub async fn normalize_message(
    runtime: &Arc<BridgeRuntime>,
    info: &MessageInfo,
    raw_msg: &wa::Message,
    from_history: bool,
) -> NormalizedItem {
    let base = raw_msg.get_base_message();
    // A broadcast list message you receive belongs in the sender's own chat, like WhatsApp
    // shows it. Its chat is the sender's list (`<id>@broadcast`), which Wupp never lists.
    let is_broadcast = is_received_broadcast_list(&info.source.chat, info.source.is_from_me);
    let raw_chat_jid = if is_broadcast {
        canonical_jid_str(&info.source.sender.to_non_ad().to_string())
    } else {
        canonical_jid_str(&info.source.chat.to_string())
    };
    let rec_alt_hint = info
        .source
        .recipient_alt
        .as_ref()
        .map(|j| canonical_jid_str(&j.to_string()))
        .unwrap_or_default();
    let alt_sender_hint = info
        .source
        .sender_alt
        .as_ref()
        .map(|j| canonical_jid_str(&j.to_string()))
        .unwrap_or_default();
    let (chat_jid, alt_chat_jid) = if info.source.is_group
        || info.source.chat.is_group()
        || info.is_status_stanza
        || info.source.chat.is_status_broadcast()
    {
        (raw_chat_jid, rec_alt_hint)
    } else {
        // The sender's alt names the chat only when they sent it. On your own message the
        // sender is you, and only `recipient_alt` says who the chat is with.
        let chat_sender_hint = if info.source.is_from_me { "" } else { alt_sender_hint.as_str() };
        resolve_dm_chat_pair_local(runtime, &raw_chat_jid, &[rec_alt_hint.as_str(), chat_sender_hint]).await
    };
    let raw_sender = canonical_jid_str(&info.source.sender.to_string());
    let initial_sender = if (info.source.is_group || info.source.chat.is_group())
        && (raw_sender == chat_jid || info.source.sender.is_group())
    {
        if !alt_sender_hint.is_empty() && !alt_sender_hint.ends_with("@g.us") && alt_sender_hint != chat_jid {
            alt_sender_hint.clone()
        } else {
            String::new()
        }
    } else {
        raw_sender
    };
    let (sender_jid, alt_sender_jid) = if initial_sender.is_empty() {
        (String::new(), alt_sender_hint)
    } else {
        resolve_dm_chat_pair_local(runtime, &initial_sender, &[&alt_sender_hint]).await
    };

    let ts_ms = info.timestamp.as_millis();
    let msg_id = info.id.to_string();
    let is_status = info.is_status_stanza || info.source.chat.is_status_broadcast();

    // A business's own name comes in its verified-name certificate, not its push name, which
    // businesses often leave empty. WhatsApp shows that name instead of the number.
    let business_name = verified_business_name(info);
    let mut effective_sender_name = if info.push_name.chars().any(|c| c.is_alphanumeric()) {
        info.push_name.trim().to_string()
    } else if !info.source.is_from_me {
        business_name.clone()
    } else {
        String::new()
    };

    if let Some(shared) = runtime.shared_db_arc() {
        if !sender_jid.is_empty() && !effective_sender_name.is_empty() {
            let (lid, pn) = if sender_jid.ends_with("@lid") {
                (
                    sender_jid.as_str(),
                    if alt_sender_jid.ends_with("@s.whatsapp.net") {
                        alt_sender_jid.as_str()
                    } else {
                        ""
                    },
                )
            } else if sender_jid.ends_with("@s.whatsapp.net") {
                (
                    if alt_sender_jid.ends_with("@lid") {
                        alt_sender_jid.as_str()
                    } else {
                        ""
                    },
                    sender_jid.as_str(),
                )
            } else {
                ("", "")
            };
            if !pn.is_empty() || !lid.is_empty() {
                let key = if !pn.is_empty() { pn } else { lid };
                let push = if business_name.is_empty() || effective_sender_name != business_name {
                    effective_sender_name.as_str()
                } else {
                    ""
                };
                let _ = upsert_contact_meta(&shared, key, lid, "", push, &business_name).await;
            }
        } else if !info.source.is_from_me
            && (!sender_jid.is_empty() || !alt_sender_jid.is_empty())
            && effective_sender_name.is_empty()
        {
            let row_opt = if !sender_jid.is_empty() {
                match get_contact_meta(&shared, &sender_jid).await {
                    Some(r) => Some(r),
                    None if !alt_sender_jid.is_empty() => get_contact_meta(&shared, &alt_sender_jid).await,
                    None => None,
                }
            } else {
                get_contact_meta(&shared, &alt_sender_jid).await
            };
            if let Some(row) = row_opt {
                effective_sender_name = if !row.full_name.is_empty() {
                    row.full_name
                } else if !row.business_name.is_empty() {
                    row.business_name
                } else {
                    row.push_name
                };
            }
        }
    }

    // Someone's scheduled message, still locked: keep it hidden until WhatsApp reveals it,
    // instead of passing on an empty "unknown" message.
    if crate::scheduled::hold_envelope(runtime, info, raw_msg).await {
        return NormalizedItem::None;
    }

    if let Some(proto_msg) = base.protocol_message.as_option() {
        let target_id = proto_msg
            .key
            .as_option()
            .and_then(|k| k.id.clone())
            .unwrap_or_default();

        if let Some(edited) = proto_msg.edited_message.as_option() {
            let new_body = extract_text_or_caption(edited);
            // A step of a Meta AI answer with nothing to read yet must not blank what is shown.
            let unreadable = new_body.is_empty()
                && crate::rich_response::text(edited.get_base_message()).is_some();
            if !from_history && !unreadable {
                runtime.emit_json_async(
                    "MESSAGE_EDIT",
                    json!({
                        "chatJid": chat_jid,
                        "altChatJid": alt_chat_jid,
                        "targetMessageId": target_id,
                        "newBody": new_body,
                        "editedAt": ts_ms,
                        // Meta AI writes its answer as a run of edits ("first", "inner",
                        // "last"). Those are one answer being typed, not a person's edit.
                        "botEdit": bot_edit_kind(info),
                    }),
                ).await;
            }
            return NormalizedItem::None;
        }

        if proto_msg.r#type == Some(wa::message::protocol_message::Type::REVOKE.into())
            && !target_id.is_empty()
        {
            let rev = json!({
                "chatJid": chat_jid,
                "altChatJid": alt_chat_jid,
                "targetMessageId": target_id,
                "senderJid": sender_jid,
                "altSenderJid": alt_sender_jid,
                "revokedAt": ts_ms,
                "isStatus": is_status,
                "isDeleteForMe": false,
            });
            if !from_history {
                runtime.emit_json_async("MESSAGE_REVOKE", rev.clone()).await;
            }
            return NormalizedItem::Revoke(rev);
        }

        // A member set, changed or removed their group label (#403). This is the message the
        // official app sends, so it is the authoritative update; an empty label means removed.
        // The sender cancelled a scheduled message: forget the locked copy.
        if proto_msg.r#type == Some(wa::message::protocol_message::Type::MESSAGE_UNSCHEDULE.into()) {
            crate::scheduled::drop_unscheduled(runtime, &target_id).await;
            return NormalizedItem::None;
        }

        if proto_msg.r#type
            == Some(wa::message::protocol_message::Type::GROUP_MEMBER_LABEL_CHANGE.into())
        {
            if chat_jid.ends_with("@g.us") {
                if let Some(ml) = proto_msg.member_label.as_option() {
                    runtime.emit_json_async(
                        "MEMBER_LABEL_UPDATE",
                        json!({
                            "groupJid": chat_jid,
                            "memberJids": [sender_jid, alt_sender_jid],
                            "label": clean_member_label(ml.label.as_deref().unwrap_or("")),
                            "labelTsMs": member_label_ts_ms(ml.label_timestamp, ts_ms),
                            "explicit": true,
                        }),
                    ).await;
                }
            }
            return NormalizedItem::None;
        }

        if proto_msg.r#type == Some(wa::message::protocol_message::Type::EPHEMERAL_SETTING.into()) {
            let exp_sec = proto_msg.ephemeral_expiration.unwrap_or(0);
            runtime.set_chat_ephemeral(&chat_jid, exp_sec);
            if !from_history {
                runtime.emit_json_async(
                    "CHAT_META_UPDATE",
                    json!({
                        "kind": "EPHEMERAL",
                        "jid": chat_jid,
                        "altJid": alt_chat_jid,
                        "ephemeralSec": exp_sec,
                        "timestamp": ts_ms,
                    }),
                ).await;
            }
            return NormalizedItem::None;
        }
    }

    if let Some(react) = base.reaction_message.as_option() {
        let emoji = react.text.clone().unwrap_or_default();
        let target_id = react
            .key
            .as_option()
            .and_then(|k| k.id.clone())
            .unwrap_or_default();
        let rx = json!({
            "chatJid": chat_jid,
            "altChatJid": alt_chat_jid,
            "targetMessageId": target_id,
            "senderJid": sender_jid,
            "altSenderJid": alt_sender_jid,
            "senderName": effective_sender_name,
            "isFromMe": info.source.is_from_me,
            "emoji": emoji,
            "timestamp": ts_ms,
        });
        if !from_history {
            runtime.emit_json_async("MESSAGE_REACTION", rx.clone()).await;
        }
        return NormalizedItem::Reaction(rx);
    }

    if let Some(pin) = base.pin_in_chat_message.as_option() {
        let target_id = pin
            .key
            .as_option()
            .and_then(|k| k.id.clone())
            .unwrap_or_default();
        let is_unpin = pin
            .r#type
            .as_ref()
            .map(|t| format!("{t:?}").to_ascii_lowercase().contains("unpin"))
            .unwrap_or(false);
        let dur_secs = raw_msg
            .message_context_info
            .as_option()
            .and_then(|m| m.message_add_on_duration_in_secs)
            .unwrap_or(0);
        let pin_json = json!({
            "chatJid": chat_jid,
            "altChatJid": alt_chat_jid,
            "targetMessageId": target_id,
            "senderJid": sender_jid,
            "altSenderJid": alt_sender_jid,
            "isFromMe": info.source.is_from_me,
            "isUnpin": is_unpin,
            "durationSec": dur_secs,
            "timestamp": ts_ms,
        });
        if !from_history {
            runtime.emit_json_async("MESSAGE_PIN_IN_CHAT", pin_json.clone()).await;
        }
        return NormalizedItem::Pin(pin_json);
    }

    // A poll vote (#443): decrypt it and pass the picked options on. It is never a chat bubble.
    if let Some(update) = base.poll_update_message.as_option() {
        crate::polls::handle_vote(runtime, info, update).await;
        return NormalizedItem::None;
    }
    // Someone added an option to a poll that allows it. Never a chat bubble either.
    if let Some(add) = base.poll_add_option_message.as_option() {
        crate::polls::handle_add_option(runtime, add).await;
        return NormalizedItem::None;
    }

    let ContextFields {
        quoted_id,
        quoted_sender: raw_quoted_sender,
        quoted_body,
        quoted_type,
        quoted_thumb,
        mentions_csv,
        expiration: eph_sec,
    } = extract_context_fields(raw_msg, None, &chat_jid);
    let quoted_sender = if raw_quoted_sender.ends_with("@lid") {
        let (canon_q, _) = resolve_dm_chat_pair_local(runtime, &raw_quoted_sender, &[]).await;
        canon_q
    } else {
        raw_quoted_sender
    };
    let is_ephemeral = raw_msg.is_ephemeral() || eph_sec > 0;
    // Businesses often send button messages inside a view-once wrapper so they show on every
    // device. Those are normal messages, not view-once photos.
    let is_view_once = raw_msg.is_view_once() && !crate::interactive::is_interactive(base);
    if !from_history && eph_sec > 0 && !is_status {
        runtime.set_chat_ephemeral(&chat_jid, eph_sec as u32);
    }

    let (msg_type, body, caption, mime, file_name, duration_sec, file_size, waveform_csv, meta_opt) =
        classify_message(base, &msg_id, &chat_jid, &sender_jid, info.source.is_from_me);
    let link_preview = extract_link_preview(base);

    let mut local_media_path = String::new();
    let was_wanted = runtime.take_wanted_media(&msg_id);
    let has_view_once_keys = meta_opt
        .as_ref()
        .is_some_and(|m| m.media_key.len() == 32 && !m.direct_path.is_empty());
    if let Some(meta) = meta_opt {
        let has_meta = !meta.media_key.is_empty() || !meta.direct_path.is_empty();
        if has_meta {
            let files_dir = runtime.files_dir_string();
            let mut found_existing = false;
            if let Some(existing) = find_existing_media_file(
                &files_dir,
                &msg_id,
                &meta.msg_type,
                &meta.mime_type,
                &meta.file_name,
            ) {
                found_existing = true;
                local_media_path = existing.clone();
                if was_wanted {
                    let fsize = std::fs::metadata(&existing).map(|m| m.len() as usize).unwrap_or(0);
                    runtime.emit_json_async(
                        "MEDIA_DOWNLOADED",
                        json!({
                            "messageId": msg_id,
                            "chatJid": chat_jid,
                            "localPath": existing,
                            "sha256": "",
                            "fileSize": fsize,
                            "isViewOnce": is_view_once,
                            "isStatus": is_status,
                            "isHistorical": from_history,
                            "isFromMe": info.source.is_from_me,
                            "mediaType": meta.msg_type,
                            "mimeType": meta.mime_type,
                            "waveformCsv": "",
                        }),
                    ).await;
                }
            }
            if !found_existing
                && !files_dir.is_empty()
                && (was_wanted
                    // View-once media is only fetched in View Once mode (native Android
                    // companion, test builds). A standard companion leaves it to the phone.
                    || (is_view_once
                        && runtime.is_android_companion()
                        && !from_history
                        && !info.source.is_from_me
                        && meta.media_key.len() == 32
                        && !meta.direct_path.is_empty())
                    || (!is_view_once
                        && ((!from_history
                            && runtime.is_auto_download_enabled_for_chat(&meta.msg_type, &chat_jid))
                            || (from_history
                                && is_status
                                && meta.msg_type == "IMAGE"
                                && runtime.is_auto_download_enabled_for_chat("IMAGE", &chat_jid)))))
            {
                let express = crate::runtime::is_express_media_download(
                    &meta.msg_type,
                    from_history,
                    was_wanted,
                );
                spawn_auto_download(
                    Arc::clone(runtime),
                    meta.clone(),
                    is_view_once,
                    is_status,
                    from_history,
                    None,
                    express,
                );
            }
            if let Some(shared) = runtime.shared_db_arc() {
                let _ = upsert_media_meta(&shared, meta).await;
            }
        }
    }

    // A sticker with sound carries a whole audio message inside it (#403). Save its download
    // details under a separate id so the app can fetch it on demand, when the user taps the
    // speaker. Nothing is downloaded here.
    if msg_type == "STICKER"
        && let Some(sound) = base.sticker_message.as_option().and_then(sticker_sound)
        && let Some(shared) = runtime.shared_db_arc()
    {
        let row = sticker_sound_meta(sound, &msg_id, &chat_jid, &sender_jid, info.source.is_from_me);
        let _ = upsert_media_meta(&shared, row).await;
    }

    // The small preview that comes with a sticker, shown before it is downloaded (#403).
    if msg_type == "STICKER" {
        if let Some(png) = base.sticker_message.as_option().and_then(|st| st.png_thumbnail.as_ref()) {
            let dir = runtime.files_dir_string();
            if !dir.is_empty() && !png.is_empty() && png.len() <= 64 * 1024 {
                let thumb_dir = Path::new(&dir).join("media").join("sticker_thumbs");
                let thumb_path = thumb_dir.join(format!("{}.png", crate::jid_helpers::safe_file_component(&msg_id)));
                if !thumb_path.exists() && std::fs::create_dir_all(&thumb_dir).is_ok() {
                    let _ = std::fs::write(&thumb_path, png);
                }
            }
        }
    }

    // The small preview pictures that came inside the message (#481): this photo or video's own
    // (shown blurred until it's downloaded), and the one of the photo or video this replies to
    // (shown in the reply bar). Statuses keep theirs too, for the Updates cards and the viewer
    // while the status downloads. Nothing is fetched: both arrived with the message. View-once
    // media keeps no preview.
    {
        let dir = runtime.files_dir_string();
        if !is_view_once
            && (msg_type == "IMAGE" || msg_type == "VIDEO" || msg_type == "GIF")
            && let Some(jpeg) = media_jpeg_thumbnail(base)
        {
            save_media_thumb(&dir, &msg_id, jpeg);
        }
        // The picture at the top of a business message, shown blurred until it's downloaded.
        if msg_type == "INTERACTIVE"
            && let Some(jpeg) = crate::interactive::header_thumbnail(base)
                .filter(|b| !b.is_empty() && b.len() <= MAX_MEDIA_THUMB_BYTES)
        {
            save_media_thumb(&dir, &msg_id, jpeg);
        }
        if let Some(jpeg) = quoted_thumb.as_deref() {
            save_media_thumb(&dir, &quoted_id, jpeg);
        }
    }

    // Photo and video size as sent, so the app can lay out the bubble at its real shape before
    // the file is downloaded (no jump when it loads).
    let (media_w, media_h) = extract_media_dimensions(base);

    // Only messages that actually carry a label say anything about it. Most messages (plain
    // text in particular) carry no context info at all, which must not wipe a stored label.
    let member_label = extract_member_label(raw_msg, ts_ms);
    let (is_forwarded, forwarding_score) = extract_forwarded(raw_msg);

    // Polls (#443): keep the poll's key here so votes can be read, and hand the options to the app.
    let poll_def = if msg_type == "POLL" { crate::polls::extract_poll(base) } else { None };
    if let Some(def) = poll_def.as_ref()
        && let Some(secret) = crate::polls::extract_secret(raw_msg, base)
    {
        crate::polls::remember_poll(
            runtime,
            &msg_id,
            &info.source.chat.to_string(),
            &info.source.sender.to_non_ad().to_string(),
            &secret,
            def,
        )
        .await;
    }

    let mut payload = json!({
        "id": msg_id,
        "chatJid": chat_jid,
        "altChatJid": alt_chat_jid,
        "senderJid": sender_jid,
        "altSenderJid": alt_sender_jid,
        "senderName": effective_sender_name,
        "isFromMe": info.source.is_from_me,
        "isGroup": info.source.is_group || info.source.chat.is_group(),
        "timestamp": ts_ms,
        "body": body,
        "caption": caption,
        "msgType": msg_type,
        "mimeType": mime,
        "fileName": file_name,
        "mediaPath": local_media_path,
        "durationSec": duration_sec,
        "fileSize": file_size,
        "mediaWidth": media_w,
        "mediaHeight": media_h,
        "waveformCsv": waveform_csv,
        "deliveryStatus": if info.source.is_from_me { "SENT" } else { "DELIVERED" },
        "isViewOnce": is_view_once,
        "viewOnceState": if is_view_once {
            if !local_media_path.is_empty() || has_view_once_keys {
                "AVAILABLE"
            } else {
                "PENDING"
            }
        } else {
            "NONE"
        },
        "isEphemeral": is_ephemeral,
        "ephemeralDuration": eph_sec,
        "quotedId": quoted_id,
        "quotedSender": quoted_sender,
        "quotedBody": quoted_body,
        "quotedType": quoted_type,
        "mentionsCsv": mentions_csv,
        "isForwarded": is_forwarded,
        "forwardingScore": forwarding_score,
        "memberLabel": member_label.as_ref().map(|(l, _)| l.as_str()).unwrap_or(""),
        "memberLabelTsMs": member_label.as_ref().map(|(_, t)| *t).unwrap_or(0),
        "hasMemberLabel": member_label.is_some(),
        "hdParentId": extract_dual_upload_parent_id(raw_msg),
        "albumParentId": extract_album_parent_id(raw_msg),
        "isBroadcast": is_broadcast,
        "reactionSummary": "",
        "isSync": from_history,
        "linkPreview": link_preview,
    });
    if let Some(def) = poll_def {
        // Options people added after the poll was sent are kept by the bridge; show them too.
        let options = match crate::polls::known_options(runtime, &msg_id).await {
            Some(known) if def.options.iter().all(|o| known.contains(o)) && known.len() > def.options.len() => known,
            _ => def.options.clone(),
        };
        payload["pollOptions"] = json!(options);
        payload["pollSelectable"] = json!(def.selectable);
    }
    // Business message (buttons, list, cards): the text and buttons the app draws.
    if msg_type == "INTERACTIVE"
        && let Some(card) = crate::interactive::extract(base)
    {
        payload["interactive"] = card.to_json();
    }

    if !from_history {
        if is_status {
            runtime.emit_json_async("STATUS_UPSERT", payload.clone()).await;
        } else {
            runtime.emit_json_async("MESSAGE_UPSERT", payload.clone()).await;
        }
    }
    NormalizedItem::Message(payload)
}

fn extract_text_or_caption(msg: &wa::Message) -> String {
    if let Some(t) = msg.text_content() {
        return t.to_string();
    }
    if let Some(c) = msg.get_caption() {
        return c.to_string();
    }
    crate::rich_response::text(msg.get_base_message()).unwrap_or_default()
}

/// Whether this message was forwarded, and its forward count (`forwarding_score`). A first
/// forward carries the label with a count of 0, the way WhatsApp Web sends it.
fn extract_forwarded(msg: &wa::Message) -> (bool, u32) {
    match msg.context_info() {
        Some(ctx) if ctx.is_forwarded == Some(true) => (true, ctx.forwarding_score.unwrap_or(0)),
        _ => (false, 0),
    }
}

/// Marks an outgoing message as forwarded with this forward count; `None` sends it as a new
/// message. Keeps any context already on it (ephemeral timer, mentions). A bare text becomes an
/// extended text first, since only that can carry the label.
fn mark_forwarded(message: &mut wa::Message, forward: Option<u32>) {
    let Some(score) = forward else {
        return;
    };
    if let Some(text) = message.conversation.take() {
        let mut ext = wa::message::ExtendedTextMessage::default();
        ext.text = Some(text);
        message.extended_text_message = MessageField::some(ext);
    }
    let mut ctx = message.context_info().cloned().unwrap_or_default();
    ctx.is_forwarded = Some(true);
    ctx.forwarding_score = Some(score);
    message.set_context_info(ctx);
}

/// The sender's group member label (the short tag under their name in groups), when this
/// message carries one: `(label, label time in ms)`. `None` means the message says nothing
/// about the label, which is different from an explicitly empty (removed) label.
fn extract_member_label(msg: &wa::Message, msg_ts_ms: i64) -> Option<(String, i64)> {
    let ml = msg.context_info()?.member_label.as_option()?;
    Some((
        clean_member_label(ml.label.as_deref().unwrap_or("")),
        member_label_ts_ms(ml.label_timestamp, msg_ts_ms),
    ))
}

/// Width and height of a photo or video as the sender reported them, or (0, 0) when unknown
/// or implausible.
fn extract_media_dimensions(base: &wa::Message) -> (u32, u32) {
    let dims = if let Some(img) = base.image_message.as_option() {
        (img.width.unwrap_or(0), img.height.unwrap_or(0))
    } else if let Some(vid) = base.video_message.as_option() {
        (vid.width.unwrap_or(0), vid.height.unwrap_or(0))
    } else if let Some(img) = crate::interactive::header_image(base) {
        (img.width.unwrap_or(0), img.height.unwrap_or(0))
    } else {
        (0, 0)
    };
    match dims {
        (w, h) if (1..=20_000).contains(&w) && (1..=20_000).contains(&h) => (w, h),
        _ => (0, 0),
    }
}

pub(crate) fn clean_member_label(raw: &str) -> String {
    raw.trim()
        .chars()
        .filter(|c| !c.is_control())
        .take(60)
        .collect()
}

/// WhatsApp stamps labels in seconds. Falls back to the carrying message's time so a label
/// seen later in a message never loses to an older one.
pub(crate) fn member_label_ts_ms(label_ts_secs: Option<i64>, fallback_ms: i64) -> i64 {
    match label_ts_secs {
        Some(secs) if secs > 0 => secs.saturating_mul(1000),
        _ => fallback_ms.max(0),
    }
}

/// WhatsApp sends HD photos and videos twice: a normal copy, then an HD copy linked to it.
/// Returns the normal copy's id for the HD one so the app can show only one (#412).
fn extract_dual_upload_parent_id(raw: &wa::Message) -> String {
    use wa::message_association::AssociationType as A;
    let inner = raw
        .associated_child_message
        .as_option()
        .and_then(|fp| fp.message.as_option());
    [Some(raw), inner, Some(raw.get_base_message())]
        .into_iter()
        .flatten()
        .filter_map(|m| m.message_context_info.as_option())
        .filter_map(|ctx| ctx.message_association.as_option())
        .find(|a| {
            matches!(
                a.association_type,
                Some(
                    A::HD_IMAGE_DUAL_UPLOAD
                        | A::HD_VIDEO_DUAL_UPLOAD
                        | A::HEVC_VIDEO_DUAL_UPLOAD
                        | A::AV1_VIDEO_DUAL_UPLOAD
                        | A::STREAMED_HD_VIDEO_DUAL_UPLOAD
                        | A::ORIGINAL_VIDEO_DUAL_UPLOAD
                        | A::ORIGINAL_IMAGE_DUAL_UPLOAD
                )
            )
        })
        .and_then(|a| a.parent_message_key.as_option())
        .and_then(|k| k.id.clone())
        .unwrap_or_default()
}

/// Photos and videos sent together carry a link to the album message they belong to
/// (`MEDIA_ALBUM`). Returns that album's id so the app can show them in one bubble.
fn extract_album_parent_id(raw: &wa::Message) -> String {
    use wa::message_association::AssociationType as A;
    let inner = raw
        .associated_child_message
        .as_option()
        .and_then(|fp| fp.message.as_option());
    [Some(raw), inner, Some(raw.get_base_message())]
        .into_iter()
        .flatten()
        .filter_map(|m| m.message_context_info.as_option())
        .filter_map(|ctx| ctx.message_association.as_option())
        .find(|a| a.association_type == Some(A::MEDIA_ALBUM))
        .and_then(|a| a.parent_message_key.as_option())
        .and_then(|k| k.id.clone())
        .unwrap_or_default()
}

/// What a message says about the message it replies to, its mentions and its timer.
#[derive(Default)]
struct ContextFields {
    quoted_id: String,
    quoted_sender: String,
    /// The quoted text or caption. Empty for a photo, video, voice note... without a caption:
    /// the app shows a translated label for [Self::quoted_type] instead (#481).
    quoted_body: String,
    /// The quoted message's type in the app's names (IMAGE, VIDEO, GIF, PTT, AUDIO, DOCUMENT,
    /// STICKER), or empty for text.
    quoted_type: &'static str,
    /// The quoted photo or video's small preview picture, if it came with the reply.
    quoted_thumb: Option<Vec<u8>>,
    mentions_csv: String,
    expiration: i64,
}

fn extract_context_fields(msg: &wa::Message, ephemeral_opt: Option<u32>, chat_jid: &str) -> ContextFields {
    let Some(ctx) = msg.context_info() else {
        return ContextFields {
            expiration: ephemeral_opt.unwrap_or(0) as i64,
            ..ContextFields::default()
        };
    };
    let quoted_id = ctx.stanza_id.clone().unwrap_or_default();
    let quoted_sender = ctx
        .participant
        .as_deref()
        .map(canonical_jid_str)
        .unwrap_or_default();
    let quoted = ctx.quoted_message.as_option();
    let quoted_body = quoted
        .map(|qm| {
            let text = extract_text_or_caption(qm);
            if text.is_empty() {
                // A reply to a business message with buttons, or to a button answer.
                crate::interactive::quote_text(qm.get_base_message())
            } else {
                text
            }
        })
        .unwrap_or_default();
    let quoted_type = quoted.map(quoted_media_type).unwrap_or("");
    let quoted_thumb = quoted
        .filter(|qm| !quoted_id.is_empty() && !qm.is_view_once())
        .and_then(|qm| media_jpeg_thumbnail(qm.get_base_message()))
        .cloned();
    let mut mention_list: Vec<String> = Vec::with_capacity(ctx.mentioned_jid.len() + 2);
    for j in &ctx.mentioned_jid {
        let c = canonical_jid_str(j);
        if !c.is_empty() && !mention_list.contains(&c) {
            mention_list.push(c);
        }
    }
    for gm in &ctx.group_mentions {
        if let Some(gj) = gm.group_jid.as_deref() {
            let c = canonical_jid_str(gj);
            if !c.is_empty() && !mention_list.contains(&c) {
                mention_list.push(c);
            }
        }
    }
    if (ctx.non_jid_mentions.unwrap_or(0) & 1) != 0 && chat_jid.ends_with("@g.us") {
        let c = canonical_jid_str(chat_jid);
        if !c.is_empty() && !mention_list.contains(&c) {
            mention_list.push(c);
        }
    }
    ContextFields {
        quoted_id,
        quoted_sender,
        quoted_body,
        quoted_type,
        quoted_thumb,
        mentions_csv: mention_list.join(","),
        expiration: ephemeral_opt.or(ctx.expiration).unwrap_or(0) as i64,
    }
}

/// The quoted message's type, in the same names `classify_message` uses. Empty for text.
fn quoted_media_type(qm: &wa::Message) -> &'static str {
    let b = qm.get_base_message();
    if b.image_message.is_set() {
        "IMAGE"
    } else if let Some(v) = b.video_message.as_option() {
        if v.gif_playback.unwrap_or(false) { "GIF" } else { "VIDEO" }
    } else if let Some(a) = b.audio_message.as_option() {
        if a.ptt.unwrap_or(false) { "PTT" } else { "AUDIO" }
    } else if b.document_message.is_set() {
        "DOCUMENT"
    } else if b.sticker_message.is_set() {
        "STICKER"
    } else {
        ""
    }
}

/// Largest photo/video preview picture we keep. WhatsApp's own are a few KB; anything far
/// bigger is not a normal preview and is skipped.
const MAX_MEDIA_THUMB_BYTES: usize = 96 * 1024;

/// The small JPEG preview WhatsApp sends inside a photo or video message.
fn media_jpeg_thumbnail(msg: &wa::Message) -> Option<&Vec<u8>> {
    msg.image_message
        .as_option()
        .and_then(|m| m.jpeg_thumbnail.as_ref())
        .or_else(|| msg.video_message.as_option().and_then(|m| m.jpeg_thumbnail.as_ref()))
        .filter(|b| !b.is_empty() && b.len() <= MAX_MEDIA_THUMB_BYTES)
}

/// Keeps a preview picture as `media/thumbs/<message id>.jpg`, the name the app looks for.
/// Written once (to a temporary name, then renamed, so the app never reads half a file).
fn save_media_thumb(files_dir: &str, message_id: &str, jpeg: &[u8]) {
    if files_dir.is_empty() || message_id.trim().is_empty() || jpeg.is_empty() {
        return;
    }
    let dir = Path::new(files_dir).join("media").join("thumbs");
    let name = crate::jid_helpers::safe_file_component(message_id);
    let path = dir.join(format!("{name}.jpg"));
    if path.exists() || std::fs::create_dir_all(&dir).is_err() {
        return;
    }
    let tmp = dir.join(format!("{name}.jpg.part"));
    if std::fs::write(&tmp, jpeg).is_ok() && std::fs::rename(&tmp, &path).is_err() {
        let _ = std::fs::remove_file(&tmp);
    }
}

fn pick_direct_path(dp: Option<&String>, static_url: Option<&String>, url: Option<&String>) -> String {
    dp.map(String::as_str)
        .filter(|s| !s.trim().is_empty())
        .or_else(|| static_url.map(String::as_str).filter(|s| !s.trim().is_empty()))
        .or_else(|| url.map(String::as_str).filter(|s| !s.trim().is_empty()))
        .unwrap_or("")
        .to_string()
}

/// Download details for a photo: a photo message, or the picture at the top of a business message.
fn image_meta_row(
    img: &wa::message::ImageMessage,
    msg_id: &str,
    chat_jid: &str,
    sender_jid: &str,
    is_from_me: bool,
) -> MediaMetaRow {
    MediaMetaRow {
        message_id: msg_id.into(),
        chat_jid: chat_jid.into(),
        sender_jid: sender_jid.into(),
        msg_type: "IMAGE".into(),
        direct_path: pick_direct_path(
            img.direct_path.as_ref(),
            img.static_url.as_ref(),
            img.url.as_ref(),
        ),
        media_key: img.media_key.clone().unwrap_or_default(),
        file_enc_sha256: img.file_enc_sha256.clone().unwrap_or_default(),
        file_sha256: img.file_sha256.clone().unwrap_or_default(),
        file_length: img.file_length.unwrap_or(0) as i64,
        mime_type: img.mimetype.clone().unwrap_or_else(|| "image/jpeg".into()),
        file_name: String::new(),
        is_from_me: i32::from(is_from_me),
    }
}

fn extract_phone_from_vcard_str(vcard: &str) -> String {
    for line in vcard.lines() {
        let trimmed = line.trim();
        if trimmed.starts_with("TEL") || trimmed.starts_with("tel") {
            if let Some((_, num)) = trimmed.split_once(':') {
                let cleaned = num.trim();
                if !cleaned.is_empty() {
                    return cleaned.to_string();
                }
            }
        }
    }
    String::new()
}

/// Largest inline preview thumbnail we pass to Kotlin or attach when sending.
/// WhatsApp's own inline link thumbnails are a few KB; anything far bigger is
/// not a normal preview and is dropped rather than bloating the event or message.
const MAX_LINK_THUMB_BYTES: usize = 96 * 1024;

/// Reads the link preview the sender's app already attached to a text message
/// (title, description, link and small inline JPEG). Nothing is fetched here:
/// this only reads fields that arrived inside the message itself.
fn extract_link_preview(base: &wa::Message) -> Value {
    use base64::{engine::general_purpose::STANDARD, Engine as _};

    let Some(ext) = base.extended_text_message.as_option() else {
        return Value::Null;
    };
    let url = ext.matched_text.clone().unwrap_or_default().trim().to_string();
    let title = ext.title.clone().unwrap_or_default().trim().to_string();
    let description = ext.description.clone().unwrap_or_default().trim().to_string();
    if url.is_empty() || (title.is_empty() && description.is_empty()) {
        return Value::Null;
    }
    let thumb_b64 = ext
        .jpeg_thumbnail
        .as_ref()
        .filter(|b| !b.is_empty() && b.len() <= MAX_LINK_THUMB_BYTES)
        .map(|b| STANDARD.encode(b))
        .unwrap_or_default();
    json!({
        "url": url,
        "title": title,
        "description": description,
        "thumbB64": thumb_b64,
    })
}

/// Link preview the app built for an outgoing message (see `LinkPreviewFetcher`
/// on the Kotlin side). Empty `url` means "send without a preview".
#[derive(Default)]
struct OutgoingLinkPreview {
    url: String,
    title: String,
    description: String,
    thumb: Vec<u8>,
}

fn parse_outgoing_link_preview(raw: &str) -> Option<OutgoingLinkPreview> {
    use base64::{engine::general_purpose::STANDARD, Engine as _};

    let raw = raw.trim();
    if raw.is_empty() {
        return None;
    }
    let v: Value = serde_json::from_str(raw).ok()?;
    let field = |k: &str| v.get(k).and_then(Value::as_str).unwrap_or("").trim().to_string();
    let url = field("url");
    let title = field("title");
    let description = field("description");
    if url.is_empty() || (title.is_empty() && description.is_empty()) {
        return None;
    }
    let thumb = STANDARD
        .decode(field("thumbB64"))
        .ok()
        .filter(|b| b.len() <= MAX_LINK_THUMB_BYTES)
        .unwrap_or_default();
    Some(OutgoingLinkPreview {
        url,
        title,
        description,
        thumb,
    })
}

/// Suffix for the download id of a sticker's sound. The real message id is the part before it.
pub const STICKER_SOUND_SUFFIX: &str = "__sound";

pub(crate) fn is_sticker_sound_id(message_id: &str) -> bool {
    message_id.len() > STICKER_SOUND_SUFFIX.len() && message_id.ends_with(STICKER_SOUND_SUFFIX)
}

/// The sound attached to a sticker, if it has one that can actually be downloaded.
fn sticker_sound(stk: &wa::message::StickerMessage) -> Option<&wa::message::AudioMessage> {
    let audio = match stk.audio.as_ref()? {
        wa::message::sticker_message::Audio::AudioMessage(audio) => audio,
        _ => return None,
    };
    let has_key = audio.media_key.as_ref().is_some_and(|k| k.len() == 32);
    let has_path = audio.direct_path.as_ref().is_some_and(|p| !p.is_empty())
        || audio.url.as_ref().is_some_and(|u| !u.is_empty());
    (has_key && has_path).then_some(audio.as_ref())
}

fn sticker_sound_meta(
    audio: &wa::message::AudioMessage,
    sticker_id: &str,
    chat_jid: &str,
    sender_jid: &str,
    is_from_me: bool,
) -> MediaMetaRow {
    MediaMetaRow {
        message_id: format!("{sticker_id}{STICKER_SOUND_SUFFIX}"),
        chat_jid: chat_jid.into(),
        sender_jid: sender_jid.into(),
        msg_type: "AUDIO".into(),
        direct_path: pick_direct_path(audio.direct_path.as_ref(), None, audio.url.as_ref()),
        media_key: audio.media_key.clone().unwrap_or_default(),
        file_enc_sha256: audio.file_enc_sha256.clone().unwrap_or_default(),
        file_sha256: audio.file_sha256.clone().unwrap_or_default(),
        file_length: audio.file_length.unwrap_or(0) as i64,
        mime_type: audio
            .mimetype
            .clone()
            .filter(|m| m.starts_with("audio/"))
            .unwrap_or_else(|| "audio/ogg; codecs=opus".into()),
        file_name: String::new(),
        is_from_me: i32::from(is_from_me),
    }
}

fn classify_message(
    base: &wa::Message,
    msg_id: &str,
    chat_jid: &str,
    sender_jid: &str,
    is_from_me: bool,
) -> (
    String,
    String,
    String,
    String,
    String,
    i32,
    u64,
    String,
    Option<MediaMetaRow>,
) {
    if let Some(txt) = base.conversation.as_ref() {
        return (
            "TEXT".into(),
            txt.clone(),
            String::new(),
            String::new(),
            String::new(),
            0,
            0,
            String::new(),
            None,
        );
    }
    if let Some(ext) = base.extended_text_message.as_option() {
        return (
            "TEXT".into(),
            ext.text.clone().unwrap_or_default(),
            String::new(),
            String::new(),
            String::new(),
            0,
            0,
            String::new(),
            None,
        );
    }
    if let Some(img) = base.image_message.as_option() {
        let cap = img.caption.clone().unwrap_or_default();
        let meta = image_meta_row(img, msg_id, chat_jid, sender_jid, is_from_me);
        let len = img.file_length.unwrap_or(0);
        return (
            "IMAGE".into(),
            cap.clone(),
            cap,
            meta.mime_type.clone(),
            String::new(),
            0,
            len,
            String::new(),
            Some(meta),
        );
    }
    if let Some(vid) = base.video_message.as_option().or_else(|| base.ptv_message.as_option()) {
        let cap = vid.caption.clone().unwrap_or_default();
        let mime = vid.mimetype.clone().unwrap_or_else(|| "video/mp4".into());
        let len = vid.file_length.unwrap_or(0);
        let is_gif = vid.gif_playback.unwrap_or(false);
        let msg_type = if is_gif { "GIF" } else { "VIDEO" };
        let meta = MediaMetaRow {
            message_id: msg_id.into(),
            chat_jid: chat_jid.into(),
            sender_jid: sender_jid.into(),
            msg_type: msg_type.into(),
            direct_path: pick_direct_path(
                vid.direct_path.as_ref(),
                vid.static_url.as_ref(),
                vid.url.as_ref(),
            ),
            media_key: vid.media_key.clone().unwrap_or_default(),
            file_enc_sha256: vid.file_enc_sha256.clone().unwrap_or_default(),
            file_sha256: vid.file_sha256.clone().unwrap_or_default(),
            file_length: len as i64,
            mime_type: mime.clone(),
            file_name: String::new(),
            is_from_me: i32::from(is_from_me),
        };
        return (
            msg_type.into(),
            cap.clone(),
            cap,
            mime,
            String::new(),
            vid.seconds.unwrap_or(0) as i32,
            len,
            String::new(),
            Some(meta),
        );
    }
    if let Some(aud) = base.audio_message.as_option() {
        let is_ptt = aud.ptt.unwrap_or(false);
        let msg_type = if is_ptt { "PTT" } else { "AUDIO" };
        let mime = aud
            .mimetype
            .clone()
            .unwrap_or_else(|| "audio/ogg; codecs=opus".into());
        let len = aud.file_length.unwrap_or(0);
        let wf = aud
            .waveform
            .as_deref()
            .map(|bytes| bytes.iter().map(|b| b.to_string()).collect::<Vec<_>>().join(","))
            .unwrap_or_default();
        let meta = MediaMetaRow {
            message_id: msg_id.into(),
            chat_jid: chat_jid.into(),
            sender_jid: sender_jid.into(),
            msg_type: msg_type.into(),
            direct_path: pick_direct_path(aud.direct_path.as_ref(), None, aud.url.as_ref()),
            media_key: aud.media_key.clone().unwrap_or_default(),
            file_enc_sha256: aud.file_enc_sha256.clone().unwrap_or_default(),
            file_sha256: aud.file_sha256.clone().unwrap_or_default(),
            file_length: len as i64,
            mime_type: mime.clone(),
            file_name: String::new(),
            is_from_me: i32::from(is_from_me),
        };
        return (
            msg_type.into(),
            String::new(),
            String::new(),
            mime,
            String::new(),
            aud.seconds.unwrap_or(0) as i32,
            len,
            wf,
            Some(meta),
        );
    }
    if let Some(doc) = base.document_message.as_option() {
        let cap = doc.caption.clone().unwrap_or_default();
        let mime = doc
            .mimetype
            .clone()
            .unwrap_or_else(|| "application/octet-stream".into());
        let fname = doc
            .file_name
            .clone()
            .or_else(|| doc.title.clone())
            .unwrap_or_else(|| "Document".into());
        let len = doc.file_length.unwrap_or(0);
        let meta = MediaMetaRow {
            message_id: msg_id.into(),
            chat_jid: chat_jid.into(),
            sender_jid: sender_jid.into(),
            msg_type: "DOCUMENT".into(),
            direct_path: pick_direct_path(doc.direct_path.as_ref(), None, doc.url.as_ref()),
            media_key: doc.media_key.clone().unwrap_or_default(),
            file_enc_sha256: doc.file_enc_sha256.clone().unwrap_or_default(),
            file_sha256: doc.file_sha256.clone().unwrap_or_default(),
            file_length: len as i64,
            mime_type: mime.clone(),
            file_name: fname.clone(),
            is_from_me: i32::from(is_from_me),
        };
        return (
            "DOCUMENT".into(),
            if cap.is_empty() { fname.clone() } else { cap.clone() },
            cap,
            mime,
            fname,
            0,
            len,
            String::new(),
            Some(meta),
        );
    }
    if let Some(stk) = base.sticker_message.as_option() {
        let mime = stk.mimetype.clone().unwrap_or_else(|| "image/webp".into());
        let len = stk.file_length.unwrap_or(0);
        let meta = MediaMetaRow {
            message_id: msg_id.into(),
            chat_jid: chat_jid.into(),
            sender_jid: sender_jid.into(),
            msg_type: "STICKER".into(),
            direct_path: pick_direct_path(stk.direct_path.as_ref(), None, stk.url.as_ref()),
            media_key: stk.media_key.clone().unwrap_or_default(),
            file_enc_sha256: stk.file_enc_sha256.clone().unwrap_or_default(),
            file_sha256: stk.file_sha256.clone().unwrap_or_default(),
            file_length: len as i64,
            mime_type: mime.clone(),
            file_name: String::new(),
            is_from_me: i32::from(is_from_me),
        };
        // Stickers have no duration of their own, so this carries the length of the sticker's
        // sound (at least 1s) when it has one. The app shows a speaker button for those (#403).
        let sound_secs = sticker_sound(stk)
            .map(|a| a.seconds.unwrap_or(0).max(1) as i32)
            .unwrap_or(0);
        return (
            "STICKER".into(),
            String::new(),
            String::new(),
            mime,
            String::new(),
            sound_secs,
            len,
            String::new(),
            Some(meta),
        );
    }
    if let Some(loc) = base.location_message.as_option() {
        let name = loc.name.clone().unwrap_or_default().trim().to_string();
        let addr = loc.address.clone().unwrap_or_default().trim().to_string();
        let label = match (name.is_empty(), addr.is_empty()) {
            (false, false) if name != addr => format!("{name} — {addr}"),
            (false, _) => name,
            (true, false) => addr,
            (true, true) => String::new(),
        };
        let coords = format!(
            "{:.5}, {:.5}{}",
            loc.degrees_latitude.unwrap_or(0.0),
            loc.degrees_longitude.unwrap_or(0.0),
            if label.is_empty() {
                String::new()
            } else {
                format!(" ({label})")
            }
        );
        return (
            "LOCATION".into(),
            coords,
            loc.url.clone().unwrap_or_default(),
            "application/x-wa-location".into(),
            String::new(),
            0,
            0,
            String::new(),
            None,
        );
    }
    if let Some(live) = base.live_location_message.as_option() {
        let cap = live.caption.clone().unwrap_or_default().trim().to_string();
        let label = if cap.is_empty() {
            "Live location".to_string()
        } else {
            format!("Live location — {cap}")
        };
        let coords = format!(
            "{:.5}, {:.5} ({label})",
            live.degrees_latitude.unwrap_or(0.0),
            live.degrees_longitude.unwrap_or(0.0),
        );
        return (
            "LOCATION".into(),
            coords,
            String::new(),
            "application/x-wa-location-live".into(),
            String::new(),
            0,
            0,
            String::new(),
            None,
        );
    }

    if let Some(contact) = base.contact_message.as_option() {
        let display_name = contact.display_name.clone().unwrap_or_else(|| "Contact".into());
        let vcard = contact.vcard.clone().unwrap_or_default();
        let phone = extract_phone_from_vcard_str(&vcard);
        let body = if !phone.is_empty() {
            format!("{display_name}\n{phone}")
        } else {
            display_name
        };
        return (
            "CONTACT".into(),
            body,
            vcard,
            "text/vcard".into(),
            String::new(),
            0,
            0,
            String::new(),
            None,
        );
    }
    if let Some(poll) = crate::polls::poll_creation(base) {
        return (
            "POLL".into(),
            poll.name.clone().unwrap_or_else(|| "Poll".into()),
            String::new(),
            String::new(),
            String::new(),
            0,
            0,
            String::new(),
            None,
        );
    }
    // Meta AI's newer answers. One with nothing to read yet stays unknown; its text follows.
    if let Some(answer) = crate::rich_response::text(base).filter(|t| !t.is_empty()) {
        return (
            "TEXT".into(),
            answer,
            String::new(),
            String::new(),
            String::new(),
            0,
            0,
            String::new(),
            None,
        );
    }
    // A choice someone picked from a business's buttons or list: shown as plain text.
    if let Some(answer) = crate::interactive::response_text(base) {
        return (
            "TEXT".into(),
            answer,
            String::new(),
            String::new(),
            String::new(),
            0,
            0,
            String::new(),
            None,
        );
    }
    // A business message with buttons, a list or cards. Its picture at the top, if any,
    // downloads like a normal photo.
    if let Some(card) = crate::interactive::extract(base) {
        let meta = crate::interactive::header_image(base)
            .map(|img| image_meta_row(img, msg_id, chat_jid, sender_jid, is_from_me));
        let (mime, len) = meta
            .as_ref()
            .map(|m| (m.mime_type.clone(), m.file_length.max(0) as u64))
            .unwrap_or_default();
        return (
            "INTERACTIVE".into(),
            card.summary(),
            String::new(),
            mime,
            String::new(),
            0,
            len,
            String::new(),
            meta,
        );
    }
    if let Some(call_log) = base.call_log_messsage.as_option() {
        let is_video = call_log.is_video.unwrap_or(false);
        let dur = call_log.duration_secs.unwrap_or(0).max(0);
        let outcome = call_log.call_outcome;
        use wa::message::call_log_message::CallOutcome;
        let (title, sub) = match outcome {
            Some(CallOutcome::SILENCED_BY_DND) => (
                if is_video { "Silenced video call" } else { "Silenced voice call" },
                "While in \"Do Not Disturb\"".to_string(),
            ),
            Some(CallOutcome::SILENCED_UNKNOWN_CALLER) => (
                if is_video { "Silenced video call" } else { "Silenced voice call" },
                "Unknown caller".to_string(),
            ),
            Some(CallOutcome::MISSED) => (
                if is_video { "Missed video call" } else { "Missed voice call" },
                "Tap to call back".to_string(),
            ),
            Some(CallOutcome::REJECTED) => (
                if is_video { "Video call" } else { "Voice call" },
                if is_from_me { "No answer".to_string() } else { "Declined".to_string() },
            ),
            Some(CallOutcome::FAILED) => (
                if is_video { "Video call" } else { "Voice call" },
                "No answer".to_string(),
            ),
            Some(CallOutcome::ACCEPTED_ELSEWHERE) => (
                if is_video { "Video call" } else { "Voice call" },
                if dur > 0 { format_call_duration_text(dur) } else { "Answered elsewhere".to_string() },
            ),
            _ => (
                if is_video { "Video call" } else { "Voice call" },
                if dur > 0 {
                    format_call_duration_text(dur)
                } else if is_from_me {
                    "No answer".to_string()
                } else {
                    "Answered".to_string()
                },
            ),
        };
        return (
            "CALL".into(),
            format!("{title}|{sub}"),
            String::new(),
            String::new(),
            String::new(),
            dur as i32,
            0,
            String::new(),
            None,
        );
    }

    (
        "UNKNOWN".into(),
        String::new(),
        String::new(),
        String::new(),
        String::new(),
        0,
        0,
        String::new(),
        None,
    )
}

pub fn format_call_duration_text(secs: i64) -> String {
    let s = secs.max(0);
    if s < 60 {
        format!("{s} sec")
    } else if s < 3600 {
        let m = s / 60;
        let rem = s % 60;
        if rem == 0 {
            format!("{m} min")
        } else {
            format!("{m} min {rem} sec")
        }
    } else {
        let h = s / 3600;
        let m = (s % 3600) / 60;
        if m == 0 {
            format!("{h} hr")
        } else {
            format!("{h} hr {m} min")
        }
    }
}

pub fn format_call_record_body(record: &wa::CallLogRecord, from_me: bool) -> (String, i32) {
    use wa::call_log_record::{CallResult, SilenceReason};
    let is_video = record.is_video.unwrap_or(false);
    let dur = record.duration.unwrap_or(0).max(0);
    let is_dnd = record.is_dnd_mode.unwrap_or(false)
        || matches!(record.silence_reason, Some(SilenceReason::SCHEDULED));
    let is_unknown_silenced = matches!(record.silence_reason, Some(SilenceReason::PRIVACY));
    let call_result = record.call_result;

    let (title, sub) = if is_dnd {
        (
            if is_video { "Silenced video call" } else { "Silenced voice call" },
            "While in \"Do Not Disturb\"".to_string(),
        )
    } else if is_unknown_silenced {
        (
            if is_video { "Silenced video call" } else { "Silenced voice call" },
            "Unknown caller".to_string(),
        )
    } else {
        match call_result {
            Some(CallResult::MISSED) => (
                if is_video { "Missed video call" } else { "Missed voice call" },
                "Tap to call back".to_string(),
            ),
            Some(CallResult::REJECTED) => (
                if is_video { "Video call" } else { "Voice call" },
                if from_me { "No answer".to_string() } else { "Declined".to_string() },
            ),
            Some(CallResult::CANCELLED | CallResult::UNAVAILABLE | CallResult::FAILED | CallResult::ABANDONED) => (
                if is_video { "Video call" } else { "Voice call" },
                "No answer".to_string(),
            ),
            Some(CallResult::ACCEPTEDELSEWHERE) => (
                if is_video { "Video call" } else { "Voice call" },
                if dur > 0 { format_call_duration_text(dur) } else { "Answered elsewhere".to_string() },
            ),
            _ => (
                if is_video { "Video call" } else { "Voice call" },
                if dur > 0 {
                    format_call_duration_text(dur)
                } else if from_me {
                    "No answer".to_string()
                } else {
                    "Missed".to_string()
                },
            ),
        }
    };
    (format!("{title}|{sub}"), dur as i32)
}

fn spawn_auto_download(
    runtime: Arc<BridgeRuntime>,
    meta: MediaMetaRow,
    is_view_once: bool,
    is_status: bool,
    is_historical: bool,
    recovery_ts_ms: Option<i64>,
    express: bool,
) {
    let session_gen = runtime.current_session_gen();
    if !runtime.is_session_authenticated(session_gen) {
        return;
    }
    let msg_id = meta.message_id.clone();
    if !runtime.try_begin_download(&msg_id) {
        return;
    }
    runtime.emit_json(
        "MEDIA_DOWNLOAD_STATUS",
        json!({
            "messageId": msg_id,
            "chatJid": meta.chat_jid,
            "status": "DOWNLOADING",
            "reason": "",
        }),
    );
    let rt_dl = Arc::clone(&runtime);
    runtime.rt.spawn(async move {
        let sem = if express {
            Arc::clone(&rt_dl.express_dl_sem)
        } else {
            Arc::clone(&rt_dl.auto_dl_sem)
        };
        let _permit = sem.acquire().await;
        if !rt_dl.is_session_authenticated(session_gen) {
            rt_dl.finish_download(&meta.message_id);
            return;
        }
        let res = download_and_save_media(&rt_dl, &meta, session_gen).await;
        rt_dl.finish_download(&meta.message_id);
        if !rt_dl.is_session_authenticated(session_gen) {
            return;
        }
        match res {
            Ok((path, file_size)) => {
                rt_dl.emit_json_async(
                    "MEDIA_DOWNLOADED",
                    json!({
                        "messageId": meta.message_id,
                        "chatJid": meta.chat_jid,
                        "localPath": path,
                        "sha256": "",
                        "fileSize": file_size,
                        "isViewOnce": is_view_once,
                        "isStatus": is_status,
                        "isHistorical": is_historical,
                        "isFromMe": meta.is_from_me != 0,
                        "mediaType": meta.msg_type,
                        "mimeType": meta.mime_type,
                        "waveformCsv": "",
                    }),
                ).await;
            }
            Err(e) => {
                if !is_view_once
                    && !meta.chat_jid.is_empty()
                    && !meta.chat_jid.ends_with("@newsletter")
                {
                    if let Some(ts_ms) = recovery_ts_ms {
                        rt_dl.mark_wanted_media(&meta.message_id);
                        if request_peer_media_recovery(
                            Arc::clone(&rt_dl),
                            meta.chat_jid.clone(),
                            meta.sender_jid.clone(),
                            meta.message_id.clone(),
                            meta.is_from_me != 0,
                            ts_ms,
                            session_gen,
                        )
                        .await
                        {
                            return;
                        }
                    }
                }
                if is_view_once {
                    let err_lower = e.to_ascii_lowercase();
                    if err_lower.contains("404")
                        || err_lower.contains("410")
                        || err_lower.contains("expired")
                        || err_lower.contains("invalid 32-byte")
                        || err_lower.contains("not found")
                    {
                        rt_dl.emit_json_async(
                            "VIEW_ONCE_EXPIRED",
                            json!({
                                "messageId": meta.message_id,
                                "mediaType": meta.msg_type,
                            }),
                        ).await;
                    }
                }
                rt_dl.emit_json_async(
                    "MEDIA_DOWNLOAD_STATUS",
                    json!({
                        "messageId": meta.message_id,
                        "status": "FAILED",
                        "reason": e,
                        "mediaType": meta.msg_type,
                    }),
                ).await;
            }
        }
    });
}

async fn download_and_save_media(
    runtime: &BridgeRuntime,
    meta: &MediaMetaRow,
    expected_gen: u64,
) -> Result<(String, usize), String> {
    if !runtime.is_session_authenticated(expected_gen) {
        return Err("session changed or not connected".to_string());
    }
    let client = runtime
        .client_arc()
        .ok_or_else(|| "client not connected".to_string())?;
    let files_dir = runtime.files_dir_string();
    if files_dir.is_empty() {
        return Err("filesDir not set".to_string());
    }

    if let Some(existing_path) = find_existing_media_file(
        &files_dir,
        &meta.message_id,
        &meta.msg_type,
        &meta.mime_type,
        &meta.file_name,
    ) {
        if let Ok(existing_bytes) = std::fs::read(&existing_path) {
            return Ok((existing_path, existing_bytes.len()));
        }
    }

    let is_plaintext_http = meta.media_key.len() != 32
        && (meta.direct_path.starts_with("http://")
            || meta.direct_path.starts_with("https://")
            || meta.chat_jid.ends_with("@newsletter"));

    let bytes = if is_plaintext_http && !meta.direct_path.is_empty() {
        let http = UreqHttpClient::new();
        download_cdn_bytes(&http, &meta.direct_path).await?
    } else {
        if !runtime.is_session_authenticated(expected_gen) {
            return Err("session changed before download".to_string());
        }
        let first_try = client.download(meta, DownloadLimits::default()).await;
        match first_try {
            Ok(b) => b,
            Err(first_err)
                if (meta.media_key.len() != 32 || meta.chat_jid.ends_with("@newsletter"))
                    && !meta.direct_path.is_empty() =>
            {
                if !runtime.is_session_authenticated(expected_gen) {
                    return Err("session changed before cdn fallback".to_string());
                }
                let http = UreqHttpClient::new();
                download_cdn_bytes(&http, &meta.direct_path)
                    .await
                    .map_err(|http_err| format!("download failed ({first_err}); cdn fallback: {http_err}"))?
            }
            // A sticker's sound has no message of its own to ask the sender to re-upload,
            // so never send a re-upload request for it.
            Err(_err)
                if !meta.chat_jid.is_empty()
                    && !meta.chat_jid.ends_with("@newsletter")
                    && meta.media_key.len() == 32
                    && !is_sticker_sound_id(&meta.message_id) =>
            {
                if !runtime.is_session_authenticated(expected_gen) {
                    return Err("session changed before reupload".to_string());
                }
                if let (Ok(chat), Ok(mid)) = (
                    parse_jid_flexible(&meta.chat_jid),
                    MessageId::new(&meta.message_id),
                ) {
                    let sender_opt = (!meta.sender_jid.is_empty() && !meta.sender_jid.ends_with("@g.us"))
                        .then(|| parse_jid_flexible(&meta.sender_jid).ok())
                        .flatten()
                        .or_else(|| (!chat.is_group() && !chat.is_status_broadcast() && meta.is_from_me == 0).then(|| chat.clone()));
                    let key_arr: [u8; 32] = meta
                        .media_key
                        .as_slice()
                        .try_into()
                        .map_err(|_| "invalid 32-byte media_key".to_string())?;
                    let target = MessageRef::new(&chat, mid, sender_opt.as_ref(), meta.is_from_me != 0)
                        .map_err(|e| format!("reupload ref error: {e}"))?;
                    let reupload_req = MediaReuploadRequest {
                        target,
                        media_key: &key_arr,
                    };
                    if let Ok(MediaRetryResult::Success {
                        direct_path: new_path,
                        ..
                    }) = client.media_reupload().request(&reupload_req).await
                    {
                        if !runtime.is_session_authenticated(expected_gen) {
                            return Err("session changed after reupload".to_string());
                        }
                        if let Ok(reupload_params) = whatsapp_rust::download::DownloadParams::reupload(
                            new_path.clone(),
                            &meta.media_key,
                            &meta.file_sha256,
                            u64::try_from(meta.file_length).unwrap_or(0),
                            meta.media_type(),
                        ) {
                            client
                                .download(&reupload_params, DownloadLimits::default())
                                .await
                                .map_err(|e2| format!("download failed after reupload: {e2}"))?
                        } else {
                            let mut updated = meta.clone();
                            updated.direct_path = new_path;
                            updated.file_enc_sha256.clear();
                            client
                                .download(&updated, DownloadLimits::default())
                                .await
                                .map_err(|e2| format!("download failed after reupload: {e2}"))?
                        }
                    } else {
                        return Err("media download & reupload failed".to_string());
                    }
                } else {
                    return Err("media download failed (invalid jid/id)".to_string());
                }
            }
            Err(e) => return Err(format!("media download failed: {e}")),
        }
    };

    let size = bytes.len();
    let path = save_media_bytes(
        &files_dir,
        &meta.message_id,
        &meta.msg_type,
        &meta.mime_type,
        &meta.file_name,
        &bytes,
    )?;
    Ok((path, size))
}

async fn request_peer_media_recovery(
    runtime: Arc<BridgeRuntime>,
    chat_jid: String,
    sender_jid: String,
    message_id: String,
    is_from_me: bool,
    ts_ms: i64,
    expected_gen: u64,
) -> bool {
    if runtime.is_rate_limited() || !runtime.is_session_authenticated(expected_gen) {
        return false;
    }
    let Some(client) = runtime.client_arc() else {
        return false;
    };
    if chat_jid.is_empty() || chat_jid.ends_with("@newsletter") {
        return false;
    }
    let Ok(chat) = parse_jid_flexible(&chat_jid) else {
        return false;
    };
    let now = now_millis();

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
    let sender_clean = canonical_jid_str(&sender_jid);
    let effective_from_me = is_from_me
        || (!sender_clean.is_empty()
            && ((!own_pn.is_empty() && sender_clean == own_pn)
                || (!own_lid.is_empty() && sender_clean == own_lid)));

    let mut sent_or_pending = false;

    // Coalesce on-demand history sync per chat (once per 30s, count=50) instead of per message,
    // so opening a chat with many missing media items fires one PDO batch instead of 10-20.
    if !chat.is_status_broadcast() {
        let hist_key = format!("hist:{chat_jid}");
        if runtime.should_throttle_peer_media_req(&hist_key, now, 30_000) {
            sent_or_pending = true;
        } else {
            let hist_ts = if ts_ms > 0 { ts_ms } else { now };
            match client
                .fetch_message_history(&chat, &message_id, effective_from_me, hist_ts, 50)
                .await
            {
                Ok(_) => {
                    sent_or_pending = true;
                }
                Err(e) => {
                    if looks_like_rate_limit_error(&e.to_string()) {
                        runtime.trip_rate_limit(60);
                        return false;
                    }
                }
            }
        }
    }

    let sender_parsed = (!sender_clean.is_empty() && !sender_clean.ends_with("@g.us"))
        .then(|| parse_jid_flexible(&sender_clean).ok())
        .flatten()
        .or_else(|| {
            if !chat.is_group() && !chat.is_status_broadcast() && !effective_from_me {
                Some(chat.clone())
            } else if effective_from_me {
                snap.pn.clone().or(snap.lid.clone())
            } else {
                None
            }
        });

    if let Some(sender) = sender_parsed {
        let pdo_msg_key = format!("pdo_msg:{message_id}");
        let allowed_pdo = if chat.is_status_broadcast() {
            if runtime.should_throttle_peer_media_req(&pdo_msg_key, now, 30_000) {
                sent_or_pending = true;
                false
            } else {
                if runtime.should_throttle_peer_media_req("pdo_status_global", now, 1_200) {
                    tokio::time::sleep(crate::runtime::jitter_ms(800, 1_400)).await;
                }
                !runtime.is_rate_limited()
            }
        } else {
            let msg_throttled = runtime.should_throttle_peer_media_req(&pdo_msg_key, now, 60_000);
            let chat_key = format!("pdo_chat:{chat_jid}");
            let chat_throttled =
                !msg_throttled && runtime.should_throttle_peer_media_req(&chat_key, now, 15_000);
            if msg_throttled || chat_throttled {
                sent_or_pending = true;
                false
            } else {
                true
            }
        };

        if allowed_pdo {
            let mut info = MessageInfo::default();
            info.id = message_id.clone().into();
            info.source.chat = chat.clone();
            info.source.sender = sender;
            info.source.is_from_me = effective_from_me;
            info.source.is_group = chat.is_group() || chat.is_status_broadcast();
            if ts_ms > 0 {
                if let Some(ts) = whatsapp_rust::wacore::time::Timestamp::from_millis(ts_ms) {
                    info.timestamp = ts;
                }
            }
            match client.send_pdo_placeholder_resend_request(&Arc::new(info)).await {
                Ok(_) => {
                    sent_or_pending = true;
                }
                Err(e) => {
                    if looks_like_rate_limit_error(&e.to_string()) {
                        runtime.trip_rate_limit(60);
                    }
                }
            }
        }
    }

    sent_or_pending
}

pub async fn request_media_download(
    runtime: &Arc<BridgeRuntime>,
    chat_jid: &str,
    sender_jid: &str,
    message_id: &str,
    ts_ms: i64,
) -> Result<(), String> {
    if message_id.trim().is_empty() {
        return Ok(());
    }
    if !runtime.is_authenticated_now() {
        return Err("client not authenticated".to_string());
    }
    let session_gen = runtime.current_session_gen();
    runtime.mark_wanted_media(message_id);

    let shared = runtime
        .shared_db_arc()
        .ok_or_else(|| "storage not initialized".to_string())?;
    if let Some(mut meta) = get_media_meta(&shared, message_id).await {
        if meta.chat_jid.is_empty() && !chat_jid.is_empty() {
            meta.chat_jid = canonical_jid_str(chat_jid);
        }
        if (meta.sender_jid.is_empty() || meta.sender_jid.ends_with("@g.us"))
            && !sender_jid.is_empty()
            && !sender_jid.ends_with("@g.us")
        {
            meta.sender_jid = canonical_jid_str(sender_jid);
        }
        let is_status = meta.chat_jid == "status@broadcast";
        let files_dir = runtime.files_dir_string();
        if let Some(existing) = find_existing_media_file(
            &files_dir,
            &meta.message_id,
            &meta.msg_type,
            &meta.mime_type,
            &meta.file_name,
        ) {
            let fsize = std::fs::metadata(&existing).map(|m| m.len() as usize).unwrap_or(0);
            runtime.emit_json_async(
                "MEDIA_DOWNLOADED",
                json!({
                    "messageId": meta.message_id,
                    "chatJid": meta.chat_jid,
                    "localPath": existing,
                    "sha256": "",
                    "fileSize": fsize,
                    "isViewOnce": false,
                    "isStatus": is_status,
                    "isHistorical": false,
                    "isFromMe": meta.is_from_me != 0,
                    "mediaType": meta.msg_type,
                    "mimeType": meta.mime_type,
                    "waveformCsv": "",
                }),
            ).await;
            return Ok(());
        }
        // Peer recovery asks the sender's phone about a real message id; a sticker sound
        // download id is not one.
        let recovery_ts = (!is_sticker_sound_id(&meta.message_id)).then_some(ts_ms);
        spawn_auto_download(
            Arc::clone(runtime),
            meta,
            false,
            is_status,
            false,
            recovery_ts,
            true,
        );
        return Ok(());
    }

    // No saved details for a sticker sound (for example a sticker received before this was
    // supported). There is no real message to recover it from, so stop here without any traffic.
    if is_sticker_sound_id(message_id) {
        runtime.emit_json_async(
            "MEDIA_DOWNLOAD_STATUS",
            json!({
                "messageId": message_id,
                "chatJid": chat_jid,
                "status": "FAILED",
                "reason": "sticker sound unavailable",
            }),
        ).await;
        return Ok(());
    }

    if chat_jid.ends_with("@newsletter") {
        runtime.emit_json_async(
            "MEDIA_DOWNLOAD_STATUS",
            json!({
                "messageId": message_id,
                "chatJid": chat_jid,
                "status": "FAILED",
                "reason": "no cached channel media metadata",
            }),
        ).await;
        return Ok(());
    }

    runtime.emit_json_async(
        "MEDIA_DOWNLOAD_STATUS",
        json!({
            "messageId": message_id,
            "chatJid": chat_jid,
            "status": "DOWNLOADING",
            "reason": "",
        }),
    ).await;
    let rt_rec = Arc::clone(runtime);
    let chat_owned = chat_jid.to_string();
    let sender_owned = sender_jid.to_string();
    let msg_owned = message_id.to_string();
    runtime.rt.spawn(async move {
        if !rt_rec.is_session_authenticated(session_gen) {
            return;
        }
        let dispatched = request_peer_media_recovery(
            Arc::clone(&rt_rec),
            chat_owned.clone(),
            sender_owned,
            msg_owned.clone(),
            false,
            ts_ms,
            session_gen,
        )
        .await;
        if !rt_rec.is_session_authenticated(session_gen) {
            return;
        }
        if !dispatched {
            rt_rec.emit_json_async(
                "MEDIA_DOWNLOAD_STATUS",
                json!({
                    "messageId": msg_owned,
                    "chatJid": chat_owned,
                    "status": "FAILED",
                    "reason": "Tap to retry",
                }),
            ).await;
        }
    });
    Ok(())
}

pub async fn request_group_history_backfill(
    runtime: Arc<BridgeRuntime>,
    chat_jid_str: String,
    anchor_id: String,
    anchor_from_me: bool,
    anchor_ts_ms: i64,
) {
    if runtime.is_rate_limited() || !runtime.is_authenticated_now() {
        return;
    }
    let chat_canon = canonical_jid_str(&chat_jid_str);
    if !chat_canon.ends_with("@g.us") || anchor_id.trim().is_empty() {
        return;
    }
    let Ok(chat) = parse_jid_flexible(&chat_canon) else {
        return;
    };
    let Some(client) = runtime.client_arc() else {
        return;
    };
    let now = now_millis();
    if runtime.should_throttle_peer_media_req(&format!("hist_backfill:{chat_canon}"), now, 6 * 3600 * 1000) {
        return;
    }
    if runtime.should_throttle_peer_media_req(&format!("hist:{chat_canon}"), now, 30_000) {
        return;
    }
    let flag_key = format!("grp_bf:{chat_canon}");
    if let Some(ref sdb) = runtime.shared_db_arc() {
        if !should_sync_newsletter(sdb, &flag_key, 6 * 3600).await {
            return;
        }
    }
    let hist_ts = if anchor_ts_ms > 0 { anchor_ts_ms } else { now };
    match client
        .fetch_message_history(&chat, &anchor_id, anchor_from_me, hist_ts, 50)
        .await
    {
        Ok(_) => {
            if let Some(ref sdb) = runtime.shared_db_arc() {
                mark_newsletter_synced(sdb, &flag_key).await;
            }
        }
        Err(e) => {
            if looks_like_rate_limit_error(&e.to_string()) {
                runtime.trip_rate_limit(60);
            }
        }
    }
}

/// A new message id in the same format the engine gives every send, made on the phone so the app
/// can show (and queue) a message before it goes out. Works with no connection.
pub fn generate_message_id(runtime: &BridgeRuntime) -> String {
    match runtime.client_arc() {
        Some(client) => client.generate_message_id().to_string(),
        None => whatsapp_rust::wacore::request::RequestUtils::message_id_at(
            None,
            crate::runtime::now_secs().max(0) as u64,
        ),
    }
}

/// Sends under the id the app already shows the message with, when it has one. Sending a queued
/// message again with the same id can't give the other person a second copy: WhatsApp drops a
/// repeat of an id it already has. Empty lets the engine pick.
fn with_chosen_message_id(opts: SendOptions, message_id: &str) -> Result<SendOptions, String> {
    let id = message_id.trim();
    if id.is_empty() {
        return Ok(opts);
    }
    let mid = MessageId::new(id).map_err(|e| format!("invalid message id: {e}"))?;
    Ok(opts.with_message_id(mid))
}

pub async fn send_text_message(
    runtime: &BridgeRuntime,
    chat_jid_str: &str,
    text: &str,
    quoted_id: &str,
    quoted_sender: &str,
    quoted_body: &str,
    mentions_csv: &str,
    ghost_typing: bool,
    link_preview_json: &str,
    message_id: &str,
    forward: Option<u32>,
) -> Result<String, String> {
    let client = runtime
        .client_arc()
        .ok_or_else(|| "client not connected".to_string())?;
    let to = parse_jid_flexible(chat_jid_str)?;
    let link_preview = parse_outgoing_link_preview(link_preview_json);
    let mentions = split_csv(mentions_csv)
        .into_iter()
        .map(|s| canonical_jid_str(&s))
        .collect::<Vec<_>>();

    // Channels have no typing state; a post is just the message.
    let is_channel = to.is_newsletter();
    if !is_channel && !ghost_typing && !runtime.ghost_presence.load(std::sync::atomic::Ordering::Relaxed) {
        let _ = client.chatstate().send_paused(&to).await;
    }

    let quote = reply_quote_context(runtime, quoted_id, quoted_sender, quoted_body, " ").await;
    let mut message = build_text_or_extended_message(text, quote, mentions, link_preview);
    mark_forwarded(&mut message, forward);

    let canonical_to = canonical_jid_str(&to.to_string());
    let eph_secs = if is_channel { 0 } else { runtime.chat_ephemeral_secs(&canonical_to) };
    let mut opts = with_chosen_message_id(SendOptions::default(), message_id)?;
    if eph_secs > 0 {
        opts = opts.with_ephemeral_expiration(eph_secs);
    }

    learn_recipient_lid(&client, &to).await;
    let result = client
        .send(SendRequest::new(&to, message).with_options(opts))
        .await
        .map_err(|e| format!("send text failed: {e}"))?;
    Ok(result.message_id.to_string())
}

pub async fn send_contact_message(
    runtime: &BridgeRuntime,
    chat_jid_str: &str,
    display_name: &str,
    vcard: &str,
    quoted_id: &str,
    quoted_sender: &str,
    quoted_body: &str,
    message_id: &str,
    forward: Option<u32>,
) -> Result<String, String> {
    let client = runtime
        .client_arc()
        .ok_or_else(|| "client not connected".to_string())?;
    let to = parse_jid_flexible(chat_jid_str)?;

    if !runtime.ghost_presence.load(std::sync::atomic::Ordering::Relaxed) {
        let _ = client.chatstate().send_paused(&to).await;
    }

    let mut contact = wa::message::ContactMessage::default();
    contact.display_name = Some(display_name.to_string());
    contact.vcard = Some(vcard.to_string());

    if let Some(ctx) = reply_quote_context(runtime, quoted_id, quoted_sender, quoted_body, "Contact").await {
        contact.context_info = MessageField::some(ctx);
    }

    let mut message = wa::Message::default();
    message.contact_message = MessageField::some(contact);
    mark_forwarded(&mut message, forward);

    let canonical_to = canonical_jid_str(&to.to_string());
    let eph_secs = runtime.chat_ephemeral_secs(&canonical_to);
    let mut opts = with_chosen_message_id(SendOptions::default(), message_id)?;
    if eph_secs > 0 {
        opts = opts.with_ephemeral_expiration(eph_secs);
    }

    learn_recipient_lid(&client, &to).await;
    let result = client
        .send(SendRequest::new(&to, message).with_options(opts))
        .await
        .map_err(|e| format!("send contact failed: {e}"))?;
    Ok(result.message_id.to_string())
}

pub async fn send_location_message(
    runtime: &BridgeRuntime,
    chat_jid_str: &str,
    latitude: f64,
    longitude: f64,
    name: &str,
    address: &str,
    url: &str,
    quoted_id: &str,
    quoted_sender: &str,
    quoted_body: &str,
    message_id: &str,
    forward: Option<u32>,
) -> Result<String, String> {
    let client = runtime
        .client_arc()
        .ok_or_else(|| "client not connected".to_string())?;
    let to = parse_jid_flexible(chat_jid_str)?;

    if !runtime.ghost_presence.load(std::sync::atomic::Ordering::Relaxed) {
        let _ = client.chatstate().send_paused(&to).await;
    }

    let mut loc = wa::message::LocationMessage::default();
    loc.degrees_latitude = Some(latitude);
    loc.degrees_longitude = Some(longitude);
    let clean_name = name.trim();
    let clean_addr = address.trim();
    let clean_url = url.trim();
    if !clean_name.is_empty() {
        loc.name = Some(clean_name.to_string());
    }
    if !clean_addr.is_empty() {
        loc.address = Some(clean_addr.to_string());
    }
    if !clean_url.is_empty() {
        loc.url = Some(clean_url.to_string());
    }

    if let Some(ctx) = reply_quote_context(runtime, quoted_id, quoted_sender, quoted_body, "Location").await {
        loc.context_info = MessageField::some(ctx);
    }

    let mut message = wa::Message::default();
    message.location_message = MessageField::some(loc);
    mark_forwarded(&mut message, forward);

    let canonical_to = canonical_jid_str(&to.to_string());
    let eph_secs = runtime.chat_ephemeral_secs(&canonical_to);
    let mut opts = with_chosen_message_id(SendOptions::default(), message_id)?;
    if eph_secs > 0 {
        opts = opts.with_ephemeral_expiration(eph_secs);
    }

    learn_recipient_lid(&client, &to).await;
    let result = client
        .send(SendRequest::new(&to, message).with_options(opts))
        .await
        .map_err(|e| format!("send location failed: {e}"))?;
    Ok(result.message_id.to_string())
}

/// Bit of `ContextInfo.non_jid_mentions` WhatsApp sets for "@all" in a group (#766). The
/// incoming side reads the same bit in `context_fields`.
const NON_JID_MENTION_ALL: u32 = 1;

/// Puts people in `mentioned_jid`. A group's own JID in the list is WhatsApp's "@all": it
/// becomes the mention-all flag instead, which is how WhatsApp itself sends it, so every
/// member gets an @all alert without the message listing them one by one.
fn apply_outgoing_mentions(ctx: &mut wa::ContextInfo, mentions: Vec<String>) {
    let (groups, people): (Vec<String>, Vec<String>) =
        mentions.into_iter().partition(|m| m.ends_with("@g.us"));
    if !groups.is_empty() {
        ctx.non_jid_mentions = Some(ctx.non_jid_mentions.unwrap_or(0) | NON_JID_MENTION_ALL);
    }
    if !people.is_empty() {
        ctx.mentioned_jid = people;
    }
}

/// [quote] is the reply's quote from [reply_quote_context], or None when it isn't a reply.
fn build_text_or_extended_message(
    text: &str,
    quote: Option<wa::ContextInfo>,
    mentions: Vec<String>,
    link_preview: Option<OutgoingLinkPreview>,
) -> wa::Message {
    if quote.is_none() && mentions.is_empty() && link_preview.is_none() {
        let mut m = wa::Message::default();
        m.conversation = Some(text.to_string());
        return m;
    }

    let mut ctx = quote.unwrap_or_default();
    apply_outgoing_mentions(&mut ctx, mentions);

    let mut ext = wa::message::ExtendedTextMessage::default();
    ext.text = Some(text.to_string());
    if let Some(lp) = link_preview {
        // Same fields WhatsApp's own apps fill for a plain link card: the matched
        // link, title, description and a small inline JPEG. No high-res thumbnail
        // is uploaded, so sending a preview adds no extra request to WhatsApp.
        ext.matched_text = Some(lp.url);
        if !lp.title.is_empty() {
            ext.title = Some(lp.title);
        }
        if !lp.description.is_empty() {
            ext.description = Some(lp.description);
        }
        if !lp.thumb.is_empty() {
            ext.jpeg_thumbnail = Some(lp.thumb);
        }
        ext.preview_type = Some(wa::message::extended_text_message::PreviewType::NONE);
    }
    if !ctx.mentioned_jid.is_empty() || ctx.non_jid_mentions.is_some() || ctx.stanza_id.is_some() {
        ext.context_info = MessageField::some(ctx);
    }

    let mut msg = wa::Message::default();
    msg.extended_text_message = MessageField::some(ext);
    msg
}

/// Size and preview picture for a photo or video about to be sent, set by the app just before
/// the send (#285). WhatsApp clients use them to lay out and preview the media; without them
/// some phones refuse to play a video. Keyed by file path and used once.
#[derive(Clone)]
pub struct OutboundMediaMeta {
    pub width: u32,
    pub height: u32,
    pub jpeg_thumbnail: Vec<u8>,
    /// Photos and videos sent together: the id of the album they belong to, or "".
    pub album_parent_id: String,
    /// Set on the album's first item only, which sends the album message itself before it.
    pub album_image_count: u32,
    pub album_video_count: u32,
}

fn outbound_media_meta() -> &'static std::sync::Mutex<std::collections::HashMap<String, OutboundMediaMeta>> {
    static META: std::sync::OnceLock<std::sync::Mutex<std::collections::HashMap<String, OutboundMediaMeta>>> =
        std::sync::OnceLock::new();
    META.get_or_init(|| std::sync::Mutex::new(std::collections::HashMap::new()))
}

pub fn set_outbound_media_meta(file_path: &str, meta: OutboundMediaMeta) {
    if let Ok(mut map) = outbound_media_meta().lock() {
        if map.len() > 64 {
            map.clear();
        }
        map.insert(file_path.to_string(), meta);
    }
}

pub(crate) fn take_outbound_media_meta(file_path: &str) -> Option<OutboundMediaMeta> {
    outbound_media_meta().lock().ok().and_then(|mut m| m.remove(file_path))
}

/// Side-channel for a sound clip attached to an outbound sticker, keyed by sticker file path
/// and consumed once when sending.
#[derive(Clone, Debug, PartialEq, Eq)]
pub struct PendingStickerSound {
    pub audio_path: String,
    pub mime_type: String,
    pub duration_sec: u32,
}

fn outbound_sticker_sound() -> &'static std::sync::Mutex<std::collections::HashMap<String, PendingStickerSound>> {
    static SOUND: std::sync::OnceLock<std::sync::Mutex<std::collections::HashMap<String, PendingStickerSound>>> =
        std::sync::OnceLock::new();
    SOUND.get_or_init(|| std::sync::Mutex::new(std::collections::HashMap::new()))
}

pub fn set_outbound_sticker_sound(sticker_path: &str, sound: PendingStickerSound) {
    if let Ok(mut map) = outbound_sticker_sound().lock() {
        if map.len() > 64 {
            map.clear();
        }
        map.insert(sticker_path.to_string(), sound);
    }
}

pub(crate) fn take_outbound_sticker_sound(sticker_path: &str) -> Option<PendingStickerSound> {
    outbound_sticker_sound().lock().ok().and_then(|mut m| m.remove(sticker_path))
}

pub async fn send_media_message(
    runtime: &BridgeRuntime,
    chat_jid_str: &str,
    file_path: &str,
    mime_type: &str,
    caption: &str,
    quality_mode: &str,
    is_voice_note: bool,
    duration_sec: i32,
    waveform_csv: &str,
    is_gif: bool,
    quoted_id: &str,
    quoted_sender: &str,
    quoted_body: &str,
    message_id: &str,
    forward: Option<u32>,
    reuse_media_id: &str,
) -> Result<String, String> {
    let client = runtime
        .client_arc()
        .ok_or_else(|| "client not connected".to_string())?;
    let to = parse_jid_flexible(chat_jid_str)?;
    // Checked before the upload, so a bad id doesn't cost one.
    let base_opts = with_chosen_message_id(SendOptions::default(), message_id)?;

    let (media_type, is_view_once_out, is_gif_out) =
        resolve_outbound_media_type(mime_type, caption, quality_mode, is_voice_note, is_gif);

    // Part A4.3: uploaded at Send, while the message waited for its turn. Otherwise a forward
    // points at the copy already on WhatsApp's servers, like WhatsApp does, while that copy has a
    // good while left. Otherwise the file goes up now, once for the same bytes (Part A6.4).
    let pre_uploaded = take_pre_upload(message_id, file_path, media_type, now_secs());
    let wants_forward_copy = pre_uploaded.is_none() && !reuse_media_id.is_empty() && !is_view_once_out;
    let reused = if wants_forward_copy {
        reusable_server_copy(runtime, reuse_media_id, media_type, now_secs()).await
    } else {
        pre_uploaded
    };
    // Part A4.5: a forward's copy belongs to the message it came from; any other is this
    // message's own upload and is kept for its retry.
    let mut own_upload = !(wants_forward_copy && reused.is_some());
    let upload = match reused {
        Some(copy) => copy,
        None => {
            let path_owned = file_path.to_string();
            let data = tokio::task::spawn_blocking(move || std::fs::read(&path_owned))
                .await
                .map_err(|e| format!("read task failed for {file_path}: {e}"))?
                .map_err(|e| format!("failed to read upload file {file_path}: {e}"))?;
            let (copy, uploaded_now) =
                upload_once(runtime, &client, data, media_type, is_view_once_out, message_id).await?;
            // A copy shared with another send isn't this message's alone to keep for its retry;
            // the retry finds it again the same way.
            own_upload = uploaded_now;
            copy
        }
    };

    // Part A4.5: if this send fails, its retry (same message id) sends this same upload instead
    // of uploading again, so a retry is exactly the message that may already have gone out.
    let mut keep_for_retry = KeepUploadForRetry {
        message_id: message_id.to_string(),
        file_path: file_path.to_string(),
        media_type,
        copy: own_upload.then(|| upload.clone()),
    };

    let file_name = Path::new(file_path)
        .file_name()
        .and_then(|s| s.to_str())
        .unwrap_or("file")
        .to_string();

    // A sticker with sound keeps its sound when it goes out again, from the sticker panel or as
    // a forward (#403). The sound is the source sticker's own.
    let sticker_sound_copy = if matches!(media_type, MediaType::Sticker) && !reuse_media_id.is_empty() {
        sticker_sound_for_send(runtime, reuse_media_id).await
    } else {
        None
    };

    // Kept so this message can be forwarded later without another upload.
    let sent_copy = (!is_view_once_out).then(|| MediaMetaRow {
        message_id: String::new(),
        chat_jid: String::new(),
        sender_jid: crate::client::get_own_jid(runtime),
        msg_type: media_meta_type(media_type).to_string(),
        direct_path: upload.direct_path.clone(),
        media_key: upload.media_key.clone(),
        file_enc_sha256: upload.file_enc_sha256.clone(),
        file_sha256: upload.file_sha256.clone(),
        file_length: upload.file_length as i64,
        mime_type: mime_type.to_string(),
        file_name: file_name.clone(),
        is_from_me: 1,
    });

    let media_meta = take_outbound_media_meta(file_path);
    // Kept as this message's preview picture (like one that arrives), so a reply quoting it
    // later can show the picture. Never for view-once.
    let sent_thumb = media_meta
        .as_ref()
        .filter(|_| !is_view_once_out && matches!(media_type, MediaType::Image | MediaType::Video))
        .map(|m| m.jpeg_thumbnail.clone())
        .filter(|b| !b.is_empty() && b.len() <= MAX_MEDIA_THUMB_BYTES);
    let pending_sound = if media_type == MediaType::Sticker {
        take_outbound_sticker_sound(file_path)
    } else {
        None
    };
    let mut sent_sticker_sound: Option<wa::message::AudioMessage> = None;
    let mut message = wa::Message::default();
    match media_type {
        MediaType::Image => {
            let mut img = wa::message::ImageMessage::default();
            if let Some(ref meta) = media_meta {
                if meta.width > 0 && meta.height > 0 {
                    img.width = Some(meta.width);
                    img.height = Some(meta.height);
                }
                if !meta.jpeg_thumbnail.is_empty() {
                    img.jpeg_thumbnail = Some(meta.jpeg_thumbnail.clone());
                }
            }
            img.url = Some(upload.url);
            img.direct_path = Some(upload.direct_path);
            img.media_key = Some(upload.media_key.to_vec());
            img.file_enc_sha256 = Some(upload.file_enc_sha256.to_vec());
            img.file_sha256 = Some(upload.file_sha256.to_vec());
            img.file_length = Some(upload.file_length);
            img.media_key_timestamp = upload.media_key_timestamp;
            img.mimetype = Some(if mime_type.is_empty() {
                "image/jpeg".into()
            } else {
                mime_type.into()
            });
            if !caption.is_empty() {
                img.caption = Some(caption.into());
            }
            if is_view_once_out {
                img.view_once = Some(true);
            }
            message.image_message = MessageField::some(img);
        }
        MediaType::Sticker => {
            let mut stk = wa::message::StickerMessage::default();
            stk.url = Some(upload.url);
            stk.direct_path = Some(upload.direct_path);
            stk.media_key = Some(upload.media_key.to_vec());
            stk.file_enc_sha256 = Some(upload.file_enc_sha256.to_vec());
            stk.file_sha256 = Some(upload.file_sha256.to_vec());
            stk.file_length = Some(upload.file_length);
            stk.media_key_timestamp = upload.media_key_timestamp;
            stk.mimetype = Some("image/webp".into());
            if let Some(sound) = pending_sound {
                let audio_path_owned = sound.audio_path.clone();
                let audio_bytes = tokio::task::spawn_blocking(move || std::fs::read(&audio_path_owned))
                    .await
                    .map_err(|e| format!("read task failed for {}: {e}", sound.audio_path))?
                    .map_err(|e| format!("failed to read sticker sound {}: {e}", sound.audio_path))?;
                let audio_upload = client
                    .upload(audio_bytes, MediaType::Audio, UploadOptions::default())
                    .await
                    .map_err(|e| format!("sticker sound upload failed: {e}"))?;
                let mut aud = wa::message::AudioMessage::default();
                aud.url = Some(audio_upload.url);
                aud.direct_path = Some(audio_upload.direct_path);
                aud.media_key = Some(audio_upload.media_key.to_vec());
                aud.file_enc_sha256 = Some(audio_upload.file_enc_sha256.to_vec());
                aud.file_sha256 = Some(audio_upload.file_sha256.to_vec());
                aud.file_length = Some(audio_upload.file_length);
                aud.media_key_timestamp = Some(audio_upload.media_key_timestamp);
                aud.mimetype = Some(if sound.mime_type.is_empty() {
                    "audio/ogg; codecs=opus".into()
                } else {
                    sound.mime_type
                });
                aud.seconds = (sound.duration_sec > 0).then_some(sound.duration_sec);
                aud.ptt = Some(false);
                sent_sticker_sound = Some(aud.clone());
                stk.audio = Some(wa::message::sticker_message::Audio::AudioMessage(Box::new(aud)));
            } else if let Some((ref copy, ref mime)) = sticker_sound_copy {
                let seconds = u32::try_from(duration_sec).unwrap_or(0);
                stk.audio = Some(wa::message::sticker_message::Audio::AudioMessage(Box::new(
                    sticker_sound_audio(copy, mime, seconds),
                )));
            }
            message.sticker_message = MessageField::some(stk);
        }
        MediaType::Video | MediaType::Gif => {
            let mut vid = wa::message::VideoMessage::default();
            if let Some(ref meta) = media_meta {
                if meta.width > 0 && meta.height > 0 {
                    vid.width = Some(meta.width);
                    vid.height = Some(meta.height);
                }
                if !meta.jpeg_thumbnail.is_empty() {
                    vid.jpeg_thumbnail = Some(meta.jpeg_thumbnail.clone());
                }
            }
            vid.url = Some(upload.url);
            vid.direct_path = Some(upload.direct_path);
            vid.media_key = Some(upload.media_key.to_vec());
            vid.file_enc_sha256 = Some(upload.file_enc_sha256.to_vec());
            vid.file_sha256 = Some(upload.file_sha256.to_vec());
            vid.file_length = Some(upload.file_length);
            vid.media_key_timestamp = upload.media_key_timestamp;
            vid.mimetype = Some(if mime_type.is_empty() {
                "video/mp4".into()
            } else {
                mime_type.into()
            });
            if duration_sec > 0 {
                vid.seconds = Some(duration_sec as u32);
            }
            if is_gif_out {
                vid.gif_playback = Some(true);
            }
            if is_view_once_out {
                vid.view_once = Some(true);
            }
            if !caption.is_empty() {
                vid.caption = Some(caption.into());
            }
            vid.streaming_sidecar = upload.streaming_sidecar;
            message.video_message = MessageField::some(vid);
        }
        MediaType::Audio | MediaType::Ptt => {
            let mut aud = wa::message::AudioMessage::default();
            aud.url = Some(upload.url);
            aud.direct_path = Some(upload.direct_path);
            aud.media_key = Some(upload.media_key.to_vec());
            aud.file_enc_sha256 = Some(upload.file_enc_sha256.to_vec());
            aud.file_sha256 = Some(upload.file_sha256.to_vec());
            aud.file_length = Some(upload.file_length);
            aud.media_key_timestamp = upload.media_key_timestamp;
            aud.mimetype = Some(if mime_type.is_empty() {
                "audio/ogg; codecs=opus".into()
            } else {
                mime_type.into()
            });
            aud.ptt = Some(is_voice_note);
            if is_view_once_out {
                aud.view_once = Some(true);
            }
            if duration_sec > 0 {
                aud.seconds = Some(duration_sec as u32);
            }
            let wf: Vec<u8> = waveform_csv
                .split(',')
                .filter_map(|s| s.trim().parse::<u8>().ok())
                .collect();
            if !wf.is_empty() {
                aud.waveform = Some(wf);
            }
            aud.streaming_sidecar = upload.streaming_sidecar;
            message.audio_message = MessageField::some(aud);
        }
        _ => {
            let mut doc = wa::message::DocumentMessage::default();
            doc.url = Some(upload.url);
            doc.direct_path = Some(upload.direct_path);
            doc.media_key = Some(upload.media_key.to_vec());
            doc.file_enc_sha256 = Some(upload.file_enc_sha256.to_vec());
            doc.file_sha256 = Some(upload.file_sha256.to_vec());
            doc.file_length = Some(upload.file_length);
            doc.media_key_timestamp = upload.media_key_timestamp;
            doc.mimetype = Some(if mime_type.is_empty() {
                "application/octet-stream".into()
            } else {
                mime_type.into()
            });
            doc.file_name = Some(file_name.clone());
            doc.title = Some(file_name);
            if !caption.is_empty() {
                doc.caption = Some(caption.into());
            }
            message.document_message = MessageField::some(doc);
        }
    }

    if let Some(ctx) = reply_quote_context(runtime, quoted_id, quoted_sender, quoted_body, "Message").await {
        if let Some(m) = message.image_message.as_option_mut() {
            m.context_info = MessageField::some(ctx.clone());
        }
        if let Some(m) = message.sticker_message.as_option_mut() {
            m.context_info = MessageField::some(ctx.clone());
        }
        if let Some(m) = message.video_message.as_option_mut() {
            m.context_info = MessageField::some(ctx.clone());
        }
        if let Some(m) = message.audio_message.as_option_mut() {
            m.context_info = MessageField::some(ctx.clone());
        }
        if let Some(m) = message.document_message.as_option_mut() {
            m.context_info = MessageField::some(ctx);
        }
    }

    mark_forwarded(&mut message, forward);
    let final_message = if is_view_once_out && matches!(media_type, MediaType::Audio | MediaType::Ptt) {
        let mut fpm = wa::message::FutureProofMessage::default();
        fpm.message = MessageField::from_box(Box::new(message));
        let mut wrapper = wa::Message::default();
        wrapper.view_once_message_v2_extension = MessageField::some(fpm);
        wrapper
    } else if is_view_once_out && matches!(media_type, MediaType::Image | MediaType::Video) {
        let mut fpm = wa::message::FutureProofMessage::default();
        fpm.message = MessageField::from_box(Box::new(message));
        let mut wrapper = wa::Message::default();
        wrapper.view_once_message_v2 = MessageField::some(fpm);
        wrapper
    } else if sticker_sound_copy.is_some() || sent_sticker_sound.is_some() {
        wrap_sound_sticker(message)
    } else if let Some(parent_key) = album_parent_key(&to, media_meta.as_ref(), media_type) {
        whatsapp_rust::wacore::proto_helpers::wrap_as_album_child(message, parent_key)
    } else {
        message
    };

    let canonical_to = canonical_jid_str(&to.to_string());
    let eph_secs = runtime.chat_ephemeral_secs(&canonical_to);
    let mut opts = base_opts;
    if eph_secs > 0 {
        opts = opts.with_ephemeral_expiration(eph_secs);
    }

    learn_recipient_lid(&client, &to).await;
    // The album's first item sends the album message first, so WhatsApp knows how many items to
    // wait for and shows them in one bubble (#622). A retry sends it again with the same id,
    // which WhatsApp treats as the same message.
    if let Some(meta) = media_meta.as_ref().filter(|m| {
        !is_view_once_out && !m.album_parent_id.is_empty() && m.album_image_count + m.album_video_count > 0
    }) {
        let mut album_opts = with_chosen_message_id(SendOptions::default(), &meta.album_parent_id)?;
        if eph_secs > 0 {
            album_opts = album_opts.with_ephemeral_expiration(eph_secs);
        }
        client
            .send(SendRequest::new(&to, album_message(meta.album_image_count, meta.album_video_count)).with_options(album_opts))
            .await
            .map_err(|e| format!("send album failed: {e}"))?;
    }

    let result = client
        .send(SendRequest::new(&to, final_message).with_options(opts))
        .await
        .map_err(|e| format!("send media failed: {e}"))?;
    let sent_id = result.message_id.to_string();
    if let Some(ref jpeg) = sent_thumb {
        save_media_thumb(&runtime.files_dir_string(), &sent_id, jpeg);
    }
    // Sent: nothing to keep for a retry.
    keep_for_retry.copy = None;
    if let Some(shared) = runtime.shared_db_arc() {
        if let Some(ref aud) = sent_sticker_sound {
            let row = sticker_sound_meta(
                aud,
                &sent_id,
                &canonical_to,
                &crate::client::get_own_jid(runtime),
                true,
            );
            let _ = upsert_media_meta(&shared, row).await;
        } else if let Some((ref copy, ref mime)) = sticker_sound_copy {
            let row = sent_sticker_sound_meta(copy, mime, &sent_id, &canonical_to, &crate::client::get_own_jid(runtime));
            let _ = upsert_media_meta(&shared, row).await;
        }
        if let Some(mut row) = sent_copy {
            row.message_id = sent_id.clone();
            row.chat_jid = canonical_to;
            let _ = upsert_media_meta(&shared, row).await;
        }
    }
    Ok(sent_id)
}

/// The sound of sticker [source_id], ready to send with a copy of that sticker: its copy on
/// WhatsApp's servers when that has long enough left, like a forward. Otherwise the sound goes up
/// again, from the file on the phone or, if the user never played it, fetched once first. None
/// when the sticker has no sound or it can't be had; the sticker then goes out without it.
async fn sticker_sound_for_send(runtime: &BridgeRuntime, source_id: &str) -> Option<(ServerCopy, String)> {
    let shared = runtime.shared_db_arc()?;
    let sound_id = format!("{source_id}{STICKER_SOUND_SUFFIX}");
    let row = get_media_meta(&shared, &sound_id).await?;
    let mime = sticker_sound_mime(&row.mime_type);
    if let Some(copy) = server_copy_from_row(&row, MediaType::Audio, now_secs()) {
        return Some((copy, mime));
    }
    let client = runtime.client_arc()?;
    let files_dir = runtime.files_dir_string();
    let local = find_existing_media_file(&files_dir, &sound_id, "AUDIO", &row.mime_type, "");
    let from_phone = match local {
        Some(path) => tokio::task::spawn_blocking(move || std::fs::read(path))
            .await
            .ok()
            .and_then(Result::ok)
            .filter(|b| !b.is_empty()),
        None => None,
    };
    let bytes = match from_phone {
        Some(b) => b,
        None => client.download(&row, DownloadLimits::default()).await.ok()?,
    };
    let upload = client
        .upload(bytes, MediaType::Audio, UploadOptions::default())
        .await
        .ok()?;
    Some((ServerCopy::from(upload), mime))
}

fn sticker_sound_mime(stored: &str) -> String {
    if stored.starts_with("audio/") {
        stored.to_string()
    } else {
        "audio/ogg; codecs=opus".to_string()
    }
}

/// The audio part inside a sticker with sound: a plain audio message, not a voice note.
fn sticker_sound_audio(copy: &ServerCopy, mime: &str, seconds: u32) -> wa::message::AudioMessage {
    let mut aud = wa::message::AudioMessage::default();
    if !copy.url.is_empty() {
        aud.url = Some(copy.url.clone());
    }
    aud.direct_path = Some(copy.direct_path.clone());
    aud.media_key = Some(copy.media_key.clone());
    aud.file_enc_sha256 = Some(copy.file_enc_sha256.clone());
    aud.file_sha256 = Some(copy.file_sha256.clone());
    aud.file_length = Some(copy.file_length);
    aud.media_key_timestamp = copy.media_key_timestamp;
    aud.mimetype = Some(sticker_sound_mime(mime));
    aud.ptt = Some(false);
    if seconds > 0 {
        aud.seconds = Some(seconds);
    }
    aud
}

/// How WhatsApp sends a sticker with sound: the sticker, sound inside, wrapped in
/// `audioStickerMessage` (field 134). Apps that don't know the wrapper skip it.
fn wrap_sound_sticker(message: wa::Message) -> wa::Message {
    let mut fpm = wa::message::FutureProofMessage::default();
    fpm.message = MessageField::from_box(Box::new(message));
    let mut wrapper = wa::Message::default();
    wrapper.audio_sticker_message = MessageField::some(fpm);
    wrapper
}

fn sent_sticker_sound_meta(
    copy: &ServerCopy,
    mime: &str,
    sent_id: &str,
    chat_jid: &str,
    own_jid: &str,
) -> MediaMetaRow {
    MediaMetaRow {
        message_id: format!("{sent_id}{STICKER_SOUND_SUFFIX}"),
        chat_jid: chat_jid.into(),
        sender_jid: own_jid.into(),
        msg_type: "AUDIO".into(),
        direct_path: copy.direct_path.clone(),
        media_key: copy.media_key.clone(),
        file_enc_sha256: copy.file_enc_sha256.clone(),
        file_sha256: copy.file_sha256.clone(),
        file_length: copy.file_length as i64,
        mime_type: sticker_sound_mime(mime),
        file_name: String::new(),
        is_from_me: 1,
    }
}

/// Where a file sits on WhatsApp's servers: fresh from an upload, or the copy an earlier message
/// already points at (a forward).
#[derive(Clone)]
struct ServerCopy {
    url: String,
    direct_path: String,
    media_key: Vec<u8>,
    file_enc_sha256: Vec<u8>,
    file_sha256: Vec<u8>,
    file_length: u64,
    media_key_timestamp: Option<i64>,
    streaming_sidecar: Option<Vec<u8>>,
}

impl From<UploadResponse> for ServerCopy {
    fn from(upload: UploadResponse) -> Self {
        ServerCopy {
            url: upload.url,
            direct_path: upload.direct_path,
            media_key: upload.media_key.to_vec(),
            file_enc_sha256: upload.file_enc_sha256.to_vec(),
            file_sha256: upload.file_sha256.to_vec(),
            file_length: upload.file_length,
            media_key_timestamp: Some(upload.media_key_timestamp),
            streaming_sidecar: upload.streaming_sidecar,
        }
    }
}

/// Part A4.3: a file uploaded at Send, kept until its message's turn so the send itself is quick.
/// In memory only: after a restart the send uploads again, as before.
struct PreUpload {
    file_path: String,
    media_type: MediaType,
    copy: ServerCopy,
    uploaded_at: i64,
}

/// At most this many uploads wait for their turn; past it the oldest is forgotten (its send just
/// uploads again).
const MAX_PRE_UPLOADS: usize = 64;

/// A pre-upload is used only while its server copy has at least this long left.
const PRE_UPLOAD_MIN_LIFETIME_SECS: i64 = 24 * 60 * 60;

fn pre_uploads() -> &'static std::sync::Mutex<std::collections::HashMap<String, PreUpload>> {
    static MAP: std::sync::OnceLock<std::sync::Mutex<std::collections::HashMap<String, PreUpload>>> =
        std::sync::OnceLock::new();
    MAP.get_or_init(|| std::sync::Mutex::new(std::collections::HashMap::new()))
}

fn store_pre_upload(message_id: &str, upload: PreUpload) {
    if let Ok(mut map) = pre_uploads().lock() {
        if map.len() >= MAX_PRE_UPLOADS && !map.contains_key(message_id) {
            if let Some(oldest) = map
                .iter()
                .min_by_key(|(_, p)| p.uploaded_at)
                .map(|(id, _)| id.clone())
            {
                map.remove(&oldest);
            }
        }
        map.insert(message_id.to_string(), upload);
    }
}

/// The upload made for [message_id] at Send, when it is for this file, as this kind of message,
/// and still has a good while left on WhatsApp's servers. Used once either way.
fn take_pre_upload(message_id: &str, file_path: &str, media_type: MediaType, now: i64) -> Option<ServerCopy> {
    if message_id.is_empty() {
        return None;
    }
    let pre = pre_uploads().lock().ok()?.remove(message_id)?;
    if pre.file_path != file_path || pre.media_type != media_type {
        return None;
    }
    let lasts = match direct_path_expiry_secs(&pre.copy.direct_path) {
        Some(expires) => expires.saturating_sub(now) >= PRE_UPLOAD_MIN_LIFETIME_SECS,
        None => true,
    };
    lasts.then_some(pre.copy)
}

/// Part A4.5: holds a message's own upload while its send runs. Unless the send succeeds (and
/// [copy] is cleared), it is kept like an upload made at Send, so the retry under the same id
/// reuses it. Runs on every way out: an error, or the send being called off.
struct KeepUploadForRetry {
    message_id: String,
    file_path: String,
    media_type: MediaType,
    copy: Option<ServerCopy>,
}

impl Drop for KeepUploadForRetry {
    fn drop(&mut self) {
        let Some(copy) = self.copy.take() else { return };
        if self.message_id.is_empty() {
            return;
        }
        store_pre_upload(
            &self.message_id,
            PreUpload {
                file_path: std::mem::take(&mut self.file_path),
                media_type: self.media_type,
                copy,
                uploaded_at: now_secs(),
            },
        );
    }
}

/// Forgets the upload made for [message_id] (its send was dropped).
pub fn drop_pre_upload(message_id: &str) {
    if let Ok(mut map) = pre_uploads().lock() {
        map.remove(message_id);
    }
}

/// Part A4.3: uploads [file_path] for message [message_id] now, before the message's turn in its
/// chat, so its send only sends the message. Takes the same kind arguments as
/// [send_media_message], so the upload is made for the same kind of message.
pub async fn pre_upload_media(
    runtime: &BridgeRuntime,
    message_id: &str,
    file_path: &str,
    mime_type: &str,
    caption: &str,
    quality_mode: &str,
    is_voice_note: bool,
) -> Result<(), String> {
    if message_id.trim().is_empty() {
        return Err("pre-upload needs the message id".to_string());
    }
    let client = runtime
        .client_arc()
        .ok_or_else(|| "client not connected".to_string())?;
    let (media_type, is_view_once, _) =
        resolve_outbound_media_type(mime_type, caption, quality_mode, is_voice_note, false);
    let path_owned = file_path.to_string();
    let data = tokio::task::spawn_blocking(move || std::fs::read(&path_owned))
        .await
        .map_err(|e| format!("read task failed for {file_path}: {e}"))?
        .map_err(|e| format!("failed to read upload file {file_path}: {e}"))?;
    let (copy, _) = upload_once(runtime, &client, data, media_type, is_view_once, message_id).await?;
    store_pre_upload(
        message_id,
        PreUpload {
            file_path: file_path.to_string(),
            media_type,
            copy,
            uploaded_at: now_secs(),
        },
    );
    Ok(())
}

/// Part A6.4: the same file goes up to WhatsApp once, like WhatsApp, however many chats it goes
/// to: one photo sent to several chats, a forward whose source copy has run out, or the same
/// file sent again. Sends of the same bytes as the same kind of message take turns, and later
/// ones reuse the copy the first one made, or one this account already has on record. A
/// view-once file always gets its own upload. Says whether it uploaded now.
async fn upload_once(
    runtime: &BridgeRuntime,
    client: &whatsapp_rust::client::Client,
    data: Vec<u8>,
    media_type: MediaType,
    is_view_once: bool,
    message_id: &str,
) -> Result<(ServerCopy, bool), String> {
    // Part A6.5: the message's bubble shows how far the upload is, and its X stops it.
    crate::upload_progress::cancellable(
        message_id,
        upload_once_inner(runtime, client, data, media_type, is_view_once, message_id),
    )
    .await
}

async fn upload_once_inner(
    runtime: &BridgeRuntime,
    client: &whatsapp_rust::client::Client,
    data: Vec<u8>,
    media_type: MediaType,
    is_view_once: bool,
    message_id: &str,
) -> Result<(ServerCopy, bool), String> {
    if is_view_once {
        let key = format!("once:{message_id}");
        let _watch = crate::upload_progress::watch(&key, message_id);
        let upload = crate::upload_progress::tracked(
            &key,
            client.upload(data, media_type, UploadOptions::default()),
        )
        .await
        .map_err(|e| format!("media upload failed: {e}"))?;
        return Ok((ServerCopy::from(upload), true));
    }
    let (data, sha) = tokio::task::spawn_blocking(move || {
        use sha2::{Digest, Sha256};
        let sha = Sha256::digest(&data).to_vec();
        (data, sha)
    })
    .await
    .map_err(|e| format!("hash task failed: {e}"))?;
    let key = shared_upload_key(&sha, media_type);
    // Before waiting its turn: a message waiting for the same bytes shows the upload under way.
    let _watch = crate::upload_progress::watch(&key, message_id);
    let turn = shared_upload_turn(&key);
    let _turn = turn.lock().await;

    if let Some(copy) = recent_shared_upload(&key, now_secs()) {
        return Ok((copy, false));
    }
    if let Some(shared) = runtime.shared_db_arc() {
        let rows = crate::meta_db::own_media_meta_by_sha256(&shared, &sha).await;
        if let Some(copy) = own_copy_from_rows(&rows, &sha, media_type, now_secs()) {
            remember_shared_upload(&key, copy.clone(), now_secs());
            return Ok((copy, false));
        }
    }
    let copy = ServerCopy::from(
        crate::upload_progress::tracked(
            &key,
            client.upload(data, media_type, UploadOptions::default()),
        )
        .await
        .map_err(|e| format!("media upload failed: {e}"))?,
    );
    remember_shared_upload(&key, copy.clone(), now_secs());
    Ok((copy, true))
}

/// The first of [rows] (this account's own, newest first) that holds these exact bytes and can be
/// sent again as [media_type] for a good while yet.
fn own_copy_from_rows(rows: &[MediaMetaRow], sha: &[u8], media_type: MediaType, now: i64) -> Option<ServerCopy> {
    rows.iter()
        .filter(|row| row.is_from_me == 1 && row.file_sha256 == sha)
        .find_map(|row| server_copy_from_row(row, media_type, now))
}

/// Same bytes, same kind of message: the media key is made for the kind.
fn shared_upload_key(sha: &[u8], media_type: MediaType) -> String {
    let hex: String = sha.iter().map(|b| format!("{b:02x}")).collect();
    format!("{}:{hex}", media_type.app_info())
}

/// A copy made this session is reused for this long after its upload: long enough for a
/// forward run or a multi-send, short enough that a copy kept on record takes over after.
const SHARED_UPLOAD_KEEP_SECS: i64 = 60 * 60;

/// At most this many copies made this session are kept in memory.
const MAX_SHARED_UPLOADS: usize = 64;

fn shared_uploads() -> &'static std::sync::Mutex<std::collections::HashMap<String, (ServerCopy, i64)>> {
    static MAP: std::sync::OnceLock<std::sync::Mutex<std::collections::HashMap<String, (ServerCopy, i64)>>> =
        std::sync::OnceLock::new();
    MAP.get_or_init(|| std::sync::Mutex::new(std::collections::HashMap::new()))
}

fn remember_shared_upload(key: &str, copy: ServerCopy, now: i64) {
    if let Ok(mut map) = shared_uploads().lock() {
        map.retain(|_, (_, at)| now - *at <= SHARED_UPLOAD_KEEP_SECS);
        if map.len() >= MAX_SHARED_UPLOADS && !map.contains_key(key) {
            if let Some(oldest) = map.iter().min_by_key(|(_, (_, at))| *at).map(|(k, _)| k.clone()) {
                map.remove(&oldest);
            }
        }
        map.insert(key.to_string(), (copy, now));
    }
}

/// A copy made this session for these bytes, while it is recent and has a day left on the server.
fn recent_shared_upload(key: &str, now: i64) -> Option<ServerCopy> {
    let map = shared_uploads().lock().ok()?;
    let (copy, at) = map.get(key)?;
    if now - *at > SHARED_UPLOAD_KEEP_SECS {
        return None;
    }
    let lasts = match direct_path_expiry_secs(&copy.direct_path) {
        Some(expires) => expires.saturating_sub(now) >= PRE_UPLOAD_MIN_LIFETIME_SECS,
        None => true,
    };
    lasts.then(|| copy.clone())
}

/// One turn per file and kind, so two sends of the same bytes don't upload at once.
fn shared_upload_turn(key: &str) -> std::sync::Arc<tokio::sync::Mutex<()>> {
    static TURNS: std::sync::OnceLock<
        std::sync::Mutex<std::collections::HashMap<String, std::sync::Arc<tokio::sync::Mutex<()>>>>,
    > = std::sync::OnceLock::new();
    let turns = TURNS.get_or_init(|| std::sync::Mutex::new(std::collections::HashMap::new()));
    let mut map = turns.lock().unwrap_or_else(|e| e.into_inner());
    // Turns nobody holds or waits for are dropped as new ones come in.
    if map.len() > 128 {
        map.retain(|_, turn| std::sync::Arc::strong_count(turn) > 1);
    }
    map.entry(key.to_string()).or_default().clone()
}

/// A forward only reuses a server copy with at least this long left, so someone who opens it a
/// few days later still gets the file.
const REUSE_MIN_LIFETIME_SECS: i64 = 7 * 24 * 60 * 60;

/// The server copy message [source_id] points at, when a send of [media_type] can reuse it.
async fn reusable_server_copy(
    runtime: &BridgeRuntime,
    source_id: &str,
    media_type: MediaType,
    now: i64,
) -> Option<ServerCopy> {
    let shared = runtime.shared_db_arc()?;
    let row = get_media_meta(&shared, source_id).await?;
    server_copy_from_row(&row, media_type, now)
}

/// Reusable only with complete details, the same kind of file (the key is made for it), and a
/// path that stays valid for [REUSE_MIN_LIFETIME_SECS] more.
fn server_copy_from_row(row: &MediaMetaRow, media_type: MediaType, now: i64) -> Option<ServerCopy> {
    if row.media_type().app_info() != media_type.app_info()
        || !row.direct_path.starts_with('/')
        || row.media_key.len() != 32
        || row.file_enc_sha256.len() != 32
        || row.file_sha256.len() != 32
        || row.file_length <= 0
    {
        return None;
    }
    let expires = direct_path_expiry_secs(&row.direct_path)?;
    if expires.saturating_sub(now) < REUSE_MIN_LIFETIME_SECS {
        return None;
    }
    Some(ServerCopy {
        url: format!("https://mmg.whatsapp.net{}", row.direct_path),
        direct_path: row.direct_path.clone(),
        media_key: row.media_key.clone(),
        file_enc_sha256: row.file_enc_sha256.clone(),
        file_sha256: row.file_sha256.clone(),
        file_length: row.file_length as u64,
        media_key_timestamp: None,
        streaming_sidecar: None,
    })
}

/// When a direct path stops working: its `oe` value, in hex seconds. None when it has none.
fn direct_path_expiry_secs(direct_path: &str) -> Option<i64> {
    let query = direct_path.split_once('?')?.1;
    query
        .split('&')
        .find_map(|kv| kv.strip_prefix("oe="))
        .and_then(|hex| i64::from_str_radix(hex, 16).ok())
}

/// The message type stored with a sent file's download details.
fn media_meta_type(media_type: MediaType) -> &'static str {
    match media_type {
        MediaType::Image => "IMAGE",
        MediaType::Video | MediaType::Gif => "VIDEO",
        MediaType::Audio => "AUDIO",
        MediaType::Ptt => "PTT",
        MediaType::Sticker => "STICKER",
        _ => "DOCUMENT",
    }
}

pub async fn edit_message(
    runtime: &BridgeRuntime,
    chat_jid_str: &str,
    message_id: &str,
    new_text: &str,
) -> Result<(), String> {
    let client = runtime
        .client_arc()
        .ok_or_else(|| "client not connected".to_string())?;
    let chat = parse_jid_flexible(chat_jid_str)?;
    let mut msg = wa::Message::default();
    msg.conversation = Some(new_text.to_string());
    // Channel posts aren't end-to-end encrypted, so they're edited through the channel API.
    if chat.is_newsletter() {
        let id = channel_message_id(message_id)?;
        return client
            .newsletter()
            .edit_message_raw(&chat, id, msg)
            .await
            .map_err(|e| format!("edit failed: {e}"));
    }
    let mid = MessageId::new(message_id).map_err(|e| format!("invalid message id: {e}"))?;
    let target = MessageRef::new(&chat, mid, None, true).map_err(|e| format!("{e}"))?;
    client
        .edit_message(EditRequest::new(target, msg))
        .await
        .map_err(|e| format!("edit failed: {e}"))?;
    Ok(())
}

/// The id to edit or delete a channel post by. Posts loaded from channel history without their
/// own id get a made-up "nl_" id in Wupp, which the server wouldn't know.
fn channel_message_id(message_id: &str) -> Result<String, String> {
    let id = message_id.trim();
    if id.is_empty() || id.starts_with("nl_") {
        return Err("CHANNEL_POST_NO_ID".to_string());
    }
    Ok(id.to_string())
}

pub async fn revoke_message(
    runtime: &BridgeRuntime,
    chat_jid_str: &str,
    message_id: &str,
) -> Result<(), String> {
    let client = runtime
        .client_arc()
        .ok_or_else(|| "client not connected".to_string())?;
    let chat = parse_jid_flexible(chat_jid_str)?;
    // Deleting a channel post goes through the channel API; the chat path refuses channels.
    if chat.is_newsletter() {
        let id = channel_message_id(message_id)?;
        return client
            .newsletter()
            .revoke_message_raw(&chat, id)
            .await
            .map_err(|e| format!("revoke failed: {e}"));
    }
    client
        .revoke_message_raw(chat, message_id.to_string(), RevokeType::Sender)
        .await
        .map_err(|e| format!("revoke failed: {e}"))?;
    Ok(())
}

pub async fn delete_chat_remote(
    runtime: &BridgeRuntime,
    chat_jid_str: &str,
    last_msg_id: &str,
    last_from_me: bool,
    last_timestamp_ms: i64,
    delete_media: bool,
) -> Result<(), String> {
    let client = runtime
        .client_arc()
        .ok_or_else(|| "client not connected".to_string())?;
    let chat = synced_chat_jid(runtime, parse_jid_flexible(chat_jid_str)?).await;
    let ts_secs = if last_timestamp_ms > 0 {
        last_timestamp_ms / 1000
    } else {
        now_millis() / 1000
    };
    let mut items = Vec::new();
    if let Ok(mid) = MessageId::new(last_msg_id) {
        if let Ok(mref) = MessageRef::new(&chat, mid, None, last_from_me) {
            items.push((mref, ts_secs));
        }
    }
    let range = whatsapp_rust::features::message_range(ts_secs, None, items);
    client
        .chat_actions()
        .delete_chat(&chat, delete_media, Some(range))
        .await
        .map_err(|e| format!("delete_chat failed: {e}"))
}

pub async fn set_chat_pin_remote(
    runtime: &BridgeRuntime,
    chat_jid_str: &str,
    pinned: bool,
) -> Result<(), String> {
    let client = runtime
        .client_arc()
        .ok_or_else(|| "client not connected".to_string())?;
    let chat = parse_jid_flexible(chat_jid_str)?;
    if pinned {
        client
            .chat_actions()
            .pin_chat(&chat)
            .await
            .map_err(|e| format!("pin_chat failed: {e}"))
    } else {
        client
            .chat_actions()
            .unpin_chat(&chat)
            .await
            .map_err(|e| format!("unpin_chat failed: {e}"))
    }
}

pub async fn set_chat_mute_remote(
    runtime: &BridgeRuntime,
    chat_jid_str: &str,
    muted: bool,
) -> Result<(), String> {
    let client = runtime
        .client_arc()
        .ok_or_else(|| "client not connected".to_string())?;
    let chat = parse_jid_flexible(chat_jid_str)?;
    if chat.is_newsletter() {
        return client
            .newsletter()
            .set_follower_mute(&chat, muted)
            .await
            .map_err(|e| format!("toggle newsletter mute failed: {e}"));
    }
    if muted {
        client
            .chat_actions()
            .mute_chat(&chat)
            .await
            .map_err(|e| format!("mute_chat failed: {e}"))
    } else {
        client
            .chat_actions()
            .unmute_chat(&chat)
            .await
            .map_err(|e| format!("unmute_chat failed: {e}"))
    }
}

pub async fn set_chat_archive_remote(
    runtime: &BridgeRuntime,
    chat_jid_str: &str,
    archived: bool,
) -> Result<(), String> {
    let client = runtime
        .client_arc()
        .ok_or_else(|| "client not connected".to_string())?;
    let chat = parse_jid_flexible(chat_jid_str)?;
    if archived {
        client
            .chat_actions()
            .archive_chat(&chat, None)
            .await
            .map_err(|e| format!("archive_chat failed: {e}"))
    } else {
        client
            .chat_actions()
            .unarchive_chat(&chat, None)
            .await
            .map_err(|e| format!("unarchive_chat failed: {e}"))
    }
}

pub async fn mark_read_manual(
    runtime: &BridgeRuntime,
    chat_jid_str: &str,
    sender_jid_str: &str,
    message_ids_csv: &str,
) -> Result<(), String> {
    let client = runtime
        .client_arc()
        .ok_or_else(|| "client not connected".to_string())?;
    let chat = parse_jid_flexible(chat_jid_str)?;
    let sender = (!sender_jid_str.trim().is_empty())
        .then(|| parse_jid_flexible(sender_jid_str).ok())
        .flatten();
    let ids = split_csv(message_ids_csv);
    let id_refs: Vec<&str> = ids.iter().map(String::as_str).collect();
    if id_refs.is_empty() {
        return Ok(());
    }
    client
        .mark_as_read(&chat, sender.as_ref(), &id_refs)
        .await
        .map_err(|e| format!("mark_as_read failed: {e}"))
}

pub async fn send_played_receipt_manual(
    runtime: &BridgeRuntime,
    chat_jid_str: &str,
    sender_jid_str: &str,
    message_id: &str,
) -> Result<(), String> {
    let client = runtime
        .client_arc()
        .ok_or_else(|| "client not connected".to_string())?;
    let chat = parse_jid_flexible(chat_jid_str)?;
    let sender = (!sender_jid_str.trim().is_empty())
        .then(|| parse_jid_flexible(sender_jid_str).ok())
        .flatten();
    if message_id.trim().is_empty() {
        return Ok(());
    }
    client
        .mark_as_played(&chat, sender.as_ref(), &[message_id.trim()])
        .await
        .map_err(|e| format!("mark_as_played failed: {e}"))
}

pub async fn send_chat_presence_manual(
    runtime: &BridgeRuntime,
    chat_jid_str: &str,
    state: &str,
    media: &str,
    blocked_by_ghost: bool,
) -> Result<(), String> {
    if blocked_by_ghost || runtime.ghost_presence.load(std::sync::atomic::Ordering::Relaxed) {
        return Ok(());
    }
    let client = runtime
        .client_arc()
        .ok_or_else(|| "client not connected".to_string())?;
    let chat = parse_jid_flexible(chat_jid_str)?;
    let activity = match state {
        "composing" if media == "audio" => ChatActivity::RecordingAudio,
        "composing" => ChatActivity::Typing,
        _ => ChatActivity::Idle,
    };
    client
        .chatstate()
        .send(&chat, activity)
        .await
        .map_err(|e| format!("send chatstate failed: {e}"))
}

pub async fn send_reaction(
    runtime: &BridgeRuntime,
    chat_jid_str: &str,
    target_id: &str,
    sender_jid_str: &str,
    from_me: bool,
    emoji: &str,
) -> Result<(), String> {
    let client = runtime
        .client_arc()
        .ok_or_else(|| "client not connected".to_string())?;
    let chat = parse_jid_flexible(chat_jid_str)?;
    if chat.is_newsletter() {
        let sid: u64 = target_id
            .rsplit('_')
            .next()
            .unwrap_or(target_id)
            .parse()
            .map_err(|_| "newsletter reaction target_id must be server_id integer".to_string())?;
        let nref = whatsapp_rust::wacore::types::message_ref::NewsletterMessageRef::new(
            &chat,
            None,
            Some(sid.into()),
        )
        .map_err(|e| format!("{e}"))?;
        client
            .newsletter()
            .send_reaction(&nref, emoji)
            .await
            .map_err(|e| format!("newsletter reaction failed: {e}"))?;
        return Ok(());
    }

    let mut key = wa::MessageKey::default();
    key.remote_jid = Some(chat.to_string());
    key.id = Some(target_id.to_string());
    key.from_me = Some(from_me);
    if (chat.is_group() || chat.is_status_broadcast()) && !sender_jid_str.trim().is_empty() {
        key.participant = Some(canonical_jid_str(sender_jid_str));
    }
    client
        .send_reaction_raw(chat, key, emoji)
        .await
        .map_err(|e| format!("send_reaction failed: {e}"))?;
    Ok(())
}

/// Replies to someone's status in your chat with them, the way WhatsApp's own apps do: one
/// text message that quotes the status (photo, video, voice or text) from `status@broadcast`.
/// Returns the id of the message that went out.
pub async fn send_status_reply(
    runtime: &BridgeRuntime,
    author_jid_str: &str,
    status_id: &str,
    reply_text: &str,
    status_type: &str,
    status_caption: &str,
    ghost_typing: bool,
) -> Result<String, String> {
    let client = runtime
        .client_arc()
        .ok_or_else(|| "client not connected".to_string())?;
    let author = parse_jid_flexible(author_jid_str)?;
    let stored = match runtime.shared_db_arc() {
        Some(shared) => get_media_meta(&shared, status_id).await,
        None => None,
    };
    let quoted = status_quote_message(status_type, status_caption, stored.as_ref());
    let msg = build_status_reply(&author, status_id, reply_text, &quoted)?;

    if !ghost_typing && !runtime.ghost_presence.load(std::sync::atomic::Ordering::Relaxed) {
        let _ = client.chatstate().send_paused(&author).await;
    }
    let eph_secs = runtime.chat_ephemeral_secs(&canonical_jid_str(&author.to_string()));
    let mut opts = SendOptions::default();
    if eph_secs > 0 {
        opts = opts.with_ephemeral_expiration(eph_secs);
    }
    learn_recipient_lid(&client, &author).await;
    let result = client
        .send(SendRequest::new(&author, msg).with_options(opts))
        .await
        .map_err(|e| format!("status reply failed: {e}"))?;
    Ok(result.message_id.to_string())
}

/// The reply itself: `reply_text` as an extended text, quoting the status through the engine's
/// WA Web quote builder (status replies are cross-chat, so it sets `remoteJid` to
/// `status@broadcast`). Refuses an empty reply or one aimed at a group, channel or status chat.
fn build_status_reply(
    author: &whatsapp_rust::wacore_binary::Jid,
    status_id: &str,
    reply_text: &str,
    quoted: &wa::Message,
) -> Result<wa::Message, String> {
    if reply_text.trim().is_empty() {
        return Err("status reply is empty".to_string());
    }
    if status_id.trim().is_empty() {
        return Err("status reply has no status id".to_string());
    }
    if author.is_group() || author.is_status_broadcast() || author.is_newsletter() {
        return Err(format!("status reply needs the status author, not {author}"));
    }
    let status_chat = parse_jid_flexible("status@broadcast")?;
    let ctx = whatsapp_rust::wacore::proto_helpers::build_quote_context_with_info(
        status_id,
        author,
        &status_chat,
        author,
        quoted,
    );
    let mut ext = wa::message::ExtendedTextMessage::default();
    ext.text = Some(reply_text.to_string());
    ext.context_info = MessageField::some(ctx);
    let mut msg = wa::Message::default();
    msg.extended_text_message = MessageField::some(ext);
    Ok(msg)
}

/// The status as the reply quotes it. Photos, videos and voice notes are rebuilt from the
/// media details the bridge saved when the status arrived (no network call), so the author's
/// phone shows the real thumbnail; anything else is quoted as its text.
fn status_quote_message(
    status_type: &str,
    caption: &str,
    stored: Option<&MediaMetaRow>,
) -> wa::Message {
    let kind = match status_type.trim().to_ascii_uppercase().as_str() {
        "AUDIO" | "VOICE" => "PTT".to_string(),
        other => other.to_string(),
    };
    let hint = QuoteHint {
        msg_type: kind,
        ..QuoteHint::default()
    };
    build_quoted_message(caption, " ", Some(&hint), stored, Vec::new())
}

/// What the app knows about a message someone replies to: its kind, length, file name, place,
/// contact card or poll options. The bridge adds the download details and preview picture it
/// saved itself, and [build_quoted_message] turns both into the quote WhatsApp shows above the
/// reply. Set by the app right before the send, keyed by the quoted message's id, and kept
/// (not used up), since several replies can quote the same message.
#[derive(Clone, Debug, Default, PartialEq)]
pub struct QuoteHint {
    pub msg_type: String,
    pub seconds: u32,
    pub mime_type: String,
    pub file_name: String,
    pub view_once: bool,
    pub gif: bool,
    pub latitude: Option<f64>,
    pub longitude: Option<f64>,
    pub place_name: String,
    pub place_address: String,
    pub contact_name: String,
    pub vcard: String,
    pub poll_options: Vec<String>,
    pub poll_selectable: u32,
    /// Shown when the quoted message has no text of its own and no kind we can rebuild,
    /// e.g. "📞 Voice call", so the quote is never blank.
    pub text: String,
}

impl QuoteHint {
    /// Reads the app's JSON (`type`, `seconds`, `mime`, `fileName`, `viewOnce`, `gif`,
    /// `lat`, `lon`, `placeName`, `placeAddress`, `contactName`, `vcard`, `pollOptions`,
    /// `pollSelectable`, `text`). Unknown or missing fields are left empty.
    pub fn from_json(json: &str) -> Option<Self> {
        let v: Value = serde_json::from_str(json).ok()?;
        let s = |k: &str| v.get(k).and_then(Value::as_str).unwrap_or("").trim().to_string();
        let n = |k: &str| v.get(k).and_then(Value::as_u64).unwrap_or(0).min(u32::MAX as u64) as u32;
        let b = |k: &str| v.get(k).and_then(Value::as_bool).unwrap_or(false);
        let f = |k: &str| v.get(k).and_then(Value::as_f64).filter(|x| x.is_finite());
        let msg_type = s("type");
        if msg_type.is_empty() {
            return None;
        }
        Some(QuoteHint {
            msg_type,
            seconds: n("seconds"),
            mime_type: s("mime"),
            file_name: s("fileName"),
            view_once: b("viewOnce"),
            gif: b("gif"),
            latitude: f("lat").filter(|x| (-90.0..=90.0).contains(x)),
            longitude: f("lon").filter(|x| (-180.0..=180.0).contains(x)),
            place_name: s("placeName"),
            place_address: s("placeAddress"),
            contact_name: s("contactName"),
            vcard: s("vcard"),
            poll_options: v
                .get("pollOptions")
                .and_then(Value::as_array)
                .map(|a| {
                    a.iter()
                        .filter_map(Value::as_str)
                        .map(|o| o.trim().to_string())
                        .filter(|o| !o.is_empty())
                        .collect()
                })
                .unwrap_or_default(),
            poll_selectable: n("pollSelectable"),
            text: s("text"),
        })
    }
}

fn quote_hints() -> &'static std::sync::Mutex<std::collections::HashMap<String, QuoteHint>> {
    static HINTS: std::sync::OnceLock<std::sync::Mutex<std::collections::HashMap<String, QuoteHint>>> =
        std::sync::OnceLock::new();
    HINTS.get_or_init(|| std::sync::Mutex::new(std::collections::HashMap::new()))
}

pub fn set_quote_hint(quoted_id: &str, hint: QuoteHint) {
    if quoted_id.trim().is_empty() {
        return;
    }
    if let Ok(mut map) = quote_hints().lock() {
        if map.len() > 128 {
            map.clear();
        }
        map.insert(quoted_id.to_string(), hint);
    }
}

fn quote_hint(quoted_id: &str) -> Option<QuoteHint> {
    quote_hints().lock().ok().and_then(|m| m.get(quoted_id).cloned())
}

/// The preview picture the bridge saved for [message_id] (`media/thumbs/<id>.jpg`), or empty.
fn saved_media_thumb(files_dir: &str, message_id: &str) -> Vec<u8> {
    if files_dir.is_empty() || message_id.trim().is_empty() {
        return Vec::new();
    }
    let name = crate::jid_helpers::safe_file_component(message_id);
    let path = Path::new(files_dir).join("media").join("thumbs").join(format!("{name}.jpg"));
    std::fs::read(path)
        .ok()
        .filter(|b| !b.is_empty() && b.len() <= MAX_MEDIA_THUMB_BYTES)
        .unwrap_or_default()
}

/// The quote a reply carries: who and which message, plus a copy of it built by
/// [build_quoted_message]. None when the message isn't a reply.
async fn reply_quote_context(
    runtime: &BridgeRuntime,
    quoted_id: &str,
    quoted_sender: &str,
    quoted_body: &str,
    fallback: &str,
) -> Option<wa::ContextInfo> {
    if quoted_id.is_empty() {
        return None;
    }
    let hint = quote_hint(quoted_id);
    let stored = match runtime.shared_db_arc() {
        Some(shared) => get_media_meta(&shared, quoted_id).await,
        None => None,
    };
    let thumb = saved_media_thumb(&runtime.files_dir_string(), quoted_id);
    let quoted = build_quoted_message(quoted_body, fallback, hint.as_ref(), stored.as_ref(), thumb);
    let mut ctx = wa::ContextInfo::default();
    ctx.stanza_id = Some(quoted_id.to_string());
    if !quoted_sender.is_empty() {
        ctx.participant = Some(canonical_jid_str(quoted_sender));
    }
    ctx.quoted_message = MessageField::from_box(Box::new(quoted));
    Some(ctx)
}

/// The copy of a replied-to message that goes inside the reply, built the way WhatsApp builds
/// it so the other phone shows "📷 Photo" with its preview, "🎤 0:16", the file name, and so on.
/// Before, every quote was plain text, and a photo or voice note without a caption arrived as
/// an empty quote. [body] is the quoted text or caption; [fallback] is used for a text quote
/// with no text. [stored] adds the download details, so tapping the quote can open the media.
/// No network call. A view-once message is quoted without its media or preview.
fn build_quoted_message(
    body: &str,
    fallback: &str,
    hint: Option<&QuoteHint>,
    stored: Option<&MediaMetaRow>,
    thumb: Vec<u8>,
) -> wa::Message {
    let body = body.trim();
    let text = (!body.is_empty()).then(|| body.to_string());
    let label = hint.map(|h| h.text.as_str()).filter(|t| !t.is_empty());
    let kind = hint
        .map(|h| h.msg_type.trim().to_ascii_uppercase())
        .filter(|t| !t.is_empty())
        .or_else(|| stored.map(|m| m.msg_type.trim().to_ascii_uppercase()).filter(|t| !t.is_empty()))
        .unwrap_or_else(|| "TEXT".to_string());
    let view_once = hint.is_some_and(|h| h.view_once);
    let media = if view_once {
        None
    } else {
        stored.filter(|m| m.media_key.len() == 32 && m.direct_path.starts_with('/'))
    };
    let thumb = (!view_once && !thumb.is_empty()).then_some(thumb);
    let seconds = hint.map(|h| h.seconds).filter(|s| *s > 0);
    let mime = |fallback: &str| {
        hint.map(|h| h.mime_type.clone())
            .filter(|m| !m.is_empty())
            .or_else(|| media.map(|m| m.mime_type.clone()).filter(|m| !m.is_empty()))
            .unwrap_or_else(|| fallback.to_string())
    };
    macro_rules! with_media_keys {
        ($m:ident) => {
            if let Some(row) = media {
                $m.direct_path = Some(row.direct_path.clone());
                $m.media_key = Some(row.media_key.clone());
                $m.file_enc_sha256 = Some(row.file_enc_sha256.clone());
                $m.file_sha256 = Some(row.file_sha256.clone());
                $m.file_length = (row.file_length > 0).then_some(row.file_length as u64);
            }
        };
    }
    let mut msg = wa::Message::default();
    match kind.as_str() {
        "IMAGE" => {
            let mut img = wa::message::ImageMessage::default();
            img.mimetype = Some(mime("image/jpeg"));
            img.caption = text;
            img.jpeg_thumbnail = thumb;
            img.view_once = view_once.then_some(true);
            with_media_keys!(img);
            msg.image_message = MessageField::some(img);
        }
        "VIDEO" | "GIF" => {
            let mut vid = wa::message::VideoMessage::default();
            vid.mimetype = Some(mime("video/mp4"));
            vid.caption = text;
            vid.seconds = seconds;
            vid.gif_playback = (kind == "GIF" || hint.is_some_and(|h| h.gif)).then_some(true);
            vid.jpeg_thumbnail = thumb;
            vid.view_once = view_once.then_some(true);
            with_media_keys!(vid);
            msg.video_message = MessageField::some(vid);
        }
        "PTT" | "VOICE" | "AUDIO" => {
            let is_voice = kind != "AUDIO";
            let mut aud = wa::message::AudioMessage::default();
            aud.mimetype = Some(mime(if is_voice { "audio/ogg; codecs=opus" } else { "audio/mpeg" }));
            aud.ptt = is_voice.then_some(true);
            aud.seconds = seconds;
            aud.view_once = view_once.then_some(true);
            with_media_keys!(aud);
            msg.audio_message = MessageField::some(aud);
        }
        "DOCUMENT" => {
            let mut doc = wa::message::DocumentMessage::default();
            let name = hint
                .map(|h| h.file_name.clone())
                .filter(|n| !n.is_empty())
                .or_else(|| media.map(|m| m.file_name.clone()).filter(|n| !n.is_empty()))
                .or_else(|| text.clone())
                .unwrap_or_else(|| "Document".to_string());
            doc.mimetype = Some(mime("application/octet-stream"));
            doc.caption = text.filter(|t| *t != name);
            doc.file_name = Some(name.clone());
            doc.title = Some(name);
            with_media_keys!(doc);
            msg.document_message = MessageField::some(doc);
        }
        "STICKER" => {
            let mut st = wa::message::StickerMessage::default();
            st.mimetype = Some(mime("image/webp"));
            with_media_keys!(st);
            msg.sticker_message = MessageField::some(st);
        }
        "LOCATION" if hint.is_some_and(|h| h.latitude.is_some() && h.longitude.is_some()) => {
            let h = hint.expect("checked above");
            let mut loc = wa::message::LocationMessage::default();
            loc.degrees_latitude = h.latitude;
            loc.degrees_longitude = h.longitude;
            loc.name = (!h.place_name.is_empty()).then(|| h.place_name.clone());
            loc.address = (!h.place_address.is_empty()).then(|| h.place_address.clone());
            msg.location_message = MessageField::some(loc);
        }
        "CONTACT" => {
            let mut c = wa::message::ContactMessage::default();
            let name = hint
                .map(|h| h.contact_name.clone())
                .filter(|n| !n.is_empty())
                .or_else(|| text.as_ref().and_then(|t| t.lines().next()).map(|l| l.trim().to_string()))
                .filter(|n| !n.is_empty())
                .unwrap_or_else(|| "Contact".to_string());
            c.display_name = Some(name);
            c.vcard = hint.map(|h| h.vcard.clone()).filter(|v| !v.is_empty());
            msg.contact_message = MessageField::some(c);
        }
        "POLL" => {
            let mut poll = wa::message::PollCreationMessage::default();
            poll.name = Some(text.unwrap_or_else(|| "Poll".to_string()));
            poll.options = hint
                .map(|h| h.poll_options.clone())
                .unwrap_or_default()
                .into_iter()
                .map(|name| {
                    let mut o = wa::message::poll_creation_message::Option::default();
                    o.option_name = Some(name);
                    o
                })
                .collect();
            let selectable = hint.map(|h| h.poll_selectable).filter(|n| *n > 0).unwrap_or(1);
            poll.selectable_options_count = Some(selectable);
            poll.poll_content_type = Some(wa::message::PollContentType::TEXT);
            if selectable == 1 {
                msg.poll_creation_message_v3 = MessageField::some(poll);
            } else {
                msg.poll_creation_message = MessageField::some(poll);
            }
        }
        _ => {
            msg.conversation = Some(text.or_else(|| label.map(str::to_string)).unwrap_or_else(|| fallback.to_string()))
        }
    }
    msg
}

pub async fn send_status_reaction(
    runtime: &BridgeRuntime,
    author_jid_str: &str,
    status_id: &str,
    emoji: &str,
) -> Result<(), String> {
    let client = runtime
        .client_arc()
        .ok_or_else(|| "client not connected".to_string())?;
    let status_chat = parse_jid_flexible("status@broadcast")?;
    let mut key = wa::MessageKey::default();
    key.remote_jid = Some(status_chat.to_string());
    key.id = Some(status_id.to_string());
    key.from_me = Some(false);
    key.participant = Some(canonical_jid_str(author_jid_str));

    let msg = build_reaction_message(key, emoji, now_millis());
    client
        .send(SendRequest::new(&status_chat, msg).with_options(SendOptions::default()))
        .await
        .map_err(|e| format!("status reaction failed: {e}"))?;
    Ok(())
}

pub async fn pin_chat_message(
    runtime: &BridgeRuntime,
    chat_jid_str: &str,
    message_id: &str,
    from_me: bool,
    sender_jid_str: &str,
    duration_secs: i64,
    is_unpin: bool,
) -> Result<(), String> {
    let client = runtime
        .client_arc()
        .ok_or_else(|| "client not connected".to_string())?;
    let chat = parse_jid_flexible(chat_jid_str)?;
    if message_id.trim().is_empty() {
        if is_unpin {
            client.chat_actions().unpin_chat(&chat).await
        } else {
            client.chat_actions().pin_chat(&chat).await
        }
        .map_err(|e| format!("pin chat failed: {e}"))?;
        return Ok(());
    }

    let mut key = wa::MessageKey::default();
    key.remote_jid = Some(chat.to_string());
    key.id = Some(message_id.to_string());
    key.from_me = Some(from_me);
    if chat.is_group() && !sender_jid_str.trim().is_empty() {
        key.participant = Some(canonical_jid_str(sender_jid_str));
    }
    if is_unpin {
        client
            .unpin_message_raw(chat, key)
            .await
            .map_err(|e| format!("unpin_message failed: {e}"))?;
    } else {
        let dur = match duration_secs {
            d if d <= 86400 => PinDuration::Hours24,
            d if d <= 604800 => PinDuration::Days7,
            _ => PinDuration::Days30,
        };
        client
            .pin_message_raw(chat, key, dur)
            .await
            .map_err(|e| format!("pin_message failed: {e}"))?;
    }
    Ok(())
}

fn resolve_outbound_media_type(
    mime_type: &str,
    caption: &str,
    quality_mode: &str,
    is_voice_note: bool,
    is_gif: bool,
) -> (MediaType, bool, bool) {
    let mime_lower = mime_type.trim().to_ascii_lowercase();
    let raw_mode = quality_mode.trim().to_ascii_lowercase();
    let is_view_once_flag = raw_mode.contains("viewonce") || raw_mode.contains("view_once");
    let mode_clean = raw_mode
        .trim_end_matches(":viewonce")
        .trim_end_matches("_viewonce")
        .trim();
    let is_sticker_out = !is_voice_note && (mode_clean == "sticker" || raw_mode.contains("sticker"));
    let is_gif_out = is_gif
        || (!is_voice_note
            && !is_sticker_out
            && (mode_clean == "gif" || raw_mode.contains("gif")));
    let is_view_once_out = is_view_once_flag && !is_gif_out && !is_sticker_out;

    let media_type = if is_voice_note {
        MediaType::Ptt
    } else if mode_clean == "forcedocument" {
        MediaType::Document
    } else if is_gif_out {
        MediaType::Gif
    } else if is_sticker_out
        || (mime_lower.starts_with("image/webp") && !is_view_once_out && caption.is_empty())
    {
        MediaType::Sticker
    } else if mime_lower.starts_with("image/") {
        MediaType::Image
    } else if mime_lower.starts_with("video/") {
        MediaType::Video
    } else if !is_view_once_out && mode_clean == "original" {
        MediaType::Document
    } else if mime_lower.starts_with("audio/") {
        MediaType::Audio
    } else {
        MediaType::Document
    };

    (media_type, is_view_once_out, is_gif_out)
}

#[cfg(test)]
mod tests {
    use super::*;

    fn server_copy(direct_path: &str) -> ServerCopy {
        ServerCopy {
            url: format!("https://mmg.whatsapp.net{direct_path}"),
            direct_path: direct_path.to_string(),
            media_key: vec![1; 32],
            file_enc_sha256: vec![2; 32],
            file_sha256: vec![3; 32],
            file_length: 10,
            media_key_timestamp: Some(1),
            streaming_sidecar: Some(vec![9]),
        }
    }

    fn pre(file: &str, media_type: MediaType, direct_path: &str, at: i64) -> PreUpload {
        PreUpload {
            file_path: file.to_string(),
            media_type,
            copy: server_copy(direct_path),
            uploaded_at: at,
        }
    }

    #[test]
    fn a_pre_upload_is_used_once_by_its_own_message_and_keeps_the_streaming_data() {
        store_pre_upload("PRE_OWN", pre("/m/a.mp4", MediaType::Video, "/v/t62/a", 1));
        assert!(take_pre_upload("", "/m/a.mp4", MediaType::Video, 2).is_none());
        let copy = take_pre_upload("PRE_OWN", "/m/a.mp4", MediaType::Video, 2).expect("used");
        assert_eq!(copy.streaming_sidecar, Some(vec![9]));
        assert_eq!(copy.media_key_timestamp, Some(1));
        assert!(take_pre_upload("PRE_OWN", "/m/a.mp4", MediaType::Video, 2).is_none());
    }

    #[test]
    fn a_pre_upload_for_another_file_or_kind_is_not_used() {
        store_pre_upload("PRE_FILE", pre("/m/a.jpg", MediaType::Image, "/v/t62/a", 1));
        assert!(take_pre_upload("PRE_FILE", "/m/b.jpg", MediaType::Image, 2).is_none());
        // Dropped on the mismatch, so a stale one can't be picked up later.
        assert!(take_pre_upload("PRE_FILE", "/m/a.jpg", MediaType::Image, 2).is_none());

        store_pre_upload("PRE_KIND", pre("/m/a.mp4", MediaType::Video, "/v/t62/a", 1));
        assert!(take_pre_upload("PRE_KIND", "/m/a.mp4", MediaType::Document, 2).is_none());
    }

    #[test]
    fn a_pre_upload_close_to_expiry_is_not_used() {
        let now = 0x6800_0000_i64;
        let soon = format!("/v/t62/a?oe={:X}", now + 3_600);
        let later = format!("/v/t62/a?oe={:X}", now + 3 * 24 * 3_600);
        store_pre_upload("PRE_SOON", pre("/m/a.jpg", MediaType::Image, &soon, now));
        assert!(take_pre_upload("PRE_SOON", "/m/a.jpg", MediaType::Image, now).is_none());
        store_pre_upload("PRE_LATER", pre("/m/a.jpg", MediaType::Image, &later, now));
        assert!(take_pre_upload("PRE_LATER", "/m/a.jpg", MediaType::Image, now).is_some());
    }

    #[test]
    fn a_failed_send_keeps_its_own_upload_for_the_retry() {
        {
            let _failed = KeepUploadForRetry {
                message_id: "KEEP_FAIL".to_string(),
                file_path: "/m/a.mp4".to_string(),
                media_type: MediaType::Video,
                copy: Some(server_copy("/v/t62/a")),
            };
        }
        let copy = take_pre_upload("KEEP_FAIL", "/m/a.mp4", MediaType::Video, 2).expect("kept");
        assert_eq!(copy.streaming_sidecar, Some(vec![9]));
    }

    #[test]
    fn a_sent_message_or_a_forward_keeps_nothing() {
        {
            let mut sent = KeepUploadForRetry {
                message_id: "KEEP_SENT".to_string(),
                file_path: "/m/a.jpg".to_string(),
                media_type: MediaType::Image,
                copy: Some(server_copy("/v/t62/a")),
            };
            sent.copy = None;
            let _forward = KeepUploadForRetry {
                message_id: "KEEP_FWD".to_string(),
                file_path: "/m/a.jpg".to_string(),
                media_type: MediaType::Image,
                copy: None,
            };
            let _no_id = KeepUploadForRetry {
                message_id: String::new(),
                file_path: "/m/a.jpg".to_string(),
                media_type: MediaType::Image,
                copy: Some(server_copy("/v/t62/a")),
            };
        }
        assert!(take_pre_upload("KEEP_SENT", "/m/a.jpg", MediaType::Image, 2).is_none());
        assert!(take_pre_upload("KEEP_FWD", "/m/a.jpg", MediaType::Image, 2).is_none());
    }

    #[test]
    fn dropping_a_pre_upload_forgets_it() {
        store_pre_upload("PRE_DROP", pre("/m/a.jpg", MediaType::Image, "/v/t62/a", 1));
        drop_pre_upload("PRE_DROP");
        assert!(take_pre_upload("PRE_DROP", "/m/a.jpg", MediaType::Image, 2).is_none());
    }

    #[test]
    fn channel_message_id_refuses_made_up_ids() {
        assert_eq!(channel_message_id("3EB0ABC123").unwrap(), "3EB0ABC123");
        assert_eq!(channel_message_id("nl_120363_42").unwrap_err(), "CHANNEL_POST_NO_ID");
        assert_eq!(channel_message_id("  ").unwrap_err(), "CHANNEL_POST_NO_ID");
    }

    fn album_photo(kind: wa::message_association::AssociationType, parent: &str) -> wa::Message {
        let mut key = wa::MessageKey::default();
        key.id = Some(parent.to_string());
        let mut assoc = wa::MessageAssociation::default();
        assoc.association_type = Some(kind);
        assoc.parent_message_key = MessageField::some(key);
        let mut ctx = wa::MessageContextInfo::default();
        ctx.message_association = MessageField::some(assoc);
        let mut msg = wa::Message::default();
        msg.image_message = MessageField::some(wa::message::ImageMessage::default());
        msg.message_context_info = MessageField::some(ctx);
        msg
    }

    #[test]
    fn album_photo_points_at_its_album() {
        use wa::message_association::AssociationType as A;
        assert_eq!(extract_album_parent_id(&album_photo(A::MEDIA_ALBUM, "ALBUM1")), "ALBUM1");
        // An HD copy is linked too, but it is not an album.
        assert_eq!(extract_album_parent_id(&album_photo(A::HD_IMAGE_DUAL_UPLOAD, "P1")), "");
        assert_eq!(extract_album_parent_id(&wa::Message::default()), "");
    }

    #[test]
    fn broadcast_list_message_goes_to_the_sender_chat() {
        let list: Jid = "1691046288@broadcast".parse().unwrap();
        assert!(is_received_broadcast_list(&list, false));
        // Your own list messages stay with the list.
        assert!(!is_received_broadcast_list(&list, true));
        let status: Jid = "status@broadcast".parse().unwrap();
        assert!(!is_received_broadcast_list(&status, false));
        let person: Jid = "966500000000@s.whatsapp.net".parse().unwrap();
        assert!(!is_received_broadcast_list(&person, false));
        let group: Jid = "120363000000000000@g.us".parse().unwrap();
        assert!(!is_received_broadcast_list(&group, false));
    }

    #[test]
    fn album_items_point_at_their_album() {
        let to: Jid = "966500000000@s.whatsapp.net".parse().unwrap();
        let meta = OutboundMediaMeta {
            width: 0,
            height: 0,
            jpeg_thumbnail: Vec::new(),
            album_parent_id: "3EB0ALBUM".into(),
            album_image_count: 2,
            album_video_count: 0,
        };
        let key = album_parent_key(&to, Some(&meta), MediaType::Image).expect("photo joins");
        assert_eq!(key.id.as_deref(), Some("3EB0ALBUM"));
        assert_eq!(key.from_me, Some(true));
        assert_eq!(key.remote_jid.as_deref(), Some("966500000000@s.whatsapp.net"));
        assert!(album_parent_key(&to, Some(&meta), MediaType::Document).is_none());
        assert!(album_parent_key(&to, None, MediaType::Image).is_none());

        let album = album_message(2, 1);
        let a = album.album_message.as_option().unwrap();
        assert_eq!((a.expected_image_count, a.expected_video_count), (Some(2), Some(1)));
        // What the app reads back from an album item.
        let child = whatsapp_rust::wacore::proto_helpers::wrap_as_album_child(wa::Message::default(), key);
        assert_eq!(extract_album_parent_id(&child), "3EB0ALBUM");
    }

    #[test]
    fn business_name_comes_from_the_verified_name() {
        let mut info = MessageInfo::default();
        assert_eq!(verified_business_name(&info), "");
        info.verified_name = Some(Box::new(whatsapp_rust::wacore::stanza::business::VerifiedName {
            name: Some(" Fictitious Biz ".into()),
            serial: None,
            issuer: None,
            verified_level: None,
            certificate: None,
        }));
        assert_eq!(verified_business_name(&info), "Fictitious Biz");
        // Your own messages never name the chat after you.
        info.source.is_from_me = true;
        assert_eq!(verified_business_name(&info), "");
    }

    fn labelled_text(label: Option<&str>, ts: Option<i64>) -> wa::Message {
        let mut ml = wa::MemberLabel::default();
        ml.label = label.map(str::to_string);
        ml.label_timestamp = ts;
        let mut ctx = wa::ContextInfo::default();
        ctx.member_label = MessageField::some(ml);
        let mut ext = wa::message::ExtendedTextMessage::default();
        ext.text = Some("hi".into());
        ext.context_info = MessageField::some(ctx);
        let mut msg = wa::Message::default();
        msg.extended_text_message = MessageField::some(ext);
        msg
    }

    #[test]
    fn plain_text_says_nothing_about_member_label() {
        // Regression (#403): plain text has no context info. It must not read as "label removed".
        let mut msg = wa::Message::default();
        msg.conversation = Some("Okay".into());
        assert_eq!(extract_member_label(&msg, 5_000), None);
    }

    #[test]
    fn member_label_uses_its_own_time_and_falls_back_to_message_time() {
        assert_eq!(
            extract_member_label(&labelled_text(Some("  Moderator "), Some(1_700_000_000)), 5_000),
            Some(("Moderator".to_string(), 1_700_000_000_000))
        );
        assert_eq!(
            extract_member_label(&labelled_text(Some("VIP"), None), 5_000),
            Some(("VIP".to_string(), 5_000))
        );
        // An explicit empty label is a removal, not "nothing said".
        assert_eq!(
            extract_member_label(&labelled_text(Some(""), Some(10)), 5_000),
            Some((String::new(), 10_000))
        );
    }

    fn sticker_with_sound(key_len: usize, path: &str) -> wa::message::StickerMessage {
        let mut audio = wa::message::AudioMessage::default();
        audio.media_key = Some(vec![7; key_len]);
        audio.direct_path = Some(path.into());
        audio.seconds = Some(3);
        audio.file_length = Some(4_096);
        audio.mimetype = Some("audio/ogg; codecs=opus".into());
        let mut stk = wa::message::StickerMessage::default();
        stk.audio = Some(wa::message::sticker_message::Audio::AudioMessage(Box::new(audio)));
        stk
    }

    #[test]
    fn sticker_sound_needs_a_real_key_and_path() {
        assert!(sticker_sound(&wa::message::StickerMessage::default()).is_none());
        assert!(sticker_sound(&sticker_with_sound(32, "/v/t62/x")).is_some());
        assert!(sticker_sound(&sticker_with_sound(31, "/v/t62/x")).is_none());
        assert!(sticker_sound(&sticker_with_sound(32, "")).is_none());
    }

    #[test]
    fn sticker_sound_gets_its_own_audio_download_id() {
        let stk = sticker_with_sound(32, "/v/t62/x");
        let row = sticker_sound_meta(sticker_sound(&stk).unwrap(), "ABC", "g@g.us", "s@lid", false);
        assert_eq!(row.message_id, "ABC__sound");
        assert_eq!(row.msg_type, "AUDIO");
        assert!(matches!(row.media_type(), MediaType::Audio));
        assert_eq!(row.file_length, 4_096);
        assert!(is_sticker_sound_id(&row.message_id));
        assert!(!is_sticker_sound_id("ABC"));
        assert!(!is_sticker_sound_id(STICKER_SOUND_SUFFIX));
    }

    #[test]
    fn sticker_duration_carries_sound_length() {
        let mut msg = wa::Message::default();
        msg.sticker_message = MessageField::some(sticker_with_sound(32, "/v/t62/x"));
        let (kind, _, _, _, _, secs, _, _, _) = classify_message(&msg, "ABC", "g@g.us", "s@lid", false);
        assert_eq!(kind, "STICKER");
        assert_eq!(secs, 3);

        let mut silent = wa::Message::default();
        silent.sticker_message = MessageField::some(wa::message::StickerMessage::default());
        let (_, _, _, _, _, secs, _, _, _) = classify_message(&silent, "ABC", "g@g.us", "s@lid", false);
        assert_eq!(secs, 0);
    }

    #[test]
    fn outbound_sticker_sound_is_consumed_once() {
        let key = "/tmp/test_sticker_sound_once.webp";
        let sound = PendingStickerSound {
            audio_path: "/tmp/test_sound.ogg".into(),
            mime_type: "audio/ogg; codecs=opus".into(),
            duration_sec: 4,
        };
        set_outbound_sticker_sound(key, sound.clone());
        assert_eq!(take_outbound_sticker_sound(key), Some(sound));
        assert!(take_outbound_sticker_sound(key).is_none());
    }

    #[test]
    fn media_dimensions_come_from_image_and_video_messages() {
        let mut img = wa::message::ImageMessage::default();
        img.width = Some(1080);
        img.height = Some(1920);
        let mut msg = wa::Message::default();
        msg.image_message = MessageField::some(img);
        assert_eq!(extract_media_dimensions(&msg), (1080, 1920));

        let mut vid = wa::message::VideoMessage::default();
        vid.width = Some(1280);
        vid.height = Some(720);
        let mut msg = wa::Message::default();
        msg.video_message = MessageField::some(vid);
        assert_eq!(extract_media_dimensions(&msg), (1280, 720));

        let mut bad = wa::message::ImageMessage::default();
        bad.width = Some(0);
        bad.height = Some(500);
        let mut msg = wa::Message::default();
        msg.image_message = MessageField::some(bad);
        assert_eq!(extract_media_dimensions(&msg), (0, 0));
        assert_eq!(extract_media_dimensions(&wa::Message::default()), (0, 0));
    }

    #[test]
    fn member_label_is_cleaned_and_capped() {
        assert_eq!(clean_member_label(" a\u{0007}b\n "), "ab");
        assert_eq!(clean_member_label(&"x".repeat(100)).chars().count(), 60);
    }

    #[test]
    fn original_quality_photo_with_caption_stays_image() {
        let (mt, vo, gif) = resolve_outbound_media_type(
            "image/jpeg",
            "caption text",
            "original",
            false,
            false,
        );
        assert!(matches!(mt, MediaType::Image));
        assert!(!vo);
        assert!(!gif);

        let (mt_png, _, _) = resolve_outbound_media_type("image/png", "hello", "original", false, false);
        assert!(matches!(mt_png, MediaType::Image));
    }

    #[test]
    fn webp_with_caption_sends_as_image_while_blank_caption_webp_is_sticker() {
        let (mt_cap, _, _) = resolve_outbound_media_type("image/webp", "look", "hd", false, false);
        assert!(matches!(mt_cap, MediaType::Image));

        let (mt_stk, _, _) = resolve_outbound_media_type("image/webp", "", "standard", false, false);
        assert!(matches!(mt_stk, MediaType::Sticker));
    }

    #[test]
    fn documents_videos_and_view_once_resolve_correctly() {
        let (mt_doc, _, _) = resolve_outbound_media_type(
            "application/pdf",
            "invoice",
            "original",
            false,
            false,
        );
        assert!(matches!(mt_doc, MediaType::Document));

        let (mt_vid, _, _) = resolve_outbound_media_type("video/mp4", "clip", "original", false, false);
        assert!(matches!(mt_vid, MediaType::Video));
        let (mt_forced, _, _) =
            resolve_outbound_media_type("video/mp4", "", "forcedocument", false, false);
        assert!(matches!(mt_forced, MediaType::Document));

        let (mt_vo, vo, _) = resolve_outbound_media_type("image/jpeg", "", "hd:viewonce", false, false);
        assert!(matches!(mt_vo, MediaType::Image));
        assert!(vo);
    }

    fn sound_copy() -> ServerCopy {
        ServerCopy {
            url: String::new(),
            direct_path: "/v/t62.7117-24/sound.enc?oe=7FFFFFFF".into(),
            media_key: vec![7; 32],
            file_enc_sha256: vec![8; 32],
            file_sha256: vec![9; 32],
            file_length: 4096,
            media_key_timestamp: None,
            streaming_sidecar: None,
        }
    }

    #[test]
    fn sound_sticker_goes_out_wrapped_with_its_sound_inside() {
        let mut stk = wa::message::StickerMessage::default();
        stk.mimetype = Some("image/webp".into());
        stk.audio = Some(wa::message::sticker_message::Audio::AudioMessage(Box::new(
            sticker_sound_audio(&sound_copy(), "", 3),
        )));
        let mut msg = wa::Message::default();
        msg.sticker_message = MessageField::some(stk);

        let wrapped = wrap_sound_sticker(msg);
        assert!(!wrapped.sticker_message.is_set());
        let inner = wrapped.audio_sticker_message.as_option().unwrap().message.as_option().unwrap();
        assert!(inner.sticker_message.is_set());

        // What a receiver sees after unwrapping: the sticker, with a sound it can download.
        let base = wrapped.get_base_message();
        let sound = base.sticker_message.as_option().and_then(sticker_sound).unwrap();
        assert_eq!(sound.ptt, Some(false));
        assert_eq!(sound.seconds, Some(3));
        assert_eq!(sound.mimetype.as_deref(), Some("audio/ogg; codecs=opus"));
        assert_eq!(sound.media_key.as_deref(), Some(&[7u8; 32][..]));
        assert!(sound.url.is_none());
    }

    #[test]
    fn sent_sticker_sound_is_saved_under_the_sound_id() {
        let row = sent_sticker_sound_meta(&sound_copy(), "audio/mpeg", "SENT1", "1@s.whatsapp.net", "2@s.whatsapp.net");
        assert_eq!(row.message_id, "SENT1__sound");
        assert!(is_sticker_sound_id(&row.message_id));
        assert_eq!(row.msg_type, "AUDIO");
        assert_eq!(row.mime_type, "audio/mpeg");
        assert_eq!(row.is_from_me, 1);
        assert_eq!(sticker_sound_mime("image/webp"), "audio/ogg; codecs=opus");
    }

    fn status_author() -> whatsapp_rust::wacore_binary::Jid {
        parse_jid_flexible("2349015573005@s.whatsapp.net").unwrap()
    }

    #[test]
    fn status_reply_sends_only_the_typed_text() {
        let quoted = status_quote_message("IMAGE", "", None);
        let msg = build_status_reply(&status_author(), "STATUS1", "\u{1F602}", &quoted).unwrap();
        assert!(msg.conversation.is_none());
        let ext = msg.extended_text_message.as_option().unwrap();
        assert_eq!(ext.text.as_deref(), Some("\u{1F602}"));
        assert!(!ext.text.as_deref().unwrap().contains("@s.whatsapp.net"));
    }

    #[test]
    fn status_reply_quotes_the_status_from_status_broadcast() {
        let quoted = status_quote_message("TEXT", "Good morning", None);
        let msg = build_status_reply(&status_author(), "STATUS1", "hi", &quoted).unwrap();
        let ctx = msg.extended_text_message.as_option().unwrap().context_info.as_option().unwrap();
        assert_eq!(ctx.stanza_id.as_deref(), Some("STATUS1"));
        assert_eq!(ctx.participant.as_deref(), Some("2349015573005@s.whatsapp.net"));
        assert_eq!(ctx.remote_jid.as_deref(), Some("status@broadcast"));
        let q = ctx.quoted_message.as_option().unwrap();
        assert_eq!(q.conversation.as_deref(), Some("Good morning"));
    }

    #[test]
    fn status_reply_refuses_empty_text_and_wrong_targets() {
        let quoted = status_quote_message("TEXT", "x", None);
        assert!(build_status_reply(&status_author(), "S", "   ", &quoted).is_err());
        assert!(build_status_reply(&status_author(), "", "hi", &quoted).is_err());
        let group = parse_jid_flexible("123-456@g.us").unwrap();
        assert!(build_status_reply(&group, "S", "hi", &quoted).is_err());
        let status = parse_jid_flexible("status@broadcast").unwrap();
        assert!(build_status_reply(&status, "S", "hi", &quoted).is_err());
    }

    #[test]
    fn photo_status_quote_carries_the_saved_media_and_caption() {
        let meta = stored_photo("/v/t62.7118-24/status.enc");
        let q = status_quote_message("IMAGE", " sunset ", Some(&meta));
        let img = q.image_message.as_option().unwrap();
        assert_eq!(img.caption.as_deref(), Some("sunset"));
        assert_eq!(img.media_key.as_deref(), Some(&[1u8; 32][..]));
        assert_eq!(img.direct_path.as_deref(), Some("/v/t62.7118-24/status.enc"));
        assert_eq!(img.mimetype.as_deref(), Some("image/jpeg"));
        assert!(q.conversation.is_none());
    }

    #[test]
    fn photo_status_quote_without_saved_media_is_still_a_photo() {
        let q = status_quote_message("image", "", None);
        let img = q.image_message.as_option().unwrap();
        assert!(img.caption.is_none());
        assert!(img.media_key.is_none());
        let v = status_quote_message("VIDEO", "clip", None);
        assert_eq!(v.video_message.as_option().unwrap().caption.as_deref(), Some("clip"));
    }

    fn stored_photo(direct_path: &str) -> MediaMetaRow {
        MediaMetaRow {
            message_id: "SRC".into(),
            chat_jid: "1@s.whatsapp.net".into(),
            sender_jid: "1@s.whatsapp.net".into(),
            msg_type: "IMAGE".into(),
            direct_path: direct_path.into(),
            media_key: vec![1; 32],
            file_enc_sha256: vec![2; 32],
            file_sha256: vec![3; 32],
            file_length: 1234,
            mime_type: "image/jpeg".into(),
            file_name: String::new(),
            is_from_me: 0,
        }
    }

    fn stored_as(msg_type: &str, mime: &str) -> MediaMetaRow {
        let mut row = stored_photo("/v/t62.7117-24/quoted.enc");
        row.msg_type = msg_type.into();
        row.mime_type = mime.into();
        row
    }

    #[test]
    fn other_kinds_use_the_app_label_instead_of_blank() {
        let call = build_quoted_message("", " ", Some(&hint(r#"{"type":"CALL","text":"📞 Voice call"}"#)), None, Vec::new());
        assert_eq!(call.conversation.as_deref(), Some("📞 Voice call"));
        // Its own text still wins over the label.
        let own = build_quoted_message("hi", " ", Some(&hint(r#"{"type":"INTERACTIVE","text":"Buttons"}"#)), None, Vec::new());
        assert_eq!(own.conversation.as_deref(), Some("hi"));
    }

    fn hint(json: &str) -> QuoteHint {
        QuoteHint::from_json(json).expect("hint parses")
    }

    #[test]
    fn quoted_voice_note_is_a_voice_note_with_its_length_and_keys() {
        // The bug: a reply to a voice note arrived on WhatsApp with an empty quote.
        let row = stored_as("PTT", "audio/ogg; codecs=opus");
        let q = build_quoted_message("", " ", Some(&hint(r#"{"type":"PTT","seconds":16}"#)), Some(&row), Vec::new());
        assert!(q.conversation.is_none());
        let aud = q.audio_message.as_option().expect("audio quote");
        assert_eq!(aud.ptt, Some(true));
        assert_eq!(aud.seconds, Some(16));
        assert_eq!(aud.mimetype.as_deref(), Some("audio/ogg; codecs=opus"));
        assert_eq!(aud.media_key.as_deref(), Some(&[1u8; 32][..]));
        assert_eq!(aud.direct_path.as_deref(), Some("/v/t62.7117-24/quoted.enc"));
    }

    #[test]
    fn quoted_photo_without_caption_is_a_photo_with_its_preview() {
        let row = stored_photo("/v/t62.7118-24/p.enc");
        let q = build_quoted_message("", " ", Some(&hint(r#"{"type":"IMAGE"}"#)), Some(&row), vec![9, 9, 9]);
        let img = q.image_message.as_option().expect("photo quote");
        assert!(img.caption.is_none());
        assert_eq!(img.jpeg_thumbnail.as_deref(), Some(&[9u8, 9, 9][..]));
        assert_eq!(img.media_key.as_deref(), Some(&[1u8; 32][..]));
        assert!(q.conversation.is_none());
    }

    #[test]
    fn saved_details_alone_still_give_the_right_kind() {
        // Older app build or a message the app couldn't look up: the bridge's own row decides.
        let row = stored_as("VIDEO", "video/mp4");
        let q = build_quoted_message("clip", " ", None, Some(&row), Vec::new());
        let vid = q.video_message.as_option().expect("video quote");
        assert_eq!(vid.caption.as_deref(), Some("clip"));
        assert_eq!(vid.media_key.as_deref(), Some(&[1u8; 32][..]));
    }

    #[test]
    fn view_once_is_quoted_without_media_or_preview() {
        let row = stored_photo("/v/t62.7118-24/p.enc");
        let q = build_quoted_message("", " ", Some(&hint(r#"{"type":"IMAGE","viewOnce":true}"#)), Some(&row), vec![1]);
        let img = q.image_message.as_option().unwrap();
        assert_eq!(img.view_once, Some(true));
        assert!(img.media_key.is_none());
        assert!(img.direct_path.is_none());
        assert!(img.jpeg_thumbnail.is_none());
    }

    #[test]
    fn gif_audio_document_and_sticker_quotes() {
        let gif = build_quoted_message("", " ", Some(&hint(r#"{"type":"VIDEO","gif":true,"seconds":3}"#)), None, Vec::new());
        let vid = gif.video_message.as_option().unwrap();
        assert_eq!(vid.gif_playback, Some(true));
        assert_eq!(vid.seconds, Some(3));

        let song = build_quoted_message("", " ", Some(&hint(r#"{"type":"AUDIO","seconds":200,"mime":"audio/mpeg"}"#)), None, Vec::new());
        let aud = song.audio_message.as_option().unwrap();
        assert!(aud.ptt.is_none());
        assert_eq!(aud.seconds, Some(200));

        let doc = build_quoted_message("report.pdf", " ", Some(&hint(r#"{"type":"DOCUMENT","fileName":"report.pdf","mime":"application/pdf"}"#)), None, Vec::new());
        let d = doc.document_message.as_option().unwrap();
        assert_eq!(d.file_name.as_deref(), Some("report.pdf"));
        assert_eq!(d.title.as_deref(), Some("report.pdf"));
        assert!(d.caption.is_none());
        assert_eq!(d.mimetype.as_deref(), Some("application/pdf"));

        let sticker = build_quoted_message("", " ", Some(&hint(r#"{"type":"STICKER"}"#)), None, Vec::new());
        assert_eq!(sticker.sticker_message.as_option().unwrap().mimetype.as_deref(), Some("image/webp"));
    }

    #[test]
    fn location_contact_and_poll_quotes() {
        let loc = build_quoted_message(
            "",
            "Location",
            Some(&hint(r#"{"type":"LOCATION","lat":24.86,"lon":67.0,"placeName":"Clifton","placeAddress":"Karachi"}"#)),
            None,
            Vec::new(),
        );
        let l = loc.location_message.as_option().unwrap();
        assert_eq!(l.degrees_latitude, Some(24.86));
        assert_eq!(l.name.as_deref(), Some("Clifton"));
        // A location the app couldn't read falls back to text, never an empty quote.
        let bad = build_quoted_message("", "Location", Some(&hint(r#"{"type":"LOCATION"}"#)), None, Vec::new());
        assert_eq!(bad.conversation.as_deref(), Some("Location"));

        let contact = build_quoted_message("Ali\n+92300", " ", Some(&hint(r#"{"type":"CONTACT"}"#)), None, Vec::new());
        assert_eq!(contact.contact_message.as_option().unwrap().display_name.as_deref(), Some("Ali"));

        let poll = build_quoted_message("Lunch?", " ", Some(&hint(r#"{"type":"POLL","pollOptions":["Pizza"," Biryani "],"pollSelectable":1}"#)), None, Vec::new());
        let p = poll.poll_creation_message_v3.as_option().unwrap();
        assert_eq!(p.name.as_deref(), Some("Lunch?"));
        let names: Vec<_> = p.options.iter().filter_map(|o| o.option_name.clone()).collect();
        assert_eq!(names, vec!["Pizza".to_string(), "Biryani".to_string()]);
        let multi = build_quoted_message("Days", " ", Some(&hint(r#"{"type":"POLL","pollOptions":["Mon","Tue"],"pollSelectable":2}"#)), None, Vec::new());
        assert!(multi.poll_creation_message.as_option().is_some());
    }

    #[test]
    fn text_quotes_stay_text() {
        let q = build_quoted_message(" See you ", " ", Some(&hint(r#"{"type":"TEXT"}"#)), None, Vec::new());
        assert_eq!(q.conversation.as_deref(), Some("See you"));
        let empty = build_quoted_message("", " ", None, None, Vec::new());
        assert_eq!(empty.conversation.as_deref(), Some(" "));
    }

    #[test]
    fn quote_hint_ignores_bad_input() {
        assert!(QuoteHint::from_json("not json").is_none());
        assert!(QuoteHint::from_json(r#"{"seconds":3}"#).is_none());
        let h = hint(r#"{"type":"LOCATION","lat":120.0,"lon":500.0,"seconds":-4}"#);
        assert!(h.latitude.is_none());
        assert!(h.longitude.is_none());
        assert_eq!(h.seconds, 0);
    }

    #[test]
    fn reply_text_carries_the_typed_quote_and_mentions() {
        let mut ctx = wa::ContextInfo::default();
        ctx.stanza_id = Some("Q1".into());
        ctx.quoted_message = MessageField::from_box(Box::new(build_quoted_message(
            "",
            " ",
            Some(&hint(r#"{"type":"PTT","seconds":5}"#)),
            None,
            Vec::new(),
        )));
        let msg = build_text_or_extended_message("hi", Some(ctx), vec!["1@s.whatsapp.net".into()], None);
        let ext = msg.extended_text_message.as_option().unwrap();
        let c = ext.context_info.as_option().unwrap();
        assert_eq!(c.stanza_id.as_deref(), Some("Q1"));
        assert_eq!(c.mentioned_jid, vec!["1@s.whatsapp.net".to_string()]);
        assert!(c.quoted_message.as_option().unwrap().audio_message.as_option().is_some());
        let plain = build_text_or_extended_message("hi", None, Vec::new(), None);
        assert_eq!(plain.conversation.as_deref(), Some("hi"));
    }

    #[test]
    fn group_jid_mention_becomes_the_mention_all_flag() {
        let msg = build_text_or_extended_message(
            "@all hi @123",
            None,
            vec!["120363000000000000@g.us".into(), "123@s.whatsapp.net".into()],
            None,
        );
        let ext = msg.extended_text_message.as_option().unwrap();
        assert_eq!(ext.text.as_deref(), Some("@all hi @123"));
        let c = ext.context_info.as_option().unwrap();
        assert_eq!(c.non_jid_mentions, Some(NON_JID_MENTION_ALL));
        assert_eq!(c.mentioned_jid, vec!["123@s.whatsapp.net".to_string()]);

        let only_all = build_text_or_extended_message("@all", None, vec!["1-2@g.us".into()], None);
        let c = only_all.extended_text_message.as_option().unwrap().context_info.as_option().unwrap();
        assert_eq!(c.non_jid_mentions, Some(NON_JID_MENTION_ALL));
        assert!(c.mentioned_jid.is_empty());

        let people = build_text_or_extended_message("@1", None, vec!["1@s.whatsapp.net".into()], None);
        let c = people.extended_text_message.as_option().unwrap().context_info.as_option().unwrap();
        assert_eq!(c.non_jid_mentions, None);
    }

    #[test]
    fn direct_path_expiry_reads_hex_seconds() {
        assert_eq!(
            direct_path_expiry_secs("/v/t62.7118-24/x.enc?ccb=11-4&oh=01_a&oe=65BCEDEA&_nc_sid=5e03e0"),
            Some(0x65BC_EDEA)
        );
        assert_eq!(direct_path_expiry_secs("/v/t62.7118-24/x.enc?ccb=11-4"), None);
        assert_eq!(direct_path_expiry_secs("/v/t62.7118-24/x.enc"), None);
    }

    fn own_photo(direct_path: &str, sha: u8) -> MediaMetaRow {
        let mut row = stored_photo(direct_path);
        row.is_from_me = 1;
        row.file_sha256 = vec![sha; 32];
        row
    }

    #[test]
    fn the_same_file_reuses_only_its_own_fresh_copy() {
        let now = 0x6000_0000_i64;
        let fresh = format!("/v/t62.7118-24/x.enc?oe={:X}", now + REUSE_MIN_LIFETIME_SECS + 60);
        let stale = format!("/v/t62.7118-24/y.enc?oe={:X}", now + 60);
        let sha = vec![7u8; 32];

        let copy = own_copy_from_rows(&[own_photo(&stale, 7), own_photo(&fresh, 7)], &sha, MediaType::Image, now)
            .expect("fresh own copy");
        assert_eq!(copy.direct_path, fresh);

        // Someone else's message can claim any hash: never sent in place of our file.
        let mut theirs = own_photo(&fresh, 7);
        theirs.is_from_me = 0;
        assert!(own_copy_from_rows(&[theirs], &sha, MediaType::Image, now).is_none());
        // Other bytes, or a different kind of message, need their own upload.
        assert!(own_copy_from_rows(&[own_photo(&fresh, 8)], &sha, MediaType::Image, now).is_none());
        assert!(own_copy_from_rows(&[own_photo(&fresh, 7)], &sha, MediaType::Video, now).is_none());
        // Running out soon: uploaded again.
        assert!(own_copy_from_rows(&[own_photo(&stale, 7)], &sha, MediaType::Image, now).is_none());
    }

    #[test]
    fn uploads_are_shared_by_bytes_and_kind() {
        let a = shared_upload_key(&[1u8; 32], MediaType::Image);
        assert_eq!(a, shared_upload_key(&[1u8; 32], MediaType::Image));
        assert_ne!(a, shared_upload_key(&[2u8; 32], MediaType::Image));
        assert_ne!(a, shared_upload_key(&[1u8; 32], MediaType::Document));
        assert!(std::sync::Arc::ptr_eq(&shared_upload_turn(&a), &shared_upload_turn(&a)));
    }

    #[test]
    fn a_copy_made_this_session_is_reused_for_an_hour() {
        let now = 0x6000_0000_i64;
        let key = shared_upload_key(&[9u8; 32], MediaType::Image);
        let path = format!("/v/t62.7118-24/z.enc?oe={:X}", now + 30 * 24 * 60 * 60);
        let copy = server_copy_from_row(&own_photo(&path, 9), MediaType::Image, now).expect("copy");
        remember_shared_upload(&key, copy, now);

        assert!(recent_shared_upload(&key, now + 60).is_some());
        assert!(recent_shared_upload(&key, now + SHARED_UPLOAD_KEEP_SECS + 1).is_none());
        assert!(recent_shared_upload("IMAGE:unknown", now).is_none());
    }

    #[test]
    fn forward_reuses_a_fresh_copy_of_the_same_kind() {
        let now = 0x6000_0000_i64;
        let fresh = format!("/v/t62.7118-24/x.enc?oe={:X}", now + REUSE_MIN_LIFETIME_SECS + 60);
        let copy = server_copy_from_row(&stored_photo(&fresh), MediaType::Image, now).expect("reused");
        assert_eq!(copy.direct_path, fresh);
        assert_eq!(copy.url, format!("https://mmg.whatsapp.net{fresh}"));
        assert_eq!(copy.file_length, 1234);
        // A sticker shares the photo key; a video doesn't.
        assert!(server_copy_from_row(&stored_photo(&fresh), MediaType::Sticker, now).is_some());
        assert!(server_copy_from_row(&stored_photo(&fresh), MediaType::Video, now).is_none());
    }

    #[test]
    fn forward_uploads_again_when_the_copy_is_old_or_incomplete() {
        let now = 0x6000_0000_i64;
        let soon = format!("/v/t62.7118-24/x.enc?oe={:X}", now + 3600);
        assert!(server_copy_from_row(&stored_photo(&soon), MediaType::Image, now).is_none());
        assert!(server_copy_from_row(&stored_photo("/v/t62.7118-24/x.enc"), MediaType::Image, now).is_none());
        let fresh = format!("/v/t62.7118-24/x.enc?oe={:X}", now + REUSE_MIN_LIFETIME_SECS * 2);
        let mut no_key = stored_photo(&fresh);
        no_key.media_key.clear();
        assert!(server_copy_from_row(&no_key, MediaType::Image, now).is_none());
    }

    #[test]
    fn forward_mark_turns_plain_text_into_extended_text() {
        let mut m = wa::Message::default();
        m.conversation = Some("hi".into());
        mark_forwarded(&mut m, Some(0));
        assert!(m.conversation.is_none());
        let ext = m.extended_text_message.as_option().expect("extended");
        assert_eq!(ext.text.as_deref(), Some("hi"));
        assert_eq!(extract_forwarded(&m), (true, 0));

        let mut fresh = wa::Message::default();
        fresh.conversation = Some("hi".into());
        mark_forwarded(&mut fresh, None);
        assert_eq!(fresh.conversation.as_deref(), Some("hi"));
        assert_eq!(extract_forwarded(&fresh), (false, 0));
    }
}
