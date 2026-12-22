package com.noop.ui.viva

import com.noop.data.HrBucket
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.SortedMap
import java.util.TreeMap
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Test

class VivaAverageHrTest {
    /** The per-day average as the dashboard first computed it: group by day, then filter each day's span. The reference. */
    private fun reference(buckets: List<HrBucket>, onsets: SortedMap<String, Long>, zone: ZoneId, now: Long): Map<String, Double> {
        fun dayOf(ts: Long) = Instant.ofEpochSecond(ts).atZone(zone).toLocalDate().toString()
        val calendar = buckets.groupBy { dayOf(it.bucket) }.mapValues { (_, b) -> b.sumOf { it.avgBpm } / b.size }
        return calendar.keys.associateWith { day ->
            val start = onsets[day]
            val end = onsets.tailMap(day).entries.firstOrNull { it.key > day }?.value ?: now
            val inside = if (start == null) emptyList() else buckets.filter { it.bucket >= start && it.bucket < end }
            if (inside.isEmpty()) calendar.getValue(day) else inside.sumOf { it.avgBpm } / inside.size
        }
    }

    @Test
    fun theFastAverageMatchesTheReferenceToTheLastBit() {
        // Across a daylight-saving change, with gaps, days without an onset, an onset past its day's buckets
        // and an open day ending at now.
        val zone = ZoneId.of("America/New_York")
        for (seed in 1..40) {
            val random = Random(seed)
            val first = LocalDate.of(2026, 10, 20).atStartOfDay(zone).toEpochSecond()
            val buckets = ArrayList<HrBucket>()
            var t = first + random.nextLong(0, 3_600) / 60 * 60
            val end = first + 30L * 86_400
            while (t < end) {
                // Runs of minutes with gaps between them, as a strap off the wrist leaves.
                if (random.nextInt(100) < 92) buckets += HrBucket(t, 45.0 + random.nextDouble() * 120.0, 40.0, 190.0)
                t += if (random.nextInt(1_000) < 3) random.nextLong(1, 600) * 60 else 60
            }
            val onsets = TreeMap<String, Long>()
            var day = LocalDate.of(2026, 10, 19)
            while (day.isBefore(LocalDate.of(2026, 11, 21))) {
                if (random.nextInt(10) < 8) {
                    // Some onsets fall on the evening before, some deep in the day, one in a while after the day's data.
                    onsets[day.toString()] = day.atStartOfDay(zone).toEpochSecond() + random.nextLong(-5 * 3_600, 30 * 3_600)
                }
                day = day.plusDays(1)
            }
            val now = end - random.nextLong(0, 7_200)
            assertEquals("seed $seed", reference(buckets, onsets, zone, now), VivaDashboard.averageHrByDay(buckets, onsets, zone, now))
        }
    }

    @Test
    fun noBucketsMeanNoDays() {
        assertEquals(emptyMap<String, Double>(), VivaDashboard.averageHrByDay(emptyList(), TreeMap(), ZoneId.of("UTC"), 0L))
    }
}
