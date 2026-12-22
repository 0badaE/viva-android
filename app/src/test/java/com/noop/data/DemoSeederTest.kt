package com.noop.data

import java.lang.reflect.Proxy
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DemoSeederTest {

    /** Every number on the Demo Numbers page comes back as it was chosen. */
    @Test
    fun everyChosenNumberIsTheOneShown() {
        for (value in DemoSeeder.today(emptyMap()).keys) for (number in listOf(value.min, value.max)) {
            assertEquals("$value", number, DemoSeeder.today(mapOf(value to number)).getValue(value), value.step / 2)
        }
    }

    /** Choosing one number leaves every other where it was. */
    @Test
    fun aChosenNumberMovesNoOther() {
        val original = DemoSeeder.today(emptyMap())
        for (value in original.keys) {
            val after = DemoSeeder.today(mapOf(value to value.max))
            for (other in original.keys - value) assertEquals("$other after $value", original.getValue(other), after.getValue(other), 1e-6)
        }
    }

    /** An install last opened days ago gets the days it is missing and none it already has. */
    @Test
    fun aLaterLaunchAddsOnlyTheMissingDays() {
        val today = LocalDate.now()
        val written = ArrayList<String>()
        val series = HashSet<Pair<String, String>>()
        val dao = Proxy.newProxyInstance(WhoopDao::class.java.classLoader, arrayOf(WhoopDao::class.java)) { _, method, args ->
            when (method.name) {
                "days" -> listOf(DailyMetric(deviceId = "my-whoop", day = today.minusDays(3).toString()))
                "device", "sleepSession" -> null
                "insertSleepSession" -> 1L
                "upsertDailyMetrics" -> (args[0] as List<*>).forEach { written += (it as DailyMetric).day }.let { }
                "upsertMetricSeries" -> (args[0] as List<*>).forEach { (it as MetricSeriesRow).let { r -> series += r.deviceId to r.key } }.let { }
                else -> Unit
            }
        } as WhoopDao
        runBlocking { DemoSeeder.seedMissingDays(WhoopRepository(dao), emptyMap()) }
        assertEquals((2L downTo 0L).map { today.minusDays(it).toString() }, written)
        // Where Viva Age reads its two slow measurements; without them its Fitness card has gaps.
        assertTrue(series.containsAll(listOf("apple-health" to "body_fat", "my-whoop-noop" to "vo2max_est")))
    }
}
