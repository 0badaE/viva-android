package com.noop.data

import android.content.Context
import com.noop.analytics.VivaAge

/**
 * One of today's numbers the demo app lets you choose, in the unit it is shown in. A [habit] is one of the nine
 * averages the Viva Age page lists. Each number stands alone: choosing one moves no other.
 */
enum class DemoValue(
    val label: String, val unit: String, val min: Double, val max: Double, val step: Double, val habit: VivaAge.Metric? = null,
) {
    RECOVERY("Recovery", "%", 1.0, 100.0, 1.0),
    SLEEP("Sleep performance", "%", 1.0, 100.0, 1.0),
    STRAIN("Day strain", "", 0.0, 21.0, 0.1),
    STRESS("Stress", "", 0.0, 3.0, 0.1),
    ASLEEP("Time asleep", "", 60.0, 720.0, 5.0),
    NEED("Sleep needed", "", 300.0, 720.0, 5.0),
    EFFICIENCY("Sleep efficiency", "%", 50.0, 100.0, 1.0),
    CONSISTENCY("Sleep consistency", "%", 0.0, 100.0, 1.0),
    HRV("Heart rate variability", "ms", 10.0, 200.0, 1.0),
    RESTING_HR("Resting heart rate", "bpm", 30.0, 100.0, 1.0),
    RESPIRATORY_RATE("Respiratory rate", "rpm", 8.0, 25.0, 0.1),
    BLOOD_OXYGEN("Blood oxygen", "%", 85.0, 100.0, 0.1),
    SKIN_TEMP("Skin temperature", "°C", -3.0, 3.0, 0.1),
    STEPS("Steps", "", 0.0, 30_000.0, 100.0),
    CALORIES("Calories", "kcal", 0.0, 6_000.0, 50.0),
    BATTERY("Strap battery", "%", 0.0, 100.0, 1.0),
    VIVA_AGE("Viva Age", "", 18.0, 90.0, 0.1),
    PACE("Pace of Aging", "\u00d7", -1.0, 3.0, 0.1),
    HABIT_CONSISTENCY("Sleep consistency", "%", 0.0, 100.0, 1.0, VivaAge.Metric.SLEEP_CONSISTENCY),
    HABIT_SLEEP("Hours of sleep", "h", 3.0, 12.0, 1.0 / 12, VivaAge.Metric.SLEEP_HOURS),
    HABIT_ZONES_1_3("HR zones 1-3 (weekly)", "h", 0.0, 10.0, 1.0 / 12, VivaAge.Metric.ZONES_1_3),
    HABIT_ZONES_4_5("HR zones 4-5 (weekly)", "h", 0.0, 5.0, 1.0 / 12, VivaAge.Metric.ZONES_4_5),
    HABIT_STRENGTH("Strength time (weekly)", "h", 0.0, 10.0, 1.0 / 12, VivaAge.Metric.STRENGTH),
    HABIT_STEPS("Steps", "", 0.0, 30_000.0, 100.0, VivaAge.Metric.STEPS),
    VO2_MAX("VO\u2082 max", "", 15.0, 70.0, 1.0, VivaAge.Metric.VO2_MAX),
    HABIT_RESTING_HR("Resting heart rate", "bpm", 30.0, 100.0, 1.0, VivaAge.Metric.RESTING_HR),
    LEAN_MASS("Lean body mass", "%", 50.0, 95.0, 0.1, VivaAge.Metric.LEAN_MASS),
}

/** The numbers chosen on the demo app's Demo Numbers page. One nobody chose is absent, so [DemoSeeder]'s own stands. */
object DemoValues {
    private fun prefs(context: Context) = context.getSharedPreferences("demo_values", Context.MODE_PRIVATE)

    fun chosen(context: Context): Map<DemoValue, Double> {
        val all = prefs(context).all
        return DemoValue.entries.mapNotNull { v -> (all[v.name] as? Float)?.let { v to it.toDouble() } }.toMap()
    }

    fun choose(context: Context, value: DemoValue, number: Double) =
        prefs(context).edit().putFloat(value.name, number.toFloat()).apply()

    fun reset(context: Context) = prefs(context).edit().clear().apply()

    fun battery(context: Context): Double = chosen(context)[DemoValue.BATTERY] ?: DemoSeeder.BATTERY_PCT
}
