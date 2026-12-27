package com.v2ray.ang.ui.mobile

import android.content.Intent
import android.os.Bundle
import android.webkit.WebChromeClient
import android.webkit.WebView
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.v2ray.ang.R
import com.v2ray.ang.ui.TranslatorsActivity
import com.v2ray.ang.ui.mobile.base.BaseComponentActivity
import com.v2ray.ang.ui.mobile.compose.AppTopBar
import com.v2ray.ang.ui.mobile.compose.NavigationBarsSpacer
import com.v2ray.ang.ui.mobile.compose.SettingsMenuItem
import com.v2ray.ang.ui.mobile.compose.VersionInfoBlock
import com.v2ray.ang.update.SelfUpdate
import com.v2ray.ang.vm.AboutViewModel

class AboutActivity : BaseComponentActivity() {

    private val viewModel: AboutViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
    }

    override fun onResume() {
        super.onResume()
        SelfUpdate.onResume(this)
    }

    @Composable
    override fun ScreenContent() {
        AboutScreen(
            viewModel = viewModel,
            onBackClick = { finish() },
            onTranslatorsClick = {
                startActivity(Intent(this, TranslatorsActivity::class.java))
            }
        )
    }
}

@Composable
fun AboutScreen(
    viewModel: AboutViewModel,
    onBackClick: () -> Unit,
    onTranslatorsClick: () -> Unit
) {
    val context = LocalContext.current
    var showOssDialog by rememberSaveable { mutableStateOf(false) }

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        topBar = {
            AppTopBar(
                title = stringResource(R.string.title_about),
                onBackClick = onBackClick
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
        ) {
            SettingsMenuItem(
                icon = painterResource(R.drawable.ic_check_update_24dp),
                title = "检查升级",
                onClick = {
                    (context as? android.app.Activity)?.let {
                        SelfUpdate.check(it, true)
                    }
                }
            )
            SettingsMenuItem(
                icon = painterResource(R.drawable.ic_source_code_24dp),
                title = stringResource(R.string.title_source_code),
                onClick = { viewModel.openSourceCodeUrl(context) }
            )
            SettingsMenuItem(
                icon = painterResource(R.drawable.license_24px),
                title = stringResource(R.string.title_oss_license),
                onClick = { showOssDialog = true }
            )
            SettingsMenuItem(
                icon = painterResource(R.drawable.ic_translate_24dp),
                title = stringResource(R.string.title_translators),
                onClick = onTranslatorsClick
            )
            SettingsMenuItem(
                icon = painterResource(R.drawable.ic_feedback_24dp),
                title = stringResource(R.string.title_pref_feedback),
                onClick = { viewModel.openIssuesUrl(context) }
            )
            SettingsMenuItem(
                icon = painterResource(R.drawable.ic_telegram_24dp),
                title = stringResource(R.string.title_tg_channel),
                onClick = { viewModel.openTelegramChannelUrl(context) }
            )
            SettingsMenuItem(
                icon = painterResource(R.drawable.ic_privacy_24dp),
                title = stringResource(R.string.title_privacy_policy),
                onClick = { viewModel.openPrivacyPolicyUrl(context) }
            )
            Text(
                text = "Star Link v1.14\n更新：修不会分辨节点速度——自快不再只真测 TCP 最低 16 个（CF 节点 TCP 全是 70 多毫秒，等于乱选），改全部可用节点走隧道真测速，每节点测两次取低、限 8 并发防互相干扰，按真延迟排序连接。\nv1.13：修自快选慢节点——列表延迟只是到节点边缘的 TCP 时间（CF 节点全是 70 多 ms，真流量差很多），自快改两段：全部节点同时 TCP 测速，再把最低的 16 个真测速（走隧道实测），选真延迟最低的连接。\nv1.12：自快改全部节点同时测速。\nv1.11：修升级按钮，清单和下载多加镜像源。\nv1.10：五按钮开关式，打开全灰不自动连。\nv1.9：修分流节点识别，节点死自动回落。\nv1.8\n更新：修分流开关后返回主界面不重连、播放钮灰色像不能点——已连接时改分流返回主界面自动重连（连接进程已停也会直接启动），未连接时播放钮改绿色并明示点它连接，连接过程显示「连接中…」，失败超时自动回到未连接。\nv1.7：修分应用分流连不上——分流规则前先阻断 UDP/443（QUIC），浏览器自动退回 TCP，不再把 QUIC 当 UDP 送进不支持 UDP 的节点导致网页连接被关闭；开分流时强制打开嗅探，TUN MTU 上限 1400。\nv1.6：新增「分应用分流」——主界面点「分流」，每个应用单独选走直连、自快（当前节点）或任意节点（最多同时 4 个不同节点），其他应用也可单独定。开分流自动切换 Xray TUN，关掉一键切回原来方式；DNS 保持 v1.5 的本地 DNS+加密 DoH。\nv1.5：修 DNS——节点连上但网页打不开（域名解析失败）的问题。本地 DNS 默认打开，域名改走加密 DoH 多路备用（Cloudflare/Google/Quad9 并行查询），不再靠节点转发普通 DNS。「自快」加真验证：连上后真查一次 github.com 域名解析，通了才算连接成功，不通自动换下一个节点。覆盖安装自动迁移旧设置，不用重填。\n基于开源 v2rayNG（作者 2dust）修改，遵循 GPL-3.0 许可。",
                modifier = Modifier.padding(16.dp),
                style = MaterialTheme.typography.bodyMedium
            )
            VersionInfoBlock(
                versionText = viewModel.versionText,
                appIdText = viewModel.appIdText
            )
            NavigationBarsSpacer()
        }
    }

    if (showOssDialog) {
        var scrollOffset by rememberSaveable { mutableIntStateOf(0) }
        AlertDialog(
            onDismissRequest = { showOssDialog = false },
            title = { Text(stringResource(R.string.title_oss_license)) },
            text = {
                AndroidView(
                    factory = { ctx ->
                        WebView(ctx).apply {
                            restoreScrollAfterLoad(scrollOffset)
                            setOnScrollChangeListener { _, _, y, _, _ -> scrollOffset = y }
                            loadUrl("file:///android_asset/open_source_licenses.html")
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 300.dp)
                )
            },
            confirmButton = {
                TextButton(onClick = { showOssDialog = false }) {
                    Text(stringResource(R.string.action_ok))
                }
            },
            containerColor = MaterialTheme.colorScheme.surface,
            modifier = Modifier.padding(bottom = 60.dp)
        )
    }
}

private fun WebView.restoreScrollAfterLoad(offset: Int) {
    if (offset == 0) return
    webChromeClient = object : WebChromeClient() {
        override fun onProgressChanged(view: WebView, newProgress: Int) {
            if (newProgress != 100) return
            view.webChromeClient = null
            // WebView can still shift the scroll position between load completion and the first rendered frame.
            view.postVisualStateCallback(0, object : WebView.VisualStateCallback() {
                override fun onComplete(requestId: Long) {
                    view.scrollTo(0, offset)
                }
            })
        }
    }
}
