//! Priority event lanes between the Rust engine and the JVM callback pump (Parts A2.1 & A2.2).
//!
//! Every bridge event type is classified in one authoritative table ([`EVENT_LANE_TABLE`]) into
//! four isolated lanes so bulk sync traffic (history sync, contact sync, avatar fetches,
//! newsletter backfill) can never starve or drop live messages or incoming calls:
//!
//! - [`EventLane::Critical`]: messages, receipts, edits, deletes, reactions, call signaling,
//!   connection/pairing lifecycle.
//! - [`EventLane::Normal`]: chat/group/contact updates, app-state changes, media status, stickers.
//! - [`EventLane::Merge`]: typing, presence, online, last seen — coalesced in place to keep only
//!   the latest state per `(event_type, chat_key)` and drained each tick.
//! - [`EventLane::Bulk`]: history sync, contact sync, group/newsletter sync, avatar fetches,
//!   newsletter backfill, bridge logs.
//!
//! Async producers call [`EventLaneQueue::send`] which applies per-lane backpressure via a
//! [`tokio::sync::Semaphore`] on `Critical`, `Normal`, and `Bulk` so high-volume sync bursts pause
//! the producer instead of silently dropping events. Synchronous non-blocking callers (logger,
//! real-time audio callbacks) can still use [`EventLaneQueue::try_enqueue`], and a dropped-event
//! counter is always tracked for diagnostics. The permanently JVM-attached `wupp-jni-events` OS
//! thread sleeps on a single [`Condvar`] at 0% idle CPU.

use std::borrow::Cow;
use std::collections::{HashMap, VecDeque};
use std::sync::atomic::{AtomicU64, Ordering};
use std::sync::{Condvar, Mutex};

use tokio::sync::Semaphore;

/// Priority lane for a Rust -> JVM bridge event.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash)]
pub enum EventLane {
    /// Live messages, receipts, edits, deletes, reactions, call signaling, pairing/connection.
    Critical,
    /// Chat/group/contact updates, app-state changes, media download updates, stickers.
    Normal,
    /// Ephemeral presence/typing updates; coalesced to keep only the latest per chat key.
    Merge,
    /// History sync, contact/group/newsletter sync, background avatars, newsletter backfill, logs.
    Bulk,
}

impl EventLane {
    pub const fn as_str(self) -> &'static str {
        match self {
            EventLane::Critical => "CRITICAL",
            EventLane::Normal => "NORMAL",
            EventLane::Merge => "MERGE",
            EventLane::Bulk => "BULK",
        }
    }
}

/// Authoritative mapping of every event type emitted by `rustbridge` to its default [`EventLane`].
///
/// Dual-use event types (`MESSAGE_UPSERT` during newsletter backfill, `PROFILE_UPDATE` during
/// background avatar/contact sync) can explicitly route to [`EventLane::Bulk`] via
/// `BridgeRuntime::emit_json_in_lane`, while keeping their live-traffic default here.
pub const EVENT_LANE_TABLE: &[(&str, EventLane)] = &[
    // --- Critical: messages, receipts, edits, deletes, reactions, call signaling, lifecycle ---
    ("MESSAGE_UPSERT", EventLane::Critical),
    ("STATUS_UPSERT", EventLane::Critical),
    ("RECEIPT", EventLane::Critical),
    ("MESSAGE_EDIT", EventLane::Critical),
    ("MESSAGE_REVOKE", EventLane::Critical),
    ("MESSAGE_REACTION", EventLane::Critical),
    ("MESSAGE_PIN_IN_CHAT", EventLane::Critical),
    ("POLL_OPTIONS", EventLane::Critical),
    ("POLL_VOTE", EventLane::Critical),
    ("VIEW_ONCE_STRIPPED", EventLane::Critical),
    ("VIEW_ONCE_EXPIRED", EventLane::Critical),
    ("UNDECRYPTABLE_STUB", EventLane::Critical),
    ("CALL_INCOMING", EventLane::Critical),
    ("CALL_STATE_UPDATE", EventLane::Critical),
    ("CALL_VIDEO_STATE", EventLane::Critical),
    ("CALL_KEYFRAME_NEEDED", EventLane::Critical),
    ("CALL_TERMINATED", EventLane::Critical),
    ("CALL_ACCEPTED_ELSEWHERE", EventLane::Critical),
    ("CALL_NETWORK", EventLane::Critical),
    ("CALL_LOG_UPSERT", EventLane::Critical),
    ("ENGINE_READY", EventLane::Critical),
    ("CONNECTION_STATE", EventLane::Critical),
    ("QR", EventLane::Critical),
    ("PAIR_CODE", EventLane::Critical),
    // --- Normal: chat/group/contact updates, app-state changes, media & stickers ---
    ("CHAT_META_UPDATE", EventLane::Normal),
    ("PROFILE_UPDATE", EventLane::Normal),
    ("MEDIA_DOWNLOADED", EventLane::Normal),
    ("MEDIA_DOWNLOAD_STATUS", EventLane::Normal),
    ("STICKER_ACTION", EventLane::Normal),
    ("FAVORITE_STICKERS", EventLane::Normal),
    ("MEMBER_LABEL_UPDATE", EventLane::Normal),
    // --- Merge: typing, presence, online, last seen (latest per chat key) ---
    ("PRESENCE", EventLane::Merge),
    ("CHAT_PRESENCE", EventLane::Merge),
    // --- Bulk: history sync, contact/group/newsletter sync, avatars, backfill, logs ---
    ("HISTORY_SYNC_BATCH", EventLane::Bulk),
    ("CONTACTS_SYNC_BATCH", EventLane::Bulk),
    ("GROUPS_SYNC_BATCH", EventLane::Bulk),
    ("NEWSLETTERS_SYNC_BATCH", EventLane::Bulk),
    ("LID_PN_MAPPINGS", EventLane::Bulk),
    ("MEMBER_LABELS_SYNC", EventLane::Bulk),
    ("USERNAMES_UPDATE", EventLane::Bulk),
    ("BRIDGE_LOG", EventLane::Bulk),
];

/// Returns the default [`EventLane`] for `event_type` from [`EVENT_LANE_TABLE`].
/// Unknown future event types default safely to [`EventLane::Normal`].
pub fn lane_for_event(event_type: &str) -> EventLane {
    match event_type {
        // Critical
        "MESSAGE_UPSERT"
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
        | "CALL_INCOMING"
        | "CALL_STATE_UPDATE"
        | "CALL_VIDEO_STATE"
        | "CALL_KEYFRAME_NEEDED"
        | "CALL_TERMINATED"
        | "CALL_ACCEPTED_ELSEWHERE"
        | "CALL_NETWORK"
        | "CALL_LOG_UPSERT"
        | "ENGINE_READY"
        | "CONNECTION_STATE"
        | "QR"
        | "PAIR_CODE" => EventLane::Critical,

        // Normal
        "CHAT_META_UPDATE"
        | "PROFILE_UPDATE"
        | "MEDIA_DOWNLOADED"
        | "MEDIA_DOWNLOAD_STATUS"
        | "STICKER_ACTION"
        | "FAVORITE_STICKERS"
        | "MEMBER_LABEL_UPDATE" => EventLane::Normal,

        // Merge
        "PRESENCE" | "CHAT_PRESENCE" => EventLane::Merge,

        // Bulk
        "HISTORY_SYNC_BATCH"
        | "CONTACTS_SYNC_BATCH"
        | "GROUPS_SYNC_BATCH"
        | "NEWSLETTERS_SYNC_BATCH"
        | "LID_PN_MAPPINGS"
        | "MEMBER_LABELS_SYNC"
        | "USERNAMES_UPDATE"
        | "BRIDGE_LOG" => EventLane::Bulk,

        _ => EventLane::Normal,
    }
}

/// Returns true if `event_type` is explicitly listed in [`EVENT_LANE_TABLE`].
#[allow(dead_code)]
pub fn is_mapped_event(event_type: &str) -> bool {
    EVENT_LANE_TABLE.iter().any(|(name, _)| *name == event_type)
}

/// A serialized event waiting in one of the four lanes.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct QueuedEvent {
    pub event_type: Cow<'static, str>,
    pub payload_json: String,
}

/// Coalescing key for [`EventLane::Merge`]. Including `event_type` guarantees a `PRESENCE`
/// (online/last seen) update never overwrites a `CHAT_PRESENCE` (typing) update for the same chat.
#[derive(Debug, Clone, PartialEq, Eq, Hash)]
pub struct MergeKey {
    pub event_type: Cow<'static, str>,
    pub chat_key: String,
}

/// Per-lane capacities. Each lane is independently bounded so a flood in [`EventLane::Bulk`]
/// cannot fill up or evict [`EventLane::Critical`] or [`EventLane::Normal`].
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct LaneCapacities {
    pub critical: usize,
    pub normal: usize,
    pub merge_max_keys: usize,
    pub bulk: usize,
}

impl Default for LaneCapacities {
    fn default() -> Self {
        Self {
            critical: 2048,
            normal: 2048,
            merge_max_keys: 2048,
            bulk: 2048,
        }
    }
}

/// Outcome of attempting to enqueue an event into [`EventLaneQueue`].
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum EnqueueOutcome {
    Enqueued,
    /// Replaced an older pending event for the same `(event_type, chat_key)` in `Merge`.
    Coalesced,
    /// Queue for this lane was at capacity (or closed).
    Dropped {
        lane: EventLane,
        lane_dropped_total: u64,
    },
}

/// Snapshot of queue depths, drop/coalesce counters, and backpressure waits (used in diagnostics & tests).
#[derive(Debug, Clone, Copy, Default, PartialEq, Eq)]
pub struct LaneMetricsSnapshot {
    pub critical_len: usize,
    pub normal_len: usize,
    pub merge_len: usize,
    pub bulk_len: usize,
    pub critical_dropped: u64,
    pub normal_dropped: u64,
    pub merge_evicted: u64,
    pub bulk_dropped: u64,
    pub merge_coalesced: u64,
    pub backpressure_waits: u64,
}

impl LaneMetricsSnapshot {
    pub fn total_dropped(self) -> u64 {
        self.critical_dropped + self.normal_dropped + self.merge_evicted + self.bulk_dropped
    }
}

struct LaneState {
    critical: VecDeque<QueuedEvent>,
    normal: VecDeque<QueuedEvent>,
    merge_order: VecDeque<MergeKey>,
    merge_latest: HashMap<MergeKey, QueuedEvent>,
    bulk: VecDeque<QueuedEvent>,
    closed: bool,
    critical_dropped: u64,
    normal_dropped: u64,
    merge_evicted: u64,
    bulk_dropped: u64,
    merge_coalesced: u64,
}

impl LaneState {
    fn new(caps: LaneCapacities) -> Self {
        Self {
            critical: VecDeque::with_capacity(caps.critical.min(256)),
            normal: VecDeque::with_capacity(caps.normal.min(256)),
            merge_order: VecDeque::with_capacity(caps.merge_max_keys.min(128)),
            merge_latest: HashMap::with_capacity(caps.merge_max_keys.min(128)),
            bulk: VecDeque::with_capacity(caps.bulk.min(256)),
            closed: false,
            critical_dropped: 0,
            normal_dropped: 0,
            merge_evicted: 0,
            bulk_dropped: 0,
            merge_coalesced: 0,
        }
    }

    fn is_all_empty(&self) -> bool {
        self.critical.is_empty()
            && self.normal.is_empty()
            && self.merge_order.is_empty()
            && self.bulk.is_empty()
    }

    fn pop_highest_priority(&mut self) -> Option<(EventLane, QueuedEvent)> {
        if let Some(ev) = self.critical.pop_front() {
            return Some((EventLane::Critical, ev));
        }
        if let Some(ev) = self.normal.pop_front() {
            return Some((EventLane::Normal, ev));
        }
        while let Some(key) = self.merge_order.pop_front() {
            if let Some(ev) = self.merge_latest.remove(&key) {
                return Some((EventLane::Merge, ev));
            }
        }
        if let Some(ev) = self.bulk.pop_front() {
            return Some((EventLane::Bulk, ev));
        }
        None
    }

    fn drain_merge_all(&mut self) -> Vec<QueuedEvent> {
        let mut out = Vec::with_capacity(self.merge_latest.len());
        while let Some(key) = self.merge_order.pop_front() {
            if let Some(ev) = self.merge_latest.remove(&key) {
                out.push(ev);
            }
        }
        out
    }
}

/// Thread-safe 4-lane priority queue feeding the JNI event pump thread.
///
/// Each FIFO lane (`Critical`, `Normal`, `Bulk`) is backed by a [`Semaphore`] with permits equal
/// to its capacity. Every push consumes 1 permit (`permit.forget()`) and every pop returns 1
/// permit (`sem.add_permits(1)`). Async callers wait via [`EventLaneQueue::send`] when a lane is
/// full instead of dropping events; sync callers use [`EventLaneQueue::try_enqueue`].
pub struct EventLaneQueue {
    caps: LaneCapacities,
    critical_sem: Semaphore,
    normal_sem: Semaphore,
    bulk_sem: Semaphore,
    backpressure_waits: AtomicU64,
    state: Mutex<LaneState>,
    not_empty: Condvar,
}

impl EventLaneQueue {
    pub fn new(caps: LaneCapacities) -> Self {
        let safe_caps = LaneCapacities {
            critical: caps.critical.max(1),
            normal: caps.normal.max(1),
            merge_max_keys: caps.merge_max_keys.max(1),
            bulk: caps.bulk.max(1),
        };
        Self {
            caps: safe_caps,
            critical_sem: Semaphore::new(safe_caps.critical),
            normal_sem: Semaphore::new(safe_caps.normal),
            bulk_sem: Semaphore::new(safe_caps.bulk),
            backpressure_waits: AtomicU64::new(0),
            state: Mutex::new(LaneState::new(safe_caps)),
            not_empty: Condvar::new(),
        }
    }

    fn lane_semaphore(&self, lane: EventLane) -> Option<&Semaphore> {
        match lane {
            EventLane::Critical => Some(&self.critical_sem),
            EventLane::Normal => Some(&self.normal_sem),
            EventLane::Bulk => Some(&self.bulk_sem),
            EventLane::Merge => None,
        }
    }

    fn release_permit(&self, lane: EventLane) {
        if let Some(sem) = self.lane_semaphore(lane) {
            sem.add_permits(1);
        }
    }

    fn resolve_effective_lane<'a>(
        lane: EventLane,
        merge_chat_key: Option<&'a str>,
    ) -> (EventLane, Option<&'a str>) {
        let trimmed = merge_chat_key.map(str::trim).filter(|s| !s.is_empty());
        match (lane, trimmed) {
            (EventLane::Merge, None) => (EventLane::Normal, None),
            (l, k) => (l, k),
        }
    }

    /// Enqueues an event with async backpressure on `Critical`, `Normal`, and `Bulk`.
    ///
    /// When the target FIFO lane is full, the caller awaits until the JNI pump frees a slot —
    /// no silent drops. `Merge` never waits: it updates the latest entry for `(event_type, chat_key)`
    /// in place. Returns [`EnqueueOutcome::Dropped`] only if the queue has been closed.
    pub async fn send(
        &self,
        lane: EventLane,
        event_type: Cow<'static, str>,
        payload_json: String,
        merge_chat_key: Option<&str>,
    ) -> EnqueueOutcome {
        let (effective_lane, clean_key) = Self::resolve_effective_lane(lane, merge_chat_key);

        if effective_lane == EventLane::Merge {
            return self.upsert_merge(event_type, payload_json, clean_key.expect("non-empty merge key"));
        }

        let sem = self
            .lane_semaphore(effective_lane)
            .expect("non-Merge lane always has a semaphore");

        // Fast path avoids async suspension overhead when capacity is available.
        let permit = match sem.try_acquire() {
            Ok(p) => p,
            Err(_) => {
                self.backpressure_waits.fetch_add(1, Ordering::Relaxed);
                match sem.acquire().await {
                    Ok(p) => p,
                    Err(_) => {
                        let mut guard = self.state.lock().unwrap_or_else(|e| e.into_inner());
                        let total = Self::record_drop(&mut guard, effective_lane);
                        return EnqueueOutcome::Dropped {
                            lane: effective_lane,
                            lane_dropped_total: total,
                        };
                    }
                }
            }
        };

        let mut guard = self.state.lock().unwrap_or_else(|e| e.into_inner());
        if guard.closed {
            // Dropping `permit` without `forget()` returns it cleanly.
            let total = Self::record_drop(&mut guard, effective_lane);
            return EnqueueOutcome::Dropped {
                lane: effective_lane,
                lane_dropped_total: total,
            };
        }

        let was_empty = guard.is_all_empty();
        let event = QueuedEvent {
            event_type,
            payload_json,
        };
        match effective_lane {
            EventLane::Critical => guard.critical.push_back(event),
            EventLane::Normal => guard.normal.push_back(event),
            EventLane::Bulk => guard.bulk.push_back(event),
            EventLane::Merge => unreachable!(),
        }
        // Transfer permit ownership to the queued item; released when popped.
        permit.forget();

        if was_empty {
            self.not_empty.notify_one();
        }
        EnqueueOutcome::Enqueued
    }

    /// Non-blocking enqueue for synchronous callers that cannot `.await` (logger, real-time audio).
    ///
    /// For [`EventLane::Merge`], pass the normalized chat/contact key in `merge_chat_key`.
    /// If `merge_chat_key` is missing or empty, the event is routed to [`EventLane::Normal`]
    /// so unrelated malformed events never overwrite each other.
    pub fn try_enqueue(
        &self,
        lane: EventLane,
        event_type: Cow<'static, str>,
        payload_json: String,
        merge_chat_key: Option<&str>,
    ) -> EnqueueOutcome {
        let (effective_lane, clean_key) = Self::resolve_effective_lane(lane, merge_chat_key);

        if effective_lane == EventLane::Merge {
            return self.upsert_merge(event_type, payload_json, clean_key.expect("non-empty merge key"));
        }

        let sem = self
            .lane_semaphore(effective_lane)
            .expect("non-Merge lane always has a semaphore");

        let Ok(permit) = sem.try_acquire() else {
            let mut guard = self.state.lock().unwrap_or_else(|e| e.into_inner());
            let total = Self::record_drop(&mut guard, effective_lane);
            return EnqueueOutcome::Dropped {
                lane: effective_lane,
                lane_dropped_total: total,
            };
        };

        let mut guard = self.state.lock().unwrap_or_else(|e| e.into_inner());
        if guard.closed {
            let total = Self::record_drop(&mut guard, effective_lane);
            return EnqueueOutcome::Dropped {
                lane: effective_lane,
                lane_dropped_total: total,
            };
        }

        let was_empty = guard.is_all_empty();
        let event = QueuedEvent {
            event_type,
            payload_json,
        };
        match effective_lane {
            EventLane::Critical => guard.critical.push_back(event),
            EventLane::Normal => guard.normal.push_back(event),
            EventLane::Bulk => guard.bulk.push_back(event),
            EventLane::Merge => unreachable!(),
        }
        permit.forget();

        if was_empty {
            self.not_empty.notify_one();
        }
        EnqueueOutcome::Enqueued
    }

    fn upsert_merge(
        &self,
        event_type: Cow<'static, str>,
        payload_json: String,
        chat_key: &str,
    ) -> EnqueueOutcome {
        let mut guard = self.state.lock().unwrap_or_else(|e| e.into_inner());
        if guard.closed {
            let total = Self::record_drop(&mut guard, EventLane::Merge);
            return EnqueueOutcome::Dropped {
                lane: EventLane::Merge,
                lane_dropped_total: total,
            };
        }

        let was_empty = guard.is_all_empty();
        let key = MergeKey {
            event_type: event_type.clone(),
            chat_key: chat_key.to_string(),
        };
        let event = QueuedEvent {
            event_type,
            payload_json,
        };

        let outcome = if let Some(slot) = guard.merge_latest.get_mut(&key) {
            *slot = event;
            guard.merge_coalesced += 1;
            EnqueueOutcome::Coalesced
        } else {
            if guard.merge_latest.len() >= self.caps.merge_max_keys {
                if let Some(evicted_key) = guard.merge_order.pop_front() {
                    guard.merge_latest.remove(&evicted_key);
                    guard.merge_evicted += 1;
                }
            }
            guard.merge_order.push_back(key.clone());
            guard.merge_latest.insert(key, event);
            EnqueueOutcome::Enqueued
        };

        if was_empty {
            self.not_empty.notify_one();
        }
        outcome
    }

    fn record_drop(state: &mut LaneState, lane: EventLane) -> u64 {
        match lane {
            EventLane::Critical => {
                state.critical_dropped += 1;
                state.critical_dropped
            }
            EventLane::Normal => {
                state.normal_dropped += 1;
                state.normal_dropped
            }
            EventLane::Merge => {
                state.merge_evicted += 1;
                state.merge_evicted
            }
            EventLane::Bulk => {
                state.bulk_dropped += 1;
                state.bulk_dropped
            }
        }
    }

    /// Blocks until an event is available in any lane, returning the highest-priority pending
    /// event (`Critical` > `Normal` > `Merge` > `Bulk`), or `None` once closed and drained.
    pub fn recv_blocking(&self) -> Option<(EventLane, QueuedEvent)> {
        let popped = {
            let mut guard = self.state.lock().unwrap_or_else(|e| e.into_inner());
            loop {
                if let Some(item) = guard.pop_highest_priority() {
                    break Some(item);
                }
                if guard.closed {
                    break None;
                }
                guard = self.not_empty.wait(guard).unwrap_or_else(|e| e.into_inner());
            }
        };
        if let Some((lane, _)) = &popped {
            self.release_permit(*lane);
        }
        popped
    }

    /// Non-blocking dequeue of the highest-priority pending event.
    #[allow(dead_code)]
    pub fn try_recv(&self) -> Option<(EventLane, QueuedEvent)> {
        let popped = {
            let mut guard = self.state.lock().unwrap_or_else(|e| e.into_inner());
            guard.pop_highest_priority()
        };
        if let Some((lane, _)) = &popped {
            self.release_permit(*lane);
        }
        popped
    }

    /// Drains the entire `Merge` lane (`HashMap<key, latest>`) for one tick in FIFO key order.
    #[allow(dead_code)]
    pub fn drain_merge_tick(&self) -> Vec<QueuedEvent> {
        let mut guard = self.state.lock().unwrap_or_else(|e| e.into_inner());
        guard.drain_merge_all()
    }

    /// Marks the queue closed, unblocks all awaiting `send().await` producers, and wakes any
    /// waiting consumer thread after pending events drain.
    #[allow(dead_code)]
    pub fn close(&self) {
        {
            let mut guard = self.state.lock().unwrap_or_else(|e| e.into_inner());
            guard.closed = true;
        }
        self.critical_sem.close();
        self.normal_sem.close();
        self.bulk_sem.close();
        self.not_empty.notify_all();
    }

    /// Returns a point-in-time snapshot of lane queue lengths, dropped counts, and waits.
    pub fn metrics_snapshot(&self) -> LaneMetricsSnapshot {
        let guard = self.state.lock().unwrap_or_else(|e| e.into_inner());
        LaneMetricsSnapshot {
            critical_len: guard.critical.len(),
            normal_len: guard.normal.len(),
            merge_len: guard.merge_latest.len(),
            bulk_len: guard.bulk.len(),
            critical_dropped: guard.critical_dropped,
            normal_dropped: guard.normal_dropped,
            merge_evicted: guard.merge_evicted,
            bulk_dropped: guard.bulk_dropped,
            merge_coalesced: guard.merge_coalesced,
            backpressure_waits: self.backpressure_waits.load(Ordering::Relaxed),
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::collections::HashSet;
    use std::sync::Arc;
    use std::thread;

    #[test]
    fn event_lane_table_has_no_duplicates_and_matches_lookup() {
        let mut seen = HashSet::new();
        for &(event_type, expected_lane) in EVENT_LANE_TABLE {
            assert!(
                seen.insert(event_type),
                "duplicate event_type in EVENT_LANE_TABLE: {event_type}"
            );
            assert_eq!(
                lane_for_event(event_type),
                expected_lane,
                "lane_for_event disagrees with EVENT_LANE_TABLE for {event_type}"
            );
            assert!(is_mapped_event(event_type));
        }
        assert!(
            EVENT_LANE_TABLE.len() >= 41,
            "expected all 41 rustbridge event types mapped, found {}",
            EVENT_LANE_TABLE.len()
        );
    }

    #[test]
    fn unknown_event_defaults_safely_to_normal() {
        assert!(!is_mapped_event("FUTURE_UNKNOWN_EVENT"));
        assert_eq!(lane_for_event("FUTURE_UNKNOWN_EVENT"), EventLane::Normal);
    }

    #[test]
    fn critical_normal_and_merge_never_wait_behind_bulk_flood() {
        let q = EventLaneQueue::new(LaneCapacities {
            critical: 16,
            normal: 16,
            merge_max_keys: 16,
            bulk: 4,
        });

        // Flood Bulk beyond capacity so Bulk starts dropping.
        for i in 0..8 {
            let res = q.try_enqueue(
                EventLane::Bulk,
                Cow::Borrowed("HISTORY_SYNC_BATCH"),
                format!("{{\"i\":{i}}}"),
                None,
            );
            if i < 4 {
                assert_eq!(res, EnqueueOutcome::Enqueued);
            } else {
                assert!(matches!(
                    res,
                    EnqueueOutcome::Dropped {
                        lane: EventLane::Bulk,
                        ..
                    }
                ));
            }
        }

        // Critical, Normal, and Merge must still enqueue cleanly with zero drops.
        assert_eq!(
            q.try_enqueue(
                EventLane::Merge,
                Cow::Borrowed("CHAT_PRESENCE"),
                "{\"state\":\"composing\"}".into(),
                Some("alice@s.whatsapp.net"),
            ),
            EnqueueOutcome::Enqueued
        );
        assert_eq!(
            q.try_enqueue(
                EventLane::Normal,
                Cow::Borrowed("CHAT_META_UPDATE"),
                "{\"kind\":\"PIN\"}".into(),
                None,
            ),
            EnqueueOutcome::Enqueued
        );
        assert_eq!(
            q.try_enqueue(
                EventLane::Critical,
                Cow::Borrowed("MESSAGE_UPSERT"),
                "{\"id\":\"m1\"}".into(),
                None,
            ),
            EnqueueOutcome::Enqueued
        );
        assert_eq!(
            q.try_enqueue(
                EventLane::Critical,
                Cow::Borrowed("CALL_INCOMING"),
                "{\"callId\":\"c1\"}".into(),
                None,
            ),
            EnqueueOutcome::Enqueued
        );

        let snap = q.metrics_snapshot();
        assert_eq!(snap.bulk_dropped, 4);
        assert_eq!(snap.critical_dropped, 0);
        assert_eq!(snap.normal_dropped, 0);
        assert_eq!(snap.merge_evicted, 0);

        // Strict priority drain order: Critical (FIFO) -> Normal -> Merge -> Bulk (FIFO).
        let (l1, e1) = q.try_recv().unwrap();
        assert_eq!((l1, e1.event_type.as_ref()), (EventLane::Critical, "MESSAGE_UPSERT"));
        let (l2, e2) = q.try_recv().unwrap();
        assert_eq!((l2, e2.event_type.as_ref()), (EventLane::Critical, "CALL_INCOMING"));
        let (l3, e3) = q.try_recv().unwrap();
        assert_eq!((l3, e3.event_type.as_ref()), (EventLane::Normal, "CHAT_META_UPDATE"));
        let (l4, e4) = q.try_recv().unwrap();
        assert_eq!((l4, e4.event_type.as_ref()), (EventLane::Merge, "CHAT_PRESENCE"));

        for i in 0..4 {
            let (lb, eb) = q.try_recv().unwrap();
            assert_eq!(lb, EventLane::Bulk);
            assert_eq!(eb.payload_json, format!("{{\"i\":{i}}}"));
        }
        assert!(q.try_recv().is_none());
    }

    #[test]
    fn merge_lane_keeps_latest_per_chat_key_and_separates_event_types() {
        let q = EventLaneQueue::new(LaneCapacities::default());

        for i in 0..50 {
            let expected = if i == 0 {
                EnqueueOutcome::Enqueued
            } else {
                EnqueueOutcome::Coalesced
            };
            assert_eq!(
                q.try_enqueue(
                    EventLane::Merge,
                    Cow::Borrowed("PRESENCE"),
                    format!("{{\"seq\":{i},\"online\":{}}}", i % 2 == 0),
                    Some("alice@s.whatsapp.net"),
                ),
                expected
            );
            assert_eq!(
                q.try_enqueue(
                    EventLane::Merge,
                    Cow::Borrowed("CHAT_PRESENCE"),
                    format!("{{\"seq\":{i},\"state\":\"composing\"}}"),
                    Some("alice@s.whatsapp.net"),
                ),
                expected
            );
        }

        // Distinct chat gets its own slot.
        assert_eq!(
            q.try_enqueue(
                EventLane::Merge,
                Cow::Borrowed("PRESENCE"),
                "{\"seq\":999,\"online\":true}".into(),
                Some("bob@s.whatsapp.net"),
            ),
            EnqueueOutcome::Enqueued
        );

        let snap = q.metrics_snapshot();
        assert_eq!(snap.merge_len, 3);
        assert_eq!(snap.merge_coalesced, 98);

        let (_, a_pres) = q.try_recv().unwrap();
        assert_eq!(a_pres.event_type.as_ref(), "PRESENCE");
        assert_eq!(a_pres.payload_json, "{\"seq\":49,\"online\":false}");

        let (_, a_typing) = q.try_recv().unwrap();
        assert_eq!(a_typing.event_type.as_ref(), "CHAT_PRESENCE");
        assert_eq!(a_typing.payload_json, "{\"seq\":49,\"state\":\"composing\"}");

        let (_, b_pres) = q.try_recv().unwrap();
        assert_eq!(b_pres.event_type.as_ref(), "PRESENCE");
        assert_eq!(b_pres.payload_json, "{\"seq\":999,\"online\":true}");

        assert!(q.try_recv().is_none());
    }

    #[test]
    fn merge_lane_evicts_oldest_key_when_cap_is_reached() {
        let q = EventLaneQueue::new(LaneCapacities {
            critical: 8,
            normal: 8,
            merge_max_keys: 2,
            bulk: 8,
        });

        q.try_enqueue(EventLane::Merge, Cow::Borrowed("PRESENCE"), "1".into(), Some("a@s"));
        q.try_enqueue(EventLane::Merge, Cow::Borrowed("PRESENCE"), "2".into(), Some("b@s"));
        q.try_enqueue(EventLane::Merge, Cow::Borrowed("PRESENCE"), "3".into(), Some("c@s"));

        let snap = q.metrics_snapshot();
        assert_eq!(snap.merge_len, 2);
        assert_eq!(snap.merge_evicted, 1);

        let (_, first) = q.try_recv().unwrap();
        let (_, second) = q.try_recv().unwrap();
        assert_eq!(first.payload_json, "2");
        assert_eq!(second.payload_json, "3");
    }

    #[test]
    fn merge_with_empty_key_falls_back_to_normal() {
        let q = EventLaneQueue::new(LaneCapacities::default());
        q.try_enqueue(EventLane::Merge, Cow::Borrowed("PRESENCE"), "p1".into(), Some(""));
        q.try_enqueue(EventLane::Merge, Cow::Borrowed("PRESENCE"), "p2".into(), None);

        let (l1, e1) = q.try_recv().unwrap();
        let (l2, e2) = q.try_recv().unwrap();
        assert_eq!((l1, e1.payload_json.as_str()), (EventLane::Normal, "p1"));
        assert_eq!((l2, e2.payload_json.as_str()), (EventLane::Normal, "p2"));
    }

    #[test]
    fn blocking_receiver_wakes_and_exits_cleanly_on_close() {
        let q = Arc::new(EventLaneQueue::new(LaneCapacities::default()));
        let q_prod = Arc::clone(&q);
        let producer = thread::spawn(move || {
            thread::sleep(std::time::Duration::from_millis(15));
            q_prod.try_enqueue(
                EventLane::Critical,
                Cow::Borrowed("RECEIPT"),
                "{\"id\":\"r1\"}".into(),
                None,
            );
            q_prod.close();
        });

        let (lane, ev) = q.recv_blocking().expect("expected queued event");
        assert_eq!(lane, EventLane::Critical);
        assert_eq!(ev.event_type.as_ref(), "RECEIPT");
        assert!(q.recv_blocking().is_none());
        producer.join().unwrap();
    }

    #[test]
    fn every_emitted_event_literal_in_rustbridge_src_is_mapped() {
        // Locate rustbridge/src relative to this file (works under both `cargo test` and `rustc --test`).
        let src_dir = std::path::Path::new(file!())
            .parent()
            .expect("event_lanes.rs has parent src/");
        let entries = std::fs::read_dir(src_dir).expect("read rustbridge/src");

        let mut unmapped = Vec::new();
        let mut found_count = 0usize;
        let needles = [
            "emit_json(",
            "emit_json_async(",
            "emit_raw_json(",
            "emit_raw_json_async(",
            "emit_json_in_lane(",
            "emit_json_in_lane_async(",
            "emit_raw_json_in_lane(",
            "emit_raw_json_in_lane_async(",
        ];

        for entry in entries.flatten() {
            let path = entry.path();
            if path.extension().and_then(|s| s.to_str()) != Some("rs") {
                continue;
            }
            if path.file_name().and_then(|s| s.to_str()) == Some("event_lanes.rs") {
                continue;
            }
            let content = std::fs::read_to_string(&path).expect("read rustbridge source");
            for needle in needles {
                let mut search_from = 0usize;
                while let Some(pos) = content[search_from..].find(needle) {
                    let after_call = search_from + pos + needle.len();
                    search_from = after_call;
                    // Find the first quoted string literal within the next 120 bytes (covers multiline calls
                    // and `emit_json_in_lane_async(EventLane::Bulk, "EVENT", ...)`).
                    let window_end = (after_call + 120).min(content.len());
                    let window = &content[after_call..window_end];
                    if let Some(q1) = window.find('"') {
                        let rest = &window[q1 + 1..];
                        if let Some(q2) = rest.find('"') {
                            let literal = &rest[..q2];
                            let is_event_const = !literal.is_empty()
                                && literal
                                    .bytes()
                                    .all(|b| b.is_ascii_uppercase() || b.is_ascii_digit() || b == b'_');
                            if is_event_const {
                                found_count += 1;
                                if !is_mapped_event(literal) {
                                    unmapped.push(format!("{}: {literal}", path.display()));
                                }
                            }
                        }
                    }
                }
            }
        }

        assert!(
            found_count >= 40,
            "expected to scan >= 40 emit calls across rustbridge/src, found {found_count}"
        );
        assert!(
            unmapped.is_empty(),
            "found unmapped event type(s) missing from EVENT_LANE_TABLE: {unmapped:?}"
        );
    }

    #[test]
    fn drain_merge_tick_drains_all_latest_keys_in_one_tick() {
        let q = EventLaneQueue::new(LaneCapacities::default());
        q.try_enqueue(EventLane::Merge, Cow::Borrowed("PRESENCE"), "a1".into(), Some("a@s"));
        q.try_enqueue(EventLane::Merge, Cow::Borrowed("PRESENCE"), "a2".into(), Some("a@s"));
        q.try_enqueue(EventLane::Merge, Cow::Borrowed("CHAT_PRESENCE"), "t1".into(), Some("a@s"));
        q.try_enqueue(EventLane::Merge, Cow::Borrowed("PRESENCE"), "b1".into(), Some("b@s"));

        let tick = q.drain_merge_tick();
        assert_eq!(tick.len(), 3);
        assert_eq!(tick[0].payload_json, "a2");
        assert_eq!(tick[1].payload_json, "t1");
        assert_eq!(tick[2].payload_json, "b1");
        assert!(q.drain_merge_tick().is_empty());
        assert_eq!(q.metrics_snapshot().merge_len, 0);
    }

    #[tokio::test(flavor = "multi_thread", worker_threads = 4)]
    async fn stress_replay_10k_events_across_all_lanes_loses_zero() {
        // Deliberately tiny capacities (16 slots per FIFO lane) to force heavy backpressure.
        let q = Arc::new(EventLaneQueue::new(LaneCapacities {
            critical: 16,
            normal: 16,
            merge_max_keys: 64,
            bulk: 16,
        }));

        const CRIT_COUNT: usize = 2_000;
        const NORM_COUNT: usize = 2_000;
        const BULK_COUNT: usize = 6_000;
        const MERGE_COUNT: usize = 1_000;

        let q_cons = Arc::clone(&q);
        let consumer = thread::spawn(move || {
            let mut crit_seen = Vec::with_capacity(CRIT_COUNT);
            let mut norm_seen = Vec::with_capacity(NORM_COUNT);
            let mut bulk_seen = Vec::with_capacity(BULK_COUNT);
            let mut merge_seen = 0usize;

            while let Some((lane, ev)) = q_cons.recv_blocking() {
                match lane {
                    EventLane::Critical => crit_seen.push(ev.payload_json),
                    EventLane::Normal => norm_seen.push(ev.payload_json),
                    EventLane::Bulk => bulk_seen.push(ev.payload_json),
                    EventLane::Merge => merge_seen += 1,
                }
            }
            (crit_seen, norm_seen, bulk_seen, merge_seen)
        });

        let q_c = Arc::clone(&q);
        let p_crit = tokio::spawn(async move {
            for i in 0..CRIT_COUNT {
                let res = q_c
                    .send(
                        EventLane::Critical,
                        Cow::Borrowed("MESSAGE_UPSERT"),
                        i.to_string(),
                        None,
                    )
                    .await;
                assert_eq!(res, EnqueueOutcome::Enqueued);
            }
        });

        let q_n = Arc::clone(&q);
        let p_norm = tokio::spawn(async move {
            for i in 0..NORM_COUNT {
                let res = q_n
                    .send(
                        EventLane::Normal,
                        Cow::Borrowed("CHAT_META_UPDATE"),
                        i.to_string(),
                        None,
                    )
                    .await;
                assert_eq!(res, EnqueueOutcome::Enqueued);
            }
        });

        let q_b = Arc::clone(&q);
        let p_bulk = tokio::spawn(async move {
            for i in 0..BULK_COUNT {
                let res = q_b
                    .send(
                        EventLane::Bulk,
                        Cow::Borrowed("HISTORY_SYNC_BATCH"),
                        i.to_string(),
                        None,
                    )
                    .await;
                assert_eq!(res, EnqueueOutcome::Enqueued);
            }
        });

        let q_m = Arc::clone(&q);
        let p_merge = tokio::spawn(async move {
            for i in 0..MERGE_COUNT {
                let key = format!("chat_{}@s.whatsapp.net", i % 10);
                let res = q_m
                    .send(
                        EventLane::Merge,
                        Cow::Borrowed("CHAT_PRESENCE"),
                        i.to_string(),
                        Some(&key),
                    )
                    .await;
                assert!(matches!(res, EnqueueOutcome::Enqueued | EnqueueOutcome::Coalesced));
            }
        });

        p_crit.await.unwrap();
        p_norm.await.unwrap();
        p_bulk.await.unwrap();
        p_merge.await.unwrap();
        q.close();

        let (crit_seen, norm_seen, bulk_seen, merge_seen) = consumer.join().unwrap();
        let snap = q.metrics_snapshot();

        assert_eq!(snap.total_dropped(), 0, "stress replay must lose 0 events: {snap:?}");
        assert!(
            snap.backpressure_waits > 0,
            "expected backpressure waits on 16-slot queue with 10,000 events"
        );
        assert_eq!(crit_seen.len(), CRIT_COUNT);
        assert_eq!(norm_seen.len(), NORM_COUNT);
        assert_eq!(bulk_seen.len(), BULK_COUNT);
        assert!(merge_seen > 0);

        // Verify strict FIFO order preserved inside every FIFO lane.
        for (i, v) in crit_seen.iter().enumerate() {
            assert_eq!(v, &i.to_string());
        }
        for (i, v) in norm_seen.iter().enumerate() {
            assert_eq!(v, &i.to_string());
        }
        for (i, v) in bulk_seen.iter().enumerate() {
            assert_eq!(v, &i.to_string());
        }
    }

    #[tokio::test]
    async fn send_await_cancellation_does_not_leak_permits() {
        let q = Arc::new(EventLaneQueue::new(LaneCapacities {
            critical: 1,
            normal: 1,
            merge_max_keys: 4,
            bulk: 1,
        }));

        // Fill the single Critical slot.
        assert_eq!(
            q.send(EventLane::Critical, Cow::Borrowed("RECEIPT"), "1".into(), None)
                .await,
            EnqueueOutcome::Enqueued
        );

        // Start a second send that blocks on backpressure, then cancel it via timeout.
        let timed = tokio::time::timeout(
            std::time::Duration::from_millis(20),
            q.send(EventLane::Critical, Cow::Borrowed("RECEIPT"), "2".into(), None),
        )
        .await;
        assert!(timed.is_err(), "second send should block while slot is full");

        // Pop the first item; permit must be cleanly returned so a third send succeeds immediately.
        let (_, popped) = q.try_recv().unwrap();
        assert_eq!(popped.payload_json, "1");

        assert_eq!(
            q.try_enqueue(EventLane::Critical, Cow::Borrowed("RECEIPT"), "3".into(), None),
            EnqueueOutcome::Enqueued
        );
    }

    #[tokio::test]
    async fn close_unblocks_waiting_async_senders() {
        let q = Arc::new(EventLaneQueue::new(LaneCapacities {
            critical: 1,
            normal: 1,
            merge_max_keys: 4,
            bulk: 1,
        }));
        assert_eq!(
            q.send(EventLane::Bulk, Cow::Borrowed("HISTORY_SYNC_BATCH"), "1".into(), None)
                .await,
            EnqueueOutcome::Enqueued
        );

        let q_waiter = Arc::clone(&q);
        let waiter = tokio::spawn(async move {
            q_waiter
                .send(EventLane::Bulk, Cow::Borrowed("HISTORY_SYNC_BATCH"), "2".into(), None)
                .await
        });

        tokio::time::sleep(std::time::Duration::from_millis(15)).await;
        q.close();

        let outcome = waiter.await.unwrap();
        assert!(matches!(
            outcome,
            EnqueueOutcome::Dropped {
                lane: EventLane::Bulk,
                ..
            }
        ));
    }
}
