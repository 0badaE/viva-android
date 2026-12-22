package com.noop.analytics

import com.noop.data.MetricSeriesRow
import com.noop.data.WhoopDao
import com.noop.data.WhoopRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import java.lang.reflect.Proxy

/** The VO₂ max estimate (and so Viva Age) reads the newest scale weight, not only the typed-in one. */
class ScaleWeightProfileTest {
    private val profile = UserProfile(weightKg = 80.0, heightCm = 180.0, age = 40.0, sex = "male")

    /** A repository whose only data is Health Connect "weight" rows. */
    private fun repo(weights: List<Pair<String, Double>>): WhoopRepository = WhoopRepository(
        Proxy.newProxyInstance(WhoopDao::class.java.classLoader, arrayOf(WhoopDao::class.java)) { _, method, args ->
            when {
                method.name == "metricSeries" && args[0] == "health-connect" && args[1] == "weight" ->
                    weights.filter { it.first in (args[2] as String)..(args[3] as String) }
                        .map { MetricSeriesRow("health-connect", it.first, "weight", it.second) }
                // Every other read the resolver makes is a list (a suspend method reports Object, so name it).
                method.name == "metricSeries" || method.name == "dailyMetricsRange" -> emptyList<Any>()
                else -> throw UnsupportedOperationException(method.name)
            }
        } as WhoopDao,
    )

    @Test
    fun theNewestRecentScaleWeightReplacesTheTypedOne() = runBlocking {
        val scale = repo(listOf("2030-05-01" to 84.0, "2030-06-10" to 82.5, "2030-04-01" to 86.0))
        assertEquals(82.5, IntelligenceEngine.withScaleWeight(scale, profile, "my-whoop", "2030-06-20").weightKg, 0.0)
    }

    @Test
    fun aScaleWeightOlderThanTheWindowLeavesTheProfile() = runBlocking {
        val old = repo(listOf("2030-01-01" to 84.0))
        assertEquals(80.0, IntelligenceEngine.withScaleWeight(old, profile, "my-whoop", "2030-06-20").weightKg, 0.0)
        assertEquals(80.0, IntelligenceEngine.withScaleWeight(repo(emptyList()), profile, "my-whoop", "2030-06-20").weightKg, 0.0)
    }
}
