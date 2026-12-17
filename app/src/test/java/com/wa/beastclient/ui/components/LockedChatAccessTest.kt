package com.wa.beastclient.ui.components

import com.wa.beastclient.domain.security.AppLockConfig
import com.wa.beastclient.domain.security.AppLockMode
import org.junit.Assert.assertEquals
import org.junit.Test

/** #649: a hidden locked chat can't be opened from New chat, search or a link without unlocking. */
class LockedChatAccessTest {

    private val hiding = AppLockConfig(mode = AppLockMode.DEVICE, hideLockedChatsBehindLock = true)
    private val locked = setOf("923001234567@s.whatsapp.net")

    private fun access(
        jid: String,
        cfg: AppLockConfig = hiding,
        lockedJids: Set<String>? = locked,
        unlocked: Set<String> = emptySet(),
        revealed: Boolean = false,
        aliasOf: (String) -> String? = { null }
    ) = lockedChatAccess(jid, lockedJids, unlocked, cfg, revealed, aliasOf)

    @Test
    fun hiddenLockedChatAsksToUnlock() {
        assertEquals(LockedChatAccess.LOCKED, access("923001234567@s.whatsapp.net"))
    }

    @Test
    fun otherChatsOpenAsUsual() {
        assertEquals(LockedChatAccess.OPEN, access("923009999999@s.whatsapp.net"))
    }

    @Test
    fun sameChatThroughItsLidStillAsks() {
        val alias = mapOf("1111@lid" to "923001234567@s.whatsapp.net")
        assertEquals(LockedChatAccess.LOCKED, access("1111@lid", aliasOf = { alias[it] }))
        // Device suffix on the address doesn't slip past it either.
        assertEquals(LockedChatAccess.LOCKED, access("923001234567:12@s.whatsapp.net"))
    }

    @Test
    fun opensOnceUnlockedOrRevealed() {
        assertEquals(
            LockedChatAccess.OPEN,
            access("923001234567@s.whatsapp.net", unlocked = setOf("923001234567@s.whatsapp.net"))
        )
        assertEquals(LockedChatAccess.OPEN, access("923001234567@s.whatsapp.net", revealed = true))
    }

    @Test
    fun noGateWhenLockedChatsArentHidden() {
        val notHiding = AppLockConfig(mode = AppLockMode.DEVICE, hideLockedChatsBehindLock = false)
        assertEquals(LockedChatAccess.OPEN, access("923001234567@s.whatsapp.net", cfg = notHiding))
        // Hidden with nothing to unlock with: Home shows them with one tap, so no gate here either.
        val noLock = AppLockConfig(mode = AppLockMode.OFF, hideLockedChatsBehindLock = true)
        assertEquals(LockedChatAccess.OPEN, access("923001234567@s.whatsapp.net", cfg = noLock))
    }

    @Test
    fun secretCodeAloneStillGates() {
        val secretOnly = AppLockConfig(mode = AppLockMode.OFF, hideLockedChatsBehindLock = true, hasSecretCode = true)
        assertEquals(LockedChatAccess.LOCKED, access("923001234567@s.whatsapp.net", cfg = secretOnly))
    }

    @Test
    fun waitsWhileTheLockedListLoads() {
        assertEquals(LockedChatAccess.UNKNOWN, access("923001234567@s.whatsapp.net", lockedJids = null))
    }
}
