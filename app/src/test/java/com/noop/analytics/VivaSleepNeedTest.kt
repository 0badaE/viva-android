package com.noop.analytics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Viva's sleep need: the base, plus the previous day's strain, minus its naps, plus a share of last night's shortfall. */
class VivaSleepNeedTest {
    private val base = 480.0

    @Test
    fun aShortNightCarriesHalfItsShortfallAsDebt() {
        // 260 min asleep against a 500 min need with no debt: half the 240-minute shortfall comes back as debt.
        val next = RestScorer.nightNeed(RestScorer.NightNeed(500.0, 0.0), 260.0, previousDayStrain21 = 4.0, previousNapMin = 0.0, baselineMin = base)
        assertEquals(120.0, next.debtMin, 1e-9)
        assertEquals(base + RestScorer.strainNeedMin(4.0) + 120.0, next.needMin, 1e-9)
    }

    @Test
    fun aNapComesOffTheNextNightsNeed() {
        // 460 min asleep against 540 on a night scored 80, then a 45 min nap: 9/14 of the 80-minute shortfall is
        // carried and the nap comes off the base.
        val next = RestScorer.nightNeed(
            RestScorer.NightNeed(540.0, 60.0), 460.0, previousDayStrain21 = 7.0, previousNapMin = 45.0, previousSleepPerf = 80.0,
            baselineMin = base,
        )
        assertEquals(80.0 * 9.0 / 14.0, next.debtMin, 1e-9)
        assertEquals(base + RestScorer.strainNeedMin(7.0) - 45.0 + 80.0 * 9.0 / 14.0, next.needMin, 1e-9)
    }

    @Test
    fun strainAddsMinutesFasterAsTheDayGetsHarder() {
        assertEquals(0.0, RestScorer.strainNeedMin(null), 0.0)
        assertEquals(1.5, RestScorer.strainNeedMin(4.0), 1.0)
        assertEquals(18.1, RestScorer.strainNeedMin(12.0), 0.2)
        assertEquals(29.0, RestScorer.strainNeedMin(14.0), 1.5)
    }

    @Test
    fun aRestedWearerOwesNothingAndTheNeedIsNeverCappedAtNineAndAHalfHours() {
        assertEquals(0.0, RestScorer.nightNeed(RestScorer.NightNeed(480.0, 0.0), 500.0, 4.0, 0.0, baselineMin = base).debtMin, 0.0)
        // A long debt pushes past the old 9.5 h cap.
        assertTrue(RestScorer.nightNeed(RestScorer.NightNeed(600.0, 120.0), 300.0, 12.0, 0.0, baselineMin = base).needMin > 570.0)
    }

    @Test
    fun theBaseIsTheWearersOwnFigureElseTheAutomaticOne() {
        assertEquals(456.0, RestScorer.baselineNeedMin(UserProfile(age = 35.0)), 0.0)                       // adults: 7.6 h average
        assertEquals(540.0, RestScorer.baselineNeedMin(UserProfile(age = 15.0)), 0.0)                       // under 18: 9 h
        assertEquals(456.0, RestScorer.baselineNeedMin(UserProfile(age = 0.0)), 0.0)                        // unknown age: adult
        assertEquals(470.0, RestScorer.baselineNeedMin(UserProfile(age = 35.0, sleepBaselineMin = 470.0)), 0.0)
        assertEquals(456.0, RestScorer.baselineNeedMin(UserProfile(age = 35.0, sleepBaselineMin = 0.0)), 0.0) // 0 is unset
        // Settings shows and steps from the same automatic figure the score uses.
        assertEquals(RestScorer.baselineNeedMin(UserProfile(age = 35.0)), RestScorer.autoBaselineNeedMin(35), 0.0)
    }
}
