//! Linking with a phone number: asks WhatsApp for the 8-character code (#797, #818).
//!
//! The request only works on a live connection that WhatsApp has already offered to link. Asking
//! too early, or after the engine had stopped, used to fail at once with "client is not
//! connected". This waits for the connection first, and asks again once if it drops midway.

use std::sync::atomic::Ordering;
use std::time::Duration;

use tokio::time::{sleep, Instant};
use whatsapp_rust::pair_code::{PairCodeError, PairCodeOptions, PairCodeRejection, PairError};

use crate::client::connect_client;
use crate::runtime::BridgeRuntime;

const READY_TIMEOUT: Duration = Duration::from_secs(20);
const READY_POLL: Duration = Duration::from_millis(100);

/// Why there is no code. The app has its own translated text for each.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum PairFailure {
    BadNumber,
    /// The engine isn't running (it stops when the QR codes run out). The app starts it again.
    EngineStopped,
    NoConnection,
    /// WhatsApp wants fewer requests. It uses the same answer for a number it can't accept.
    TooMany,
    /// Phone number linking is off for this account or mode. A QR code still works.
    NotAvailable,
    Other,
}

impl PairFailure {
    pub fn code(self) -> &'static str {
        match self {
            PairFailure::BadNumber => "PAIR_BAD_NUMBER",
            PairFailure::EngineStopped => "PAIR_ENGINE_STOPPED",
            PairFailure::NoConnection => "PAIR_NO_CONNECTION",
            PairFailure::TooMany => "PAIR_TOO_MANY",
            PairFailure::NotAvailable => "PAIR_NOT_AVAILABLE",
            PairFailure::Other => "PAIR_FAILED",
        }
    }

    fn from_rejection(rejection: PairCodeRejection) -> Self {
        match rejection {
            r if r.is_throttled() => PairFailure::TooMany,
            PairCodeRejection::FeatureNotAvailable | PairCodeRejection::Forbidden => PairFailure::NotAvailable,
            _ => PairFailure::Other,
        }
    }

    fn from_error(error: &PairError, still_connected: bool) -> Self {
        match error {
            PairError::PairCode(
                PairCodeError::PhoneNumberRequired
                | PairCodeError::PhoneNumberTooShort
                | PairCodeError::PhoneNumberNotInternational,
            ) => PairFailure::BadNumber,
            _ => match error.rejection() {
                Some(rejection) => Self::from_rejection(rejection),
                None if still_connected => PairFailure::Other,
                None => PairFailure::NoConnection,
            },
        }
    }
}

/// The digits WhatsApp expects: country code first, no leading zero.
fn international_digits(phone: &str) -> Option<String> {
    let digits: String = phone.chars().filter(char::is_ascii_digit).collect();
    (digits.len() >= 7 && !digits.starts_with('0')).then_some(digits)
}

/// Whether WhatsApp has offered to link on this connection. It answers a code request only then.
fn is_open_for_linking(socket_up: bool, stage: &str) -> bool {
    socket_up && matches!(stage, "QR_WAIT" | "PAIR_CODE_WAIT" | "QR_EXPIRED")
}

async fn wait_until_ready(runtime: &BridgeRuntime) -> Result<(), PairFailure> {
    if runtime.is_rate_limited() {
        return Err(PairFailure::TooMany);
    }
    // Skips the engine's own wait between attempts; does nothing while the connection is up.
    connect_client(runtime).await.map_err(|_| PairFailure::EngineStopped)?;
    let deadline = Instant::now() + READY_TIMEOUT;
    loop {
        if !runtime.runner_alive.load(Ordering::Acquire) {
            return Err(PairFailure::EngineStopped);
        }
        let socket_up = runtime.client_arc().is_some_and(|c| c.is_socket_connected());
        if is_open_for_linking(socket_up, runtime.handshake_stage()) {
            return Ok(());
        }
        if Instant::now() >= deadline {
            return Err(PairFailure::NoConnection);
        }
        sleep(READY_POLL).await;
    }
}

/// Returns the code to type into WhatsApp. Asking again for the same number while its code is
/// still good returns that same code, without another request.
pub async fn request(runtime: &BridgeRuntime, phone: &str) -> Result<String, PairFailure> {
    if runtime.is_android_companion() {
        return Err(PairFailure::NotAvailable);
    }
    let digits = international_digits(phone).ok_or(PairFailure::BadNumber)?;
    let mut last = PairFailure::NoConnection;
    for _ in 0..2 {
        wait_until_ready(runtime).await?;
        let client = runtime.client_arc().ok_or(PairFailure::EngineStopped)?;
        let options = PairCodeOptions {
            phone_number: digits.clone(),
            show_push_notification: true,
            custom_code: None,
            ..Default::default()
        };
        let error = match client.pair_with_code(options).await {
            Ok(code) => {
                runtime.remember_pair_code(&digits, &code);
                return Ok(code);
            }
            Err(PairError::PairCode(PairCodeError::CodeAlreadyOutstanding { .. })) => {
                if let Some(code) = runtime.pair_code_for(&digits) {
                    return Ok(code);
                }
                // A different number: the first code must stop working before a new one is made.
                client.cancel_pair_code().await;
                continue;
            }
            Err(error) => error,
        };
        let connected = client.is_socket_connected();
        last = PairFailure::from_error(&error, connected);
        runtime.emit_log(format!("[DIAG] PAIR_CODE_FAILED {} connected={connected} err={error}", last.code()));
        if last != PairFailure::NoConnection {
            break;
        }
    }
    Err(last)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn a_number_needs_its_country_code() {
        assert_eq!(international_digits("+92 300 1234567").as_deref(), Some("923001234567"));
        assert_eq!(international_digits("0300 1234567"), None);
        assert_eq!(international_digits("12345"), None);
    }

    #[test]
    fn a_code_is_asked_for_only_once_whatsapp_offered_to_link() {
        assert!(is_open_for_linking(true, "QR_WAIT"));
        assert!(is_open_for_linking(true, "PAIR_CODE_WAIT"));
        assert!(!is_open_for_linking(true, "INIT_UNLINKED"));
        assert!(!is_open_for_linking(false, "QR_WAIT"));
        assert!(!is_open_for_linking(true, "DISCONNECTED"));
    }

    #[test]
    fn failures_say_what_to_do_next() {
        let short = PairError::PairCode(PairCodeError::PhoneNumberTooShort);
        assert_eq!(PairFailure::from_error(&short, true), PairFailure::BadNumber);
        let lost = PairError::PairCode(PairCodeError::MissingPairingRef);
        assert_eq!(PairFailure::from_error(&lost, false), PairFailure::NoConnection);
        assert_eq!(PairFailure::from_error(&lost, true), PairFailure::Other);
        assert_eq!(PairFailure::from_rejection(PairCodeRejection::BadRequest), PairFailure::TooMany);
        assert_eq!(PairFailure::from_rejection(PairCodeRejection::RateOverlimit), PairFailure::TooMany);
        assert_eq!(
            PairFailure::from_rejection(PairCodeRejection::FeatureNotAvailable),
            PairFailure::NotAvailable
        );
    }
}
