//! Polls (#443): reading polls people send, counting their votes, sending polls and voting.
//!
//! A poll carries a 32-byte secret. Votes are encrypted with it, so the secret, the chat and the
//! creator's id are kept here (never handed to the app) and every vote is decrypted on the way in.
//! The app gets one `POLL_VOTE` event per voter with the option names they picked; the latest
//! vote from a voter replaces their earlier one. Votes that arrive before their poll (common in
//! history sync) wait in `wa_poll_pending` until the poll shows up.

use std::sync::Arc;

use diesel::prelude::*;
use diesel::sql_types::{BigInt, Binary, Integer, Text};
use serde_json::{json, Value};
use whatsapp_rust::features::PollVoteCiphertext;
use whatsapp_rust::types::message::MessageInfo;
use whatsapp_rust::wacore_binary::JidExt;
use whatsapp_rust::wacore::poll::compute_option_hash;
use whatsapp_rust::wacore::store::error::StoreError;
use whatsapp_rust::waproto::whatsapp as wa;
use whatsapp_rust::Jid;
use whatsapp_rust_sqlite_storage::SharedSqlite;

use crate::jid_helpers::{canonical_jid_str, parse_jid_flexible};
use crate::runtime::{now_millis, BridgeRuntime};

/// WhatsApp's own limits: 2 to 12 options, question and options at most 255 characters.
pub const MAX_OPTIONS: usize = 12;
pub const MAX_TEXT_CHARS: usize = 255;
/// Pending votes for unknown polls are dropped after this long so the table can't grow forever.
const PENDING_TTL_SECS: i64 = 30 * 24 * 3600;

pub struct PollDefinition {
    pub options: Vec<String>,
    /// 1 = single answer, more = multiple answers.
    pub selectable: u32,
}

#[derive(QueryableByName)]
struct PollMetaRow {
    #[diesel(sql_type = Text)]
    chat_jid: String,
    #[diesel(sql_type = Text)]
    creator_jid: String,
    #[diesel(sql_type = Binary)]
    secret: Vec<u8>,
    #[diesel(sql_type = Text)]
    options_json: String,
}

#[derive(QueryableByName)]
struct PendingVoteRow {
    #[diesel(sql_type = Text)]
    voter: String,
    #[diesel(sql_type = Text)]
    voter_alt: String,
    #[diesel(sql_type = Integer)]
    from_me: i32,
    #[diesel(sql_type = Binary)]
    enc_payload: Vec<u8>,
    #[diesel(sql_type = Binary)]
    enc_iv: Vec<u8>,
    #[diesel(sql_type = BigInt)]
    ts: i64,
}

pub fn create_tables(conn: &mut SqliteConnection) -> Result<(), StoreError> {
    diesel::sql_query(
        "CREATE TABLE IF NOT EXISTS wa_poll_meta (
            poll_id TEXT PRIMARY KEY,
            chat_jid TEXT NOT NULL,
            creator_jid TEXT NOT NULL,
            secret BLOB NOT NULL,
            options_json TEXT NOT NULL,
            selectable INTEGER NOT NULL DEFAULT 1,
            created_at INTEGER NOT NULL
        )",
    )
    .execute(conn)
    .map_err(|e| StoreError::Database(Box::new(e)))?;
    diesel::sql_query(
        "CREATE TABLE IF NOT EXISTS wa_poll_pending (
            poll_id TEXT NOT NULL,
            voter TEXT NOT NULL,
            voter_alt TEXT NOT NULL DEFAULT '',
            from_me INTEGER NOT NULL DEFAULT 0,
            enc_payload BLOB NOT NULL,
            enc_iv BLOB NOT NULL,
            ts INTEGER NOT NULL,
            PRIMARY KEY (poll_id, voter, ts)
        )",
    )
    .execute(conn)
    .map_err(|e| StoreError::Database(Box::new(e)))?;
    Ok(())
}

/// The poll inside a message, whichever version of the poll message the sender's app used.
pub fn poll_creation(base: &wa::Message) -> Option<&wa::message::PollCreationMessage> {
    base.poll_creation_message_v3
        .as_option()
        .or_else(|| base.poll_creation_message.as_option())
        .or_else(|| base.poll_creation_message_v2.as_option())
        .or_else(|| base.poll_creation_message_v5.as_option())
        .or_else(|| base.poll_creation_message_v6.as_option())
}

/// The question and options of a poll message, if it is one.
pub fn extract_poll(base: &wa::Message) -> Option<PollDefinition> {
    let poll = poll_creation(base)?;
    let options: Vec<String> = poll
        .options
        .iter()
        .filter_map(|o| o.option_name.clone())
        .filter(|name| !name.is_empty())
        .collect();
    let selectable = match poll.selectable_options_count.unwrap_or(0) {
        // 0 means "as many as you like" in the official apps.
        0 => options.len().max(1) as u32,
        n => n.min(options.len().max(1) as u32),
    };
    Some(PollDefinition {
        options,
        selectable,
    })
}

/// The poll's secret travels in the message context info of the outer message.
pub fn extract_secret(raw: &wa::Message, base: &wa::Message) -> Option<Vec<u8>> {
    raw.message_context_info
        .as_option()
        .or_else(|| base.message_context_info.as_option())
        .and_then(|ctx| ctx.message_secret.clone())
        .filter(|s| s.len() == 32)
}

/// The voter key the app stores votes under: "me" for this account, otherwise the @lid when
/// known (so a voter who moved from phone number to @lid replaces, not duplicates, their vote).
fn voter_key(voter: &str, voter_alt: &str, from_me: bool) -> String {
    if from_me {
        "me".to_string()
    } else if voter_alt.ends_with("@lid") {
        voter_alt.to_string()
    } else {
        voter.to_string()
    }
}

fn options_from_hashes(options: &[String], hashes: &[Vec<u8>]) -> Vec<String> {
    options
        .iter()
        .filter(|name| {
            let h = compute_option_hash(name);
            hashes.iter().any(|v| v.as_slice() == h.as_slice())
        })
        .cloned()
        .collect()
}

async fn emit_vote(runtime: &BridgeRuntime, chat_jid: &str, poll_id: &str, voter: &str, voter_alt: &str, from_me: bool, picked: &[String], ts_ms: i64) {
    runtime.emit_json_async(
        "POLL_VOTE",
        json!({
            "chatJid": canonical_jid_str(chat_jid),
            "pollId": poll_id,
            "voter": voter_key(voter, voter_alt, from_me),
            "voterJid": voter,
            "voterAltJid": voter_alt,
            "isFromMe": from_me,
            "options": picked,
            "timestamp": ts_ms,
        }),
    ).await;
}

async fn load_meta(shared: &SharedSqlite, poll_id: &str) -> Option<PollMetaRow> {
    let id = poll_id.to_string();
    shared
        .read(move |conn| {
            diesel::sql_query(
                "SELECT chat_jid, creator_jid, secret, options_json FROM wa_poll_meta WHERE poll_id = ?1 LIMIT 1",
            )
            .bind::<Text, _>(id)
            .get_result::<PollMetaRow>(conn)
            .optional()
            .map_err(|e| StoreError::Database(Box::new(e)))
        })
        .await
        .ok()
        .flatten()
}

async fn decrypt_and_emit(
    runtime: &Arc<BridgeRuntime>,
    poll_id: &str,
    meta: &PollMetaRow,
    voter: &str,
    voter_alt: &str,
    from_me: bool,
    enc_payload: &[u8],
    enc_iv: &[u8],
    ts_ms: i64,
) -> bool {
    let Some(client) = runtime.client_arc() else { return false };
    let Ok(creator) = parse_jid_flexible(&meta.creator_jid) else { return false };
    let Ok(voter_jid) = parse_jid_flexible(voter) else { return false };
    let options: Vec<String> = serde_json::from_str(&meta.options_json).unwrap_or_default();
    let ciphertext = PollVoteCiphertext { enc_payload, enc_iv };
    match client
        .polls()
        .decrypt_vote_raw(ciphertext, &meta.secret, poll_id, &creator, &voter_jid)
        .await
    {
        Ok(hashes) => {
            let picked = options_from_hashes(&options, &hashes);
            emit_vote(runtime, &meta.chat_jid, poll_id, voter, voter_alt, from_me, &picked, ts_ms).await;
            true
        }
        Err(e) => {
            log::warn!("Poll vote for {poll_id} could not be read: {e}");
            false
        }
    }
}

/// Remembers a poll (sent or received) so its votes can be read, then reads any votes that
/// arrived before it.
pub async fn remember_poll(
    runtime: &Arc<BridgeRuntime>,
    poll_id: &str,
    chat_jid: &str,
    creator_jid: &str,
    secret: &[u8],
    def: &PollDefinition,
) {
    if poll_id.is_empty() || secret.len() != 32 || creator_jid.is_empty() {
        return;
    }
    let Some(shared) = runtime.shared_db_arc() else { return };
    let (id, chat, creator, sec) = (poll_id.to_string(), chat_jid.to_string(), creator_jid.to_string(), secret.to_vec());
    let options_json = Value::from(def.options.clone()).to_string();
    let selectable = def.selectable as i32;
    let saved = shared
        .run(move |conn| {
            diesel::sql_query(
                "INSERT INTO wa_poll_meta (poll_id, chat_jid, creator_jid, secret, options_json, selectable, created_at)
                 VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7)
                 ON CONFLICT(poll_id) DO NOTHING",
            )
            .bind::<Text, _>(id)
            .bind::<Text, _>(chat)
            .bind::<Text, _>(creator)
            .bind::<Binary, _>(sec)
            .bind::<Text, _>(options_json)
            .bind::<Integer, _>(selectable)
            .bind::<BigInt, _>(crate::runtime::now_secs())
            .execute(conn)
            .map_err(|e| StoreError::Database(Box::new(e)))?;
            Ok(())
        })
        .await;
    if saved.is_err() {
        return;
    }
    drain_pending(runtime, &shared, poll_id).await;
}

async fn drain_pending(runtime: &Arc<BridgeRuntime>, shared: &SharedSqlite, poll_id: &str) {
    let Some(meta) = load_meta(shared, poll_id).await else { return };
    let id = poll_id.to_string();
    let pending = shared
        .read(move |conn| {
            diesel::sql_query(
                "SELECT voter, voter_alt, from_me, enc_payload, enc_iv, ts FROM wa_poll_pending
                 WHERE poll_id = ?1 ORDER BY ts ASC",
            )
            .bind::<Text, _>(id)
            .get_results::<PendingVoteRow>(conn)
            .map_err(|e| StoreError::Database(Box::new(e)))
        })
        .await
        .unwrap_or_default();
    if pending.is_empty() {
        return;
    }
    for row in &pending {
        decrypt_and_emit(runtime, poll_id, &meta, &row.voter, &row.voter_alt, row.from_me != 0, &row.enc_payload, &row.enc_iv, row.ts).await;
    }
    let id = poll_id.to_string();
    let _ = shared
        .run(move |conn| {
            diesel::sql_query("DELETE FROM wa_poll_pending WHERE poll_id = ?1")
                .bind::<Text, _>(id)
                .execute(conn)
                .map_err(|e| StoreError::Database(Box::new(e)))?;
            Ok(())
        })
        .await;
}

/// Handles one incoming vote (live or from history). Nothing is sent to WhatsApp.
pub async fn handle_vote(runtime: &Arc<BridgeRuntime>, info: &MessageInfo, update: &wa::message::PollUpdateMessage) {
    let Some(poll_id) = update
        .poll_creation_message_key
        .as_option()
        .and_then(|k| k.id.clone())
        .filter(|id| !id.is_empty())
    else {
        return;
    };
    let Some(vote) = update.vote.as_option() else { return };
    let (Some(enc_payload), Some(enc_iv)) = (vote.enc_payload.clone(), vote.enc_iv.clone()) else {
        return;
    };
    let voter = info.source.sender.to_non_ad().to_string();
    let voter_alt = info
        .source
        .sender_alt
        .as_ref()
        .map(|j| j.to_non_ad().to_string())
        .unwrap_or_default();
    let from_me = info.source.is_from_me;
    let ts_ms = update
        .sender_timestamp_ms
        .filter(|t| *t > 0)
        .unwrap_or_else(|| info.timestamp.as_millis());
    let Some(shared) = runtime.shared_db_arc() else { return };

    if let Some(meta) = load_meta(&shared, &poll_id).await {
        decrypt_and_emit(runtime, &poll_id, &meta, &voter, &voter_alt, from_me, &enc_payload, &enc_iv, ts_ms).await;
        return;
    }
    // The poll isn't here yet; keep the vote until it is.
    let cutoff_ms = (crate::runtime::now_secs() - PENDING_TTL_SECS) * 1000;
    let _ = shared
        .run(move |conn| {
            let _ = diesel::sql_query("DELETE FROM wa_poll_pending WHERE ts < ?1")
                .bind::<BigInt, _>(cutoff_ms)
                .execute(conn);
            diesel::sql_query(
                "INSERT OR REPLACE INTO wa_poll_pending (poll_id, voter, voter_alt, from_me, enc_payload, enc_iv, ts)
                 VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7)",
            )
            .bind::<Text, _>(poll_id)
            .bind::<Text, _>(voter)
            .bind::<Text, _>(voter_alt)
            .bind::<Integer, _>(i32::from(from_me))
            .bind::<Binary, _>(enc_payload)
            .bind::<Binary, _>(enc_iv)
            .bind::<BigInt, _>(ts_ms)
            .execute(conn)
            .map_err(|e| StoreError::Database(Box::new(e)))?;
            Ok(())
        })
        .await;
}

/// Votes that came with a poll in history sync (cast before this device was linked, or while
/// it was away). WhatsApp sends them already readable, so nothing needs decrypting and nothing
/// is sent. `own_jid` stands in for votes the account itself cast.
pub async fn apply_history_votes(
    runtime: &BridgeRuntime,
    chat_jid: &str,
    poll_id: &str,
    def: &PollDefinition,
    updates: &[wa::PollUpdate],
) {
    for update in updates {
        let Some(vote) = update.vote.as_option() else { continue };
        let Some(key) = update.poll_update_message_key.as_option() else { continue };
        let from_me = key.from_me.unwrap_or(false);
        let voter = if from_me {
            String::new()
        } else {
            history_voter(chat_jid, key.participant.as_deref(), key.remote_jid.as_deref())
        };
        if !from_me && voter.is_empty() {
            continue;
        }
        let picked = options_from_hashes(&def.options, &vote.selected_options);
        let ts_ms = update
            .sender_timestamp_ms
            .or(update.server_timestamp_ms)
            .filter(|t| *t > 0)
            .unwrap_or(0);
        emit_vote(runtime, chat_jid, poll_id, &voter, "", from_me, &picked, ts_ms).await;
    }
}

/// Who cast a vote kept in history: the participant in a group, the other person in a chat.
fn history_voter(chat_jid: &str, participant: Option<&str>, remote_jid: Option<&str>) -> String {
    let participant = participant.map(str::trim).filter(|p| !p.is_empty());
    if let Some(p) = participant {
        return canonical_jid_str(p);
    }
    if chat_jid.ends_with("@g.us") {
        return String::new();
    }
    remote_jid
        .map(str::trim)
        .filter(|r| !r.is_empty())
        .map(canonical_jid_str)
        .unwrap_or_else(|| canonical_jid_str(chat_jid))
}

/// Someone added an option to a poll that allows it. Keeps the option, so votes for it can be
/// read, and tells the app the poll's full option list. Nothing is sent.
pub async fn handle_add_option(runtime: &Arc<BridgeRuntime>, add: &wa::message::PollAddOptionMessage) {
    let Some(poll_id) = add
        .poll_creation_message_key
        .as_option()
        .and_then(|k| k.id.clone())
        .filter(|id| !id.is_empty())
    else {
        return;
    };
    let Some(name) = add
        .add_option
        .as_option()
        .and_then(|o| o.option_name.clone())
        .map(|n| n.trim().to_string())
        .filter(|n| !n.is_empty() && n.chars().count() <= MAX_TEXT_CHARS)
    else {
        return;
    };
    let Some(shared) = runtime.shared_db_arc() else { return };
    let Some(meta) = load_meta(&shared, &poll_id).await else { return };
    let mut options: Vec<String> = serde_json::from_str(&meta.options_json).unwrap_or_default();
    if options.iter().any(|o| *o == name) {
        return;
    }
    options.push(name);
    let options_json = Value::from(options.clone()).to_string();
    let (id, oj) = (poll_id.clone(), options_json);
    let saved = shared
        .run(move |conn| {
            diesel::sql_query("UPDATE wa_poll_meta SET options_json = ?1 WHERE poll_id = ?2")
                .bind::<Text, _>(oj)
                .bind::<Text, _>(id)
                .execute(conn)
                .map_err(|e| StoreError::Database(Box::new(e)))?;
            Ok(())
        })
        .await;
    if saved.is_err() {
        return;
    }
    runtime.emit_json_async(
        "POLL_OPTIONS",
        json!({
            "pollId": poll_id,
            "chatJid": canonical_jid_str(&meta.chat_jid),
            "options": options,
        }),
    ).await;
}

/// The poll's options as this device knows them, which can include options added after the
/// poll was sent. None when the poll is unknown.
pub async fn known_options(runtime: &BridgeRuntime, poll_id: &str) -> Option<Vec<String>> {
    let shared = runtime.shared_db_arc()?;
    let meta = load_meta(&shared, poll_id).await?;
    serde_json::from_str(&meta.options_json).ok()
}

/// Checks a poll the user wrote before anything is sent. Returns cleaned options.
pub fn validate_new_poll(question: &str, options: &[String]) -> Result<(String, Vec<String>), String> {
    let q = question.trim();
    if q.is_empty() {
        return Err("poll question is empty".into());
    }
    if q.chars().count() > MAX_TEXT_CHARS {
        return Err("poll question is too long".into());
    }
    let mut cleaned: Vec<String> = Vec::with_capacity(options.len());
    for o in options {
        let t = o.trim();
        if t.is_empty() {
            continue;
        }
        if t.chars().count() > MAX_TEXT_CHARS {
            return Err("poll option is too long".into());
        }
        if cleaned.iter().any(|c| c == t) {
            return Err("poll options must be different".into());
        }
        cleaned.push(t.to_string());
    }
    if cleaned.len() < 2 {
        return Err("a poll needs at least 2 options".into());
    }
    if cleaned.len() > MAX_OPTIONS {
        return Err("a poll can have at most 12 options".into());
    }
    Ok((q.to_string(), cleaned))
}

/// Sends a new poll. Returns its message id.
pub async fn send_poll(
    runtime: &Arc<BridgeRuntime>,
    chat_jid_str: &str,
    question: &str,
    options_json: &str,
    multiple_answers: bool,
) -> Result<String, String> {
    let client = runtime.client_arc().ok_or_else(|| "client not connected".to_string())?;
    let raw_options: Vec<String> = serde_json::from_str(options_json).map_err(|e| format!("bad poll options: {e}"))?;
    let (q, options) = validate_new_poll(question, &raw_options)?;
    let to: Jid = parse_jid_flexible(chat_jid_str)?;
    if to.is_newsletter() {
        // A channel poll is a plain post with no vote key. 0 means "pick any number".
        let selectable = if multiple_answers { 0 } else { 1 };
        let sent = client
            .newsletter()
            .send_poll(&to, &q, &options, selectable)
            .await
            .map_err(|e| format!("send channel poll failed: {e}"))?;
        return Ok(sent.message_id.to_string());
    }
    let selectable = if multiple_answers { options.len() as u32 } else { 1 };
    if !runtime.ghost_presence.load(std::sync::atomic::Ordering::Relaxed) {
        let _ = client.chatstate().send_paused(&to).await;
    }
    crate::recipient_lid::learn_recipient_lid(&client, &to).await;
    let created = client
        .polls()
        .create(to.clone(), &q, &options, selectable)
        .await
        .map_err(|e| format!("send poll failed: {e}"))?;
    let poll_id = created.send_result().message_id.to_string();
    let def = PollDefinition { options, selectable };
    remember_poll(runtime, &poll_id, &to.to_string(), &created.creator().to_non_ad().to_string(), created.secret().as_bytes(), &def).await;
    Ok(poll_id)
}

/// Votes on a poll (an empty list takes your vote back). Returns the vote's message id.
pub async fn vote_poll(
    runtime: &Arc<BridgeRuntime>,
    poll_id: &str,
    options_json: &str,
) -> Result<String, String> {
    let client = runtime.client_arc().ok_or_else(|| "client not connected".to_string())?;
    let shared = runtime.shared_db_arc().ok_or_else(|| "storage not ready".to_string())?;
    let meta = load_meta(&shared, poll_id)
        .await
        .ok_or_else(|| "this poll can't be voted on from Wupp (its key was not received)".to_string())?;
    let all_options: Vec<String> = serde_json::from_str(&meta.options_json).unwrap_or_default();
    let wanted: Vec<String> = serde_json::from_str(options_json).map_err(|e| format!("bad vote: {e}"))?;
    let picked: Vec<String> = all_options.iter().filter(|o| wanted.contains(o)).cloned().collect();
    if picked.len() != wanted.len() {
        return Err("vote names an option that isn't in the poll".into());
    }
    let chat = parse_jid_flexible(&meta.chat_jid)?;
    let creator = parse_jid_flexible(&meta.creator_jid)?;
    let result = client
        .polls()
        .vote_raw(chat, poll_id, &creator, &meta.secret, &picked)
        .await
        .map_err(|e| format!("vote failed: {e}"))?;
    emit_vote(runtime, &meta.chat_jid, poll_id, "", "", true, &picked, now_millis()).await;
    Ok(result.message_id.to_string())
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn voter_key_prefers_me_then_lid() {
        assert_eq!(voter_key("1@s.whatsapp.net", "2@lid", true), "me");
        assert_eq!(voter_key("1@s.whatsapp.net", "2@lid", false), "2@lid");
        assert_eq!(voter_key("2@lid", "", false), "2@lid");
        assert_eq!(voter_key("1@s.whatsapp.net", "", false), "1@s.whatsapp.net");
    }

    #[test]
    fn options_map_back_from_hashes() {
        let options = vec!["Yes".to_string(), "No".to_string(), "Maybe".to_string()];
        let hashes = vec![compute_option_hash("Maybe").to_vec(), compute_option_hash("Yes").to_vec()];
        assert_eq!(options_from_hashes(&options, &hashes), vec!["Yes".to_string(), "Maybe".to_string()]);
        assert!(options_from_hashes(&options, &[]).is_empty());
    }

    #[test]
    fn history_voter_is_participant_or_chat() {
        assert_eq!(history_voter("1@g.us", Some("5@lid"), Some("1@g.us")), "5@lid");
        assert_eq!(history_voter("1@g.us", None, Some("1@g.us")), "");
        assert_eq!(history_voter("7@s.whatsapp.net", None, Some("7@s.whatsapp.net")), "7@s.whatsapp.net");
        assert_eq!(history_voter("7@s.whatsapp.net", Some(" "), None), "7@s.whatsapp.net");
    }

    #[test]
    fn new_poll_is_checked_before_sending() {
        let ok = validate_new_poll("  Lunch? ", &["Pizza".into(), " ".into(), "Sushi ".into()]).unwrap();
        assert_eq!(ok.0, "Lunch?");
        assert_eq!(ok.1, vec!["Pizza".to_string(), "Sushi".to_string()]);
        assert!(validate_new_poll("", &["a".into(), "b".into()]).is_err());
        assert!(validate_new_poll("q", &["a".into()]).is_err());
        assert!(validate_new_poll("q", &["a".into(), "a".into()]).is_err());
        let thirteen: Vec<String> = (0..13).map(|i| i.to_string()).collect();
        assert!(validate_new_poll("q", &thirteen).is_err());
    }
}
