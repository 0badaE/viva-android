package com.noop.analytics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VivaRecoveryTest {
    // Thirty nights alternating around 50 ms, so both medians are 50 and ln(HRV) varies by about 0.15.
    private val past = (0 until 30).map { if (it % 2 == 0) 50.0 * kotlin.math.exp(0.15) else 50.0 * kotlin.math.exp(-0.15) }
    private val need = 480.0
    private fun score(hrv: Double, sleptShare: Double) = VivaRecovery.score(hrv, past, sleptShare * need, need)!!

    @Test
    fun higherHrvThanUsualReadsHigher() {
        val low = score(45.0, 0.9)
        val usual = score(50.0, 0.9)
        val high = score(55.0, 0.9)
        assertTrue(low < usual && usual < high)
        assertTrue(usual in 55.0..85.0)
    }

    @Test
    fun sleepShortOfTheNeedCostsLittleAbove65PercentAndSteeplyBelow() {
        val gentle = score(50.0, 0.95) - score(50.0, 0.85)
        val steep = score(50.0, 0.65) - score(50.0, 0.55)
        assertTrue(gentle > 0.0)
        assertTrue(steep > 3 * gentle)
        // Sleeping past the need adds nothing.
        assertEquals(score(50.0, 1.0), score(50.0, 1.3), 1e-12)
    }

    @Test
    fun needsTenEarlierNightsAndASleepNeed() {
        assertNull(VivaRecovery.score(50.0, past.take(9), 420.0, need))
        assertNull(VivaRecovery.score(50.0, past, 420.0, 0.0))
    }

    @Test
    fun theSaveStepRescoresOnlyDaysWithTenEarlierNightsASleepAndANeed() {
        fun daily(i: Int, hrv: Double, asleep: Double? = 420.0) =
            com.noop.data.DailyMetric(deviceId = "x", day = "1970-01-%02d".format(i), avgHrv = hrv, recovery = 1.0, totalSleepMin = asleep)
        val earlier = (1..9).map { daily(it, past[it]) }
        val window = listOf(daily(10, 50.0), daily(11, 50.0), daily(12, 50.0, asleep = null), daily(13, 50.0))
        val rows = window.take(3).map { com.noop.data.MetricSeriesRow("x", it.day, "sleep_need_min", need) }
        val out = IntelligencePersistence.withVivaRecovery(window, rows, earlier)
        assertEquals(1.0, out[0].recovery!!, 0.0)   // nine earlier nights: kept
        assertEquals(VivaRecovery.score(50.0, earlier.map { it.avgHrv!! } + 50.0, 420.0, need)!!, out[1].recovery!!, 1e-12)
        assertEquals(1.0, out[2].recovery!!, 0.0)   // no minutes asleep: kept
        assertEquals(1.0, out[3].recovery!!, 0.0)   // no sleep need: kept
    }
}
