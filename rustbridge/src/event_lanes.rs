//! Priority event lanes between the Rust engine and the JVM callback pump (Parts A2.1 & A2.2).
//!
//! Every bridge event type is classified in one authoritative table ([`EVENT_LANE_TABLE`]) into
//! four isolated lanes so bulk sync traffic (history sync, contact sync, avatar fetches,
//! newsletter backfill) can never starve or drop live messages or incoming calls:
//!
//! - [`EventLane::Critical`]: messages, receipts, edits, deletes, reactions, call signaling,
//!   connection/pairing lifecycle.
//! - [`EventLane::Normal`]: chat/group/contact updates, app-state changes, media status, stickers.
//! - [`EventLane::Merge`]: typing, presence, online, last seen, upload progress — coalesced in place to keep only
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
use std::sync::atomic::{AtomicBool, AtomicU64, AtomicUsize, Ordering};
use std::sync::{Condvar, Mutex};
use std::time::{Duration, Instant};

use tokio::sync::Semaphore;

/// Maximum wall-clock time spent draining `Bulk` events per round before yielding back to
/// check higher-priority lanes (`Critical`, `Normal`, `Merge`) — Part A2.3.
pub const DEFAULT_BULK_ROUND_BUDGET: Duration = Duration::from_millis(8);

/// Maximum events carried in a single JNI JSON-array crossing (Part A2.4).
pub const DEFAULT_MAX_BATCH_EVENTS: usize = 64;

/// Maximum coalesce wait for a partial Normal/Merge/Bulk batch (~1 frame at 60 Hz, Part A2.4).
pub const DEFAULT_BATCH_WINDOW: Duration = Duration::from_millis(16);

/// Short coalesce wait for a partial Critical message/receipt burst so single live texts stay snappy
/// while rapid bursts still batch cleanly.
pub const CRITICAL_BATCH_WINDOW: Duration = Duration::from_millis(4);

/// Soft byte ceiling per JNI batch so huge `HISTORY_SYNC_BATCH` payloads never stack into multi-MB strings.
pub const DEFAULT_MAX_BATCH_BYTES: usize = 512 * 1024;

/// Configuration for [`EventLaneQueue::run_batched_drain_round`] (Part A2.4).
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct BatchConfig {
    pub max_events: usize,
    pub max_bytes: usize,
    pub batch_window: Duration,
    pub critical_window: Duration,
    pub bulk_budget: Duration,
}

impl Default for BatchConfig {
    fn default() -> Self {
        Self {
            max_events: DEFAULT_MAX_BATCH_EVENTS,
            max_bytes: DEFAULT_MAX_BATCH_BYTES,
            batch_window: DEFAULT_BATCH_WINDOW,
            critical_window: CRITICAL_BATCH_WINDOW,
            bulk_budget: DEFAULT_BULK_ROUND_BUDGET,
        }
    }
}

/// Calls and pairing/connection lifecycle events flush immediately with zero batching wait.
pub fn is_immediate_flush_event(event_type: &str) -> bool {
    matches!(
        event_type,
        "CALL_INCOMING"
            | "CALL_STATE_UPDATE"
            | "CALL_VIDEO_STATE"
            | "CALL_KEYFRAME_NEEDED"
            | "CALL_TERMINATED"
            | "CALL_ACCEPTED_ELSEWHERE"
            | "CALL_NETWORK"
            | "ENGINE_READY"
            | "CONNECTION_STATE"
            | "QR"
            | "PAIR_CODE"
    )
}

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
    ("SERVER_ACK", EventLane::Critical),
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
    ("UPLOAD_PROGRESS", EventLane::Merge),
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
        | "SERVER_ACK"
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
        "PRESENCE" | "CHAT_PRESENCE" | "UPLOAD_PROGRESS" => EventLane::Merge,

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

/// Snapshot of queue depths, drop/coalesce counters, backpressure waits, drain stats, and JNI batching.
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
    pub critical_preemptions: u64,
    pub bulk_budget_yields: u64,
    pub jni_batches_sent: u64,
    pub jni_events_sent: u64,
    /// True while the app asked to hold Bulk delivery because its own sync lane is full.
    pub bulk_paused: bool,
    /// How many times the app has paused Bulk delivery.
    pub bulk_pauses: u64,
}

impl LaneMetricsSnapshot {
    pub fn total_dropped(self) -> u64 {
        self.critical_dropped + self.normal_dropped + self.merge_evicted + self.bulk_dropped
    }
}

/// Summary of one priority drain round executed by [`EventLaneQueue::run_drain_round`] or
/// [`EventLaneQueue::run_batched_drain_round`].
#[derive(Debug, Clone, Copy, Default, PartialEq, Eq)]
pub struct DrainRoundStats {
    pub critical_drained: usize,
    pub normal_drained: usize,
    pub merge_drained: usize,
    pub bulk_drained: usize,
    pub batches_delivered: usize,
    pub preempted_by_critical: bool,
    pub bulk_budget_hit: bool,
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

    fn pop_lane(&mut self, lane: EventLane) -> Option<QueuedEvent> {
        match lane {
            EventLane::Critical => self.critical.pop_front(),
            EventLane::Normal => self.normal.pop_front(),
            EventLane::Merge => {
                while let Some(key) = self.merge_order.pop_front() {
                    if let Some(ev) = self.merge_latest.remove(&key) {
                        return Some(ev);
                    }
                }
                None
            }
            EventLane::Bulk => self.bulk.pop_front(),
        }
    }

    fn pop_highest_priority(&mut self, include_bulk: bool) -> Option<(EventLane, QueuedEvent)> {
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
        if include_bulk && let Some(ev) = self.bulk.pop_front() {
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
    critical_len: AtomicUsize,
    backpressure_waits: AtomicU64,
    critical_preemptions: AtomicU64,
    bulk_budget_yields: AtomicU64,
    jni_batches_sent: AtomicU64,
    jni_events_sent: AtomicU64,
    /// Set by the app (through JNI) while its own Bulk lane is full. Bulk events stay queued here
    /// instead of blocking the single JNI pump thread, so Critical events keep flowing.
    bulk_paused: AtomicBool,
    bulk_pauses: AtomicU64,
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
            critical_len: AtomicUsize::new(0),
            backpressure_waits: AtomicU64::new(0),
            critical_preemptions: AtomicU64::new(0),
            bulk_budget_yields: AtomicU64::new(0),
            jni_batches_sent: AtomicU64::new(0),
            jni_events_sent: AtomicU64::new(0),
            bulk_paused: AtomicBool::new(false),
            bulk_pauses: AtomicU64::new(0),
            state: Mutex::new(LaneState::new(safe_caps)),
            not_empty: Condvar::new(),
        }
    }

    /// Lock-free check for pending `Critical` events so lower-priority lanes preempt immediately.
    pub fn has_critical(&self) -> bool {
        self.critical_len.load(Ordering::Acquire) > 0
    }

    /// True while the app has asked to hold Bulk delivery.
    pub fn is_bulk_paused(&self) -> bool {
        self.bulk_paused.load(Ordering::Acquire)
    }

    /// Pauses or resumes Bulk delivery to the app.
    ///
    /// The app pauses when its own bounded Bulk lane is full, instead of blocking the JNI pump
    /// thread (which would make Critical events wait behind a history batch being saved).
    /// While paused, Bulk events stay in the Rust Bulk lane, whose producers then wait through
    /// the normal backpressure path. Resuming wakes the pump if only Bulk events were pending.
    pub fn set_bulk_paused(&self, paused: bool) {
        let was_paused = self.bulk_paused.swap(paused, Ordering::AcqRel);
        if paused && !was_paused {
            self.bulk_pauses.fetch_add(1, Ordering::Relaxed);
        }
        if !paused && was_paused {
            // Take the lock so a pump that just checked "nothing deliverable" is already waiting
            // on the condvar when we notify (no lost wakeup).
            let _guard = self.state.lock().unwrap_or_else(|e| e.into_inner());
            self.not_empty.notify_all();
        }
    }

    /// Bulk is held only while paused and the queue is still open; a closing queue always drains.
    fn bulk_held(&self) -> bool {
        if !self.is_bulk_paused() {
            return false;
        }
        let guard = self.state.lock().unwrap_or_else(|e| e.into_inner());
        !guard.closed
    }

    /// Whether the pump has anything it may deliver right now. Bulk counts only when not paused
    /// (or when the queue is closing, so shutdown always drains).
    fn has_deliverable(&self, state: &LaneState) -> bool {
        !state.critical.is_empty()
            || !state.normal.is_empty()
            || !state.merge_order.is_empty()
            || (!state.bulk.is_empty() && (state.closed || !self.is_bulk_paused()))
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

        let was_idle = !self.has_deliverable(&guard);
        let event = QueuedEvent {
            event_type,
            payload_json,
        };
        match effective_lane {
            EventLane::Critical => {
                guard.critical.push_back(event);
                self.critical_len.store(guard.critical.len(), Ordering::Release);
            }
            EventLane::Normal => guard.normal.push_back(event),
            EventLane::Bulk => guard.bulk.push_back(event),
            EventLane::Merge => unreachable!(),
        }
        // Transfer permit ownership to the queued item; released when popped.
        permit.forget();

        if was_idle && self.has_deliverable(&guard) {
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

        let was_idle = !self.has_deliverable(&guard);
        let event = QueuedEvent {
            event_type,
            payload_json,
        };
        match effective_lane {
            EventLane::Critical => {
                guard.critical.push_back(event);
                self.critical_len.store(guard.critical.len(), Ordering::Release);
            }
            EventLane::Normal => guard.normal.push_back(event),
            EventLane::Bulk => guard.bulk.push_back(event),
            EventLane::Merge => unreachable!(),
        }
        permit.forget();

        if was_idle && self.has_deliverable(&guard) {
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

        let was_idle = !self.has_deliverable(&guard);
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

        if was_idle && self.has_deliverable(&guard) {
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

    fn wait_until_non_empty(&self) -> bool {
        let mut guard = self.state.lock().unwrap_or_else(|e| e.into_inner());
        loop {
            if self.has_deliverable(&guard) {
                return true;
            }
            if guard.closed {
                return false;
            }
            guard = self.not_empty.wait(guard).unwrap_or_else(|e| e.into_inner());
        }
    }

    fn wait_for_more_up_to(&self, timeout: Duration) -> bool {
        if timeout.is_zero() {
            return false;
        }
        let deadline = Instant::now() + timeout;
        let mut guard = self.state.lock().unwrap_or_else(|e| e.into_inner());
        loop {
            if self.has_deliverable(&guard) {
                return true;
            }
            if guard.closed {
                return false;
            }
            let now = Instant::now();
            if now >= deadline {
                return false;
            }
            let (next_guard, wait_res) = self
                .not_empty
                .wait_timeout(guard, deadline.saturating_duration_since(now))
                .unwrap_or_else(|e| e.into_inner());
            guard = next_guard;
            if wait_res.timed_out() {
                return self.has_deliverable(&guard);
            }
        }
    }

    fn lane_len(&self, lane: EventLane) -> usize {
        let guard = self.state.lock().unwrap_or_else(|e| e.into_inner());
        match lane {
            EventLane::Critical => guard.critical.len(),
            EventLane::Normal => guard.normal.len(),
            EventLane::Merge => guard.merge_latest.len(),
            EventLane::Bulk => guard.bulk.len(),
        }
    }

    fn pop_from_lane(&self, lane: EventLane) -> Option<QueuedEvent> {
        let popped = {
            let mut guard = self.state.lock().unwrap_or_else(|e| e.into_inner());
            let item = guard.pop_lane(lane);
            if lane == EventLane::Critical && item.is_some() {
                self.critical_len.store(guard.critical.len(), Ordering::Release);
            }
            item
        };
        if popped.is_some() {
            self.release_permit(lane);
        }
        popped
    }

    /// Blocks until at least one event is pending, then drains in strict priority order
    /// (`Critical` -> `Normal` -> `Merge` -> `Bulk` <= 8 ms) while grouping up to `cfg.max_events`
    /// (64) or `cfg.batch_window` (~16 ms) of events into a single JNI crossing (Part A2.4).
    ///
    /// Calls and pairing/connection events (`is_immediate_flush_event`) flush immediately with
    /// zero coalesce wait. Any `Critical` event arriving mid-batch preempts immediately.
    /// Returns `None` once the queue is closed and completely drained.
    pub fn run_batched_drain_round<F>(
        &self,
        cfg: BatchConfig,
        mut deliver_batch: F,
    ) -> Option<DrainRoundStats>
    where
        F: FnMut(&[QueuedEvent]),
    {
        if !self.wait_until_non_empty() {
            return None;
        }

        let max_events = cfg.max_events.max(1);
        let max_bytes = cfg.max_bytes.max(1024);
        let mut stats = DrainRoundStats::default();
        let mut batch: Vec<QueuedEvent> = Vec::with_capacity(max_events.min(64));
        let mut batch_bytes = 0usize;
        let mut batch_started: Option<Instant> = None;
        let mut has_critical_in_batch = false;
        let mut has_immediate = false;

        let flush = |batch: &mut Vec<QueuedEvent>,
                     batch_bytes: &mut usize,
                     batch_started: &mut Option<Instant>,
                     has_critical_in_batch: &mut bool,
                     has_immediate: &mut bool,
                     stats: &mut DrainRoundStats,
                     deliver_batch: &mut F| {
            if batch.is_empty() {
                return;
            }
            self.jni_batches_sent.fetch_add(1, Ordering::Relaxed);
            self.jni_events_sent
                .fetch_add(batch.len() as u64, Ordering::Relaxed);
            stats.batches_delivered += 1;
            deliver_batch(batch.as_slice());
            batch.clear();
            *batch_bytes = 0;
            *batch_started = None;
            *has_critical_in_batch = false;
            *has_immediate = false;
        };

        let push_item = |lane: EventLane,
                         ev: QueuedEvent,
                         batch: &mut Vec<QueuedEvent>,
                         batch_bytes: &mut usize,
                         batch_started: &mut Option<Instant>,
                         has_critical_in_batch: &mut bool,
                         has_immediate: &mut bool,
                         stats: &mut DrainRoundStats,
                         deliver_batch: &mut F| {
            let item_bytes = ev.event_type.len() + ev.payload_json.len() + 16;
            if !batch.is_empty() && *batch_bytes + item_bytes > max_bytes {
                flush(
                    batch,
                    batch_bytes,
                    batch_started,
                    has_critical_in_batch,
                    has_immediate,
                    stats,
                    deliver_batch,
                );
            }
            if batch_started.is_none() {
                *batch_started = Some(Instant::now());
            }
            *batch_bytes += item_bytes;
            if lane == EventLane::Critical {
                *has_critical_in_batch = true;
                if is_immediate_flush_event(ev.event_type.as_ref()) {
                    *has_immediate = true;
                }
            }
            batch.push(ev);
            if batch.len() >= max_events || *batch_bytes >= max_bytes {
                flush(
                    batch,
                    batch_bytes,
                    batch_started,
                    has_critical_in_batch,
                    has_immediate,
                    stats,
                    deliver_batch,
                );
            }
        };

        // 1. Always empty Critical first.
        while let Some(ev) = self.pop_from_lane(EventLane::Critical) {
            stats.critical_drained += 1;
            push_item(
                EventLane::Critical,
                ev,
                &mut batch,
                &mut batch_bytes,
                &mut batch_started,
                &mut has_critical_in_batch,
                &mut has_immediate,
                &mut stats,
                &mut deliver_batch,
            );
        }
        if has_immediate {
            flush(
                &mut batch,
                &mut batch_bytes,
                &mut batch_started,
                &mut has_critical_in_batch,
                &mut has_immediate,
                &mut stats,
                &mut deliver_batch,
            );
            return Some(stats);
        }

        // 2. Drain Normal snapshot; preempt immediately on Critical.
        let normal_budget = self.lane_len(EventLane::Normal);
        for _ in 0..normal_budget {
            if self.has_critical() {
                flush(
                    &mut batch,
                    &mut batch_bytes,
                    &mut batch_started,
                    &mut has_critical_in_batch,
                    &mut has_immediate,
                    &mut stats,
                    &mut deliver_batch,
                );
                stats.preempted_by_critical = true;
                self.critical_preemptions.fetch_add(1, Ordering::Relaxed);
                return Some(stats);
            }
            let Some(ev) = self.pop_from_lane(EventLane::Normal) else {
                break;
            };
            stats.normal_drained += 1;
            push_item(
                EventLane::Normal,
                ev,
                &mut batch,
                &mut batch_bytes,
                &mut batch_started,
                &mut has_critical_in_batch,
                &mut has_immediate,
                &mut stats,
                &mut deliver_batch,
            );
        }

        // 3. Drain one Merge tick; preempt immediately on Critical.
        let merge_budget = self.lane_len(EventLane::Merge);
        for _ in 0..merge_budget {
            if self.has_critical() {
                flush(
                    &mut batch,
                    &mut batch_bytes,
                    &mut batch_started,
                    &mut has_critical_in_batch,
                    &mut has_immediate,
                    &mut stats,
                    &mut deliver_batch,
                );
                stats.preempted_by_critical = true;
                self.critical_preemptions.fetch_add(1, Ordering::Relaxed);
                return Some(stats);
            }
            let Some(ev) = self.pop_from_lane(EventLane::Merge) else {
                break;
            };
            stats.merge_drained += 1;
            push_item(
                EventLane::Merge,
                ev,
                &mut batch,
                &mut batch_bytes,
                &mut batch_started,
                &mut has_critical_in_batch,
                &mut has_immediate,
                &mut stats,
                &mut deliver_batch,
            );
        }

        // Keep live Critical items from being held behind large Bulk sync payloads.
        if has_critical_in_batch && self.lane_len(EventLane::Bulk) > 0 {
            flush(
                &mut batch,
                &mut batch_bytes,
                &mut batch_started,
                &mut has_critical_in_batch,
                &mut has_immediate,
                &mut stats,
                &mut deliver_batch,
            );
        }

        // 4. Drain Bulk up to `cfg.bulk_budget` (~8 ms); preempt immediately on Critical.
        let bulk_start = Instant::now();
        loop {
            if self.bulk_held() {
                break;
            }
            if self.has_critical() {
                flush(
                    &mut batch,
                    &mut batch_bytes,
                    &mut batch_started,
                    &mut has_critical_in_batch,
                    &mut has_immediate,
                    &mut stats,
                    &mut deliver_batch,
                );
                stats.preempted_by_critical = true;
                self.critical_preemptions.fetch_add(1, Ordering::Relaxed);
                return Some(stats);
            }
            if stats.bulk_drained > 0 && bulk_start.elapsed() >= cfg.bulk_budget {
                flush(
                    &mut batch,
                    &mut batch_bytes,
                    &mut batch_started,
                    &mut has_critical_in_batch,
                    &mut has_immediate,
                    &mut stats,
                    &mut deliver_batch,
                );
                stats.bulk_budget_hit = true;
                self.bulk_budget_yields.fetch_add(1, Ordering::Relaxed);
                return Some(stats);
            }
            let Some(ev) = self.pop_from_lane(EventLane::Bulk) else {
                break;
            };
            stats.bulk_drained += 1;
            push_item(
                EventLane::Bulk,
                ev,
                &mut batch,
                &mut batch_bytes,
                &mut batch_started,
                &mut has_critical_in_batch,
                &mut has_immediate,
                &mut stats,
                &mut deliver_batch,
            );

            if self.has_critical() {
                flush(
                    &mut batch,
                    &mut batch_bytes,
                    &mut batch_started,
                    &mut has_critical_in_batch,
                    &mut has_immediate,
                    &mut stats,
                    &mut deliver_batch,
                );
                stats.preempted_by_critical = true;
                self.critical_preemptions.fetch_add(1, Ordering::Relaxed);
                return Some(stats);
            }
            if bulk_start.elapsed() >= cfg.bulk_budget {
                flush(
                    &mut batch,
                    &mut batch_bytes,
                    &mut batch_started,
                    &mut has_critical_in_batch,
                    &mut has_immediate,
                    &mut stats,
                    &mut deliver_batch,
                );
                stats.bulk_budget_hit = true;
                self.bulk_budget_yields.fetch_add(1, Ordering::Relaxed);
                return Some(stats);
            }
        }

        // 5. Coalesce trickle bursts up to `batch_window` (~16 ms, or `critical_window` for Critical)
        //    so rapid event streams ride together in one JNI call instead of crossing 1-by-1.
        while !batch.is_empty()
            && batch.len() < max_events
            && batch_bytes < max_bytes
            && !has_immediate
        {
            let window = if has_critical_in_batch {
                cfg.critical_window
            } else {
                cfg.batch_window
            };
            let Some(started) = batch_started else {
                break;
            };
            let remaining = window.saturating_sub(started.elapsed());
            if remaining.is_zero() || !self.wait_for_more_up_to(remaining) {
                break;
            }

            // If a Critical event arrived while coalescing a lower-priority batch, flush now
            // so the next round handles Critical with zero extra delay.
            if !has_critical_in_batch && self.has_critical() {
                flush(
                    &mut batch,
                    &mut batch_bytes,
                    &mut batch_started,
                    &mut has_critical_in_batch,
                    &mut has_immediate,
                    &mut stats,
                    &mut deliver_batch,
                );
                stats.preempted_by_critical = true;
                self.critical_preemptions.fetch_add(1, Ordering::Relaxed);
                return Some(stats);
            }

            // Pull newly arrived items in priority order into the current batch.
            while batch.len() < max_events && batch_bytes < max_bytes && !has_immediate {
                let Some((lane, ev)) = self.try_recv() else {
                    break;
                };
                match lane {
                    EventLane::Critical => stats.critical_drained += 1,
                    EventLane::Normal => stats.normal_drained += 1,
                    EventLane::Merge => stats.merge_drained += 1,
                    EventLane::Bulk => stats.bulk_drained += 1,
                }
                push_item(
                    lane,
                    ev,
                    &mut batch,
                    &mut batch_bytes,
                    &mut batch_started,
                    &mut has_critical_in_batch,
                    &mut has_immediate,
                    &mut stats,
                    &mut deliver_batch,
                );
            }
        }

        flush(
            &mut batch,
            &mut batch_bytes,
            &mut batch_started,
            &mut has_critical_in_batch,
            &mut has_immediate,
            &mut stats,
            &mut deliver_batch,
        );
        Some(stats)
    }

    /// Blocks until at least one event is pending in any lane, then runs one priority drain round
    /// (Part A2.3):
    ///
    /// 1. Always empties `Critical` completely first.
    /// 2. Drains pending `Normal` items, preempting immediately back to `Critical` if a `Critical`
    ///    event arrives mid-round.
    /// 3. Drains one tick of `Merge` (`HashMap<key, latest>`), preempting immediately on `Critical`.
    /// 4. Drains `Bulk` for at most `bulk_budget` (~8 ms), preempting immediately if `Critical`
    ///    receives an item so live messages never wait behind background sync.
    ///
    /// Returns `None` once the queue is closed and all lanes are empty.
    #[allow(dead_code)]
    pub fn run_drain_round<F>(
        &self,
        bulk_budget: Duration,
        mut deliver: F,
    ) -> Option<DrainRoundStats>
    where
        F: FnMut(EventLane, QueuedEvent),
    {
        if !self.wait_until_non_empty() {
            return None;
        }

        let mut stats = DrainRoundStats::default();

        // 1. Always empty Critical first.
        while let Some(ev) = self.pop_from_lane(EventLane::Critical) {
            deliver(EventLane::Critical, ev);
            stats.critical_drained += 1;
        }

        // 2. Drain Normal (bounded to the snapshot present now; preempt immediately on Critical).
        let normal_budget = self.lane_len(EventLane::Normal);
        for _ in 0..normal_budget {
            if self.has_critical() {
                stats.preempted_by_critical = true;
                self.critical_preemptions.fetch_add(1, Ordering::Relaxed);
                return Some(stats);
            }
            let Some(ev) = self.pop_from_lane(EventLane::Normal) else {
                break;
            };
            deliver(EventLane::Normal, ev);
            stats.normal_drained += 1;
        }

        // 3. Drain Merge (one tick of latest-per-key entries; preempt immediately on Critical).
        let merge_budget = self.lane_len(EventLane::Merge);
        for _ in 0..merge_budget {
            if self.has_critical() {
                stats.preempted_by_critical = true;
                self.critical_preemptions.fetch_add(1, Ordering::Relaxed);
                return Some(stats);
            }
            let Some(ev) = self.pop_from_lane(EventLane::Merge) else {
                break;
            };
            deliver(EventLane::Merge, ev);
            stats.merge_drained += 1;
        }

        // 4. Drain Bulk for at most `bulk_budget` (~8 ms) per round; preempt immediately on Critical.
        let bulk_start = Instant::now();
        loop {
            if self.bulk_held() {
                break;
            }
            if self.has_critical() {
                stats.preempted_by_critical = true;
                self.critical_preemptions.fetch_add(1, Ordering::Relaxed);
                break;
            }
            if stats.bulk_drained > 0 && bulk_start.elapsed() >= bulk_budget {
                stats.bulk_budget_hit = true;
                self.bulk_budget_yields.fetch_add(1, Ordering::Relaxed);
                break;
            }
            let Some(ev) = self.pop_from_lane(EventLane::Bulk) else {
                break;
            };
            deliver(EventLane::Bulk, ev);
            stats.bulk_drained += 1;

            if self.has_critical() {
                stats.preempted_by_critical = true;
                self.critical_preemptions.fetch_add(1, Ordering::Relaxed);
                break;
            }
            if bulk_start.elapsed() >= bulk_budget {
                stats.bulk_budget_hit = true;
                self.bulk_budget_yields.fetch_add(1, Ordering::Relaxed);
                break;
            }
        }

        Some(stats)
    }

    /// Blocks until an event is available in any lane, returning the highest-priority pending
    /// event (`Critical` > `Normal` > `Merge` > `Bulk`), or `None` once closed and drained.
    #[allow(dead_code)]
    pub fn recv_blocking(&self) -> Option<(EventLane, QueuedEvent)> {
        let popped = {
            let mut guard = self.state.lock().unwrap_or_else(|e| e.into_inner());
            loop {
                let include_bulk = guard.closed || !self.is_bulk_paused();
                if let Some(item) = guard.pop_highest_priority(include_bulk) {
                    if item.0 == EventLane::Critical {
                        self.critical_len.store(guard.critical.len(), Ordering::Release);
                    }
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
            let include_bulk = guard.closed || !self.is_bulk_paused();
            let item = guard.pop_highest_priority(include_bulk);
            if let Some((EventLane::Critical, _)) = &item {
                self.critical_len.store(guard.critical.len(), Ordering::Release);
            }
            item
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

    /// Returns a point-in-time snapshot of lane queue lengths, dropped counts, waits, and drain stats.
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
            critical_preemptions: self.critical_preemptions.load(Ordering::Relaxed),
            bulk_budget_yields: self.bulk_budget_yields.load(Ordering::Relaxed),
            jni_batches_sent: self.jni_batches_sent.load(Ordering::Relaxed),
            jni_events_sent: self.jni_events_sent.load(Ordering::Relaxed),
            bulk_paused: self.is_bulk_paused(),
            bulk_pauses: self.bulk_pauses.load(Ordering::Relaxed),
        }
    }
}

fn push_json_escaped(out: &mut String, s: &str) {
    out.push('"');
    for ch in s.chars() {
        match ch {
            '"' => out.push_str("\\\""),
            '\\' => out.push_str("\\\\"),
            '\n' => out.push_str("\\n"),
            '\r' => out.push_str("\\r"),
            '\t' => out.push_str("\\t"),
            c if (c as u32) < 0x20 => {
                use std::fmt::Write;
                let _ = write!(out, "\\u{:04x}", c as u32);
            }
            c => out.push(c),
        }
    }
    out.push('"');
}

/// Encodes a slice of queued events into a single JSON array (`[{"t":"...","p":...},...]`)
/// without re-parsing each event's already-serialized JSON payload (Part A2.4).
pub fn encode_event_batch_json(events: &[QueuedEvent]) -> String {
    if events.is_empty() {
        return "[]".to_string();
    }
    let estimated_bytes: usize = 2
        + events
            .iter()
            .map(|e| e.event_type.len() + e.payload_json.len().max(2) + 16)
            .sum::<usize>();
    let mut out = String::with_capacity(estimated_bytes);
    out.push('[');
    for (idx, ev) in events.iter().enumerate() {
        if idx > 0 {
            out.push(',');
        }
        out.push_str("{\"t\":");
        push_json_escaped(&mut out, ev.event_type.as_ref());
        out.push_str(",\"p\":");
        let payload = ev.payload_json.trim();
        if payload.is_empty() {
            out.push_str("{}");
        } else {
            out.push_str(payload);
        }
        out.push('}');
    }
    out.push(']');
    out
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

    #[test]
    fn drain_round_empties_critical_then_normal_merge_then_bulk() {
        let q = EventLaneQueue::new(LaneCapacities::default());

        // Enqueue lowest priority first to prove round order overrides arrival order.
        q.try_enqueue(EventLane::Bulk, Cow::Borrowed("HISTORY_SYNC_BATCH"), "b1".into(), None);
        q.try_enqueue(EventLane::Merge, Cow::Borrowed("PRESENCE"), "m1".into(), Some("a@s"));
        q.try_enqueue(EventLane::Merge, Cow::Borrowed("PRESENCE"), "m2".into(), Some("a@s"));
        q.try_enqueue(EventLane::Normal, Cow::Borrowed("CHAT_META_UPDATE"), "n1".into(), None);
        q.try_enqueue(EventLane::Critical, Cow::Borrowed("MESSAGE_UPSERT"), "c1".into(), None);
        q.try_enqueue(EventLane::Critical, Cow::Borrowed("RECEIPT"), "c2".into(), None);

        let mut delivered = Vec::new();
        let stats = q
            .run_drain_round(Duration::from_secs(1), |lane, ev| {
                delivered.push((lane, ev.payload_json));
            })
            .unwrap();

        assert_eq!(stats.critical_drained, 2);
        assert_eq!(stats.normal_drained, 1);
        assert_eq!(stats.merge_drained, 1);
        assert_eq!(stats.bulk_drained, 1);
        assert!(!stats.preempted_by_critical);
        assert!(!stats.bulk_budget_hit);
        assert_eq!(
            delivered,
            vec![
                (EventLane::Critical, "c1".into()),
                (EventLane::Critical, "c2".into()),
                (EventLane::Normal, "n1".into()),
                (EventLane::Merge, "m2".into()),
                (EventLane::Bulk, "b1".into()),
            ]
        );
    }

    #[test]
    fn normal_and_merge_preempt_immediately_when_critical_arrives() {
        let q = Arc::new(EventLaneQueue::new(LaneCapacities::default()));
        for i in 0..5 {
            q.try_enqueue(
                EventLane::Normal,
                Cow::Borrowed("CHAT_META_UPDATE"),
                format!("n{i}"),
                None,
            );
        }
        q.try_enqueue(EventLane::Merge, Cow::Borrowed("PRESENCE"), "m0".into(), Some("a@s"));

        // Round 1: inject a Critical message while handling the first Normal event.
        let mut round1 = Vec::new();
        let stats1 = q
            .run_drain_round(DEFAULT_BULK_ROUND_BUDGET, |lane, ev| {
                if ev.payload_json == "n0" {
                    q.try_enqueue(
                        EventLane::Critical,
                        Cow::Borrowed("MESSAGE_UPSERT"),
                        "live_msg".into(),
                        None,
                    );
                }
                round1.push((lane, ev.payload_json));
            })
            .unwrap();

        assert!(stats1.preempted_by_critical);
        assert_eq!(round1, vec![(EventLane::Normal, "n0".into())]);

        // Round 2 must deliver `live_msg` BEFORE the remaining Normal and Merge events.
        let mut round2 = Vec::new();
        let stats2 = q
            .run_drain_round(DEFAULT_BULK_ROUND_BUDGET, |lane, ev| {
                round2.push((lane, ev.payload_json));
            })
            .unwrap();

        assert_eq!(stats2.critical_drained, 1);
        assert_eq!(round2[0], (EventLane::Critical, "live_msg".into()));
        assert_eq!(round2.len(), 6); // 1 Critical + 4 remaining Normal + 1 Merge
        assert_eq!(q.metrics_snapshot().critical_preemptions, 1);
    }

    #[test]
    fn bulk_caps_at_8ms_budget_per_round_even_without_critical() {
        let q = EventLaneQueue::new(LaneCapacities::default());
        for i in 0..20 {
            q.try_enqueue(
                EventLane::Bulk,
                Cow::Borrowed("HISTORY_SYNC_BATCH"),
                format!("b{i}"),
                None,
            );
        }

        let stats = q
            .run_drain_round(DEFAULT_BULK_ROUND_BUDGET, |_lane, _ev| {
                thread::sleep(Duration::from_millis(3));
            })
            .unwrap();

        assert!(stats.bulk_budget_hit);
        assert!(
            stats.bulk_drained >= 1 && stats.bulk_drained < 20,
            "expected Bulk to yield at ~8 ms budget before draining all 20 items, drained {}",
            stats.bulk_drained
        );
        assert_eq!(q.metrics_snapshot().bulk_budget_yields, 1);
        assert_eq!(q.metrics_snapshot().bulk_len, 20 - stats.bulk_drained);
    }

    #[tokio::test(flavor = "multi_thread", worker_threads = 2)]
    async fn live_critical_message_during_bulk_sync_delivers_well_under_200ms() {
        let q = Arc::new(EventLaneQueue::new(LaneCapacities::default()));

        // Queue 80 heavy Bulk history batches (~3 ms each = ~240 ms if uncapped).
        for i in 0..80 {
            q.send(
                EventLane::Bulk,
                Cow::Borrowed("HISTORY_SYNC_BATCH"),
                format!("sync_{i}"),
                None,
            )
            .await;
        }

        let (live_tx, live_rx) = std::sync::mpsc::channel::<(Instant, usize)>();
        let q_pump = Arc::clone(&q);
        let pump = thread::spawn(move || {
            let mut bulk_delivered = 0usize;
            while q_pump
                .run_drain_round(DEFAULT_BULK_ROUND_BUDGET, |lane, ev| {
                    match lane {
                        EventLane::Bulk => {
                            thread::sleep(Duration::from_millis(3));
                            bulk_delivered += 1;
                        }
                        EventLane::Critical if ev.payload_json == "live_hello" => {
                            let _ = live_tx.send((Instant::now(), bulk_delivered));
                        }
                        _ => {}
                    }
                })
                .is_some()
            {}
            bulk_delivered
        });

        // Wait briefly so Bulk sync is actively draining, then inject a live Critical message.
        tokio::time::sleep(Duration::from_millis(10)).await;
        let sent_at = Instant::now();
        q.send(
            EventLane::Critical,
            Cow::Borrowed("MESSAGE_UPSERT"),
            "live_hello".into(),
            None,
        )
        .await;

        let (delivered_at, bulk_before_live) = live_rx
            .recv_timeout(Duration::from_secs(2))
            .expect("live Critical message must be delivered");
        let latency = delivered_at.saturating_duration_since(sent_at);

        q.close();
        let total_bulk = pump.join().unwrap();

        assert!(
            latency < Duration::from_millis(200),
            "live Critical message during Bulk sync took {:?}, expected < 200 ms",
            latency
        );
        assert!(
            bulk_before_live < 80,
            "live message should jump ahead of remaining Bulk batches (bulk_before_live={bulk_before_live})"
        );
        assert_eq!(total_bulk, 80, "all 80 Bulk batches must still complete");
        let snap = q.metrics_snapshot();
        assert_eq!(snap.total_dropped(), 0);
        assert!(snap.critical_preemptions > 0 || snap.bulk_budget_yields > 0);
    }

    #[test]
    fn encode_event_batch_json_produces_valid_json_array_for_mixed_payloads() {
        assert_eq!(encode_event_batch_json(&[]), "[]");

        let events = vec![
            QueuedEvent {
                event_type: Cow::Borrowed("MESSAGE_UPSERT"),
                payload_json: r#"{"id":"m1","text":"hi \"quoted\" {braces} \\ slash مرحبا 🎉"}"#
                    .into(),
            },
            QueuedEvent {
                event_type: Cow::Borrowed("HISTORY_SYNC_BATCH"),
                payload_json: r#"{"items":[1,2,{"nested":"[ok]"}]}"#.into(),
            },
            QueuedEvent {
                event_type: Cow::Borrowed("EMPTY_PAYLOAD"),
                payload_json: "   ".into(),
            },
        ];

        let encoded = encode_event_batch_json(&events);
        let parsed: serde_json::Value =
            serde_json::from_str(&encoded).expect("batch JSON must parse cleanly");
        let arr = parsed.as_array().expect("root must be a JSON array");
        assert_eq!(arr.len(), 3);
        assert_eq!(arr[0]["t"], "MESSAGE_UPSERT");
        assert_eq!(arr[0]["p"]["id"], "m1");
        assert_eq!(
            arr[0]["p"]["text"],
            "hi \"quoted\" {braces} \\ slash مرحبا 🎉"
        );
        assert_eq!(arr[1]["t"], "HISTORY_SYNC_BATCH");
        assert_eq!(arr[1]["p"]["items"][2]["nested"], "[ok]");
        assert_eq!(arr[2]["t"], "EMPTY_PAYLOAD");
        assert_eq!(arr[2]["p"], serde_json::json!({}));
    }

    #[tokio::test(flavor = "multi_thread", worker_threads = 2)]
    async fn batched_replay_cuts_jni_crossings_by_over_10x_with_zero_drops() {
        let q = Arc::new(EventLaneQueue::new(LaneCapacities::default()));

        // Replay 1,000 events across Critical, Normal, and Bulk lanes.
        for i in 0..200 {
            q.send(
                EventLane::Critical,
                Cow::Borrowed("MESSAGE_UPSERT"),
                format!(r#"{{"id":"c_{i}"}}"#),
                None,
            )
            .await;
        }
        for i in 0..200 {
            q.send(
                EventLane::Normal,
                Cow::Borrowed("CHAT_META_UPDATE"),
                format!(r#"{{"id":"n_{i}"}}"#),
                None,
            )
            .await;
        }
        for i in 0..600 {
            q.send(
                EventLane::Bulk,
                Cow::Borrowed("HISTORY_SYNC_BATCH"),
                format!(r#"{{"id":"b_{i}"}}"#),
                None,
            )
            .await;
        }
        q.close();

        let mut jni_calls = 0usize;
        let mut delivered_events = 0usize;
        let mut max_batch_seen = 0usize;

        while q
            .run_batched_drain_round(BatchConfig::default(), |batch| {
                jni_calls += 1;
                delivered_events += batch.len();
                max_batch_seen = max_batch_seen.max(batch.len());
                let json = encode_event_batch_json(batch);
                let parsed: serde_json::Value =
                    serde_json::from_str(&json).expect("encoded replay batch must be valid JSON");
                assert_eq!(parsed.as_array().unwrap().len(), batch.len());
            })
            .is_some()
        {}

        assert_eq!(delivered_events, 1_000, "replay must lose 0 events");
        assert!(
            max_batch_seen <= DEFAULT_MAX_BATCH_EVENTS,
            "batch size exceeded 64-event cap: {max_batch_seen}"
        );
        assert!(
            jni_calls * 10 <= delivered_events,
            "expected >= 10x reduction in JNI crossings (events={delivered_events}, jni_calls={jni_calls})"
        );
        let snap = q.metrics_snapshot();
        assert_eq!(snap.total_dropped(), 0);
        assert_eq!(snap.jni_batches_sent as usize, jni_calls);
        assert_eq!(snap.jni_events_sent as usize, delivered_events);
    }

    #[test]
    fn batched_drain_respects_64_event_and_byte_caps() {
        let q = EventLaneQueue::new(LaneCapacities::default());
        for i in 0..130 {
            q.try_enqueue(
                EventLane::Normal,
                Cow::Borrowed("CHAT_META_UPDATE"),
                format!(r#"{{"i":{i}}}"#),
                None,
            );
        }
        q.close();

        let mut sizes = Vec::new();
        while q
            .run_batched_drain_round(BatchConfig::default(), |batch| {
                sizes.push(batch.len());
            })
            .is_some()
        {}
        assert_eq!(sizes, vec![64, 64, 2]);

        // Verify byte cap splits large payloads before stacking multi-MB strings.
        let q_bytes = EventLaneQueue::new(LaneCapacities::default());
        let big_payload = format!(r#"{{"blob":"{}"}}"#, "x".repeat(600));
        for _ in 0..5 {
            q_bytes.try_enqueue(
                EventLane::Bulk,
                Cow::Borrowed("HISTORY_SYNC_BATCH"),
                big_payload.clone(),
                None,
            );
        }
        q_bytes.close();

        let cfg = BatchConfig {
            max_events: 64,
            max_bytes: 1_500,
            batch_window: Duration::from_millis(0),
            critical_window: Duration::from_millis(0),
            bulk_budget: Duration::from_secs(1),
        };
        let mut byte_batch_sizes = Vec::new();
        while q_bytes
            .run_batched_drain_round(cfg, |batch| {
                byte_batch_sizes.push(batch.len());
            })
            .is_some()
        {}
        assert_eq!(byte_batch_sizes.iter().sum::<usize>(), 5);
        assert!(
            byte_batch_sizes.iter().all(|&n| n <= 2),
            "expected byte cap to split into batches of <= 2, got {byte_batch_sizes:?}"
        );
    }

    #[tokio::test(flavor = "multi_thread", worker_threads = 2)]
    async fn batched_drain_coalesces_trickle_within_16ms_window() {
        let q = Arc::new(EventLaneQueue::new(LaneCapacities::default()));
        let q_prod = Arc::clone(&q);

        // Trickle 8 Normal events spaced ~1 ms apart (< 16 ms window).
        let producer = tokio::spawn(async move {
            for i in 0..8 {
                q_prod
                    .send(
                        EventLane::Normal,
                        Cow::Borrowed("CHAT_META_UPDATE"),
                        format!(r#"{{"i":{i}}}"#),
                        None,
                    )
                    .await;
                tokio::time::sleep(Duration::from_millis(1)).await;
            }
            tokio::time::sleep(Duration::from_millis(25)).await;
            q_prod.close();
        });

        let q_pump = Arc::clone(&q);
        let (batches, total) = thread::spawn(move || {
            let mut batches = 0usize;
            let mut total = 0usize;
            while q_pump
                .run_batched_drain_round(BatchConfig::default(), |batch| {
                    batches += 1;
                    total += batch.len();
                })
                .is_some()
            {}
            (batches, total)
        })
        .join()
        .unwrap();

        producer.await.unwrap();
        assert_eq!(total, 8);
        assert!(
            batches < total,
            "expected 16 ms coalesce window to combine trickle events (batches={batches}, total={total})"
        );
    }

    #[test]
    fn immediate_call_event_flushes_without_waiting_16ms() {
        let q = EventLaneQueue::new(LaneCapacities::default());
        q.try_enqueue(
            EventLane::Critical,
            Cow::Borrowed("CALL_INCOMING"),
            r#"{"callId":"ring-1"}"#.into(),
            None,
        );

        let cfg = BatchConfig {
            max_events: 64,
            max_bytes: DEFAULT_MAX_BATCH_BYTES,
            batch_window: Duration::from_millis(200),
            critical_window: Duration::from_millis(200),
            bulk_budget: DEFAULT_BULK_ROUND_BUDGET,
        };
        let started = Instant::now();
        let mut seen = Vec::new();
        let stats = q
            .run_batched_drain_round(cfg, |batch| {
                for ev in batch {
                    seen.push(ev.event_type.to_string());
                }
            })
            .unwrap();
        let elapsed = started.elapsed();

        assert_eq!(seen, vec!["CALL_INCOMING"]);
        assert_eq!(stats.batches_delivered, 1);
        assert!(
            elapsed < Duration::from_millis(50),
            "CALL_INCOMING waited {:?} instead of flushing immediately",
            elapsed
        );
    }

    #[tokio::test(flavor = "multi_thread", worker_threads = 2)]
    async fn critical_arrival_preempts_bulk_coalesce_wait_immediately() {
        let q = Arc::new(EventLaneQueue::new(LaneCapacities::default()));
        q.send(
            EventLane::Bulk,
            Cow::Borrowed("HISTORY_SYNC_BATCH"),
            r#"{"chunk":1}"#.into(),
            None,
        )
        .await;

        let (crit_tx, crit_rx) = std::sync::mpsc::channel::<Instant>();
        let q_pump = Arc::clone(&q);
        let cfg = BatchConfig {
            max_events: 64,
            max_bytes: DEFAULT_MAX_BATCH_BYTES,
            // Long window makes it obvious if Critical failed to wake and preempt the wait.
            batch_window: Duration::from_millis(300),
            critical_window: Duration::from_millis(2),
            bulk_budget: DEFAULT_BULK_ROUND_BUDGET,
        };
        let pump = thread::spawn(move || {
            while q_pump
                .run_batched_drain_round(cfg, |batch| {
                    for ev in batch {
                        if ev.event_type == "MESSAGE_UPSERT" {
                            let _ = crit_tx.send(Instant::now());
                        }
                    }
                })
                .is_some()
            {}
        });

        // Give the pump a moment to enter the Bulk coalesce wait, then send a Critical message.
        tokio::time::sleep(Duration::from_millis(15)).await;
        let sent_at = Instant::now();
        q.send(
            EventLane::Critical,
            Cow::Borrowed("MESSAGE_UPSERT"),
            r#"{"id":"urgent"}"#.into(),
            None,
        )
        .await;

        let delivered_at = crit_rx
            .recv_timeout(Duration::from_secs(2))
            .expect("Critical message must preempt Bulk coalesce wait");
        let latency = delivered_at.saturating_duration_since(sent_at);

        q.close();
        pump.join().unwrap();

        assert!(
            latency < Duration::from_millis(100),
            "Critical message waited {:?} behind Bulk coalesce window",
            latency
        );
        assert!(q.metrics_snapshot().critical_preemptions >= 1);
    }

    fn quick_cfg() -> BatchConfig {
        BatchConfig {
            max_events: 64,
            max_bytes: 512 * 1024,
            batch_window: Duration::from_millis(0),
            critical_window: Duration::from_millis(0),
            bulk_budget: Duration::from_secs(1),
        }
    }

    #[test]
    fn paused_bulk_is_held_while_critical_keeps_flowing() {
        let q = EventLaneQueue::new(LaneCapacities::default());
        for i in 0..3 {
            q.try_enqueue(
                EventLane::Bulk,
                Cow::Borrowed("HISTORY_SYNC_BATCH"),
                format!("{{\"i\":{i}}}"),
                None,
            );
        }
        q.set_bulk_paused(true);
        q.try_enqueue(
            EventLane::Critical,
            Cow::Borrowed("MESSAGE_UPSERT"),
            "{\"id\":\"live\"}".into(),
            None,
        );

        let mut delivered: Vec<String> = Vec::new();
        q.run_batched_drain_round(quick_cfg(), |batch| {
            delivered.extend(batch.iter().map(|e| e.event_type.to_string()));
        });
        assert_eq!(delivered, vec!["MESSAGE_UPSERT".to_string()]);
        assert_eq!(q.metrics_snapshot().bulk_len, 3);
        assert!(q.metrics_snapshot().bulk_paused);
        assert_eq!(q.metrics_snapshot().bulk_pauses, 1);

        // try_recv must not hand out Bulk while paused either.
        assert!(q.try_recv().is_none());

        q.set_bulk_paused(false);
        let mut bulk_seen = 0;
        q.run_batched_drain_round(quick_cfg(), |batch| {
            bulk_seen += batch.len();
        });
        assert_eq!(bulk_seen, 3);
        assert!(!q.metrics_snapshot().bulk_paused);
    }

    #[test]
    fn pump_waiting_with_only_paused_bulk_wakes_for_live_message_and_on_resume() {
        let q = Arc::new(EventLaneQueue::new(LaneCapacities::default()));
        q.try_enqueue(
            EventLane::Bulk,
            Cow::Borrowed("HISTORY_SYNC_BATCH"),
            "{}".into(),
            None,
        );
        q.set_bulk_paused(true);

        let (tx, rx) = std::sync::mpsc::channel::<Vec<String>>();
        let q_pump = Arc::clone(&q);
        let pump = thread::spawn(move || {
            while q_pump
                .run_batched_drain_round(quick_cfg(), |batch| {
                    let _ = tx.send(batch.iter().map(|e| e.event_type.to_string()).collect());
                })
                .is_some()
            {}
        });

        // Nothing deliverable: the pump must sleep, not spin out Bulk.
        assert!(rx.recv_timeout(Duration::from_millis(100)).is_err());

        // A live message must wake it even though Bulk was already non-empty.
        q.try_enqueue(
            EventLane::Critical,
            Cow::Borrowed("MESSAGE_UPSERT"),
            "{}".into(),
            None,
        );
        let first = rx.recv_timeout(Duration::from_secs(2)).expect("live message delivered");
        assert_eq!(first, vec!["MESSAGE_UPSERT".to_string()]);

        // Resuming wakes the pump for the held Bulk event.
        q.set_bulk_paused(false);
        let second = rx.recv_timeout(Duration::from_secs(2)).expect("bulk delivered after resume");
        assert_eq!(second, vec!["HISTORY_SYNC_BATCH".to_string()]);

        q.close();
        pump.join().unwrap();
    }

    #[test]
    fn close_drains_bulk_even_while_paused() {
        let q = EventLaneQueue::new(LaneCapacities::default());
        q.try_enqueue(
            EventLane::Bulk,
            Cow::Borrowed("HISTORY_SYNC_BATCH"),
            "{}".into(),
            None,
        );
        q.set_bulk_paused(true);
        q.close();
        let mut n = 0;
        while q
            .run_batched_drain_round(quick_cfg(), |batch| n += batch.len())
            .is_some()
        {}
        assert_eq!(n, 1);
    }
}
