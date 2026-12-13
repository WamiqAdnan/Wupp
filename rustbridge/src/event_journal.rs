//! Durable SQLite event journal for crash-safe engine -> app delivery (Part A2.9).
//!
//! Every durable bridge event (messages, edits, deletes, reactions, receipts, history/contact/
//! group/newsletter syncs) is written to `wa_event_journal` inside `wa_rust.db` BEFORE entering
//! the in-memory JNI queue. Each persisted event carries its monotonic `__seq` into Kotlin.
//!
//! Kotlin acknowledges a `__seq` ONLY AFTER Room commits the write. If the Android process is
//! killed mid-sync or mid-message, unacknowledged rows stay on disk and replay in exact `seq ASC`
//! order on the next startup. Ephemeral signals (presence, typing, live call ringing, logs, QR)
//! are never journaled so stale transient state never replays after a restart.

use diesel::prelude::*;
use diesel::sql_types::{BigInt, Text};
use whatsapp_rust::wacore::store::error::StoreError;
use whatsapp_rust_sqlite_storage::SharedSqlite;

use crate::event_lanes::EventLane;
use crate::runtime::now_secs;

/// Safety cap so the journal stays bounded even if the UI never consumes events for weeks.
pub const MAX_JOURNAL_ROWS: i64 = 4_096;
/// Retention window for unacknowledged rows before trimming when over cap (7 days).
pub const JOURNAL_RETENTION_SECS: i64 = 7 * 24 * 60 * 60;

/// Returns `true` if `event_type` mutates Room and must survive a mid-sync process kill.
/// Ephemeral events (typing, presence, live call signaling, pairing/connection state, logs)
/// return `false` so stale transient signals never replay on restart.
pub fn is_durable_event(event_type: &str) -> bool {
    matches!(
        event_type,
        "HISTORY_SYNC_BATCH"
            | "CONTACTS_SYNC_BATCH"
            | "GROUPS_SYNC_BATCH"
            | "NEWSLETTERS_SYNC_BATCH"
            | "LID_PN_MAPPINGS"
            | "MEMBER_LABELS_SYNC"
            | "USERNAMES_UPDATE"
            | "MESSAGE_UPSERT"
            | "STATUS_UPSERT"
            | "RECEIPT"
            | "MESSAGE_EDIT"
            | "MESSAGE_REVOKE"
            | "MESSAGE_REACTION"
            | "MESSAGE_PIN_IN_CHAT"
            | "POLL_OPTIONS"
            | "POLL_VOTE"
            | "VIEW_ONCE_STRIPPED"
            | "VIEW_ONCE_EXPIRED"
            | "UNDECRYPTABLE_STUB"
            | "UNDECRYPTABLE_RESOLVED"
            | "CALL_LOG_UPSERT"
            | "CHAT_META_UPDATE"
            | "PROFILE_UPDATE"
            | "MEDIA_DOWNLOADED"
            | "STICKER_ACTION"
            | "FAVORITE_STICKERS"
            | "MEMBER_LABEL_UPDATE"
    )
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct JournalEvent {
    pub seq: i64,
    pub lane: EventLane,
    pub event_type: String,
    pub payload_json: String,
}

#[derive(QueryableByName)]
struct JournalRow {
    #[diesel(sql_type = BigInt)]
    seq: i64,
    #[diesel(sql_type = Text)]
    lane: String,
    #[diesel(sql_type = Text)]
    event_type: String,
    #[diesel(sql_type = Text)]
    payload_json: String,
}

#[derive(QueryableByName)]
struct ScalarI64 {
    #[diesel(sql_type = BigInt)]
    val: i64,
}

fn parse_lane(raw: &str) -> EventLane {
    match raw {
        "CRITICAL" => EventLane::Critical,
        "NORMAL" => EventLane::Normal,
        "MERGE" => EventLane::Merge,
        "BULK" => EventLane::Bulk,
        _ => EventLane::Normal,
    }
}

pub fn create_tables(conn: &mut SqliteConnection) -> Result<(), StoreError> {
    diesel::sql_query(
        "CREATE TABLE IF NOT EXISTS wa_event_journal (
            seq INTEGER PRIMARY KEY AUTOINCREMENT,
            lane TEXT NOT NULL,
            event_type TEXT NOT NULL,
            payload_json TEXT NOT NULL,
            created_at INTEGER NOT NULL
        )",
    )
    .execute(conn)
    .map_err(|e| StoreError::Database(Box::new(e)))?;
    diesel::sql_query(
        "CREATE INDEX IF NOT EXISTS idx_wa_event_journal_created_at
         ON wa_event_journal(created_at)",
    )
    .execute(conn)
    .map_err(|e| StoreError::Database(Box::new(e)))?;
    Ok(())
}

/// Inserts a durable event into `wa_event_journal` and returns its monotonic `seq`.
pub async fn append_event(
    shared: &SharedSqlite,
    lane: EventLane,
    event_type: &str,
    payload_json: &str,
) -> Result<i64, String> {
    append_event_bounded(
        shared,
        lane,
        event_type,
        payload_json,
        MAX_JOURNAL_ROWS,
        JOURNAL_RETENTION_SECS,
    )
    .await
}

pub async fn append_event_bounded(
    shared: &SharedSqlite,
    lane: EventLane,
    event_type: &str,
    payload_json: &str,
    max_rows: i64,
    retention_secs: i64,
) -> Result<i64, String> {
    let lane_str = lane.as_str().to_string();
    let ev_type = event_type.to_string();
    let payload = payload_json.to_string();
    let now = now_secs();
    let safe_max = max_rows.max(1);

    shared
        .run(move |conn| {
            diesel::sql_query(
                "INSERT INTO wa_event_journal (lane, event_type, payload_json, created_at)
                 VALUES (?1, ?2, ?3, ?4)",
            )
            .bind::<Text, _>(&lane_str)
            .bind::<Text, _>(&ev_type)
            .bind::<Text, _>(&payload)
            .bind::<BigInt, _>(now)
            .execute(conn)
            .map_err(|e| StoreError::Database(Box::new(e)))?;

            let seq = diesel::sql_query("SELECT last_insert_rowid() AS val")
                .get_result::<ScalarI64>(conn)
                .map_err(|e| StoreError::Database(Box::new(e)))?
                .val;

            let count = diesel::sql_query("SELECT COUNT(*) AS val FROM wa_event_journal")
                .get_result::<ScalarI64>(conn)
                .map_err(|e| StoreError::Database(Box::new(e)))?
                .val;

            if count > safe_max {
                let cutoff = now.saturating_sub(retention_secs);
                if cutoff > 0 {
                    let _ = diesel::sql_query("DELETE FROM wa_event_journal WHERE created_at < ?1")
                        .bind::<BigInt, _>(cutoff)
                        .execute(conn);
                }
                let remaining = diesel::sql_query("SELECT COUNT(*) AS val FROM wa_event_journal")
                    .get_result::<ScalarI64>(conn)
                    .map(|r| r.val)
                    .unwrap_or(0);
                if remaining > safe_max {
                    let _ = diesel::sql_query(
                        "DELETE FROM wa_event_journal WHERE seq NOT IN (
                            SELECT seq FROM wa_event_journal ORDER BY seq DESC LIMIT ?1
                        )",
                    )
                    .bind::<BigInt, _>(safe_max)
                    .execute(conn);
                }
            }

            Ok(seq)
        })
        .await
        .map_err(|e| format!("wa_event_journal append failed: {e}"))
}

/// Loads all unacknowledged durable events in exact `seq ASC` order for startup replay.
pub async fn load_unacked_events(shared: &SharedSqlite) -> Vec<JournalEvent> {
    shared
        .run(|conn| {
            let rows = diesel::sql_query(
                "SELECT seq, lane, event_type, payload_json
                 FROM wa_event_journal
                 ORDER BY seq ASC",
            )
            .load::<JournalRow>(conn)
            .map_err(|e| StoreError::Database(Box::new(e)))?;

            Ok(rows
                .into_iter()
                .map(|r| JournalEvent {
                    seq: r.seq,
                    lane: parse_lane(&r.lane),
                    event_type: r.event_type,
                    payload_json: r.payload_json,
                })
                .collect())
        })
        .await
        .unwrap_or_default()
}

/// Deletes acknowledged `seq` rows from `wa_event_journal` after Kotlin commits them to Room.
pub async fn ack_events(shared: &SharedSqlite, seqs: &[i64]) -> usize {
    let valid: Vec<i64> = seqs.iter().copied().filter(|&s| s > 0).collect();
    if valid.is_empty() {
        return 0;
    }

    shared
        .run(move |conn| {
            let mut deleted_total = 0usize;
            for chunk in valid.chunks(200) {
                let id_list = chunk
                    .iter()
                    .map(|s| s.to_string())
                    .collect::<Vec<_>>()
                    .join(",");
                let sql = format!("DELETE FROM wa_event_journal WHERE seq IN ({id_list})");
                let deleted = diesel::sql_query(&sql)
                    .execute(conn)
                    .map_err(|e| StoreError::Database(Box::new(e)))?;
                deleted_total += deleted;
            }
            Ok(deleted_total)
        })
        .await
        .unwrap_or(0)
}

/// Injects `"__seq":<seq>` into a JSON object string without re-parsing the payload.
pub fn inject_journal_seq_raw(payload_json: &str, seq: i64) -> String {
    if seq <= 0 {
        return payload_json.to_string();
    }
    let trimmed = payload_json.trim();
    if trimmed == "{}" {
        return format!("{{\"__seq\":{seq}}}");
    }
    if let Some(rest) = trimmed.strip_prefix('{') {
        let mut out = String::with_capacity(trimmed.len() + 24);
        out.push_str("{\"__seq\":");
        out.push_str(&seq.to_string());
        out.push(',');
        out.push_str(rest);
        return out;
    }
    payload_json.to_string()
}

#[cfg(test)]
mod tests {
    use super::*;
    use whatsapp_rust::store::{SqliteDatabase, SqliteDatabaseConfig};

    fn unique_test_dir(tag: &str) -> std::path::PathBuf {
        let dir = std::env::temp_dir().join(format!(
            "wupp_journal_{tag}_{}_{}",
            std::process::id(),
            std::time::SystemTime::now()
                .duration_since(std::time::UNIX_EPOCH)
                .map(|d| d.as_nanos())
                .unwrap_or(0)
        ));
        let _ = std::fs::remove_dir_all(&dir);
        std::fs::create_dir_all(&dir).unwrap();
        dir
    }

    #[test]
    fn ephemeral_events_are_never_journaled_while_sync_and_messages_are() {
        assert!(is_durable_event("HISTORY_SYNC_BATCH"));
        assert!(is_durable_event("CONTACTS_SYNC_BATCH"));
        assert!(is_durable_event("MESSAGE_UPSERT"));
        assert!(is_durable_event("MESSAGE_EDIT"));
        assert!(is_durable_event("MESSAGE_REVOKE"));
        assert!(is_durable_event("MESSAGE_REACTION"));
        assert!(is_durable_event("RECEIPT"));

        assert!(!is_durable_event("PRESENCE"));
        assert!(!is_durable_event("CHAT_PRESENCE"));
        assert!(!is_durable_event("CALL_INCOMING"));
        assert!(!is_durable_event("CALL_STATE_UPDATE"));
        assert!(!is_durable_event("BRIDGE_LOG"));
        assert!(!is_durable_event("CONNECTION_STATE"));
        assert!(!is_durable_event("QR"));
    }

    #[test]
    fn inject_journal_seq_raw_produces_valid_json_without_reparse() {
        let s1 = inject_journal_seq_raw("{}", 42);
        let v1: serde_json::Value = serde_json::from_str(&s1).unwrap();
        assert_eq!(v1["__seq"], 42);

        let s2 = inject_journal_seq_raw(r#"{"id":"m1","body":"hi"}"#, 99);
        let v2: serde_json::Value = serde_json::from_str(&s2).unwrap();
        assert_eq!(v2["__seq"], 99);
        assert_eq!(v2["id"], "m1");
        assert_eq!(v2["body"], "hi");
    }

    #[tokio::test]
    async fn kill_test_unacked_sync_batches_survive_db_reopen_and_resume_cleanly() {
        let dir = unique_test_dir("kill_resume");
        let db_path = dir.join("wa_rust.db");

        // Session 1: 5 history sync batches + 2 live messages are emitted; only seqs 1 & 2 are
        // acknowledged after Room commit before a simulated process kill (SIGKILL).
        let seqs_session1: Vec<i64> = {
            let db = SqliteDatabase::open(
                &db_path.to_string_lossy(),
                SqliteDatabaseConfig::default().with_read_pool_size(1),
            )
            .await
            .expect("open session 1 sqlite");
            let shared = db.store(1).shared();
            shared.run(create_tables).await.expect("create journal table");

            let mut seqs = Vec::new();
            for i in 1..=5 {
                let s = append_event(
                    &shared,
                    EventLane::Bulk,
                    "HISTORY_SYNC_BATCH",
                    &format!(r#"{{"batch":{i}}}"#),
                )
                .await
                .unwrap();
                seqs.push(s);
            }
            for i in 1..=2 {
                let s = append_event(
                    &shared,
                    EventLane::Critical,
                    "MESSAGE_UPSERT",
                    &format!(r#"{{"id":"live_{i}"}}"#),
                )
                .await
                .unwrap();
                seqs.push(s);
            }

            // Room committed batches 1 & 2 and acked them; process dies before 3..7 finish.
            let acked = ack_events(&shared, &seqs[0..2]).await;
            assert_eq!(acked, 2);
            seqs
        };

        // Session 2 (fresh reopen after process kill): unacked 3..7 must replay in exact order.
        {
            let db = SqliteDatabase::open(
                &db_path.to_string_lossy(),
                SqliteDatabaseConfig::default().with_read_pool_size(1),
            )
            .await
            .expect("reopen session 2 sqlite");
            let shared = db.store(1).shared();
            shared.run(create_tables).await.expect("ensure journal table");

            let unacked = load_unacked_events(&shared).await;
            assert_eq!(unacked.len(), 5, "expected 5 unacked events to survive kill");
            let replayed_seqs: Vec<i64> = unacked.iter().map(|e| e.seq).collect();
            assert_eq!(replayed_seqs, seqs_session1[2..7]);
            assert_eq!(unacked[0].event_type, "HISTORY_SYNC_BATCH");
            assert_eq!(unacked[0].lane, EventLane::Bulk);
            assert_eq!(unacked[0].payload_json, r#"{"batch":3}"#);
            assert_eq!(unacked[3].event_type, "MESSAGE_UPSERT");
            assert_eq!(unacked[3].lane, EventLane::Critical);
            assert_eq!(unacked[4].payload_json, r#"{"id":"live_2"}"#);

            // Acknowledge all replayed events after Room commits them.
            let acked = ack_events(&shared, &replayed_seqs).await;
            assert_eq!(acked, 5);
            assert!(load_unacked_events(&shared).await.is_empty());
        }

        let _ = std::fs::remove_dir_all(&dir);
    }

    #[tokio::test]
    async fn journal_trims_oldest_rows_when_over_cap() {
        let dir = unique_test_dir("cap");
        let db_path = dir.join("wa_rust.db");
        let db = SqliteDatabase::open(
            &db_path.to_string_lossy(),
            SqliteDatabaseConfig::default().with_read_pool_size(1),
        )
        .await
        .expect("open sqlite");
        let shared = db.store(1).shared();
        shared.run(create_tables).await.expect("create journal table");

        for i in 1..=8 {
            append_event_bounded(
                &shared,
                EventLane::Bulk,
                "HISTORY_SYNC_BATCH",
                &format!(r#"{{"i":{i}}}"#),
                5,
                JOURNAL_RETENTION_SECS,
            )
            .await
            .unwrap();
        }

        let remaining = load_unacked_events(&shared).await;
        assert_eq!(remaining.len(), 5);
        assert_eq!(remaining.first().unwrap().payload_json, r#"{"i":4}"#);
        assert_eq!(remaining.last().unwrap().payload_json, r#"{"i":8}"#);

        drop(db);
        let _ = std::fs::remove_dir_all(&dir);
    }
}
