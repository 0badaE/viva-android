package com.noop.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class SleepBaseStepTest {
    @Test
    fun stepsStartFromTheAgeTargetAndReturnToAutoOnIt() {
        val auto = 480
        assertEquals(479, sleepBaseStep(0, auto, -1))      // the first step starts from the target
        assertEquals(481, sleepBaseStep(0, auto, 1))
        assertEquals(0, sleepBaseStep(479, auto, 1))       // back onto the target is Auto again
        assertEquals(455, sleepBaseStep(456, auto, -1))
        assertEquals(ProfileStore.SLEEP_BASE_MIN, sleepBaseStep(ProfileStore.SLEEP_BASE_MIN, auto, -1))
        assertEquals(ProfileStore.SLEEP_BASE_MAX, sleepBaseStep(ProfileStore.SLEEP_BASE_MAX, auto, 1))
        assertEquals("7:05", sleepClock(425))
    }
}
