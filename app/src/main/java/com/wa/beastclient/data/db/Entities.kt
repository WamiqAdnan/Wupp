package com.wa.beastclient.data.db

import androidx.compose.runtime.Immutable
import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Fts4
import androidx.room.Index
import androidx.room.PrimaryKey

// Immutable: Compose compares two of these by content, so a list row whose chat didn't change is
// skipped even though the database hands out new copies on every update.
@Immutable
@Entity(tableName = "chats")
data class ChatEntity(
    @PrimaryKey
    @ColumnInfo(name = "jid")
    val jid: String,
    @ColumnInfo(name = "name")
    val name: String,
    @ColumnInfo(name = "avatar_path")
    val avatarPath: String? = null,
    @ColumnInfo(name = "about_text")
    val aboutText: String = "",
    @ColumnInfo(name = "is_group")
    val isGroup: Boolean = false,
    @ColumnInfo(name = "is_favorite")
    val isFavorite: Boolean = false,
    @ColumnInfo(name = "is_pinned")
    val isPinned: Boolean = false,
    @ColumnInfo(name = "pin_order")
    val pinOrder: Long = 0L,
    @ColumnInfo(name = "is_muted")
    val isMuted: Boolean = false,
    @ColumnInfo(name = "mute_end_time")
    val muteEndTime: Long = 0L,
    @ColumnInfo(name = "is_archived")
    val isArchived: Boolean = false,
    @ColumnInfo(name = "unread_count")
    val unreadCount: Int = 0,
    @ColumnInfo(name = "last_message_id")
    val lastMessageId: String? = null,
    @ColumnInfo(name = "last_message_preview")
    val lastMessagePreview: String = "",
    @ColumnInfo(name = "last_message_type")
    val lastMessageType: String = "TEXT",
    @ColumnInfo(name = "last_message_from_me")
    val lastMessageFromMe: Boolean = false,
    @ColumnInfo(name = "last_message_status")
    val lastMessageStatus: String = "SENT",
    @ColumnInfo(name = "last_message_is_deleted")
    val lastMessageIsDeleted: Boolean = false,
    @ColumnInfo(name = "last_message_timestamp")
    val lastMessageTimestamp: Long = 0L,
    @ColumnInfo(name = "last_message_sender_name", defaultValue = "''")
    val lastMessageSenderName: String = "",
    @ColumnInfo(name = "has_deleted_messages")
    val hasDeletedMessages: Boolean = false,
    @ColumnInfo(name = "has_edited_messages")
    val hasEditedMessages: Boolean = false,
    /** Not used since Part A3.6: online lives in ChatLiveState. Kept so the table needn't change. */
    @ColumnInfo(name = "is_online")
    val isOnline: Boolean = false,
    /** Saved last seen, written in batches. ChatLiveState may hold a newer one; show the larger. */
    @ColumnInfo(name = "last_seen")
    val lastSeen: Long = 0L,
    /** Not used since Part A3.6: typing lives in ChatLiveState. Kept so the table needn't change. */
    @ColumnInfo(name = "chat_presence")
    val chatPresence: String = "",
    @ColumnInfo(name = "ephemeral_duration")
    val ephemeralDuration: Int = 0,
    @ColumnInfo(name = "is_community_parent", defaultValue = "0")
    val isCommunityParent: Boolean = false,
    @ColumnInfo(name = "parent_group_jid", defaultValue = "''")
    val parentGroupJid: String = "",
    @ColumnInfo(name = "is_default_subgroup", defaultValue = "0")
    val isDefaultSubgroup: Boolean = false,
    @ColumnInfo(name = "is_locked", defaultValue = "0")
    val isLocked: Boolean = false,
    @ColumnInfo(name = "local_archive_override", defaultValue = "0")
    val localArchiveOverride: Int = 0
) {
    /** True for empty DM stubs with no preview or message ID (e.g. unchatted @lid contacts). */
    fun isPhantomEmptyDm(): Boolean =
        !isGroup &&
            !isCommunityParent &&
            !jid.endsWith("@newsletter") &&
            lastMessagePreview.isBlank() &&
            lastMessageId.isNullOrBlank()
}

@Immutable
@Entity(
    tableName = "messages",
    indices = [
        Index(value = ["chat_jid", "timestamp", "id"]),
        Index(value = ["is_view_once", "timestamp"]),
        Index(value = ["chat_jid", "is_pinned"]),
        Index(value = ["sender_jid"]),
        Index(value = ["quoted_sender"])
    ]
)
data class MessageEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    override val id: String,
    @ColumnInfo(name = "chat_jid")
    override val chatJid: String,
    @ColumnInfo(name = "sender_jid")
    override val senderJid: String,
    @ColumnInfo(name = "sender_name")
    override val senderName: String = "",
    @ColumnInfo(name = "is_from_me")
    override val isFromMe: Boolean = false,
    @ColumnInfo(name = "timestamp")
    override val timestamp: Long,
    @ColumnInfo(name = "body")
    override val body: String = "",
    @ColumnInfo(name = "msg_type")
    override val msgType: String = "TEXT",
    @ColumnInfo(name = "mime_type")
    override val mimeType: String = "",
    @ColumnInfo(name = "local_media_path")
    override val localMediaPath: String? = null,
    @ColumnInfo(name = "media_sha256")
    override val mediaSha256: String? = null,
    @ColumnInfo(name = "file_size")
    override val fileSize: Long = 0L,
    @ColumnInfo(name = "duration_sec")
    override val durationSec: Int = 0,
    @ColumnInfo(name = "waveform_csv")
    override val waveformCsv: String = "",
    @ColumnInfo(name = "audio_transcript")
    override val audioTranscript: String? = null,
    @ColumnInfo(name = "delivery_status")
    override val deliveryStatus: String = "SENT", // PENDING, SENT, DELIVERED, READ, PLAYED
    @ColumnInfo(name = "is_deleted_by_sender")
    override val isDeletedBySender: Boolean = false,
    @ColumnInfo(name = "deleted_at")
    override val deletedAt: Long = 0L,
    @ColumnInfo(name = "is_edited")
    override val isEdited: Boolean = false,
    @ColumnInfo(name = "edited_at")
    override val editedAt: Long = 0L,
    @ColumnInfo(name = "is_view_once")
    override val isViewOnce: Boolean = false,
    @ColumnInfo(name = "view_once_state")
    override val viewOnceState: String = "NONE", // NONE, AVAILABLE, STRIPPED
    @ColumnInfo(name = "is_ephemeral")
    override val isEphemeral: Boolean = false,
    @ColumnInfo(name = "ephemeral_duration")
    override val ephemeralDuration: Int = 0,
    @ColumnInfo(name = "ephemeral_start")
    override val ephemeralStart: Long = 0L,
    @ColumnInfo(name = "quoted_id")
    override val quotedId: String? = null,
    @ColumnInfo(name = "quoted_sender")
    override val quotedSender: String? = null,
    @ColumnInfo(name = "quoted_body")
    override val quotedBody: String? = null,
    @ColumnInfo(name = "mentions_csv")
    override val mentionsCsv: String = "",
    @ColumnInfo(name = "reaction_summary")
    override val reactionSummary: String = "",
    @ColumnInfo(name = "is_pinned", defaultValue = "0")
    override val isPinned: Boolean = false,
    @ColumnInfo(name = "pinned_until", defaultValue = "0")
    override val pinnedUntil: Long = 0L,
    @ColumnInfo(name = "pinned_at", defaultValue = "0")
    override val pinnedAt: Long = 0L,
    @ColumnInfo(name = "delivered_at", defaultValue = "0")
    override val deliveredAt: Long = 0L,
    @ColumnInfo(name = "read_at", defaultValue = "0")
    override val readAt: Long = 0L,
    @ColumnInfo(name = "played_at", defaultValue = "0")
    override val playedAt: Long = 0L,
    // Link preview card (from the sender's message, or built by Wupp when sending).
    @ColumnInfo(name = "link_url", defaultValue = "")
    override val linkUrl: String = "",
    @ColumnInfo(name = "link_title", defaultValue = "")
    override val linkTitle: String = "",
    @ColumnInfo(name = "link_description", defaultValue = "")
    override val linkDescription: String = "",
    @ColumnInfo(name = "link_thumb_path", defaultValue = "")
    override val linkThumbPath: String = "",
    /** Photo/video size the sender reported, so the bubble has its real shape before download. 0 = unknown. */
    @ColumnInfo(name = "media_width", defaultValue = "0")
    override val mediaWidth: Int = 0,
    @ColumnInfo(name = "media_height", defaultValue = "0")
    override val mediaHeight: Int = 0,
    /** WhatsApp also delivered an HD copy of this photo/video (hidden as a duplicate, #412). */
    @ColumnInfo(name = "has_hd_copy", defaultValue = "0")
    override val hasHdCopy: Boolean = false,
    /**
     * Type of the message this one replies to (IMAGE, VIDEO, GIF, PTT, AUDIO, DOCUMENT, STICKER),
     * or empty for text or unknown. Lets the reply bar show the right icon and a translated label
     * even when the quoted message isn't stored here (#481).
     */
    @ColumnInfo(name = "quoted_type", defaultValue = "")
    override val quotedType: String = "",
    /**
     * A business message's buttons, list and cards, as the bridge read them (msgType INTERACTIVE).
     * JSON; empty for every other message. See [com.wa.beastclient.ui.components.parseInteractiveCard].
     */
    @ColumnInfo(name = "interactive_json", defaultValue = "")
    override val interactiveJson: String = "",
    /** WhatsApp marked this message as forwarded. */
    @ColumnInfo(name = "is_forwarded", defaultValue = "0")
    override val isForwarded: Boolean = false,
    /** WhatsApp's forward count: 0 on a first forward, 5 or more shows "Forwarded many times". */
    @ColumnInfo(name = "forwarding_score", defaultValue = "0")
    override val forwardingScore: Int = 0,
    /** Photos and videos sent together share their album's id; the chat shows them in one bubble. */
    @ColumnInfo(name = "album_parent_id", defaultValue = "")
    override val albumParentId: String = "",
    /** Sent to you through the sender's broadcast list; it shows in their own chat with a broadcast icon. */
    @ColumnInfo(name = "is_broadcast", defaultValue = "0")
    override val isBroadcast: Boolean = false
) : ChatMessage {
    /** A stored message always carries the text it was read with. */
    override val isBodyCut: Boolean get() = false
}

@Fts4(contentEntity = MessageEntity::class)
@Entity(tableName = "messages_fts")
data class MessageFtsEntity(
    @ColumnInfo(name = "body")
    val body: String,
    @ColumnInfo(name = "audio_transcript")
    val audioTranscript: String?
)

/**
 * One row per (message, actor) so a participant switching or removing their reaction only
 * affects their own entry. `actor` is [MessageReactionEntity.ME_ACTOR] for this account.
 */
@Entity(
    tableName = "message_reactions",
    primaryKeys = ["message_id", "actor"],
    indices = [
        Index(value = ["message_id"]),
        Index(value = ["actor"])
    ]
)
data class MessageReactionEntity(
    @ColumnInfo(name = "message_id")
    val messageId: String,
    @ColumnInfo(name = "actor")
    val actor: String,
    @ColumnInfo(name = "emoji")
    val emoji: String,
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long
) {
    companion object {
        const val ME_ACTOR = "me"
        const val LEGACY_PREFIX = "legacy:"
    }
}

@Entity(
    tableName = "message_edits",
    indices = [Index(value = ["message_id", "edited_at"])]
)
data class MessageEditEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    @ColumnInfo(name = "message_id")
    val messageId: String,
    @ColumnInfo(name = "old_text")
    val oldText: String,
    @ColumnInfo(name = "edited_at")
    val editedAt: Long
)

@Entity(
    tableName = "statuses",
    indices = [
        Index(value = ["timestamp"]),
        Index(value = ["sender_jid"])
    ]
)
data class StatusEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "sender_jid")
    val senderJid: String,
    @ColumnInfo(name = "sender_name")
    val senderName: String = "",
    @ColumnInfo(name = "caption")
    val caption: String = "",
    @ColumnInfo(name = "msg_type")
    val msgType: String = "IMAGE",
    @ColumnInfo(name = "mime_type")
    val mimeType: String = "",
    @ColumnInfo(name = "local_media_path")
    val localMediaPath: String? = null,
    @ColumnInfo(name = "timestamp")
    val timestamp: Long,
    @ColumnInfo(name = "is_revoked")
    val isRevoked: Boolean = false,
    @ColumnInfo(name = "revoked_at")
    val revokedAt: Long = 0L,
    @ColumnInfo(name = "is_viewed", defaultValue = "0")
    val isViewed: Boolean = false
)

@Entity(
    tableName = "presence_logs",
    indices = [Index(value = ["jid", "timestamp"])]
)
data class PresenceLogEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    @ColumnInfo(name = "jid")
    val jid: String,
    @ColumnInfo(name = "contact_name")
    val contactName: String = "",
    @ColumnInfo(name = "state")
    val state: String, // ONLINE, OFFLINE
    @ColumnInfo(name = "timestamp")
    val timestamp: Long
)

@Entity(
    tableName = "profile_history",
    indices = [Index(value = ["jid", "captured_at"])]
)
data class ProfileHistoryEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    @ColumnInfo(name = "jid")
    val jid: String,
    @ColumnInfo(name = "contact_name")
    val contactName: String = "",
    @ColumnInfo(name = "avatar_path")
    val avatarPath: String? = null,
    @ColumnInfo(name = "about_text")
    val aboutText: String = "",
    @ColumnInfo(name = "captured_at")
    val capturedAt: Long
)

@Entity(tableName = "privacy_rules")
data class PrivacyRuleEntity(
    @PrimaryKey
    @ColumnInfo(name = "jid")
    val jid: String, // "__GLOBAL__" or specific contact/group JID
    @ColumnInfo(name = "send_read_receipts")
    val sendReadReceipts: Boolean = false,
    @ColumnInfo(name = "send_played_receipts")
    val sendPlayedReceipts: Boolean = false,
    @ColumnInfo(name = "send_chat_presence")
    val sendChatPresence: Boolean = false
)

@Entity(
    tableName = "group_receipts",
    primaryKeys = ["message_id", "participant_jid"],
    indices = [Index(value = ["participant_jid"])]
)
data class GroupReceiptEntity(
    @ColumnInfo(name = "message_id")
    val messageId: String,
    @ColumnInfo(name = "participant_jid")
    val participantJid: String,
    @ColumnInfo(name = "participant_name")
    val participantName: String = "",
    @ColumnInfo(name = "status")
    val status: String, // DELIVERED, READ, PLAYED
    @ColumnInfo(name = "timestamp")
    val timestamp: Long
)

/** The options of a poll message (#443). The question is the message body. */
@Entity(tableName = "polls")
data class PollEntity(
    @PrimaryKey
    @ColumnInfo(name = "message_id")
    val messageId: String,
    @ColumnInfo(name = "chat_jid")
    val chatJid: String,
    /** JSON array of option names, in the order the creator wrote them. */
    @ColumnInfo(name = "options_json")
    val optionsJson: String,
    /** 1 = one answer; more = several answers allowed. */
    @ColumnInfo(name = "selectable_count")
    val selectableCount: Int = 1
)

/**
 * One row per (poll, voter): the options that voter picked last. `voter` is
 * [PollVoteEntity.ME] for this account. An empty option list means they took their vote back.
 */
@Entity(
    tableName = "poll_votes",
    primaryKeys = ["poll_id", "voter"],
    indices = [Index(value = ["poll_id"])]
)
data class PollVoteEntity(
    @ColumnInfo(name = "poll_id")
    val pollId: String,
    @ColumnInfo(name = "voter")
    val voter: String,
    /** The voter's id as WhatsApp sent it, used to show their name. */
    @ColumnInfo(name = "voter_jid")
    val voterJid: String,
    @ColumnInfo(name = "options_json")
    val optionsJson: String,
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long
) {
    companion object {
        const val ME = "me"
    }
}

/**
 * A message waiting to go out because there was no connection when it was sent. The message
 * itself is in `messages` under the same id with a clock; this row holds what is needed to send
 * it, and is removed once WhatsApp has it.
 */
@Entity(
    tableName = "outbox",
    indices = [Index(value = ["created_at"])]
)
data class OutboxEntity(
    @PrimaryKey
    @ColumnInfo(name = "message_id")
    val messageId: String,
    @ColumnInfo(name = "chat_jid")
    val chatJid: String,
    /** TEXT, CONTACT, LOCATION or MEDIA. */
    @ColumnInfo(name = "kind")
    val kind: String,
    /** The send's fields, as JSON (see `OutboxPayload`). */
    @ColumnInfo(name = "payload_json")
    val payloadJson: String,
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
    /** Tries made while connected. Tries cut short by losing the connection don't count. */
    @ColumnInfo(name = "attempts", defaultValue = "0")
    val attempts: Int = 0,
    @ColumnInfo(name = "last_error", defaultValue = "")
    val lastError: String = "",
    /**
     * When the message first went out to WhatsApp (0 = never). The row stays until WhatsApp
     * confirms it has the message, so a message that went out is never treated as unsent: it can
     * only be deleted for everyone, and edits go out as edits.
     */
    @ColumnInfo(name = "sent_at", defaultValue = "0")
    val sentAt: Long = 0L
)

/** A contact's WhatsApp @username (#98), learned from the normal contact sync. */
@Entity(tableName = "contact_usernames")
data class ContactUsernameEntity(
    @PrimaryKey
    @ColumnInfo(name = "jid")
    val jid: String,
    @ColumnInfo(name = "username")
    val username: String,
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long
)

@Entity(tableName = "contacts")
data class ContactEntity(
    @PrimaryKey
    @ColumnInfo(name = "jid")
    val jid: String,
    @ColumnInfo(name = "name")
    val name: String,
    @ColumnInfo(name = "about_text", defaultValue = "''")
    val aboutText: String = "",
    @ColumnInfo(name = "avatar_path")
    val avatarPath: String? = null,
    @ColumnInfo(name = "is_saved", defaultValue = "0")
    val isSaved: Boolean = false,
    @ColumnInfo(name = "updated_at", defaultValue = "0")
    val updatedAt: Long = 0L
)

/**
 * Durable buffer for edits, deletes, reactions, and pins that arrive before their target message
 * is stored locally (Part A2.8). Replayed in arrival order (`id ASC`) as soon as the message lands.
 */
@Entity(
    tableName = "orphan_events",
    indices = [
        Index(value = ["target_message_id", "id"]),
        Index(value = ["created_at"])
    ]
)
data class OrphanEventEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    @ColumnInfo(name = "target_message_id")
    val targetMessageId: String,
    @ColumnInfo(name = "event_type")
    val eventType: String,
    @ColumnInfo(name = "payload_json")
    val payloadJson: String,
    @ColumnInfo(name = "event_ts", defaultValue = "0")
    val eventTs: Long = 0L,
    @ColumnInfo(name = "created_at", defaultValue = "0")
    val createdAt: Long = 0L
)

/**
 * One member of a group, as the group info screen and the @mention list show it (Part A3.11).
 * Room owns this list: screens read it from here, and the server is asked again only when a
 * member-change notification marks it stale or the saved copy is old ([GroupMemberSyncEntity]).
 */
@Entity(
    tableName = "group_members",
    primaryKeys = ["group_jid", "member_jid"],
    indices = [Index(value = ["member_jid"])]
)
data class GroupMemberEntity(
    @ColumnInfo(name = "group_jid")
    val groupJid: String,
    /** The member's id as the group lists it (LID or phone JID). */
    @ColumnInfo(name = "member_jid")
    val memberJid: String,
    /** The member's phone JID when WhatsApp shared it, else empty. */
    @ColumnInfo(name = "phone_jid", defaultValue = "''")
    val phoneJid: String = "",
    @ColumnInfo(name = "is_admin", defaultValue = "0")
    val isAdmin: Boolean = false,
    @ColumnInfo(name = "is_super_admin", defaultValue = "0")
    val isSuperAdmin: Boolean = false
)

/** The id screens use for this member: the phone JID when known, like the old bridge list. */
fun GroupMemberEntity.displayJid(): String =
    phoneJid.takeIf { it.endsWith("@s.whatsapp.net") } ?: memberJid

/** When a group's member list was last fetched, and whether a change has made it stale (Part A3.11). */
@Entity(tableName = "group_member_sync")
data class GroupMemberSyncEntity(
    @PrimaryKey
    @ColumnInfo(name = "group_jid")
    val groupJid: String,
    @ColumnInfo(name = "refreshed_at", defaultValue = "0")
    val refreshedAt: Long = 0L,
    @ColumnInfo(name = "is_stale", defaultValue = "0")
    val isStale: Boolean = false
)

/**
 * Account data read from WhatsApp that a screen shows: own profile, account privacy settings and
 * the blocklist (Part A3.11). One JSON row per [key], so the screen opens from the phone and the
 * server is asked again only after [updatedAt] is older than the cooldown.
 */
@Entity(tableName = "account_cache")
data class AccountCacheEntity(
    @PrimaryKey
    @ColumnInfo(name = "key")
    val key: String,
    @ColumnInfo(name = "json")
    val json: String,
    @ColumnInfo(name = "updated_at", defaultValue = "0")
    val updatedAt: Long = 0L
) {
    companion object {
        const val OWN_PROFILE = "own_profile"
        const val PRIVACY = "account_privacy"
        const val BLOCKLIST = "blocklist"
    }
}
