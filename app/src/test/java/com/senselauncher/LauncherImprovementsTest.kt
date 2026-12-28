package com.senselauncher

import com.senselauncher.data.apps.AppCategory
import com.senselauncher.data.apps.AppInfo
import com.senselauncher.data.prefs.DockEntry
import com.senselauncher.data.prefs.PullDownAction
import com.senselauncher.data.prefs.RefreshRateMode
import com.senselauncher.intelligence.SmartSearch
import com.senselauncher.system.PullDownTarget
import com.senselauncher.system.SystemPanelHelper
import com.senselauncher.ui.DisplayModeCandidate
import com.senselauncher.ui.RefreshRateSelector
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LauncherImprovementsTest {

    @Test
    fun refreshRateSelects120HzAndCaps144HzPanel() {
        val modes = listOf(
            DisplayModeCandidate(1, 1080, 2400, 60f, listOf(90f, 120f, 144f)),
            DisplayModeCandidate(2, 1080, 2400, 90f, listOf(60f, 120f, 144f)),
            DisplayModeCandidate(3, 1080, 2400, 120.00001f, listOf(60f, 90f, 144f)),
            DisplayModeCandidate(4, 1080, 2400, 144f, listOf(60f, 90f, 120f)),
            DisplayModeCandidate(5, 1440, 3200, 120f, listOf(60f)) // different resolution ignored
        )

        val selection = RefreshRateSelector.selectDisplayMode(
            modes = modes,
            currentModeId = 1,
            requestedMode = RefreshRateMode.ADAPTIVE_120,
            isPowerSaveMode = false
        )

        assertEquals(3, selection.preferredModeId)
        assertTrue(selection.targetHz in 119.8f..120.2f)
        assertTrue(selection.supportsSeamlessHighRefresh)
        assertEquals(60, selection.minSupportedHz)
        assertEquals(144, selection.maxSupportedHz)
    }

    @Test
    fun refreshRateYieldsInPowerSaveAndRespects60HzCap() {
        val modes = listOf(
            DisplayModeCandidate(1, 1080, 2400, 60f, listOf(120f)),
            DisplayModeCandidate(2, 1080, 2400, 120f, listOf(60f))
        )

        val powerSave = RefreshRateSelector.selectDisplayMode(
            modes = modes,
            currentModeId = 2,
            requestedMode = RefreshRateMode.ADAPTIVE_120,
            isPowerSaveMode = true
        )
        assertEquals(0, powerSave.preferredModeId)
        assertEquals(0f, powerSave.preferredRefreshRate, 0.01f)

        val cap60 = RefreshRateSelector.selectDisplayMode(
            modes = modes,
            currentModeId = 2,
            requestedMode = RefreshRateMode.RATE_60,
            isPowerSaveMode = false
        )
        assertEquals(1, cap60.preferredModeId)
        assertEquals(60f, cap60.preferredRefreshRate, 0.01f)

        val system = RefreshRateSelector.selectDisplayMode(
            modes = modes,
            currentModeId = 2,
            requestedMode = RefreshRateMode.SYSTEM_DEFAULT,
            isPowerSaveMode = false
        )
        assertEquals(0, system.preferredModeId)
    }

    @Test
    fun refreshRateHandles60HzOnlyDisplayWithoutForcingMode() {
        val modes = listOf(
            DisplayModeCandidate(1, 1080, 2340, 60f)
        )
        val selection = RefreshRateSelector.selectDisplayMode(
            modes = modes,
            currentModeId = 1,
            requestedMode = RefreshRateMode.ADAPTIVE_120,
            isPowerSaveMode = false
        )
        assertEquals(0, selection.preferredModeId)
        assertEquals(60, selection.maxSupportedHz)
    }

    @Test
    fun dockEntrySerializationPreservesOrderAndSpecialCharacters() {
        val entries = listOf(
            DockEntry.App("com.android.dialer"),
            DockEntry.Shortcut("com.android.chrome", "new|tab%1", "New Tab | Incognito\nTest"),
            DockEntry.App("com.spotify.music")
        )
        val raw = DockEntry.serializeList(entries)
        val parsed = DockEntry.deserializeList(raw)
        assertEquals(entries, parsed)

        // Legacy raw package compatibility
        val legacy = DockEntry.deserialize("org.mozilla.firefox")
        assertEquals(DockEntry.App("org.mozilla.firefox"), legacy)
    }

    @Test
    fun pullDownTargetResolvesSplitNotificationsQuickSettingsAndOff() {
        assertEquals(PullDownTarget.NOTIFICATIONS, SystemPanelHelper.resolvePullDownTarget(PullDownAction.SPLIT, 0.2f))
        assertEquals(PullDownTarget.QUICK_SETTINGS, SystemPanelHelper.resolvePullDownTarget(PullDownAction.SPLIT, 0.7f))
        assertEquals(PullDownTarget.NOTIFICATIONS, SystemPanelHelper.resolvePullDownTarget(PullDownAction.NOTIFICATIONS, 0.95f))
        assertEquals(PullDownTarget.QUICK_SETTINGS, SystemPanelHelper.resolvePullDownTarget(PullDownAction.QUICK_SETTINGS, 0.05f))
        assertNull(SystemPanelHelper.resolvePullDownTarget(PullDownAction.OFF, 0.5f))
    }

    @Test
    fun smartSearchUsesPrecomputedTokens() {
        val apps = listOf(
            AppInfo("com.google.android.apps.maps", "Google Maps", "Maps", null, AppCategory.TOOLS),
            AppInfo("com.example.note", "Quick Note_Pad", "Note", null, AppCategory.PRODUCTIVITY)
        )
        assertEquals("com.google.android.apps.maps", SmartSearch.searchApps("gm", apps, emptyMap()).first().packageName)
        assertEquals("com.example.note", SmartSearch.searchApps("qn", apps, emptyMap()).first().packageName)
        assertEquals("com.example.note", SmartSearch.searchApps("pad", apps, emptyMap()).first().packageName)
    }
}
