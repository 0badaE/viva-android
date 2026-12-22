package com.noop.analytics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VivaVo2JacksonTest {
    @Test
    fun jacksonMatchesThePublishedEquation() {
        // A made-up 40-year-old man, BMI 24, rating 3: 56.363 + 5.763 - 15.24 - 18.096 + 10.987.
        assertEquals(39.777, FitnessAgeEngine.estimateVO2maxJackson(40.0, "male", 24.0, 3), 1e-9)
        assertEquals(10.987, FitnessAgeEngine.estimateVO2maxJackson(40.0, "male", 24.0, 3) -
            FitnessAgeEngine.estimateVO2maxJackson(40.0, "female", 24.0, 3), 1e-9)
        assertEquals(1.921, FitnessAgeEngine.estimateVO2maxJackson(40.0, "male", 24.0, 4) -
            FitnessAgeEngine.estimateVO2maxJackson(40.0, "male", 24.0, 3), 1e-9)
    }

    @Test
    fun theRatingClimbsWithModerateThenVigorousTime() {
        assertEquals(1, FitnessAgeEngine.activityRating(0.0, 0.0))
        assertEquals(2, FitnessAgeEngine.activityRating(0.5, 0.0))
        assertEquals(3, FitnessAgeEngine.activityRating(1.5, 0.0))
        assertEquals(3, FitnessAgeEngine.activityRating(1.5, 0.05))    // three minutes of hard work is not a habit
        assertEquals(4, FitnessAgeEngine.activityRating(1.5, 0.25))
        assertEquals(5, FitnessAgeEngine.activityRating(0.0, 0.75))
        assertEquals(6, FitnessAgeEngine.activityRating(0.0, 2.0))
        assertEquals(7, FitnessAgeEngine.activityRating(0.0, 4.0))
        assertTrue(FitnessAgeEngine.defaultActivityRating in 0..7)
    }
}

class VivaActivityRatingTest {
    @Test
    fun loggedWorkoutsSetTheRatingAndNoneLeavesItUnknown() {
        // Rest 60, max 180: 80 % of the reserve is 156 bpm. Four weeks: 6 hours of walking at 110 bpm is 1.5 h a week.
        assertEquals(null, FitnessAgeEngine.activityRatingFromWorkouts(emptyList(), 60.0, 180.0))
        assertEquals(3, FitnessAgeEngine.activityRatingFromWorkouts(List(6) { 60.0 to 110.0 }, 60.0, 180.0))
        // Add 4 hours of hard running at 165 bpm: an hour a week of vigorous work rates 6.
        assertEquals(6, FitnessAgeEngine.activityRatingFromWorkouts(List(6) { 60.0 to 110.0 } + List(4) { 60.0 to 165.0 }, 60.0, 180.0))
    }
}
