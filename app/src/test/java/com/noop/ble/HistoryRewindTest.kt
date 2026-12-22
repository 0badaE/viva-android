package com.noop.ble

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HistoryRewindTest {
    @Test
    fun parsesTheRingWordsOfARangeReply() {
        // A made-up GET_DATA_RANGE reply: write 1000, trim 990, wrap 3, ring 131072 pages, at the offsets a WHOOP 5/MG uses.
        val frame = ByteArray(78)
        fun put(at: Int, v: Long) { for (i in 0..3) frame[at + i] = (v ushr (8 * i)).toByte() }
        put(22, 1000); put(26, 990); put(30, 3); put(34, 131072); put(62, 1_700_000_000)
        val r = HistoryRewind.parse(frame)!!
        assertEquals(listOf(1000L, 990L, 3L, 131072L, 1_700_000_000L), listOf(r.write, r.trim, r.wrap, r.capacity, r.pointerTime))
        assertNull(HistoryRewind.parse(frame.copyOf(20)))
    }

    @Test
    fun pagesBeforeTheHeadComeFromTheLastRingPass() {
        val r = HistoryRewind.Range(write = 100, trim = 90, wrap = 5, capacity = 1000, pointerTime = 0)
        assertEquals(40L to 5L, HistoryRewind.pageWrap(60, r))
        assertEquals(900L to 4L, HistoryRewind.pageWrap(200, r))
        assertEquals(listOf(0x84, 0x03, 0, 0, 4, 0, 0, 0), HistoryRewind.position(900, 4).map { it.toInt() and 0xFF })
    }

    @Test
    fun findsThePageOfATimeEvenWithUntimedPages() = runBlocking {
        // 50,000 pages, one a minute ending at t = 3,000,000; every fifth page has no stored time.
        val now = 3_000_000L
        val timeAt: suspend (Long) -> Long = { behind -> if (behind % 5 == 0L) 0L else now - 60 * behind }
        for (target in listOf(now - 60L * 777, now - 60L * 20_000, now - 60L * 49_000)) {
            val behind = HistoryRewind.findDistance(timeAt, target, 50_000)!!
            assertTrue("found ${now - 60 * behind} for $target", now - 60 * behind <= target && target - (now - 60 * behind) <= 60L * 50)
        }
        assertNull(HistoryRewind.findDistance({ 0L }, now, 50_000))
    }
}
