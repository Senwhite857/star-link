package com.v2ray.ang.vm

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class AutoConnectFastestTest {

    private fun candidate(guid: String, delay: Long, remarks: String = guid) =
        AutoConnectCandidate(guid = guid, remarks = remarks, delayMillis = delay)

    @Test
    fun sorted_keepsReachableFastestFirst() {
        val sorted = sortedAutoConnectCandidates(
            listOf(
                candidate("slow", 300),
                candidate("dead", -1),
                candidate("fast", 80),
                candidate("untested", 0),
                candidate("mid", 179),
            )
        )
        assertEquals(listOf("fast", "mid", "slow"), sorted.map { it.guid })
    }

    @Test
    fun queue_failsOverToNextFastestUntilExhausted() {
        val queue = AutoConnectQueue(
            listOf(candidate("b", 200), candidate("a", 100), candidate("c", 300))
        )
        assertEquals(3, queue.total)
        assertEquals("a", queue.next()?.guid)
        assertEquals("b", queue.next()?.guid)
        assertEquals("c", queue.next()?.guid)
        assertNull(queue.next())
    }

    @Test
    fun parallelism_allNodesAtOnceCapped() {
        assertEquals(50, autoConnectParallelism(50))
        assertEquals(71, autoConnectParallelism(71))
        assertEquals(128, autoConnectParallelism(500))
        assertEquals(1, autoConnectParallelism(0))
    }

    @Test
    fun shortlist_lowestTcpFirstCappedAt16() {
        // 50 Cloudflare nodes all read 72..121ms TCP; shortlist keeps the 16 lowest for real ping.
        val candidates = (0 until 50).map { candidate("n$it", 72L + it) } +
            listOf(candidate("dead", -1), candidate("untested", 0))
        val shortlist = autoConnectRealPingShortlist(candidates.shuffled())
        assertEquals(16, shortlist.size)
        assertEquals("n0", shortlist.first().guid)
        assertEquals("n15", shortlist.last().guid)
        assertEquals(listOf("only"), autoConnectRealPingShortlist(listOf(candidate("only", 90))).map { it.guid })
        assertEquals(0, autoConnectRealPingShortlist(listOf(candidate("dead", -1))).size)
    }

    @Test
    fun queue_noReachableCandidates() {
        val queue = AutoConnectQueue(listOf(candidate("x", -1), candidate("y", 0)))
        assertEquals(0, queue.total)
        assertNull(queue.next())
    }
}
