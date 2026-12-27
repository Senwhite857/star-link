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
    fun queue_noReachableCandidates() {
        val queue = AutoConnectQueue(listOf(candidate("x", -1), candidate("y", 0)))
        assertEquals(0, queue.total)
        assertNull(queue.next())
    }
}
