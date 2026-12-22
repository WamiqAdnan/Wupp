package com.wa.beastclient.ui.navigation

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

/**
 * Type-safe Navigation 3 routes for Wupp's top-level authenticated experience.
 */
@Serializable
sealed interface WuppRoute : NavKey {
    @Serializable
    data object Home : WuppRoute

    @Serializable
    data class Chat(val chatJid: String) : WuppRoute

    @Serializable
    data class ContactInfo(val chatJid: String) : WuppRoute
}

/** Short screen name for the slow-frame log ("home", "chat", "contact_info"). Never a JID. */
fun perfScreenLabel(key: NavKey?): String = when (key) {
    null, WuppRoute.Home -> "home"
    is WuppRoute.Chat -> "chat"
    is WuppRoute.ContactInfo -> "contact_info"
    else -> "other"
}

/**
 * Pure back-stack transition helpers operating on any [MutableList] of [NavKey]
 * (both Navigation 3's `NavBackStack` at runtime and plain lists in JVM unit tests).
 */
object WuppBackStackOps {

    fun resetToHome(backStack: MutableList<NavKey>) {
        if (backStack.size == 1 && backStack.firstOrNull() == WuppRoute.Home) return
        backStack.clear()
        backStack.add(WuppRoute.Home)
    }

    fun resetToHomeOnAccountGenerationChange(
        backStack: MutableList<NavKey>,
        previousGeneration: Long,
        currentGeneration: Long
    ): Boolean {
        if (previousGeneration == currentGeneration) return false
        resetToHome(backStack)
        return true
    }

    /**
     * Opens [chatJid] on top of [WuppRoute.Home], replacing any previous chat/contact-info
     * stack so pressing Back from a chat always returns cleanly to Home.
     */
    fun openChat(backStack: MutableList<NavKey>, chatJid: String) {
        val clean = chatJid.trim()
        if (clean.isEmpty()) return
        val target = WuppRoute.Chat(clean)
        if (backStack.size == 2 && backStack[0] == WuppRoute.Home && backStack[1] == target) {
            return
        }
        backStack.clear()
        backStack.add(WuppRoute.Home)
        backStack.add(target)
    }

    /** Most screens kept behind the one on top, so a long chain of jumps can't grow forever. */
    const val MAX_DEPTH = 12

    /**
     * Opens [chatJid] from inside the app (a number or link tapped in a chat, "Message" in contact
     * info...). It goes on top, so Back returns to where the user was. If that chat is already
     * open further down, the stack goes back to it instead of stacking a copy.
     */
    fun pushChat(backStack: MutableList<NavKey>, chatJid: String) {
        val clean = chatJid.trim()
        if (clean.isEmpty()) return
        if (backStack.isEmpty() || backStack.first() != WuppRoute.Home) {
            backStack.add(0, WuppRoute.Home)
        }
        val target = WuppRoute.Chat(clean)
        val existing = backStack.indexOf(target)
        if (existing >= 0) {
            while (backStack.size > existing + 1) backStack.removeAt(backStack.lastIndex)
            return
        }
        backStack.add(target)
        while (backStack.size > MAX_DEPTH) backStack.removeAt(1)
    }

    /**
     * Pushes [WuppRoute.ContactInfo] on top of the current route (Home or Chat),
     * avoiding duplicate consecutive ContactInfo entries.
     */
    fun openContactInfo(backStack: MutableList<NavKey>, chatJid: String) {
        val clean = chatJid.trim()
        if (clean.isEmpty()) return
        if (backStack.isEmpty()) {
            backStack.add(WuppRoute.Home)
        }
        val target = WuppRoute.ContactInfo(clean)
        when (val top = backStack.lastOrNull()) {
            target -> return
            is WuppRoute.ContactInfo -> backStack[backStack.lastIndex] = target
            else -> backStack.add(target)
        }
    }

    /**
     * Pops the top entry while always preserving [WuppRoute.Home] as the root.
     */
    fun popBack(backStack: MutableList<NavKey>): Boolean {
        if (backStack.size <= 1) return false
        backStack.removeAt(backStack.lastIndex)
        return true
    }

    fun activeChatJid(backStack: List<NavKey>): String? =
        (backStack.lastOrNull() as? WuppRoute.Chat)?.chatJid

    fun hasActiveConversationRoute(backStack: List<NavKey>): Boolean =
        backStack.any { it is WuppRoute.Chat || it is WuppRoute.ContactInfo }
}
