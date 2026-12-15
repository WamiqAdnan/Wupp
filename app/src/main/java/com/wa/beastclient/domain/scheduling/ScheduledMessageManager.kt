package com.wa.beastclient.domain.scheduling

import com.wa.beastclient.R

import com.wa.beastclient.core.i18n.appString

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.Build
import android.util.Log
import com.wa.beastclient.core.service.MessageOutbox
import com.wa.beastclient.core.service.WaRealtimeService
import com.wa.beastclient.data.db.MessageEntity
import com.wa.beastclient.data.db.WaUiDatabase
import com.wa.beastclient.domain.accounts.AccountManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Manages scheduled and recurring outbound messages with persistence,
 * exact/inexact OS alarm scheduling, and background dispatch.
 */
object ScheduledMessageManager {
    private const val TAG = "ScheduledMsgMgr"
    private const val PREFS_BASE = "wupp_scheduled_messages"
    private const val KEY_MESSAGES_JSON = "scheduled_messages_json"
    private const val ALARM_REQUEST_CODE = 88301

    private val _messages = MutableStateFlow<List<ScheduledMessage>>(emptyList())
    val messages: StateFlow<List<ScheduledMessage>> = _messages.asStateFlow()

    @Volatile
    private var initialized = false

    private lateinit var prefs: SharedPreferences

    fun init(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            reloadLocked(context)
            initialized = true
        }
    }

    fun reloadForActiveAccount(context: Context) {
        synchronized(this) {
            reloadLocked(context)
            initialized = true
        }
    }

    private fun reloadLocked(context: Context) {
        AccountManager.init(context)
        prefs = AccountManager.getScopedPreferences(context, PREFS_BASE)
        val raw = prefs.getString(KEY_MESSAGES_JSON, null)
        _messages.value = decodeMessagesJson(raw)
    }

    fun scheduleMessage(context: Context, item: ScheduledMessage) {
        init(context)
        synchronized(this) {
            val current = _messages.value.toMutableList()
            current.removeAll { it.id == item.id }
            // New or edited: a new send, under a new id.
            current.add(0, item.copy(pendingMessageId = ""))
            _messages.value = current
            persistLocked()
        }
        scheduleNextAlarm(context)
    }

    fun updateScheduledMessage(context: Context, item: ScheduledMessage) {
        init(context)
        synchronized(this) {
            val current = _messages.value.toMutableList()
            val index = current.indexOfFirst { it.id == item.id }
            if (index != -1) {
                // Edited: a new send, under a new id.
                current[index] = item.copy(pendingMessageId = "")
                _messages.value = current
                persistLocked()
            }
        }
        scheduleNextAlarm(context)
    }

    fun pauseScheduledMessage(context: Context, id: String) {
        init(context)
        synchronized(this) {
            val current = _messages.value.map {
                if (it.id == id) it.copy(status = ScheduledStatus.PAUSED) else it
            }
            _messages.value = current
            persistLocked()
        }
        scheduleNextAlarm(context)
    }

    fun resumeScheduledMessage(context: Context, id: String) {
        init(context)
        val now = System.currentTimeMillis()
        synchronized(this) {
            val current = _messages.value.map {
                if (it.id == id) {
                    val nextEpoch = if (it.scheduledEpochMs <= now) {
                        computeNextTriggerEpoch(it.scheduledEpochMs, it.repeatType, it.customDaysOfWeek, now) ?: (now + 60_000L)
                    } else {
                        it.scheduledEpochMs
                    }
                    it.copy(status = ScheduledStatus.PENDING, scheduledEpochMs = nextEpoch, failureReason = null, pendingMessageId = "")
                } else {
                    it
                }
            }
            _messages.value = current
            persistLocked()
        }
        scheduleNextAlarm(context)
    }

    fun deleteScheduledMessage(context: Context, id: String) {
        init(context)
        synchronized(this) {
            val current = _messages.value.filterNot { it.id == id }
            _messages.value = current
            persistLocked()
        }
        scheduleNextAlarm(context)
    }

    fun retryScheduledMessage(context: Context, id: String) {
        init(context)
        synchronized(this) {
            val now = System.currentTimeMillis()
            val current = _messages.value.map {
                if (it.id == id) {
                    it.copy(
                        status = ScheduledStatus.PENDING,
                        scheduledEpochMs = now + 2_000L,
                        failureReason = null,
                        pendingMessageId = ""
                    )
                } else {
                    it
                }
            }
            _messages.value = current
            persistLocked()
        }
        scheduleNextAlarm(context)
    }

    /** Test hooks: the send, whether a message is already in its chat, and the login check. */
    @Volatile internal var sender: suspend (Context, ScheduledMessage, String) -> Result<MessageEntity> =
        { context, item, messageId ->
            WaRealtimeService.sendTextMessage(
                context = context,
                chatJid = item.chatJid,
                text = item.text,
                quoted = null,
                // #707: @all / @everyone in a group, even in messages saved before this.
                ghostMentionEveryone = item.mentionEveryone ||
                    (item.chatJid.endsWith("@g.us") && textMentionsEveryone(item.text)),
                requireLinkedSession = true,
                explicitMentionsCsv = item.mentionsCsv,
                messageId = messageId
            )
        }
    @Volatile internal var queuedMessage: suspend (Context, String) -> MessageEntity? = { context, id ->
        WaUiDatabase.getInstance(context).waDao().getMessage(id)
    }
    @Volatile internal var loggedInCheck: () -> Boolean =
        { runCatching { com.wa.bridge.whatsbridge.Whatsbridge.isLoggedIn() }.getOrDefault(false) }
    @Volatile internal var pacingMs: Long = 1_000L

    /** The alarm and the watchdog both run [processDueMessages]; one run at a time (Part A4.5). */
    private val processLock = Mutex()

    /**
     * Inspects all pending messages and dispatches any whose scheduled time has arrived.
     * Returns the count of messages processed.
     */
    suspend fun processDueMessages(context: Context): Int = withContext(Dispatchers.IO) {
        processLock.withLock { processDueLocked(context) }
    }

    private suspend fun processDueLocked(context: Context): Int {
        init(context)
        val now = System.currentTimeMillis()
        val dueList: List<ScheduledMessage>
        synchronized(ScheduledMessageManager) {
            dueList = _messages.value.filter {
                it.status == ScheduledStatus.PENDING && it.scheduledEpochMs <= now
            }
        }
        if (dueList.isEmpty()) return 0

        Log.i(TAG, "Processing ${dueList.size} due scheduled message(s)")

        // Wait briefly (up to 4s) if companion socket is establishing after alarm wakeup
        var waitLoops = 0
        while (!loggedInCheck() && waitLoops < 8) {
            kotlinx.coroutines.delay(500L)
            waitLoops++
        }

        var processedCount = 0

        for ((index, due) in dueList.withIndex()) {
            // As it is now: edited, paused or deleted while the ones before it went out.
            val item = synchronized(ScheduledMessageManager) {
                _messages.value.firstOrNull { it.id == due.id }
            }?.takeIf { it.status == ScheduledStatus.PENDING && it.scheduledEpochMs <= now } ?: continue
            if (index > 0) {
                // Pace outbound scheduled messages to avoid rapid burst flags
                kotlinx.coroutines.delay(pacingMs)
            }
            // Part A4.5: saved under this id before a crash, and already in the chat, so the
            // outbox sends it (under that id). Sending again would give them a second copy.
            val alreadyQueued = item.pendingMessageId.takeIf { it.isNotBlank() }
                ?.let { id -> runCatching { queuedMessage(context, id) }.getOrNull() }
            val result = if (alreadyQueued != null) {
                Log.i(TAG, "scheduled ${item.id} was already queued as ${alreadyQueued.id}; not sending it again")
                Result.success(alreadyQueued)
            } else {
                val messageId = item.pendingMessageId.ifBlank { MessageOutbox.newMessageId() }
                // Saved (to disk, now) before the send, so a crash mid-send is caught above.
                if (item.pendingMessageId.isBlank()) claim(item.id, messageId)
                val sent = runCatching { sender(context, item, messageId) }.getOrElse { Result.failure(it) }
                // Failed after it was queued: the outbox owns it now, so it isn't marked failed
                // (a Retry would send a second copy).
                if (sent.isFailure) {
                    runCatching { queuedMessage(context, messageId) }.getOrNull()?.let { Result.success(it) } ?: sent
                } else {
                    sent
                }
            }

            val updatedNow = System.currentTimeMillis()
            val sentEntity = result.getOrNull()
            val isActuallySent = result.isSuccess && sentEntity != null && !sentEntity.id.startsWith("LOCAL_")

            synchronized(ScheduledMessageManager) {
                val current = _messages.value.toMutableList()
                val idx = current.indexOfFirst { it.id == item.id }
                if (idx != -1) {
                    // This send is over either way: the next one gets a new id.
                    val done = item.copy(pendingMessageId = "")
                    val updated = if (isActuallySent) {
                        processedCount++
                        if (done.repeatType == ScheduledRepeatType.ONCE) {
                            done.copy(
                                status = ScheduledStatus.SENT,
                                lastTriggeredAtMs = updatedNow,
                                failureReason = null
                            )
                        } else {
                            val nextTime = computeNextTriggerEpoch(
                                done.scheduledEpochMs,
                                done.repeatType,
                                done.customDaysOfWeek,
                                updatedNow
                            )
                            if (nextTime != null) {
                                done.copy(
                                    scheduledEpochMs = nextTime,
                                    lastTriggeredAtMs = updatedNow,
                                    failureReason = null
                                )
                            } else {
                                done.copy(
                                    status = ScheduledStatus.SENT,
                                    lastTriggeredAtMs = updatedNow,
                                    failureReason = null
                                )
                            }
                        }
                    } else {
                        val errMsg = when {
                            sentEntity?.id?.startsWith("LOCAL_") == true -> appString(R.string.scheduled_message_offline_message_not_sent_to_whatsapp)
                            result.isFailure -> result.exceptionOrNull()?.message ?: appString(R.string.scheduled_message_failed_to_send_message)
                            else -> appString(R.string.scheduled_message_companion_not_connected)
                        }
                        done.copy(
                            status = ScheduledStatus.FAILED,
                            lastTriggeredAtMs = updatedNow,
                            failureReason = errMsg
                        )
                    }
                    current[idx] = updated
                    _messages.value = current
                    persistLocked()
                }
            }
        }

        scheduleNextAlarm(context)
        return processedCount
    }

    fun scheduleNextAlarm(context: Context) {
        val appCtx = context.applicationContext
        val now = System.currentTimeMillis()
        val nextPending = _messages.value
            .filter { it.status == ScheduledStatus.PENDING }
            .minByOrNull { it.scheduledEpochMs }

        val alarmManager = appCtx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val intent = Intent(appCtx, ScheduledMessageReceiver::class.java).apply {
            action = ScheduledMessageReceiver.ACTION_FIRE_SCHEDULED
        }
        val pi = PendingIntent.getBroadcast(
            appCtx,
            ALARM_REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        if (nextPending == null) {
            alarmManager.cancel(pi)
            return
        }

        val triggerAt = nextPending.scheduledEpochMs.coerceAtLeast(now + 1_000L)
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
            } else {
                alarmManager.set(AlarmManager.RTC_WAKEUP, triggerAt, pi)
            }
        }.onFailure {
            runCatching {
                alarmManager.set(AlarmManager.RTC_WAKEUP, triggerAt, pi)
            }
        }
    }

    /** Saves [messageId] as [itemId]'s send id, written to disk before it returns. */
    private fun claim(itemId: String, messageId: String) {
        synchronized(this) {
            _messages.value = _messages.value.map { if (it.id == itemId) it.copy(pendingMessageId = messageId) else it }
            if (::prefs.isInitialized) {
                prefs.edit().putString(KEY_MESSAGES_JSON, encodeMessagesJson(_messages.value)).commit()
            }
        }
    }

    private fun persistLocked() {
        if (!::prefs.isInitialized) return
        prefs.edit()
            .putString(KEY_MESSAGES_JSON, encodeMessagesJson(_messages.value))
            .apply()
    }

    internal fun encodeMessagesJson(list: List<ScheduledMessage>): String {
        if (list.isEmpty()) return "[]"
        val arr = JSONArray()
        for (item in list) {
            val obj = JSONObject().apply {
                put("id", item.id)
                put("chatJid", item.chatJid)
                put("chatTitle", item.chatTitle)
                put("text", item.text)
                put("scheduledEpochMs", item.scheduledEpochMs)
                put("repeatType", item.repeatType.name)
                put("status", item.status.name)
                put("createdAtMs", item.createdAtMs)
                put("lastTriggeredAtMs", item.lastTriggeredAtMs)
                item.failureReason?.let { put("failureReason", it) }
                if (item.mentionsCsv.isNotBlank()) put("mentionsCsv", item.mentionsCsv)
                if (item.mentionEveryone) put("mentionEveryone", true)
                if (item.pendingMessageId.isNotBlank()) put("pendingMessageId", item.pendingMessageId)

                val daysArr = JSONArray()
                item.customDaysOfWeek.forEach { daysArr.put(it) }
                put("customDaysOfWeek", daysArr)
            }
            arr.put(obj)
        }
        return arr.toString()
    }

    internal fun decodeMessagesJson(raw: String?): List<ScheduledMessage> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            val result = ArrayList<ScheduledMessage>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val daysArr = obj.optJSONArray("customDaysOfWeek")
                val customDays = ArrayList<Int>()
                if (daysArr != null) {
                    for (d in 0 until daysArr.length()) {
                        customDays.add(daysArr.getInt(d))
                    }
                }
                result.add(
                    ScheduledMessage(
                        id = obj.optString("id"),
                        chatJid = obj.optString("chatJid"),
                        chatTitle = obj.optString("chatTitle"),
                        text = obj.optString("text"),
                        scheduledEpochMs = obj.optLong("scheduledEpochMs"),
                        repeatType = ScheduledRepeatType.fromStorageKey(obj.optString("repeatType")),
                        customDaysOfWeek = customDays,
                        status = ScheduledStatus.fromStorageKey(obj.optString("status")),
                        createdAtMs = obj.optLong("createdAtMs"),
                        lastTriggeredAtMs = obj.optLong("lastTriggeredAtMs"),
                        failureReason = if (obj.has("failureReason")) obj.getString("failureReason") else null,
                        mentionsCsv = obj.optString("mentionsCsv"),
                        mentionEveryone = obj.optBoolean("mentionEveryone", false),
                        pendingMessageId = obj.optString("pendingMessageId")
                    )
                )
            }
            result
        }.getOrDefault(emptyList())
    }
}
