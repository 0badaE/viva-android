package com.noop.analytics

import com.noop.data.DailyMetric
import com.noop.data.SleepSession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DayCycleImportedGapNightTest {
    private fun ts(day: String, hour: Int) = java.time.LocalDate.parse(day).toEpochDay() * 86_400L + hour * 3_600L
    private fun day(d: String, sleeps: List<DetectedSleep> = emptyList()) =
        DayResult(daily = DailyMetric(deviceId = "x-noop", day = d), sleepSessions = sleeps, workouts = emptyList(), recovery = null, strain = null)
    private fun imported(d: String, from: Int, to: Int, stages: String? = """[{"stage":"light","min":300}]""") =
        SleepSession(deviceId = "x", startTs = ts(d, from), endTs = ts(d, to), stagesJSON = stages)

    @Test
    fun anImportedNightStandsInOnlyOnADayWithNoSleepOfItsOwn() {
        val own = DetectedSleep(start = ts("2030-01-01", 1), end = ts("2030-01-01", 8), efficiency = 0.9, stages = emptyList(), restingHR = null, avgHRV = null)
        val nights = listOf(day("2030-01-01", listOf(own)), day("2030-01-02"), day("2030-01-03"), day("2030-01-04"))
        val edits = listOf(SleepSession(deviceId = "x-noop", startTs = ts("2030-01-03", 2), endTs = ts("2030-01-03", 9), userEdited = true))
        val imports = listOf(
            imported("2030-01-01", 2, 9),                // the strap's own night wins
            imported("2030-01-02", 8, 15),               // a day the strap missed: the import starts it
            imported("2030-01-03", 2, 9),                // the user's own edit wins
            imported("2030-01-04", 1, 8, stages = null), // a bare bedtime span says nothing: left out
        )
        val out = DayCycleIntelligenceIntegration.withImportedGapNights(nights, edits, imports, 0L).associateBy { it.daily.day }
        assertEquals(listOf(own), out.getValue("2030-01-01").sleepSessions)
        assertEquals(listOf(ts("2030-01-02", 8) to ts("2030-01-02", 15)), out.getValue("2030-01-02").sleepSessions.map { it.start to it.end })
        assertTrue(out.getValue("2030-01-03").sleepSessions.isEmpty())
        assertTrue(out.getValue("2030-01-04").sleepSessions.isEmpty())
    }
}
