package com.v2ray.ang.handler

import com.v2ray.ang.AppConfig
import com.v2ray.ang.util.JsonUtil

/**
 * Star Link v1.6 分应用分流: package name -> target.
 *
 * Target is one of [TARGET_DIRECT] （直连）, [TARGET_AUTO] （自快/当前节点，
 * i.e. the primary outbound) or a server GUID (that exact node).
 * Apps not in the map follow the stored default target （其他应用）,
 * which itself defaults to [TARGET_AUTO].
 *
 * At most [MAX_NODES] different server nodes may be referenced by the
 * map plus the default, so the core never carries a pile of outbounds.
 */
object PerAppRouteManager {

    const val TARGET_DIRECT = "direct"
    const val TARGET_AUTO = "auto"
    const val MAX_NODES = 4

    // First install defaults OFF; afterwards the last choice is restored.
    // Refresh first: the daemon process may hold a stale multi-process cache
    // and would otherwise resurrect the previous ON after reopening.
    fun isEnabled(): Boolean {
        MmkvManager.refreshSettingsFromOuterProcess()
        return MmkvManager.decodeSettingsBool(AppConfig.PREF_PER_APP_ROUTE_ENABLED, false)
    }

    fun setEnabled(enabled: Boolean) {
        MmkvManager.encodeSettings(AppConfig.PREF_PER_APP_ROUTE_ENABLED, enabled)
        MmkvManager.syncSettings()
    }

    fun loadMap(): Map<String, String> = parseMap(
        MmkvManager.decodeSettingsString(AppConfig.PREF_PER_APP_ROUTE_MAP)
    )

    fun saveMap(map: Map<String, String>) {
        MmkvManager.encodeSettings(AppConfig.PREF_PER_APP_ROUTE_MAP, JsonUtil.toJson(map))
    }

    fun defaultTarget(): String =
        MmkvManager.decodeSettingsString(AppConfig.PREF_PER_APP_ROUTE_DEFAULT)
            ?.takeIf { it.isNotBlank() } ?: TARGET_AUTO

    fun setDefaultTarget(target: String) {
        MmkvManager.encodeSettings(AppConfig.PREF_PER_APP_ROUTE_DEFAULT, target)
    }

    internal fun parseMap(json: String?): Map<String, String> {
        if (json.isNullOrBlank()) return emptyMap()
        // Parse directly instead of JsonUtil.parseString: a corrupt stored
        // value must yield an empty map, never crash config building.
        val obj = try {
            com.google.gson.JsonParser.parseString(json)
                .takeIf { it.isJsonObject }?.asJsonObject
        } catch (_: Exception) {
            null
        } ?: return emptyMap()
        val result = linkedMapOf<String, String>()
        for ((pkg, value) in obj.entrySet()) {
            val target = value?.takeIf { it.isJsonPrimitive }?.asString
            if (pkg.isNotBlank() && !target.isNullOrBlank()) {
                result[pkg] = target
            }
        }
        return result
    }

    /** Different server GUIDs referenced by the map plus the default target. */
    fun distinctNodeGuids(map: Map<String, String>, defaultTarget: String): Set<String> {
        val guids = map.values.filterTo(mutableSetOf()) { isNodeTarget(it) }
        if (isNodeTarget(defaultTarget)) guids.add(defaultTarget)
        return guids
    }

    fun isNodeTarget(target: String): Boolean =
        target != TARGET_DIRECT && target != TARGET_AUTO && target.isNotBlank()

    /**
     * Whether assigning [target] to [packageName] (null package = the
     * 其他应用 default) stays within [MAX_NODES] different nodes.
     */
    fun canAssign(
        map: Map<String, String>,
        defaultTarget: String,
        packageName: String?,
        target: String
    ): Boolean {
        val newMap = if (packageName == null) map else map + (packageName to target)
        val newDefault = if (packageName == null) target else defaultTarget
        return distinctNodeGuids(newMap, newDefault).size <= MAX_NODES
    }

    /** Deterministic outbound tag for a split node; never a builtin/remarks tag. */
    fun tagForGuid(guid: String): String =
        "split-" + guid.replace(Regex("[^A-Za-z0-9_-]"), "-")

    /**
     * Outbound tag a target routes to. The current/primary node is the
     * primary outbound itself, so 自快 and picking the current node by
     * name behave identically and need no extra outbound.
     */
    fun outboundTagForTarget(target: String, primaryGuid: String?): String = when {
        target == TARGET_DIRECT -> AppConfig.TAG_DIRECT
        target == TARGET_AUTO || target == primaryGuid -> AppConfig.TAG_PROXY
        else -> tagForGuid(target)
    }

    /** Packages grouped by the outbound tag they should route to. */
    fun groupByOutboundTag(
        map: Map<String, String>,
        primaryGuid: String?
    ): Map<String, List<String>> =
        map.entries.groupBy(
            keySelector = { outboundTagForTarget(it.value, primaryGuid) },
            valueTransform = { it.key }
        )
}
