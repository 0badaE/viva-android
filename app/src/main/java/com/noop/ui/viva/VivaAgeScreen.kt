package com.noop.ui.viva

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.noop.analytics.VivaAge
import com.noop.analytics.VivaAge.Metric
import com.noop.ui.AppViewModel
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/** Words, numbers and ranges for Viva Age, kept apart from layout so they can be tested. */
object VivaAgeText {
    fun name(m: Metric): String = when (m) {
        Metric.SLEEP_CONSISTENCY -> "Sleep Consistency"
        Metric.SLEEP_HOURS -> "Hours of Sleep"
        Metric.ZONES_1_3 -> "HR Zones 1-3 (weekly)"
        Metric.ZONES_4_5 -> "HR Zones 4-5 (weekly)"
        Metric.STRENGTH -> "Strength Time (weekly)"
        Metric.STEPS -> "Steps"
        Metric.VO2_MAX -> "VO\u2082 Max"
        Metric.RESTING_HR -> "Resting Heart Rate"
        Metric.LEAN_MASS -> "Lean Body Mass"
    }

    /** Hours as h:mm. */
    fun hours(h: Double): String {
        val minutes = (h * 60).roundToInt().coerceAtLeast(0)
        return "%d:%02d".format(Locale.US, minutes / 60, minutes % 60)
    }

    fun value(m: Metric, v: Double): String = when (m) {
        Metric.SLEEP_CONSISTENCY -> "${v.roundToInt()}%"
        Metric.SLEEP_HOURS, Metric.ZONES_1_3, Metric.ZONES_4_5, Metric.STRENGTH -> "${hours(v)} h"
        Metric.STEPS -> java.text.NumberFormat.getIntegerInstance(Locale.getDefault()).format(v.roundToInt())
        Metric.VO2_MAX -> "${v.roundToInt()}"
        Metric.RESTING_HR -> "${v.roundToInt()} bpm"
        Metric.LEAN_MASS -> "%.1f%%".format(Locale.getDefault(), v)
    }

    /** Years added (+) or taken off (-), one decimal; under a twentieth of a year reads as none. */
    fun impact(years: Double): String = if (abs(years) < 0.05) "0.0" else "%+.1f".format(Locale.US, years)

    /** The span each metric's bar covers, wide enough for most people's values. */
    fun range(m: Metric): ClosedFloatingPointRange<Double> = when (m) {
        Metric.SLEEP_CONSISTENCY -> 40.0..100.0
        Metric.SLEEP_HOURS -> 5.0..8.0
        Metric.ZONES_1_3 -> 0.0..3.0
        Metric.ZONES_4_5 -> 0.0..1.0
        Metric.STRENGTH -> 0.0..2.0
        Metric.STEPS -> 0.0..16000.0
        Metric.VO2_MAX -> 15.0..70.0
        Metric.RESTING_HR -> 40.0..80.0
        Metric.LEAN_MASS -> 60.0..90.0
    }

    /** How far the age sits from the real one, in words. */
    fun difference(age: Double, realAge: Double): String {
        val gap = age - realAge
        val years = "%.1f".format(Locale.getDefault(), abs(gap))
        return when {
            abs(gap) < 0.05 -> "Right on your real age"
            gap > 0 -> "$years ${if (abs(gap) == 1.0) "year" else "years"} older"
            else -> "$years ${if (abs(gap) == 1.0) "year" else "years"} younger"
        }
    }

    fun age(age: Double): String = if (age < VivaAge.MIN_SHOWN_AGE) "<18" else "%.1f".format(Locale.getDefault(), age)

    fun pace(pace: Double): String = when {
        pace >= 1.5 -> "Faster than time"
        pace > 0.5 -> "In step with time"
        pace >= -0.5 -> "Holding steady"
        else -> "Turning back"
    }
}

private fun impactColor(years: Double): Color = when {
    years >= 0.05 -> VivaStyle.warning
    years <= -0.05 -> VivaStyle.positive
    else -> VivaStyle.textSecondary
}

private val GROUPS = listOf(
    "Sleep" to listOf(Metric.SLEEP_CONSISTENCY, Metric.SLEEP_HOURS),
    "Strain" to listOf(Metric.ZONES_1_3, Metric.ZONES_4_5, Metric.STRENGTH, Metric.STEPS),
    "Fitness" to listOf(Metric.VO2_MAX, Metric.RESTING_HR, Metric.LEAN_MASS),
)

/**
 * Viva Age: the orb with the age, Pace of Aging, and the nine habits behind it with what each adds or takes off.
 * The age counts up from the real age as the orb grows from a spark, once, when the page opens.
 */
@Composable
fun VivaAgeScreen(viewModel: AppViewModel, onBack: () -> Unit) {
    val days by viewModel.vivaDays.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var state by remember { mutableStateOf<VivaAgeState>(VivaAgeState.Loading) }
    // No days yet means the app is still reading them, not that none were slept: wait rather than show it locked.
    val loaderDays = remember(days) { vivaLoaderKey(days) }
    LaunchedEffect(loaderDays) {
        state = if (loaderDays.isEmpty()) VivaAgeState.Loading else orFallback<VivaAgeState>(VivaAgeState.Loading) { loadVivaAgeState(viewModel, loaderDays, context) }
    }
    var info by remember { mutableStateOf(false) }

    VivaDetailScaffold(title = "Viva Age", onBack = onBack, trailing = VivaBarTrailing.INFO, onTrailing = { info = true }) {
        when (val s = state) {
            VivaAgeState.Loading -> Box(Modifier.fillMaxWidth().height(380.dp))
            is VivaAgeState.Locked -> LockedHero(s.nights)
            is VivaAgeState.Ready -> {
                val r = s.result
                // The marker runs from -1x to the pace and the orb takes the colour of the band under it, then
                // settles on its own; held at the end under reduced motion or battery saver.
                val still = com.noop.ui.rememberPoseStill()
                val target = r.pace.toFloat().coerceIn(-1f, 3f)
                val sweep = remember(r) { Animatable(if (still) target else -1f) }
                val settle = remember(r) { Animatable(if (still) 1f else 0f) }
                LaunchedEffect(r) {
                    if (still) return@LaunchedEffect
                    sweep.animateTo(target, tween(3500, delayMillis = 400, easing = CubicBezierEasing(0.45f, 0f, 0.25f, 1f)))
                    settle.animateTo(1f, tween(900))
                }
                val mood = VivaAgeMood.of(r.age, r.realAge)
                WeekHeader(r.asOf)
                val span = target + 1f
                AgeHero(
                    r,
                    tint = { if (settle.value >= 1f) null else blendTint(paceTint(sweep.value), mood.shell to mood.glow, settle.value) },
                    progress = { if (span <= 0f) 1f else ((sweep.value + 1f) / span).coerceIn(0f, 1f) },
                )
                if (r.calibrating) CalibratingNote()
                PaceCard(r.pace, marker = { sweep.value })
                GROUPS.forEach { (title, metrics) ->
                    VivaCard(title = title) {
                        Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
                            metrics.filter { it in r.impacts }.forEach { MetricRow(it, r) }
                            if (metrics.none { it in r.impacts }) Text("No data yet.", style = VivaFont.caption, color = VivaStyle.textSecondary)
                        }
                    }
                }
                Text(
                    "Each habit is compared with a healthy benchmark for your age and sex. Viva Age is a wellness estimate, not a medical or biological age.",
                    Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                    style = VivaFont.caption, color = VivaStyle.textTertiary,
                )
            }
        }
    }
    if (info) VivaInfoDialog(
        title = "About Viva Age",
        paragraphs = listOf(
            "Viva Age estimates how old your body acts, from nine habits over the last six months: how long and how regularly you sleep, how much you move and train, your daily steps, resting heart rate, cardio fitness (VO\u2082 max) and lean mass.",
            "Each habit is compared with a healthy benchmark for your age and sex. Falling short of it adds time. Going past it takes time off, but only where research shows a further benefit, so some habits can only stay neutral. The years from all nine are added to your real age.",
            "Pace of Aging looks only at the last 30 days. 1.0\u00d7 means your Viva Age is rising with the calendar; above that it is rising faster, below it slower, and below zero it is coming down.",
            "Viva Age updates every Sunday and needs 21 nights of sleep in a month. It settles over the first 90 days. It is a wellness estimate, not a medical or biological age.",
        ),
        onDismiss = { info = false },
    )
}

/** Days from today to the Sunday after [asOf], when the age next updates: the one count the page and the card show. */
internal fun daysToNextUpdate(asOf: LocalDate, today: LocalDate): Long =
    ChronoUnit.DAYS.between(today, asOf.with(java.time.temporal.TemporalAdjusters.next(DayOfWeek.SUNDAY))).coerceAtLeast(0)

/** "Next update in 3 days", or "Update in 3 days" with [short]. */
internal fun nextUpdateText(inDays: Long, short: Boolean = false): String {
    val lead = if (short) "Update" else "Next update"
    return if (inDays <= 1) "$lead tomorrow" else "$lead in $inDays days"
}

@Composable
private fun WeekHeader(asOf: LocalDate) {
    val locale = Locale.getDefault()
    val week = DateTimeFormatter.ofPattern("MMM d", locale)
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        VivaLabel("Week of ${asOf.format(week)}", color = VivaStyle.textPrimary)
        Text(
            nextUpdateText(daysToNextUpdate(asOf, com.noop.ui.logicalDayNow())),
            style = VivaFont.caption, color = VivaStyle.textSecondary,
        )
    }
}

@Composable
private fun AgeHero(r: VivaAge.Result, tint: (() -> Pair<Color, Color>?)? = null, progress: () -> Float = { 1f }) {
    val mood = VivaAgeMood.of(r.age, r.realAge)
    val bloom = remember { Animatable(0f) }
    val support = remember { Animatable(0f) }
    LaunchedEffect(r.age) {
        // Lead: the orb blooms while the number counts from the real age to Viva Age; the words settle in
        // alongside, a little later and with less travel, so the whole reads as one gesture.
        kotlinx.coroutines.coroutineScope {
            launch { bloom.animateTo(1f, tween(1300, easing = FastOutSlowInEasing)) }
            launch { support.animateTo(1f, tween(500, delayMillis = 650)) }
        }
    }
    val label = "Viva Age ${VivaAgeText.age(r.age)}, ${VivaAgeText.difference(r.age, r.realAge)}"
    Box(Modifier.fillMaxWidth().height(380.dp).clipToBounds().semantics(mergeDescendants = true) { contentDescription = label }, contentAlignment = Alignment.Center) {
        VivaAgeOrb(mood, Modifier.fillMaxSize(), bloom = { bloom.value }, tint = tint)
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            // The number counts on the Pace of Aging marker's own clock, so it lands with the bar and the colour.
            val shown = r.realAge + (r.age - r.realAge) * progress().toDouble()
            Text(VivaAgeText.age(shown), style = VivaFont.number(64), color = VivaStyle.textPrimary)
            VivaLabel("Viva Age", color = VivaStyle.textPrimary)
            Spacer(Modifier.height(6.dp))
            Text(
                VivaAgeText.difference(r.age, r.realAge),
                Modifier.graphicsLayer { alpha = support.value; translationY = (1f - support.value) * 10.dp.toPx() },
                style = VivaFont.bodyStrong,
                color = when (mood) {
                    VivaAgeMood.OLDER, VivaAgeMood.MUCH_OLDER -> VivaStyle.warning
                    VivaAgeMood.YOUNGER -> VivaStyle.positive
                    else -> VivaStyle.textSecondary
                },
            )
        }
    }
}

@Composable
private fun LockedHero(nights: Int) {
    val bloom = remember { Animatable(0f) }
    LaunchedEffect(Unit) { bloom.animateTo(1f, tween(1300, easing = FastOutSlowInEasing)) }
    Box(Modifier.fillMaxWidth().height(380.dp).clipToBounds(), contentAlignment = Alignment.Center) {
        VivaAgeOrb(VivaAgeMood.LOCKED, Modifier.fillMaxSize(), bloom = { bloom.value })
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("${nights.coerceAtMost(VivaAge.MIN_NIGHTS)}/${VivaAge.MIN_NIGHTS}", style = VivaFont.number(48), color = VivaStyle.textPrimary)
            VivaLabel("Nights", color = VivaStyle.textPrimary)
        }
    }
    val left = (VivaAge.MIN_NIGHTS - nights).coerceAtLeast(0)
    Text(
        "Viva Age unlocks after ${VivaAge.MIN_NIGHTS} nights of sleep in a month. " +
            if (left == 1) "One more night to go." else "$left more nights to go.",
        Modifier.fillMaxWidth().padding(horizontal = 12.dp),
        style = VivaFont.body, color = VivaStyle.textSecondary, textAlign = TextAlign.Center,
    )
}

@Composable
private fun CalibratingNote() {
    Row(
        Modifier.fillMaxWidth().background(VivaStyle.inset, RoundedCornerShape(VivaStyle.tileRadius)).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.background(VivaStyle.chip, RoundedCornerShape(3.dp)).padding(horizontal = 6.dp, vertical = 3.dp)) {
            VivaLabel("Calibrating", color = VivaStyle.textPrimary)
        }
        Spacer(Modifier.width(10.dp))
        Text("Viva Age moves more while it learns you. It settles after 90 days of data.", style = VivaFont.caption, color = VivaStyle.textSecondary)
    }
}

@Composable
private fun PaceCard(pace: Double, marker: () -> Float) {
    VivaCard(title = "Pace of Aging") {
        Row(verticalAlignment = Alignment.Bottom) {
            Text("%.1f\u00d7".format(Locale.getDefault(), pace), style = VivaFont.valueLarge, color = VivaStyle.textPrimary)
            Spacer(Modifier.width(10.dp))
            Text(VivaAgeText.pace(pace), Modifier.padding(bottom = 4.dp), style = VivaFont.body, color = VivaStyle.textSecondary)
        }
        Spacer(Modifier.height(10.dp))
        PaceRuler(marker)
    }
}

/**
 * -1x to 3x as one pill in the orb's four colours, a quarter each and blending into the next around 0x, 1x and 2x:
 * green where the age comes down, cyan slower than the calendar, amber faster, purple much faster. Ticks at every
 * half, the scale under them, and the dot at [marker] (read only while drawing).
 */
@Composable
private fun PaceRuler(marker: () -> Float) {
    val measurer = rememberTextMeasurer()
    val labelStyle = VivaFont.body.copy(color = VivaStyle.textSecondary)
    Box(
        Modifier.fillMaxWidth().height(62.dp).clearAndSetSemantics {}.drawWithCache {
            val barH = 12.dp.toPx()
            val barTop = 12.dp.toPx()
            val ring = 10.dp.toPx()
            val left = ring
            val w = size.width - 2 * ring
            val bar = Brush.horizontalGradient(
                *PACE_STOPS.indices.map { PACE_STOPS[it] to paceStopColors { m -> m.glow }[it] }.toTypedArray(),
                startX = left, endX = left + w,
            )
            val labels = listOf("-1\u00d7", "0\u00d7", "1\u00d7", "2\u00d7", "3\u00d7").map { measurer.measure(it, labelStyle) }
            val stroke = 1.dp.toPx()
            onDrawBehind {
                for (k in 0..8) {
                    val x = left + w * k / 8f
                    val major = k % 2 == 0
                    val len = (if (major) 6.dp else 3.dp).toPx()
                    val tick = VivaStyle.textTertiary.copy(alpha = if (major) 0.9f else 0.5f)
                    drawLine(tick, Offset(x, barTop - 4.dp.toPx() - len), Offset(x, barTop - 4.dp.toPx()), stroke)
                    drawLine(tick, Offset(x, barTop + barH + 4.dp.toPx()), Offset(x, barTop + barH + 4.dp.toPx() + len), stroke)
                }
                drawRoundRect(bar, Offset(left, barTop), Size(w, barH), CornerRadius(barH / 2f))
                labels.forEachIndexed { k, label ->
                    val lx = (left + w * k / 4f - label.size.width / 2f).coerceIn(0f, size.width - label.size.width)
                    drawText(label, topLeft = Offset(lx, barTop + barH + 14.dp.toPx()))
                }
                val m = marker()
                val x = left + ((m + 1f) / 4f).coerceIn(0f, 1f) * w
                val cy = barTop + barH / 2f
                drawCircle(VivaStyle.canvasBottom, ring, Offset(x, cy))
                drawCircle(VivaStyle.textPrimary, ring - 3.dp.toPx(), Offset(x, cy))
            }
        },
    )
}

/** The Pace of Aging moods, -1x to 3x a quarter each, from healthiest to least. */
private val PACE_BANDS = listOf(VivaAgeMood.YOUNGER, VivaAgeMood.ON_TRACK, VivaAgeMood.OLDER, VivaAgeMood.MUCH_OLDER)

/** Where on the bar (0..1) each mood's colour holds and where it hands over: solid through most of its quarter,
 *  blending into the next over the middle eighth of the bar around each boundary. */
private val PACE_STOPS = floatArrayOf(0f, 0.19f, 0.31f, 0.44f, 0.56f, 0.69f, 0.81f, 1f)

/** Each mood's colour at both of its stops, in [PACE_STOPS] order. */
private fun paceStopColors(pick: (VivaAgeMood) -> Color): List<Color> = PACE_BANDS.flatMap { listOf(pick(it), pick(it)) }

/** The colour at [x] (0..1) along [colors] spread over [PACE_STOPS]. */
private fun colorAlong(x: Float, colors: List<Color>): Color {
    val i = (1 until PACE_STOPS.size).first { x <= PACE_STOPS[it] || it == PACE_STOPS.size - 1 }
    val t = ((x - PACE_STOPS[i - 1]) / (PACE_STOPS[i] - PACE_STOPS[i - 1])).coerceIn(0f, 1f)
    return androidx.compose.ui.graphics.lerp(colors[i - 1], colors[i], t)
}

/** The orb's mesh and glow for a point on the pace scale: the bar's own colour under it. */
internal fun paceTint(pace: Float): Pair<Color, Color> {
    val x = ((pace + 1f) / 4f).coerceIn(0f, 1f)
    return colorAlong(x, paceStopColors { it.shell }) to colorAlong(x, paceStopColors { it.glow })
}

/** [from] blended toward [to] by [t] (0..1), mesh and glow alike. */
internal fun blendTint(from: Pair<Color, Color>, to: Pair<Color, Color>, t: Float): Pair<Color, Color> =
    androidx.compose.ui.graphics.lerp(from.first, to.first, t) to androidx.compose.ui.graphics.lerp(from.second, to.second, t)

@Composable
private fun MetricRow(m: Metric, r: VivaAge.Result) {
    val years = r.impacts.getValue(m)
    val six = r.sixMonth.values[m]
    val thirty = r.thirtyDay.values[m]
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(VivaAgeText.name(m), style = VivaFont.bodyStrong, color = VivaStyle.textPrimary)
                Text(
                    listOfNotNull(six?.let { "6-month ${VivaAgeText.value(m, it)}" }, thirty?.let { "30-day ${VivaAgeText.value(m, it)}" }).joinToString("   "),
                    style = VivaFont.caption, color = VivaStyle.textSecondary,
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(VivaAgeText.impact(years), style = VivaFont.valueSmall, color = impactColor(years))
                Text("years", style = VivaFont.caption, color = VivaStyle.textTertiary)
            }
        }
        ImpactBar(m, six, thirty, r.realAge)
    }
}

/**
 * The metric's range as a bar: amber where it adds years, white around the benchmark, green where going
 * further takes years off; the 6-month average marked above (filled) and the 30-day average below (outline).
 */
@Composable
private fun ImpactBar(m: Metric, six: Double?, thirty: Double?, age: Double) {
    val sex = com.noop.ui.ProfileStore.from(LocalContext.current).sex
    Box(
        Modifier.fillMaxWidth().height(26.dp).drawWithCache {
            val span = VivaAgeText.range(m)
            fun x(v: Double) = ((v - span.start) / (span.endInclusive - span.start)).coerceIn(0.0, 1.0).toFloat() * size.width
            val benchmark = VivaAge.benchmark(m, age, sex)
            val scale = if (m == Metric.STEPS) VivaAge.STEP_SCALE else 1.0
            // White band: past the benchmark until going further earns a twentieth of a year.
            val band = if (m.credit > 0) 0.05 / m.credit * scale else span.endInclusive - span.start
            val shortEnd = x(benchmark)
            val bandEnd = if (m.moreIsBetter) x(benchmark + band) else x(benchmark - band)
            val h = 6.dp.toPx()
            val top = (size.height - h) / 2f
            val radius = CornerRadius(h / 2f)
            fun marker(v: Double, above: Boolean) = Path().apply {
                val px = x(v)
                if (above) { moveTo(px, top - 1.dp.toPx()); lineTo(px - 5.dp.toPx(), top - 8.dp.toPx()); lineTo(px + 5.dp.toPx(), top - 8.dp.toPx()) }
                else { moveTo(px, top + h + 1.dp.toPx()); lineTo(px - 5.dp.toPx(), top + h + 8.dp.toPx()); lineTo(px + 5.dp.toPx(), top + h + 8.dp.toPx()) }
                close()
            }
            val sixMark = six?.let { marker(it, above = true) }
            val thirtyMark = thirty?.let { marker(it, above = false) }
            onDrawBehind {
                drawRoundRect(VivaStyle.ringTrack, Offset(0f, top), Size(size.width, h), radius)
                fun segment(from: Float, to: Float, color: Color) {
                    val a = minOf(from, to); val b = maxOf(from, to)
                    if (b - a > 0.5f) drawRoundRect(color, Offset(a, top), Size(b - a, h), radius)
                }
                if (m.moreIsBetter) {
                    segment(0f, shortEnd, VivaStyle.warning.copy(alpha = 0.75f))
                    segment(shortEnd, bandEnd, VivaStyle.textPrimary.copy(alpha = 0.8f))
                    if (m.credit > 0) segment(bandEnd, size.width, VivaStyle.positive.copy(alpha = 0.75f))
                } else {
                    segment(shortEnd, size.width, VivaStyle.warning.copy(alpha = 0.75f))
                    segment(bandEnd, shortEnd, VivaStyle.textPrimary.copy(alpha = 0.8f))
                    if (m.credit > 0) segment(0f, bandEnd, VivaStyle.positive.copy(alpha = 0.75f))
                }
                sixMark?.let { drawPath(it, VivaStyle.textPrimary) }
                thirtyMark?.let { drawPath(it, VivaStyle.textSecondary, style = androidx.compose.ui.graphics.drawscope.Stroke(1.5.dp.toPx())) }
            }
        },
    )
}

/**
 * The Health tab's Viva Age card: the orb with the age, or the nights still needed, and Pace of Aging. Opens
 * the Viva Age screen.
 */
@Composable
fun VivaAgeCard(viewModel: AppViewModel, onOpen: () -> Unit) {
    val days by viewModel.vivaDays.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var state by remember { mutableStateOf<VivaAgeState>(VivaAgeState.Loading) }
    // No days yet means the app is still reading them, not that none were slept: wait rather than show it locked.
    val loaderDays = remember(days) { vivaLoaderKey(days) }
    LaunchedEffect(loaderDays) {
        state = if (loaderDays.isEmpty()) VivaAgeState.Loading else orFallback<VivaAgeState>(VivaAgeState.Loading) { loadVivaAgeState(viewModel, loaderDays, context) }
    }
    val ready = state as? VivaAgeState.Ready
    val mood = ready?.let { VivaAgeMood.of(it.result.age, it.result.realAge) } ?: VivaAgeMood.LOCKED
    val shape = RoundedCornerShape(VivaStyle.cardRadius)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(VivaStyle.card.copy(alpha = 0.55f), shape)
            .border(1.dp, mood.shell.copy(alpha = 0.55f), shape)
            .vivaPressable(onOpen)
            .padding(VivaStyle.cardPadding),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(Modifier.fillMaxWidth().height(240.dp), contentAlignment = Alignment.Center) {
            VivaAgeOrb(mood, Modifier.size(240.dp))
            when (val s = state) {
                is VivaAgeState.Ready -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(VivaAgeText.age(s.result.age), style = VivaFont.number(44), color = VivaStyle.textPrimary)
                    VivaLabel("Viva Age", color = VivaStyle.textPrimary)
                }
                is VivaAgeState.Locked -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("${s.nights.coerceAtMost(VivaAge.MIN_NIGHTS)}/${VivaAge.MIN_NIGHTS}", style = VivaFont.number(36), color = VivaStyle.textPrimary)
                    VivaLabel("Nights", color = VivaStyle.textPrimary)
                }
                VivaAgeState.Loading -> Unit
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            VivaCardTitle("Viva Age", Modifier.weight(1f))
            if (ready?.result?.calibrating == true) {
                Box(Modifier.background(VivaStyle.chip, RoundedCornerShape(3.dp)).padding(horizontal = 6.dp, vertical = 3.dp)) {
                    VivaLabel("Calibrating", color = VivaStyle.textPrimary)
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                when (val s = state) {
                    is VivaAgeState.Ready -> "${VivaAgeText.difference(s.result.age, s.result.realAge)} \u00b7 Pace of Aging %.1f\u00d7".format(Locale.getDefault(), s.result.pace)
                    is VivaAgeState.Locked -> "Unlocks after ${VivaAge.MIN_NIGHTS} nights of sleep in a month."
                    VivaAgeState.Loading -> " "
                },
                Modifier.weight(1f),
                style = VivaFont.caption, color = VivaStyle.textSecondary,
            )
            // Under the Calibrating chip: when the age next moves, the same count the page's header gives.
            ready?.let {
                Text(
                    nextUpdateText(daysToNextUpdate(it.result.asOf, com.noop.ui.logicalDayNow()), short = true),
                    Modifier.padding(start = 8.dp),
                    style = VivaFont.caption, color = VivaStyle.textTertiary,
                )
            }
        }
    }
}
