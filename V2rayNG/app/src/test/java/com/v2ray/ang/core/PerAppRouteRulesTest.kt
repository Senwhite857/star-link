package com.v2ray.ang.core

import com.v2ray.ang.AppConfig
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class PerAppRouteRulesTest {

    @Test
    fun `udp 443 block comes before process rules`() {
        val rules = CoreConfigManager.buildPerAppRouteRules(
            groups = linkedMapOf(
                AppConfig.TAG_DIRECT to listOf("com.a"),
                "split-g2" to listOf("com.b")
            ),
            existingOutboundTags = setOf(AppConfig.TAG_PROXY, AppConfig.TAG_DIRECT, "split-g2")
        ) { packages -> packages.map { "uid-$it" } }

        // QUIC must be blocked before any app rule can send it into a
        // node as UDP (v1.6 regression: ERR_CONNECTION_CLOSED).
        assertEquals(AppConfig.TAG_BLOCKED, rules[0].outboundTag)
        assertEquals("443", rules[0].port)
        assertEquals("udp", rules[0].network)
        assertEquals(AppConfig.TAG_DIRECT, rules[1].outboundTag)
        assertEquals(listOf("uid-com.a"), rules[1].process)
        // Split node goes via balancer so a dead node falls back to proxy.
        assertEquals("splitbal-g2", rules[2].balancerTag)
        assertEquals(listOf("uid-com.b"), rules[2].process)
    }

    @Test
    fun `missing split outbound is skipped, block stays`() {
        val rules = CoreConfigManager.buildPerAppRouteRules(
            groups = linkedMapOf("split-gone" to listOf("com.b")),
            existingOutboundTags = setOf(AppConfig.TAG_PROXY, AppConfig.TAG_DIRECT)
        ) { packages -> packages.map { "uid-$it" } }

        assertEquals(1, rules.size)
        assertEquals(AppConfig.TAG_BLOCKED, rules[0].outboundTag)
    }
}
