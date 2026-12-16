package com.wa.beastclient.core.service

/**
 * WhatsApp's "@all" (#766): one mention that alerts every member of a group. In groups of more
 * than this many people only admins can use it.
 */
internal const val MENTION_ALL_OPEN_GROUP_MAX = 32

private val MENTION_ALL_TOKEN = Regex("(?<![\\w@])@all(?!\\w)", RegexOption.IGNORE_CASE)

/** True when [text] has an "@all" of its own (not "bob@all.com" or "@allison"). */
internal fun textHasMentionAll(text: String): Boolean = MENTION_ALL_TOKEN.containsMatchIn(text)

/**
 * Whether you may use "@all" here: anyone in a group of up to [MENTION_ALL_OPEN_GROUP_MAX]
 * people, only admins above that. A count of 0 means the members aren't saved yet; WhatsApp
 * then decides.
 */
internal fun canMentionAll(memberCount: Int, isSelfAdmin: Boolean): Boolean =
    isSelfAdmin || memberCount <= MENTION_ALL_OPEN_GROUP_MAX

/** Matches a user part (before "@" and ":") against your phone and LID user parts. */
internal fun isOwnUser(jid: String, ownUser: String, ownLidUser: String): Boolean {
    val user = jid.trim().substringBefore("@").substringBefore(":")
    if (user.isBlank()) return false
    return (ownUser.isNotBlank() && user == ownUser) || (ownLidUser.isNotBlank() && user == ownLidUser)
}
