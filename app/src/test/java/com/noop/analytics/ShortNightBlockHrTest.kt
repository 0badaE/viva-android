package com.noop.analytics

import com.noop.data.HrSample
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A short still block at night that keeps a near-waking heart rate is lying awake in bed, not sleep. */
class ShortNightBlockHrTest {
    private val day = 86_400L

    /** One sample a second over [start, end) at [bpm]. */
    private fun hr(start: Long, end: Long, bpm: Int) = (start until end).map { HrSample("x", it, bpm) }

    private fun block(startH: Int, minutes: Int) = (day + startH * 3600L).let { SleepStager.Period("sleep", it, it + minutes * 60L) }

    @Test
    fun aShortNightBlockAboveTheSleepingBandIsDropped() {
        val p = block(1, 70)                                   // 01:00-02:10, UTC
        val sleeping = 60.0
        assertFalse(SleepStager.passesShortNightBlockHR(p, hr(p.start, p.end, 73), sleeping, 0L))   // 1.22 x
        assertTrue(SleepStager.passesShortNightBlockHR(p, hr(p.start, p.end, 66), sleeping, 0L))    // 1.10 x
    }

    @Test
    fun longRunsDaytimeRunsAndMissingBandsAreLeftToTheOtherGates() {
        val sleeping = 60.0
        val night = block(0, 4 * 60)                           // four hours: a night, not a block
        assertTrue(SleepStager.passesShortNightBlockHR(night, hr(night.start, night.end, 75), sleeping, 0L))
        val afternoon = block(14, 70)                          // centred in the daytime band
        assertTrue(SleepStager.passesShortNightBlockHR(afternoon, hr(afternoon.start, afternoon.end, 75), sleeping, 0L))
        val p = block(1, 70)
        assertTrue(SleepStager.passesShortNightBlockHR(p, hr(p.start, p.end, 75), null, 0L))
        assertTrue(SleepStager.passesShortNightBlockHR(p, hr(p.start, p.start + 10, 75), sleeping, 0L))  // too few samples
    }
}
