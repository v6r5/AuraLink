package dev.auralink.ui

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView

/**
 * 前端承载模式 Q1-B：内置 WebView 打开宿主 DSH 原生 Web（独立 SPA 已下线）。
 *
 * 安全约束（ADR 0005）：
 * - 不加 JS 桥（不暴露任何 App 能力给页面）；
 * - 不注入 token；页面用自己的会话/链接；
 * - 地址先过 [dev.auralink.data.HostUrl] 同一套规则（远程必须 https）；
 * - 加载失败给明确错误与重试，不做"看起来空白"的静默页。
 */
@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WebScreen(
    url: String,
    title: String,
    onExit: () -> Unit
) {
    var failed by remember(url) { mutableStateOf(false) }
    var loading by remember(url) { mutableStateOf(true) }
    var reloadToken by remember(url) { mutableStateOf(0) }
    var appliedToken by remember(url) { mutableStateOf(0) }
    var webView by remember(url) { mutableStateOf<WebView?>(null) }

    BackHandler(enabled = true) {
        val current = webView
        if (current != null && current.canGoBack()) {
            current.goBack()
        } else {
            onExit()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title) },
                navigationIcon = {
                    TextButton(onClick = onExit) { Text("返回原生") }
                },
                actions = {
                    TextButton(onClick = {
                        failed = false
                        loading = true
                        reloadToken += 1
                    }) { Text("重新加载") }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            if (loading && !failed) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(8.dp),
                    horizontalArrangement = Arrangement.Center
                ) {
                    CircularProgressIndicator(modifier = Modifier.padding(4.dp))
                    Text(
                        text = "正在加载…",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(start = 8.dp, top = 8.dp)
                    )
                }
            }

            if (failed) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = "页面加载失败",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = "确认地址可访问、宿主已启动；远程主机必须使用 https。也可以切回原生界面。",
                        style = MaterialTheme.typography.bodySmall,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                    Button(onClick = {
                        failed = false
                        loading = true
                        reloadToken += 1
                    }) { Text("重试") }
                    TextButton(onClick = onExit) { Text("回原生界面") }
                }
            }

            AndroidView(
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (failed) Modifier.padding(0.dp) else Modifier),
                factory = { context ->
                    WebView(context).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.allowFileAccess = false
                        settings.allowContentAccess = false
                        settings.setSupportZoom(true)
                        webViewClient = object : WebViewClient() {
                            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                loading = true
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                loading = false
                            }

                            override fun onReceivedError(
                                view: WebView?,
                                request: WebResourceRequest?,
                                error: WebResourceError?
                            ) {
                                // 只对主文档失败置错，子资源失败不打断页面。
                                if (request?.isForMainFrame == true) {
                                    failed = true
                                    loading = false
                                }
                            }
                        }
                        loadUrl(url)
                    }
                },
                update = { view ->
                    webView = view
                    // 只在用户点「重新加载」时重载一次，避免重组导致无限刷新
                    if (reloadToken != appliedToken) {
                        appliedToken = reloadToken
                        view.loadUrl(url)
                    }
                }
            )
        }
    }
}
