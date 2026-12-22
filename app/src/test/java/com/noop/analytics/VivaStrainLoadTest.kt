package com.noop.analytics

import com.noop.data.HrSample
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.exp
import kotlin.math.ln

/** The Viva strain curve: an exponential load of heart-rate reserve on a log map (made-up heart rates). */
class VivaStrainLoadTest {

    private val rest = 60.0
    private val max = 190.0

    private fun held(share: Double, minutes: Int): List<HrSample> =
        (0 until minutes * 60).map { HrSample(deviceId = "t", ts = it.toLong(), bpm = (rest + share * (max - rest)).toInt()) }

    private fun score(hr: List<HrSample>) = StrainScorer.strain(hr, maxHR = max, restingHR = rest)!!

    @Test
    fun anHourAtFourFifthsOfReserveFollowsTheCurve() {
        assertEquals(vivaStrainOfLoad(vivaLoad(60, 0.8)), score(held(0.8, 60)), 0.02)
        assertEquals(82.05, score(held(0.8, 60)), 0.05)
    }

    @Test
    fun strainRisesWithIntensityAndWithTime() {
        val byIntensity = listOf(0.4, 0.6, 0.8, 1.0).map { score(held(it, 60)) }
        assertEquals(byIntensity.sorted(), byIntensity)
        assertEquals(byIntensity.size, byIntensity.toSet().size)
        assertTrue(score(held(0.5, 120)) > score(held(0.5, 60)))
    }

    @Test
    fun restScoresTheFloorAndTheAxisStopsAtItsTop() {
        assertEquals(vivaStrainOfLoad(0.0), score(held(0.2, 60)), 0.01)
        assertEquals(StrainScorer.maxStrain, score(held(1.0, 24 * 60)), 0.0)
    }

    @Test
    fun aSparseStreamCountsTheTimeEachReadingCovers() {
        // One reading every 30 s for an hour reads like the dense hour.
        val sparse = (0 until 120).map { HrSample(deviceId = "t", ts = it * 30L, bpm = 164) }
        assertEquals(score(held(0.8, 60)), score(sparse), 0.3)
    }
}

/** The load of [minutes] held at reserve share [share]: nothing at or under the threshold. */
internal fun vivaLoad(minutes: Int, share: Double): Double =
    if (share > StrainScorer.vivaLoadThreshold) minutes * exp(StrainScorer.vivaLoadSteepness * (share - 0.5)) else 0.0

/** The strain the Viva curve gives a load, on the 0 to 100 axis. */
internal fun vivaStrainOfLoad(load: Double): Double =
    StrainScorer.maxStrain / StrainScorer.whoopMaxStrain *
        (StrainScorer.vivaStrainFloor + StrainScorer.vivaLogScale * ln(1.0 + StrainScorer.vivaLoadScale * load))
