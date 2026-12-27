package com.v2ray.ang.vm

/** One server that answered the bulk speed test, kept in fastest-first order for auto-connect. */
data class AutoConnectCandidate(
    val guid: String,
    val remarks: String,
    val delayMillis: Long,
)

/** Keeps only reachable servers (delay > 0), fastest first; ties break by name then GUID. */
fun sortedAutoConnectCandidates(candidates: List<AutoConnectCandidate>): List<AutoConnectCandidate> =
    candidates
        .filter { it.delayMillis > 0 }
        .sortedWith(compareBy<AutoConnectCandidate> { it.delayMillis }.thenBy { it.remarks }.thenBy { it.guid })

/** Threads for 自快 parallel speed test: every node at once, capped so a huge subscription cannot flood the phone. */
fun autoConnectParallelism(total: Int, cap: Int = 128): Int = total.coerceIn(1, cap)

/**
 * Stage 2 of 自快: TCP delay only measures phone -> node edge (Cloudflare anycast nodes all
 * read ~70ms yet real traffic through them varies 100-500ms), so picking by TCP alone picks
 * an arbitrary node. Shortlist the lowest-TCP nodes and real-ping those through the tunnel;
 * the lowest real delay wins.
 */
fun autoConnectRealPingShortlist(
    candidates: List<AutoConnectCandidate>,
    limit: Int = 96,
): List<AutoConnectCandidate> = sortedAutoConnectCandidates(candidates).take(limit.coerceAtLeast(1))

/** Best of repeated real-ping samples; failures ignored unless every sample failed. */
fun bestRealPingSample(samples: List<Long>): Long = samples.filter { it > 0 }.minOrNull() ?: -1L

/**
 * Failover order for "测速选最快": hand out the fastest candidate first, then the next fastest
 * each time a connection attempt fails, until every candidate has been tried.
 */
class AutoConnectQueue(candidates: List<AutoConnectCandidate>) {
    private val remaining = ArrayDeque(sortedAutoConnectCandidates(candidates))

    var current: AutoConnectCandidate? = null
        private set

    val triedCount: Int get() = total - remaining.size
    val total: Int = remaining.size
    val hasNext: Boolean get() = remaining.isNotEmpty()

    /** Moves to the next candidate, or returns null when all of them have been tried. */
    fun next(): AutoConnectCandidate? {
        current = remaining.removeFirstOrNull()
        return current
    }

    fun clear() {
        remaining.clear()
        current = null
    }
}
