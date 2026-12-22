package com.noop.ui.viva

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.DirectionsWalk
import androidx.compose.material.icons.outlined.Air
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.FitnessCenter
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.MonitorHeart
import androidx.compose.material.icons.outlined.MonitorWeight
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.ui.graphics.vector.ImageVector
import com.noop.analytics.StrainScorer
import com.noop.data.DailyMetric
import com.noop.data.WorkoutRow
import com.noop.ui.AppViewModel
import com.noop.ui.EffortScale
import com.noop.ui.UnitFormatter
import com.noop.ui.WorkoutEditing
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import org.json.JSONObject

/**
 * What the reference app's My Dashboard rows read beyond the daily rows, each keyed by day
 * ("yyyy-MM-dd"). [activityZoneMin] holds, per day, the minutes logged activities spent in zones 0 to 5
 * (zone 0 = under 40 %HRR): the reference's weekly zone rows count activity time only (on one wearer's
 * week its zone times summed exactly to the logged activities' durations).
 */
data class VivaDashboardExtras(
    val sleepPerformance: Map<String, Double> = emptyMap(),
    val sleepConsistency: Map<String, Double> = emptyMap(),
    val sleepNeedMin: Map<String, Double> = emptyMap(),
    val sleepDebtMin: Map<String, Double> = emptyMap(),
    val vo2Max: Map<String, Double> = emptyMap(),
    val weightKg: Map<String, Double> = emptyMap(),
    val bodyFatPct: Map<String, Double> = emptyMap(),
    val avgHr: Map<String, Double> = emptyMap(),
    val activityZoneMin: Map<String, List<Double>> = emptyMap(),
    val strengthMin: Map<String, Double> = emptyMap(),
    /** The Settings choice to show Body Fat in Lean Body Mass's row (NoopPrefs.vivaShowBodyFat). */
    val showBodyFat: Boolean = false,
)

/**
 * [block]'s result, or [fallback] when it fails. A cancelled load stays cancelled: catching the cancellation as a
 * failure would let it run on with empty reads and hand its half-built result to the screen.
 */
internal inline fun <T> orFallback(fallback: T, block: () -> T): T =
    try {
        block()
    } catch (e: kotlin.coroutines.cancellation.CancellationException) {
        throw e
    } catch (e: Throwable) {
        fallback
    }

/** [days] as the loaders read them: the SpO2 estimate folded in after they arrive is blanked, as no loader reads it. */
internal fun vivaLoaderKey(days: List<DailyMetric>): List<DailyMetric> = days.map { if (it.spo2Pct == null) it else it.copy(spo2Pct = null) }

/**
 * Loads [VivaDashboardExtras] for the [back] days ending [today]: 37 for Home (30-day baselines of weekly sums),
 * about six months for the Trend View. Everything but average heart rate, whose read of every minute of the window
 * is the slow part: [loadVivaAvgHr] adds it, so the rest can show first. [full] false (Viva Age) reads only
 * consistency, VO2 max, body fat and the activity minutes.
 */
suspend fun loadVivaDashboardBase(
    viewModel: AppViewModel, days: List<DailyMetric>, today: LocalDate, zone: ZoneId, maxHr: Double, back: Long = 37,
    full: Boolean = true,
): VivaDashboardExtras = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
    val repo = viewModel.repo
    val strap = viewModel.activeStrapId
    val fromDay = today.minusDays(back)
    val from = fromDay.toString()
    val to = today.toString()
    suspend fun series(key: String, source: String = "my-whoop") = orFallback(emptyMap<String, Double>()) {
        repo.resolvedSeries(key, source, from, to, strapDeviceId = strap).values.toMap()
    }
    val fromTs = fromDay.atStartOfDay(zone).toEpochSecond()
    val toTs = today.plusDays(1).atStartOfDay(zone).toEpochSecond()
    val workouts = orFallback(emptyList()) {
        WorkoutEditing.dedupCrossSource(
            repo.workoutsUnion(strap, fromTs, toTs) + repo.workouts("apple-health", fromTs, toTs) +
                repo.workouts("health-connect", fromTs, toTs),
        )
    }
    val zones = HashMap<String, MutableList<Double>>()
    val strength = HashMap<String, Double>()
    val restingByDay = days.associate { it.day to it.restingHr?.toDouble() }
    for (w in workouts) {
        val day = Instant.ofEpochSecond(w.startTs).atZone(zone).toLocalDate().toString()
        // Each activity reads only its own whole minutes: the buckets zoneMinutes keeps, averaged over the same
        // seconds as a read of the whole window would, at a fraction of the reading.
        val own = orFallback(emptyList()) { repo.hrBucketsUnion(strap, w.startTs / 60 * 60, (w.endTs / 60 + 1) * 60 - 1, 60L) }
        val minutes = VivaDashboard.zoneMinutes(w, own, restingByDay[day] ?: StrainScorer.defaultRestingHR, maxHr)
        val acc = zones.getOrPut(day) { MutableList(6) { 0.0 } }
        for (i in 0..5) acc[i] += minutes[i]
        if (VivaDashboard.isStrength(w.sport)) strength[day] = (strength[day] ?: 0.0) + minutes.sum()
    }
    VivaDashboardExtras(
        sleepPerformance = if (full) series("sleep_performance") else emptyMap(),
        sleepConsistency = series("sleep_consistency"),
        sleepNeedMin = if (full) series("sleep_need_min") else emptyMap(),
        sleepDebtMin = if (full) series("sleep_debt_min") else emptyMap(),
        vo2Max = series("vo2max_est"),
        weightKg = if (full) series("weight", "apple-health") else emptyMap(),
        bodyFatPct = series("body_fat", "apple-health"),
        activityZoneMin = zones,
        strengthMin = strength,
    )
}

/**
 * Average heart rate per physiological day over the [back] days ending [today]: the mean of the minute means from
 * sleep onset to the next onset (now for the open day), as the reference counts it; a day without a stored onset
 * keeps its calendar day.
 */
suspend fun loadVivaAvgHr(viewModel: AppViewModel, context: android.content.Context, today: LocalDate, zone: ZoneId, back: Long = 37): Map<String, Double> =
    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
        val repo = viewModel.repo
        val strap = viewModel.activeStrapId
        val fromDay = today.minusDays(back)
        val fromTs = fromDay.atStartOfDay(zone).toEpochSecond()
        val toTs = today.plusDays(1).atStartOfDay(zone).toEpochSecond()
        // The window's minutes, from the kept copy for every block whose rows are unchanged since it was built.
        val buckets = orFallback(emptyList()) {
            VivaHrMinuteStore.shared(context).minutes(
                strap, fromTs, toTs,
                fingerprint = { a, b -> repo.hrFingerprintUnion(strap, a, b) },
                build = { a, b -> repo.hrBucketsUnion(strap, a, b, 60L) },
            )
        }
        val onsets = orFallback(emptyMap<String, Double>()) {
            repo.resolvedSeries("day_cycle_onset_ts", "my-whoop", fromDay.toString(), today.toString(), strapDeviceId = strap).values.toMap()
        }.mapValues { it.value.toLong() }.toSortedMap()
        VivaDashboard.averageHrByDay(buckets, onsets, zone, System.currentTimeMillis() / 1000)
    }

/** [loadVivaDashboardBase] with [loadVivaAvgHr], for screens that show everything at once. */
suspend fun loadVivaDashboard(
    viewModel: AppViewModel, context: android.content.Context, days: List<DailyMetric>, today: LocalDate, zone: ZoneId, maxHr: Double, back: Long = 37,
): VivaDashboardExtras =
    loadVivaDashboardBase(viewModel, days, today, zone, maxHr, back).copy(avgHr = loadVivaAvgHr(viewModel, context, today, zone, back))

/** The reference app's My Dashboard: 8 rows above the stress and strain cards, 16 below them. */
object VivaDashboard {

    /**
     * Average heart rate per day from minute [buckets] sorted by start: for each local calendar day holding buckets,
     * the mean of the buckets from its sleep onset to the next day's ([onsets] by day, [now] for the open day), or
     * of its calendar day when it has no onset or no bucket in that span. One walk over the buckets and a search for
     * each span, adding the same values in the same order as filtering them would, so every mean is bit-identical.
     */
    fun averageHrByDay(buckets: List<com.noop.data.HrBucket>, onsets: java.util.SortedMap<String, Long>, zone: ZoneId, now: Long): Map<String, Double> {
        val calendar = LinkedHashMap<String, Double>()
        if (buckets.isEmpty()) return calendar
        var date = Instant.ofEpochSecond(buckets.first().bucket).atZone(zone).toLocalDate()
        var nextStart = date.plusDays(1).atStartOfDay(zone).toEpochSecond()
        var sum = 0.0
        var count = 0
        for (b in buckets) {
            if (b.bucket >= nextStart) {
                calendar[date.toString()] = sum / count
                date = Instant.ofEpochSecond(b.bucket).atZone(zone).toLocalDate()
                nextStart = date.plusDays(1).atStartOfDay(zone).toEpochSecond()
                sum = 0.0
                count = 0
            }
            sum += b.avgBpm
            count++
        }
        calendar[date.toString()] = sum / count
        fun firstAtOrAfter(ts: Long): Int {
            var lo = 0
            var hi = buckets.size
            while (lo < hi) {
                val mid = (lo + hi) ushr 1
                if (buckets[mid].bucket < ts) lo = mid + 1 else hi = mid
            }
            return lo
        }
        val out = LinkedHashMap<String, Double>()
        for ((day, calendarMean) in calendar) {
            val start = onsets[day]
            val end = onsets.tailMap(day).entries.firstOrNull { it.key > day }?.value ?: now
            var mean = calendarMean
            if (start != null) {
                val lo = firstAtOrAfter(start)
                val hi = firstAtOrAfter(end)
                if (hi > lo) {
                    var inside = 0.0
                    for (i in lo until hi) inside += buckets[i].avgBpm
                    mean = inside / (hi - lo)
                }
            }
            out[day] = mean
        }
        return out
    }

    /** Lower edges of zones 1 to 5 as shares of heart-rate reserve (github.com/LeonardSEO/wearable5.0, MIT, "ZR-1"). */
    val ZONE_EDGES_HRR = listOf(0.4, 0.6, 0.7, 0.8, 0.9)

    /** Sports whose time counts as strength activity. */
    fun isStrength(sport: String): Boolean =
        sport.lowercase(Locale.US).let { s -> listOf("weight", "strength", "lift", "functional", "crossfit").any { it in s } }

    /**
     * Minutes [w] spent in zones 0 to 5 by [ZONE_EDGES_HRR] (5.9 % of time misplaced against the reference on 22
     * workouts, 35 % with %HRmax edges). An imported session's own
     * zone shares win; otherwise the strap's one-minute means inside the session are banded.
     */
    fun zoneMinutes(w: WorkoutRow, buckets: List<com.noop.data.HrBucket>, resting: Double, maxHr: Double): List<Double> {
        val total = (w.durationS ?: (w.endTs - w.startTs).toDouble()) / 60.0
        w.zonesJSON?.let { json ->
            runCatching {
                val o = JSONObject(json)
                val shares = (1..5).map { o.optDouble("zone$it", 0.0) / 100.0 }
                return listOf(total * (1.0 - shares.sum()).coerceAtLeast(0.0)) + shares.map { it * total }
            }
        }
        val out = MutableList(6) { 0.0 }
        val inside = buckets.filter { it.bucket >= w.startTs && it.bucket < w.endTs }
        if (inside.isEmpty()) return out.also { it[0] = total }
        val reserve = (maxHr - resting).coerceAtLeast(1.0)
        for (b in inside) {
            val pct = (b.avgBpm - resting) / reserve
            out[ZONE_EDGES_HRR.count { pct >= it }] += total / inside.size
        }
        return out
    }

    /**
     * The dashboard rows that are not plain day-row columns, as per-day series. Home's rows and the Trend
     * View they open both read these, so a card and its chart cannot disagree. Weekly rows are the sum of
     * the 7 days ending on the day; body readings carry the latest one. Days before the first day with any
     * data ([firstDay] or the first logged activity) are empty rather than a zero week.
     */
    fun series(x: VivaDashboardExtras, firstDay: String?): Map<VivaTrendMetric, VivaTrendMetric.Series> {
        val start = listOfNotNull(firstDay, x.activityZoneMin.keys.minOrNull(), x.strengthMin.keys.minOrNull()).minOrNull()
        fun latest(map: Map<String, Double>) = VivaTrendMetric.Series { d -> map.filterKeys { it <= d }.maxByOrNull { it.key }?.value }
        fun week(map: Map<String, Double>) = VivaTrendMetric.Series { d ->
            if (start == null || d < start) null
            else LocalDate.parse(d).let { end -> (0L..6L).sumOf { map[end.minusDays(it).toString()] ?: 0.0 } }
        }
        fun zones(range: IntRange) = x.activityZoneMin.mapValues { (_, z) -> range.sumOf { z[it] } }
        fun daily(map: Map<String, Double>) = VivaTrendMetric.Series { map[it] }
        val bodyFat = latest(x.bodyFatPct)
        return mapOf(
            VivaTrendMetric.SLEEP_CONSISTENCY to daily(x.sleepConsistency),
            VivaTrendMetric.SLEEP_NEEDED to daily(x.sleepNeedMin),
            VivaTrendMetric.SLEEP_DEBT to daily(x.sleepDebtMin),
            VivaTrendMetric.AVERAGE_HR to daily(x.avgHr),
            VivaTrendMetric.ZONES_1_3 to week(zones(1..3)),
            VivaTrendMetric.ZONES_4_5 to week(zones(4..5)),
            VivaTrendMetric.ZONES_ALL to week(zones(0..5)),
            VivaTrendMetric.STRENGTH_TIME to week(x.strengthMin),
            VivaTrendMetric.VO2_MAX to latest(x.vo2Max),
            VivaTrendMetric.LEAN_BODY_MASS to VivaTrendMetric.Series { d -> bodyFat.at(d)?.let { 100.0 - it } },
            VivaTrendMetric.BODY_FAT to bodyFat,
            VivaTrendMetric.WEIGHT to latest(x.weightKg),
        )
    }

    fun rows(input: VivaHomeInput, x: VivaDashboardExtras, locale: Locale): Pair<List<VivaHomeData.Metric>, List<VivaHomeData.Metric>> {
        val dayKey = input.selectedDayKey
        val byDay = input.days.associateBy { it.day }
        val prior = (1L..30L).map { input.selectedDay.minusDays(it).toString() }
        fun daily(field: (DailyMetric) -> Double?): (String) -> Double? =
            { d -> (if (d == dayKey) input.metric ?: byDay[d] else byDay[d])?.let(field) }
        val extra = series(x, input.days.minOfOrNull { it.day })
        fun of(metric: VivaTrendMetric): (String) -> Double? = { d -> extra.getValue(metric).at(d) }
        fun trend(metric: VivaTrendMetric) = daily { metric.value(it) }

        val whole: (Double?) -> String = { v -> v?.let { VivaScoreRing.roundHalfAwayFromZero(it).toString() } ?: "--" }
        val grouped: (Double?) -> String = { v -> v?.let { NumberFormat.getIntegerInstance(locale).format(VivaScoreRing.roundHalfAwayFromZero(it)) } ?: "--" }
        val one: (Double?) -> String = { v -> v?.let { String.format(locale, "%.1f", it) } ?: "--" }
        val clock: (Double?) -> String = { v -> v?.let { VivaTrendMetric.clock(it) } ?: "--" }

        /** A row with today's value and the mean of the 30 days before (weekly rows: of the weekly sums). */
        fun row(id: String, icon: ImageVector, label: String, value: (String) -> Double?, format: (Double?) -> String,
                unit: String? = null, today: Double? = null, carry: VivaTrendMetric? = null): VivaHomeData.Metric {
            // Today, a vital with no reading of its own shows the one the Health Monitor shows, stamped with its day.
            val reading = carry?.takeIf { input.dayOffset == 0 }?.todayOrCarried(input.days, input.metric, dayKey)
            val shown = reading?.value ?: today ?: value(dayKey)
            val stamp = reading?.carriedDay
            val past = prior.mapNotNull(value)
            val base = if (past.isEmpty()) null else past.average()
            return VivaHomeData.Metric(
                id = id, icon = icon, label = label, value = format(shown), unit = unit.takeIf { shown != null },
                baseline = stamp?.let { VivaConsistency.dayLabel(it, locale) } ?: base?.let(format),
                // Every row opens its Trend View (VivaTrendMetric.forVitalKey maps each id).
                trend = if (stamp != null) VivaTrend.FLAT else VivaHomeMapper.trend(shown, base), opens = true,
            )
        }

        val strainNow = input.effort?.let { UnitFormatter.effortValue(it, EffortScale.WHOOP) }

        val top = listOf(
            row("hrv", Icons.Outlined.MonitorHeart, "Heart Rate Variability", daily { it.avgHrv }, whole, carry = VivaTrendMetric.HRV),
            row("rhr", Icons.Outlined.FavoriteBorder, "Resting Heart Rate", daily { it.restingHr?.toDouble() }, whole, carry = VivaTrendMetric.RESTING_HR),
            row("steps_est", Icons.AutoMirrored.Outlined.DirectionsWalk, "Steps", daily { it.steps?.toDouble() }, grouped),
            row("zones13", Icons.Outlined.Timer, "HR Zones 1-3 (Weekly)", of(VivaTrendMetric.ZONES_1_3), clock),
            row("zones45", Icons.Outlined.Timer, "HR Zones 4-5 (Weekly)", of(VivaTrendMetric.ZONES_4_5), clock),
            row("strength", Icons.Outlined.FitnessCenter, "Strength Activity Time", of(VivaTrendMetric.STRENGTH_TIME), clock),
            row("vo2max", Icons.Outlined.Speed, "VO₂ Max", of(VivaTrendMetric.VO2_MAX), whole),
            row("active_kcal", Icons.Outlined.LocalFireDepartment, "Calories", daily { it.activeKcalEst }, grouped),
        )
        val rest = listOf(
            row("avg_hr", Icons.Outlined.FavoriteBorder, "Average Heart Rate", of(VivaTrendMetric.AVERAGE_HR), whole),
            row("strain", Icons.Outlined.LocalFireDepartment, "Day Strain",
                daily { d -> d.strain?.let { UnitFormatter.effortValue(it, EffortScale.WHOOP) } }, one, today = strainNow),
            row("asleep", Icons.Outlined.Bedtime, "Hours of Sleep", daily { it.totalSleepMin }, clock),
            row("zones_all", Icons.Outlined.Timer, "HR Zones All (Weekly)", of(VivaTrendMetric.ZONES_ALL), clock),
            if (x.showBodyFat) row("body_fat", Icons.Outlined.MonitorWeight, "Body Fat", of(VivaTrendMetric.BODY_FAT), one, unit = "%")
            else row("lean_mass", Icons.Outlined.MonitorWeight, "Lean Body Mass", of(VivaTrendMetric.LEAN_BODY_MASS), one, unit = "%"),
            row("recovery", Icons.Outlined.FavoriteBorder, "Recovery", daily { it.recovery }, whole, unit = "%"),
            row("resp", Icons.Outlined.Air, "Respiratory Rate", daily { it.respRateBpm }, one, carry = VivaTrendMetric.RESPIRATORY_RATE),
            row("restorative_pct", Icons.Outlined.Bedtime, "Restorative Sleep (%)", trend(VivaTrendMetric.RESTORATIVE_PERCENT), whole, unit = "%"),
            row("restorative_min", Icons.Outlined.Bedtime, "Restorative Sleep (Hrs)", trend(VivaTrendMetric.RESTORATIVE_SLEEP), clock),
            row("consistency", Icons.Outlined.Bedtime, "Sleep Consistency", of(VivaTrendMetric.SLEEP_CONSISTENCY), whole, unit = "%"),
            row("debt", Icons.Outlined.Bedtime, "Sleep Debt", of(VivaTrendMetric.SLEEP_DEBT), clock),
            row("efficiency", Icons.Outlined.Bedtime, "Sleep Efficiency", trend(VivaTrendMetric.SLEEP_EFFICIENCY), whole, unit = "%"),
            row("need", Icons.Outlined.Bedtime, "Sleep Needed", of(VivaTrendMetric.SLEEP_NEEDED), clock),
            row("rest", Icons.Outlined.Bedtime, "Sleep Performance", { x.sleepPerformance[it] }, whole, unit = "%", today = input.sleepPercent),
            row("in_bed", Icons.Outlined.Bedtime, "Time in Bed", trend(VivaTrendMetric.TIME_IN_BED), clock),
            row("weight", Icons.Outlined.MonitorWeight, "Weight", of(VivaTrendMetric.WEIGHT), one, unit = "kg"),
        )
        return top to rest
    }
}
