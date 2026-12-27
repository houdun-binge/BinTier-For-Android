package dev.bintier.android

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.net.http.SslError
import android.webkit.CookieManager
import android.webkit.SslErrorHandler
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.ScreenShare
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.webkit.ScriptHandler
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature

private enum class ViewerError {
    Load,
    Ssl,
}

private const val REMOTE_AUTH_COOKIE = "tr_direct"

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RemoteDesktopScreen(
    modifier: Modifier,
    prefs: RemoteDesktopPrefs,
    onPrefsChange: (RemoteDesktopPrefs) -> Unit,
    onConnect: (RemoteDesktopTarget) -> Unit,
    onOpenHost: () -> Unit,
    lanScope: RemoteLanScope?,
) {
    val nav = LocalNavController.current
    var address by rememberSaveable { mutableStateOf("") }
    // 口令只在内存中保留；旋转或进程重建后不恢复，符合「口令不会保存」。
    var token by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<RemoteDesktopError?>(null) }

    Column(
        modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding(),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = { nav?.popBackStack() }) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.remote_desktop_back),
                    tint = TextPrimary,
                )
            }
            Text(
                stringResource(R.string.remote_desktop_title),
                style = MaterialTheme.typography.titleLarge,
                color = TextPrimary,
            )
        }

        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 4.dp),
        ) {
            Text(
                stringResource(R.string.remote_desktop_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
            )
            Spacer(Modifier.height(12.dp))
            CardSurface {
                if (lanScope == null) {
                    Text(
                        stringResource(R.string.remote_desktop_requires_lan),
                        style = MaterialTheme.typography.bodySmall,
                        color = Warn,
                        modifier = Modifier.testTag("remote_desktop_requires_lan"),
                    )
                } else {
                    Text(
                        stringResource(R.string.remote_desktop_lan_ready, lanScope.cidr),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                        modifier = Modifier.testTag("remote_desktop_lan_ready"),
                    )
                }
            }
            Spacer(Modifier.height(14.dp))

            CardSurface(
                Modifier
                    .pressScale()
                    .clickable(
                        onClickLabel = stringResource(R.string.screen_share_entry_action),
                        role = Role.Button,
                        onClick = onOpenHost,
                    )
                    .testTag("screen_share_entry"),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBubble(Icons.AutoMirrored.Outlined.ScreenShare, Tints.green)
                    Column(
                        Modifier
                            .padding(start = 14.dp)
                            .weight(1f),
                    ) {
                        Text(
                            stringResource(R.string.screen_share_entry_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary,
                        )
                        Text(
                            stringResource(R.string.screen_share_entry_body),
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                        )
                    }
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = TextSecondary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            Spacer(Modifier.height(14.dp))

            CardSurface {
                OutlinedTextField(
                    value = address,
                    onValueChange = {
                        address = it
                        error = null
                    },
                    label = { Text(stringResource(R.string.remote_desktop_address_label)) },
                    placeholder = {
                        Text(
                            stringResource(R.string.remote_desktop_address_placeholder),
                            color = TextSecondary,
                        )
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("remote_desktop_address"),
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = token,
                    onValueChange = {
                        token = it
                        error = null
                    },
                    label = { Text(stringResource(R.string.remote_desktop_token_label)) },
                    placeholder = {
                        Text(
                            stringResource(R.string.remote_desktop_token_placeholder),
                            color = TextSecondary,
                        )
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                    textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("remote_desktop_token"),
                )
                Spacer(Modifier.height(18.dp))

                Text(
                    stringResource(R.string.remote_desktop_quality_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    stringResource(R.string.remote_desktop_fps_label),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                )
                Spacer(Modifier.height(6.dp))
                val options = listOf(
                    0 to stringResource(R.string.remote_desktop_fps_auto),
                    60 to stringResource(R.string.remote_desktop_fps_60),
                    90 to stringResource(R.string.remote_desktop_fps_90),
                    120 to stringResource(R.string.remote_desktop_fps_120),
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    options.forEach { (cap, label) ->
                        val active = prefs.fpsCap == cap && !prefs.dataSaver
                        Surface(
                            color = if (active) Accent else MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(50),
                            modifier = Modifier
                                .alpha(if (prefs.dataSaver) 0.45f else 1f)
                                .selectable(
                                    selected = active,
                                    enabled = !prefs.dataSaver,
                                    role = Role.RadioButton,
                                ) {
                                    onPrefsChange(prefs.copy(fpsCap = cap))
                                }
                                .testTag("remote_desktop_fps_$cap"),
                        ) {
                            Text(
                                label,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (active) OnAccent else TextPrimary,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                            )
                        }
                    }
                }
                if (prefs.dataSaver) {
                    Spacer(Modifier.height(7.dp))
                    Text(
                        stringResource(R.string.remote_desktop_fps_saver),
                        style = MaterialTheme.typography.bodySmall,
                        color = OnAccentSoft,
                        modifier = Modifier
                            .background(AccentSoft, RoundedCornerShape(50))
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                    )
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    Modifier
                        .fillMaxWidth()
                        .toggleable(
                            value = prefs.dataSaver,
                            role = Role.Switch,
                        ) { checked ->
                            onPrefsChange(prefs.copy(dataSaver = checked))
                        }
                        .testTag("remote_desktop_data_saver"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            stringResource(R.string.remote_desktop_data_saver),
                            style = MaterialTheme.typography.bodyLarge,
                            color = TextPrimary,
                        )
                        Text(
                            stringResource(R.string.remote_desktop_data_saver_summary),
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Switch(checked = prefs.dataSaver, onCheckedChange = null)
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    stringResource(R.string.remote_desktop_quality_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                )
            }

            Spacer(Modifier.height(12.dp))
            CardSurface {
                Text(
                    stringResource(R.string.remote_desktop_info),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    stringResource(R.string.remote_desktop_client_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                )
            }

            error?.let { current ->
                Spacer(Modifier.height(10.dp))
                Text(
                    remoteDesktopErrorMessage(current),
                    style = MaterialTheme.typography.bodySmall,
                    color = Danger,
                    modifier = Modifier
                        .padding(horizontal = 4.dp)
                        .semantics { liveRegion = LiveRegionMode.Assertive }
                        .testTag("remote_desktop_error"),
                )
            }

            Spacer(Modifier.height(16.dp))
            Button(
                onClick = {
                    when (val result = RemoteDesktop.parseTarget(address, token)) {
                        is RemoteDesktopParseResult.Success -> {
                            val problem = RemoteDesktop.checkTarget(result.target, lanScope)
                            if (problem == null) {
                                error = null
                                onConnect(result.target)
                            } else {
                                error = problem
                            }
                        }
                        is RemoteDesktopParseResult.Failure -> error = result.error
                    }
                },
                enabled = lanScope != null,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("remote_desktop_connect"),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Accent,
                    contentColor = OnAccent,
                ),
            ) {
                Text(stringResource(R.string.remote_desktop_connect))
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun remoteDesktopErrorMessage(error: RemoteDesktopError): String = when (error) {
    RemoteDesktopError.EmptyInput -> stringResource(R.string.remote_desktop_error_empty)
    RemoteDesktopError.UnsupportedScheme -> stringResource(R.string.remote_desktop_error_scheme)
    RemoteDesktopError.InvalidAddress -> stringResource(R.string.remote_desktop_error_invalid_address)
    RemoteDesktopError.MissingHost -> stringResource(R.string.remote_desktop_error_missing_host)
    RemoteDesktopError.CredentialsNotAllowed -> stringResource(R.string.remote_desktop_error_credentials)
    RemoteDesktopError.InvalidPort -> stringResource(R.string.remote_desktop_error_port)
    RemoteDesktopError.InvalidToken -> stringResource(R.string.remote_desktop_error_token)
    RemoteDesktopError.NotConnected -> stringResource(R.string.remote_desktop_requires_lan)
    RemoteDesktopError.NotInNetwork -> stringResource(R.string.remote_desktop_error_not_in_lan)
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun RemoteDesktopViewerScreen(
    modifier: Modifier,
    target: RemoteDesktopTarget,
    prefs: RemoteDesktopPrefs,
    onDisconnect: () -> Unit,
) {
    BackHandler(onBack = onDisconnect)
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var loading by remember(target.url, prefs) { mutableStateOf(true) }
    var viewerError by remember(target.url, prefs) { mutableStateOf<ViewerError?>(null) }
    val initScript = remember(prefs) { RemoteDesktop.viewerInitScript(prefs) }
    val webView = remember(target.url, prefs) {
        WebView(context).apply {
            setBackgroundColor(android.graphics.Color.BLACK)
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            settings.mediaPlaybackRequiresUserGesture = false
            settings.cacheMode = WebSettings.LOAD_NO_CACHE
            settings.setSupportMultipleWindows(false)
            settings.javaScriptCanOpenWindowsAutomatically = false
            settings.builtInZoomControls = false
            settings.displayZoomControls = false
            settings.useWideViewPort = true
        }
    }

    DisposableEffect(webView, target.url, initScript, lifecycleOwner) {
        // 上一次进程若异常退出，CookieStore 可能残留 TailRemote 的访问口令 Cookie；
        // 新会话从包含口令的地址重新认证，因此进入前先清掉旧 Cookie。
        clearRemoteViewerCookies()
        val scriptHandler: ScriptHandler? =
            if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
                runCatching {
                    WebViewCompat.addDocumentStartJavaScript(
                        webView,
                        initScript,
                        setOf(target.origin),
                    )
                }.getOrNull()
            } else {
                null
            }
        webView.webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                if (url != null && !target.allows(url)) {
                    view?.stopLoading()
                    loading = false
                    viewerError = ViewerError.Load
                    return
                }
                downgradeAuthCookieToSession(target.origin)
                loading = true
                viewerError = null
                if (scriptHandler == null) view?.evaluateJavascript(initScript, null)
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                downgradeAuthCookieToSession(target.origin)
                loading = false
            }

            override fun shouldOverrideUrlLoading(
                view: WebView?,
                request: WebResourceRequest?,
            ): Boolean {
                val next = request?.url?.toString() ?: return true
                return !target.allows(next)
            }

            override fun onReceivedError(
                view: WebView?,
                request: WebResourceRequest?,
                error: WebResourceError?,
            ) {
                if (request?.isForMainFrame == true) {
                    loading = false
                    viewerError = ViewerError.Load
                }
            }

            override fun onReceivedSslError(
                view: WebView?,
                handler: SslErrorHandler?,
                error: SslError?,
            ) {
                handler?.cancel()
                loading = false
                viewerError = ViewerError.Ssl
            }
        }
        val lifecycleObserver = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> webView.onResume()
                Lifecycle.Event.ON_PAUSE -> webView.onPause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(lifecycleObserver)
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            webView.onResume()
        }
        webView.loadUrl(target.url)

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(lifecycleObserver)
            if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
                scriptHandler?.remove()
            }
            webView.stopLoading()
            webView.clearHistory()
            webView.clearCache(true)
            if (context.findActivity()?.isChangingConfigurations != true) {
                clearRemoteViewerCookies()
                WebStorage.getInstance().deleteAllData()
            }
            webView.webViewClient = WebViewClient()
            webView.destroy()
        }
    }

    Column(
        modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding(),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onDisconnect) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.remote_desktop_disconnect),
                    tint = TextPrimary,
                )
            }
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.remote_desktop_viewer_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                )
                Text(
                    target.displayAddress,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                )
            }
            TextButton(onClick = onDisconnect) {
                Text(
                    stringResource(R.string.remote_desktop_disconnect),
                    color = Danger,
                )
            }
        }

        Box(
            Modifier
                .fillMaxSize()
                .background(Color(0xFF09090B)),
        ) {
            AndroidView(
                factory = { webView },
                modifier = Modifier.fillMaxSize(),
            )
            if (loading && viewerError == null) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter),
                    color = Accent,
                    trackColor = Color.Transparent,
                )
            }
            viewerError?.let { current ->
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Color(0xCC09090B))
                        .padding(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            Modifier.padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                stringResource(
                                    if (current == ViewerError.Ssl) {
                                        R.string.remote_desktop_ssl_failed
                                    } else {
                                        R.string.remote_desktop_load_failed
                                    },
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextPrimary,
                                textAlign = TextAlign.Center,
                            )
                            Spacer(Modifier.height(14.dp))
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                TextButton(onClick = {
                                    viewerError = null
                                    loading = true
                                    webView.loadUrl(target.url)
                                }) {
                                    Text(stringResource(R.string.remote_desktop_retry), color = Accent)
                                }
                                TextButton(onClick = onDisconnect) {
                                    Text(
                                        stringResource(R.string.remote_desktop_back_to_setup),
                                        color = TextSecondary,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * TailRemote 通过 `/t/<code>` 写入一年有效的 `tr_direct` Cookie。把它改写成不带
 * Expires/Max-Age 的会话 Cookie，既不影响当前查看器的后续 API 请求，也不会在
 * 应用进程退出后被 WebView 持久化。
 */
private fun downgradeAuthCookieToSession(origin: String) {
    val manager = CookieManager.getInstance()
    val auth = manager.getCookie(origin)
        .orEmpty()
        .split(';')
        .map(String::trim)
        .firstOrNull { it.startsWith("$REMOTE_AUTH_COOKIE=") }
        ?: return
    val secure = if (origin.startsWith("https://", ignoreCase = true)) "; Secure" else ""
    manager.setCookie(origin, "$auth; Path=/; HttpOnly; SameSite=Lax$secure")
    manager.flush()
}

private fun clearRemoteViewerCookies() {
    val manager = CookieManager.getInstance()
    manager.removeAllCookies(null)
    manager.flush()
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
