package com.example.chessx.web

import android.content.res.AssetManager
import android.webkit.WebResourceResponse
import java.io.ByteArrayInputStream
import java.io.IOException
import java.net.URI
import java.util.Locale

/**
 * Serves the bundled Chessux web production build from `assets/web/` whenever
 * the WebView loads `https://chessux.com/...` — delivering instant offline-first
 * rendering while letting `/api/...` pass straight through to the live
 * Cloudflare D1 backend on the exact same origin (zero CORS issues, same-origin
 * cookies intact).
 */
object WebAssetInterceptor {

    const val CHESSUX_HOST = "chessux.com"
    const val CHESSUX_ORIGIN = "https://chessux.com"
    const val START_URL = "https://chessux.com/"
    private const val ASSET_ROOT = "web"

    private const val UNREGISTER_SW_JS =
        "self.addEventListener('install',function(){self.skipWaiting();});" +
            "self.addEventListener('activate',function(e){e.waitUntil(self.registration.unregister());});"

    /**
     * Pure, Android-free URL resolver for unit testing.
     * Returns the safe relative path under `assets/web/`, or `null` when the
     * request should bypass local assets and hit the live network (for example
     * `/api/...` or external hosts).
     */
    fun resolveWebAssetPath(urlString: String): String? {
        val uri = runCatching { URI(urlString) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase(Locale.US) ?: return null
        if (scheme != "https" && scheme != "http") return null

        val host = uri.host?.lowercase(Locale.US) ?: return null
        if (host != CHESSUX_HOST && host != "www.$CHESSUX_HOST") return null

        val rawPath = uri.path.orEmpty()
        if (rawPath.startsWith("/api/") || rawPath == "/api") return null

        val trimmed = rawPath.trimStart('/')
        if (trimmed.contains("..") || trimmed.contains('\\') || trimmed.contains('\u0000')) {
            return null
        }

        return trimmed.ifEmpty { "index.html" }
    }

    /** Deterministic MIME mapping (including `.wasm` & `.onnx` for API 24+). */
    fun mimeTypeForPath(path: String): String {
        val clean = path.substringBefore('?').substringBefore('#').lowercase(Locale.US)
        return when {
            clean.endsWith(".html") || clean.endsWith(".htm") -> "text/html"
            clean.endsWith(".js") || clean.endsWith(".mjs") -> "application/javascript"
            clean.endsWith(".css") -> "text/css"
            clean.endsWith(".wasm") -> "application/wasm"
            clean.endsWith(".svg") -> "image/svg+xml"
            clean.endsWith(".webp") -> "image/webp"
            clean.endsWith(".png") -> "image/png"
            clean.endsWith(".jpg") || clean.endsWith(".jpeg") -> "image/jpeg"
            clean.endsWith(".gif") -> "image/gif"
            clean.endsWith(".ico") -> "image/x-icon"
            clean.endsWith(".json") || clean.endsWith(".webmanifest") -> "application/json"
            clean.endsWith(".woff2") -> "font/woff2"
            clean.endsWith(".woff") -> "font/woff"
            clean.endsWith(".ttf") -> "font/ttf"
            clean.endsWith(".tsv") -> "text/tab-separated-values"
            clean.endsWith(".txt") -> "text/plain"
            clean.endsWith(".mp3") -> "audio/mpeg"
            clean.endsWith(".wav") -> "audio/wav"
            clean.endsWith(".onnx") || clean.endsWith(".bin") -> "application/octet-stream"
            else -> "application/octet-stream"
        }
    }

    fun isTextMime(mime: String): Boolean {
        return mime.startsWith("text/") ||
            mime == "application/javascript" ||
            mime == "application/json" ||
            mime == "image/svg+xml"
    }

    /**
     * Intercepts `https://chessux.com/...` static assets directly from APK
     * `assets/web/`. Returns `null` for `/api/...` and all third-party origins.
     */
    fun intercept(assets: AssetManager, urlString: String): WebResourceResponse? {
        val relativePath = resolveWebAssetPath(urlString) ?: return null

        // Never let a cached Service Worker shadow fresh APK-bundled assets.
        if (relativePath == "sw.js") {
            return WebResourceResponse(
                "application/javascript",
                "UTF-8",
                200,
                "OK",
                mapOf(
                    "Cache-Control" to "no-store",
                    "Access-Control-Allow-Origin" to CHESSUX_ORIGIN
                ),
                ByteArrayInputStream(UNREGISTER_SW_JS.toByteArray(Charsets.UTF_8))
            )
        }

        val resolved = openAssetOrFallback(assets, relativePath) ?: return null
        val (assetPath, stream) = resolved
        val mime = mimeTypeForPath(assetPath)
        val encoding = if (isTextMime(mime)) "UTF-8" else null
        val headers = mapOf(
            "Access-Control-Allow-Origin" to CHESSUX_ORIGIN,
            "Cache-Control" to if (assetPath == "index.html") "no-cache" else "public, max-age=31536000",
            "X-Chessux-Bundle" to "android-assets"
        )
        return WebResourceResponse(mime, encoding, 200, "OK", headers, stream)
    }

    private fun openAssetOrFallback(
        assets: AssetManager,
        relativePath: String
    ): Pair<String, java.io.InputStream>? {
        return try {
            relativePath to assets.open("$ASSET_ROOT/$relativePath")
        } catch (_: IOException) {
            // SPA clean paths without file extensions resolve to index.html.
            val lastSegment = relativePath.substringAfterLast('/')
            if (!lastSegment.contains('.')) {
                runCatching { "index.html" to assets.open("$ASSET_ROOT/index.html") }.getOrNull()
            } else {
                null
            }
        }
    }
}
