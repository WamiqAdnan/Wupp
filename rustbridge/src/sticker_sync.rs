//! Favorite stickers starred in the official app, synced to Wupp.
//!
//! WhatsApp sends a linked device the phone's favorite stickers twice over: once as a list in the
//! first history sync (`HistorySync.favoriteStickers`), then live as `favoriteSticker` app-state
//! changes when the user stars or unstars one on the phone. Both only carry download details, so
//! each favorite gets a media row under [synced_favorite_id] and the app fetches the picture when
//! the sticker panel is opened ([download_synced_favorite]). Nothing here talks to WhatsApp: the
//! data already arrived with the sync.

use serde_json::{json, Value};
use whatsapp_rust::download::DownloadLimits;
use whatsapp_rust::types::events::FavoriteStickerUpdate;
use whatsapp_rust::waproto::whatsapp as wa;

use crate::meta_db::{
    find_existing_media_file, get_media_meta, save_media_bytes, upsert_media_meta, MediaMetaRow,
};
use crate::runtime::BridgeRuntime;

/// Prefix of the download id of a sticker favorited on the phone. The rest is the sticker
/// file's SHA-256 in hex, the same key the app uses for stickers it has.
pub const SYNCED_FAVORITE_PREFIX: &str = "favsync_";

pub fn synced_favorite_id(sha_hex: &str) -> String {
    format!("{SYNCED_FAVORITE_PREFIX}{sha_hex}")
}

fn is_synced_favorite_id(id: &str) -> bool {
    id.len() == SYNCED_FAVORITE_PREFIX.len() + 64
        && id.starts_with(SYNCED_FAVORITE_PREFIX)
        && id[SYNCED_FAVORITE_PREFIX.len()..].bytes().all(|b| b.is_ascii_hexdigit())
}

fn to_hex(bytes: &[u8]) -> String {
    bytes.iter().map(|b| format!("{b:02x}")).collect()
}

/// WA Web's sticker `filehash`: the base64 SHA-256 of the sticker file, as hex.
fn filehash_to_hex(filehash: &str) -> Option<String> {
    use base64::{engine::general_purpose::STANDARD, Engine as _};
    let bytes = STANDARD.decode(filehash.trim()).ok()?;
    (bytes.len() == 32).then(|| to_hex(&bytes))
}

/// Download details of one favorite, as they arrive in either form.
struct SyncedSticker<'a> {
    sha256: Option<&'a [u8]>,
    direct_path: Option<&'a str>,
    url: Option<&'a str>,
    media_key: Option<&'a [u8]>,
    file_enc_sha256: Option<&'a [u8]>,
    mimetype: Option<&'a str>,
    file_length: Option<u64>,
    is_lottie: bool,
}

/// The media row for a favorite, or None when it can't be downloaded: no file hash, no key or
/// path, or an animated Lottie sticker Wupp can't show.
fn synced_favorite_row(s: &SyncedSticker<'_>, own_jid: &str) -> Option<MediaMetaRow> {
    if s.is_lottie {
        return None;
    }
    let sha = s.sha256.filter(|h| h.len() == 32)?;
    let key = s.media_key.filter(|k| k.len() == 32)?;
    let direct_path = s
        .direct_path
        .filter(|p| p.starts_with('/'))
        .map(str::to_string)
        .or_else(|| {
            s.url
                .and_then(|u| u.split_once("whatsapp.net").map(|(_, p)| p))
                .filter(|p| p.starts_with('/'))
                .map(str::to_string)
        })?;
    Some(MediaMetaRow {
        message_id: synced_favorite_id(&to_hex(sha)),
        chat_jid: String::new(),
        sender_jid: own_jid.to_string(),
        msg_type: "STICKER".into(),
        direct_path,
        media_key: key.to_vec(),
        file_enc_sha256: s.file_enc_sha256.map(<[u8]>::to_vec).unwrap_or_default(),
        file_sha256: sha.to_vec(),
        file_length: s.file_length.unwrap_or(0) as i64,
        mime_type: s
            .mimetype
            .filter(|m| m.starts_with("image/"))
            .unwrap_or("image/webp")
            .to_string(),
        file_name: String::new(),
        is_from_me: 1,
    })
}

fn item_json(row: &MediaMetaRow, is_favorite: bool, timestamp_ms: i64) -> Value {
    json!({
        "id": row.message_id,
        "sha256": to_hex(&row.file_sha256),
        "isFavorite": is_favorite,
        "timestamp": timestamp_ms,
    })
}

fn removed_json(sha_hex: &str, timestamp_ms: i64) -> Value {
    json!({
        "id": synced_favorite_id(sha_hex),
        "sha256": sha_hex,
        "isFavorite": false,
        "timestamp": timestamp_ms,
    })
}

/// The phone's favorites list from the first history sync.
pub async fn remember_history_favorites(runtime: &BridgeRuntime, stickers: &[wa::StickerMetadata]) {
    if stickers.is_empty() {
        return;
    }
    let Some(shared) = runtime.shared_db_arc() else { return };
    let own = crate::client::get_own_jid(runtime);
    let mut items = Vec::new();
    for st in stickers {
        let synced = SyncedSticker {
            sha256: st.file_sha256.as_deref(),
            direct_path: st.direct_path.as_deref(),
            url: st.url.as_deref(),
            media_key: st.media_key.as_deref(),
            file_enc_sha256: st.file_enc_sha256.as_deref(),
            mimetype: st.mimetype.as_deref(),
            file_length: st.file_length,
            is_lottie: st.is_lottie.unwrap_or(false),
        };
        let Some(row) = synced_favorite_row(&synced, &own) else { continue };
        let ts = st.last_sticker_sent_ts.unwrap_or(0);
        items.push(item_json(&row, true, ts));
        let _ = upsert_media_meta(&shared, row).await;
    }
    if !items.is_empty() {
        runtime.emit_json_async("FAVORITE_STICKERS", json!({ "items": items })).await;
    }
}

/// A sticker starred or unstarred on the phone.
pub async fn handle_favorite_update(runtime: &BridgeRuntime, update: &FavoriteStickerUpdate) {
    let Some(sha_hex) = filehash_to_hex(&update.filehash) else { return };
    let ts = update.timestamp.as_millis();
    let act = &update.action;
    if !act.is_favorite.unwrap_or(false) {
        runtime.emit_json_async("FAVORITE_STICKERS", json!({ "items": [removed_json(&sha_hex, ts)] })).await;
        return;
    }
    let sha_bytes: Vec<u8> = (0..32)
        .filter_map(|i| u8::from_str_radix(&sha_hex[i * 2..i * 2 + 2], 16).ok())
        .collect();
    let synced = SyncedSticker {
        sha256: Some(&sha_bytes),
        direct_path: act.direct_path.as_deref(),
        url: act.url.as_deref(),
        media_key: act.media_key.as_deref(),
        file_enc_sha256: act.file_enc_sha256.as_deref(),
        mimetype: act.mimetype.as_deref(),
        file_length: act.file_length,
        is_lottie: act.is_lottie.unwrap_or(false),
    };
    let Some(row) = synced_favorite_row(&synced, &crate::client::get_own_jid(runtime)) else { return };
    let item = item_json(&row, true, ts);
    if let Some(shared) = runtime.shared_db_arc() {
        let _ = upsert_media_meta(&shared, row).await;
    }
    runtime.emit_json_async("FAVORITE_STICKERS", json!({ "items": [item] })).await;
}

/// The picture of a favorite synced from the phone, downloaded once and kept. Returns its path.
pub async fn download_synced_favorite(runtime: &BridgeRuntime, id: &str) -> Result<String, String> {
    if !is_synced_favorite_id(id) {
        return Err("not a synced favorite sticker".to_string());
    }
    let shared = runtime
        .shared_db_arc()
        .ok_or_else(|| "storage not initialized".to_string())?;
    let row = get_media_meta(&shared, id)
        .await
        .ok_or_else(|| "unknown favorite sticker".to_string())?;
    let files_dir = runtime.files_dir_string();
    if let Some(path) = find_existing_media_file(&files_dir, id, &row.msg_type, &row.mime_type, "") {
        return Ok(path);
    }
    let client = runtime
        .client_arc()
        .ok_or_else(|| "client not connected".to_string())?;
    let bytes = client
        .download(&row, DownloadLimits::default())
        .await
        .map_err(|e| format!("favorite sticker download failed: {e}"))?;
    save_media_bytes(&files_dir, id, &row.msg_type, &row.mime_type, "", &bytes)
}

#[cfg(test)]
mod tests {
    use super::*;

    fn sticker<'a>(sha: &'a [u8], key: &'a [u8]) -> SyncedSticker<'a> {
        SyncedSticker {
            sha256: Some(sha),
            direct_path: Some("/v/t62.15575-24/fav.enc?oe=7FFFFFFF"),
            url: None,
            media_key: Some(key),
            file_enc_sha256: Some(&[3; 32]),
            mimetype: Some("image/webp"),
            file_length: Some(2048),
            is_lottie: false,
        }
    }

    #[test]
    fn filehash_is_read_as_hex() {
        // base64 of 32 bytes of 0xAB
        let b64 = "q6urq6urq6urq6urq6urq6urq6urq6urq6urq6urq6s=";
        assert_eq!(filehash_to_hex(b64).unwrap(), "ab".repeat(32));
        assert!(filehash_to_hex("bm90IGEgaGFzaA==").is_none());
        assert!(filehash_to_hex("%%%").is_none());
    }

    #[test]
    fn a_favorite_gets_a_download_row_under_its_hash() {
        let row = synced_favorite_row(&sticker(&[0xAB; 32], &[1; 32]), "me@s.whatsapp.net").unwrap();
        assert_eq!(row.message_id, format!("favsync_{}", "ab".repeat(32)));
        assert!(is_synced_favorite_id(&row.message_id));
        assert_eq!(row.msg_type, "STICKER");
        assert_eq!(row.file_sha256, vec![0xAB; 32]);
        assert_eq!(row.mime_type, "image/webp");
        assert_eq!(row.direct_path, "/v/t62.15575-24/fav.enc?oe=7FFFFFFF");
    }

    #[test]
    fn a_favorite_without_key_hash_or_path_is_skipped() {
        assert!(synced_favorite_row(&sticker(&[1; 32], &[1; 5]), "me").is_none());
        assert!(synced_favorite_row(&sticker(&[1; 8], &[1; 32]), "me").is_none());
        let mut no_path = sticker(&[1; 32], &[1; 32]);
        no_path.direct_path = None;
        assert!(synced_favorite_row(&no_path, "me").is_none());
        no_path.url = Some("https://mmg.whatsapp.net/v/t62/x.enc");
        assert_eq!(synced_favorite_row(&no_path, "me").unwrap().direct_path, "/v/t62/x.enc");
        let mut lottie = sticker(&[1; 32], &[1; 32]);
        lottie.is_lottie = true;
        assert!(synced_favorite_row(&lottie, "me").is_none());
    }

    #[test]
    fn only_well_formed_ids_can_be_downloaded() {
        assert!(!is_synced_favorite_id("favsync_abc"));
        assert!(!is_synced_favorite_id(&format!("favsync_{}", "zz".repeat(32))));
        assert!(!is_synced_favorite_id(&format!("other_{}", "ab".repeat(32))));
    }
}
