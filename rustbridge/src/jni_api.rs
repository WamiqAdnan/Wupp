use std::sync::atomic::Ordering;
use std::sync::Arc;

use jni::objects::{JByteArray, JClass, JObject, JShortArray, JString};
use jni::sys::{jboolean, jbyteArray, jdouble, jint, jlong, jstring, JNI_FALSE, JNI_TRUE};
use jni::JNIEnv;

use crate::client;
use crate::contacts_groups;
use crate::jid_helpers::parse_jid_flexible;
use crate::messaging;
use crate::meta_db::has_media_meta;
use crate::pair_code;
use crate::runtime::BridgeRuntime;

fn jstr(env: &mut JNIEnv, s: &JString) -> String {
    env.get_string(s)
        .map(|js| js.into())
        .unwrap_or_default()
}

fn new_jstr(env: &mut JNIEnv, s: &str) -> jstring {
    env.new_string(s)
        .map(|js| js.into_raw())
        .unwrap_or(std::ptr::null_mut())
}

fn throw_rt(env: &mut JNIEnv, msg: &str) {
    let _ = env.throw_new("java/lang/RuntimeException", msg);
}

fn get_rt(env: &mut JNIEnv) -> Option<Arc<BridgeRuntime>> {
    match BridgeRuntime::get() {
        Some(rt) => Some(rt),
        None => {
            throw_rt(env, "Native rustbridge not initialized (call initClient first)");
            None
        }
    }
}

fn resolve_http_bridge_class(env: &mut JNIEnv, thiz: &JObject) -> Option<jni::objects::GlobalRef> {
    // Kotlin `object Whatsbridge` declares `nativeInitClient` as a non-static external method,
    // so JNI passes `Whatsbridge.INSTANCE` (a `jobject`, NOT a `jclass`) as the 2nd argument.
    // Passing that instance directly to `call_static_method` crashes Android ART with SIGABRT/SIGSEGV
    // on the first Android-mode HTTPS call (HistorySync / media / avatar download).
    let cls = match env.find_class("com/wa/bridge/whatsbridge/Whatsbridge") {
        Ok(c) => c,
        Err(_) => {
            let _ = env.exception_clear();
            match env.get_object_class(thiz) {
                Ok(c) => c,
                Err(_) => {
                    let _ = env.exception_clear();
                    return None;
                }
            }
        }
    };
    let has_method = env
        .get_static_method_id(
            &cls,
            "executeNativeHttp",
            "(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;[B)[B",
        )
        .is_ok();
    if !has_method {
        let _ = env.exception_clear();
        log::error!(
            "Whatsbridge.executeNativeHttp static method not found; falling back to Rust HTTP"
        );
        return None;
    }
    env.new_global_ref(cls).ok()
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wa_bridge_whatsbridge_Whatsbridge_nativeInitClient<'a>(
    mut env: JNIEnv<'a>,
    thiz: JObject<'a>,
    files_dir: JString<'a>,
    callback: JObject<'a>,
) {
    crate::init_android_logger();
    let dir = jstr(&mut env, &files_dir);
    let Ok(jvm) = env.get_java_vm() else {
        throw_rt(&mut env, "failed to get JavaVM");
        return;
    };
    let Ok(cb_ref) = env.new_global_ref(callback) else {
        throw_rt(&mut env, "failed to retain callback GlobalRef");
        return;
    };
    let cls_ref = resolve_http_bridge_class(&mut env, &thiz);

    let rt = match BridgeRuntime::init_global(jvm, cb_ref) {
        Ok(rt) => rt,
        Err(e) => {
            throw_rt(&mut env, &e);
            return;
        }
    };
    if let Some(c) = cls_ref {
        rt.set_http_bridge_class(c);
    }

    if let Err(e) = rt.rt.block_on(client::init_client(Arc::clone(&rt), dir)) {
        throw_rt(&mut env, &e);
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wa_bridge_whatsbridge_Whatsbridge_nativeSetGhostPresence<'a>(
    _env: JNIEnv<'a>,
    _cls: JClass<'a>,
    enabled: jboolean,
) {
    let Some(rt) = BridgeRuntime::get() else { return };
    rt.rt
        .block_on(client::set_ghost_presence(&rt, enabled != JNI_FALSE));
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wa_bridge_whatsbridge_Whatsbridge_nativeConnectClient<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
) {
    let Some(rt) = get_rt(&mut env) else { return };
    if let Err(e) = rt.rt.block_on(client::connect_client(&rt)) {
        throw_rt(&mut env, &e);
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wa_bridge_whatsbridge_Whatsbridge_nativeDisconnectClient<'a>(
    _env: JNIEnv<'a>,
    _cls: JClass<'a>,
) {
    let Some(rt) = BridgeRuntime::get() else { return };
    rt.rt.block_on(client::disconnect_client(&rt));
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wa_bridge_whatsbridge_Whatsbridge_nativeShutdownClient<'a>(
    _env: JNIEnv<'a>,
    _cls: JClass<'a>,
) {
    let Some(rt) = BridgeRuntime::get() else { return };
    rt.rt.block_on(client::shutdown_client(&rt));
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wa_bridge_whatsbridge_Whatsbridge_nativeLogoutClient<'a>(
    _env: JNIEnv<'a>,
    _cls: JClass<'a>,
) {
    let Some(rt) = BridgeRuntime::get() else { return };
    rt.rt.block_on(client::logout_client(&rt));
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wa_bridge_whatsbridge_Whatsbridge_nativeLogoutSessionAtDir<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    session_dir: JString<'a>,
) -> jboolean {
    let Some(rt) = BridgeRuntime::get() else {
        return JNI_FALSE;
    };
    let dir = jstr(&mut env, &session_dir);
    if rt.rt.block_on(client::logout_session_at_dir(&rt, dir)) {
        JNI_TRUE
    } else {
        JNI_FALSE
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wa_bridge_whatsbridge_Whatsbridge_nativeResetSocket<'a>(
    _env: JNIEnv<'a>,
    _cls: JClass<'a>,
) {
    let Some(rt) = BridgeRuntime::get() else { return };
    rt.rt.block_on(client::reset_socket(&rt));
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wa_bridge_whatsbridge_Whatsbridge_nativeReconnectAfterNetworkSwitch<'a>(
    _env: JNIEnv<'a>,
    _cls: JClass<'a>,
) -> jboolean {
    let Some(rt) = BridgeRuntime::get() else { return JNI_FALSE };
    if rt.rt.block_on(client::reconnect_after_network_switch(&rt)) { JNI_TRUE } else { JNI_FALSE }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wa_bridge_whatsbridge_Whatsbridge_nativeReconnectForNetworkRecovery<'a>(
    _env: JNIEnv<'a>,
    _cls: JClass<'a>,
) -> jboolean {
    let Some(rt) = BridgeRuntime::get() else { return JNI_FALSE };
    if rt.rt.block_on(client::reconnect_for_network_recovery(&rt)) { JNI_TRUE } else { JNI_FALSE }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wa_bridge_whatsbridge_Whatsbridge_nativeIsLoggedIn<'a>(
    _env: JNIEnv<'a>,
    _cls: JClass<'a>,
) -> jboolean {
    let Some(rt) = BridgeRuntime::get() else { return JNI_FALSE };
    if client::is_logged_in(&rt) { JNI_TRUE } else { JNI_FALSE }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wa_bridge_whatsbridge_Whatsbridge_nativeIsConnected<'a>(
    _env: JNIEnv<'a>,
    _cls: JClass<'a>,
) -> jboolean {
    let Some(rt) = BridgeRuntime::get() else { return JNI_FALSE };
    if client::is_connected(&rt) { JNI_TRUE } else { JNI_FALSE }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wa_bridge_whatsbridge_Whatsbridge_nativeGetOwnJID<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
) -> jstring {
    let s = BridgeRuntime::get()
        .map(|rt| client::get_own_jid(&rt))
        .unwrap_or_default();
    new_jstr(&mut env, &s)
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wa_bridge_whatsbridge_Whatsbridge_nativePairWithPhoneNumber<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    phone: JString<'a>,
) -> jstring {
    let p = jstr(&mut env, &phone);
    let Some(rt) = get_rt(&mut env) else {
        return std::ptr::null_mut();
    };
    match rt.rt.block_on(pair_code::request(&rt, &p)) {
        Ok(code) => new_jstr(&mut env, &code),
        Err(e) => {
            throw_rt(&mut env, e.code());
            std::ptr::null_mut()
        }
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wa_bridge_whatsbridge_Whatsbridge_nativeGenerateMessageId<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
) -> jstring {
    let Some(rt) = get_rt(&mut env) else {
        return std::ptr::null_mut();
    };
    new_jstr(&mut env, &messaging::generate_message_id(&rt))
}

/// The app passes a negative forward count for a message that isn't a forward.
fn forward_score(value: jint) -> Option<u32> {
    u32::try_from(value).ok()
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wa_bridge_whatsbridge_Whatsbridge_nativeSendTextMessage<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    chat_jid: JString<'a>,
    text: JString<'a>,
    quoted_id: JString<'a>,
    quoted_sender: JString<'a>,
    quoted_body: JString<'a>,
    mentions_csv: JString<'a>,
    ghost_typing: jboolean,
    link_preview_json: JString<'a>,
    message_id: JString<'a>,
    forwarding_score: jint,
) -> jstring {
    let c = jstr(&mut env, &chat_jid);
    let t = jstr(&mut env, &text);
    let qid = jstr(&mut env, &quoted_id);
    let qs = jstr(&mut env, &quoted_sender);
    let qb = jstr(&mut env, &quoted_body);
    let mc = jstr(&mut env, &mentions_csv);
    let lp = jstr(&mut env, &link_preview_json);
    let mid = jstr(&mut env, &message_id);
    let Some(rt) = get_rt(&mut env) else {
        return std::ptr::null_mut();
    };
    match rt.rt.block_on(messaging::send_text_message(
        &rt,
        &c,
        &t,
        &qid,
        &qs,
        &qb,
        &mc,
        ghost_typing != JNI_FALSE,
        &lp,
        &mid,
        forward_score(forwarding_score),
    )) {
        Ok(id) => new_jstr(&mut env, &id),
        Err(e) => {
            throw_rt(&mut env, &e);
            std::ptr::null_mut()
        }
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wa_bridge_whatsbridge_Whatsbridge_nativeSendPoll<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    chat_jid: JString<'a>,
    question: JString<'a>,
    options_json: JString<'a>,
    multiple_answers: jboolean,
) -> jstring {
    let c = jstr(&mut env, &chat_jid);
    let q = jstr(&mut env, &question);
    let o = jstr(&mut env, &options_json);
    let Some(rt) = get_rt(&mut env) else {
        return std::ptr::null_mut();
    };
    match rt.rt.block_on(crate::polls::send_poll(&rt, &c, &q, &o, multiple_answers != JNI_FALSE)) {
        Ok(id) => new_jstr(&mut env, &id),
        Err(e) => {
            throw_rt(&mut env, &e);
            std::ptr::null_mut()
        }
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wa_bridge_whatsbridge_Whatsbridge_nativeVotePoll<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    poll_id: JString<'a>,
    options_json: JString<'a>,
) -> jstring {
    let p = jstr(&mut env, &poll_id);
    let o = jstr(&mut env, &options_json);
    let Some(rt) = get_rt(&mut env) else {
        return std::ptr::null_mut();
    };
    match rt.rt.block_on(crate::polls::vote_poll(&rt, &p, &o)) {
        Ok(id) => new_jstr(&mut env, &id),
        Err(e) => {
            throw_rt(&mut env, &e);
            std::ptr::null_mut()
        }
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wa_bridge_whatsbridge_Whatsbridge_nativeFindByUsername<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    username: JString<'a>,
    key: JString<'a>,
) -> jstring {
    let u = jstr(&mut env, &username);
    let k = jstr(&mut env, &key);
    let Some(rt) = get_rt(&mut env) else {
        return std::ptr::null_mut();
    };
    match rt.rt.block_on(contacts_groups::find_by_username(&rt, &u, &k)) {
        Ok(s) => new_jstr(&mut env, &s),
        Err(e) => {
            throw_rt(&mut env, &e);
            std::ptr::null_mut()
        }
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wa_bridge_whatsbridge_Whatsbridge_nativeSendContactMessage<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    chat_jid: JString<'a>,
    display_name: JString<'a>,
    vcard: JString<'a>,
    quoted_id: JString<'a>,
    quoted_sender: JString<'a>,
    quoted_body: JString<'a>,
    message_id: JString<'a>,
    forwarding_score: jint,
) -> jstring {
    let c = jstr(&mut env, &chat_jid);
    let dn = jstr(&mut env, &display_name);
    let vc = jstr(&mut env, &vcard);
    let qid = jstr(&mut env, &quoted_id);
    let qs = jstr(&mut env, &quoted_sender);
    let qb = jstr(&mut env, &quoted_body);
    let mid = jstr(&mut env, &message_id);
    let Some(rt) = get_rt(&mut env) else {
        return std::ptr::null_mut();
    };
    match rt.rt.block_on(messaging::send_contact_message(
        &rt,
        &c,
        &dn,
        &vc,
        &qid,
        &qs,
        &qb,
        &mid,
        forward_score(forwarding_score),
    )) {
        Ok(id) => new_jstr(&mut env, &id),
        Err(e) => {
            throw_rt(&mut env, &e);
            std::ptr::null_mut()
        }
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wa_bridge_whatsbridge_Whatsbridge_nativeSendLocationMessage<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    chat_jid: JString<'a>,
    latitude: jdouble,
    longitude: jdouble,
    name: JString<'a>,
    address: JString<'a>,
    url: JString<'a>,
    quoted_id: JString<'a>,
    quoted_sender: JString<'a>,
    quoted_body: JString<'a>,
    message_id: JString<'a>,
    forwarding_score: jint,
) -> jstring {
    let c = jstr(&mut env, &chat_jid);
    let nm = jstr(&mut env, &name);
    let addr = jstr(&mut env, &address);
    let u = jstr(&mut env, &url);
    let qid = jstr(&mut env, &quoted_id);
    let qs = jstr(&mut env, &quoted_sender);
    let qb = jstr(&mut env, &quoted_body);
    let mid = jstr(&mut env, &message_id);
    let Some(rt) = get_rt(&mut env) else {
        return std::ptr::null_mut();
    };
    match rt.rt.block_on(messaging::send_location_message(
        &rt,
        &c,
        latitude as f64,
        longitude as f64,
        &nm,
        &addr,
        &u,
        &qid,
        &qs,
        &qb,
        &mid,
        forward_score(forwarding_score),
    )) {
        Ok(id) => new_jstr(&mut env, &id),
        Err(e) => {
            throw_rt(&mut env, &e);
            std::ptr::null_mut()
        }
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wa_bridge_whatsbridge_Whatsbridge_nativeSendMediaMessage<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    chat_jid: JString<'a>,
    file_path: JString<'a>,
    mime_type: JString<'a>,
    caption: JString<'a>,
    quality_mode: JString<'a>,
    is_voice_note: jboolean,
    duration_sec: jint,
    waveform_csv: JString<'a>,
    quoted_id: JString<'a>,
    quoted_sender: JString<'a>,
    quoted_body: JString<'a>,
    message_id: JString<'a>,
    forwarding_score: jint,
    reuse_media_id: JString<'a>,
) -> jstring {
    let c = jstr(&mut env, &chat_jid);
    let fp = jstr(&mut env, &file_path);
    let mime = jstr(&mut env, &mime_type);
    let cap = jstr(&mut env, &caption);
    let qmode = jstr(&mut env, &quality_mode);
    let wf = jstr(&mut env, &waveform_csv);
    let qid = jstr(&mut env, &quoted_id);
    let qs = jstr(&mut env, &quoted_sender);
    let qb = jstr(&mut env, &quoted_body);
    let mid = jstr(&mut env, &message_id);
    let reuse = jstr(&mut env, &reuse_media_id);
    let Some(rt) = get_rt(&mut env) else {
        return std::ptr::null_mut();
    };
    match rt.rt.block_on(messaging::send_media_message(
        &rt,
        &c,
        &fp,
        &mime,
        &cap,
        &qmode,
        is_voice_note != JNI_FALSE,
        duration_sec,
        &wf,
        false,
        &qid,
        &qs,
        &qb,
        &mid,
        forward_score(forwarding_score),
        &reuse,
    )) {
        Ok(id) => new_jstr(&mut env, &id),
        Err(e) => {
            throw_rt(&mut env, &e);
            std::ptr::null_mut()
        }
    }
}

/// Part A4.3: uploads a file for its message before the message's turn. True when uploaded.
#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wa_bridge_whatsbridge_Whatsbridge_nativePreUploadMedia<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    message_id: JString<'a>,
    file_path: JString<'a>,
    mime_type: JString<'a>,
    caption: JString<'a>,
    quality_mode: JString<'a>,
    is_voice_note: jboolean,
) -> jboolean {
    let mid = jstr(&mut env, &message_id);
    let fp = jstr(&mut env, &file_path);
    let mime = jstr(&mut env, &mime_type);
    let cap = jstr(&mut env, &caption);
    let qmode = jstr(&mut env, &quality_mode);
    let Some(rt) = get_rt(&mut env) else {
        return JNI_FALSE;
    };
    match rt.rt.block_on(messaging::pre_upload_media(
        &rt,
        &mid,
        &fp,
        &mime,
        &cap,
        &qmode,
        is_voice_note != JNI_FALSE,
    )) {
        Ok(()) => JNI_TRUE,
        Err(e) => {
            log::warn!("pre-upload for {mid} failed, its send will upload: {e}");
            JNI_FALSE
        }
    }
}

/// Forgets a pre-upload whose message won't be sent.
#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wa_bridge_whatsbridge_Whatsbridge_nativeDropPreUpload<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    message_id: JString<'a>,
) {
    let mid = jstr(&mut env, &message_id);
    messaging::drop_pre_upload(&mid);
}

/// Part A6.5: the user tapped X on a photo, video or file that is uploading. Stops its upload
/// now, or when it starts, until [nativeClearUploadCancel].
#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wa_bridge_whatsbridge_Whatsbridge_nativeCancelUpload<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    message_id: JString<'a>,
) {
    let mid = jstr(&mut env, &message_id);
    crate::upload_progress::cancel(&mid);
}

/// Part A6.5: the user tapped retry; the message may upload again.
#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wa_bridge_whatsbridge_Whatsbridge_nativeClearUploadCancel<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    message_id: JString<'a>,
) {
    let mid = jstr(&mut env, &message_id);
    crate::upload_progress::clear_cancel(&mid);
}

/// Part A6.5: Android's HTTP stack reporting an upload's bytes. False tells it to stop.
#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wa_bridge_whatsbridge_Whatsbridge_nativeUploadProgress<'a>(
    _env: JNIEnv<'a>,
    _cls: JClass<'a>,
    token: jlong,
    sent: jlong,
    total: jlong,
) -> jboolean {
    let keep_going =
        crate::upload_progress::report_by_token(token as u64, sent.max(0) as u64, total.max(0) as u64);
    if keep_going { JNI_TRUE } else { JNI_FALSE }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wa_bridge_whatsbridge_Whatsbridge_nativeSendGifMessage<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    chat_jid: JString<'a>,
    file_path: JString<'a>,
    caption: JString<'a>,
    duration_sec: jint,
) -> jstring {
    let c = jstr(&mut env, &chat_jid);
    let fp = jstr(&mut env, &file_path);
    let cap = jstr(&mut env, &caption);
    let Some(rt) = get_rt(&mut env) else {
        return std::ptr::null_mut();
    };
    match rt.rt.block_on(messaging::send_media_message(
        &rt,
        &c,
        &fp,
        "video/mp4",
        &cap,
        "gif",
        false,
        duration_sec,
        "",
        true,
        "",
        "",
        "",
        "",
        None,
        "",
    )) {
        Ok(id) => new_jstr(&mut env, &id),
        Err(e) => {
            throw_rt(&mut env, &e);
            std::ptr::null_mut()
        }
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wa_bridge_whatsbridge_Whatsbridge_nativeEditMessage<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    chat_jid: JString<'a>,
    msg_id: JString<'a>,
    new_text: JString<'a>,
) {
    let c = jstr(&mut env, &chat_jid);
    let mid = jstr(&mut env, &msg_id);
    let nt = jstr(&mut env, &new_text);
    let Some(rt) = get_rt(&mut env) else { return };
    if let Err(e) = rt.rt.block_on(messaging::edit_message(&rt, &c, &mid, &nt)) {
        throw_rt(&mut env, &e);
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wa_bridge_whatsbridge_Whatsbridge_nativeRevokeMessage<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    chat_jid: JString<'a>,
    msg_id: JString<'a>,
) {
    let c = jstr(&mut env, &chat_jid);
    let mid = jstr(&mut env, &msg_id);
    let Some(rt) = get_rt(&mut env) else { return };
    if let Err(e) = rt.rt.block_on(messaging::revoke_message(&rt, &c, &mid)) {
        throw_rt(&mut env, &e);
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wa_bridge_whatsbridge_Whatsbridge_nativeDeleteChatRemote<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    chat_jid: JString<'a>,
    last_msg_id: JString<'a>,
    last_from_me: jboolean,
    _last_participant: JString<'a>,
    last_ts_ms: jlong,
    delete_media: jboolean,
) {
    let c = jstr(&mut env, &chat_jid);
    let mid = jstr(&mut env, &last_msg_id);
    let Some(rt) = get_rt(&mut env) else { return };
    if let Err(e) = rt.rt.block_on(messaging::delete_chat_remote(
        &rt,
        &c,
        &mid,
        last_from_me != JNI_FALSE,
        last_ts_ms,
        delete_media != JNI_FALSE,
    )) {
        throw_rt(&mut env, &e);
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wa_bridge_whatsbridge_Whatsbridge_nativePinChat<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    chat_jid: JString<'a>,
    pinned: jboolean,
) {
    let c = jstr(&mut env, &chat_jid);
    let Some(rt) = get_rt(&mut env) else { return };
    if let Err(e) = rt
        .rt
        .block_on(messaging::set_chat_pin_remote(&rt, &c, pinned != JNI_FALSE))
    {
        throw_rt(&mut env, &e);
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wa_bridge_whatsbridge_Whatsbridge_nativeMuteChat<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    chat_jid: JString<'a>,
    muted: jboolean,
) {
    let c = jstr(&mut env, &chat_jid);
    let Some(rt) = get_rt(&mut env) else { return };
    if let Err(e) = rt
        .rt
        .block_on(messaging::set_chat_mute_remote(&rt, &c, muted != JNI_FALSE))
    {
        throw_rt(&mut env, &e);
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wa_bridge_whatsbridge_Whatsbridge_nativeArchiveChat<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    chat_jid: JString<'a>,
    archived: jboolean,
) {
    let c = jstr(&mut env, &chat_jid);
    let Some(rt) = get_rt(&mut env) else { return };
    if let Err(e) = rt
        .rt
        .block_on(messaging::set_chat_archive_remote(&rt, &c, archived != JNI_FALSE))
    {
        throw_rt(&mut env, &e);
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wa_bridge_whatsbridge_Whatsbridge_nativeMarkReadManual<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    chat_jid: JString<'a>,
    sender_jid: JString<'a>,
    msg_ids_csv: JString<'a>,
) {
    let c = jstr(&mut env, &chat_jid);
    let s = jstr(&mut env, &sender_jid);
    let m = jstr(&mut env, &msg_ids_csv);
    let Some(rt) = get_rt(&mut env) else { return };
    if let Err(e) = rt.rt.block_on(messaging::mark_read_manual(&rt, &c, &s, &m)) {
        throw_rt(&mut env, &e);
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wa_bridge_whatsbridge_Whatsbridge_nativeSendPlayedReceiptManual<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    chat_jid: JString<'a>,
    sender_jid: JString<'a>,
    msg_id: JString<'a>,
) {
    let c = jstr(&mut env, &chat_jid);
    let s = jstr(&mut env, &sender_jid);
    let m = jstr(&mut env, &msg_id);
    let Some(rt) = get_rt(&mut env) else { return };
    if let Err(e) = rt.rt.block_on(messaging::send_played_receipt_manual(&rt, &c, &s, &m)) {
        throw_rt(&mut env, &e);
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wa_bridge_whatsbridge_Whatsbridge_nativeSendChatPresenceManual<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    chat_jid: JString<'a>,
    state: JString<'a>,
    media: JString<'a>,
    blocked_by_ghost: jboolean,
) {
    let c = jstr(&mut env, &chat_jid);
    let st = jstr(&mut env, &state);
    let md = jstr(&mut env, &media);
    let Some(rt) = get_rt(&mut env) else { return };
    if let Err(e) = rt.rt.block_on(messaging::send_chat_presence_manual(
        &rt,
        &c,
        &st,
        &md,
        blocked_by_ghost != JNI_FALSE,
    )) {
        throw_rt(&mut env, &e);
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wa_bridge_whatsbridge_Whatsbridge_nativeSubscribeContactPresence<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    jid_str: JString<'a>,
) {
    let js = jstr(&mut env, &jid_str);
    let Some(rt) = get_rt(&mut env) else { return };
    let res = rt.rt.block_on(async {
        let client = rt
            .client_arc()
            .ok_or_else(|| "client not connected".to_string())?;
        let jid = parse_jid_flexible(&js)?;
        client
            .presence()
            .subscribe(jid)
            .await
            .map_err(|e| format!("subscribe presence failed: {e}"))
    });
    if let Err(e) = res {
        throw_rt(&mut env, &e);
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wa_bridge_whatsbridge_Whatsbridge_nativeResolveParticipantNamesJson<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    jids_csv: JString<'a>,
) -> jstring {
    let csv = jstr(&mut env, &jids_csv);
    let out = match BridgeRuntime::get() {
        Some(rt) => rt.rt.block_on(contacts_groups::resolve_participant_names_json(&rt, &csv)),
        None => "{}".to_string(),
    };
    new_jstr(&mut env, &out)
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wa_bridge_whatsbridge_Whatsbridge_nativeResolveLocalDmAliasesJson<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    jids_csv: JString<'a>,
) -> jstring {
    let csv = jstr(&mut env, &jids_csv);
    let out = match BridgeRuntime::get() {
        Some(rt) => rt.rt.block_on(contacts_groups::resolve_local_dm_aliases_json(&rt, &csv)),
        None => "{}".to_string(),
    };
    new_jstr(&mut env, &out)
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wa_bridge_whatsbridge_Whatsbridge_nativeGetGroupParticipantsJson<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    group_jid: JString<'a>,
) -> jstring {
    let gj = jstr(&mut env, &group_jid);
    let out = match BridgeRuntime::get() {
        Some(rt) => rt.rt.block_on(contacts_groups::get_group_participants_json(&rt, &gj)),
        None => "[]".to_string(),
    };
    new_jstr(&mut env, &out)
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wa_bridge_whatsbridge_Whatsbridge_nativeGetCachedGroupParticipantsJson<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    group_jid: JString<'a>,
) -> jstring {
    let gj = jstr(&mut env, &group_jid);
    let out = match BridgeRuntime::get() {
        Some(rt) => rt.rt.block_on(contacts_groups::get_cached_group_participants_json(&rt, &gj)),
        None => "[]".to_string(),
    };
    new_jstr(&mut env, &out)
}

/// Whether the bridge is still working on this download (including waiting for its turn).
#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wa_bridge_whatsbridge_Whatsbridge_nativeIsMediaDownloadInFlight<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    msg_id: JString<'a>,
) -> jboolean {
    let mid = jstr(&mut env, &msg_id);
    let Some(rt) = BridgeRuntime::get() else { return JNI_FALSE };
    if rt.is_download_in_flight(&mid) { JNI_TRUE } else { JNI_FALSE }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wa_bridge_whatsbridge_Whatsbridge_nativeHasCachedMediaMeta<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    msg_id: JString<'a>,
) -> jboolean {
    let mid = jstr(&mut env, &msg_id);
    let Some(rt) = BridgeRuntime::get() else { return JNI_FALSE };
    let Some(shared) = rt.shared_db_arc() else { return JNI_FALSE };
    if rt.rt.block_on(has_media_meta(&shared, &mid)) {
        JNI_TRUE
    } else {
        JNI_FALSE
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wa_bridge_whatsbridge_Whatsbridge_nativeRequestMediaDownload<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    chat_jid: JString<'a>,
    sender_jid: JString<'a>,
    msg_id: JString<'a>,
    ts_ms: jlong,
) {
    let c = jstr(&mut env, &chat_jid);
    let s = jstr(&mut env, &sender_jid);
    let mid = jstr(&mut env, &msg_id);
    let Some(rt) = get_rt(&mut env) else { return };
    if let Err(e) = rt
        .rt
        .block_on(messaging::request_media_download(&rt, &c, &s, &mid, ts_ms as i64))
    {
        throw_rt(&mut env, &e);
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wa_bridge_whatsbridge_Whatsbridge_nativeRequestGroupHistoryBackfill<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    chat_jid: JString<'a>,
    anchor_id: JString<'a>,
    anchor_from_me: jboolean,
    anchor_ts_ms: jlong,
) {
    let c = jstr(&mut env, &chat_jid);
    let aid = jstr(&mut env, &anchor_id);
    let Some(rt) = get_rt(&mut env) else { return };
    let rt_clone = Arc::clone(&rt);
    rt.rt.spawn(messaging::request_group_history_backfill(
        rt_clone,
        c,
        aid,
        anchor_from_me != JNI_FALSE,
        anchor_ts_ms as i64,
    ));
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wa_bridge_whatsbridge_Whatsbridge_nativeSetAutoDownloadPolicy<'a>(
    _env: JNIEnv<'a>,
    _cls: JClass<'a>,
    photo: jboolean,
    audio: jboolean,
    video: jboolean,
    doc: jboolean,
    voice_notes: jboolean,
) {
    let Some(rt) = BridgeRuntime::get() else { return };
    rt.allow_ptt.store(voice_notes != JNI_FALSE, Ordering::Relaxed);
    rt.allow_photo.store(photo != JNI_FALSE, Ordering::Relaxed);
    rt.allow_audio.store(audio != JNI_FALSE, Ordering::Relaxed);
    rt.allow_video.store(video != JNI_FALSE, Ordering::Relaxed);
    rt.allow_doc.store(doc != JNI_FALSE, Ordering::Relaxed);
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wa_bridge_whatsbridge_Whatsbridge_nativeSetChatAutoDownload<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    chat_jid: JString<'a>,
    mask: jint,
) {
    let jid = jstr(&mut env, &chat_jid);
    let Some(rt) = BridgeRuntime::get() else { return };
    rt.set_chat_auto_download(&jid, mask);
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wa_bridge_whatsbridge_Whatsbridge_nativeSetPerChatAutoDownloadJson<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    json_str: JString<'a>,
) {
    let s = jstr(&mut env, &json_str);
    let Some(rt) = BridgeRuntime::get() else { return };
    rt.set_per_chat_auto_download_json(&s);
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wa_bridge_whatsbridge_Whatsbridge_nativeVerifyNumbersOnWhatsApp<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    phones_csv: JString<'a>,
) -> jstring {
    let csv = jstr(&mut env, &phones_csv);
    let Some(rt) = get_rt(&mut env) else {
        return std::ptr::null_mut();
    };
    match rt.rt.block_on(contacts_groups::verify_numbers_on_whatsapp(&rt, &csv)) {
        Ok(s) => new_jstr(&mut env, &s),
        Err(e) => {
            throw_rt(&mut env, &e);
            std::ptr::null_mut()
        }
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wa_bridge_whatsbridge_Whatsbridge_nativeSyncContactsAndAvatars<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    filter_csv: JString<'a>,
) {
    let csv = jstr(&mut env, &filter_csv);
    let Some(rt) = BridgeRuntime::get() else { return };
    let rt_sync = Arc::clone(&rt);
    rt.rt.spawn(async move {
        contacts_groups::sync_contacts_and_avatars(rt_sync, &csv).await;
    });
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wa_bridge_whatsbridge_Whatsbridge_nativeFetchNewsletterMessages<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    nl_jid: JString<'a>,
) {
    let nj = jstr(&mut env, &nl_jid);
    let Some(rt) = BridgeRuntime::get() else { return };
    let rt_nl = Arc::clone(&rt);
    rt.rt.spawn(async move {
        contacts_groups::fetch_newsletter_messages(rt_nl, &nj).await;
    });
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wa_bridge_whatsbridge_Whatsbridge_nativeFetchGroupLockState<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    group_jid: JString<'a>,
) -> jboolean {
    let gj = jstr(&mut env, &group_jid);
    let Some(rt) = get_rt(&mut env) else { return JNI_FALSE };
    match rt.rt.block_on(contacts_groups::fetch_group_lock_state(&rt, &gj)) {
        Ok(Some(true)) => JNI_TRUE,
        // Not locked, or the check was skipped (cooldown or rate limit): the stored state stands.
        Ok(_) => JNI_FALSE,
        Err(e) => {
            throw_rt(&mut env, &e);
            JNI_FALSE
        }
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wa_bridge_whatsbridge_Whatsbridge_nativeGetGroupInfoJson<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    group_jid: JString<'a>,
) -> jstring {
    let gj = jstr(&mut env, &group_jid);
    let Some(rt) = get_rt(&mut env) else {
        return std::ptr::null_mut();
    };
    match rt.rt.block_on(contacts_groups::get_group_info_json(&rt, &gj)) {
        Ok(s) => new_jstr(&mut env, &s),
        Err(e) => {
            throw_rt(&mut env, &e);
            std::ptr::null_mut()
        }
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wa_bridge_whatsbridge_Whatsbridge_nativeFetchFullProfilePicture<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    jid_str: JString<'a>,
) -> jstring {
    let js = jstr(&mut env, &jid_str);
    let Some(rt) = get_rt(&mut env) else {
        return std::ptr::null_mut();
    };
    let res = rt.rt.block_on(async {
        let jid = parse_jid_flexible(&js)?;
        contacts_groups::fetch_and_cache_avatar_if_needed(&rt, &jid, true).await
    });
    match res {
        Ok(path) => new_jstr(&mut env, &path),
        Err(e) => {
            throw_rt(&mut env, &e);
            std::ptr::null_mut()
        }
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wa_bridge_whatsbridge_Whatsbridge_nativeToggleNewsletterMute<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    nl_jid: JString<'a>,
    muted: jboolean,
) {
    let nj = jstr(&mut env, &nl_jid);
    let Some(rt) = get_rt(&mut env) else { return };
    if let Err(e) = rt
        .rt
        .block_on(contacts_groups::toggle_newsletter_mute(&rt, &nj, muted != JNI_FALSE))
    {
        throw_rt(&mut env, &e);
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wa_bridge_whatsbridge_Whatsbridge_nativeSendReaction<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    chat_jid: JString<'a>,
    target_id: JString<'a>,
    sender_jid: JString<'a>,
    from_me: jboolean,
    emoji: JString<'a>,
) {
    let c = jstr(&mut env, &chat_jid);
    let tid = jstr(&mut env, &target_id);
    let s = jstr(&mut env, &sender_jid);
    let em = jstr(&mut env, &emoji);
    let Some(rt) = get_rt(&mut env) else { return };
    if let Err(e) = rt.rt.block_on(messaging::send_reaction(
        &rt,
        &c,
        &tid,
        &s,
        from_me != JNI_FALSE,
        &em,
    )) {
        throw_rt(&mut env, &e);
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wa_bridge_whatsbridge_Whatsbridge_nativeSendStatusReply<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    author_jid: JString<'a>,
    status_id: JString<'a>,
    reply_text: JString<'a>,
    status_type: JString<'a>,
    status_caption: JString<'a>,
    ghost_typing: jboolean,
) -> jstring {
    let a = jstr(&mut env, &author_jid);
    let sid = jstr(&mut env, &status_id);
    let txt = jstr(&mut env, &reply_text);
    let st = jstr(&mut env, &status_type);
    let cap = jstr(&mut env, &status_caption);
    let Some(rt) = get_rt(&mut env) else {
        return std::ptr::null_mut();
    };
    match rt.rt.block_on(messaging::send_status_reply(
        &rt,
        &a,
        &sid,
        &txt,
        &st,
        &cap,
        ghost_typing != JNI_FALSE,
    )) {
        Ok(id) => new_jstr(&mut env, &id),
        Err(e) => {
            throw_rt(&mut env, &e);
            std::ptr::null_mut()
        }
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wa_bridge_whatsbridge_Whatsbridge_nativeDownloadSyncedFavoriteSticker<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    sticker_id: JString<'a>,
) -> jstring {
    let id = jstr(&mut env, &sticker_id);
    let Some(rt) = get_rt(&mut env) else {
        return std::ptr::null_mut();
    };
    match rt
        .rt
        .block_on(crate::sticker_sync::download_synced_favorite(&rt, &id))
    {
        Ok(path) => new_jstr(&mut env, &path),
        Err(e) => {
            throw_rt(&mut env, &e);
            std::ptr::null_mut()
        }
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wa_bridge_whatsbridge_Whatsbridge_nativeSendStatusReaction<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    author_jid: JString<'a>,
    status_id: JString<'a>,
    emoji: JString<'a>,
) {
    let a = jstr(&mut env, &author_jid);
    let sid = jstr(&mut env, &status_id);
    let em = jstr(&mut env, &emoji);
    let Some(rt) = get_rt(&mut env) else { return };
    if let Err(e) = rt
        .rt
        .block_on(messaging::send_status_reaction(&rt, &a, &sid, &em))
    {
        throw_rt(&mut env, &e);
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wa_bridge_whatsbridge_Whatsbridge_nativePinChatMessage<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    chat_jid: JString<'a>,
    msg_id: JString<'a>,
    from_me: jboolean,
    sender_jid: JString<'a>,
    duration_secs: jlong,
    is_unpin: jboolean,
) {
    let c = jstr(&mut env, &chat_jid);
    let mid = jstr(&mut env, &msg_id);
    let s = jstr(&mut env, &sender_jid);
    let Some(rt) = get_rt(&mut env) else { return };
    if let Err(e) = rt.rt.block_on(messaging::pin_chat_message(
        &rt,
        &c,
        &mid,
        from_me != JNI_FALSE,
        &s,
        duration_secs,
        is_unpin != JNI_FALSE,
    )) {
        throw_rt(&mut env, &e);
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wa_bridge_whatsbridge_Whatsbridge_nativeGetOwnProfileJson<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
) -> jstring {
    let Some(rt) = get_rt(&mut env) else {
        return std::ptr::null_mut();
    };
    match rt.rt.block_on(contacts_groups::get_own_profile_json(&rt)) {
        Ok(s) => new_jstr(&mut env, &s),
        Err(e) => {
            throw_rt(&mut env, &e);
            std::ptr::null_mut()
        }
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wa_bridge_whatsbridge_Whatsbridge_nativeSetOwnPushName<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    name: JString<'a>,
) {
    let n = jstr(&mut env, &name);
    let Some(rt) = get_rt(&mut env) else { return };
    if let Err(e) = rt.rt.block_on(contacts_groups::set_own_push_name(&rt, &n)) {
        throw_rt(&mut env, &e);
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wa_bridge_whatsbridge_Whatsbridge_nativeSetOwnAbout<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    about: JString<'a>,
) {
    let ab = jstr(&mut env, &about);
    let Some(rt) = get_rt(&mut env) else { return };
    if let Err(e) = rt.rt.block_on(contacts_groups::set_own_about(&rt, &ab)) {
        throw_rt(&mut env, &e);
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wa_bridge_whatsbridge_Whatsbridge_nativeGetAccountPrivacySettingsJson<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
) -> jstring {
    let Some(rt) = get_rt(&mut env) else {
        return std::ptr::null_mut();
    };
    match rt
        .rt
        .block_on(contacts_groups::get_account_privacy_settings_json(&rt))
    {
        Ok(s) => new_jstr(&mut env, &s),
        Err(e) => {
            throw_rt(&mut env, &e);
            std::ptr::null_mut()
        }
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wa_bridge_whatsbridge_Whatsbridge_nativeSetAccountPrivacySetting<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    category: JString<'a>,
    value: JString<'a>,
) -> jstring {
    let cat = jstr(&mut env, &category);
    let val = jstr(&mut env, &value);
    let Some(rt) = get_rt(&mut env) else {
        return std::ptr::null_mut();
    };
    match rt
        .rt
        .block_on(contacts_groups::set_account_privacy_setting(&rt, &cat, &val))
    {
        Ok(s) => new_jstr(&mut env, &s),
        Err(e) => {
            throw_rt(&mut env, &e);
            std::ptr::null_mut()
        }
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wa_bridge_whatsbridge_Whatsbridge_nativeSetDefaultDisappearingTimerSec<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    seconds: jlong,
) {
    let Some(rt) = get_rt(&mut env) else { return };
    if let Err(e) = rt
        .rt
        .block_on(contacts_groups::set_default_disappearing_timer_sec(&rt, seconds))
    {
        throw_rt(&mut env, &e);
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wa_bridge_whatsbridge_Whatsbridge_nativeGetBlocklistJson<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
) -> jstring {
    let Some(rt) = get_rt(&mut env) else {
        return std::ptr::null_mut();
    };
    match rt.rt.block_on(contacts_groups::get_blocklist_json(&rt)) {
        Ok(s) => new_jstr(&mut env, &s),
        Err(e) => {
            throw_rt(&mut env, &e);
            std::ptr::null_mut()
        }
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wa_bridge_whatsbridge_Whatsbridge_nativeSetContactBlocked<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    jid_str: JString<'a>,
    blocked: jboolean,
) {
    let js = jstr(&mut env, &jid_str);
    let Some(rt) = get_rt(&mut env) else { return };
    if let Err(e) = rt
        .rt
        .block_on(contacts_groups::set_contact_blocked(&rt, &js, blocked != JNI_FALSE))
    {
        throw_rt(&mut env, &e);
    }
}

// ── Native VoIP Calls & Media JNI ────────────────────────────────────────

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wa_bridge_whatsbridge_Whatsbridge_nativeRejectCall<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    from_jid: JString<'a>,
    call_id: JString<'a>,
) {
    let fj = jstr(&mut env, &from_jid);
    let cid = jstr(&mut env, &call_id);
    let Some(rt) = get_rt(&mut env) else { return };
    if let Err(e) = rt.rt.block_on(rt.voip.reject_call(&rt, &fj, &cid)) {
        throw_rt(&mut env, &e);
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wa_bridge_whatsbridge_Whatsbridge_nativeStartOutgoingCall<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    peer_jid: JString<'a>,
    is_video: jboolean,
    is_group: jboolean,
) -> jstring {
    let pj = jstr(&mut env, &peer_jid);
    let Some(rt) = get_rt(&mut env) else {
        return std::ptr::null_mut();
    };
    match rt.rt.block_on(rt.voip.start_outgoing_call(
        &rt,
        &pj,
        is_video != JNI_FALSE,
        is_group != JNI_FALSE,
    )) {
        Ok(cid) => new_jstr(&mut env, &cid),
        Err(e) => {
            throw_rt(&mut env, &e);
            std::ptr::null_mut()
        }
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wa_bridge_whatsbridge_Whatsbridge_nativeAcceptIncomingCall<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    call_id: JString<'a>,
    with_video: jboolean,
) -> jstring {
    let cid = jstr(&mut env, &call_id);
    let Some(rt) = get_rt(&mut env) else {
        return std::ptr::null_mut();
    };
    match rt
        .rt
        .block_on(rt.voip.accept_incoming_call(&rt, &cid, with_video != JNI_FALSE))
    {
        Ok(id) => new_jstr(&mut env, &id),
        Err(e) => {
            throw_rt(&mut env, &e);
            std::ptr::null_mut()
        }
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wa_bridge_whatsbridge_Whatsbridge_nativeTerminateCall<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    call_id: JString<'a>,
) {
    let cid = jstr(&mut env, &call_id);
    let Some(rt) = BridgeRuntime::get() else { return };
    rt.rt.block_on(rt.voip.terminate_call(&cid));
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wa_bridge_whatsbridge_Whatsbridge_nativeSetCallMuted<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    call_id: JString<'a>,
    muted: jboolean,
) {
    let cid = jstr(&mut env, &call_id);
    let Some(rt) = get_rt(&mut env) else { return };
    if let Err(e) = rt.rt.block_on(rt.voip.set_muted(&cid, muted != JNI_FALSE)) {
        throw_rt(&mut env, &e);
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wa_bridge_whatsbridge_Whatsbridge_nativeSetCallVideoEnabled<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    call_id: JString<'a>,
    enabled: jboolean,
) {
    let cid = jstr(&mut env, &call_id);
    let Some(rt) = get_rt(&mut env) else { return };
    if let Err(e) = rt
        .rt
        .block_on(rt.voip.set_video_enabled(&cid, enabled != JNI_FALSE))
    {
        throw_rt(&mut env, &e);
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wa_bridge_whatsbridge_Whatsbridge_nativeSetCallVideoOrientation<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    call_id: JString<'a>,
    orientation: jint,
) {
    let cid = jstr(&mut env, &call_id);
    let Some(rt) = get_rt(&mut env) else { return };
    if let Err(e) = rt
        .rt
        .block_on(rt.voip.set_video_orientation(&cid, orientation.clamp(0, 3) as u8))
    {
        throw_rt(&mut env, &e);
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wa_bridge_whatsbridge_Whatsbridge_nativeRequestPeerKeyframe<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    call_id: JString<'a>,
) {
    let cid = jstr(&mut env, &call_id);
    let Some(rt) = BridgeRuntime::get() else { return };
    rt.voip.request_peer_keyframe(&cid);
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wa_bridge_whatsbridge_Whatsbridge_nativePushVoipAudioCapture<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    call_id: JString<'a>,
    samples: JShortArray<'a>,
) -> jint {
    let cid = jstr(&mut env, &call_id);
    let Some(rt) = BridgeRuntime::get() else { return -1 };
    let Ok(len) = env.get_array_length(&samples) else {
        return -1;
    };
    let mut buf = vec![0i16; len as usize];
    if env.get_short_array_region(&samples, 0, &mut buf).is_err() {
        return -1;
    }
    rt.voip.push_audio_capture(&cid, &buf)
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wa_bridge_whatsbridge_Whatsbridge_nativePullVoipAudioPlayout<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    call_id: JString<'a>,
    out_samples: JShortArray<'a>,
) -> jint {
    let cid = jstr(&mut env, &call_id);
    let Some(rt) = BridgeRuntime::get() else { return -1 };
    let Ok(len) = env.get_array_length(&out_samples) else {
        return -1;
    };
    let mut buf = vec![0i16; len as usize];
    let n = rt.voip.pull_audio_playout(&rt, &cid, &mut buf);
    if n > 0 {
        let _ = env.set_short_array_region(&out_samples, 0, &buf[..(n as usize)]);
    }
    n
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wa_bridge_whatsbridge_Whatsbridge_nativePushVoipVideoAu<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    call_id: JString<'a>,
    data: JByteArray<'a>,
    timestamp_90k: jlong,
) -> jint {
    let cid = jstr(&mut env, &call_id);
    let Some(rt) = BridgeRuntime::get() else { return -1 };
    let Ok(bytes) = env.convert_byte_array(&data) else {
        return -1;
    };
    rt.voip.push_video_au(&cid, bytes, timestamp_90k as u32)
}

/// The bitrate the call's video encoder should run at now, from the peer's reports. The app passes
/// the top rate its encoder was opened with. `-1` when there is no such call.
#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wa_bridge_whatsbridge_Whatsbridge_nativeVoipVideoTargetBitrate<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    call_id: JString<'a>,
    encoder_max_bps: jint,
) -> jint {
    let cid = jstr(&mut env, &call_id);
    let Some(rt) = BridgeRuntime::get() else { return -1 };
    rt.voip
        .video_target_bitrate(&cid, u32::try_from(encoder_max_bps).unwrap_or(0))
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wa_bridge_whatsbridge_Whatsbridge_nativePullVoipVideoFrame<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    call_id: JString<'a>,
) -> jbyteArray {
    let cid = jstr(&mut env, &call_id);
    let Some(rt) = BridgeRuntime::get() else {
        return std::ptr::null_mut();
    };
    let Some(packet) = rt.voip.pull_video_frame(&rt, &cid) else {
        return std::ptr::null_mut();
    };
    env.byte_array_from_slice(&packet)
        .map(|arr| arr.into_raw())
        .unwrap_or(std::ptr::null_mut())
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wa_bridge_whatsbridge_Whatsbridge_nativeResolveInviteLink<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    kind: JString<'a>,
    code: JString<'a>,
) -> jstring {
    let k = jstr(&mut env, &kind);
    let c = jstr(&mut env, &code);
    let Some(rt) = get_rt(&mut env) else {
        return std::ptr::null_mut();
    };
    match rt.rt.block_on(contacts_groups::resolve_invite_link_json(&rt, &k, &c)) {
        Ok(s) => new_jstr(&mut env, &s),
        Err(e) => {
            throw_rt(&mut env, &e);
            std::ptr::null_mut()
        }
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wa_bridge_whatsbridge_Whatsbridge_nativeJoinInvite<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    kind: JString<'a>,
    target: JString<'a>,
) -> jstring {
    let k = jstr(&mut env, &kind);
    let t = jstr(&mut env, &target);
    let Some(rt) = get_rt(&mut env) else {
        return std::ptr::null_mut();
    };
    match rt.rt.block_on(contacts_groups::join_invite_json(&rt, &k, &t)) {
        Ok(s) => new_jstr(&mut env, &s),
        Err(e) => {
            throw_rt(&mut env, &e);
            std::ptr::null_mut()
        }
    }
}

/// Asks our own phone for older messages in one chat, like "load older messages" on WhatsApp
/// Web (#428). Only runs when the user taps the button. The messages come back later as a
/// normal history sync batch.
#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wa_bridge_whatsbridge_Whatsbridge_nativeRequestOlderMessages<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    chat_jid: JString<'a>,
    oldest_msg_id: JString<'a>,
    oldest_from_me: jboolean,
    oldest_ts_ms: jlong,
    count: jint,
) {
    let chat = jstr(&mut env, &chat_jid);
    let oldest_id = jstr(&mut env, &oldest_msg_id);
    let Some(rt) = get_rt(&mut env) else { return };
    let res = rt.rt.block_on(async {
        if oldest_id.is_empty() {
            return Err("no oldest message".to_string());
        }
        let client = rt
            .client_arc()
            .ok_or_else(|| "client not connected".to_string())?;
        let jid = parse_jid_flexible(&chat)?;
        client
            .fetch_message_history(
                &jid,
                &oldest_id,
                oldest_from_me != JNI_FALSE,
                oldest_ts_ms,
                count.clamp(1, 50),
            )
            .await
            .map(|_| ())
            .map_err(|e| format!("older messages request failed: {e}"))
    });
    if let Err(e) = res {
        throw_rt(&mut env, &e);
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wa_bridge_whatsbridge_Whatsbridge_nativeSetOutboundMediaMeta<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    file_path: JString<'a>,
    width: jint,
    height: jint,
    thumbnail_path: JString<'a>,
    album_parent_id: JString<'a>,
    album_image_count: jint,
    album_video_count: jint,
) {
    let fp = jstr(&mut env, &file_path);
    let tp = jstr(&mut env, &thumbnail_path);
    let album = jstr(&mut env, &album_parent_id);
    if fp.is_empty() {
        return;
    }
    // Small JPEG written by the app; skip anything unexpectedly large.
    let thumb = if tp.is_empty() {
        Vec::new()
    } else {
        std::fs::read(&tp).ok().filter(|b| b.len() <= 200 * 1024).unwrap_or_default()
    };
    messaging::set_outbound_media_meta(
        &fp,
        messaging::OutboundMediaMeta {
            width: width.max(0) as u32,
            height: height.max(0) as u32,
            jpeg_thumbnail: thumb,
            album_parent_id: album,
            album_image_count: album_image_count.max(0) as u32,
            album_video_count: album_video_count.max(0) as u32,
        },
    );
}

/// What the app knows about message [quoted_id] (its kind, length, file name, place, contact
/// card or poll), for the quote of a reply to it. Kept for later replies too. Bad JSON is ignored:
/// the reply then quotes it from the bridge's own details or as text, as before.
#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wa_bridge_whatsbridge_Whatsbridge_nativeSetQuoteHint<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    quoted_id: JString<'a>,
    hint_json: JString<'a>,
) {
    let id = jstr(&mut env, &quoted_id);
    let json = jstr(&mut env, &hint_json);
    if let Some(hint) = messaging::QuoteHint::from_json(&json) {
        messaging::set_quote_hint(&id, hint);
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wa_bridge_whatsbridge_Whatsbridge_nativeSetOutboundStickerSound<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    sticker_path: JString<'a>,
    audio_path: JString<'a>,
    audio_mime: JString<'a>,
    duration_sec: jint,
) {
    let sp = jstr(&mut env, &sticker_path);
    let ap = jstr(&mut env, &audio_path);
    let am = jstr(&mut env, &audio_mime);
    if sp.is_empty() || ap.is_empty() {
        return;
    }
    messaging::set_outbound_sticker_sound(
        &sp,
        messaging::PendingStickerSound {
            audio_path: ap,
            mime_type: am,
            duration_sec: duration_sec.max(0) as u32,
        },
    );
}

/// Posts a status from Wupp (#496). Returns {"id", "recipients"} JSON, or throws with an
/// error code (see `status_post::ERR_*`) the app turns into a plain message.
#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wa_bridge_whatsbridge_Whatsbridge_nativePostStatus<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    kind: JString<'a>,
    text: JString<'a>,
    background_argb: jint,
    font_type: jint,
    file_path: JString<'a>,
    caption: JString<'a>,
    duration_sec: jint,
) -> jstring {
    let kind = jstr(&mut env, &kind);
    let text = jstr(&mut env, &text);
    let file_path = jstr(&mut env, &file_path);
    let caption = jstr(&mut env, &caption);
    let Some(rt) = get_rt(&mut env) else {
        return std::ptr::null_mut();
    };
    match rt.rt.block_on(crate::status_post::post_status(
        &rt,
        &kind,
        &text,
        background_argb as u32,
        font_type,
        &file_path,
        &caption,
        duration_sec,
    )) {
        Ok(json) => new_jstr(&mut env, &json),
        Err(e) => {
            throw_rt(&mut env, &e);
            std::ptr::null_mut()
        }
    }
}

/// Returns JSON counters for the Rust 4-lane event queue (dropped, coalesced, backpressure waits,
/// and current queue lengths) for the Diagnostics report (A2.2).
#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wa_bridge_whatsbridge_Whatsbridge_nativeGetEventLaneStatsJson<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
) -> jstring {
    let Some(rt) = BridgeRuntime::get() else {
        return new_jstr(&mut env, "");
    };
    let json = rt.event_lane_stats_json();
    new_jstr(&mut env, &json)
}

/// Called by the app when its own bounded Bulk event lane fills up (`true`) or has room again
/// (`false`). While paused, the JNI pump keeps delivering Critical/Normal/Merge events and leaves
/// Bulk sync events queued in Rust, instead of blocking on the app's full Bulk lane.
#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wa_bridge_whatsbridge_Whatsbridge_nativeSetBulkDeliveryPaused<'a>(
    _env: JNIEnv<'a>,
    _cls: JClass<'a>,
    paused: jboolean,
) {
    let Some(rt) = BridgeRuntime::get() else { return };
    rt.set_bulk_delivery_paused(paused != JNI_FALSE);
}

/// Acknowledges durable journal event sequence numbers ONLY AFTER Kotlin has committed them to
/// Room (Part A2.9). Unacknowledged events replay cleanly on the next startup after a process kill.
#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wa_bridge_whatsbridge_Whatsbridge_nativeAckBridgeEvents<'a>(
    env: JNIEnv<'a>,
    _cls: JClass<'a>,
    seqs: jni::objects::JLongArray<'a>,
) {
    let Some(rt) = BridgeRuntime::get() else { return };
    let Ok(len) = env.get_array_length(&seqs) else { return };
    if len <= 0 {
        return;
    }
    let mut buf = vec![0i64; len as usize];
    if env.get_long_array_region(&seqs, 0, &mut buf).is_ok() {
        rt.ack_journal_events(buf);
    }
}
