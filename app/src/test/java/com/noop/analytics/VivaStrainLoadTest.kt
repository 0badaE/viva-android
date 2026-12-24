package com.noop.analytics

import com.noop.data.HrSample
import com.noop.data.WorkoutRow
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
    fun restScoresZeroAndTheAxisStopsAtItsTop() {
        assertEquals(0.0, score(held(0.2, 60)), 0.0)
        assertEquals(StrainScorer.maxStrain, score(held(1.0, 24 * 60)), 0.0)
    }

    @Test
    fun theFloorBuildsWithTheFirstEffortAndIsWholeAfterIt() {
        val floor = StrainScorer.vivaStrainFloor * StrainScorer.maxStrain / StrainScorer.whoopMaxStrain
        val firstMinutes = listOf(0, 1, 2, 3).map { score(held(0.2, 60) + held(0.5, it).map { s -> s.copy(ts = s.ts + 3600) }) }
        assertEquals(firstMinutes.sorted(), firstMinutes)
        assertTrue(firstMinutes[1] > 0.0 && firstMinutes[1] < floor)
        // An hour of effort scores the whole floor plus its load.
        val load = vivaLoad(60, 0.5)
        val whole = floor + StrainScorer.maxStrain / StrainScorer.whoopMaxStrain *
            StrainScorer.vivaLogScale * ln(1.0 + StrainScorer.vivaLoadScale * load)
        assertEquals(whole, score(held(0.5, 60)), 0.02)
    }

    private fun session(sport: String, startMin: Long, minutes: Long, source: String = "manual") =
        WorkoutRow(deviceId = "t", startTs = startMin * 60, endTs = (startMin + minutes) * 60, sport = sport, source = source)

    @Test
    fun liftingAddsLoadByItsLengthAlone() {
        assertEquals(0.0, StrainScorer.liftLoad("Weightlifting", 0, 13 * 60), 0.0)
        assertEquals(2.9 * 27, StrainScorer.liftLoad("Weightlifting", 0, 40 * 60), 1e-9)
        assertEquals(0.0, StrainScorer.liftLoad("Walking", 0, 40 * 60), 0.0)
        // The same heart rate scores higher as a lift, by exactly that load.
        val hr = held(0.45, 40)
        val lift = StrainScorer.strain(hr, maxHR = max, restingHR = rest, liftLoad = StrainScorer.liftLoad("Weightlifting", 0, 40 * 60))!!
        assertEquals(vivaStrainOfLoad(vivaLoad(40, 0.45) + 2.9 * 27), lift, 0.3)
        assertTrue(lift > score(hr) + 10)
    }

    @Test
    fun oneSessionLoggedByTwoSourcesCountsOnce() {
        val mine = session("Weightlifting", 0, 40)
        assertEquals(2.9 * 27, StrainScorer.liftLoad(listOf(mine, session("Strength", 2, 36, "health-connect"))), 1e-9)
        assertEquals(2.9 * (27 + 17), StrainScorer.liftLoad(listOf(session("Weightlifting", 120, 30), mine, session("Running", 60, 30))), 1e-9)
    }

    @Test
    fun aWholeDayCountsAShareOfItsHeartRateLoadAndAllOfItsLifting() {
        val day = StrainScorer.strain(held(0.8, 60), maxHR = max, restingHR = rest, wholeDay = true, liftLoad = 50.0)!!
        assertEquals(vivaStrainOfLoad(StrainScorer.vivaDayLoadShare * vivaLoad(60, 0.8) + 50.0), day, 0.02)
        assertEquals(0.0, StrainScorer.strain(held(0.2, 60), maxHR = max, restingHR = rest, wholeDay = true)!!, 0.0)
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
        (StrainScorer.vivaStrainFloor * (1.0 - exp(-load / StrainScorer.vivaFloorLoad)) +
            StrainScorer.vivaLogScale * ln(1.0 + StrainScorer.vivaLoadScale * load))
