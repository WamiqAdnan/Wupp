use std::fs;
use std::path::{Path, PathBuf};

use diesel::prelude::*;
use diesel::sql_types::{BigInt, Binary, Integer, Text};
use whatsapp_rust::wacore::download::{Downloadable, MediaType};
use whatsapp_rust::wacore::store::error::StoreError;
use whatsapp_rust::wacore::store::traits::DeviceStore;
use whatsapp_rust_sqlite_storage::SharedSqlite;

use crate::jid_helpers::{media_subdir_and_ext, safe_file_component};
use crate::runtime::now_secs;

#[derive(QueryableByName, Clone)]
pub struct MediaMetaRow {
    #[diesel(sql_type = Text)]
    pub message_id: String,
    #[diesel(sql_type = Text)]
    pub chat_jid: String,
    #[diesel(sql_type = Text)]
    pub sender_jid: String,
    #[diesel(sql_type = Text)]
    pub msg_type: String,
    #[diesel(sql_type = Text)]
    pub direct_path: String,
    #[diesel(sql_type = Binary)]
    pub media_key: Vec<u8>,
    #[diesel(sql_type = Binary)]
    pub file_enc_sha256: Vec<u8>,
    #[diesel(sql_type = Binary)]
    pub file_sha256: Vec<u8>,
    #[diesel(sql_type = BigInt)]
    pub file_length: i64,
    #[diesel(sql_type = Text)]
    pub mime_type: String,
    #[diesel(sql_type = Text)]
    pub file_name: String,
    #[diesel(sql_type = Integer)]
    pub is_from_me: i32,
}

#[derive(QueryableByName, Clone)]
pub struct ContactMetaRow {
    #[diesel(sql_type = Text)]
    pub jid: String,
    #[diesel(sql_type = Text)]
    pub lid: String,
    #[diesel(sql_type = Text)]
    pub full_name: String,
    #[diesel(sql_type = Text)]
    pub push_name: String,
    #[diesel(sql_type = Text)]
    pub business_name: String,
}

#[derive(QueryableByName, Clone)]
pub struct AvatarMissRow {
    #[diesel(sql_type = Text)]
    pub status: String,
    #[diesel(sql_type = BigInt)]
    pub checked_at: i64,
}

#[derive(QueryableByName)]
struct MetaFlagRow {
    #[diesel(sql_type = Text)]
    value: String,
}

impl MediaMetaRow {
    pub fn media_type(&self) -> MediaType {
        match self.msg_type.to_ascii_lowercase().as_str() {
            "image" => MediaType::Image,
            "video" => MediaType::Video,
            "gif" => MediaType::Gif,
            "ptv" => MediaType::Video,
            "audio" => MediaType::Audio,
            "ptt" => MediaType::Ptt,
            "sticker" => MediaType::Sticker,
            "document" => MediaType::Document,
            _ => MediaType::Document,
        }
    }
}

impl Downloadable for MediaMetaRow {
    fn direct_path(&self) -> Option<&str> {
        (!self.direct_path.is_empty()).then_some(self.direct_path.as_str())
    }

    fn media_key(&self) -> Option<&[u8]> {
        (self.media_key.len() == 32).then_some(self.media_key.as_slice())
    }

    fn file_enc_sha256(&self) -> Option<&[u8]> {
        (self.file_enc_sha256.len() == 32).then_some(self.file_enc_sha256.as_slice())
    }

    fn file_sha256(&self) -> Option<&[u8]> {
        (self.file_sha256.len() == 32).then_some(self.file_sha256.as_slice())
    }

    fn file_length(&self) -> Option<u64> {
        (self.file_length > 0).then_some(self.file_length as u64)
    }

    fn app_info(&self) -> MediaType {
        self.media_type()
    }
}

/// Ensures local storage directories and bridge metadata tables exist inside `SharedSqlite`.
pub async fn init_storage(files_dir: &str, shared: &SharedSqlite) -> Result<(), String> {
    let root = Path::new(files_dir);
    for sub in [
        "media/images",
        "media/videos",
        "media/audio",
        "media/stickers",
        "media/documents",
        "media/avatars",
        "media/files",
        "vault/images",
        "vault/videos",
        "vault/audio",
        "vault/stickers",
        "vault/documents",
    ] {
        fs::create_dir_all(root.join(sub))
            .map_err(|e| format!("failed to create {sub} dir: {e}"))?;
    }

    shared
        .run(|conn| {
            diesel::sql_query(
                "CREATE TABLE IF NOT EXISTS wa_media_meta (
                    message_id TEXT PRIMARY KEY,
                    chat_jid TEXT NOT NULL,
                    sender_jid TEXT NOT NULL,
                    msg_type TEXT NOT NULL,
                    direct_path TEXT NOT NULL,
                    media_key BLOB NOT NULL,
                    file_enc_sha256 BLOB NOT NULL,
                    file_sha256 BLOB NOT NULL,
                    file_length INTEGER NOT NULL,
                    mime_type TEXT NOT NULL,
                    file_name TEXT NOT NULL,
                    is_from_me INTEGER NOT NULL DEFAULT 0,
                    updated_at INTEGER NOT NULL
                )",
            )
            .execute(conn)
            .map_err(|e| StoreError::Database(Box::new(e)))?;

            // Part A6.4: finds this phone's own server copy of a file by its contents.
            diesel::sql_query(
                "CREATE INDEX IF NOT EXISTS wa_media_meta_file_sha256 ON wa_media_meta (file_sha256)",
            )
            .execute(conn)
            .map_err(|e| StoreError::Database(Box::new(e)))?;

            diesel::sql_query(
                "CREATE TABLE IF NOT EXISTS wa_contacts (
                    jid TEXT PRIMARY KEY,
                    lid TEXT NOT NULL DEFAULT '',
                    full_name TEXT NOT NULL DEFAULT '',
                    push_name TEXT NOT NULL DEFAULT '',
                    business_name TEXT NOT NULL DEFAULT '',
                    updated_at INTEGER NOT NULL
                )",
            )
            .execute(conn)
            .map_err(|e| StoreError::Database(Box::new(e)))?;

            diesel::sql_query(
                "CREATE TABLE IF NOT EXISTS wa_avatar_miss (
                    jid TEXT PRIMARY KEY,
                    status TEXT NOT NULL,
                    checked_at INTEGER NOT NULL
                )",
            )
            .execute(conn)
            .map_err(|e| StoreError::Database(Box::new(e)))?;

            diesel::sql_query(
                "CREATE TABLE IF NOT EXISTS wa_meta_flags (
                    key TEXT PRIMARY KEY,
                    value TEXT NOT NULL
                )",
            )
            .execute(conn)
            .map_err(|e| StoreError::Database(Box::new(e)))?;

            crate::polls::create_tables(conn)?;
            crate::scheduled::create_tables(conn)?;
            crate::event_journal::create_tables(conn)?;

            // Clear stale miss entries once per upgrade so newly fixed avatar lookups run immediately
            // without wiping the miss cache on every subsequent startup.
            let migrated = diesel::sql_query(
                "SELECT value FROM wa_meta_flags WHERE key = 'avatar_miss_cleared_v3' LIMIT 1",
            )
            .get_result::<MetaFlagRow>(conn)
            .optional()
            .map_err(|e| StoreError::Database(Box::new(e)))?;
            if migrated.as_ref().map(|r| r.value.as_str()) != Some("1") {
                let _ = diesel::sql_query("DELETE FROM wa_avatar_miss").execute(conn);
                let _ = diesel::sql_query(
                    "INSERT OR REPLACE INTO wa_meta_flags (key, value) VALUES ('avatar_miss_cleared_v3', '1')",
                )
                .execute(conn);
            }

            Ok(())
        })
        .await
        .map_err(|e| format!("failed to initialize bridge metadata tables: {e}"))?;

    let legacy_db = Path::new(files_dir).join("wa_protocol.db");
    if legacy_db.exists() {
        let escaped = legacy_db.to_string_lossy().replace('\'', "''");
        let _ = shared
            .run(move |conn| {
                let attach_sql = format!("ATTACH DATABASE '{escaped}' AS legacy_go");
                if diesel::sql_query(&attach_sql).execute(conn).is_ok() {
                    let _ = diesel::sql_query(
                        "INSERT OR IGNORE INTO wa_media_meta (
                            message_id, chat_jid, sender_jid, msg_type, direct_path,
                            media_key, file_enc_sha256, file_sha256, file_length,
                            mime_type, file_name, is_from_me, updated_at
                        )
                        SELECT message_id,
                               COALESCE(chat_jid, ''),
                               COALESCE(sender_jid, ''),
                               COALESCE(media_type, 'IMAGE'),
                               COALESCE(direct_path, ''),
                               COALESCE(media_key, X''),
                               COALESCE(file_enc_sha256, X''),
                               COALESCE(file_sha256, X''),
                               COALESCE(file_length, 0),
                               COALESCE(mime_type, ''),
                               '',
                               COALESCE(is_from_me, 0),
                               strftime('%s', 'now')
                        FROM legacy_go.wa_media_meta
                        WHERE message_id IS NOT NULL AND message_id != ''",
                    )
                    .execute(conn);
                    let _ = diesel::sql_query("DETACH DATABASE legacy_go").execute(conn);
                }
                Ok(())
            })
            .await;
    }

    Ok(())
}

pub async fn upsert_media_meta(shared: &SharedSqlite, row: MediaMetaRow) -> Result<(), String> {
    let ts = now_secs();
    shared
        .run(move |conn| {
            diesel::sql_query(
                "INSERT INTO wa_media_meta (
                    message_id, chat_jid, sender_jid, msg_type, direct_path,
                    media_key, file_enc_sha256, file_sha256, file_length,
                    mime_type, file_name, is_from_me, updated_at
                ) VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7, ?8, ?9, ?10, ?11, ?12, ?13)
                ON CONFLICT(message_id) DO UPDATE SET
                    chat_jid = CASE WHEN excluded.chat_jid != '' THEN excluded.chat_jid ELSE wa_media_meta.chat_jid END,
                    sender_jid = CASE WHEN excluded.sender_jid != '' THEN excluded.sender_jid ELSE wa_media_meta.sender_jid END,
                    msg_type = excluded.msg_type,
                    direct_path = CASE WHEN excluded.direct_path != '' THEN excluded.direct_path ELSE wa_media_meta.direct_path END,
                    media_key = CASE WHEN length(excluded.media_key) > 0 THEN excluded.media_key ELSE wa_media_meta.media_key END,
                    file_enc_sha256 = CASE WHEN length(excluded.file_enc_sha256) > 0 THEN excluded.file_enc_sha256 ELSE wa_media_meta.file_enc_sha256 END,
                    file_sha256 = CASE WHEN length(excluded.file_sha256) > 0 THEN excluded.file_sha256 ELSE wa_media_meta.file_sha256 END,
                    file_length = CASE WHEN excluded.file_length > 0 THEN excluded.file_length ELSE wa_media_meta.file_length END,
                    mime_type = CASE WHEN excluded.mime_type != '' THEN excluded.mime_type ELSE wa_media_meta.mime_type END,
                    file_name = CASE WHEN excluded.file_name != '' THEN excluded.file_name ELSE wa_media_meta.file_name END,
                    is_from_me = excluded.is_from_me,
                    updated_at = excluded.updated_at",
            )
            .bind::<Text, _>(&row.message_id)
            .bind::<Text, _>(&row.chat_jid)
            .bind::<Text, _>(&row.sender_jid)
            .bind::<Text, _>(&row.msg_type)
            .bind::<Text, _>(&row.direct_path)
            .bind::<Binary, _>(&row.media_key)
            .bind::<Binary, _>(&row.file_enc_sha256)
            .bind::<Binary, _>(&row.file_sha256)
            .bind::<BigInt, _>(row.file_length)
            .bind::<Text, _>(&row.mime_type)
            .bind::<Text, _>(&row.file_name)
            .bind::<Integer, _>(row.is_from_me)
            .bind::<BigInt, _>(ts)
            .execute(conn)
            .map_err(|e| StoreError::Database(Box::new(e)))?;
            Ok(())
        })
        .await
        .map_err(|e| e.to_string())
}

pub async fn get_media_meta(shared: &SharedSqlite, message_id: &str) -> Option<MediaMetaRow> {
    let id = message_id.to_string();
    shared
        .read(move |conn| {
            diesel::sql_query(
                "SELECT message_id, chat_jid, sender_jid, msg_type, direct_path,
                        media_key, file_enc_sha256, file_sha256, file_length,
                        mime_type, file_name, is_from_me
                 FROM wa_media_meta WHERE message_id = ?1 LIMIT 1",
            )
            .bind::<Text, _>(id)
            .get_result::<MediaMetaRow>(conn)
            .optional()
            .map_err(|e| StoreError::Database(Box::new(e)))
        })
        .await
        .ok()
        .flatten()
}

/// Part A6.4: copies of a file with these exact contents that this account sent itself (from this
/// phone or the main phone), newest first. Only its own: another person's message could claim any
/// hash, and reusing it would send their file in place of ours.
pub async fn own_media_meta_by_sha256(shared: &SharedSqlite, file_sha256: &[u8]) -> Vec<MediaMetaRow> {
    if file_sha256.len() != 32 {
        return Vec::new();
    }
    let sha = file_sha256.to_vec();
    shared
        .read(move |conn| {
            diesel::sql_query(
                "SELECT message_id, chat_jid, sender_jid, msg_type, direct_path,
                        media_key, file_enc_sha256, file_sha256, file_length,
                        mime_type, file_name, is_from_me
                 FROM wa_media_meta WHERE file_sha256 = ?1 AND is_from_me = 1
                 ORDER BY updated_at DESC LIMIT 8",
            )
            .bind::<Binary, _>(sha)
            .load::<MediaMetaRow>(conn)
            .map_err(|e| StoreError::Database(Box::new(e)))
        })
        .await
        .unwrap_or_default()
}

pub async fn has_media_meta(shared: &SharedSqlite, message_id: &str) -> bool {
    get_media_meta(shared, message_id).await.is_some()
}

pub async fn upsert_contact_meta(
    shared: &SharedSqlite,
    jid: &str,
    lid: &str,
    full_name: &str,
    push_name: &str,
    business_name: &str,
) -> Result<(), String> {
    if jid.is_empty() {
        return Ok(());
    }
    let jid_s = jid.to_string();
    let lid_s = lid.to_string();
    let full_s = full_name.to_string();
    let push_s = push_name.to_string();
    let biz_s = business_name.to_string();
    let ts = now_secs();
    shared
        .run(move |conn| {
            diesel::sql_query(
                "INSERT INTO wa_contacts (jid, lid, full_name, push_name, business_name, updated_at)
                 VALUES (?1, ?2, ?3, ?4, ?5, ?6)
                 ON CONFLICT(jid) DO UPDATE SET
                    lid = CASE WHEN excluded.lid != '' THEN excluded.lid ELSE wa_contacts.lid END,
                    full_name = CASE WHEN excluded.full_name != '' THEN excluded.full_name ELSE wa_contacts.full_name END,
                    push_name = CASE WHEN excluded.push_name != '' THEN excluded.push_name ELSE wa_contacts.push_name END,
                    business_name = CASE WHEN excluded.business_name != '' THEN excluded.business_name ELSE wa_contacts.business_name END,
                    updated_at = excluded.updated_at",
            )
            .bind::<Text, _>(jid_s)
            .bind::<Text, _>(lid_s)
            .bind::<Text, _>(full_s)
            .bind::<Text, _>(push_s)
            .bind::<Text, _>(biz_s)
            .bind::<BigInt, _>(ts)
            .execute(conn)
            .map_err(|e| StoreError::Database(Box::new(e)))?;
            Ok(())
        })
        .await
        .map_err(|e| e.to_string())
}

pub async fn get_contact_meta(shared: &SharedSqlite, jid_or_lid: &str) -> Option<ContactMetaRow> {
    let key = jid_or_lid.to_string();
    shared
        .read(move |conn| {
            diesel::sql_query(
                "SELECT jid, lid, full_name, push_name, business_name
                 FROM wa_contacts WHERE jid = ?1 OR lid = ?1
                 ORDER BY (full_name != '' OR push_name != '' OR business_name != '') DESC,
                          updated_at DESC
                 LIMIT 1",
            )
            .bind::<Text, _>(key)
            .get_result::<ContactMetaRow>(conn)
            .optional()
            .map_err(|e| StoreError::Database(Box::new(e)))
        })
        .await
        .ok()
        .flatten()
}

/// Contacts saved in the phone's address book (WhatsApp sends their names through app
/// state), as (jid, lid) pairs. Either side may be empty. Used as the status audience (#496).
pub async fn list_saved_contacts(shared: &SharedSqlite) -> Vec<(String, String)> {
    shared
        .read(move |conn| {
            diesel::sql_query(
                "SELECT jid, lid, full_name, push_name, business_name
                 FROM wa_contacts
                 WHERE full_name != ''",
            )
            .get_results::<ContactMetaRow>(conn)
            .map_err(|e| StoreError::Database(Box::new(e)))
        })
        .await
        .unwrap_or_default()
        .into_iter()
        .map(|row| (row.jid, row.lid))
        .collect()
}

pub async fn list_contact_lid_pn_pairs(shared: &SharedSqlite) -> Vec<(String, String)> {
    shared
        .read(move |conn| {
            diesel::sql_query(
                "SELECT jid, lid, full_name, push_name, business_name
                 FROM wa_contacts
                 WHERE jid LIKE '%@s.whatsapp.net' AND lid LIKE '%@lid'",
            )
            .get_results::<ContactMetaRow>(conn)
            .map_err(|e| StoreError::Database(Box::new(e)))
        })
        .await
        .unwrap_or_default()
        .into_iter()
        .map(|row| (row.jid, row.lid))
        .collect()
}

pub async fn should_skip_avatar_fetch(shared: &SharedSqlite, jid: &str) -> bool {
    let jid_s = jid.to_string();
    let row = shared
        .read(move |conn| {
            diesel::sql_query("SELECT status, checked_at FROM wa_avatar_miss WHERE jid = ?1 LIMIT 1")
                .bind::<Text, _>(jid_s)
                .get_result::<AvatarMissRow>(conn)
                .optional()
                .map_err(|e| StoreError::Database(Box::new(e)))
        })
        .await
        .ok()
        .flatten();

    let Some(miss) = row else {
        return false;
    };
    let age = now_secs().saturating_sub(miss.checked_at);
    match miss.status.as_str() {
        "none" => age < 24 * 3600,
        "hidden" => age < 12 * 3600,
        _ => age < 900,
    }
}

pub async fn mark_avatar_miss(shared: &SharedSqlite, jid: &str, status: &str) {
    let jid_s = jid.to_string();
    let status_s = status.to_string();
    let ts = now_secs();
    let _ = shared
        .run(move |conn| {
            diesel::sql_query(
                "INSERT INTO wa_avatar_miss (jid, status, checked_at) VALUES (?1, ?2, ?3)
                 ON CONFLICT(jid) DO UPDATE SET status = excluded.status, checked_at = excluded.checked_at",
            )
            .bind::<Text, _>(jid_s)
            .bind::<Text, _>(status_s)
            .bind::<BigInt, _>(ts)
            .execute(conn)
            .map_err(|e| StoreError::Database(Box::new(e)))?;
            Ok(())
        })
        .await;
}

pub async fn clear_avatar_miss(shared: &SharedSqlite, jid: &str) {
    let jid_s = jid.to_string();
    let _ = shared
        .run(move |conn| {
            diesel::sql_query("DELETE FROM wa_avatar_miss WHERE jid = ?1")
                .bind::<Text, _>(jid_s)
                .execute(conn)
                .map_err(|e| StoreError::Database(Box::new(e)))?;
            Ok(())
        })
        .await;
}

pub async fn should_sync_newsletter(shared: &SharedSqlite, jid: &str, min_interval_secs: i64) -> bool {
    let key = format!("nl_sync:{jid}");
    let row = shared
        .read(move |conn| {
            diesel::sql_query("SELECT value FROM wa_meta_flags WHERE key = ?1 LIMIT 1")
                .bind::<Text, _>(key)
                .get_result::<MetaFlagRow>(conn)
                .optional()
                .map_err(|e| StoreError::Database(Box::new(e)))
        })
        .await
        .ok()
        .flatten();
    let Some(flag) = row else {
        return true;
    };
    let Ok(last_ts) = flag.value.trim().parse::<i64>() else {
        return true;
    };
    now_secs().saturating_sub(last_ts) >= min_interval_secs
}

pub async fn mark_newsletter_synced(shared: &SharedSqlite, jid: &str) {
    let key = format!("nl_sync:{jid}");
    let val = now_secs().to_string();
    let _ = shared
        .run(move |conn| {
            diesel::sql_query(
                "INSERT INTO wa_meta_flags (key, value) VALUES (?1, ?2)
                 ON CONFLICT(key) DO UPDATE SET value = excluded.value",
            )
            .bind::<Text, _>(key)
            .bind::<Text, _>(val)
            .execute(conn)
            .map_err(|e| StoreError::Database(Box::new(e)))?;
            Ok(())
        })
        .await;
}

/// Checks both `media/` and legacy `vault/` subdirectories for an already downloaded file.
pub fn find_existing_media_file(
    files_dir: &str,
    message_id: &str,
    msg_type: &str,
    mime_type: &str,
    file_name: &str,
) -> Option<String> {
    if files_dir.is_empty() || message_id.is_empty() {
        return None;
    }
    let root = Path::new(files_dir);
    let safe_id = safe_file_component(message_id);
    let (subdir, default_ext) = media_subdir_and_ext(msg_type, mime_type);
    let doc_ext = if msg_type.eq_ignore_ascii_case("document") && !file_name.trim().is_empty() {
        Path::new(file_name)
            .file_name()
            .and_then(|s| Path::new(s).extension())
            .and_then(|e| e.to_str())
            .map(|e| format!(".{}", safe_file_component(e)))
    } else {
        None
    };

    for base in ["media", "vault"] {
        let dir = root.join(base).join(subdir);
        if let Some(ref ext) = doc_ext {
            let candidate = dir.join(format!("{safe_id}{ext}"));
            if candidate.exists() && fs::metadata(&candidate).map(|m| m.len() > 0).unwrap_or(false) {
                return Some(candidate.to_string_lossy().into_owned());
            }
        }
        let candidate = dir.join(format!("{safe_id}{default_ext}"));
        if candidate.exists() && fs::metadata(&candidate).map(|m| m.len() > 0).unwrap_or(false) {
            return Some(candidate.to_string_lossy().into_owned());
        }
    }
    None
}

/// Computes and ensures the destination media path inside `files_dir`, writing atomically.
pub fn save_media_bytes(
    files_dir: &str,
    message_id: &str,
    msg_type: &str,
    mime_type: &str,
    file_name: &str,
    bytes: &[u8],
) -> Result<String, String> {
    let (subdir, default_ext) = media_subdir_and_ext(msg_type, mime_type);
    let dir = Path::new(files_dir).join("media").join(subdir);
    fs::create_dir_all(&dir).map_err(|e| format!("mkdir failed: {e}"))?;

    let target = if msg_type.eq_ignore_ascii_case("document") && !file_name.trim().is_empty() {
        let base = Path::new(file_name)
            .file_name()
            .and_then(|s| s.to_str())
            .unwrap_or("file");
        let ext = Path::new(base)
            .extension()
            .and_then(|e| e.to_str())
            .map(|e| format!(".{}", safe_file_component(e)))
            .unwrap_or_else(|| default_ext.to_string());
        dir.join(format!("{}{}", safe_file_component(message_id), ext))
    } else {
        dir.join(format!("{}{}", safe_file_component(message_id), default_ext))
    };

    write_atomic(&target, bytes)?;
    Ok(target.to_string_lossy().into_owned())
}

pub fn avatar_file_path(files_dir: &str, jid: &str) -> PathBuf {
    let hash = format!("{:x}", md5_like_or_safe(jid));
    Path::new(files_dir)
        .join("media")
        .join("avatars")
        .join(format!("{hash}_{}.jpg", safe_file_component(jid)))
}

fn md5_like_or_safe(input: &str) -> u64 {
    // Stable FNV-1a 64-bit hash keeps avatar filenames compact across restarts.
    let mut hash: u64 = 0xcbf29ce484222325;
    for b in input.as_bytes() {
        hash ^= u64::from(*b);
        hash = hash.wrapping_mul(0x100000001b3);
    }
    hash
}

pub fn write_atomic(target: &Path, bytes: &[u8]) -> Result<(), String> {
    if let Some(parent) = target.parent() {
        fs::create_dir_all(parent).map_err(|e| format!("mkdir failed: {e}"))?;
    }
    let tmp = target.with_extension("tmp");
    fs::write(&tmp, bytes).map_err(|e| format!("write temp file failed: {e}"))?;
    fs::rename(&tmp, target).map_err(|e| format!("rename media file failed: {e}"))?;
    Ok(())
}

/// Clears cached `app_version_last_fetched_ms` in the `device` table so Standard Web mode
/// immediately fetches a fresh WhatsApp Web version from `web.whatsapp.com/sw.js`.
///
/// - When `force == false` (startup guard): heals rows poisoned with a non-Web version
///   (e.g., Android `2.26.47` stamped during View Once mode with `app_version_secondary < 3000`).
/// - When `force == true` (after `405 ClientOutdated`): invalidates the 24-hour cache so the
///   next reconnect fetches the latest Web revision right away.
pub async fn reset_stale_web_version_cache(
    shared: &SharedSqlite,
    force: bool,
) -> Result<bool, String> {
    let sql = if force {
        "UPDATE device SET app_version_last_fetched_ms = 0 WHERE app_version_last_fetched_ms != 0"
    } else {
        "UPDATE device SET app_version_primary = 2, app_version_secondary = 3000, app_version_tertiary = 0, app_version_last_fetched_ms = 0 WHERE app_version_secondary < 3000"
    };
    let affected = shared
        .run(move |conn| {
            diesel::sql_query(sql)
                .execute(conn)
                .map_err(|e| StoreError::Database(Box::new(e)))
        })
        .await
        .map_err(|e| format!("failed to reset stale web version cache: {e}"))?;
    Ok(affected > 0)
}

/// Skips a download the engine does once for accounts linked before it kept link preview settings:
/// their whole "regular" settings list again. Wupp makes its own previews and has no use for it.
/// That list also holds the call history, so calls you deleted from a chat would come back.
pub async fn skip_link_preview_backfill(store: &impl DeviceStore) -> Result<(), StoreError> {
    if !store.exists().await? {
        return Ok(());
    }
    let mut settings = store.load_link_preview_settings().await?.unwrap_or_default();
    if settings.mark_link_preview_bootstrapped() {
        store.save_link_preview_settings(&settings).await?;
    }
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::{reset_stale_web_version_cache, skip_link_preview_backfill};
    use diesel::prelude::*;
    use diesel::sql_types::{BigInt, Integer};
    use whatsapp_rust::store::{SqliteDatabase, SqliteDatabaseConfig};
    use whatsapp_rust::wacore::store::error::StoreError;

    #[derive(QueryableByName)]
    struct DeviceVersionRow {
        #[diesel(sql_type = Integer)]
        app_version_primary: i32,
        #[diesel(sql_type = Integer)]
        app_version_secondary: i32,
        #[diesel(sql_type = Integer)]
        app_version_tertiary: i32,
        #[diesel(sql_type = BigInt)]
        app_version_last_fetched_ms: i64,
    }

    #[tokio::test]
    async fn reset_stale_web_version_cache_heals_android_version_and_preserves_valid_web() {
        let dir = std::env::temp_dir().join(format!(
            "wupp_web_ver_cache_test_{}",
            std::process::id()
        ));
        let _ = std::fs::remove_dir_all(&dir);
        std::fs::create_dir_all(&dir).unwrap();
        let db_path = dir.join("wa_rust.db");
        let db = SqliteDatabase::open(
            &db_path.to_string_lossy(),
            SqliteDatabaseConfig::default().with_read_pool_size(1),
        )
        .await
        .expect("open test sqlite db");
        let store = db.store(1);
        let shared = store.shared();

        // Seed a real Device row poisoned with an Android companion version (2.26.47) and fresh timestamp.
        use whatsapp_rust::wacore::store::traits::DeviceStore;
        let mut device = whatsapp_rust::wacore::store::Device::new();
        device.app_version_primary = 2;
        device.app_version_secondary = 26;
        device.app_version_tertiary = 47;
        device.app_version_last_fetched_ms = 1_796_145_000_000;
        store.save(&device).await.expect("save poisoned android device row");

        let healed = reset_stale_web_version_cache(&shared, false)
            .await
            .expect("heal poisoned row");
        assert!(healed, "expected poisoned Android version to be healed");

        let row = shared
            .run(|conn| {
                diesel::sql_query(
                    "SELECT app_version_primary, app_version_secondary, app_version_tertiary, app_version_last_fetched_ms FROM device WHERE id = 1",
                )
                .get_result::<DeviceVersionRow>(conn)
                .map_err(|e| StoreError::Database(Box::new(e)))
            })
            .await
            .expect("read healed row");
        assert_eq!(row.app_version_primary, 2);
        assert_eq!(row.app_version_secondary, 3000);
        assert_eq!(row.app_version_tertiary, 0);
        assert_eq!(row.app_version_last_fetched_ms, 0);

        // Simulate a valid cached Web version (2.3000.1056699981): startup guard must leave it alone.
        shared
            .run(|conn| {
                diesel::sql_query(
                    "UPDATE device SET app_version_primary = 2, app_version_secondary = 3000, app_version_tertiary = 1056699981, app_version_last_fetched_ms = 1796145000000 WHERE id = 1",
                )
                .execute(conn)
                .map_err(|e| StoreError::Database(Box::new(e)))
            })
            .await
            .expect("update valid web version");

        let healed_again = reset_stale_web_version_cache(&shared, false)
            .await
            .expect("startup check on valid web row");
        assert!(!healed_again, "valid Web version must not be cleared on startup");

        // Forced invalidation (e.g. after 405 ClientOutdated) must clear the 24h timestamp.
        let forced = reset_stale_web_version_cache(&shared, true)
            .await
            .expect("forced reset on 405");
        assert!(forced, "forced reset should clear cached timestamp");

        let row_after = shared
            .run(|conn| {
                diesel::sql_query(
                    "SELECT app_version_primary, app_version_secondary, app_version_tertiary, app_version_last_fetched_ms FROM device WHERE id = 1",
                )
                .get_result::<DeviceVersionRow>(conn)
                .map_err(|e| StoreError::Database(Box::new(e)))
            })
            .await
            .expect("read row after forced reset");
        assert_eq!(row_after.app_version_last_fetched_ms, 0);

        let _ = std::fs::remove_dir_all(&dir);
    }

    #[tokio::test]
    async fn the_link_preview_backfill_is_skipped_once_linked_and_keeps_what_was_stored() {
        use whatsapp_rust::wacore::store::traits::DeviceStore;
        let dir = std::env::temp_dir().join(format!("wupp_backfill_test_{}", std::process::id()));
        let _ = std::fs::remove_dir_all(&dir);
        std::fs::create_dir_all(&dir).unwrap();
        let db = SqliteDatabase::open(
            &dir.join("wa_rust.db").to_string_lossy(),
            SqliteDatabaseConfig::default().with_read_pool_size(1),
        )
        .await
        .expect("open test sqlite db");
        let store = db.store(1);

        skip_link_preview_backfill(&store).await.expect("no account yet");
        assert_eq!(store.load_link_preview_settings().await.unwrap(), None);

        store.save(&whatsapp_rust::wacore::store::Device::new()).await.unwrap();
        skip_link_preview_backfill(&store).await.expect("linked account");
        let mut settings = store.load_link_preview_settings().await.unwrap().expect("marker stored");
        assert!(settings.link_preview_bootstrapped());

        settings.record_link_previews_disabled(true, 5);
        store.save_link_preview_settings(&settings).await.unwrap();
        skip_link_preview_backfill(&store).await.expect("next start");
        assert_eq!(store.load_link_preview_settings().await.unwrap(), Some(settings));
        let _ = std::fs::remove_dir_all(&dir);
    }

    #[test]
    fn media_meta_file_length_ignores_zero_and_negative() {
        use super::MediaMetaRow;
        use whatsapp_rust::wacore::download::Downloadable;

        let make_row = |len: i64| MediaMetaRow {
            message_id: "m1".into(),
            chat_jid: "123@s.whatsapp.net".into(),
            sender_jid: "123@s.whatsapp.net".into(),
            msg_type: "IMAGE".into(),
            direct_path: "/v/test".into(),
            media_key: vec![1u8; 32],
            file_enc_sha256: vec![2u8; 32],
            file_sha256: vec![3u8; 32],
            file_length: len,
            mime_type: "image/jpeg".into(),
            file_name: String::new(),
            is_from_me: 0,
        };

        assert_eq!(make_row(0).file_length(), None);
        assert_eq!(make_row(-5).file_length(), None);
        assert_eq!(make_row(4096).file_length(), Some(4096));
    }
}

