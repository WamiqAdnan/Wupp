mod android_http;
mod client;
mod contacts_groups;
mod event_journal;
mod event_lanes;
mod events;
mod interactive;
mod jid_helpers;
mod jni_api;
mod messaging;
mod meta_db;
mod mobile_companion;
mod pair_code;
mod polls;
mod recipient_lid;
mod rich_response;
mod runtime;
mod scheduled;
mod upload_progress;
mod sticker_sync;
mod status_post;
mod video_rate;
mod voip;
mod voip_net;

use std::cell::Cell;
use std::sync::Once;

static LOG_INIT: Once = Once::new();

thread_local! {
    static IN_BRIDGE_LOG: Cell<bool> = const { Cell::new(false) };
}

struct DualBridgeLogger {
    android: android_logger::AndroidLogger,
}

pub(crate) fn redact_long_digits(input: &str) -> String {
    let mut out = String::with_capacity(input.len());
    let mut run = String::new();
    for ch in input.chars() {
        if ch.is_ascii_digit() {
            run.push(ch);
        } else {
            if run.len() >= 8 {
                out.push_str("<redacted:");
                out.push_str(&run.len().to_string());
                out.push_str("d>");
            } else {
                out.push_str(&run);
            }
            run.clear();
            out.push(ch);
        }
    }
    if run.len() >= 8 {
        out.push_str("<redacted:");
        out.push_str(&run.len().to_string());
        out.push_str("d>");
    } else {
        out.push_str(&run);
    }
    out
}

impl log::Log for DualBridgeLogger {
    fn enabled(&self, metadata: &log::Metadata) -> bool {
        metadata.level() <= log::Level::Info
    }

    fn log(&self, record: &log::Record) {
        if !self.enabled(record.metadata()) {
            return;
        }
        self.android.log(record);

        let level = record.level();
        let target = record.target();
        let should_forward = level <= log::Level::Warn
            || (level == log::Level::Info
                && (target.starts_with("whatsapp_rust")
                    || target.starts_with("wacore")
                    || target.starts_with("Client")
                    || target.starts_with("Socket")
                    || target.starts_with("Handshake")));
        if !should_forward {
            return;
        }
        IN_BRIDGE_LOG.with(|flag| {
            if flag.get() {
                return;
            }
            flag.set(true);
            if let Some(rt) = crate::runtime::BridgeRuntime::get() {
                let raw = format!("{}", record.args());
                let safe = redact_long_digits(&raw);
                rt.emit_log(format!("[SDK/{level}/{target}] {safe}"));
            }
            flag.set(false);
        });
    }

    fn flush(&self) {
        self.android.flush();
    }
}

pub(crate) fn init_android_logger() {
    LOG_INIT.call_once(|| {
        let android = android_logger::AndroidLogger::new(
            android_logger::Config::default()
                .with_max_level(log::LevelFilter::Info)
                .with_tag("WuppRustBridge"),
        );
        let _ = log::set_boxed_logger(Box::new(DualBridgeLogger { android }));
        log::set_max_level(log::LevelFilter::Info);
        std::panic::set_hook(Box::new(|info| {
            let loc = info
                .location()
                .map(|l| format!("{}:{}:{}", l.file(), l.line(), l.column()))
                .unwrap_or_else(|| "unknown".to_string());
            let payload = if let Some(s) = info.payload().downcast_ref::<&str>() {
                (*s).to_string()
            } else if let Some(s) = info.payload().downcast_ref::<String>() {
                s.clone()
            } else {
                "non-string panic payload".to_string()
            };
            let msg = format!("[CRASH/Rust] panic at {loc}: {}", redact_long_digits(&payload));
            log::error!("{msg}");
            if let Some(rt) = crate::runtime::BridgeRuntime::get() {
                rt.emit_log(msg);
            }
        }));
    });
}

#[cfg(test)]
mod tests {
    use super::redact_long_digits;

    #[test]
    fn redact_long_digits_masks_phone_numbers_and_lids_but_keeps_versions() {
        assert_eq!(
            redact_long_digits("pair phone=15551234567 lid=273517488016967 ver=2.26.47.72"),
            "pair phone=<redacted:11d> lid=<redacted:15d> ver=2.26.47.72"
        );
        assert_eq!(redact_long_digits("code=405 port=5222"), "code=405 port=5222");
    }
}
