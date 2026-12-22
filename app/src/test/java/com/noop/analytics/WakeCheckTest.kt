package com.noop.analytics

import com.noop.data.SleepSession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class WakeCheckTest {
    private val zone = ZoneId.of("America/Toronto")
    private fun ts(text: String) = LocalDateTime.parse(text).atZone(zone).toEpochSecond()
    private fun night(from: String, to: String) = SleepSession("my-whoop-noop", ts(from), ts(to))

    @Test
    fun theNightIsTheLongestOfAtLeastThreeHoursEndingThatDay() {
        val nap = night("2030-06-09T19:00", "2030-06-09T21:00")
        val main = night("2030-06-10T00:00", "2030-06-10T07:00")
        val laterDoze = night("2030-06-10T07:10", "2030-06-10T09:00")
        assertEquals(main, WakeCheck.mainNight(listOf(nap, main, laterDoze), LocalDate.of(2030, 6, 10), zone))
        // A nap alone is never the night the question is about.
        assertNull(WakeCheck.mainNight(listOf(nap), LocalDate.of(2030, 6, 9), zone))
    }

    @Test
    fun theWearerCountsAsUpOnlyAfterFortyFiveMinutesOfDataPastTheNight() {
        val main = night("2030-06-10T00:00", "2030-06-10T07:00")
        assertFalse(WakeCheck.awake(main, ts("2030-06-10T07:44")))
        assertTrue(WakeCheck.awake(main, ts("2030-06-10T07:45")))
        assertFalse(WakeCheck.awake(main, null))
    }

    @Test
    fun theNapIsWhatFollowsTheCloseWithoutItsWakeEdges() {
        // A detection that bridged the night and the doze: night to 6000, 40 min awake, 60 min asleep, then awake.
        val bridged = DetectedSleep(
            start = 0, end = 12_600, efficiency = 0.8, restingHR = 55, avgHRV = 49.0,
            stages = listOf(
                StageSegment(0, 6_000, "deep"), StageSegment(6_000, 8_400, "wake"), StageSegment(8_400, 10_800, "light"),
                StageSegment(10_800, 12_000, "rem"), StageSegment(12_000, 12_600, "wake"),
            ),
        )
        val nap = WakeCheck.afterClose(bridged, cut = 6_100)!!
        assertEquals(8_400L, nap.start)
        assertEquals(12_000L, nap.end)
        assertEquals(listOf("light", "rem"), nap.stages.map { it.stage })
        // A night that ended before the close leaves nothing, and neither does a stir shorter than a nap.
        assertNull(WakeCheck.afterClose(bridged.copy(end = 6_000), cut = 6_100))
        assertNull(WakeCheck.afterClose(bridged, cut = 11_500))
    }

    @Test
    fun sleepRunningOnPastTheCloseIsTheNightNotANap() {
        // "End sleep" at 6000, but the strap reads the wearer, up in bed, asleep again two minutes later for an hour.
        fun asleepAgainAt(ts: Long) = DetectedSleep(
            start = 0, end = 9_600, efficiency = 0.9, restingHR = 55, avgHRV = 49.0,
            stages = listOf(StageSegment(0, 6_000, "deep"), StageSegment(6_000, ts, "wake"), StageSegment(ts, 9_600, "light")),
        )
        assertNull(WakeCheck.afterClose(asleepAgainAt(6_120), cut = 6_000))
        // Fifteen minutes up is the edge: one second later the same sleep is a nap.
        assertNull(WakeCheck.afterClose(asleepAgainAt(6_900), cut = 6_000))
        assertEquals(6_901L, WakeCheck.afterClose(asleepAgainAt(6_901), cut = 6_000)!!.start)
    }

    @Test
    fun aCloseCapsOnlyItsOwnDayAndChangesOnlyThatDaysCacheKey() {
        val cuts = mapOf("2030-06-08" to 500L)
        assertEquals(500L, WakeCheck.capped(cuts, "2030-06-08", 900L))
        assertEquals(400L, WakeCheck.capped(cuts, "2030-06-08", 400L))
        assertEquals(900L, WakeCheck.capped(cuts, "2030-06-07", 900L))
        assertEquals("k|wake=500", WakeCheck.keyed("k", cuts, "2030-06-08"))
        assertEquals("k", WakeCheck.keyed("k", cuts, "2030-06-07"))
    }

    @Test
    fun anOlderClosedDayIsSearchedForNapsAgainOnlyWhenItsMotionChanged() {
        val recent = setOf("2030-06-10", "2030-06-11")
        assertTrue(WakeCheck.searchAgain("2030-06-11", recent, gravityRows = 10, searchedAt = 10.0))
        assertTrue(WakeCheck.searchAgain("2030-06-09", recent, gravityRows = 10, searchedAt = null))
        assertTrue(WakeCheck.searchAgain("2030-06-09", recent, gravityRows = 900, searchedAt = 10.0))
        assertFalse(WakeCheck.searchAgain("2030-06-09", recent, gravityRows = 10, searchedAt = 10.0))
    }
}
