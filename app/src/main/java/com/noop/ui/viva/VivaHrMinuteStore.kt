package com.noop.ui.viva

import com.noop.data.HrBucket
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Minute heart rate over the last weeks, kept between launches, so average heart rate does not rebuild every
 * minute of a month each time Home opens. A window is read in blocks of six hours on fixed boundaries (minutes
 * never straddle two, so the blocks' minutes laid end to end are the window's); each block's minutes are kept with
 * a fingerprint of the rows they were built from, and a block whose rows still give that fingerprint is taken as
 * kept. Any other block is rebuilt. The fingerprint is read before the minutes, so a row that lands in between
 * makes the next read rebuild rather than trust a stale block. Blocks older than [HORIZON_SECONDS] are always
 * read fresh and never kept.
 */
internal class VivaHrMinuteStore(private val file: File?) {
    private class Entry(val from: Long, val to: Long, val fingerprint: String, val buckets: List<HrBucket>)

    private val mutex = Mutex()
    private var entries: HashMap<String, Entry>? = null

    /**
     * The minutes of [from]..[to] for [source], block by block: from the kept copy where [fingerprint] still matches,
     * else from [build]. The same list [build] would give for the whole window.
     */
    suspend fun minutes(
        source: String, from: Long, to: Long,
        fingerprint: suspend (Long, Long) -> String,
        build: suspend (Long, Long) -> List<HrBucket>,
    ): List<HrBucket> = mutex.withLock {
        val kept = entries ?: load().also { entries = it }
        val horizon = to - HORIZON_SECONDS
        val out = ArrayList<HrBucket>()
        var changed = false
        val all = blocks(from, to)
        // Blocks older than the horizon are read as they always were, in one read.
        val old = all.takeWhile { it.second < horizon }
        if (old.isNotEmpty()) out += build(old.first().first, old.last().second)
        for ((a, b) in all.drop(old.size)) {
            val key = "$source|$a|$b"
            val print = fingerprint(a, b)
            val hit = kept[key]?.takeIf { it.fingerprint == print }
            if (hit != null) {
                out += hit.buckets
            } else {
                val fresh = build(a, b)
                kept[key] = Entry(a, b, print, fresh)
                changed = true
                out += fresh
            }
        }
        if (changed) {
            kept.values.removeAll { it.to < horizon }
            save(kept)
        }
        out
    }

    private fun load(): HashMap<String, Entry> {
        val map = HashMap<String, Entry>()
        val f = file ?: return map
        if (!f.exists()) return map
        runCatching {
            DataInputStream(BufferedInputStream(f.inputStream())).use { input ->
                if (input.readInt() != VERSION) return map
                repeat(input.readInt()) {
                    val key = input.readUTF()
                    val a = input.readLong()
                    val b = input.readLong()
                    val print = input.readUTF()
                    val n = input.readInt()
                    val buckets = ArrayList<HrBucket>(n)
                    repeat(n) { buckets += HrBucket(input.readLong(), input.readDouble(), input.readDouble(), input.readDouble()) }
                    map[key] = Entry(a, b, print, buckets)
                }
            }
        }.onFailure { map.clear() }   // an unreadable copy is no copy: every block is rebuilt
        return map
    }

    private fun save(map: Map<String, Entry>) {
        val f = file ?: return
        runCatching {
            val tmp = File(f.parentFile, f.name + ".tmp")
            DataOutputStream(BufferedOutputStream(tmp.outputStream())).use { output ->
                output.writeInt(VERSION)
                output.writeInt(map.size)
                for ((key, e) in map) {
                    output.writeUTF(key)
                    output.writeLong(e.from)
                    output.writeLong(e.to)
                    output.writeUTF(e.fingerprint)
                    output.writeInt(e.buckets.size)
                    for (b in e.buckets) {
                        output.writeLong(b.bucket)
                        output.writeDouble(b.avgBpm)
                        output.writeDouble(b.minBpm)
                        output.writeDouble(b.maxBpm)
                    }
                }
            }
            if (!tmp.renameTo(f)) {
                f.delete()
                tmp.renameTo(f)
            }
        }
    }

    companion object {
        /** Six hours: whole minutes, so no minute straddles two blocks. */
        const val BLOCK_SECONDS = 21_600L

        /** Blocks ending more than this before the window's end are read fresh and not kept. */
        const val HORIZON_SECONDS = 64L * 86_400L
        private const val VERSION = 1

        /** [from]..[to] (both inclusive) cut at every multiple of [BLOCK_SECONDS], as inclusive pairs. */
        fun blocks(from: Long, to: Long): List<Pair<Long, Long>> {
            val out = ArrayList<Pair<Long, Long>>()
            var start = from
            while (start <= to) {
                val end = minOf((Math.floorDiv(start, BLOCK_SECONDS) + 1) * BLOCK_SECONDS - 1, to)
                out += start to end
                start = end + 1
            }
            return out
        }

        @Volatile private var shared: VivaHrMinuteStore? = null

        /** The one store for the app, kept in its cache folder (the system may clear it; it is then rebuilt). */
        fun shared(context: android.content.Context): VivaHrMinuteStore =
            shared ?: synchronized(this) {
                shared ?: VivaHrMinuteStore(File(context.applicationContext.cacheDir, "viva_hr_minutes.bin")).also { shared = it }
            }
    }
}
