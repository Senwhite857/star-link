package com.v2ray.ang.vm

import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/** 「绕大陆」 uses the WHITE preset: mainland/private go direct, everything else falls to proxy. */
class RoutingPresetTest {

    private fun preset(name: String): String {
        val candidates = listOf(
            File("src/main/assets/$name"),
            File("app/src/main/assets/$name"),
            File("V2rayNG/app/src/main/assets/$name"),
        )
        val file = candidates.firstOrNull { it.isFile }
            ?: error("preset $name not found from ${File(".").absolutePath}")
        return file.readText()
    }

    @Test
    fun bypassMainlandPreset_directsCnAndPrivate() {
        val white = preset("custom_routing_white")
        assertTrue(white.contains("\"geoip:cn\""), "geoip:cn rule missing")
        assertTrue(white.contains("\"geosite:cn\""), "geosite:cn rule missing")
        assertTrue(white.contains("\"geoip:private\""), "geoip:private rule missing")
        assertTrue(white.contains("\"geosite:private\""), "geosite:private rule missing")
        // Every cn/private rule must target direct, never proxy.
        val directBlocks = white.split("\"outboundTag\": \"direct\"").size - 1
        assertTrue(directBlocks >= 4, "expected at least 4 direct rules, got $directBlocks")
    }

    @Test
    fun globalPreset_proxiesEverything() {
        val global = preset("custom_routing_global")
        assertTrue(global.contains("\"outboundTag\": \"proxy\""))
        assertTrue(!global.contains("geoip:cn"), "global must not bypass mainland")
    }
}
