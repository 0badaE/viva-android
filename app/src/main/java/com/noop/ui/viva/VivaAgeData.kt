package com.noop.ui.viva

import com.noop.analytics.VivaAge
import com.noop.data.DailyMetric
import com.noop.data.DemoValue
import com.noop.data.DemoValues
import com.noop.ui.AppViewModel
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * Viva Age's daily inputs from the app's own [days] and the dashboard's [extras]: sleep, consistency, steps
 * and resting heart rate per day, logged-activity minutes in zones 1-3 and 4-5 and in strength sports. VO2
 * max and lean mass are slow measurements, so only the newest of each counts (older VO2 rows can come from
 * an earlier estimator), and it stands for every day: VO2 is written on Saturdays and the age is scored to
 * Sunday, so a reading dated on its own day would drop out of the week being shown.
 */
fun vivaAgeDays(days: List<DailyMetric>, extras: VivaDashboardExtras): List<VivaAge.Day> {
    val newestVo2 = extras.vo2Max.maxByOrNull { it.key }
    val newestFat = extras.bodyFatPct.maxByOrNull { it.key }
    val byDay = days.associateBy { it.day }
    val keys = (byDay.keys + listOfNotNull(newestVo2?.key, newestFat?.key)).toSortedSet()
    return keys.mapNotNull { key ->
        val date = runCatching { LocalDate.parse(key) }.getOrNull() ?: return@mapNotNull null
        val d = byDay[key]
        val zones = extras.activityZoneMin[key]
        VivaAge.Day(
            date,
            sleepHours = d?.totalSleepMin?.takeIf { it > 0.0 }?.div(60.0),
            consistencyPct = extras.sleepConsistency[key],
            steps = d?.steps?.toDouble(),
            zone13Min = zones?.let { it[1] + it[2] + it[3] },
            zone45Min = zones?.let { it[4] + it[5] },
            strengthMin = extras.strengthMin[key],
            vo2 = newestVo2?.value,
            restingHr = d?.restingHr?.toDouble(),
            leanPct = newestFat?.value?.let { 100.0 - it },
        )
    }
}

/** The wearer's age in years on [day], from a date of birth in epoch milliseconds. */
fun ageOn(dateOfBirthMillis: Long, day: LocalDate, zone: ZoneId): Double =
    ChronoUnit.DAYS.between(Instant.ofEpochMilli(dateOfBirthMillis).atZone(zone).toLocalDate(), day) / 365.25

/** What the Viva Age card and screen show. */
sealed interface VivaAgeState {
    data object Loading : VivaAgeState

    /** Not unlocked yet: [nights] slept of the [VivaAge.MIN_NIGHTS] needed in the last [VivaAge.UNLOCK_DAYS] days. */
    data class Locked(val nights: Int) : VivaAgeState

    data class Ready(val result: VivaAge.Result) : VivaAgeState
}

/** The last state built, so the Health tab card and the screen it opens share one load. */
private object VivaAgeCache {
    @Volatile var key: Int = 0
    @Volatile var state: VivaAgeState? = null
}

/** [VivaAgeState] for today from the wearer's profile and [days]; cached until the days, the day or the profile change. */
suspend fun loadVivaAgeState(viewModel: AppViewModel, days: List<DailyMetric>, context: android.content.Context): VivaAgeState {
    val zone = ZoneId.systemDefault()
    val today = com.noop.ui.logicalDayNow(zone)
    val profile = com.noop.ui.ProfileStore.from(context)
    val chosen = if (com.noop.BuildConfig.ENABLE_DEMO) DemoValues.chosen(context) else emptyMap()
    val key = java.util.Objects.hash(days, today, profile.dateOfBirthMillis, profile.sex, profile.hrMax, chosen)
    VivaAgeCache.state?.takeIf { VivaAgeCache.key == key }?.let { return it }
    val result = loadVivaAge(viewModel, days, today, zone, profile.hrMax.toDouble(), profile.dateOfBirthMillis, profile.sex)
    val state = result?.let { VivaAgeState.Ready(withDemoValues(it, chosen, profile.sex)) } ?: VivaAgeState.Locked(
        days.count { d ->
            val date = runCatching { LocalDate.parse(d.day) }.getOrNull()
            date != null && date in today.minusDays(VivaAge.UNLOCK_DAYS - 1L)..today && (d.totalSleepMin ?: 0.0) > 0.0
        },
    )
    VivaAgeCache.key = key
    VivaAgeCache.state = state
    return state
}

/** Demo build only: [r] with the [chosen] numbers in place of its own; a chosen habit moves its own row, not the age. */
internal fun withDemoValues(r: VivaAge.Result, chosen: Map<DemoValue, Double>, sex: String): VivaAge.Result {
    val habits = chosen.mapNotNull { (value, number) -> value.habit?.let { it to number } }.toMap()
    return r.copy(
        age = chosen[DemoValue.VIVA_AGE] ?: r.age, pace = chosen[DemoValue.PACE] ?: r.pace,
        sixMonth = VivaAge.Averages(r.sixMonth.values + habits), thirtyDay = VivaAge.Averages(r.thirtyDay.values + habits),
        impacts = r.impacts + habits.mapValues { (m, number) -> VivaAge.impact(m, number, r.realAge, sex) },
    )
}

/**
 * The Viva Age to show on [today] from about six months of [days] (see [VivaAge.shown]), or null while it is
 * still locked.
 */
suspend fun loadVivaAge(
    viewModel: AppViewModel, days: List<DailyMetric>, today: LocalDate, zone: ZoneId, maxHr: Double,
    dateOfBirthMillis: Long, sex: String,
): VivaAge.Result? {
    val extras = loadVivaDashboardBase(viewModel, days, today, zone, maxHr, back = 183, full = false)
    return VivaAge.shown(vivaAgeDays(days, extras), today, { ageOn(dateOfBirthMillis, it, zone) }, sex)
}
