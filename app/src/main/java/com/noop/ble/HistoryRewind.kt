package com.noop.ble

/**
 * Viva: re-reading history the strap already handed to another app (WHOOP 5.0 / MG). The strap keeps
 * synced pages on flash until its ring overwrites them (about 3 weeks at an ordinary write rate). An older
 * HISTORICAL_DATA_RESULT sent during a transfer moves the strap's trim back to that page and it serves
 * from there; a normal sync then runs to the head, which leaves trim where a normal sync leaves it.
 * Facts (frame offsets, page + wrap payload, ring times) from github.com/LeonardSEO/wearable5.0 (MIT),
 * FINDINGS §17 and re/probe_read_pointer.py; nothing is erased and FORCE_TRIM is never sent.
 */
object HistoryRewind {
    /** One GET_DATA_RANGE SUCCESS reply: ring positions are pages, [wrap] counts passes round the ring. */
    data class Range(val write: Long, val trim: Long, val wrap: Long, val capacity: Long, val pointerTime: Long)

    private fun u32(f: ByteArray, at: Int): Long =
        (0..3).fold(0L) { acc, i -> acc or ((f[at + i].toLong() and 0xFF) shl (8 * i)) }

    /** The reply's ring words, or null for a short frame (the PENDING ack carries none). */
    fun parse(frame: ByteArray): Range? {
        if (frame.size < 66) return null
        val r = Range(u32(frame, 22), u32(frame, 26), u32(frame, 30), u32(frame, 34), u32(frame, 62))
        return r.takeIf { it.capacity > 0 && it.write < it.capacity && it.trim < it.capacity }
    }

    /** Page and wrap [behind] pages before the write head; pages above the head are one ring pass older. */
    fun pageWrap(behind: Long, r: Range): Pair<Long, Long> {
        val page = r.write - behind
        return if (page >= 0) page to r.wrap else (page + r.capacity) to (r.wrap - 1)
    }

    /** SET_READ_POINTER / HISTORICAL_DATA_RESULT position: page u32 + wrap u32, little-endian. */
    fun position(page: Long, wrap: Long): ByteArray =
        ByteArray(8) { i -> ((if (i < 4) page else wrap) ushr (8 * (i % 4))).toByte() }

    /**
     * How many pages behind the write head the first page at or before [whenTs] sits, found by binary
     * search over [timeAt] (the stored time of the page that far back; 0 or all-ones where a page has
     * none). Stored times grow towards the head. Null when no nearby page has a time.
     */
    suspend fun findDistance(timeAt: suspend (Long) -> Long, whenTs: Long, capacity: Long): Long? {
        suspend fun valid(behind: Long): Pair<Long, Long>? {
            for (off in 0L..2048L step 32L) for (c in setOf(behind + off, behind - off)) {
                if (c < 1 || c >= capacity) continue
                val t = timeAt(c)
                if (t != 0L && t != 0xFFFFFFFFL) return c to t
            }
            return null
        }
        var lo = 1L
        var hi = capacity - 200
        while (hi - lo > 8) {
            val (at, t) = valid((lo + hi) / 2) ?: return null
            val (nextLo, nextHi) = if (t > whenTs) maxOf(lo, at) to hi else lo to minOf(hi, at)
            if (nextLo == lo && nextHi == hi) break   // the nearest timed page fell outside: as close as it gets
            lo = nextLo
            hi = nextHi
        }
        return valid(hi)?.first
    }
}
