package com.noop.analytics

/**
 * Viva: finds activities the way the reference app logs them, from per-minute heart rate, motion, steps
 * and skin temperature, and names each one. A minute is active when heart rate is at least [MODERATE] of
 * the heart-rate reserve and the wrist is moving ([MOTION] dynamic acceleration), or at least [HIGH] of it
 * whatever the motion (lifting, a sauna). Minutes with skin at [SHOWER_C] or more are a shower or bath
 * and never count. Active minutes join across gaps up to [GAP_MIN]; a run of [MIN_MIN] minutes is an activity.
 *
 * On one wearer's 25 days it caught 21 of the reference app's 23 activities (the two misses were slow walks)
 * with 11 others, most of which the wearer confirmed as real activities it had missed and one a hot shower,
 * where the HR-only rule it replaces caught about 16 with about 1.5 unwanted a day.
 * shortcut: thresholds chosen on those 23 activities; revisit with a few weeks of logged activities.
 */
object VivaActivityDetector {
    const val MODERATE = 0.30
    const val MOTION = 0.12
    const val HIGH = 0.45
    const val GAP_MIN = 3
    const val MIN_MIN = 15
    const val SHOWER_C = 35.5

    /** Skin this warm with little motion and a raised heart rate reads as a sauna (one session rose about 3 C to this range). */
    const val SAUNA_SKIN_C = 33.0

    /** One minute's inputs; null where the strap sent nothing that minute. */
    data class Minute(
        val minute: Long, val bpm: Double, val motion: Double? = null,
        val steps: Double? = null, val stepClass: Int? = null, val skinC: Double? = null,
    )

    enum class Kind(val sport: String) { WALKING("Walking"), RUNNING("Running"), SAUNA("Sauna"), ACTIVITY("Activity") }

    data class Activity(val startSec: Long, val endSec: Long, val kind: Kind, val avgBpm: Int)

    private fun heat(m: Minute, x: Double) = (m.skinC ?: 0.0) >= SAUNA_SKIN_C && (m.motion ?: 0.0) < MOTION && x >= MODERATE - 0.05

    /** The activities in [minutes] (any order) for a wearer resting at [restingHr] with a maximum of [maxHr]. */
    fun detect(minutes: List<Minute>, restingHr: Double, maxHr: Double): List<Activity> {
        val reserve = (maxHr - restingHr).takeIf { it > 0 } ?: return emptyList()
        // Skin arrives in bursts; carry it three minutes so a sauna or shower is seen between readings.
        var lastSkin: Pair<Long, Double>? = null
        val sorted = minutes.sortedBy { it.minute }.map { m ->
            m.skinC?.let { lastSkin = m.minute to it }
            if (m.skinC == null) lastSkin?.takeIf { m.minute - it.first <= 3 }?.let { m.copy(skinC = it.second) } ?: m else m
        }
        val active = sorted.filter { m ->
            val x = (m.bpm - restingHr) / reserve
            (m.skinC ?: 0.0) < SHOWER_C && ((x >= MODERATE && (m.motion ?: 0.0) >= MOTION) || x >= HIGH || heat(m, x))
        }
        val runs = mutableListOf<MutableList<Minute>>()
        for (m in active) {
            val run = runs.lastOrNull()
            if (run != null && m.minute - run.last().minute <= GAP_MIN + 1) run += m else runs += mutableListOf(m)
        }
        return runs.filter { it.last().minute - it.first().minute + 1 >= MIN_MIN }.map { run ->
            Activity(run.first().minute * 60, (run.last().minute + 1) * 60, kind(run, restingHr, reserve), run.map { it.bpm }.average().toInt())
        }
    }

    /** Running or walking from the strap's step class and cadence, a sauna from heat, else a general activity. */
    internal fun kind(run: List<Minute>, restingHr: Double, reserve: Double): Kind {
        if (run.count { heat(it, (it.bpm - restingHr) / reserve) } * 2 >= run.size) return Kind.SAUNA
        val stepped = run.filter { it.steps != null }
        if (stepped.isNotEmpty()) {
            if (stepped.count { it.stepClass == 2 || (it.steps ?: 0.0) >= 130.0 } * 2 >= stepped.size) return Kind.RUNNING
            if (stepped.count { (it.stepClass ?: 0) >= 1 || (it.steps ?: 0.0) >= 25.0 } * 10 >= stepped.size * 6) return Kind.WALKING
            return Kind.ACTIVITY
        }
        return if (run.mapNotNull { it.motion }.average() >= 0.2) Kind.WALKING else Kind.ACTIVITY
    }

    /**
     * Per-minute inputs from raw streams: heart-rate minute means, mean dynamic acceleration, the step
     * counter's rise (it wraps at 65,536) with the highest step class, and skin temperature in °C.
     */
    fun minutes(
        hr: List<com.noop.data.HrBucket>, gravity: List<com.noop.data.GravitySample>,
        steps: List<com.noop.data.StepSample>, skinC: List<Pair<Long, Double>>,
    ): List<Minute> {
        val motion = gravity.filter { it.dynAccel != null }.groupBy { it.ts / 60 }.mapValues { (_, g) -> g.mapNotNull { it.dynAccel }.average() }
        val stepRise = steps.groupBy { it.ts / 60 }.mapValues { (_, s) ->
            val sorted = s.sortedBy { it.ts }
            sorted.zipWithNext { a, b -> ((b.counter - a.counter) + 65_536) % 65_536 }.sum().toDouble() to sorted.mapNotNull { it.activityClass }.maxOrNull()
        }
        val skin = skinC.groupBy { it.first / 60 }.mapValues { (_, s) -> s.map { it.second }.average() }
        return hr.map { b ->
            val m = b.bucket / 60
            Minute(m, b.avgBpm, motion[m], stepRise[m]?.first, stepRise[m]?.second, skin[m])
        }
    }
}
