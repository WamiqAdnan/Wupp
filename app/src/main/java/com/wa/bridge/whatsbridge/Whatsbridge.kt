package com.wa.bridge.whatsbridge

import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * Kotlin JNI singleton binding directly to `libwhatsbridge_rs.so` (`whatsapp-rust` + native VoIP).
 *
 * Public methods carry `@JvmStatic` so both direct Kotlin call sites and existing reflection-based
 * helpers inside `WaRealtimeService` resolve without extra wrappers.
 */
object Whatsbridge {
    @Volatile
    var isNativeLoaded: Boolean = false
        private set

    @Volatile
    var nativeLoadError: Throwable? = null
        private set

    init {
        try {
            System.loadLibrary("whatsbridge_rs")
            isNativeLoaded = true
        } catch (t: Throwable) {
            nativeLoadError = t
            isNativeLoaded = false
            android.util.Log.e("Whatsbridge", "Failed to load native library whatsbridge_rs: ${t.message}", t)
        }
    }

    @JvmStatic
    fun initClient(filesDir: String, callback: NativeBridgeCallback) =
        nativeInitClient(
            filesDir,
            callback as? NativeBridgeCallbackAdapter ?: NativeBridgeCallbackAdapter(callback)
        )

    /**
     * Executes an HTTPS/HTTP request using Android's native Conscrypt/BoringSSL TLS stack.
     * Used only when an account is running in Android Companion mode (Web accounts stay on ureq).
     * Returns `[hi, lo, ...body]` where `((hi & 0xFF) << 8) | (lo & 0xFF)` is the HTTP status code,
     * `0xFFFF` indicates a socket timeout (body = UTF-8 error), and `0x0000` indicates another error.
     */
    @JvmStatic
    fun executeNativeHttp(
        method: String,
        url: String,
        headersJson: String,
        body: ByteArray?
    ): ByteArray = executeNativeRequest(method, url, headersJson, body, uploadToken = null)

    /**
     * Part A6.5: [executeNativeHttp] for a media upload. Reports the bytes sent under
     * [uploadToken] so the bubble shows how far it is, and stops when the bridge says the upload
     * was called off.
     */
    @JvmStatic
    fun executeNativeUpload(
        method: String,
        url: String,
        headersJson: String,
        body: ByteArray?,
        uploadToken: Long
    ): ByteArray = executeNativeRequest(method, url, headersJson, body, uploadToken)

    private fun executeNativeRequest(
        method: String,
        url: String,
        headersJson: String,
        body: ByteArray?,
        uploadToken: Long?
    ): ByteArray {
        val maxBodyBytes = 64 * 1024 * 1024
        return try {
            val reqBuilder = okhttp3.Request.Builder()
                .url(url)
                .cacheControl(okhttp3.CacheControl.FORCE_NETWORK)
            var contentTypeHeader: String? = null
            for ((k, v) in com.wa.beastclient.core.network.WuppHttpClient.parseHeadersJson(headersJson)) {
                if (k.equals("Content-Type", ignoreCase = true)) {
                    contentTypeHeader = v
                }
                reqBuilder.header(k, v)
            }
            val upperMethod = method.uppercase(java.util.Locale.ROOT)
            val requestBody = when {
                body != null && uploadToken != null -> ProgressRequestBody(
                    body,
                    contentTypeHeader?.toMediaTypeOrNull()
                ) { sent, total -> isNativeLoaded && nativeUploadProgress(uploadToken, sent, total) }
                body != null -> body.toRequestBody(contentTypeHeader?.toMediaTypeOrNull())
                upperMethod in setOf("POST", "PUT", "PATCH") -> ByteArray(0).toRequestBody(null)
                else -> null
            }
            reqBuilder.method(upperMethod, requestBody)

            com.wa.beastclient.core.network.WuppHttpClient.nativeBridgeClient
                .newCall(reqBuilder.build())
                .execute()
                .use { response ->
                    val status = response.code
                    val out = java.io.ByteArrayOutputStream()
                    out.write((status ushr 8) and 0xFF)
                    out.write(status and 0xFF)
                    response.body.byteStream().use { input ->
                        val buf = ByteArray(16 * 1024)
                        var total = 0
                        while (true) {
                            val n = input.read(buf)
                            if (n <= 0) break
                            total += n
                            if (total > maxBodyBytes) {
                                throw java.io.IOException("HTTP response exceeded $maxBodyBytes bytes")
                            }
                            out.write(buf, 0, n)
                        }
                    }
                    out.toByteArray()
                }
        } catch (t: java.net.SocketTimeoutException) {
            com.wa.beastclient.core.network.WuppHttpClient.encodeNativeHttpError(
                isTimeout = true,
                message = t.message ?: "socket timeout"
            )
        } catch (t: Throwable) {
            com.wa.beastclient.core.network.WuppHttpClient.encodeNativeHttpError(
                isTimeout = false,
                message = t.message ?: t.javaClass.simpleName
            )
        }
    }

    @JvmStatic
    fun setGhostPresence(enabled: Boolean) = nativeSetGhostPresence(enabled)

    @JvmStatic
    fun connectClient() = nativeConnectClient()

    @JvmStatic
    fun disconnectClient() = nativeDisconnectClient()

    @JvmStatic
    fun shutdownClient() = nativeShutdownClient()

    @JvmStatic
    fun logoutClient() = nativeLogoutClient()

    @JvmStatic
    fun logoutSessionAtDir(sessionDir: String): Boolean = nativeLogoutSessionAtDir(sessionDir)

    @JvmStatic
    fun resetSocket() = nativeResetSocket()

    /**
     * Reconnects a live socket after the phone's default network changed (Wi-Fi to mobile data,
     * or back). Returns whether it reconnected; the bridge skips it during a call, while rate
     * limited, and within 20 s of the last one.
     */
    @JvmStatic
    fun reconnectAfterNetworkSwitch(): Boolean = nativeReconnectAfterNetworkSwitch()

    /** Follow-up after a network change: reconnects now if the session isn't back (A7.2). */
    @JvmStatic
    fun reconnectForNetworkRecovery(): Boolean = nativeReconnectForNetworkRecovery()

    @JvmStatic
    fun isLoggedIn(): Boolean = nativeIsLoggedIn()

    @JvmStatic
    fun isConnected(): Boolean = nativeIsConnected()

    @JvmStatic
    fun getOwnJID(): String = nativeGetOwnJID().orEmpty()

    @JvmStatic
    fun pairWithPhoneNumber(phone: String): String = nativePairWithPhoneNumber(phone).orEmpty()

    /**
     * A new message id in WhatsApp's format, made on the phone. Works offline, so a message can
     * be shown and queued before it is sent; pass it back as `messageId` when sending.
     */
    @JvmStatic
    fun generateMessageId(): String = nativeGenerateMessageId().orEmpty()

    /** Pass as `forwardingScore` for a message that isn't a forward. */
    const val NOT_FORWARDED = -1

    /**
     * [messageId] empty lets the engine pick one; set it to send a queued message under its id.
     * [forwardingScore] 0 or more marks the message as forwarded with that count, like WhatsApp.
     */
    @JvmStatic
    fun sendTextMessage(
        chatJid: String,
        text: String,
        quotedId: String,
        quotedSender: String,
        quotedBody: String,
        mentionsCsv: String,
        ghostTyping: Boolean,
        linkPreviewJson: String = "",
        messageId: String = "",
        forwardingScore: Int = NOT_FORWARDED
    ): String = nativeSendTextMessage(
        chatJid,
        text,
        quotedId,
        quotedSender,
        quotedBody,
        mentionsCsv,
        ghostTyping,
        linkPreviewJson,
        messageId,
        forwardingScore
    ).orEmpty()

    /** Sends a poll (#443). [optionsJson] is a JSON array of option names. Returns the message id. */
    @JvmStatic
    fun sendPoll(chatJid: String, question: String, optionsJson: String, multipleAnswers: Boolean): String =
        nativeSendPoll(chatJid, question, optionsJson, multipleAnswers).orEmpty()

    /** Votes on a poll; an empty JSON array takes the vote back. Returns the vote's message id. */
    @JvmStatic
    fun votePoll(pollId: String, optionsJson: String): String = nativeVotePoll(pollId, optionsJson).orEmpty()

    /** Looks up a WhatsApp @username (#98). Returns JSON with a "status" field. */
    @JvmStatic
    fun findByUsername(username: String, key: String): String = nativeFindByUsername(username, key) ?: "{}"

    @JvmStatic
    fun sendContactMessage(
        chatJid: String,
        displayName: String,
        vcard: String,
        quotedId: String = "",
        quotedSender: String = "",
        quotedBody: String = "",
        messageId: String = "",
        forwardingScore: Int = NOT_FORWARDED
    ): String = nativeSendContactMessage(
        chatJid,
        displayName,
        vcard,
        quotedId,
        quotedSender,
        quotedBody,
        messageId,
        forwardingScore
    ).orEmpty()

    @JvmStatic
    fun sendLocationMessage(
        chatJid: String,
        latitude: Double,
        longitude: Double,
        name: String = "",
        address: String = "",
        url: String = "",
        quotedId: String = "",
        quotedSender: String = "",
        quotedBody: String = "",
        messageId: String = "",
        forwardingScore: Int = NOT_FORWARDED
    ): String = nativeSendLocationMessage(
        chatJid,
        latitude,
        longitude,
        name,
        address,
        url,
        quotedId,
        quotedSender,
        quotedBody,
        messageId,
        forwardingScore
    ).orEmpty()

    /**
     * [reuseMediaFromId]: for a forward, the message whose copy on WhatsApp's servers can be sent
     * again instead of uploading [filePath]. The bridge still uploads when that copy is gone or
     * about to expire.
     */
    @JvmStatic
    fun sendMediaMessage(
        chatJid: String,
        filePath: String,
        mimeType: String,
        caption: String,
        qualityMode: String,
        isVoiceNote: Boolean,
        durationSec: Long,
        waveformCsv: String,
        quotedId: String = "",
        quotedSender: String = "",
        quotedBody: String = "",
        messageId: String = "",
        forwardingScore: Int = NOT_FORWARDED,
        reuseMediaFromId: String = ""
    ): String = nativeSendMediaMessage(
        chatJid,
        filePath,
        mimeType,
        caption,
        qualityMode,
        isVoiceNote,
        durationSec.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt(),
        waveformCsv,
        quotedId,
        quotedSender,
        quotedBody,
        messageId,
        forwardingScore,
        reuseMediaFromId
    ).orEmpty()

    /**
     * Part A4.3: uploads [filePath] for message [messageId] before the message's turn, so its
     * [sendMediaMessage] (same id, file and kind) only sends the message. True when uploaded;
     * on false the send uploads as usual.
     */
    @JvmStatic
    fun preUploadMedia(
        messageId: String,
        filePath: String,
        mimeType: String,
        caption: String,
        qualityMode: String,
        isVoiceNote: Boolean
    ): Boolean = isNativeLoaded &&
        nativePreUploadMedia(messageId, filePath, mimeType, caption, qualityMode, isVoiceNote)

    /**
     * Part A6.5: stops [messageId]'s upload, now or when it starts, until [clearUploadCancel].
     * A send that was only waiting for its upload then fails with [UPLOAD_CANCELLED].
     */
    @JvmStatic
    fun cancelUpload(messageId: String) {
        if (isNativeLoaded) nativeCancelUpload(messageId)
    }

    /** Part A6.5: [messageId] may upload again (retry). */
    @JvmStatic
    fun clearUploadCancel(messageId: String) {
        if (isNativeLoaded) nativeClearUploadCancel(messageId)
    }

    /** The error a send ends with when its upload was called off. */
    const val UPLOAD_CANCELLED = "upload cancelled"

    /** Forgets the upload made for [messageId] (its send was dropped). */
    @JvmStatic
    fun dropPreUpload(messageId: String) {
        if (isNativeLoaded) nativeDropPreUpload(messageId)
    }

    @JvmStatic
    fun sendGifMessage(
        chatJid: String,
        filePath: String,
        caption: String,
        durationSec: Int
    ): String = nativeSendGifMessage(chatJid, filePath, caption, durationSec).orEmpty()

    @JvmStatic
    fun editMessage(chatJid: String, messageId: String, newText: String) =
        nativeEditMessage(chatJid, messageId, newText)

    @JvmStatic
    fun revokeMessage(chatJid: String, messageId: String) =
        nativeRevokeMessage(chatJid, messageId)

    @JvmStatic
    fun deleteChatRemote(
        chatJid: String,
        lastMsgId: String,
        lastMsgFromMe: Boolean,
        lastMsgParticipant: String,
        lastMsgTimestampMs: Long,
        deleteMedia: Boolean
    ) = nativeDeleteChatRemote(
        chatJid,
        lastMsgId,
        lastMsgFromMe,
        lastMsgParticipant,
        lastMsgTimestampMs,
        deleteMedia
    )

    @JvmStatic
    fun pinChat(chatJid: String, pinned: Boolean) = nativePinChat(chatJid, pinned)

    @JvmStatic
    fun muteChat(chatJid: String, muted: Boolean) = nativeMuteChat(chatJid, muted)

    @JvmStatic
    fun archiveChat(chatJid: String, archived: Boolean) = nativeArchiveChat(chatJid, archived)

    @JvmStatic
    fun markReadManual(chatJid: String, senderJid: String, messageIdsCsv: String) =
        nativeMarkReadManual(chatJid, senderJid, messageIdsCsv)

    @JvmStatic
    fun sendPlayedReceiptManual(chatJid: String, senderJid: String, messageId: String) =
        nativeSendPlayedReceiptManual(chatJid, senderJid, messageId)

    @JvmStatic
    fun sendChatPresenceManual(
        chatJid: String,
        state: String,
        media: String,
        blockedByGhost: Boolean
    ) = nativeSendChatPresenceManual(chatJid, state, media, blockedByGhost)

    @JvmStatic
    fun subscribeContactPresence(jidStr: String) = nativeSubscribeContactPresence(jidStr)

    @JvmStatic
    fun resolveParticipantNamesJson(jidsCsv: String): String =
        nativeResolveParticipantNamesJson(jidsCsv) ?: "{}"

    @JvmStatic
    fun resolveLocalDmAliasesJson(jidsCsv: String): String =
        nativeResolveLocalDmAliasesJson(jidsCsv) ?: "{}"

    @JvmStatic
    fun getGroupParticipantsJson(groupJid: String): String =
        nativeGetGroupParticipantsJson(groupJid) ?: "[]"

    /** Group members saved on this device only; never asks the server. "[]" if not saved. */
    fun getCachedGroupParticipantsJson(groupJid: String): String =
        nativeGetCachedGroupParticipantsJson(groupJid) ?: "[]"

    @JvmStatic
    fun hasCachedMediaMeta(messageId: String): Boolean = nativeHasCachedMediaMeta(messageId)

    /**
     * Downloads the picture of a sticker favorited in the official app ([stickerId] starts with
     * `favsync_`) and returns its path. Kept after the first time. Blocks; call off the main thread.
     */
    @JvmStatic
    fun downloadSyncedFavoriteSticker(stickerId: String): String =
        nativeDownloadSyncedFavoriteSticker(stickerId).orEmpty()

    /** True while the bridge is still downloading this item, or waiting for its turn. */
    @JvmStatic
    fun isMediaDownloadInFlight(messageId: String): Boolean = nativeIsMediaDownloadInFlight(messageId)

    @JvmStatic
    fun requestMediaDownload(
        chatJid: String,
        senderJid: String,
        messageId: String,
        timestampMs: Long
    ) = nativeRequestMediaDownload(chatJid, senderJid, messageId, timestampMs)

    @JvmStatic
    fun requestGroupHistoryBackfill(
        chatJid: String,
        anchorId: String,
        anchorFromMe: Boolean,
        anchorTsMs: Long
    ) = nativeRequestGroupHistoryBackfill(chatJid, anchorId, anchorFromMe, anchorTsMs)

    @JvmStatic
    fun setAutoDownloadPolicy(
        allowPhoto: Boolean,
        allowAudio: Boolean,
        allowVideo: Boolean,
        allowDoc: Boolean,
        allowVoiceNotes: Boolean = true
    ) = nativeSetAutoDownloadPolicy(allowPhoto, allowAudio, allowVideo, allowDoc, allowVoiceNotes)

    @JvmStatic
    fun setChatAutoDownload(chatJid: String, mask: Int) {
        runCatching { nativeSetChatAutoDownload(chatJid, mask) }
    }

    @JvmStatic
    fun setPerChatAutoDownloadJson(jsonStr: String) {
        runCatching { nativeSetPerChatAutoDownloadJson(jsonStr) }
    }

    @JvmStatic
    fun verifyNumbersOnWhatsApp(phonesCsv: String): String =
        nativeVerifyNumbersOnWhatsApp(phonesCsv) ?: "[]"

    @JvmStatic
    fun syncContactsAndAvatars(filterCsv: String) = nativeSyncContactsAndAvatars(filterCsv)

    @JvmStatic
    fun fetchNewsletterMessages(nlJid: String) = nativeFetchNewsletterMessages(nlJid)

    @JvmStatic
    fun fetchGroupLockState(groupJid: String): Boolean = nativeFetchGroupLockState(groupJid)

    @JvmStatic
    fun getGroupInfoJson(groupJid: String): String = nativeGetGroupInfoJson(groupJid) ?: "{}"

    /** Size and preview for the next send of [filePath]. Older native builds don't have it; callers catch that. */
    @JvmStatic
    fun setOutboundMediaMeta(
        filePath: String,
        width: Int,
        height: Int,
        thumbnailPath: String,
        albumParentId: String = "",
        albumImageCount: Int = 0,
        albumVideoCount: Int = 0
    ) = nativeSetOutboundMediaMeta(filePath, width, height, thumbnailPath, albumParentId, albumImageCount, albumVideoCount)

    /**
     * What the message being replied to is (type, length, place, poll...), so the bridge can send the
     * quote as that kind of message instead of blank text. Older native builds don't have it; callers catch that.
     */
    @JvmStatic
    fun setQuoteHint(quotedId: String, hintJson: String) = nativeSetQuoteHint(quotedId, hintJson)

    /** Audio clip attached to the next send of [stickerPath]. Consumed once by the bridge. */
    @JvmStatic
    fun setOutboundStickerSound(stickerPath: String, audioPath: String, audioMime: String, durationSec: Int) =
        nativeSetOutboundStickerSound(stickerPath, audioPath, audioMime, durationSec)

    /** Asks our phone for up to [count] messages older than the given one (#428). */
    fun requestOlderMessages(chatJid: String, oldestMsgId: String, oldestFromMe: Boolean, oldestTimestampMs: Long, count: Int) =
        nativeRequestOlderMessages(chatJid, oldestMsgId, oldestFromMe, oldestTimestampMs, count)

    /** Looks up a channel or group invite without joining. [kind] is "channel" or "group". */
    @JvmStatic
    fun resolveInviteLink(kind: String, code: String): String = nativeResolveInviteLink(kind, code) ?: "{}"

    /** Follows a channel (target = its jid) or joins a group (target = invite code). */
    @JvmStatic
    fun joinInvite(kind: String, target: String): String = nativeJoinInvite(kind, target) ?: "{}"

    @JvmStatic
    fun fetchFullProfilePicture(jidStr: String): String =
        nativeFetchFullProfilePicture(jidStr).orEmpty()

    @JvmStatic
    fun toggleNewsletterMute(nlJid: String, muted: Boolean) =
        nativeToggleNewsletterMute(nlJid, muted)

    @JvmStatic
    fun sendReaction(
        chatJid: String,
        targetId: String,
        senderJid: String,
        fromMe: Boolean,
        emoji: String
    ) = nativeSendReaction(chatJid, targetId, senderJid, fromMe, emoji)

    /**
     * Replies to [authorJid]'s status [statusId] with [replyText], quoting the status
     * ([statusType] like IMAGE/VIDEO/TEXT, plus its real [statusCaption], never a UI label).
     * Sends exactly one message and returns its id.
     */
    @JvmStatic
    fun sendStatusReply(
        authorJid: String,
        statusId: String,
        replyText: String,
        statusType: String,
        statusCaption: String,
        ghostTyping: Boolean
    ): String = nativeSendStatusReply(authorJid, statusId, replyText, statusType, statusCaption, ghostTyping)

    @JvmStatic
    fun sendStatusReaction(authorJid: String, statusId: String, emoji: String) =
        nativeSendStatusReaction(authorJid, statusId, emoji)

    /**
     * Posts a status from Wupp (#496) to the audience set on the phone. [kind] is "text",
     * "image" or "video"; [fontType] is the text status font code. Returns {"id", "recipients"} JSON; throws with a STATUS_* code
     * when the audience is unknown or empty.
     */
    @JvmStatic
    fun postStatus(
        kind: String,
        text: String,
        backgroundArgb: Int,
        fontType: Int,
        filePath: String,
        caption: String,
        durationSec: Int
    ): String = nativePostStatus(kind, text, backgroundArgb, fontType, filePath, caption, durationSec) ?: "{}"

    @JvmStatic
    fun pinChatMessage(
        chatJid: String,
        msgId: String,
        fromMe: Boolean,
        senderJid: String,
        durationSecs: Long,
        isUnpin: Boolean
    ) = nativePinChatMessage(chatJid, msgId, fromMe, senderJid, durationSecs, isUnpin)

    @JvmStatic
    fun getOwnProfileJson(): String = nativeGetOwnProfileJson() ?: "{}"

    @JvmStatic
    fun setOwnPushName(name: String) = nativeSetOwnPushName(name)

    @JvmStatic
    fun setOwnAbout(about: String) = nativeSetOwnAbout(about)

    @JvmStatic
    fun getAccountPrivacySettingsJson(): String = nativeGetAccountPrivacySettingsJson() ?: "{}"

    @JvmStatic
    fun setAccountPrivacySetting(category: String, value: String): String =
        nativeSetAccountPrivacySetting(category, value) ?: "{}"

    @JvmStatic
    fun setDefaultDisappearingTimerSec(seconds: Long) =
        nativeSetDefaultDisappearingTimerSec(seconds)

    @JvmStatic
    fun getBlocklistJson(): String = nativeGetBlocklistJson() ?: "[]"

    @JvmStatic
    fun setContactBlocked(jidStr: String, blocked: Boolean) =
        nativeSetContactBlocked(jidStr, blocked)

    @JvmStatic
    fun rejectCall(fromJid: String, callId: String) = nativeRejectCall(fromJid, callId)

    @JvmStatic
    fun startOutgoingCall(peerJid: String, isVideo: Boolean, isGroup: Boolean): String =
        nativeStartOutgoingCall(peerJid, isVideo, isGroup).orEmpty()

    @JvmStatic
    fun acceptIncomingCall(callId: String, withVideo: Boolean): String =
        nativeAcceptIncomingCall(callId, withVideo).orEmpty()

    @JvmStatic
    fun terminateCall(callId: String) = nativeTerminateCall(callId)

    @JvmStatic
    fun setCallMuted(callId: String, muted: Boolean) = nativeSetCallMuted(callId, muted)

    @JvmStatic
    fun setCallVideoEnabled(callId: String, enabled: Boolean) =
        nativeSetCallVideoEnabled(callId, enabled)

    @JvmStatic
    fun setCallVideoOrientation(callId: String, orientation: Int) =
        nativeSetCallVideoOrientation(callId, orientation)

    @JvmStatic
    fun requestPeerKeyframe(callId: String) = nativeRequestPeerKeyframe(callId)

    @JvmStatic
    fun pushVoipAudioCapture(callId: String, samples: ShortArray): Int =
        nativePushVoipAudioCapture(callId, samples)

    @JvmStatic
    fun pullVoipAudioPlayout(callId: String, outSamples: ShortArray): Int =
        nativePullVoipAudioPlayout(callId, outSamples)

    @JvmStatic
    fun pushVoipVideoAu(callId: String, data: ByteArray, timestamp90k: Long): Int =
        nativePushVoipVideoAu(callId, data, timestamp90k)

    @JvmStatic
    fun pullVoipVideoFrame(callId: String): ByteArray? = nativePullVoipVideoFrame(callId)

    /**
     * The bitrate the call's video encoder should run at now, from what the other side reports.
     * [encoderMaxBps] is the top rate the encoder was opened with. -1 when the call is gone.
     */
    @JvmStatic
    fun voipVideoTargetBitrate(callId: String, encoderMaxBps: Int): Int =
        nativeVoipVideoTargetBitrate(callId, encoderMaxBps)

    private external fun nativeInitClient(filesDir: String, callback: NativeBridgeCallback)
    private external fun nativeSetGhostPresence(enabled: Boolean)
    private external fun nativeConnectClient()
    private external fun nativeDisconnectClient()
    private external fun nativeShutdownClient()
    private external fun nativeLogoutClient()
    private external fun nativeLogoutSessionAtDir(sessionDir: String): Boolean
    private external fun nativeResetSocket()
    private external fun nativeReconnectAfterNetworkSwitch(): Boolean
    private external fun nativeReconnectForNetworkRecovery(): Boolean
    private external fun nativeIsLoggedIn(): Boolean
    private external fun nativeIsConnected(): Boolean
    private external fun nativeGetOwnJID(): String?
    private external fun nativePairWithPhoneNumber(phone: String): String?
    private external fun nativeGenerateMessageId(): String?
    private external fun nativeSendTextMessage(
        chatJid: String,
        text: String,
        quotedId: String,
        quotedSender: String,
        quotedBody: String,
        mentionsCsv: String,
        ghostTyping: Boolean,
        linkPreviewJson: String,
        messageId: String,
        forwardingScore: Int
    ): String?
    private external fun nativeSendPoll(chatJid: String, question: String, optionsJson: String, multipleAnswers: Boolean): String?
    private external fun nativeVotePoll(pollId: String, optionsJson: String): String?
    private external fun nativeFindByUsername(username: String, key: String): String?

    private external fun nativeSendContactMessage(
        chatJid: String,
        displayName: String,
        vcard: String,
        quotedId: String,
        quotedSender: String,
        quotedBody: String,
        messageId: String,
        forwardingScore: Int
    ): String?

    private external fun nativeSendLocationMessage(
        chatJid: String,
        latitude: Double,
        longitude: Double,
        name: String,
        address: String,
        url: String,
        quotedId: String,
        quotedSender: String,
        quotedBody: String,
        messageId: String,
        forwardingScore: Int
    ): String?
    private external fun nativeSendMediaMessage(
        chatJid: String,
        filePath: String,
        mimeType: String,
        caption: String,
        qualityMode: String,
        isVoiceNote: Boolean,
        durationSec: Int,
        waveformCsv: String,
        quotedId: String,
        quotedSender: String,
        quotedBody: String,
        messageId: String,
        forwardingScore: Int,
        reuseMediaFromId: String
    ): String?
    private external fun nativePreUploadMedia(
        messageId: String,
        filePath: String,
        mimeType: String,
        caption: String,
        qualityMode: String,
        isVoiceNote: Boolean
    ): Boolean
    private external fun nativeDropPreUpload(messageId: String)
    private external fun nativeCancelUpload(messageId: String)
    private external fun nativeClearUploadCancel(messageId: String)
    private external fun nativeUploadProgress(token: Long, sent: Long, total: Long): Boolean
    private external fun nativeSendGifMessage(
        chatJid: String,
        filePath: String,
        caption: String,
        durationSec: Int
    ): String?
    private external fun nativeEditMessage(chatJid: String, messageId: String, newText: String)
    private external fun nativeRevokeMessage(chatJid: String, messageId: String)
    private external fun nativeDeleteChatRemote(
        chatJid: String,
        lastMsgId: String,
        lastMsgFromMe: Boolean,
        lastMsgParticipant: String,
        lastMsgTimestampMs: Long,
        deleteMedia: Boolean
    )
    private external fun nativePinChat(chatJid: String, pinned: Boolean)
    private external fun nativeMuteChat(chatJid: String, muted: Boolean)
    private external fun nativeArchiveChat(chatJid: String, archived: Boolean)
    private external fun nativeMarkReadManual(
        chatJid: String,
        senderJid: String,
        messageIdsCsv: String
    )
    private external fun nativeSendPlayedReceiptManual(
        chatJid: String,
        senderJid: String,
        messageId: String
    )
    private external fun nativeSendChatPresenceManual(
        chatJid: String,
        state: String,
        media: String,
        blockedByGhost: Boolean
    )
    private external fun nativeSubscribeContactPresence(jidStr: String)
    private external fun nativeResolveParticipantNamesJson(jidsCsv: String): String?
    private external fun nativeResolveLocalDmAliasesJson(jidsCsv: String): String?
    private external fun nativeGetGroupParticipantsJson(groupJid: String): String?
    private external fun nativeGetCachedGroupParticipantsJson(groupJid: String): String?
    private external fun nativeHasCachedMediaMeta(messageId: String): Boolean
    private external fun nativeIsMediaDownloadInFlight(messageId: String): Boolean
    private external fun nativeDownloadSyncedFavoriteSticker(stickerId: String): String?
    private external fun nativeRequestMediaDownload(
        chatJid: String,
        senderJid: String,
        messageId: String,
        timestampMs: Long
    )
    private external fun nativeRequestGroupHistoryBackfill(
        chatJid: String,
        anchorId: String,
        anchorFromMe: Boolean,
        anchorTsMs: Long
    )
    private external fun nativeSetAutoDownloadPolicy(
        allowPhoto: Boolean,
        allowAudio: Boolean,
        allowVideo: Boolean,
        allowDoc: Boolean,
        allowVoiceNotes: Boolean
    )
    private external fun nativeSetChatAutoDownload(chatJid: String, mask: Int)
    private external fun nativeSetPerChatAutoDownloadJson(jsonStr: String)
    private external fun nativeVerifyNumbersOnWhatsApp(phonesCsv: String): String?
    private external fun nativeSyncContactsAndAvatars(filterCsv: String)
    private external fun nativeFetchNewsletterMessages(nlJid: String)
    private external fun nativeFetchGroupLockState(groupJid: String): Boolean
    private external fun nativeGetGroupInfoJson(groupJid: String): String?
    private external fun nativeSetQuoteHint(quotedId: String, hintJson: String)

    private external fun nativeSetOutboundMediaMeta(
        filePath: String,
        width: Int,
        height: Int,
        thumbnailPath: String,
        albumParentId: String,
        albumImageCount: Int,
        albumVideoCount: Int
    )
    private external fun nativeSetOutboundStickerSound(stickerPath: String, audioPath: String, audioMime: String, durationSec: Int)
    private external fun nativePostStatus(
        kind: String,
        text: String,
        backgroundArgb: Int,
        fontType: Int,
        filePath: String,
        caption: String,
        durationSec: Int
    ): String?
    private external fun nativeRequestOlderMessages(chatJid: String, oldestMsgId: String, oldestFromMe: Boolean, oldestTimestampMs: Long, count: Int)
    private external fun nativeResolveInviteLink(kind: String, code: String): String?
    private external fun nativeJoinInvite(kind: String, target: String): String?
    private external fun nativeFetchFullProfilePicture(jidStr: String): String?
    private external fun nativeToggleNewsletterMute(nlJid: String, muted: Boolean)
    private external fun nativeSendReaction(
        chatJid: String,
        targetId: String,
        senderJid: String,
        fromMe: Boolean,
        emoji: String
    )
    private external fun nativeSendStatusReply(
        authorJid: String,
        statusId: String,
        replyText: String,
        statusType: String,
        statusCaption: String,
        ghostTyping: Boolean
    ): String
    private external fun nativeSendStatusReaction(
        authorJid: String,
        statusId: String,
        emoji: String
    )
    private external fun nativePinChatMessage(
        chatJid: String,
        msgId: String,
        fromMe: Boolean,
        senderJid: String,
        durationSecs: Long,
        isUnpin: Boolean
    )
    private external fun nativeGetOwnProfileJson(): String?
    private external fun nativeSetOwnPushName(name: String)
    private external fun nativeSetOwnAbout(about: String)
    private external fun nativeGetAccountPrivacySettingsJson(): String?
    private external fun nativeSetAccountPrivacySetting(category: String, value: String): String?
    private external fun nativeSetDefaultDisappearingTimerSec(seconds: Long)
    private external fun nativeGetBlocklistJson(): String?
    private external fun nativeSetContactBlocked(jidStr: String, blocked: Boolean)
    private external fun nativeRejectCall(fromJid: String, callId: String)
    private external fun nativeStartOutgoingCall(
        peerJid: String,
        isVideo: Boolean,
        isGroup: Boolean
    ): String?
    private external fun nativeAcceptIncomingCall(callId: String, withVideo: Boolean): String?
    private external fun nativeTerminateCall(callId: String)
    private external fun nativeSetCallMuted(callId: String, muted: Boolean)
    private external fun nativeSetCallVideoEnabled(callId: String, enabled: Boolean)
    private external fun nativeSetCallVideoOrientation(callId: String, orientation: Int)
    private external fun nativeRequestPeerKeyframe(callId: String)
    private external fun nativePushVoipAudioCapture(callId: String, samples: ShortArray): Int
    private external fun nativePullVoipAudioPlayout(callId: String, outSamples: ShortArray): Int
    private external fun nativePushVoipVideoAu(
        callId: String,
        data: ByteArray,
        timestamp90k: Long
    ): Int
    private external fun nativePullVoipVideoFrame(callId: String): ByteArray?
    private external fun nativeVoipVideoTargetBitrate(callId: String, encoderMaxBps: Int): Int
    private external fun nativeGetEventLaneStatsJson(): String?
    private external fun nativeSetBulkDeliveryPaused(paused: Boolean)
    private external fun nativeAckBridgeEvents(seqs: LongArray)

    /**
     * Asks the engine to hold (`true`) or resume (`false`) Bulk sync delivery while the app's own
     * Bulk lane is full, so the JNI pump never blocks live messages behind a history batch.
     */
    @JvmStatic
    fun setBulkDeliveryPaused(paused: Boolean) {
        if (!isNativeLoaded) return
        runCatching { nativeSetBulkDeliveryPaused(paused) }
    }

    /**
     * Acknowledges durable journal event sequence numbers ONLY AFTER Room has committed them
     * (Part A2.9). Unacknowledged events replay cleanly on the next startup after a process kill.
     */
    @JvmStatic
    fun ackBridgeEvents(seqs: LongArray) {
        if (!isNativeLoaded || seqs.isEmpty()) return
        runCatching { nativeAckBridgeEvents(seqs) }
    }

    @JvmStatic
    fun getEventLaneStatsJson(): String {
        if (!isNativeLoaded) return ""
        return runCatching { nativeGetEventLaneStatsJson().orEmpty() }.getOrDefault("")
    }
}
