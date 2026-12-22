package com.noop.ui.viva

import androidx.compose.ui.graphics.Brush
import com.noop.data.DailyMetric
import com.noop.data.RrInterval
import com.noop.ui.AppViewModel
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sqrt

/**
 * Viva's real-time stress: the last 24 hours in two-minute steps on the 0-3 scale, each step the heart
 * rate and the heart rate variability of that moment against the wearer's typical resting heart rate
 * and typical nightly HRV.
 *
 * The upstream intraday read (`DaytimeStress`) scores only 06:00 to 22:00, against that day's own calm
 * hours. A wearer who sleeps into the afternoon had their sleep scored as their day and read HIGH
 * through it, where the reference app read low. This follows the recipe the reference app states
 * instead: the reading of the moment against a personal baseline, every hour, sleep included.
 *
 * The three constants are a joint fit, for one wearer, to 18 readings of the reference app over six
 * days and to its time spent low, medium and high on five days. Heart rate alone could not place a
 * reading: at the same heart rate the reference read three times higher when RMSSD was under half. Against the
 * heart-rate-only curve this replaces, the share of a day read HIGH fell from 7 to 38 percent to 0 to 17
 * (reference: 1 to 14).
 *
 * shortcut: one wearer and six days, refit when a second wearer or a month of readings exists.
 */
internal object VivaStress {
    /** One step of the trace: two minutes, as dense as the reference app's line. */
    const val BUCKET_SECONDS = 120L

    /** RMSSD is read over the ten minutes a step sits in, the window the constants below were fitted on. */
    const val RMSSD_WINDOW_SECONDS = 600L
    const val WINDOW_SECONDS = 86_400L

    /** The home card draws the last 12 hours, as the reference app's does; its newest step is the dial's. */
    const val HOME_WINDOW_SECONDS = 43_200L

    /** Beats over typical resting heart rate that read 1.5 when HRV sits at its typical level. */
    const val MIDPOINT_OVER_RESTING_BPM = 23.5

    /** Logistic steps per beat of heart rate. */
    const val HR_SLOPE = 0.09

    /** Logistic steps per natural-log unit of RMSSD over the typical nightly HRV; lower HRV reads higher. */
    const val HRV_SLOPE = 1.5

    /** The log ratio is held to this range, so one noisy step cannot pin the reading. */
    const val HRV_LN_MIN = -1.3
    const val HRV_LN_MAX = 0.9

    /** Successive-beat pairs a step needs before its RMSSD counts; under it the step reads on heart rate alone. */
    const val MIN_RMSSD_PAIRS = 60

    /** Used until a night has banked an HRV. */
    const val DEFAULT_HRV_MS = 45.0

    /** Used until a night has banked a resting heart rate. */
    const val DEFAULT_RESTING_BPM = 60.0

    /** One two-minute step: its start and its level on the 0-3 scale. */
    data class Point(val ts: Long, val level: Double)

    /**
     * The 0-3 level of a step: its mean heart rate against the wearer's typical resting heart rate, and
     * its [rmssd] against their [typicalHrv]. A null [rmssd] leaves the HRV term at its neutral zero.
     */
    fun level(meanBpm: Double, restingBpm: Double, rmssd: Double? = null, typicalHrv: Double = DEFAULT_HRV_MS): Double {
        val hrv = if (rmssd == null || rmssd <= 0.0 || typicalHrv <= 0.0) 0.0
        else ln(rmssd / typicalHrv).coerceIn(HRV_LN_MIN, HRV_LN_MAX)
        return 3.0 / (1.0 + exp(-(HR_SLOPE * (meanBpm - restingBpm - MIDPOINT_OVER_RESTING_BPM) - HRV_SLOPE * hrv)))
    }

    /** Typical nightly HRV: the median of the latest 14 nights that banked one. */
    fun typicalHrv(days: List<DailyMetric>): Double {
        val recent = days.sortedBy { it.day }.mapNotNull { it.avgHrv }.filter { it > 0.0 }.takeLast(14).sorted()
        return if (recent.isEmpty()) DEFAULT_HRV_MS else recent[recent.size / 2]
    }

    /**
     * RMSSD of each ten-minute window, keyed by its start, from time-ordered beats. A pair counts when both
     * beats fall in the same window no more than two seconds apart, both are 300 to 2000 ms, and they
     * differ by under a fifth of the first; a step needs [MIN_RMSSD_PAIRS] pairs. The same rule the
     * constants above were fitted with, so it is kept separate from the nightly HRV cleaning.
     */
    fun bucketRmssd(rr: List<RrInterval>): Map<Long, Double> {
        val sums = HashMap<Long, Double>()
        val counts = HashMap<Long, Int>()
        var previous: RrInterval? = null
        for (beat in rr) {
            val bucket = beat.ts / RMSSD_WINDOW_SECONDS * RMSSD_WINDOW_SECONDS
            val p = previous
            if (p != null && p.ts / RMSSD_WINDOW_SECONDS * RMSSD_WINDOW_SECONDS == bucket && beat.ts - p.ts <= 2 &&
                beat.rrMs in 301..1999 && p.rrMs in 301..1999
            ) {
                val d = abs(beat.rrMs - p.rrMs).toDouble()
                if (d < 0.2 * p.rrMs) {
                    sums[bucket] = (sums[bucket] ?: 0.0) + d * d
                    counts[bucket] = (counts[bucket] ?: 0) + 1
                }
            }
            previous = beat
        }
        return counts.filterValues { it >= MIN_RMSSD_PAIRS }.mapValues { (bucket, n) -> sqrt(sums.getValue(bucket) / n) }
    }

    /** Typical resting heart rate: the median of the latest 14 nights that banked one. */
    fun typicalResting(days: List<DailyMetric>): Double {
        val recent = days.sortedBy { it.day }.mapNotNull { it.restingHr }.takeLast(14).sorted()
        return if (recent.isEmpty()) DEFAULT_RESTING_BPM else recent[recent.size / 2].toDouble()
    }

    /** Minutes spent LOW (under 1.0), MEDIUM (under 2.0) and HIGH, in that order. */
    fun bandMinutes(points: List<Point>): List<Int> {
        val steps = IntArray(3)
        points.forEach { steps[if (it.level < 1.0) 0 else if (it.level < 2.0) 1 else 2]++ }
        return steps.map { it * (BUCKET_SECONDS / 60).toInt() }
    }

    /** [bandMinutes] three ways, as the reference app's cards split a day: all of it, outside sleep and activities, asleep. */
    data class Breakdown(val total: List<Int>, val nonActivity: List<Int>, val sleep: List<Int>)

    /** The [Breakdown] of [now]'s steps that start in [from] until [to]; a step inside an [activities] span is not "non activity". */
    fun breakdown(now: VivaStressNow, activities: List<LongRange>, from: Long, to: Long): Breakdown {
        val steps = now.points.filter { it.ts in from until to }
        return Breakdown(
            total = bandMinutes(steps),
            nonActivity = bandMinutes(steps.filterNot { now.asleep(it) || activities.any { span -> it.ts in span } }),
            sleep = bandMinutes(steps.filter(now::asleep)),
        )
    }

    /** Each band's mean over [days], to the minute; null with no day to compare against. */
    fun typical(days: List<List<Int>>): List<Int>? =
        if (days.isEmpty()) null else (0..2).map { band -> kotlin.math.round(days.map { it[band] }.average()).toInt() }

    /** [today] against [typical] as a signed whole percent; null when the typical figure is zero. */
    fun versus(today: Int, typical: Int): Int? =
        if (typical == 0) null else kotlin.math.round((today - typical) * 100.0 / typical).toInt()

    /** The mean level of each local day that has a step, oldest first. */
    fun dailyMeans(points: List<Point>, zone: ZoneId): List<Double> =
        points.groupBy { Instant.ofEpochSecond(it.ts).atZone(zone).toLocalDate() }.toSortedMap().values
            .map { day -> day.map { it.level }.average() }

    /** Colours a trace by height: the High band at the top, Medium in the middle, Low at the bottom. */
    fun lineBrush(): Brush = Brush.verticalGradient(listOf(VivaStyle.recoveryYellow, VivaStyle.positive, VivaStyle.sleep))
}

/**
 * Stress as the body reads right now: the last 24 hours, oldest first, and the newest step. The home
 * tile, the home graph card and the dial on the Stress Monitor screen all take their figure from here,
 * so the three cannot disagree. [sleeps] are the sleep spans inside the window, [naps] those of them that
 * are naps (the same rule as Home's Nap rows, [VivaHomeMapper.naps]).
 */
internal data class VivaStressNow(val points: List<VivaStress.Point>, val sleeps: List<LongRange>, val naps: List<LongRange> = emptyList()) {
    val levels: List<Double> get() = points.map { it.level }
    val startTs: Long get() = points.first().ts
    val endTs: Long get() = points.last().ts + VivaStress.BUCKET_SECONDS
    val value: Double get() = points.last().level
    val mean: Double get() = levels.average()
    fun asleep(point: VivaStress.Point): Boolean = sleeps.any { point.ts in it }

    /**
     * For drawing only: every step from [from] to the newest, a step with no heart rate as NaN, so the
     * chart spans clock time and shows a gap as a gap. [mean] of the result is NaN; read it from the original.
     */
    fun gridded(from: Long): VivaStressNow {
        val step = VivaStress.BUCKET_SECONDS
        val byTs = points.associateBy { it.ts }
        return copy(points = (minOf(from / step * step, points.first().ts)..points.last().ts step step).map { byTs[it] ?: VivaStress.Point(it, Double.NaN) })
    }

    /** The sleep spans as fractions of the trace's width; the steps are drawn evenly spaced. */
    val sleepShading: List<ClosedFloatingPointRange<Float>> get() = shading(sleeps)

    /** [sleepShading] split: the nights alone, and the naps alone, so each can carry its own mark. */
    val nightShading: List<ClosedFloatingPointRange<Float>> get() = shading(sleeps - naps.toSet())
    val napShading: List<ClosedFloatingPointRange<Float>> get() = shading(naps)

    private fun shading(ranges: List<LongRange>): List<ClosedFloatingPointRange<Float>> {
            if (points.size < 2) return emptyList()
            val spans = mutableListOf<ClosedFloatingPointRange<Float>>()
            var start = -1
            points.forEachIndexed { index, point ->
                val asleep = ranges.any { point.ts in it }
                if (asleep && start < 0) start = index
                if (start >= 0 && (!asleep || index == points.lastIndex)) {
                    val end = if (asleep) index else index - 1
                    spans += start.toFloat() / points.lastIndex..end.toFloat() / points.lastIndex
                    start = -1
                }
            }
            return spans
        }
}

/**
 * The steps over [from] to [to], oldest first, each scored from its heart rate and its RMSSD. Read a
 * day at a time, so a fortnight of beats is never held at once; every slice after the first starts on a
 * ten-minute boundary, so no step or RMSSD window is split between two reads.
 */
private suspend fun vivaStressPoints(
    viewModel: AppViewModel, days: List<DailyMetric>, from: Long, to: Long,
): List<VivaStress.Point> = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
    val resting = VivaStress.typicalResting(days)
    val typicalHrv = VivaStress.typicalHrv(days)
    val points = ArrayList<VivaStress.Point>()
    var start = from
    while (start < to) {
        // Slices after the first start on a ten-minute boundary, so no RMSSD window is split between two reads.
        val end = minOf(start / VivaStress.RMSSD_WINDOW_SECONDS * VivaStress.RMSSD_WINDOW_SECONDS + VivaStress.WINDOW_SECONDS, to)
        val buckets = orFallback(emptyList()) {
            viewModel.repo.hrBucketsUnion(viewModel.activeStrapId, start, end - 1, VivaStress.BUCKET_SECONDS)
        }
        if (buckets.isNotEmpty()) {
            val rmssd = orFallback(emptyMap()) {
                VivaStress.bucketRmssd(
                    viewModel.repo.rrIntervalsUnion(viewModel.activeStrapId, start, end - 1).sortedBy { it.ts },
                )
            }
            buckets.forEach {
                points += VivaStress.Point(it.bucket, VivaStress.level(it.avgBpm, resting, rmssd[it.bucket / VivaStress.RMSSD_WINDOW_SECONDS * VivaStress.RMSSD_WINDOW_SECONDS], typicalHrv))
            }
        }
        start = end
    }
    points
}

/** The wearer's [VivaStressNow] over [from] to [nowSeconds], the last 24 hours unless given; null when the strap banked no heart rate in it. */
internal suspend fun vivaStressNow(
    viewModel: AppViewModel,
    days: List<DailyMetric>,
    nowSeconds: Long = System.currentTimeMillis() / 1000L,
    from: Long = nowSeconds - VivaStress.WINDOW_SECONDS,
): VivaStressNow? {
    // The step still filling is left out: a few seconds of heart rate is not a reading.
    val points = vivaStressPoints(viewModel, days, from, nowSeconds)
        .filter { it.ts + VivaStress.BUCKET_SECONDS <= nowSeconds }
    if (points.isEmpty()) return null
    val sessions = orFallback(emptyList()) {
        viewModel.repo.sleepSessionsMerged(viewModel.activeStrapId, from - 86_400, nowSeconds)
    }
    val zone = java.time.ZoneId.systemDefault()
    val naps = sessions.groupBy { java.time.Instant.ofEpochSecond(it.endTs).atZone(zone).toLocalDate() }
        .flatMap { (day, list) -> VivaHomeMapper.naps(list, day, zone) }
    return VivaStressNow(points, sessions.map { it.effectiveStartTs..it.endTs }, naps.map { it.effectiveStartTs..it.endTs })
}

/** Local [date] from midnight to midnight: the reading a past day's home tile and Stress Monitor dial both average. */
internal suspend fun vivaStressOn(viewModel: AppViewModel, days: List<DailyMetric>, date: LocalDate, zone: ZoneId): VivaStressNow? {
    val end = date.plusDays(1).atStartOfDay(zone).toEpochSecond()
    return vivaStressNow(viewModel, days, nowSeconds = end, from = end - VivaStress.WINDOW_SECONDS)
}

/** The mean stress level of each of the last [count] local days that banked heart rate, oldest first. */
internal suspend fun vivaStressDaily(viewModel: AppViewModel, days: List<DailyMetric>, zone: ZoneId, count: Int = 14): List<Double> {
    val from = LocalDate.now(zone).minusDays(count - 1L).atStartOfDay(zone).toEpochSecond()
    return VivaStress.dailyMeans(vivaStressPoints(viewModel, days, from, System.currentTimeMillis() / 1000L), zone)
}
