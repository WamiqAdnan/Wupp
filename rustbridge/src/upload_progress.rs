//! Part A6.5: how far a photo, video or file has got in its upload, and calling it off.
//!
//! The engine uploads a whole file in one request and has no progress callback, so the bridge
//! counts the bytes as the HTTP client sends them:
//! - Standard Web accounts: [`TrackedHttp`] wraps the ureq client and feeds it the body through a
//!   [`CountingReader`], using the client's own streaming upload (the same request on the wire:
//!   same headers, same `Content-Length`, same bytes).
//! - Android Companion accounts: the body goes to Android's HTTP stack, which reports back
//!   through [`report_by_token`].
//!
//! One upload can serve several messages (the same file sent to several chats, Part A6.4), so
//! progress goes to every message waiting for it. A message's upload can be called off by its id
//! ([`cancel`]); the call sticks until [`clear_cancel`], so a send that starts later stops too.

use std::collections::HashMap;
use std::future::Future;
use std::io::Read;
use std::sync::atomic::{AtomicBool, AtomicU64, Ordering};
use std::sync::{Arc, Mutex, OnceLock, Weak};
use std::time::{Duration, Instant};

use async_trait::async_trait;
use whatsapp_rust::http::{HttpClient, HttpError, HttpRequest, HttpResponse};

use crate::runtime::BridgeRuntime;

/// The error text a called-off upload ends with. Kotlin matches on it.
pub const CANCELLED: &str = "upload cancelled";

/// Progress is sent at most this often while the percentage moves.
const REPORT_EVERY: Duration = Duration::from_millis(150);

/// A call-off is forgotten after this long, so an id never stays blocked by mistake.
const CANCEL_KEEP: Duration = Duration::from_secs(30 * 60);

/// One upload of one file, shared by every message waiting for the same bytes.
pub struct UploadTicket {
    key: String,
    token: u64,
    aborted: AtomicBool,
    last: Mutex<Option<(Instant, u32)>>,
}

tokio::task_local! {
    static CURRENT: Arc<UploadTicket>;
}

impl UploadTicket {
    /// The number Android's HTTP stack reports progress under.
    pub fn token(&self) -> u64 {
        self.token
    }

    /// Records `sent` of `total` bytes. False once the upload was given up: stop sending.
    pub fn report(&self, sent: u64, total: u64) -> bool {
        if self.aborted.load(Ordering::Acquire) {
            return false;
        }
        let now = Instant::now();
        let permille = permille(sent, total);
        let due = {
            let mut last = self.last.lock().unwrap_or_else(|e| e.into_inner());
            let due = report_due(*last, now, permille);
            if due {
                *last = Some((now, permille));
            }
            due
        };
        if due {
            emit_progress(&self.key, sent, total);
        }
        true
    }
}

/// Thousandths of the file sent, so a small step on a big file still shows.
pub fn permille(sent: u64, total: u64) -> u32 {
    if total == 0 {
        return 0;
    }
    ((sent.min(total) as u128 * 1000) / total as u128) as u32
}

/// The first report, the last one, and otherwise one each [REPORT_EVERY] while it moves.
pub fn report_due(last: Option<(Instant, u32)>, now: Instant, permille: u32) -> bool {
    match last {
        None => true,
        Some((_, prev)) if permille >= 1000 => prev < 1000,
        Some((at, prev)) => permille != prev && now.duration_since(at) >= REPORT_EVERY,
    }
}

fn tickets() -> &'static Mutex<HashMap<u64, Weak<UploadTicket>>> {
    static TICKETS: OnceLock<Mutex<HashMap<u64, Weak<UploadTicket>>>> = OnceLock::new();
    TICKETS.get_or_init(|| Mutex::new(HashMap::new()))
}

fn watchers() -> &'static Mutex<HashMap<String, Vec<String>>> {
    static WATCHERS: OnceLock<Mutex<HashMap<String, Vec<String>>>> = OnceLock::new();
    WATCHERS.get_or_init(|| Mutex::new(HashMap::new()))
}

fn cancelled_ids() -> &'static Mutex<HashMap<String, Instant>> {
    static CANCELLED_IDS: OnceLock<Mutex<HashMap<String, Instant>>> = OnceLock::new();
    CANCELLED_IDS.get_or_init(|| Mutex::new(HashMap::new()))
}

fn cancel_signal() -> &'static tokio::sync::Notify {
    static SIGNAL: OnceLock<tokio::sync::Notify> = OnceLock::new();
    SIGNAL.get_or_init(tokio::sync::Notify::new)
}

fn next_token() -> u64 {
    static NEXT: AtomicU64 = AtomicU64::new(1);
    NEXT.fetch_add(1, Ordering::Relaxed)
}

/// The upload running in this task, if any.
pub fn current() -> Option<Arc<UploadTicket>> {
    CURRENT.try_with(Arc::clone).ok()
}

/// Gives the upload up once its future is gone: finished, failed or dropped by a cancel.
struct TicketGuard(Arc<UploadTicket>);

impl Drop for TicketGuard {
    fn drop(&mut self) {
        self.0.aborted.store(true, Ordering::Release);
        tickets()
            .lock()
            .unwrap_or_else(|e| e.into_inner())
            .remove(&self.0.token);
    }
}

/// Runs `upload` (the engine's upload of the file behind `key`) with its progress counted.
pub async fn tracked<F: Future>(key: &str, upload: F) -> F::Output {
    let ticket = Arc::new(UploadTicket {
        key: key.to_string(),
        token: next_token(),
        aborted: AtomicBool::new(false),
        last: Mutex::new(None),
    });
    tickets()
        .lock()
        .unwrap_or_else(|e| e.into_inner())
        .insert(ticket.token, Arc::downgrade(&ticket));
    let _guard = TicketGuard(Arc::clone(&ticket));
    CURRENT.scope(ticket, upload).await
}

/// Android's HTTP stack reporting for the upload with this token. False: stop sending.
pub fn report_by_token(token: u64, sent: u64, total: u64) -> bool {
    let ticket = tickets()
        .lock()
        .unwrap_or_else(|e| e.into_inner())
        .get(&token)
        .and_then(Weak::upgrade);
    ticket.is_some_and(|t| t.report(sent, total))
}

/// While held, [message_id] gets the progress of the upload behind `key`.
pub struct WatchGuard {
    key: String,
    message_id: String,
}

pub fn watch(key: &str, message_id: &str) -> Option<WatchGuard> {
    let id = message_id.trim();
    if id.is_empty() {
        return None;
    }
    watchers()
        .lock()
        .unwrap_or_else(|e| e.into_inner())
        .entry(key.to_string())
        .or_default()
        .push(id.to_string());
    Some(WatchGuard {
        key: key.to_string(),
        message_id: id.to_string(),
    })
}

impl Drop for WatchGuard {
    fn drop(&mut self) {
        let mut map = watchers().lock().unwrap_or_else(|e| e.into_inner());
        if let Some(ids) = map.get_mut(&self.key) {
            if let Some(pos) = ids.iter().position(|id| *id == self.message_id) {
                ids.remove(pos);
            }
            if ids.is_empty() {
                map.remove(&self.key);
            }
        }
    }
}

fn watching(key: &str) -> Vec<String> {
    let map = watchers().lock().unwrap_or_else(|e| e.into_inner());
    let mut ids = map.get(key).cloned().unwrap_or_default();
    ids.dedup();
    ids
}

pub fn progress_payload(key: &str, ids: &[String], sent: u64, total: u64) -> serde_json::Value {
    serde_json::json!({
        "uploadKey": key,
        "ids": ids,
        "sent": sent.min(total),
        "total": total,
    })
}

fn emit_progress(key: &str, sent: u64, total: u64) {
    let ids = watching(key);
    if ids.is_empty() {
        return;
    }
    if let Some(rt) = BridgeRuntime::get() {
        rt.emit_json("UPLOAD_PROGRESS", progress_payload(key, &ids, sent, total));
    }
}

/// Calls off [message_id]'s upload, now or when it starts.
pub fn cancel(message_id: &str) {
    let id = message_id.trim();
    if id.is_empty() {
        return;
    }
    {
        let mut map = cancelled_ids().lock().unwrap_or_else(|e| e.into_inner());
        let now = Instant::now();
        map.retain(|_, at| now.duration_since(*at) < CANCEL_KEEP);
        map.insert(id.to_string(), now);
    }
    cancel_signal().notify_waiters();
}

/// [message_id] may upload again (the user tapped retry).
pub fn clear_cancel(message_id: &str) {
    cancelled_ids()
        .lock()
        .unwrap_or_else(|e| e.into_inner())
        .remove(message_id.trim());
}

pub fn is_cancelled(message_id: &str) -> bool {
    let id = message_id.trim();
    if id.is_empty() {
        return false;
    }
    cancelled_ids()
        .lock()
        .unwrap_or_else(|e| e.into_inner())
        .get(id)
        .is_some_and(|at| at.elapsed() < CANCEL_KEEP)
}

async fn until_cancelled(message_id: &str) {
    loop {
        let signal = cancel_signal().notified();
        tokio::pin!(signal);
        // Registered before the check, so a cancel in between still wakes it.
        signal.as_mut().enable();
        if is_cancelled(message_id) {
            return;
        }
        signal.await;
    }
}

/// Runs `work` unless or until [message_id]'s upload is called off; then drops it and errs with
/// [CANCELLED]. Dropping it stops the upload: the byte counter tells the HTTP client to stop.
pub async fn cancellable<T, F>(message_id: &str, work: F) -> Result<T, String>
where
    F: Future<Output = Result<T, String>>,
{
    if message_id.trim().is_empty() {
        return work.await;
    }
    if is_cancelled(message_id) {
        return Err(CANCELLED.to_string());
    }
    tokio::select! {
        biased;
        _ = until_cancelled(message_id) => Err(CANCELLED.to_string()),
        out = work => out,
    }
}

/// Feeds an upload body to the HTTP client and counts what it takes.
pub struct CountingReader<R> {
    inner: R,
    ticket: Arc<UploadTicket>,
    sent: u64,
    total: u64,
}

impl<R: Read> CountingReader<R> {
    pub fn new(inner: R, ticket: Arc<UploadTicket>, total: u64) -> Self {
        Self {
            inner,
            ticket,
            sent: 0,
            total,
        }
    }
}

fn stopped() -> std::io::Error {
    std::io::Error::other(CANCELLED)
}

impl<R: Read> Read for CountingReader<R> {
    fn read(&mut self, buf: &mut [u8]) -> std::io::Result<usize> {
        if self.ticket.aborted.load(Ordering::Acquire) {
            return Err(stopped());
        }
        let n = self.inner.read(buf)?;
        self.sent += n as u64;
        if !self.ticket.report(self.sent, self.total) {
            return Err(stopped());
        }
        Ok(n)
    }
}

/// Wraps an HTTP client that can stream an upload body, so uploads made inside [tracked] are
/// counted. Every other request, and every other method, goes straight to the wrapped client.
pub struct TrackedHttp {
    inner: Arc<dyn HttpClient>,
}

impl TrackedHttp {
    pub fn new(inner: Arc<dyn HttpClient>) -> Self {
        Self { inner }
    }
}

#[async_trait]
impl HttpClient for TrackedHttp {
    async fn execute(&self, mut request: HttpRequest) -> Result<HttpResponse, HttpError> {
        let ticket = current().filter(|_| {
            request.method == "POST"
                && request.body.as_ref().is_some_and(|b| !b.is_empty())
                && self.inner.supports_upload_streaming()
        });
        let Some(ticket) = ticket else {
            return self.inner.execute(request).await;
        };
        let body = request.body.take().unwrap_or_default();
        let total = body.len() as u64;
        let reader = CountingReader::new(std::io::Cursor::new(body), ticket, total);
        let inner = Arc::clone(&self.inner);
        tokio::task::spawn_blocking(move || inner.execute_upload(request, Box::new(reader), total))
            .await
            .map_err(|e| HttpError::adapter(JoinFailed(e.to_string())))?
    }

    fn supports_streaming(&self) -> bool {
        self.inner.supports_streaming()
    }

    fn streaming_admission(
        &self,
    ) -> Option<whatsapp_rust::wacore::runtime::BoxFuture<'_, Result<whatsapp_rust::wacore::net::StreamingRequestPermit, HttpError>>>
    {
        self.inner.streaming_admission()
    }

    fn execute_streaming(
        &self,
        request: HttpRequest,
    ) -> Result<whatsapp_rust::wacore::net::StreamingHttpResponse, HttpError> {
        self.inner.execute_streaming(request)
    }

    fn supports_async_streaming(&self) -> bool {
        self.inner.supports_async_streaming()
    }

    fn execute_async_streaming(
        &self,
        request: HttpRequest,
    ) -> Option<whatsapp_rust::wacore::runtime::BoxFuture<'_, Result<whatsapp_rust::wacore::net::AsyncStreamingHttpResponse, HttpError>>>
    {
        self.inner.execute_async_streaming(request)
    }

    fn supports_upload_streaming(&self) -> bool {
        self.inner.supports_upload_streaming()
    }

    fn execute_upload(
        &self,
        request: HttpRequest,
        body: whatsapp_rust::wacore::net::UploadBody,
        content_length: u64,
    ) -> Result<HttpResponse, HttpError> {
        self.inner.execute_upload(request, body, content_length)
    }

    fn resource_report(&self) -> Option<whatsapp_rust::wacore::stats::HttpResourceReport> {
        self.inner.resource_report()
    }
}

#[derive(Debug)]
struct JoinFailed(String);

impl std::fmt::Display for JoinFailed {
    fn fmt(&self, f: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {
        write!(f, "upload task join failed: {}", self.0)
    }
}

impl std::error::Error for JoinFailed {}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn permille_is_capped_and_safe_on_empty() {
        assert_eq!(permille(0, 0), 0);
        assert_eq!(permille(5, 10), 500);
        assert_eq!(permille(15, 10), 1000);
        assert_eq!(permille(1, 3_000_000_000), 0);
    }

    #[test]
    fn reports_first_last_and_paced_in_between() {
        let t0 = Instant::now();
        assert!(report_due(None, t0, 0));
        // Too soon, and no change.
        assert!(!report_due(Some((t0, 10)), t0 + Duration::from_millis(10), 20));
        assert!(!report_due(Some((t0, 10)), t0 + REPORT_EVERY, 10));
        assert!(report_due(Some((t0, 10)), t0 + REPORT_EVERY, 11));
        // The end always shows, once.
        assert!(report_due(Some((t0, 990)), t0, 1000));
        assert!(!report_due(Some((t0, 1000)), t0 + REPORT_EVERY, 1000));
    }

    #[test]
    fn payload_names_every_waiting_message() {
        let v = progress_payload("image:ab", &["A".into(), "B".into()], 12, 10);
        assert_eq!(v["uploadKey"], "image:ab");
        assert_eq!(v["ids"], serde_json::json!(["A", "B"]));
        assert_eq!(v["sent"], 10);
        assert_eq!(v["total"], 10);
    }

    #[test]
    fn watchers_come_and_go() {
        let key = "test:watchers";
        let a = watch(key, "W1").unwrap();
        let b = watch(key, "W2").unwrap();
        assert!(watch(key, "  ").is_none());
        assert_eq!(watching(key), vec!["W1".to_string(), "W2".to_string()]);
        drop(a);
        assert_eq!(watching(key), vec!["W2".to_string()]);
        drop(b);
        assert!(watching(key).is_empty());
    }

    #[tokio::test]
    async fn counting_reader_counts_and_stops_when_given_up() {
        let seen = tracked("test:reader", async {
            let ticket = current().expect("inside tracked");
            let mut reader = CountingReader::new(std::io::Cursor::new(vec![1u8; 100]), Arc::clone(&ticket), 100);
            let mut buf = [0u8; 40];
            assert_eq!(reader.read(&mut buf).unwrap(), 40);
            assert!(report_by_token(ticket.token(), 50, 100));
            ticket
        })
        .await;
        // Its future is gone: the upload is given up, and Android's stack is told to stop.
        assert!(!seen.report(60, 100));
        assert!(!report_by_token(seen.token(), 60, 100));
        let mut reader = CountingReader::new(std::io::Cursor::new(vec![1u8; 10]), seen, 10);
        let err = reader.read(&mut [0u8; 4]).unwrap_err();
        assert_eq!(err.to_string(), CANCELLED);
    }

    #[test]
    fn no_upload_outside_tracked() {
        assert!(current().is_none());
    }

    #[tokio::test]
    async fn cancel_stops_a_running_upload_and_one_that_starts_later() {
        let id = "CANCEL-RUNNING";
        let running = tokio::spawn(async move {
            cancellable(id, async {
                tokio::time::sleep(Duration::from_secs(30)).await;
                Ok::<_, String>(())
            })
            .await
        });
        tokio::task::yield_now().await;
        tokio::time::sleep(Duration::from_millis(20)).await;
        cancel(id);
        let out = tokio::time::timeout(Duration::from_secs(2), running)
            .await
            .expect("stops at once")
            .unwrap();
        assert_eq!(out, Err(CANCELLED.to_string()));
        // Sticky: a send that starts afterwards stops before it uploads.
        let later = cancellable(id, async { Ok::<_, String>(1) }).await;
        assert_eq!(later, Err(CANCELLED.to_string()));
        // Retry clears it.
        clear_cancel(id);
        assert_eq!(cancellable(id, async { Ok::<_, String>(2) }).await, Ok(2));
    }

    #[tokio::test]
    async fn other_messages_are_not_stopped() {
        cancel("CANCEL-OTHER-A");
        let out = cancellable("CANCEL-OTHER-B", async { Ok::<_, String>(3) }).await;
        assert_eq!(out, Ok(3));
        assert_eq!(cancellable("", async { Ok::<_, String>(4) }).await, Ok(4));
        clear_cancel("CANCEL-OTHER-A");
    }
}
