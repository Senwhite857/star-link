package com.v2ray.ang.handler

import com.v2ray.ang.AppConfig
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PerAppRouteManagerTest {

    @Test
    fun `parseMap reads package to target and drops blanks`() {
        val map = PerAppRouteManager.parseMap(
            """{"com.a":"direct","com.b":"guid-1","":"direct","com.c":""}"""
        )
        assertEquals(mapOf("com.a" to "direct", "com.b" to "guid-1"), map)
        assertEquals(emptyMap<String, String>(), PerAppRouteManager.parseMap(null))
        assertEquals(emptyMap<String, String>(), PerAppRouteManager.parseMap("not json"))
    }

    @Test
    fun `at most four different nodes across map and default`() {
        val map = mapOf(
            "com.a" to "g1", "com.b" to "g2", "com.c" to "g3", "com.d" to "g4",
            "com.e" to "direct", "com.f" to "auto"
        )
        // A fifth different node is refused, reusing one is fine.
        assertFalse(PerAppRouteManager.canAssign(map, "auto", "com.e", "g5"))
        assertTrue(PerAppRouteManager.canAssign(map, "auto", "com.e", "g1"))
        assertTrue(PerAppRouteManager.canAssign(map, "auto", "com.a", "g5"))
        // The 其他应用 default counts towards the same cap.
        assertFalse(PerAppRouteManager.canAssign(map, "auto", null, "g5"))
        assertTrue(PerAppRouteManager.canAssign(map, "auto", null, "direct"))
    }

    @Test
    fun `targets resolve to outbound tags`() {
        assertEquals(
            AppConfig.TAG_DIRECT,
            PerAppRouteManager.outboundTagForTarget("direct", "g1")
        )
        assertEquals(
            AppConfig.TAG_PROXY,
            PerAppRouteManager.outboundTagForTarget("auto", "g1")
        )
        // Picking the current node by name is the primary outbound.
        assertEquals(
            AppConfig.TAG_PROXY,
            PerAppRouteManager.outboundTagForTarget("g1", "g1")
        )
        assertEquals(
            "split-g2",
            PerAppRouteManager.outboundTagForTarget("g2", "g1")
        )
    }

    @Test
    fun `packages group by outbound tag`() {
        val groups = PerAppRouteManager.groupByOutboundTag(
            mapOf("com.a" to "g2", "com.b" to "g2", "com.c" to "direct", "com.d" to "auto"),
            primaryGuid = "g1"
        )
        assertEquals(listOf("com.a", "com.b"), groups["split-g2"])
        assertEquals(listOf("com.c"), groups[AppConfig.TAG_DIRECT])
        assertEquals(listOf("com.d"), groups[AppConfig.TAG_PROXY])
    }
}
