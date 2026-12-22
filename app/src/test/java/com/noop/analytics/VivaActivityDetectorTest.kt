package com.noop.analytics

import com.noop.analytics.VivaActivityDetector.Kind
import com.noop.analytics.VivaActivityDetector.Minute
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VivaActivityDetectorTest {
    // Resting 60, maximum 180: the reserve is 120 bpm, so 30 % is 96 bpm and 45 % is 114 bpm.
    private val rest = 60.0
    private val max = 180.0

    private fun span(from: Long, n: Int, bpm: Double, motion: Double? = null, steps: Double? = null, cls: Int? = null, skin: Double? = null) =
        (0 until n).map { Minute(from + it, bpm, motion, steps, cls, skin) }

    private fun detect(m: List<Minute>) = VivaActivityDetector.detect(m, rest, max)

    @Test
    fun aBriskWalkIsLoggedAsWalking() {
        val found = detect(span(1000, 20, 110.0, motion = 0.25, steps = 90.0, cls = 1))
        assertEquals(1, found.size)
        assertEquals(Kind.WALKING, found[0].kind)
        assertEquals(1000 * 60L, found[0].startSec)
        assertEquals(1020 * 60L, found[0].endSec)
    }

    @Test
    fun aRaisedHeartRateSittingStillIsNotAnActivity() {
        assertTrue(detect(span(1000, 30, 105.0, motion = 0.05)).isEmpty())
    }

    @Test
    fun aHighHeartRateCountsWithoutMotionAsAGeneralActivity() {
        val found = detect(span(1000, 20, 120.0, motion = 0.05))
        assertEquals(listOf(Kind.ACTIVITY), found.map { it.kind })
    }

    @Test
    fun shortBoutsAreDroppedAndShortGapsAreJoined() {
        assertTrue(detect(span(1000, 10, 110.0, motion = 0.25)).isEmpty())
        val joined = detect(span(1000, 8, 110.0, motion = 0.25) + span(1008, 3, 70.0) + span(1011, 8, 110.0, motion = 0.25))
        assertEquals(1, joined.size)
        assertEquals(19 * 60L, joined[0].endSec - joined[0].startSec)
    }

    @Test
    fun aShowerAfterAWalkIsNotPartOfIt() {
        val found = detect(span(1000, 20, 110.0, motion = 0.25, steps = 90.0, cls = 1) + span(1020, 10, 105.0, motion = 0.2, skin = 36.2))
        assertEquals(1, found.size)
        assertEquals(1020 * 60L, found[0].endSec)
        assertTrue(detect(span(1000, 20, 105.0, motion = 0.2, skin = 36.2)).isEmpty())
    }

    @Test
    fun warmSkinWithLittleMotionIsASauna() {
        assertEquals(listOf(Kind.SAUNA), detect(span(1000, 15, 96.0, motion = 0.02, skin = 34.0)).map { it.kind })
    }

    @Test
    fun theStrapsRunningClassMakesARun() {
        assertEquals(listOf(Kind.RUNNING), detect(span(1000, 20, 150.0, motion = 0.6, steps = 160.0, cls = 2)).map { it.kind })
    }

    @Test
    fun minutesTakeTheStepCounterAcrossItsWrap() {
        val steps = listOf(com.noop.data.StepSample("d", 6000, 65_530), com.noop.data.StepSample("d", 6030, 4, activityClass = 1))
        val hr = listOf(com.noop.data.HrBucket(bucket = 6000, avgBpm = 100.0, minBpm = 100.0, maxBpm = 100.0))
        val m = VivaActivityDetector.minutes(hr, emptyList(), steps, emptyList()).single()
        assertEquals(10.0, m.steps!!, 0.0)
        assertEquals(1, m.stepClass)
    }
}
