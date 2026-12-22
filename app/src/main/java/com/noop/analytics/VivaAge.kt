package com.noop.analytics

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

/**
 * Viva Age: an age from nine habits, the way the reference app's healthspan age is built (its rules as
 * stated by its own help pages, reimplemented here; no curve of its is published). Each metric's six-month
 * average adds years when it falls short of a benchmark and, where more keeps lowering all-cause
 * mortality, takes years off past it up to a cap. The age is the real age plus the nine impacts; a metric
 * with no data is left out. Pace of Aging projects the last 30 days six months ahead.
 *
 * shortcut: benchmarks follow the reference app's stated targets; slopes and caps are provisional, set so
 * four weekly breakdowns captured from it on one wearer reproduce its ages within 0.2 years (0.4 on the fourth
 * before it was fitted). Refit on more captures.
 */
object VivaAge {
    /** Nights with a sleep in the last [UNLOCK_DAYS] days before an age is shown, as the reference app requires. */
    const val MIN_NIGHTS = 21
    const val UNLOCK_DAYS = 31

    /** Days of data before the age counts as settled; until then it is shown as calibrating. */
    const val CALIBRATION_DAYS = 90L

    /** Ages under this are shown as "<18", as the reference app does; the model itself has no floor. */
    const val MIN_SHOWN_AGE = 18.0

    /**
     * This strap counts fewer steps than the reference app on the same days (its still-class filter drops arm
     * movement), so steps are compared on the reference's scale: the benchmark is shown on Viva's scale and
     * each Viva step weighs 1 / [STEP_SCALE] of a reference step.
     * shortcut: about 5 % under over the same 22 days of one wearer; re-measure over more days and wearers.
     */
    const val STEP_SCALE = 0.95

    /** The reference app's VO2 max benchmark sits this far under an ordinary peer's (two captures of one wearer). */
    const val VO2_PEER_OFFSET = 5.2

    /** Pace of Aging per year of age the last 30 days' habits add (four captures, all within 0.1). */
    const val PACE_PER_YEAR = 0.29

    enum class Group { SLEEP, STRAIN, FITNESS }

    /**
     * One metric's impact curve: [benchmark] in its own unit, [cost] years per unit short of it, [credit]
     * years per unit past it (0 = never green), capped at [maxCredit] years taken off and [maxCost] added.
     * [moreIsBetter] false flips the direction (resting heart rate).
     */
    enum class Metric(
        val group: Group, val unit: String, val benchmark: Double, val cost: Double, val credit: Double,
        val maxCredit: Double, val maxCost: Double, val moreIsBetter: Boolean = true,
    ) {
        SLEEP_CONSISTENCY(Group.SLEEP, "%", 72.0, 0.07, 0.02, 0.3, 3.0),
        SLEEP_HOURS(Group.SLEEP, "h", 7.2, 0.35, 0.3, 0.2, 2.0),
        ZONES_1_3(Group.STRAIN, "h/week", 1.65, 0.65, 0.3, 0.5, 1.5),
        ZONES_4_5(Group.STRAIN, "h/week", 0.25, 0.4, 0.5, 0.5, 0.5),
        STRENGTH(Group.STRAIN, "h/week", 0.68, 2.0, 2.0, 1.5, 1.5),
        STEPS(Group.STRAIN, "steps", 7700.0, 0.0005, 0.0001, 0.5, 4.0),
        VO2_MAX(Group.FITNESS, "ml/kg/min", Double.NaN, 0.3, 0.3, 2.0, 3.0),
        RESTING_HR(Group.FITNESS, "bpm", 60.0, 0.1, 0.1, 1.0, 2.0, moreIsBetter = false),
        LEAN_MASS(Group.FITNESS, "%", Double.NaN, 0.07, 0.0, 0.0, 1.0),
    }

    /** The benchmark for [m] at [age] and [sex]: VO2 max against an ordinary peer's, lean mass by sex, steps on Viva's scale. */
    fun benchmark(m: Metric, age: Double, sex: String): Double = when (m) {
        // An ordinary peer (body-mass index 25, resting heart rate 65, average activity) less [VO2_PEER_OFFSET].
        Metric.VO2_MAX -> FitnessAgeEngine.estimateVO2maxFromBmi(age, sex, 25.0, FitnessAgeEngine.restingHRReference, FitnessAgeEngine.paiReference) - VO2_PEER_OFFSET
        Metric.LEAN_MASS -> if (sex.lowercase() == "female") 70.0 else 80.0
        Metric.STEPS -> m.benchmark * STEP_SCALE
        else -> m.benchmark
    }

    /** Years [value] of [m] adds (positive) or takes off (negative). */
    fun impact(m: Metric, value: Double, age: Double, sex: String): Double {
        val scale = if (m == Metric.STEPS) STEP_SCALE else 1.0
        val gap = (value - benchmark(m, age, sex)) / scale * if (m.moreIsBetter) 1.0 else -1.0
        return if (gap < 0) minOf(-gap * m.cost, m.maxCost) else -minOf(gap * m.credit, m.maxCredit)
    }

    /** Per-metric averages over a window; null where the window holds no data for that metric. */
    data class Averages(val values: Map<Metric, Double>)

    /** One day's inputs. Zone and strength minutes are that day's logged-activity time. */
    data class Day(
        val date: LocalDate,
        val sleepHours: Double? = null, val consistencyPct: Double? = null, val steps: Double? = null,
        val zone13Min: Double? = null, val zone45Min: Double? = null, val strengthMin: Double? = null,
        val vo2: Double? = null, val restingHr: Double? = null, val leanPct: Double? = null,
    )

    /**
     * Averages over the [days] from [from] to [to] inclusive: daily means, except the weekly metrics,
     * which are the minutes summed and spread over the weeks the strap was worn (days with any reading).
     * A history that starts inside the window counts its first part week as a whole one, as the reference
     * app does for its six-month averages: a new account's strength minutes over its first 22 days read as their
     * total over 4 weeks, not 3.1. Its 30-day averages spread them over the days worn instead ([wholePartWeek]
     * false): on a 28-day account its 30-day zone and strength times read 5/4 of the six-month ones.
     * shortcut: each rule rests on one capture of a new account; recheck once the history passes 30 days.
     */
    fun averages(days: List<Day>, from: LocalDate, to: LocalDate, wholePartWeek: Boolean = true): Averages {
        val window = days.filter { it.date in from..to }
        val startsInside = wholePartWeek && days.minOfOrNull { it.date }?.let { it > from } == true
        val wornWeeks = if (startsInside) kotlin.math.ceil(window.size / 7.0) else window.size / 7.0
        fun mean(pick: (Day) -> Double?) = window.mapNotNull(pick).takeIf { it.isNotEmpty() }?.average()
        fun weekly(pick: (Day) -> Double?) = if (wornWeeks <= 0.0) null else window.sumOf { pick(it) ?: 0.0 } / 60.0 / wornWeeks
        return Averages(
            mapOf(
                Metric.SLEEP_CONSISTENCY to mean { it.consistencyPct }, Metric.SLEEP_HOURS to mean { it.sleepHours },
                Metric.ZONES_1_3 to weekly { it.zone13Min }, Metric.ZONES_4_5 to weekly { it.zone45Min },
                Metric.STRENGTH to weekly { it.strengthMin }, Metric.STEPS to mean { it.steps },
                Metric.VO2_MAX to mean { it.vo2 }, Metric.RESTING_HR to mean { it.restingHr }, Metric.LEAN_MASS to mean { it.leanPct },
            ).filterValues { it != null }.mapValues { it.value!! },
        )
    }

    /** Each metric's impact over [averages], in [Metric] order; missing metrics are left out. */
    fun impacts(averages: Averages, age: Double, sex: String): Map<Metric, Double> =
        Metric.entries.mapNotNull { m -> averages.values[m]?.let { m to impact(m, it, age, sex) } }.toMap()

    data class Result(
        val age: Double, val realAge: Double, val pace: Double,
        val sixMonth: Averages, val thirtyDay: Averages, val impacts: Map<Metric, Double>,
        /** The day the age is computed for. */
        val asOf: LocalDate = LocalDate.MIN,
        /** Under [CALIBRATION_DAYS] of data before [asOf]. */
        val calibrating: Boolean = false,
    )

    /**
     * Viva Age on [asOf] for a wearer of [realAge] and [sex], or null with fewer than [MIN_NIGHTS] slept
     * nights in the [UNLOCK_DAYS] days to it. Pace of Aging: 1 + [PACE_PER_YEAR] x the years the last 30 days'
     * averages add, -1 to 3; it tracks how far recent habits sit from the benchmarks, not whether they improved.
     */
    fun compute(days: List<Day>, asOf: LocalDate, realAge: Double, sex: String): Result? {
        if (days.count { it.date in asOf.minusDays(UNLOCK_DAYS - 1L)..asOf && (it.sleepHours ?: 0.0) > 0.0 } < MIN_NIGHTS) return null
        val thirtyFrom = asOf.minusDays(29)
        val six = averages(days, asOf.minusDays(182), asOf)
        val thirty = averages(days, thirtyFrom, asOf, wholePartWeek = false)
        val sixImpacts = impacts(six, realAge, sex)
        val thirtyImpacts = impacts(thirty, realAge, sex)
        val pace = (1.0 + PACE_PER_YEAR * thirtyImpacts.values.sum()).coerceIn(-1.0, 3.0)
        val firstDay = days.filter { it.date <= asOf }.minOfOrNull { it.date }
        val calibrating = firstDay == null || firstDay > asOf.minusDays(CALIBRATION_DAYS)
        return Result(realAge + sixImpacts.values.sum(), realAge, pace, six, thirty, sixImpacts, asOf, calibrating)
    }

    /** The day the shown age was last updated: the latest Sunday on or before [today], as the reference app updates weekly. */
    fun updateDay(today: LocalDate): LocalDate = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.SUNDAY))

    /**
     * The age to show on [today]: as of the last [updateDay]; the week it first unlocks, as of [today] so it
     * appears straight away. [realAgeOn] gives the wearer's age in years on a day.
     */
    fun shown(days: List<Day>, today: LocalDate, realAgeOn: (LocalDate) -> Double, sex: String): Result? {
        val update = updateDay(today)
        return compute(days, update, realAgeOn(update), sex) ?: compute(days, today, realAgeOn(today), sex)
    }
}
