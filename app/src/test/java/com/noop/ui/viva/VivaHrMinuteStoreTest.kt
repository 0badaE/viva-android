package com.noop.ui.viva

import com.noop.data.HrBucket
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VivaHrMinuteStoreTest {
    private val block = VivaHrMinuteStore.BLOCK_SECONDS

    /** A window's minutes as the database would build them for any range: one per minute, values from the minute. */
    private fun minutesOf(a: Long, b: Long): List<HrBucket> =
        (Math.floorDiv(a + 59, 60L) * 60..b step 60).map { HrBucket(it, 50.0 + (it / 60) % 97 + 0.25, 40.0, 180.0) }

    private class Calls { var builds = 0; val built = ArrayList<Pair<Long, Long>>() }

    private fun store(file: File? = null) = VivaHrMinuteStore(file)

    private suspend fun VivaHrMinuteStore.read(from: Long, to: Long, calls: Calls, print: (Long, Long) -> String = { a, b -> "v1:$a:$b" }) =
        minutes("strap", from, to, fingerprint = { a, b -> print(a, b) }, build = { a, b -> calls.builds++; calls.built += a to b; minutesOf(a, b) })

    @Test
    fun blocksTileTheWindowOnWholeMinutes() {
        val from = 1_797_300_000L / 60 * 60      // a minute, not a block boundary
        val to = from + 3 * 86_400 + 1_234
        val blocks = VivaHrMinuteStore.blocks(from, to)
        assertEquals(from, blocks.first().first)
        assertEquals(to, blocks.last().second)
        blocks.zipWithNext().forEach { (x, y) -> assertEquals(x.second + 1, y.first) }
        blocks.drop(1).forEach { assertEquals(0L, it.first % block) }   // inner cuts on block boundaries, so on minutes
    }

    @Test
    fun keptBlocksAreReusedAndAChangedBlockIsRebuilt() = runBlocking {
        val s = store()
        val from = 1_797_000_000L / 60 * 60
        val to = from + 10 * 86_400
        val calls = Calls()
        val first = s.read(from, to, calls)
        assertEquals(minutesOf(from, to), first)               // the same list a whole-window read gives
        val blocks = calls.builds
        val again = Calls()
        assertEquals(first, s.read(from, to, again))
        assertEquals(0, again.builds)                          // nothing rebuilt while nothing changed
        // One block's rows change: only that block is rebuilt.
        val changed = VivaHrMinuteStore.blocks(from, to)[5]
        val third = Calls()
        assertEquals(first, s.read(from, to, third) { a, b -> if (a == changed.first) "v2" else "v1:$a:$b" })
        assertEquals(listOf(changed), third.built)
        assertTrue(blocks > 1)
    }

    @Test
    fun theKeptCopySurvivesARestartAndABrokenOneIsRebuilt() = runBlocking {
        val file = File.createTempFile("viva_hr_minutes", ".bin").also { it.deleteOnExit() }
        val from = 1_797_000_000L / 60 * 60
        val to = from + 2 * 86_400
        val first = store(file).read(from, to, Calls())
        val calls = Calls()
        assertEquals(first, store(file).read(from, to, calls))
        assertEquals(0, calls.builds)
        file.writeBytes(byteArrayOf(0, 0, 0, 1, 0, 0))         // truncated
        val broken = Calls()
        assertEquals(first, store(file).read(from, to, broken))
        assertEquals(VivaHrMinuteStore.blocks(from, to).size, broken.builds)
    }

    @Test
    fun blocksPastTheHorizonAreReadInOnePieceAndNeverKept() = runBlocking {
        val from = 1_790_000_000L / 60 * 60
        val to = from + 120L * 86_400                          // older than the 64-day horizon at its start
        val calls = Calls()
        val s = store()
        assertEquals(minutesOf(from, to), s.read(from, to, calls))
        val horizon = to - VivaHrMinuteStore.HORIZON_SECONDS
        assertEquals(1, calls.built.count { it.second < horizon })          // all the old blocks in one read
        val again = Calls()
        s.read(from, to, again)
        assertEquals(1, again.builds)                                        // the old part again, the rest kept
    }
}
