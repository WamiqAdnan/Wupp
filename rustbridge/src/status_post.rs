//! Posting a status from Wupp (#496).
//!
//! WhatsApp Web posts statuses the same way: the post is encrypted once and fanned out
//! to the people allowed to see it. Who that is comes from the phone's own setting
//! (Settings › Privacy › Status), which WhatsApp syncs to linked devices. We never guess:
//! if the setting hasn't synced yet, or uses a list we can't read, the post is refused.

use std::collections::HashSet;

use serde_json::json;
use whatsapp_rust::media::{image_message, video_message, ImageOptions, VideoOptions};
use whatsapp_rust::upload::UploadOptions;
use whatsapp_rust::wacore::download::MediaType;
use whatsapp_rust::waproto::whatsapp as wa;
use whatsapp_rust::waproto::whatsapp::sync_action_value::status_privacy_action::StatusDistributionMode as Mode;
use whatsapp_rust::{Jid, StatusPrivacySetting, StatusSendOptions};

use crate::jid_helpers::canonical_jid_str;
use crate::meta_db::list_saved_contacts;
use crate::messaging::{take_outbound_media_meta, OutboundMediaMeta};
use crate::runtime::BridgeRuntime;

/// Error codes the app turns into plain messages.
pub const ERR_AUDIENCE_UNKNOWN: &str = "STATUS_AUDIENCE_UNKNOWN";
pub const ERR_AUDIENCE_UNSUPPORTED: &str = "STATUS_AUDIENCE_UNSUPPORTED";
pub const ERR_NO_RECIPIENTS: &str = "STATUS_NO_RECIPIENTS";

/// The phone's status audience, reduced to what we need.
#[derive(Debug, Clone, PartialEq)]
pub(crate) enum StatusAudience {
    /// All saved contacts.
    Contacts,
    /// Saved contacts except these.
    ContactsExcept(Vec<String>),
    /// Only these people.
    OnlyShareWith(Vec<String>),
}

pub(crate) fn audience_from_action(action: &wa::sync_action_value::StatusPrivacyAction) -> Result<StatusAudience, String> {
    let mode = action.mode.as_ref().and_then(|m| m.as_known());
    match mode {
        Some(Mode::CONTACTS) => Ok(StatusAudience::Contacts),
        Some(Mode::DENY_LIST) => Ok(StatusAudience::ContactsExcept(action.user_jid.clone())),
        Some(Mode::ALLOW_LIST) => Ok(StatusAudience::OnlyShareWith(action.user_jid.clone())),
        // A custom list picked on the phone: share with the people in the selected lists.
        Some(Mode::CUSTOM_LIST) => {
            let picked: Vec<String> = action
                .custom_lists
                .iter()
                .filter(|l| l.is_selected == Some(true))
                .flat_map(|l| l.user_jid.iter().cloned())
                .collect();
            if picked.is_empty() {
                Err(ERR_AUDIENCE_UNSUPPORTED.to_string())
            } else {
                Ok(StatusAudience::OnlyShareWith(picked))
            }
        }
        // Close friends lives on the phone only; we can't see who's on it.
        // Also any mode added after this build: refuse rather than guess.
        _ => Err(ERR_AUDIENCE_UNSUPPORTED.to_string()),
    }
}

/// Who receives the post, plus the privacy mode WhatsApp expects on the stanza.
/// [saved] holds (jid, lid) pairs of saved contacts; either side may be empty.
pub(crate) fn status_recipients(
    audience: &StatusAudience,
    saved: &[(String, String)],
) -> Result<(Vec<String>, StatusPrivacySetting), String> {
    let canon = |s: &str| canonical_jid_str(s.trim());
    // One id per person, preferring the phone-number form when we have it.
    let person = |(jid, lid): &(String, String)| -> Option<String> {
        let jid = canon(jid);
        let lid = canon(lid);
        if jid.ends_with("@s.whatsapp.net") || jid.ends_with("@lid") {
            Some(jid)
        } else if lid.ends_with("@lid") {
            Some(lid)
        } else {
            None
        }
    };
    let (list, privacy) = match audience {
        StatusAudience::Contacts => (
            saved.iter().filter_map(person).collect::<Vec<_>>(),
            StatusPrivacySetting::Contacts,
        ),
        StatusAudience::ContactsExcept(excluded) => {
            let excluded: HashSet<String> = excluded.iter().map(|j| canon(j)).collect();
            let list = saved
                .iter()
                .filter(|(jid, lid)| !excluded.contains(&canon(jid)) && !excluded.contains(&canon(lid)))
                .filter_map(person)
                .collect();
            (list, StatusPrivacySetting::DenyList)
        }
        StatusAudience::OnlyShareWith(allowed) => (
            allowed
                .iter()
                .map(|j| canon(j))
                .filter(|j| j.ends_with("@s.whatsapp.net") || j.ends_with("@lid"))
                .collect(),
            StatusPrivacySetting::AllowList,
        ),
    };
    let mut seen = HashSet::new();
    let list: Vec<String> = list.into_iter().filter(|j| seen.insert(j.clone())).collect();
    if list.is_empty() {
        return Err(ERR_NO_RECIPIENTS.to_string());
    }
    Ok((list, privacy))
}

/// The status font for a protocol font code; anything unknown falls back to the default font.
fn status_font(code: i32) -> wa::message::extended_text_message::FontType {
    use wa::message::extended_text_message::FontType;
    match code {
        1 => FontType::SYSTEM_TEXT,
        2 => FontType::FB_SCRIPT,
        6 => FontType::SYSTEM_BOLD,
        7 => FontType::MORNINGBREEZE_REGULAR,
        8 => FontType::CALISTOGA_REGULAR,
        9 => FontType::EXO2_EXTRABOLD,
        10 => FontType::COURIERPRIME_BOLD,
        _ => FontType::SYSTEM,
    }
}

/// Tells WhatsApp the size of a photo or video status, when we know it.
fn set_size(msg: &mut wa::Message, meta: &OutboundMediaMeta) {
    if meta.width == 0 || meta.height == 0 {
        return;
    }
    if let Some(video) = msg.video_message.as_option_mut() {
        video.width = Some(meta.width);
        video.height = Some(meta.height);
    } else if let Some(image) = msg.image_message.as_option_mut() {
        image.width = Some(meta.width);
        image.height = Some(meta.height);
    }
}

/// Posts a text, photo or video status. [kind] is "text", "image" or "video"; [font_type] is
/// the text status font code (see [status_font]).
/// Returns JSON: {"id": "<status id>", "recipients": <count>}.
#[allow(clippy::too_many_arguments)]
pub async fn post_status(
    runtime: &BridgeRuntime,
    kind: &str,
    text: &str,
    background_argb: u32,
    font_type: i32,
    file_path: &str,
    caption: &str,
    duration_sec: i32,
) -> Result<String, String> {
    let client = runtime
        .client_arc()
        .ok_or_else(|| "client not connected".to_string())?;
    let shared = runtime
        .shared_db_arc()
        .ok_or_else(|| "storage not ready".to_string())?;
    let action = client
        .status()
        .audience()
        .ok_or_else(|| ERR_AUDIENCE_UNKNOWN.to_string())?;
    let audience = audience_from_action(&action)?;
    let saved = list_saved_contacts(&shared).await;
    let (ids, privacy) = status_recipients(&audience, &saved)?;
    let recipients: Vec<Jid> = ids.iter().filter_map(|j| j.parse::<Jid>().ok()).collect();
    if recipients.is_empty() {
        return Err(ERR_NO_RECIPIENTS.to_string());
    }
    let options = StatusSendOptions::default().with_privacy(privacy);
    let status = client.status();
    let caption = Some(caption.trim()).filter(|c| !c.is_empty());

    let result = match kind {
        "text" => {
            let body = text.trim();
            if body.is_empty() {
                return Err("empty status".to_string());
            }
            status
                .send_text(
                    body,
                    background_argb,
                    status_font(font_type),
                    &recipients,
                    options,
                )
                .await
        }
        "image" | "video" => {
            let path = file_path.to_string();
            let data = tokio::task::spawn_blocking(move || std::fs::read(&path))
                .await
                .map_err(|e| format!("read task failed: {e}"))?
                .map_err(|e| format!("failed to read status file: {e}"))?;
            let media_type = if kind == "video" { MediaType::Video } else { MediaType::Image };
            let upload = client
                .upload(data, media_type, UploadOptions::default())
                .await
                .map_err(|e| format!("media upload failed: {e}"))?;
            let meta = take_outbound_media_meta(file_path);
            let caption = caption.map(str::to_string);
            let thumbnail = meta.as_ref().map(|m| m.jpeg_thumbnail.clone()).filter(|t| !t.is_empty());
            let mut message = if kind == "video" {
                let mut video = VideoOptions::default();
                video.caption = caption;
                video.jpeg_thumbnail = thumbnail;
                video.duration_seconds = u32::try_from(duration_sec).ok().filter(|s| *s > 0);
                video_message(upload, video)
            } else {
                let mut image = ImageOptions::default();
                image.caption = caption;
                image.jpeg_thumbnail = thumbnail;
                image_message(upload, image)
            };
            if let Some(meta) = &meta {
                set_size(&mut message, meta);
            }
            status.send_raw(message, &recipients, options).await
        }
        other => return Err(format!("unknown status kind: {other}")),
    }
    .map_err(|e| format!("status send failed: {e}"))?;

    Ok(json!({
        "id": result.message_id.to_string(),
        "recipients": recipients.len(),
    })
    .to_string())
}

#[cfg(test)]
mod tests {
    use super::*;
    use whatsapp_rust::waproto::protobuf::MessageField;

    fn meta(width: u32, height: u32) -> OutboundMediaMeta {
        OutboundMediaMeta {
            width,
            height,
            jpeg_thumbnail: Vec::new(),
            album_parent_id: String::new(),
            album_image_count: 0,
            album_video_count: 0,
        }
    }

    #[test]
    fn a_status_says_how_big_its_video_is() {
        let mut msg = wa::Message::default();
        msg.video_message = MessageField::some(wa::message::VideoMessage::default());
        set_size(&mut msg, &meta(720, 1280));
        let video = msg.video_message.as_option().unwrap();
        assert_eq!((video.width, video.height), (Some(720), Some(1280)));
    }

    #[test]
    fn an_unknown_size_is_left_out() {
        let mut msg = wa::Message::default();
        msg.image_message = MessageField::some(wa::message::ImageMessage::default());
        set_size(&mut msg, &meta(0, 1280));
        assert_eq!(msg.image_message.as_option().unwrap().height, None);
    }

    #[test]
    fn status_font_maps_codes_and_falls_back() {
        use wa::message::extended_text_message::FontType;
        assert_eq!(status_font(0), FontType::SYSTEM);
        assert_eq!(status_font(2), FontType::FB_SCRIPT);
        assert_eq!(status_font(10), FontType::COURIERPRIME_BOLD);
        assert_eq!(status_font(3), FontType::SYSTEM);
        assert_eq!(status_font(-1), FontType::SYSTEM);
    }

    fn saved() -> Vec<(String, String)> {
        vec![
            ("111@s.whatsapp.net".into(), "901@lid".into()),
            ("222@s.whatsapp.net".into(), String::new()),
            (String::new(), "903@lid".into()),
            ("not-a-person".into(), String::new()),
        ]
    }

    #[test]
    fn contacts_mode_uses_every_saved_person_once() {
        let (list, privacy) = status_recipients(&StatusAudience::Contacts, &saved()).unwrap();
        assert_eq!(list, vec!["111@s.whatsapp.net", "222@s.whatsapp.net", "903@lid"]);
        assert_eq!(privacy, StatusPrivacySetting::Contacts);
    }

    #[test]
    fn excluded_people_match_by_phone_or_lid() {
        let audience = StatusAudience::ContactsExcept(vec!["901@lid".into(), "222@s.whatsapp.net".into()]);
        let (list, privacy) = status_recipients(&audience, &saved()).unwrap();
        assert_eq!(list, vec!["903@lid"]);
        assert_eq!(privacy, StatusPrivacySetting::DenyList);
    }

    #[test]
    fn only_share_with_ignores_the_contact_list() {
        let audience = StatusAudience::OnlyShareWith(vec!["555@s.whatsapp.net".into(), "555@s.whatsapp.net".into()]);
        let (list, privacy) = status_recipients(&audience, &[]).unwrap();
        assert_eq!(list, vec!["555@s.whatsapp.net"]);
        assert_eq!(privacy, StatusPrivacySetting::AllowList);
    }

    #[test]
    fn nobody_to_send_to_is_an_error() {
        assert_eq!(
            status_recipients(&StatusAudience::Contacts, &[]).unwrap_err(),
            ERR_NO_RECIPIENTS
        );
    }

    #[test]
    fn close_friends_and_missing_mode_are_refused() {
        let mut action = wa::sync_action_value::StatusPrivacyAction::default();
        assert_eq!(audience_from_action(&action).unwrap_err(), ERR_AUDIENCE_UNSUPPORTED);
        action.mode = Some(Mode::CLOSE_FRIENDS.into());
        assert_eq!(audience_from_action(&action).unwrap_err(), ERR_AUDIENCE_UNSUPPORTED);
        action.mode = Some(Mode::CONTACTS.into());
        assert_eq!(audience_from_action(&action).unwrap(), StatusAudience::Contacts);
    }
}
