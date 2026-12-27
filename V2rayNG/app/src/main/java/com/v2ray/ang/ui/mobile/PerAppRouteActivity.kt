package com.v2ray.ang.ui.mobile

import android.os.Build
import android.os.Bundle
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import com.v2ray.ang.BuildConfig
import com.v2ray.ang.R
import com.v2ray.ang.dto.AppInfo
import com.v2ray.ang.extension.isComplexType
import com.v2ray.ang.extension.toast
import com.v2ray.ang.handler.MmkvManager
import com.v2ray.ang.handler.PerAppRouteManager
import com.v2ray.ang.handler.SettingsChangeManager
import com.v2ray.ang.ui.mobile.base.BaseComponentActivity
import com.v2ray.ang.util.AppIconFetcher
import com.v2ray.ang.util.AppManagerUtil
import com.v2ray.ang.util.PackageUidResolver

/**
 * 分应用分流 (v1.6): one row per app, node capsule on the right,
 * ON/OFF capsule at the top. Turning it on switches the core to
 * Xray TUN + routeOnly automatically; turning it off restores v1.5.
 */
class PerAppRouteActivity : BaseComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
    }

    @Composable
    override fun ScreenContent() {
        PerAppRouteScreen(onBackClick = { finish() })
    }
}

private data class NodeChoice(val target: String, val label: String, val sub: String)

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PerAppRouteScreen(onBackClick: () -> Unit) {
    val context = LocalContext.current
    var enabled by remember { mutableStateOf(PerAppRouteManager.isEnabled()) }
    var routeMap by remember { mutableStateOf(PerAppRouteManager.loadMap()) }
    var defaultTarget by remember { mutableStateOf(PerAppRouteManager.defaultTarget()) }
    var installedApps by remember { mutableStateOf<List<AppInfo>>(emptyList()) }
    // null = closed; "" = 其他应用 default; otherwise package name
    var pickingFor by remember { mutableStateOf<String?>(null) }
    var showAppPicker by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        installedApps = AppManagerUtil.loadNetworkAppList(context)
            .filter { it.packageName != BuildConfig.APPLICATION_ID }
            .sortedWith(compareBy<AppInfo> { it.isSystemApp }.thenBy { it.appName.lowercase() })
    }

    val appNameByPackage = remember(installedApps) {
        installedApps.associate { it.packageName to it.appName }
    }
    val currentGuid = remember { MmkvManager.getSelectServer() }
    val nodeChoices = remember(installedApps) { loadNodeChoices(currentGuid) }
    val labelByTarget = remember(nodeChoices) { nodeChoices.associate { it.target to it.label } }

    fun targetLabel(target: String): String = when (target) {
        PerAppRouteManager.TARGET_DIRECT -> "直连"
        PerAppRouteManager.TARGET_AUTO -> "自快"
        else -> labelByTarget[target] ?: "节点已删除"
    }

    fun markChanged() {
        // Restart the running core when we return to the main screen.
        SettingsChangeManager.makeRestartService()
    }

    fun assignTarget(packageName: String?, target: String) {
        if (!PerAppRouteManager.canAssign(routeMap, defaultTarget, packageName, target)) {
            context.toast("最多同时用 ${PerAppRouteManager.MAX_NODES} 个不同节点，先把某个应用改回直连/自快")
            return
        }
        if (packageName == null) {
            defaultTarget = target
            PerAppRouteManager.setDefaultTarget(target)
        } else {
            routeMap = routeMap + (packageName to target)
            PerAppRouteManager.saveMap(routeMap)
        }
        markChanged()
        pickingFor = null
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.statusBars)
                .windowInsetsPadding(WindowInsets.navigationBars)
        ) {
            // Header: title once, ON/OFF capsule on the right.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 4.dp, end = 16.dp, top = 8.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBackClick) {
                    Icon(
                        painter = painterResource(R.drawable.ic_arrow_back_24dp),
                        contentDescription = "返回",
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "分应用分流",
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1
                    )
                    Text(
                        text = "不同应用走不同节点",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
                Box(
                    modifier = Modifier
                        .width(76.dp)
                        .height(40.dp)
                        .clip(CircleShape)
                        .background(if (enabled) Color(0xFF16A34A) else MaterialTheme.colorScheme.surfaceContainerHighest)
                        .clickable {
                            if (!enabled && Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                                context.toast("分流需要安卓10以上系统")
                                return@clickable
                            }
                            enabled = !enabled
                            PerAppRouteManager.setEnabled(enabled)
                            if (enabled) SettingsChangeManager.makePerAppRouteTurnedOn()
                            markChanged()
                            context.toast(
                                if (enabled) "分流已开：返回主界面连锁开启 VPN"
                                else "分流已关：已连接会自动重连切回"
                            )
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (enabled) "ON" else "OFF",
                        color = if (enabled) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(items = routeMap.keys.toList(), key = { it }) { packageName ->
                    RouteRow(
                        packageName = packageName,
                        appName = appNameByPackage[packageName] ?: packageName,
                        sub = packageName + (PackageUidResolver.packageNamesToUids(
                            context, listOf(packageName)
                        ).firstOrNull()?.let { " · UID $it" } ?: " · UID 未找到"),
                        capsule = targetLabel(routeMap[packageName] ?: PerAppRouteManager.TARGET_AUTO),
                        onCapsuleClick = { pickingFor = packageName },
                        onLongClick = {
                            routeMap = routeMap - packageName
                            PerAppRouteManager.saveMap(routeMap)
                            markChanged()
                            context.toast("已移除，回到「其他应用」")
                        }
                    )
                }
                item(key = "__default__") {
                    RouteRow(
                        packageName = null,
                        appName = "其他应用",
                        sub = "未单独设置的应用",
                        capsule = targetLabel(defaultTarget),
                        onCapsuleClick = { pickingFor = "" },
                        onLongClick = {}
                    )
                }
                item(key = "__add__") {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { showAppPicker = true },
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface
                    ) {
                        Text(
                            text = "+  添加应用",
                            color = Color(0xFF2F6BFF),
                            fontSize = 16.sp,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 16.dp)
                        )
                    }
                }
                item(key = "__hint__") {
                    Text(
                        text = "点右边选节点：直连 / 任意节点 / 自快（当前节点）。最多同时用 ${PerAppRouteManager.MAX_NODES} 个不同节点，长按一行移除。开分流自动用 Xray TUN，关掉一键切回原来方式；手动开分流会连锁开启 VPN；打开软件默认 OFF 不自动连。主界面分流按钮点按开关、长按进这里设置。",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
            }
        }
    }

    pickingFor?.let { forPackage ->
        val currentTarget = if (forPackage.isEmpty()) {
            defaultTarget
        } else {
            routeMap[forPackage] ?: PerAppRouteManager.TARGET_AUTO
        }
        NodePickerDialog(
            title = if (forPackage.isEmpty()) "其他应用走哪个节点" else "${appNameByPackage[forPackage] ?: forPackage} 走哪个节点",
            choices = nodeChoices,
            currentTarget = currentTarget,
            onPick = { target -> assignTarget(forPackage.ifEmpty { null }, target) },
            onDismiss = { pickingFor = null }
        )
    }

    if (showAppPicker) {
        AppPickerDialog(
            apps = installedApps.filter { it.packageName !in routeMap },
            onPick = { app ->
                showAppPicker = false
                // Add with 自快 first, then immediately let sen pick the node.
                routeMap = routeMap + (app.packageName to PerAppRouteManager.TARGET_AUTO)
                PerAppRouteManager.saveMap(routeMap)
                markChanged()
                pickingFor = app.packageName
            },
            onDismiss = { showAppPicker = false }
        )
    }
}

private fun loadNodeChoices(currentGuid: String?): List<NodeChoice> {
    val currentRemarks = currentGuid
        ?.let { MmkvManager.decodeServerConfig(it)?.remarks }
        ?.takeIf { it.isNotBlank() }
    val choices = mutableListOf(
        NodeChoice(PerAppRouteManager.TARGET_DIRECT, "直连", "不走节点"),
        NodeChoice(
            PerAppRouteManager.TARGET_AUTO,
            "自快",
            if (currentRemarks != null) "当前节点：$currentRemarks" else "当前选中的节点"
        )
    )
    MmkvManager.decodeAllServerList().forEach { guid ->
        val profile = MmkvManager.decodeServerConfig(guid) ?: return@forEach
        if (profile.configType.isComplexType()) return@forEach
        if (profile.remarks.isBlank()) return@forEach
        choices.add(NodeChoice(guid, profile.remarks, profile.server.orEmpty()))
    }
    return choices
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RouteRow(
    packageName: String?,
    appName: String,
    sub: String,
    capsule: String,
    onCapsuleClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val context = LocalContext.current
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .combinedClickable(onClick = onCapsuleClick, onLongClick = onLongClick),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (packageName == null) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "…",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                val model = remember(packageName) {
                    ImageRequest.Builder(context)
                        .data("appicon:$packageName")
                        .fetcherFactory(AppIconFetcher.Factory(context))
                        .build()
                }
                AsyncImage(
                    model = model,
                    contentDescription = null,
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(12.dp)),
                    contentScale = ContentScale.Fit,
                    error = painterResource(R.drawable.ic_image_24dp),
                    fallback = painterResource(R.drawable.ic_image_24dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = appName,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = sub,
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Row(
                modifier = Modifier
                    .widthIn(max = 150.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .clickable { onCapsuleClick() }
                    .padding(start = 14.dp, end = 10.dp, top = 9.dp, bottom = 9.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = capsule,
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Text(
                    text = " ›",
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun NodePickerDialog(
    title: String,
    choices: List<NodeChoice>,
    currentTarget: String,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(choices, query) {
        if (query.isBlank()) choices
        else choices.filter {
            it.label.contains(query, ignoreCase = true) || it.sub.contains(query, ignoreCase = true)
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        text = {
            Column {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("搜节点") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(8.dp))
                LazyColumn(modifier = Modifier.heightIn(max = 380.dp)) {
                    items(items = filtered, key = { it.target }) { choice ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onPick(choice.target) }
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = choice.label,
                                    fontSize = 16.sp,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (choice.sub.isNotBlank()) {
                                    Text(
                                        text = choice.sub,
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            if (choice.target == currentTarget) {
                                Text(text = "✓", color = Color(0xFF16A34A), fontSize = 18.sp)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

@Composable
private fun AppPickerDialog(
    apps: List<AppInfo>,
    onPick: (AppInfo) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    val filtered = remember(apps, query) {
        if (query.isBlank()) apps
        else apps.filter {
            it.appName.contains(query, ignoreCase = true) ||
                it.packageName.contains(query, ignoreCase = true)
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("添加应用") },
        text = {
            Column {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("搜应用") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(8.dp))
                if (filtered.isEmpty()) {
                    Text(
                        text = if (apps.isEmpty()) "应用列表加载中…" else "没有找到",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 12.dp)
                    )
                }
                LazyColumn(modifier = Modifier.heightIn(max = 420.dp)) {
                    items(items = filtered, key = { it.packageName }) { app ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onPick(app) }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val model = remember(app.packageName) {
                                ImageRequest.Builder(context)
                                    .data("appicon:${app.packageName}")
                                    .fetcherFactory(AppIconFetcher.Factory(context))
                                    .build()
                            }
                            AsyncImage(
                                model = model,
                                contentDescription = null,
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(RoundedCornerShape(9.dp)),
                                contentScale = ContentScale.Fit,
                                error = painterResource(R.drawable.ic_image_24dp),
                                fallback = painterResource(R.drawable.ic_image_24dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = app.appName,
                                    fontSize = 15.sp,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = app.packageName,
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}
