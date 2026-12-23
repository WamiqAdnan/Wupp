//! WhatsApp knows a person by a hidden ID (their LID) next to their phone number, and its own apps
//! keep one chat per person by using the LID. These helpers make sure Wupp has it when it matters.

use std::collections::BTreeSet;
use std::future::Future;
use std::time::Duration;

use tokio::sync::Mutex;
use whatsapp_rust::client::Client;
use whatsapp_rust::wacore_binary::Jid;

use crate::contacts_groups::resolve_dm_chat_pair_local;
use crate::jid_helpers::parse_jid_flexible;
use crate::runtime::BridgeRuntime;

const LOOKUP_TRIES: u32 = 2;
const LOOKUP_TIMEOUT: Duration = Duration::from_secs(6);
const LOOKUP_RETRY_PAUSE: Duration = Duration::from_secs(1);

/// Numbers WhatsApp answered for without giving a LID, so they aren't asked about on every send.
/// Held during a lookup, so several messages to someone new share one.
static NUMBERS_WITHOUT_LID: Mutex<BTreeSet<String>> = Mutex::const_new(BTreeSet::new());

/// Finds a new person's LID before the first message to them goes out. Without it that message is
/// sent to the bare number and the next ones to the LID, and the official app then shows them as
/// two chats. Asks once per person; if WhatsApp doesn't answer, the message still goes out.
pub async fn learn_recipient_lid(client: &Client, to: &Jid) {
    if !to.is_pn() || has_lid(client, to).await {
        return;
    }
    let mut without_lid = NUMBERS_WITHOUT_LID.lock().await;
    if without_lid.contains(to.user.as_str()) || has_lid(client, to).await {
        return;
    }
    let person = to.to_non_ad();
    let answered = ask_until_answered(|| async {
        client.is_logged_in() && client.contacts().is_on_whatsapp(std::slice::from_ref(&person)).await.is_ok()
    })
    .await;
    if answered && !has_lid(client, to).await {
        without_lid.insert(to.user.to_string());
    }
}

async fn has_lid(client: &Client, to: &Jid) -> bool {
    matches!(client.get_lid_pn_entry(to).await, Ok(Some(_)))
}

/// True once `ask` got an answer, false when every try failed or timed out.
async fn ask_until_answered<F, Fut>(mut ask: F) -> bool
where
    F: FnMut() -> Fut,
    Fut: Future<Output = bool>,
{
    for attempt in 0..LOOKUP_TRIES {
        if attempt > 0 {
            tokio::time::sleep(LOOKUP_RETRY_PAUSE).await;
        }
        if matches!(tokio::time::timeout(LOOKUP_TIMEOUT, ask()).await, Ok(true)) {
            return true;
        }
    }
    false
}

/// The address WhatsApp's own apps file a chat under when they sync a change to it: the person's
/// LID when this phone knows it, else the chat as it is. No request.
pub async fn synced_chat_jid(runtime: &BridgeRuntime, chat: Jid) -> Jid {
    if !chat.is_pn() {
        return chat;
    }
    let (_, alt) = resolve_dm_chat_pair_local(runtime, &chat.to_non_ad_string(), &[]).await;
    if !alt.ends_with("@lid") {
        return chat;
    }
    parse_jid_flexible(&alt).unwrap_or(chat)
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::sync::atomic::{AtomicU32, Ordering};

    async fn tries_until(answers_on: u32) -> (bool, u32) {
        let asked = AtomicU32::new(0);
        let answered = ask_until_answered(|| async { asked.fetch_add(1, Ordering::SeqCst) + 1 == answers_on }).await;
        (answered, asked.load(Ordering::SeqCst))
    }

    #[tokio::test]
    async fn an_answer_ends_the_lookup() {
        assert_eq!(tries_until(1).await, (true, 1));
    }

    #[tokio::test]
    async fn a_failed_lookup_is_tried_once_more() {
        assert_eq!(tries_until(2).await, (true, 2));
    }

    #[tokio::test]
    async fn a_lookup_that_keeps_failing_gives_up() {
        assert_eq!(tries_until(u32::MAX).await, (false, LOOKUP_TRIES));
    }
}
