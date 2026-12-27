package com.v2ray.ang.dto

import java.io.Serializable

data class TestServiceMessage(
    val key: Int,
    val subscriptionId: String = "",
    val serverGuids: List<String> = emptyList(),
    val onlyTcp: Boolean = false,
    /** 自快: launch every node's test at once instead of queueing behind the concurrency pool. */
    val parallelAll: Boolean = false,
    val maxParallel: Int = 0,
    val realPingSamples: Int = 1
) : Serializable

