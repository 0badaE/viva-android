package com.noop.ui.viva

import android.graphics.BlendMode
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.Shader
import android.os.Build
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.clearAndSetSemantics
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import android.graphics.Canvas as NativeCanvas
import android.graphics.Paint as NativePaint
import android.graphics.Path as NativePath

/** The orb redraws at 30 frames a second. */
private const val FRAME_S = 1f / 30f

/**
 * Where the age sits against the real one, which colours the orb: green younger, cyan on track, yellow up to two
 * years older, purple beyond. Locked is the same orb drained of colour, slower and without arcs.
 */
enum class VivaAgeMood(val shell: Color, val glow: Color) {
    YOUNGER(VivaStyle.orbYoungerMesh, VivaStyle.orbYoungerGlow),
    ON_TRACK(VivaStyle.orbOnTrackMesh, VivaStyle.orbOnTrackGlow),
    OLDER(VivaStyle.orbOlderMesh, VivaStyle.orbOlderGlow),
    MUCH_OLDER(VivaStyle.orbMuchOlderMesh, VivaStyle.orbMuchOlderGlow),
    LOCKED(VivaStyle.orbLocked, VivaStyle.orbLocked),
    ;

    companion object {
        /** Half a year either side of the real age still reads as on track; two years past it is much older. */
        fun of(age: Double, realAge: Double): VivaAgeMood = when {
            age <= realAge - 0.5 -> YOUNGER
            age >= realAge + 2.0 -> MUCH_OLDER
            age >= realAge + 0.5 -> OLDER
            else -> ON_TRACK
        }
    }
}

/**
 * The Viva Age orb: a sphere wrapped in sheets of dotted mesh, each a band wound round it at its own tilt that
 * folds and churns. A dot shines by how side-on its patch of sphere is seen, so the faces are faint and the
 * edge, where many layers of mesh are seen edge-on, piles up into a bright lacy ring; at the left and right the
 * sheets billow out past the edge. Brighter stretches sit at half past 1, 4, 7 and 10 o'clock, a cyan glow and
 * a deep navy field lie behind, sparks drift round it and electric arcs crackle over it. [bloom] (0..1, read
 * only while drawing) grows it from a spark. Decorative; the age carries the value. Held still under reduced
 * motion or battery saver, as every looping animation in the app is.
 */
@Composable
fun VivaAgeOrb(
    mood: VivaAgeMood,
    modifier: Modifier = Modifier,
    bloom: () -> Float = { 1f },
    /** Mesh and glow colours that override [mood]'s while it returns any (read only while drawing). */
    tint: (() -> Pair<Color, Color>?)? = null,
) {
    val still = com.noop.ui.rememberPoseStill()
    val clock = remember { mutableFloatStateOf(0f) }
    if (!still) {
        LaunchedEffect(Unit) {
            val origin = withFrameNanos { it }
            // 30 frames a second, the reference's own rate: half the drawing of the display's 60, and as smooth.
            while (true) withFrameNanos { now ->
                val seconds = (now - origin) / 1_000_000_000f
                if (seconds - clock.floatValue >= FRAME_S) clock.floatValue = seconds
            }
        }
    }
    val field = remember { VivaOrbField() }
    Spacer(
        modifier
            .clearAndSetSemantics {}
            .drawWithCache {
                field.prepare(mood, density, size.width, size.height)
                onDrawBehind {
                    val (shell, glow) = tint?.invoke() ?: (mood.shell to mood.glow)
                    field.tint(shell, glow)
                    field.draw(this, clock.floatValue, bloom().coerceIn(0f, 1f))
                }
            },
    )
}

/** The sphere's sheets, draw buffers and paints, built once; [draw] only refills the buffers. */
private class VivaOrbField {
    // Each point of each sheet: where along its band (cos and sin of the angle), how far across it, which sheet.
    private val alongCos = FloatArray(POINTS)
    private val alongSin = FloatArray(POINTS)
    private val along = FloatArray(POINTS)
    private val across = FloatArray(POINTS)
    private val sheetOf = IntArray(POINTS)
    // Each sheet's frame: the band runs round e1/e2 and spreads across along n.
    private val e1 = Array(SHEETS) { FloatArray(3) }
    private val e2 = Array(SHEETS) { FloatArray(3) }
    private val n = Array(SHEETS) { FloatArray(3) }
    private val foldCount = FloatArray(SHEETS) { 2f + floor(hash(it * 7 + 1) * 3f) }
    private val foldSpeed = FloatArray(SHEETS) { (0.35f + 0.45f * hash(it * 7 + 2)) * if (it % 2 == 0) 1f else -1f }

    private val buckets = Array(LEVELS) { FloatArray(POINTS * 2) }
    private val counts = IntArray(LEVELS)
    private val paints = Array(LEVELS) { additive().apply { style = NativePaint.Style.STROKE; strokeCap = NativePaint.Cap.ROUND } }

    private val sparkR = FloatArray(SPARKS) { 1.2f + 0.9f * hash(it * 3 + 201) }
    private val sparkA = FloatArray(SPARKS) { hash(it * 3 + 202) * TAU }
    private val sparkSeed = FloatArray(SPARKS) { hash(it * 3 + 203) }
    private val dimPoints = FloatArray(SPARKS * 2)
    private val brightPoints = FloatArray(SPARKS * 2)
    private val sparkPaint = additive().apply { style = NativePaint.Style.STROKE; strokeCap = NativePaint.Cap.ROUND }

    private val fieldPaint = NativePaint(NativePaint.ANTI_ALIAS_FLAG)
    private val glowPaint = additive()
    private val corePaint = additive()
    private val arcPaint = additive().apply {
        style = NativePaint.Style.STROKE; strokeCap = NativePaint.Cap.ROUND; strokeJoin = NativePaint.Join.ROUND
    }
    private val arcs = Array(ARC_SLOTS) { NativePath() }
    private val arcCycle = IntArray(ARC_SLOTS) { Int.MIN_VALUE }
    private val arcOn = BooleanArray(ARC_SLOTS)
    private val greyLayer = NativePaint().apply { colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) }) }

    private var locked = false
    private var dp = 1f
    private var width = 1f
    private var height = 1f
    private var cx = 0f
    private var cy = 0f
    private var radius = 1f

    init {
        // Sheets wound round the sphere at spread-out tilts, so together they cover it as a loose wrap.
        for (j in 0 until SHEETS) {
            val tilt = (j / SHEETS.toFloat()) * PI.toFloat() + (hash(j * 7 + 3) - 0.5f) * 0.4f
            val twist = (hash(j * 7 + 4) - 0.5f) * 1.6f
            // Band normal: tipped from the vertical by the tilt, turned about it by the twist.
            val nx = sin(tilt) * cos(twist)
            val ny = cos(tilt)
            val nz = sin(tilt) * sin(twist)
            n[j][0] = nx; n[j][1] = ny; n[j][2] = nz
            // e1: any direction square to n; e2 = n x e1.
            var ax = -ny; var ay = nx; var az = 0f
            var len = sqrt(ax * ax + ay * ay + az * az)
            if (len < 1e-3f) { ax = 0f; ay = -nz; az = ny; len = sqrt(ay * ay + az * az) }
            e1[j][0] = ax / len; e1[j][1] = ay / len; e1[j][2] = az / len
            e2[j][0] = ny * e1[j][2] - nz * e1[j][1]
            e2[j][1] = nz * e1[j][0] - nx * e1[j][2]
            e2[j][2] = nx * e1[j][1] - ny * e1[j][0]
        }
        var p = 0
        for (j in 0 until SHEETS) for (a in 0 until ALONG) for (c in 0 until ACROSS) {
            val angle = (a + hash(p * 3 + 9) * 0.6f) / ALONG * TAU
            along[p] = angle
            alongCos[p] = cos(angle)
            alongSin[p] = sin(angle)
            across[p] = (c / (ACROSS - 1f) - 0.5f) * 2f
            sheetOf[p] = j
            p++
        }
    }

    fun prepare(mood: VivaAgeMood, density: Float, width: Float, height: Float) {
        locked = mood == VivaAgeMood.LOCKED
        dp = density
        this.width = width
        this.height = height
        cx = width / 2f
        cy = height / 2f
        radius = min(width, height) * 0.33f
        val hot = VivaStyle.orbHot.toArgb()
        for (k in 0 until LEVELS) {
            if (k >= LEVELS - 2) paints[k].color = hot
            paints[k].strokeWidth = LEVEL_SIZE[k] * dp
        }
        // The field fades out within about one and a half radii, so it ends inside the card.
        fieldPaint.shader = RadialGradient(
            cx, cy, radius * 1.55f,
            intArrayOf(argb(VivaStyle.orbField, 0.95f), argb(VivaStyle.orbField, 0.7f), argb(VivaStyle.orbFieldDeep, 0f)),
            floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP,
        )
        sparkPaint.color = VivaStyle.orbSpark.toArgb()
        arcPaint.color = VivaStyle.orbArc.toArgb()
        tinted = null
    }

    private var tinted: Pair<Color, Color>? = null

    /** Colours the mesh and the glow; rebuilt only when they change, so a still orb pays nothing each frame. */
    fun tint(shell: Color, glow: Color) {
        if (tinted == shell to glow) return
        tinted = shell to glow
        val mesh = shell.toArgb()
        for (k in 0 until LEVELS - 2) paints[k].color = mesh
        corePaint.shader = RadialGradient(
            cx, cy, radius * 0.9f,
            intArrayOf(argb(glow, 0.10f), argb(glow, 0.04f), 0),
            floatArrayOf(0f, 0.6f, 1f), Shader.TileMode.CLAMP,
        )
        // The glow round the rim as one ring-shaped gradient: a blur would be redrawn every frame.
        glowPaint.shader = RadialGradient(
            cx, cy, radius * 1.45f,
            intArrayOf(0, 0, argb(glow, 0.22f), argb(shell, 0.32f), argb(glow, 0.18f), 0),
            floatArrayOf(0f, 0.52f, 0.64f, 0.69f, 0.76f, 1f), Shader.TileMode.CLAMP,
        )
    }

    fun draw(scope: DrawScope, t: Float, bloom: Float) = with(scope) {
        if (bloom <= 0f) return@with
        val grow = 1f - (1f - bloom) * (1f - bloom) * (1f - bloom)          // ease-out cubic
        val pace = if (locked) 0.4f else 1f
        val tt = t * pace
        val breath = 1f + 0.02f * sin(t * TAU / 5.5f * pace)             // one slow breath every 5.5 seconds
        val r = radius * (0.2f + 0.8f * grow) * breath
        mesh(tt, r)
        drawIntoCanvas { canvas ->
            val native = canvas.nativeCanvas
            val layer = if (locked) native.saveLayer(0f, 0f, width, height, greyLayer) else -1
            fieldPaint.alpha = (255 * bloom).toInt()
            native.drawRect(-width, -height, width * 2f, height * 2f, fieldPaint)
            corePaint.alpha = (255 * bloom).toInt()
            native.drawCircle(cx, cy, r * 0.9f, corePaint)
            glowPaint.alpha = (255 * bloom).toInt()
            native.save()
            native.scale(r / radius, r / radius, cx, cy)
            native.drawCircle(cx, cy, radius * 1.45f, glowPaint)
            native.restore()
            for (k in 0 until LEVELS) {
                if (counts[k] == 0) continue
                paints[k].alpha = (255 * LEVEL_ALPHA[k] * bloom).toInt().coerceIn(0, 255)
                native.drawPoints(buckets[k], 0, counts[k] * 2, paints[k])
            }
            sparks(native, tt, r, bloom)
            if (!locked && bloom > 0.85f) arcsLayer(native, t, r, (bloom - 0.85f) / 0.15f)
            if (layer >= 0) native.restoreToCount(layer)
        }
    }

    /**
     * Places every point: on its band, pinched where the band folds over, turned with the sphere, pushed out by
     * a slow churn and, at the left and right edges, billowed out past the edge; then sorts it into a brightness
     * level by how side-on its patch of sphere faces the viewer.
     */
    private fun mesh(t: Float, r: Float) {
        for (k in 0 until LEVELS) counts[k] = 0
        val spin = t * 0.1f
        val cs = cos(spin)
        val ss = sin(spin)
        val tilt = 0.22f
        val ct = cos(tilt)
        val st = sin(tilt)
        for (p in 0 until POINTS) {
            val j = sheetOf[p]
            val a = along[p]
            // Folds: the band's width swells and pinches along it, and the pinches travel.
            val fold = cos(a * foldCount[j] + t * foldSpeed[j] + j * 1.9f)
            val v = across[p] * BAND_HALF_WIDTH * (0.25f + 0.75f * abs(fold))
            // v stays under a quarter radian, where these are within a thousandth of cos and sin.
            val cv = 1f - v * v * 0.5f
            val sv = v
            val ca = alongCos[p]
            val sa = alongSin[p]
            var x = cv * (ca * e1[j][0] + sa * e2[j][0]) + sv * n[j][0]
            var y = cv * (ca * e1[j][1] + sa * e2[j][1]) + sv * n[j][1]
            var z = cv * (ca * e1[j][2] + sa * e2[j][2]) + sv * n[j][2]
            // Turn about the vertical, then tip toward the viewer.
            val x1 = x * cs + z * ss
            val z1 = -x * ss + z * cs
            x = x1
            z = z1
            val y2 = y * ct - z * st
            val z2 = y * st + z * ct
            y = y2
            z = z2
            // Churn: smooth swells over the surface that drift, so the shell is never a clean ball.
            val churn = 0.05f * sin(3f * x + 2f * y + t * 0.7f + j) + 0.035f * sin(5f * y - 4f * z - t * 0.9f)
            // Billow: at the left and right edges the outer rows of a sheet lift off and stream out (only there,
            // so the rest of the sphere skips the sums).
            val side = x * x
            val billow = if (side < 0.3f) 0f else 0.42f * side * side * abs(across[p]) *
                (0.5f + 0.5f * sin(a * 3f + t * 1.1f + j * 1.7f)) * (0.6f + 0.4f * sin(a * 7f - t * 1.6f + j))
            val scale = 1f + churn + billow
            // Side-on-ness: 0 facing the viewer, 1 seen edge-on at the rim.
            val rim = 1f - abs(z)
            var light = rim * rim * rim
            // Brighter stretches at half past 1, 4, 7 and 10 o'clock: cos(4 phi) is -1 there.
            val q = x * y
            val r2 = x * x + y * y + 1e-4f
            val cos4 = 1f - 8f * q * q / (r2 * r2)
            light *= 0.62f - 0.38f * cos4
            val level = when {
                light < 0.06f -> 0
                light < 0.16f -> 1
                light < 0.32f -> 2
                light < 0.52f -> 3
                light < 0.72f -> 4
                else -> 5
            }
            val c = counts[level]
            buckets[level][c * 2] = cx + x * r * scale
            buckets[level][c * 2 + 1] = cy + y * r * scale
            counts[level] = c + 1
        }
    }

    /** Sparks drifting round the orb, each twinkling on its own beat. */
    private fun sparks(native: NativeCanvas, t: Float, r: Float, fade: Float) {
        var dim = 0
        var bright = 0
        for (i in 0 until SPARKS) {
            val a = sparkA[i] + t * 0.02f * (if (i % 2 == 0) 1f else -1f)
            val reach = sparkR[i] + 0.04f * sin(t * 0.4f + sparkSeed[i] * 6f)
            val x = cx + r * reach * cos(a)
            val y = cy + r * reach * sin(a)
            if (sin(t * 1.4f + sparkSeed[i] * 20f) > 0.4f) {
                brightPoints[bright * 2] = x; brightPoints[bright * 2 + 1] = y; bright++
            } else {
                dimPoints[dim * 2] = x; dimPoints[dim * 2 + 1] = y; dim++
            }
        }
        sparkPaint.strokeWidth = 1.8f * dp
        sparkPaint.alpha = (255 * 0.35f * fade).toInt()
        if (dim > 0) native.drawPoints(dimPoints, 0, dim * 2, sparkPaint)
        sparkPaint.strokeWidth = 2.6f * dp
        sparkPaint.alpha = (255 * 0.9f * fade).toInt()
        if (bright > 0) native.drawPoints(brightPoints, 0, bright * 2, sparkPaint)
    }

    /** Arcs: a few slots, each striking briefly once per its own period, so strikes never fall into a rhythm. */
    private fun arcsLayer(native: NativeCanvas, t: Float, r: Float, strength: Float) {
        for (k in 0 until ARC_SLOTS) {
            val period = ARC_PERIODS[k]
            val cycle = floor(t / period).toInt()
            if (cycle != arcCycle[k]) {
                arcCycle[k] = cycle
                arcOn[k] = hash(cycle * 31 + k * 977) < 0.6f
                if (arcOn[k]) buildArc(arcs[k], cycle * 131 + k * 7919, r)
            }
            val age = t - cycle * period
            if (!arcOn[k] || age > ARC_LIFE) continue
            val flicker = 0.75f + 0.25f * hash((t * 60f).toInt() + k * 13)
            val a = (1f - age / ARC_LIFE) * flicker * strength
            arcStroke(native, arcs[k], 7f, 0.16f * a)
            arcStroke(native, arcs[k], 3.2f, 0.38f * a)
            arcStroke(native, arcs[k], 1.2f, 0.95f * a)
        }
    }

    private fun arcStroke(native: NativeCanvas, path: NativePath, widthDp: Float, alpha: Float) {
        arcPaint.strokeWidth = widthDp * dp
        arcPaint.alpha = (255f * alpha).toInt().coerceIn(0, 255)
        native.drawPath(path, arcPaint)
    }

    /** A jagged run along the rim, and sometimes a fork reaching out from it. */
    private fun buildArc(path: NativePath, seed: Int, r: Float) {
        path.rewind()
        val start = hash(seed) * TAU
        val sweep = (0.45f + 0.8f * hash(seed + 1)) * if (hash(seed + 2) < 0.5f) -1f else 1f
        val steps = 14
        var forkX = cx
        var forkY = cy
        var forkAngle = start
        for (i in 0..steps) {
            val angle = start + sweep * i / steps
            val reach = r * (1.02f + (hash(seed + 10 + i) - 0.5f) * 0.12f)
            val x = cx + reach * cos(angle)
            val y = cy + reach * sin(angle)
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            if (i == steps / 2) { forkX = x; forkY = y; forkAngle = angle }
        }
        if (hash(seed + 40) < 0.55f) {
            path.moveTo(forkX, forkY)
            var angle = forkAngle
            for (j in 1..5) {
                angle += (hash(seed + 50 + j) - 0.5f) * 0.35f
                val reach = r * (1.03f + 0.07f * j)
                path.lineTo(cx + reach * cos(angle), cy + reach * sin(angle))
            }
        }
    }

    private fun additive() = NativePaint(NativePaint.ANTI_ALIAS_FLAG).apply {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) blendMode = BlendMode.PLUS
        else xfermode = PorterDuffXfermode(PorterDuff.Mode.ADD)
    }

    companion object {
        const val TAU = (2 * PI).toFloat()
        const val SHEETS = 6
        const val ALONG = 110
        const val ACROSS = 7
        const val POINTS = SHEETS * ALONG * ACROSS
        /** Half a band's width, in radians of the sphere, before folds pinch it. */
        const val BAND_HALF_WIDTH = 0.22f
        const val LEVELS = 6
        val LEVEL_ALPHA = floatArrayOf(0.05f, 0.11f, 0.22f, 0.4f, 0.65f, 0.95f)
        val LEVEL_SIZE = floatArrayOf(1.0f, 1.1f, 1.2f, 1.35f, 1.5f, 1.7f)
        const val SPARKS = 90
        const val ARC_SLOTS = 3
        const val ARC_LIFE = 0.22f
        val ARC_PERIODS = floatArrayOf(0.83f, 1.21f, 1.67f)

        fun argb(color: Color, alpha: Float): Int = color.copy(alpha = alpha).toArgb()

        /** A repeatable 0..1 value for an integer, so the orb looks the same every time it opens. */
        fun hash(n: Int): Float {
            var x = n * 374761393 + 668265263
            x = (x xor (x ushr 13)) * 1274126177
            return ((x xor (x ushr 16)) and 0x7fffffff) / 2147483647f
        }
    }
}
