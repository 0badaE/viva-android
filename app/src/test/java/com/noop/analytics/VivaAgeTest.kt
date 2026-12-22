package com.noop.analytics

import com.noop.analytics.VivaAge.Metric
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VivaAgeTest {
    private val age = 40.0
    private val sex = "male"

    @Test
    fun meetingABenchmarkAddsNothingAndFallingShortAdds() {
        for (m in Metric.entries) assertEquals(m.name, 0.0, VivaAge.impact(m, VivaAge.benchmark(m, age, sex), age, sex), 1e-12)
        // Steps count on the reference's scale: 1,700 of its steps short x 0.0005, read on Viva's scale.
        assertEquals(0.85, VivaAge.impact(Metric.STEPS, 6000.0 * VivaAge.STEP_SCALE, age, sex), 1e-9)
        assertEquals(-0.3, VivaAge.impact(Metric.RESTING_HR, 57.0, age, sex), 1e-9)       // lower is better
        assertEquals(0.3, VivaAge.impact(Metric.RESTING_HR, 63.0, age, sex), 1e-9)
    }

    @Test
    fun creditIsCappedAndSomeMetricsNeverGoGreen() {
        assertEquals(-Metric.STEPS.maxCredit, VivaAge.impact(Metric.STEPS, 30000.0, age, sex), 1e-12)
        assertEquals(3.85, VivaAge.impact(Metric.STEPS, 0.0, age, sex), 1e-9)               // 7,700 short, under the 4-year cap
        assertEquals(Metric.RESTING_HR.maxCost, VivaAge.impact(Metric.RESTING_HR, 120.0, age, sex), 1e-12)
        assertEquals(0.0, VivaAge.impact(Metric.LEAN_MASS, 95.0, age, sex), 0.0)
        assertTrue(VivaAge.benchmark(Metric.LEAN_MASS, age, "female") < VivaAge.benchmark(Metric.LEAN_MASS, age, "male"))
        // An older peer's VO2 max benchmark is lower, so the same fitness earns more credit with age.
        assertTrue(VivaAge.benchmark(Metric.VO2_MAX, 60.0, sex) < VivaAge.benchmark(Metric.VO2_MAX, 30.0, sex))
    }

    private val end = LocalDate.of(2030, 6, 30)
    private fun days(n: Int, steps: Double, from: LocalDate = end.minusDays(n - 1L)) = (0 until n).map {
        VivaAge.Day(from.plusDays(it.toLong()), sleepHours = 7.5, consistencyPct = 75.0, steps = steps, zone13Min = 20.0, strengthMin = 0.0)
    }

    @Test
    fun weeklyMetricsSumOverTheWornWeeks() {
        // 20 minutes a day for 28 days is 140 minutes a week; no strength logged is zero, not missing.
        val avg = VivaAge.averages(days(28, 5000.0), end.minusDays(27), end).values
        assertEquals(140.0 / 60.0, avg.getValue(Metric.ZONES_1_3), 1e-9)
        assertEquals(0.0, avg.getValue(Metric.STRENGTH), 0.0)
        assertEquals(0.0, avg.getValue(Metric.ZONES_4_5), 0.0)   // no hard minutes is zero hard minutes
        assertTrue(Metric.VO2_MAX !in avg)                       // no estimate is left out
    }

    @Test
    fun weeklyMetricsCountAPartWeekAsAWholeOne() {
        // A new history of 22 days inside a longer window, 120 strength minutes: 120 over 4 whole weeks, as the
        // reference app spreads them, not over 22 / 7.
        val worn = days(22, 5000.0).mapIndexed { i, d -> if (i < 3) d.copy(strengthMin = 40.0) else d }
        val avg = VivaAge.averages(worn, end.minusDays(27), end).values
        assertEquals(120.0 / 4 / 60, avg.getValue(Metric.STRENGTH), 1e-9)
        // A window the history fills keeps the plain rate: 20 minutes a day is 140 a week over any 30 days.
        val full = VivaAge.averages(days(60, 5000.0), end.minusDays(29), end).values
        assertEquals(140.0 / 60.0, full.getValue(Metric.ZONES_1_3), 1e-9)
    }

    @Test
    fun theThirtyDayRateSpreadsANewHistoryOverTheDaysWorn() {
        // 29 days of 20 minutes inside a 30-day window: 140 a week over the 29 / 7 weeks worn, where the
        // six-month reading counts the part week as a whole one (580 over 5 weeks, 116).
        val worn = days(29, 5000.0)
        assertEquals(140.0 / 60.0, VivaAge.averages(worn, end.minusDays(29), end, wholePartWeek = false).values.getValue(Metric.ZONES_1_3), 1e-9)
        val r = VivaAge.compute(worn, end, age, sex)!!
        assertEquals(140.0 / 60.0, r.thirtyDay.values.getValue(Metric.ZONES_1_3), 1e-9)
        assertEquals(116.0 / 60.0, r.sixMonth.values.getValue(Metric.ZONES_1_3), 1e-9)
    }

    @Test
    fun theAgeWaitsFor21NightsAndIsTheRealAgePlusTheImpacts() {
        assertNull(VivaAge.compute(days(20, 5000.0), end, age, sex))
        val r = VivaAge.compute(days(63, 5000.0), end, age, sex)!!
        assertEquals(age + r.impacts.values.sum(), r.age, 1e-9)
        // Pace follows how many years the last 30 days add, here the same habits as the six months (a whole
        // number of weeks, so the history's first week is not a part one).
        assertEquals(1.0 + VivaAge.PACE_PER_YEAR * r.impacts.values.sum(), r.pace, 1e-9)
    }

    @Test
    fun twentyOneNightsUnlockWithinThirtyOneDays() {
        // 21 slept nights spread one every 1.5 days span 31 days: enough; the same spread over 32 days is not.
        fun spread(span: Int) = (0 until 21).map {
            VivaAge.Day(end.minusDays(((span - 1) * it / 20).toLong()), sleepHours = 7.0)
        }
        assertTrue(VivaAge.compute(spread(31), end, age, sex) != null)
        assertNull(VivaAge.compute(spread(32), end, age, sex))
    }

    @Test
    fun theShownAgeUpdatesOnSundaysAndCalibratesForNinetyDays() {
        val wednesday = LocalDate.of(2030, 7, 3)
        assertEquals(LocalDate.of(2030, 6, 30), VivaAge.updateDay(wednesday))       // the Sunday before
        assertEquals(wednesday.minusDays(3), VivaAge.updateDay(wednesday.minusDays(3)))
        // Unlocked well before Sunday: the shown age is Sunday's, not Wednesday's.
        val long = days(60, 5000.0, wednesday.minusDays(59))
        assertEquals(LocalDate.of(2030, 6, 30), VivaAge.shown(long, wednesday, { age }, sex)!!.asOf)
        // First unlocked on Wednesday: shown straight away, as of Wednesday.
        val fresh = days(21, 5000.0, wednesday.minusDays(20))
        assertEquals(wednesday, VivaAge.shown(fresh, wednesday, { age }, sex)!!.asOf)
        assertTrue(VivaAge.compute(days(60, 5000.0), end, age, sex)!!.calibrating)
        assertTrue(!VivaAge.compute(days(120, 5000.0), end, age, sex)!!.calibrating)
    }

    @Test
    fun aBetterMonthSlowsThePace() {
        // Five months at 4,000 steps, then a month at 10,000, against the same five months then a month at 3,000.
        val r = VivaAge.compute(days(150, 4000.0, end.minusDays(179)) + days(30, 10000.0), end, age, sex)!!
        val worse = VivaAge.compute(days(150, 4000.0, end.minusDays(179)) + days(30, 3000.0), end, age, sex)!!
        assertTrue("pace ${r.pace} vs ${worse.pace}", r.pace < worse.pace)
        assertTrue(r.impacts.getValue(Metric.STEPS) > 0.0)   // the six-month average is still short
    }
}
