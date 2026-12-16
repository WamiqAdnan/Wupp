package com.wa.beastclient.core.service

import com.wa.beastclient.ui.screens.MENTION_ALL_TOKEN
import com.wa.beastclient.ui.screens.applyMentionSelection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MentionAllTest {

    @Test
    fun findsAStandaloneAtAll() {
        assertTrue(textHasMentionAll("@all"))
        assertTrue(textHasMentionAll("meeting at 5 @all"))
        assertTrue(textHasMentionAll("(@ALL) look"))
        assertFalse(textHasMentionAll("mail bob@all.com"))
        assertFalse(textHasMentionAll("@allison hi"))
        assertFalse(textHasMentionAll("@everyone"))
        assertFalse(textHasMentionAll("all of you"))
    }

    @Test
    fun anyoneInSmallGroupsAdminsOnlyAbove32() {
        assertTrue(canMentionAll(memberCount = 5, isSelfAdmin = false))
        assertTrue(canMentionAll(memberCount = MENTION_ALL_OPEN_GROUP_MAX, isSelfAdmin = false))
        assertFalse(canMentionAll(memberCount = MENTION_ALL_OPEN_GROUP_MAX + 1, isSelfAdmin = false))
        assertTrue(canMentionAll(memberCount = 500, isSelfAdmin = true))
        // Members not saved yet: let WhatsApp decide.
        assertTrue(canMentionAll(memberCount = 0, isSelfAdmin = false))
    }

    @Test
    fun ownUserMatchesPhoneOrLid() {
        assertTrue(isOwnUser("123:4@s.whatsapp.net", ownUser = "123", ownLidUser = ""))
        assertTrue(isOwnUser("999@lid", ownUser = "123", ownLidUser = "999"))
        assertFalse(isOwnUser("555@s.whatsapp.net", ownUser = "123", ownLidUser = "999"))
        assertFalse(isOwnUser("", ownUser = "", ownLidUser = ""))
    }

    @Test
    fun pickingAllWritesWhatsAppsToken() {
        val (text, cursor) = applyMentionSelection(
            text = "hey @a",
            startIndex = 4,
            cursorIndex = 6,
            displayName = MENTION_ALL_TOKEN
        )
        assertEquals("hey @all ", text)
        assertEquals(text.length, cursor)
        assertTrue(textHasMentionAll(text))
    }
}
