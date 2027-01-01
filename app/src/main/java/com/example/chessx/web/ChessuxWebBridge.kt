package com.example.chessx.web

import android.app.Activity
import android.content.Intent
import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import android.webkit.JavascriptInterface
import com.example.chessx.billing.PlayBillingManager
import com.example.chessx.core.Entitlements

/**
 * `@JavascriptInterface` exposed to Chessux WebView as `window.ChessuxAndroid`.
 *
 * Bridges tactile Android haptics, 15-theme system bar tints, native ARM64
 * Stockfish 19 UCI workers, Google Play Billing v7 checkout, native Android
 * Share sheets, and incoming `.pgn` shares.
 */
class ChessuxWebBridge(
    private val activity: Activity,
    private val rootViewProvider: () -> View?,
    private val stockfishBridge: NativeStockfishBridge,
    private val billingManager: PlayBillingManager,
    private val onSystemBarThemeChange: (isLight: Boolean, bgHex: String) -> Unit,
    private val consumePendingPgnCallback: () -> String
) {

    @JavascriptInterface
    fun haptic(kind: String?) {
        val view = rootViewProvider() ?: return
        view.post {
            val constant = when (kind) {
                "success" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    HapticFeedbackConstants.CONFIRM
                } else {
                    HapticFeedbackConstants.KEYBOARD_TAP
                }
                "error" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    HapticFeedbackConstants.REJECT
                } else {
                    HapticFeedbackConstants.LONG_PRESS
                }
                else -> HapticFeedbackConstants.KEYBOARD_TAP
            }
            view.performHapticFeedback(constant)
        }
    }

    @JavascriptInterface
    fun setSystemBarTheme(mode: String?, bgHex: String?) {
        val isLight = mode.equals("light", ignoreCase = true)
        val safeHex = bgHex?.takeIf { it.startsWith("#") && (it.length == 7 || it.length == 4) }
            ?: if (isLight) "#F2ECE0" else "#0A0E17"
        activity.runOnUiThread {
            onSystemBarThemeChange(isLight, safeHex)
        }
    }

    @JavascriptInterface
    fun hasNativeStockfish(): Boolean = stockfishBridge.isAvailable()

    @JavascriptInterface
    fun createUciEngine(engineId: String?): Boolean {
        if (engineId.isNullOrBlank()) return false
        return stockfishBridge.createEngine(engineId)
    }

    @JavascriptInterface
    fun sendUciCommand(engineId: String?, command: String?) {
        if (engineId.isNullOrBlank() || command.isNullOrBlank()) return
        stockfishBridge.sendCommand(engineId, command)
    }

    @JavascriptInterface
    fun closeUciEngine(engineId: String?) {
        if (engineId.isNullOrBlank()) return
        stockfishBridge.closeEngine(engineId)
    }

    @JavascriptInterface
    fun launchPlaySubscription(productId: String?) {
        if (productId.isNullOrBlank()) return
        activity.runOnUiThread {
            billingManager.launchSubscription(activity, productId)
        }
    }

    @JavascriptInterface
    fun restorePlayPurchases() {
        activity.runOnUiThread {
            billingManager.restorePurchases()
        }
    }

    @JavascriptInterface
    fun isPlayProActive(): Boolean {
        return Entitlements.isProActive(billingManager.entitlement.value)
    }

    @JavascriptInterface
    fun shareText(title: String?, text: String?) {
        val body = text?.trim().orEmpty()
        if (body.isEmpty()) return
        activity.runOnUiThread {
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, title?.ifBlank { "Chessux" } ?: "Chessux")
                putExtra(Intent.EXTRA_TEXT, body)
            }
            val chooser = Intent.createChooser(sendIntent, title?.ifBlank { "Share from Chessux" } ?: "Share from Chessux")
            runCatching { activity.startActivity(chooser) }
        }
    }

    @JavascriptInterface
    fun consumePendingPgn(): String = consumePendingPgnCallback()
}
