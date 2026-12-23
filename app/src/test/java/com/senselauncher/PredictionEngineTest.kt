package com.senselauncher

import com.senselauncher.data.apps.AppCategory
import com.senselauncher.data.apps.AppInfo
import com.senselauncher.data.db.AppFeedbackEntity
import com.senselauncher.data.db.AppTransitionEntity
import com.senselauncher.data.db.LaunchEventEntity
import com.senselauncher.intelligence.ContextSnapshot
import com.senselauncher.intelligence.PredictionEngine
import com.senselauncher.intelligence.SmartSearch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class PredictionEngineTest {

    private val engine = PredictionEngine(halfLifeDays = 14.0)
    private val now = 1_766_500_000_000L

    private fun event(
        pkg: String,
        hour: Int,
        daysAgo: Double = 0.0,
        headphones: Boolean = false,
        charging: Boolean = false,
        network: String = "WIFI",
        dayOfWeek: Int = Calendar.WEDNESDAY,
        isWeekend: Boolean = false
    ) = LaunchEventEntity(
        packageName = pkg,
        timestamp = now - (daysAgo * 86_400_000.0).toLong(),
        hourOfDay = hour,
        dayOfWeek = dayOfWeek,
        isWeekend = isWeekend,
        previousPackage = null,
        isCharging = charging,
        batteryPercent = 80,
        networkType = network,
        headphonesConnected = headphones,
        source = "DRAWER"
    )

    private fun ctx(
        hour: Int = 20,
        previous: String? = null,
        headphones: Boolean = false,
        charging: Boolean = false,
        network: String = "WIFI",
        dayOfWeek: Int = Calendar.WEDNESDAY,
        isWeekend: Boolean = false
    ) = ContextSnapshot(
        timestamp = now,
        hourOfDay = hour,
        dayOfWeek = dayOfWeek,
        isWeekend = isWeekend,
        previousPackage = previous,
        isCharging = charging,
        batteryPercent = 80,
        networkType = network,
        headphonesConnected = headphones
    )

    @Test
    fun circularHourDistanceWrapsAroundMidnight() {
        assertEquals(2.0, PredictionEngine.circularHourDistance(23, 1), 0.001)
        assertEquals(0.0, PredictionEngine.circularHourDistance(8, 8), 0.001)
        assertEquals(12.0, PredictionEngine.circularHourDistance(0, 12), 0.001)
    }

    @Test
    fun timeOfDayAffinityRanksEveningAppFirst() {
        val events = listOf(
            event("com.morning.news", hour = 8),
            event("com.morning.news", hour = 8),
            event("com.morning.news", hour = 9),
            event("com.evening.tv", hour = 20),
            event("com.evening.tv", hour = 20),
            event("com.evening.tv", hour = 21)
        )

        val ranked = engine.rankApps(
            installedPackages = setOf("com.morning.news", "com.evening.tv"),
            excludedPackages = emptySet(),
            events = events,
            transitionsFromPrevious = emptyList(),
            feedbackByPackage = emptyMap(),
            context = ctx(hour = 20)
        )

        assertEquals("com.evening.tv", ranked.first().packageName)
        assertTrue(ranked.first().reasons.any { it.contains("8 PM") })
    }

    @Test
    fun sequenceTransitionBoostsNextApp() {
        val events = listOf(
            event("com.music", hour = 14),
            event("com.maps", hour = 14),
            event("com.notes", hour = 14),
            event("com.notes", hour = 14)
        )
        val transitions = listOf(
            AppTransitionEntity(fromPackage = "com.music", toPackage = "com.maps", count = 8, lastOccurredAt = now)
        )

        val ranked = engine.rankApps(
            installedPackages = setOf("com.music", "com.maps", "com.notes"),
            excludedPackages = setOf("com.music"),
            events = events,
            transitionsFromPrevious = transitions,
            feedbackByPackage = emptyMap(),
            context = ctx(hour = 14, previous = "com.music"),
            labelLookup = { if (it == "com.music") "Spotify" else it }
        )

        assertEquals("com.maps", ranked.first().packageName)
        assertTrue(ranked.first().reasons.any { it.contains("Spotify") })
    }

    @Test
    fun headphonesContextBoostsAudioApp() {
        val events = listOf(
            event("com.podcasts", hour = 12, headphones = true),
            event("com.podcasts", hour = 12, headphones = true),
            event("com.podcasts", hour = 12, headphones = true),
            event("com.reader", hour = 12, headphones = false),
            event("com.reader", hour = 12, headphones = false),
            event("com.reader", hour = 12, headphones = false)
        )

        val ranked = engine.rankApps(
            installedPackages = setOf("com.podcasts", "com.reader"),
            excludedPackages = emptySet(),
            events = events,
            transitionsFromPrevious = emptyList(),
            feedbackByPackage = emptyMap(),
            context = ctx(hour = 12, headphones = true)
        )

        assertEquals("com.podcasts", ranked.first().packageName)
        assertTrue(ranked.first().reasons.any { it.contains("Headphones") })
    }

    @Test
    fun recencyDecayPrefersRecentHabit() {
        val events = listOf(
            event("com.old.habit", hour = 10, daysAgo = 50.0),
            event("com.old.habit", hour = 10, daysAgo = 52.0),
            event("com.new.habit", hour = 10, daysAgo = 0.5),
            event("com.new.habit", hour = 10, daysAgo = 1.0)
        )

        val ranked = engine.rankApps(
            installedPackages = setOf("com.old.habit", "com.new.habit"),
            excludedPackages = emptySet(),
            events = events,
            transitionsFromPrevious = emptyList(),
            feedbackByPackage = emptyMap(),
            context = ctx(hour = 10)
        )

        assertEquals("com.new.habit", ranked.first().packageName)
    }

    @Test
    fun excludedPackagesAreNeverReturned() {
        val events = listOf(
            event("com.secret", hour = 10),
            event("com.visible", hour = 10)
        )
        val ranked = engine.rankApps(
            installedPackages = setOf("com.secret", "com.visible"),
            excludedPackages = setOf("com.secret"),
            events = events,
            transitionsFromPrevious = emptyList(),
            feedbackByPackage = mapOf("com.secret" to AppFeedbackEntity("com.secret", 10, 10, 10, now)),
            context = ctx(hour = 10)
        )

        assertEquals(1, ranked.size)
        assertEquals("com.visible", ranked.first().packageName)
    }

    @Test
    fun smartSearchSupportsAcronymsAndMath() {
        val apps = listOf(
            AppInfo("com.google.android.apps.maps", "Google Maps", "Maps", null, AppCategory.TOOLS),
            AppInfo("com.google.android.gm", "Gmail", "Gmail", null, AppCategory.PRODUCTIVITY)
        )

        val acronymResults = SmartSearch.searchApps("gm", apps, emptyMap())
        assertTrue(acronymResults.isNotEmpty())

        assertEquals("168", SmartSearch.evaluateMath("24*7"))
        assertEquals("30", SmartSearch.evaluateMath("(10+5)*2"))
        assertEquals("2.5", SmartSearch.evaluateMath("5/2"))
        assertNull(SmartSearch.evaluateMath("gmail"))
        assertNotNull(SmartSearch.evaluateMath("12+34"))
    }
}
