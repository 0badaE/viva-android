package com.noop.ui.viva

import com.noop.analytics.VivaAge
import com.noop.data.DailyMetric
import com.noop.data.DemoValue
import java.time.LocalDate
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VivaAgeDataTest {
    private fun day(d: String, sleep: Double? = 420.0) = DailyMetric(deviceId = "x", day = d, totalSleepMin = sleep, restingHr = 58, steps = 6000)

    @Test
    fun dailyInputsMapAndTheNewestVo2AndBodyFatStandForEveryDay() {
        val extras = VivaDashboardExtras(
            sleepConsistency = mapOf("2030-01-02" to 70.0),
            vo2Max = mapOf("2030-01-01" to 48.0, "2030-01-03" to 41.0),          // an older estimator's row, then the newest
            bodyFatPct = mapOf("2029-12-20" to 25.0, "2030-01-02" to 20.0),
            activityZoneMin = mapOf("2030-01-02" to listOf(5.0, 10.0, 20.0, 30.0, 4.0, 1.0)),
            strengthMin = mapOf("2030-01-02" to 45.0),
        )
        val out = vivaAgeDays(listOf(day("2030-01-01"), day("2030-01-02"), day("2030-01-03", sleep = 0.0)), extras).associateBy { it.date.toString() }
        val jan2 = out.getValue("2030-01-02")
        assertEquals(7.0, jan2.sleepHours!!, 1e-9)
        assertEquals(70.0, jan2.consistencyPct!!, 0.0)
        assertEquals(60.0, jan2.zone13Min!!, 1e-9)          // zones 1-3; zone 0 is not activity effort
        assertEquals(5.0, jan2.zone45Min!!, 1e-9)
        assertEquals(45.0, jan2.strengthMin!!, 0.0)
        assertEquals(80.0, jan2.leanPct!!, 1e-9)            // newest body fat 20 %
        // The newest VO2 stands for every day, also one before it (the age is scored to the Sunday before a
        // Saturday reading); the older estimator's 48 is never used.
        for (d in listOf("2030-01-01", "2030-01-02", "2030-01-03")) assertEquals(41.0, out.getValue(d).vo2!!, 0.0)
        assertEquals(80.0, out.getValue("2030-01-01").leanPct!!, 1e-9)
        assertNull(out.getValue("2030-01-03").sleepHours)   // no sleep is no night, not a zero-hour night
        assertNull(out["2029-12-20"])                       // the older body-fat day adds no day of its own
    }

    @Test
    fun ageOnCountsYearsFromTheDateOfBirth() {
        val dob = LocalDate.of(2000, 1, 1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        assertEquals(30.0, ageOn(dob, LocalDate.of(2030, 1, 1), ZoneOffset.UTC), 0.01)
    }

    /** A number chosen in the demo shows as chosen: a habit moves its own row, never the age or the pace. */
    @Test
    fun demoNumbersStandAlone() {
        val today = LocalDate.of(2030, 1, 6)
        val month = (0L..29L).map { VivaAge.Day(today.minusDays(it), sleepHours = 7.0, steps = 8000.0, restingHr = 60.0) }
        val base = VivaAge.compute(month, today, 40.0, "male")!!
        assertEquals(base, withDemoValues(base, emptyMap(), "male"))
        val out = withDemoValues(base, mapOf(DemoValue.HABIT_STEPS to 1000.0, DemoValue.VIVA_AGE to 33.0), "male")
        assertEquals(33.0, out.age, 0.0)
        assertEquals(base.pace, out.pace, 0.0)
        assertEquals(1000.0, out.sixMonth.values.getValue(VivaAge.Metric.STEPS), 0.0)
        assertEquals(VivaAge.impact(VivaAge.Metric.STEPS, 1000.0, 40.0, "male"), out.impacts.getValue(VivaAge.Metric.STEPS), 0.0)
        assertEquals(base.impacts - VivaAge.Metric.STEPS, out.impacts - VivaAge.Metric.STEPS)
    }

    @Test
    fun aTypedDemoNumberIsHeldToItsLimits() {
        assertEquals(33.4, parseDemoNumber(DemoValue.VIVA_AGE, "33,4")!!, 1e-9)
        assertEquals(3.0, parseDemoNumber(DemoValue.PACE, "9")!!, 0.0)
        assertEquals(-0.5, parseDemoNumber(DemoValue.PACE, "-0.5")!!, 0.0)
        assertEquals(452.0, parseDemoNumber(DemoValue.ASLEEP, "7:32")!!, 0.0)
        assertEquals(7.5, parseDemoNumber(DemoValue.HABIT_SLEEP, "7.5")!!, 1e-9)
        assertNull(parseDemoNumber(DemoValue.STEPS, "abc"))
        for (v in DemoValue.entries) for (n in listOf(v.min, v.max)) assertEquals("$v", n, parseDemoNumber(v, demoNumberText(v, n))!!, 1e-9)
    }
}
