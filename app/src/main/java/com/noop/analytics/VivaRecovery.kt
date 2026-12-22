package com.noop.analytics

import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Viva: Recovery as the reference app scores it, from tonight's HRV against the wearer's own recent HRV
 * and the hours slept against the night's sleep need:
 *
 *   recovery = 100 / (1 + e^-z), z = c + H + S, with
 *   H from a = ln(HRV / median of the last 7 nights), b = ln(HRV / median of the last 30 nights) and
 *   v = standard deviation of ln(HRV) over those 30 nights, and
 *   S from q = (min(asleep / need, 1) - 0.85) / 0.1, the night's sleep against its need in steps of 10 %.
 *
 * H is github.com/majcheradam/whoop-formulas (MIT), fitted on 660 cycles of one wearer and checked there
 * only on nights after the ones it was fitted on. Its sleep term was Sleep Performance and consistency;
 * on the reference app's own inputs over 35 nights of two accounts, Recovery follows hours slept against
 * the need instead (the article the app publishes names "sleep hours vs need"): little above 65 % of the
 * need, steeply below, while bed-time consistency and time awake in bed do not lower it. Fitted on one
 * account and scored on the other, this term read 3.2 and 4.3 points off where Sleep Performance read 4.3
 * and 6.1, with 3 nights of 35 off by 8 or more instead of 9.
 * shortcut: c and S are fitted on 35 nights of one wearer; refit when more paired nights exist.
 */
object VivaRecovery {
    /** Earlier nights with an HRV needed before a score; under it the caller keeps its own. */
    const val MIN_NIGHTS = 10

    /**
     * Recovery 0-100, or null with fewer than [MIN_NIGHTS] usable earlier nights or no sleep need. [pastHrv] is
     * the HRV of the nights before tonight, oldest first (the last 30 are used); [asleepMin] and [needMin] are
     * the night's minutes asleep and its sleep need, the two its Sleep Performance is scored from.
     */
    fun score(hrv: Double, pastHrv: List<Double>, asleepMin: Double, needMin: Double): Double? {
        val past = pastHrv.filter { it > 0.0 }.takeLast(30).map(::ln)
        if (hrv <= 0.0 || past.size < MIN_NIGHTS || needMin <= 0.0 || asleepMin < 0.0) return null
        val tonight = ln(hrv)
        val vs7 = tonight - median(past.takeLast(7))
        val vs30 = tonight - median(past)
        val mean = past.average()
        val variability = max(sqrt(past.sumOf { (it - mean) * (it - mean) } / (past.size - 1)), 1e-3)
        val slept = (min(asleepMin / needMin, 1.0) - 0.85) / 0.1
        val z = 0.8521 +
            2.959245 * vs7 + 5.13287 * vs7 * vs7 +
            3.871758 * vs30 * vs30 + 0.512569 * vs30 / variability -
            1.217057 * max(vs30 - vs7, 0.0) -       // the 7-night median sitting under the 30-night one
            0.62106 * ln(variability / 0.15) +
            0.0959 * slept + 0.5110 * min(slept + 2.0, 0.0)   // the extra slope starts under 65 % of need
        return 100.0 / (1.0 + exp(-z))
    }

    private fun median(values: List<Double>): Double {
        val s = values.sorted()
        return if (s.size % 2 == 1) s[s.size / 2] else (s[s.size / 2 - 1] + s[s.size / 2]) / 2.0
    }
}
