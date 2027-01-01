package com.example.chessx.web

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.graphics.toColorInt
import com.example.chessx.billing.PlayBillingManager
import com.example.chessx.core.Entitlements
import kotlinx.coroutines.flow.collectLatest
import org.json.JSONObject

/**
 * Full-screen pixel-identical Chessux WebView host with:
 *   - Offline-first local asset serving (`assets/web/`) on `https://chessux.com/`
 *   - Live `/api/...` passthrough to Cloudflare D1 backend
 *   - Native ARM64 Stockfish 19 UCI engine bridge
 *   - Native photo/screenshot picker for Scan Board Screenshot
 *   - Native Android back-button stack, edge-to-edge insets, & 15-theme system bars
 *   - Native Google Play Billing v7 checkout & incoming `.pgn` share bridge
 */
@Composable
fun ChessuxWebViewScreen(
    activity: Activity,
    billingManager: PlayBillingManager,
    incomingPgn: String,
    incomingPgnId: Int,
    systemBarBgHex: String,
    onSystemBarThemeChange: (isLight: Boolean, bgHex: String) -> Unit,
    consumePendingPgn: () -> String
) {
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var firstPaintReady by remember { mutableStateOf(false) }
    var pendingFileCallback by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }

    val fileChooserLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val callback = pendingFileCallback
        pendingFileCallback = null
        if (callback == null) return@rememberLauncherForActivityResult
        val uris = WebChromeClient.FileChooserParams.parseResult(result.resultCode, result.data)
        callback.onReceiveValue(uris)
    }

    val canvasColor = remember(systemBarBgHex) {
        runCatching { Color(systemBarBgHex.toColorInt()) }
            .getOrElse { Color(0xFF0A0E17) }
    }

    val stockfishBridge = remember(activity) {
        NativeStockfishBridge(
            context = activity.applicationContext,
            onLine = { engineId, line ->
                val view = webViewRef ?: return@NativeStockfishBridge
                val jsId = JSONObject.quote(engineId)
                val jsLine = JSONObject.quote(line)
                view.post {
                    view.evaluateJavascript(
                        "window.__chessuxNativeUciLine && window.__chessuxNativeUciLine($jsId,$jsLine);",
                        null
                    )
                }
            },
            onError = { engineId, message ->
                val view = webViewRef ?: return@NativeStockfishBridge
                val jsId = JSONObject.quote(engineId)
                val jsMsg = JSONObject.quote(message)
                view.post {
                    view.evaluateJavascript(
                        "window.__chessuxNativeUciError && window.__chessuxNativeUciError($jsId,$jsMsg);",
                        null
                    )
                }
            }
        )
    }

    val jsBridge = remember(activity, billingManager, stockfishBridge) {
        ChessuxWebBridge(
            activity = activity,
            rootViewProvider = { webViewRef },
            stockfishBridge = stockfishBridge,
            billingManager = billingManager,
            onSystemBarThemeChange = onSystemBarThemeChange,
            consumePendingPgnCallback = consumePendingPgn
        )
    }

    DisposableEffect(Unit) {
        onDispose {
            pendingFileCallback?.onReceiveValue(null)
            pendingFileCallback = null
            stockfishBridge.closeAll()
            webViewRef?.destroy()
            webViewRef = null
        }
    }

    // Forward incoming Android shared PGNs straight into Chessux Game Review.
    LaunchedEffect(incomingPgnId) {
        if (incomingPgnId > 0 && incomingPgn.isNotBlank()) {
            val view = webViewRef ?: return@LaunchedEffect
            val quoted = JSONObject.quote(incomingPgn)
            view.post {
                view.evaluateJavascript(
                    "window.__chessuxImportPgn && window.__chessuxImportPgn($quoted);",
                    null
                )
            }
        }
    }

    // Push live Google Play Billing status updates into ProPlanView.
    LaunchedEffect(billingManager, webViewRef) {
        billingManager.entitlement.collectLatest { entitlement ->
            val view = webViewRef ?: return@collectLatest
            val proActive = Entitlements.isProActive(entitlement)
            val statusMsg = JSONObject.quote(billingManager.statusMessage.value.orEmpty())
            view.post {
                view.evaluateJavascript(
                    "window.__chessuxPlayBillingUpdate && window.__chessuxPlayBillingUpdate($proActive,$statusMsg);",
                    null
                )
            }
        }
    }

    LaunchedEffect(billingManager, webViewRef) {
        billingManager.statusMessage.collectLatest { msg ->
            if (msg.isNullOrBlank()) return@collectLatest
            val view = webViewRef ?: return@collectLatest
            val proActive = Entitlements.isProActive(billingManager.entitlement.value)
            val quoted = JSONObject.quote(msg)
            view.post {
                view.evaluateJavascript(
                    "window.__chessuxPlayBillingUpdate && window.__chessuxPlayBillingUpdate($proActive,$quoted);",
                    null
                )
            }
        }
    }

    BackHandler(enabled = true) {
        val view = webViewRef
        if (view != null && view.canGoBack()) {
            view.goBack()
        } else {
            activity.finish()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(canvasColor)
            .windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.ime))
    ) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { _ ->
                createConfiguredWebView(
                    activity = activity,
                    bridge = jsBridge,
                    onReady = { firstPaintReady = true },
                    onLaunchFileChooser = { intent, callback ->
                        pendingFileCallback?.onReceiveValue(null)
                        pendingFileCallback = callback
                        runCatching { fileChooserLauncher.launch(intent) }.onFailure {
                            pendingFileCallback = null
                            callback.onReceiveValue(null)
                            Toast.makeText(
                                activity,
                                "Could not open photo picker.",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                ).also { wv ->
                    webViewRef = wv
                    wv.loadUrl(WebAssetInterceptor.START_URL)
                }
            },
            update = { wv ->
                wv.setBackgroundColor(
                    runCatching { systemBarBgHex.toColorInt() }.getOrElse { 0xFF0A0E17.toInt() }
                )
            }
        )

        AnimatedVisibility(
            visible = !firstPaintReady,
            exit = fadeOut()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFF0A0E17)),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "CHESSUX",
                        color = Color(0xFFD4A442),
                        fontSize = 26.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 4.sp
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    CircularProgressIndicator(
                        modifier = Modifier.size(26.dp),
                        color = Color(0xFFD4A442),
                        strokeWidth = 2.5.dp
                    )
                }
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
private fun createConfiguredWebView(
    activity: Activity,
    bridge: ChessuxWebBridge,
    onReady: () -> Unit,
    onLaunchFileChooser: (intent: Intent, callback: ValueCallback<Array<Uri>>) -> Unit
): WebView {
    val webView = WebView(activity)
    webView.layoutParams = ViewGroup.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.MATCH_PARENT
    )
    webView.setBackgroundColor(0xFF0A0E17.toInt())
    webView.overScrollMode = WebView.OVER_SCROLL_NEVER

    val cookieManager = CookieManager.getInstance()
    cookieManager.setAcceptCookie(true)
    cookieManager.setAcceptThirdPartyCookies(webView, true)

    webView.settings.apply {
        javaScriptEnabled = true
        domStorageEnabled = true
        mediaPlaybackRequiresUserGesture = false
        allowFileAccess = false
        allowContentAccess = true
        useWideViewPort = true
        loadWithOverviewMode = true
        builtInZoomControls = false
        displayZoomControls = false
        setSupportZoom(false)
        mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        cacheMode = WebSettings.LOAD_DEFAULT
    }

    webView.addJavascriptInterface(bridge, "ChessuxAndroid")

    webView.webViewClient = object : WebViewClient() {
        override fun shouldInterceptRequest(
            view: WebView?,
            request: WebResourceRequest?
        ): WebResourceResponse? {
            val url = request?.url?.toString() ?: return null
            return WebAssetInterceptor.intercept(activity.assets, url)
        }

        override fun shouldOverrideUrlLoading(
            view: WebView?,
            request: WebResourceRequest?
        ): Boolean {
            val uri = request?.url ?: return false
            val scheme = uri.scheme?.lowercase() ?: return false
            val host = uri.host?.lowercase().orEmpty()

            // Keep Chessux navigation & Google OAuth redirects inside app where supported.
            if ((scheme == "https" || scheme == "http") &&
                (host == WebAssetInterceptor.CHESSUX_HOST || host == "www.${WebAssetInterceptor.CHESSUX_HOST}")
            ) {
                return false
            }

            // Open mailto:, Google Play Subscriptions, Chess.com, Lichess, etc. externally.
            runCatching {
                val external = Intent(Intent.ACTION_VIEW, uri)
                activity.startActivity(external)
            }
            return true
        }

        override fun onPageFinished(view: WebView?, url: String?) {
            super.onPageFinished(view, url)
            onReady()
        }
    }

    webView.webChromeClient = object : WebChromeClient() {
        override fun onShowFileChooser(
            webView: WebView?,
            filePathCallback: ValueCallback<Array<Uri>>?,
            fileChooserParams: FileChooserParams?
        ): Boolean {
            if (filePathCallback == null) return false
            val pickerIntent = runCatching {
                fileChooserParams?.createIntent()
            }.getOrNull() ?: Intent(Intent.ACTION_GET_CONTENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "image/*"
            }
            onLaunchFileChooser(pickerIntent, filePathCallback)
            return true
        }
    }

    return webView
}
