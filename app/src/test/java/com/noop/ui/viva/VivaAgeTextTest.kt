package com.noop.ui.viva

import com.noop.analytics.VivaAge.Metric
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class VivaAgeTextTest {
    @Before fun locale() = Locale.setDefault(Locale.US)

    @Test
    fun valuesAndImpactsReadAsTheScreenShowsThem() {
        assertEquals("7:15", VivaAgeText.hours(7.25))
        assertEquals("0:47 h", VivaAgeText.value(Metric.STRENGTH, 47 / 60.0))
        assertEquals("71%", VivaAgeText.value(Metric.SLEEP_CONSISTENCY, 71.4))
        assertEquals("6,240", VivaAgeText.value(Metric.STEPS, 6240.0))
        assertEquals("+0.6", VivaAgeText.impact(0.56))
        assertEquals("-0.3", VivaAgeText.impact(-0.3))
        assertEquals("0.0", VivaAgeText.impact(0.04))           // under a twentieth of a year is none
    }

    @Test
    fun theAgeAndItsDifferenceInWords() {
        assertEquals("<18", VivaAgeText.age(16.2))
        assertEquals("33.4", VivaAgeText.age(33.4))
        assertEquals("3.0 years older", VivaAgeText.difference(33.0, 30.0))
        assertEquals("1.5 years younger", VivaAgeText.difference(28.5, 30.0))
        assertEquals("Right on your real age", VivaAgeText.difference(30.01, 30.0))
        assertEquals(VivaAgeMood.OLDER, VivaAgeMood.of(31.0, 30.0))
        assertEquals(VivaAgeMood.MUCH_OLDER, VivaAgeMood.of(32.5, 30.0))      // two years past is much older
        assertEquals(VivaAgeMood.ON_TRACK, VivaAgeMood.of(30.4, 30.0))
        assertEquals(VivaAgeMood.YOUNGER, VivaAgeMood.of(29.5, 30.0))
    }

    @Test
    fun theNextUpdateIsTheSundayAfterTheWeekShown() {
        val sunday = java.time.LocalDate.of(2030, 6, 9)   // a Sunday: the age was just updated
        assertEquals(7L, daysToNextUpdate(sunday, sunday))
        assertEquals(1L, daysToNextUpdate(sunday, sunday.plusDays(6)))
        assertEquals("Next update in 7 days", nextUpdateText(7))
        assertEquals("Update in 7 days", nextUpdateText(7, short = true))
        assertEquals("Update tomorrow", nextUpdateText(1, short = true))
    }

    @Test
    fun theOrbTakesThePaceBandsColourAndBlendsAtTheEdges() {
        fun mood(m: com.noop.ui.viva.VivaAgeMood) = m.shell to m.glow
        assertEquals(mood(VivaAgeMood.YOUNGER), paceTint(-1f))
        assertEquals(mood(VivaAgeMood.ON_TRACK), paceTint(0.5f))
        assertEquals(mood(VivaAgeMood.OLDER), paceTint(1.5f))
        assertEquals(mood(VivaAgeMood.MUCH_OLDER), paceTint(2.5f))
        // At 1x, the calendar's own pace, it is halfway from cyan to amber: the bar's colour under the marker.
        assertEquals(blendTint(mood(VivaAgeMood.ON_TRACK), mood(VivaAgeMood.OLDER), 0.5f), paceTint(1f))
        assertEquals(mood(VivaAgeMood.MUCH_OLDER), paceTint(3f))
        // Just short of 1x it is on its way from cyan to amber: neither one yet.
        val edge = paceTint(0.95f)
        assert(edge != mood(VivaAgeMood.ON_TRACK) && edge != mood(VivaAgeMood.OLDER))
        assertEquals(mood(VivaAgeMood.OLDER), blendTint(mood(VivaAgeMood.ON_TRACK), mood(VivaAgeMood.OLDER), 1f))
    }
}
