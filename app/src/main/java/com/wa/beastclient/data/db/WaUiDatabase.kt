package com.wa.beastclient.data.db

import android.content.Context
import android.os.Build
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.wa.beastclient.domain.accounts.AccountManager
import java.io.File

@Database(
    entities = [
        ChatEntity::class,
        MessageEntity::class,
        MessageFtsEntity::class,
        MessageEditEntity::class,
        StatusEntity::class,
        PresenceLogEntity::class,
        ProfileHistoryEntity::class,
        PrivacyRuleEntity::class,
        GroupReceiptEntity::class,
        ContactEntity::class,
        MessageReactionEntity::class,
        PollEntity::class,
        PollVoteEntity::class,
        ContactUsernameEntity::class,
        OutboxEntity::class,
        OrphanEventEntity::class,
        GroupMemberEntity::class,
        GroupMemberSyncEntity::class,
        AccountCacheEntity::class
    ],
    version = 23,
    exportSchema = true
)
abstract class WaUiDatabase : RoomDatabase() {
    abstract fun waDao(): WaDao

    companion object {
        @Volatile
        private var INSTANCE: WaUiDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE chats ADD COLUMN is_community_parent INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE chats ADD COLUMN parent_group_jid TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE chats ADD COLUMN is_default_subgroup INTEGER NOT NULL DEFAULT 0")
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `contacts` (
                        `jid` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `about_text` TEXT NOT NULL DEFAULT '',
                        `avatar_path` TEXT,
                        `is_saved` INTEGER NOT NULL DEFAULT 0,
                        `updated_at` INTEGER NOT NULL DEFAULT 0,
                        PRIMARY KEY(`jid`)
                    )
                    """.trimIndent()
                )
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE chats ADD COLUMN is_locked INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE chats ADD COLUMN local_archive_override INTEGER NOT NULL DEFAULT 0")
            }
        }

        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `message_reactions` (`message_id` TEXT NOT NULL, " +
                        "`actor` TEXT NOT NULL, `emoji` TEXT NOT NULL, `updated_at` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`message_id`, `actor`))"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_message_reactions_message_id` " +
                        "ON `message_reactions` (`message_id`)"
                )
            }
        }

        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE messages ADD COLUMN is_pinned INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE messages ADD COLUMN pinned_until INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE messages ADD COLUMN pinned_at INTEGER NOT NULL DEFAULT 0")
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_messages_chat_jid_is_pinned` " +
                        "ON `messages` (`chat_jid`, `is_pinned`)"
                )
            }
        }

        private val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE chats ADD COLUMN last_message_sender_name TEXT NOT NULL DEFAULT ''")
                db.execSQL(
                    "UPDATE chats SET last_message_sender_name = COALESCE(" +
                        "(SELECT CASE " +
                            "WHEN sender_name != '' THEN sender_name " +
                            "WHEN sender_jid != '' AND instr(sender_jid, '@') > 1 THEN substr(sender_jid, 1, instr(sender_jid, '@') - 1) " +
                            "ELSE '' " +
                        "END " +
                        "FROM messages " +
                        "WHERE messages.chat_jid = chats.jid " +
                            "AND messages.is_from_me = 0 " +
                        "ORDER BY timestamp DESC, rowid DESC LIMIT 1), " +
                        "''" +
                    ") WHERE is_group = 1"
                )
            }
        }

        private val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE statuses ADD COLUMN is_viewed INTEGER NOT NULL DEFAULT 0")
            }
        }

        private val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE messages ADD COLUMN delivered_at INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE messages ADD COLUMN read_at INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE messages ADD COLUMN played_at INTEGER NOT NULL DEFAULT 0")
            }
        }

        internal val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_messages_sender_jid` ON `messages` (`sender_jid`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_messages_quoted_sender` ON `messages` (`quoted_sender`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_message_reactions_actor` ON `message_reactions` (`actor`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_statuses_sender_jid` ON `statuses` (`sender_jid`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_group_receipts_participant_jid` ON `group_receipts` (`participant_jid`)")
            }
        }

        internal val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE messages ADD COLUMN link_url TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE messages ADD COLUMN link_title TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE messages ADD COLUMN link_description TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE messages ADD COLUMN link_thumb_path TEXT NOT NULL DEFAULT ''")
            }
        }

        internal val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE messages ADD COLUMN media_width INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE messages ADD COLUMN media_height INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE messages ADD COLUMN has_hd_copy INTEGER NOT NULL DEFAULT 0")
            }
        }

        /** Polls (#443) and contact usernames (#98). */
        internal val MIGRATION_12_13 = object : Migration(12, 13) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `polls` (`message_id` TEXT NOT NULL, `chat_jid` TEXT NOT NULL, " +
                        "`options_json` TEXT NOT NULL, `selectable_count` INTEGER NOT NULL, PRIMARY KEY(`message_id`))"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `poll_votes` (`poll_id` TEXT NOT NULL, `voter` TEXT NOT NULL, " +
                        "`voter_jid` TEXT NOT NULL, `options_json` TEXT NOT NULL, `updated_at` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`poll_id`, `voter`))"
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_poll_votes_poll_id` ON `poll_votes` (`poll_id`)")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `contact_usernames` (`jid` TEXT NOT NULL, `username` TEXT NOT NULL, " +
                        "`updated_at` INTEGER NOT NULL, PRIMARY KEY(`jid`))"
                )
            }
        }

        /** Type of the replied-to message, for the reply bar's icon and label (#481). */
        internal val MIGRATION_13_14 = object : Migration(13, 14) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE messages ADD COLUMN quoted_type TEXT NOT NULL DEFAULT ''")
            }
        }

        /** Messages sent with no connection, kept until they go out. */
        internal val MIGRATION_14_15 = object : Migration(14, 15) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `outbox` (`message_id` TEXT NOT NULL, `chat_jid` TEXT NOT NULL, " +
                        "`kind` TEXT NOT NULL, `payload_json` TEXT NOT NULL, `created_at` INTEGER NOT NULL, " +
                        "`attempts` INTEGER NOT NULL DEFAULT 0, `last_error` TEXT NOT NULL DEFAULT '', " +
                        "PRIMARY KEY(`message_id`))"
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_outbox_created_at` ON `outbox` (`created_at`)")
            }
        }

        /** Business messages with buttons, lists and cards keep what they show here. */
        internal val MIGRATION_15_16 = object : Migration(15, 16) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE messages ADD COLUMN interactive_json TEXT NOT NULL DEFAULT ''")
            }
        }

        /** Forwarded label: whether a message was forwarded and how many times. */
        internal val MIGRATION_16_17 = object : Migration(16, 17) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE messages ADD COLUMN is_forwarded INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE messages ADD COLUMN forwarding_score INTEGER NOT NULL DEFAULT 0")
            }
        }

        internal val MIGRATION_17_18 = object : Migration(17, 18) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE messages ADD COLUMN album_parent_id TEXT NOT NULL DEFAULT ''")
            }
        }

        /** Broadcast list messages: marked so the chat can show a broadcast icon on them. */
        internal val MIGRATION_18_19 = object : Migration(18, 19) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE messages ADD COLUMN is_broadcast INTEGER NOT NULL DEFAULT 0")
            }
        }

        /** Durable orphan table for edits/deletes/reactions/pins arriving before their message (Part A2.8). */
        internal val MIGRATION_19_20 = object : Migration(19, 20) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `orphan_events` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `target_message_id` TEXT NOT NULL,
                        `event_type` TEXT NOT NULL,
                        `payload_json` TEXT NOT NULL,
                        `event_ts` INTEGER NOT NULL DEFAULT 0,
                        `created_at` INTEGER NOT NULL DEFAULT 0
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_orphan_events_target_message_id_id` " +
                        "ON `orphan_events` (`target_message_id`, `id`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_orphan_events_created_at` " +
                        "ON `orphan_events` (`created_at`)"
                )
            }
        }

        /** Composite (chat_jid, timestamp, id) index eliminates temp B-tree sorts on chat queries (Part A3.2). */
        internal val MIGRATION_20_21 = object : Migration(20, 21) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_messages_chat_jid_timestamp_id` " +
                        "ON `messages` (`chat_jid`, `timestamp`, `id`)"
                )
                db.execSQL("DROP INDEX IF EXISTS `index_messages_chat_jid_timestamp`")
            }
        }

        /**
         * Room owns what screens show (Part A3.11): group members with their roles, when each
         * group's list was last fetched, and cached account data (profile, privacy, blocklist).
         */
        internal val MIGRATION_21_22 = object : Migration(21, 22) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `group_members` (" +
                        "`group_jid` TEXT NOT NULL, " +
                        "`member_jid` TEXT NOT NULL, " +
                        "`phone_jid` TEXT NOT NULL DEFAULT '', " +
                        "`is_admin` INTEGER NOT NULL DEFAULT 0, " +
                        "`is_super_admin` INTEGER NOT NULL DEFAULT 0, " +
                        "PRIMARY KEY(`group_jid`, `member_jid`))"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_group_members_member_jid` " +
                        "ON `group_members` (`member_jid`)"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `group_member_sync` (" +
                        "`group_jid` TEXT NOT NULL, " +
                        "`refreshed_at` INTEGER NOT NULL DEFAULT 0, " +
                        "`is_stale` INTEGER NOT NULL DEFAULT 0, " +
                        "PRIMARY KEY(`group_jid`))"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `account_cache` (" +
                        "`key` TEXT NOT NULL, " +
                        "`json` TEXT NOT NULL, " +
                        "`updated_at` INTEGER NOT NULL DEFAULT 0, " +
                        "PRIMARY KEY(`key`))"
                )
            }
        }

        /** A queued message remembers when it first went out, while it waits for WhatsApp's ack. */
        internal val MIGRATION_22_23 = object : Migration(22, 23) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `outbox` ADD COLUMN `sent_at` INTEGER NOT NULL DEFAULT 0")
            }
        }

        fun getInstance(context: Context): WaUiDatabase {
            AccountManager.init(context)
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    WaUiDatabase::class.java,
                    AccountManager.roomDatabaseFile(context).absolutePath
                )
                    .addMigrations(
                        MIGRATION_1_2,
                        MIGRATION_2_3,
                        MIGRATION_3_4,
                        MIGRATION_4_5,
                        MIGRATION_5_6,
                        MIGRATION_6_7,
                        MIGRATION_7_8,
                        MIGRATION_8_9,
                        MIGRATION_9_10,
                        MIGRATION_10_11,
                        MIGRATION_11_12,
                        MIGRATION_12_13,
                        MIGRATION_13_14,
                        MIGRATION_14_15,
                        MIGRATION_15_16,
                        MIGRATION_16_17,
                        MIGRATION_17_18,
                        MIGRATION_18_19,
                        MIGRATION_19_20,
                        MIGRATION_20_21,
                        MIGRATION_21_22,
                        MIGRATION_22_23
                    )
                    .setJournalMode(JournalMode.WRITE_AHEAD_LOGGING)
                    .addCallback(ConnectionSetupCallback)
                    .fallbackToDestructiveMigration()
                    .build()
                    .also { INSTANCE = it }
            }
        }

        /** Statements kept compiled per connection; 100 is the framework's maximum (Part A3.8). */
        const val SQL_STATEMENT_CACHE_SIZE = 100

        /**
         * Connection setup at open (Part A3.8).
         *
         * - Statement cache: the framework keeps 25 compiled statements per connection by default.
         *   The DAO has far more than that in regular use (message insert, chat refresh, receipts,
         *   invalidation), so most statements were compiled again each time. Android's SQLite
         *   guide recommends raising it to the maximum.
         * - Sync mode: WAL with `synchronous = NORMAL` skips an fsync on every commit and syncs
         *   at checkpoints instead; a crash can lose the last commits, never corrupt the file.
         *   Android 9+ already opens WAL connections with NORMAL unless the device maker changed
         *   it. A plain `PRAGMA` only reaches the one connection it runs on (SQLite treats it as
         *   read-only, so the pool hands it a reader, not the writer), so on Android 11+ it's set
         *   for every connection, current and future. Only in WAL: rollback journals need FULL.
         */
        internal fun configureConnections(db: SupportSQLiteDatabase) {
            runCatching { db.setMaxSqlCacheSize(SQL_STATEMENT_CACHE_SIZE) }
            runCatching { db.query("PRAGMA busy_timeout = 10000;").use { it.moveToFirst() } }
            if (!db.isWriteAheadLoggingEnabled) return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                runCatching { db.execPerConnectionSQL("PRAGMA synchronous = NORMAL", null) }
            } else {
                runCatching { db.query("PRAGMA synchronous = NORMAL;").use { it.moveToFirst() } }
            }
        }

        internal object ConnectionSetupCallback : Callback() {
            override fun onOpen(db: SupportSQLiteDatabase) {
                super.onOpen(db)
                configureConnections(db)
            }
        }

        fun closeAndResetInstance() {
            synchronized(this) {
                runCatching { INSTANCE?.close() }
                INSTANCE = null
            }
        }
    }
}
