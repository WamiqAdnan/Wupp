package com.wa.beastclient.ui.components

import com.wa.beastclient.domain.appearance.HomeAppearanceManager
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * The tab editor is the one place to choose tabs, so showing or hiding Groups or Channels there
 * (or from the bar) must also flip the setting that gives them their own tab.
 */
class NavTabVisibilityTest {

    private val groupsCalls = mutableListOf<Boolean>()
    private val channelsCalls = mutableListOf<Boolean>()

    private fun set(tabId: Int, visible: Boolean) = setNavTabVisible(
        tabId,
        visible,
        onSetSeparateGroups = { groupsCalls += it },
        onSetSeparateChannels = { channelsCalls += it }
    )

    @Before
    fun reset() {
        HomeAppearanceManager.update { it.copy(hiddenNavTabs = emptySet()) }
    }

    @After
    fun cleanUp() = reset()

    @Test
    fun channelsTabFlipsTheSeparateChannelsSetting() {
        set(6, visible = false)
        assertEquals(listOf(false), channelsCalls)
        assertTrue(groupsCalls.isEmpty())
        assertTrue(6 in HomeAppearanceManager.config.value.hiddenNavTabs)

        set(6, visible = true)
        assertEquals(listOf(false, true), channelsCalls)
        assertFalse(6 in HomeAppearanceManager.config.value.hiddenNavTabs)
    }

    @Test
    fun groupsTabFlipsTheSeparateGroupsSetting() {
        set(4, visible = true)
        assertEquals(listOf(true), groupsCalls)
        assertTrue(channelsCalls.isEmpty())
        assertFalse(4 in HomeAppearanceManager.config.value.hiddenNavTabs)
    }

    @Test
    fun otherTabsOnlyChangeWhatIsHidden() {
        set(5, visible = false)
        assertTrue(groupsCalls.isEmpty())
        assertTrue(channelsCalls.isEmpty())
        assertTrue(5 in HomeAppearanceManager.config.value.hiddenNavTabs)
    }
}
