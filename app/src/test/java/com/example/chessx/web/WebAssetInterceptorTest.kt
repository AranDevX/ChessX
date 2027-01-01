package com.example.chessx.web

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WebAssetInterceptorTest {

    @Test
    fun resolvesRootAndStaticAssetsOnChessuxOrigin() {
        assertEquals("index.html", WebAssetInterceptor.resolveWebAssetPath("https://chessux.com/"))
        assertEquals("index.html", WebAssetInterceptor.resolveWebAssetPath("https://chessux.com"))
        assertEquals(
            "assets/index-abc.js",
            WebAssetInterceptor.resolveWebAssetPath("https://chessux.com/assets/index-abc.js")
        )
        assertEquals(
            "themes/04b.css",
            WebAssetInterceptor.resolveWebAssetPath("https://www.chessux.com/themes/04b.css?v=25")
        )
    }

    @Test
    fun bypassesApiRoutesExternalHostsAndPathTraversal() {
        assertNull(WebAssetInterceptor.resolveWebAssetPath("https://chessux.com/api/gym-leaderboard"))
        assertNull(WebAssetInterceptor.resolveWebAssetPath("https://chessux.com/api/billing/entitlements"))
        assertNull(WebAssetInterceptor.resolveWebAssetPath("https://api.chess.com/pub/player/hikaru"))
        assertNull(WebAssetInterceptor.resolveWebAssetPath("https://chessux.com/../secret.txt"))
        assertNull(WebAssetInterceptor.resolveWebAssetPath("file:///etc/passwd"))
    }

    @Test
    fun mapsWebAssemblyOnnxAndStandardWebMimeTypesAccurately() {
        assertEquals("application/wasm", WebAssetInterceptor.mimeTypeForPath("stockfish/sf.wasm"))
        assertEquals("application/javascript", WebAssetInterceptor.mimeTypeForPath("assets/app.js"))
        assertEquals("text/css", WebAssetInterceptor.mimeTypeForPath("themes/base.css?v=25"))
        assertEquals("image/webp", WebAssetInterceptor.mimeTypeForPath("chessux-logo.webp"))
        assertEquals("application/json", WebAssetInterceptor.mimeTypeForPath("manifest.webmanifest"))
        assertEquals("application/octet-stream", WebAssetInterceptor.mimeTypeForPath("vendor/fenshot/chess-tiles-v2.onnx"))
        assertTrue(WebAssetInterceptor.isTextMime("application/javascript"))
        assertFalse(WebAssetInterceptor.isTextMime("application/wasm"))
    }
}
