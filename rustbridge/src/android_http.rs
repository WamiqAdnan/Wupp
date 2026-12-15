use std::sync::Arc;

use async_trait::async_trait;
use whatsapp_rust::http::{HttpClient, HttpError, HttpRequest, HttpResponse};

use crate::runtime::BridgeRuntime;

/// `whatsapp-rust` HTTP adapter that routes Android Companion media & CDN HTTPS traffic
/// through Android's native `HttpURLConnection` (Conscrypt / BoringSSL) so TLS fingerprints
/// match Android natively. Standard Web accounts stay on `UreqHttpClient`.
pub struct AndroidNativeHttpClient {
    runtime: Arc<BridgeRuntime>,
}

impl AndroidNativeHttpClient {
    pub fn new(runtime: Arc<BridgeRuntime>) -> Self {
        Self { runtime }
    }
}

#[derive(Debug)]
struct AndroidHttpError(String);

impl std::fmt::Display for AndroidHttpError {
    fn fmt(&self, f: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {
        f.write_str(&self.0)
    }
}

impl std::error::Error for AndroidHttpError {}

#[async_trait]
impl HttpClient for AndroidNativeHttpClient {
    async fn execute(&self, request: HttpRequest) -> Result<HttpResponse, HttpError> {
        let rt = Arc::clone(&self.runtime);
        let headers_json = serde_json::to_string(&request.headers)
            .map_err(|e| HttpError::adapter(AndroidHttpError(format!("header serialize: {e}"))))?;
        let method = request.method;
        let url = request.url;
        let body = request.body;
        // Part A6.5: a media upload reports how far it is, and stops when it's called off.
        let upload_token = crate::upload_progress::current()
            .filter(|_| method == "POST" && body.as_ref().is_some_and(|b| !b.is_empty()))
            .map(|ticket| ticket.token());

        let res = tokio::task::spawn_blocking(move || {
            rt.execute_android_http(&method, &url, &headers_json, body.as_deref(), upload_token)
        })
        .await
        .map_err(|e| HttpError::adapter(AndroidHttpError(format!("HTTP task join failed: {e}"))))?;

        match res {
            Ok((status, bytes)) => Ok(HttpResponse::new(status, bytes)),
            Err((true, msg)) => Err(HttpError::timeout(AndroidHttpError(msg))),
            Err((false, msg)) => Err(HttpError::adapter(AndroidHttpError(msg))),
        }
    }
}
