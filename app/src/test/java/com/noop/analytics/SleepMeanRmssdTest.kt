package com.noop.analytics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SleepMeanRmssdTest {
    private fun w(stage: String, rmssd: Double?) = SleepStager.HrvWindow(0L, stage, 100, rmssd)

    @Test
    fun eachStageCountsByItsWeightAndWakeNotAtAll() {
        val windows = List(4) { w("light", 40.0) } + List(4) { w("deep", 50.0) } +
            List(5) { w("rem", 90.0) } + w("wake", 120.0) + w("?", 200.0) + w("light", null)
        val deep = SleepStager.deepHrvWeight
        val rem = SleepStager.remHrvWeight
        assertEquals(
            (4 * 40.0 + 4 * deep * 50.0 + 5 * rem * 90.0) / (4 + 4 * deep + 5 * rem),
            SleepStager.sleepMeanRmssd(windows)!!, 1e-9,
        )
    }

    @Test
    fun theMinimumCountsLightAndDeepWindowsNotWeights() {
        // Three deep windows weigh more than three but are still three windows: with two light ones, under six.
        assertNull(SleepStager.sleepMeanRmssd(List(3) { w("deep", 50.0) } + List(2) { w("light", 40.0) } + List(10) { w("rem", 60.0) }))
        val six = List(3) { w("deep", 50.0) } + List(3) { w("light", 40.0) }
        val deep = SleepStager.deepHrvWeight
        assertEquals((3 * 40.0 + 3 * deep * 50.0) / (3 + 3 * deep), SleepStager.sleepMeanRmssd(six)!!, 1e-9)
    }

    @Test
    fun nullBelowTheMinimumSoTheCallerFallsBack() {
        assertNull(SleepStager.sleepMeanRmssd(List(5) { w("light", 40.0) } + List(20) { w("rem", 60.0) }))
        assertNull(SleepStager.sleepMeanRmssd(List(30) { w("?", 40.0) }))
        assertNull(SleepStager.sleepMeanRmssd(emptyList()))
    }
}
