package com.example.chessx.net

import com.example.chessx.core.SubscriptionProvider
import com.example.chessx.core.SubscriptionStatus
import com.example.chessx.core.SubscriptionTier
import com.example.chessx.core.UserEntitlement
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * Lightweight zero-dependency HTTPS client talking directly to Chessux's live
 * Cloudflare Pages & D1 endpoints on `https://chessux.com`.
 *
 * Shares the exact same `user_subscriptions`, `user_sprint_stats`, and
 * `ai_usage_ledger` Cloudflare D1 tables as the web app so Android Google Play
 * Billing (Google Pay) purchases unlock Pro on BOTH Android and Web!
 */
object ChessuxCloudClient {

    const val BASE_URL = "https://chessux.com"
    const val PRIVACY_URL = "$BASE_URL/privacy"
    const val TERMS_URL = "$BASE_URL/#/terms"
    const val DELETE_ACCOUNT_URL = "$BASE_URL/delete-account"
    const val PLAY_SUBSCRIPTIONS_URL = "https://play.google.com/store/account/subscriptions"

    private const val CONNECT_TIMEOUT_MS = 8_000
    private const val READ_TIMEOUT_MS = 12_000

    data class VerifyResult(
        val ok: Boolean,
        val entitlement: UserEntitlement? = null,
        val error: String? = null
    )

    /**
     * Sends a Google Play Billing `purchaseToken` + `productId` to
     * `POST /api/billing/google-play/verify` for server-side Google Play API
     * verification and unified D1 persistence.
     */
    fun verifyGooglePlayPurchase(
        purchaseToken: String,
        productId: String,
        googleIdToken: String?
    ): VerifyResult {
        if (googleIdToken.isNullOrBlank()) {
            return VerifyResult(ok = false, error = "Sign in with Google to sync Pro across devices.")
        }
        val body = """{"purchaseToken":"${escapeJson(purchaseToken)}","productId":"${escapeJson(productId)}"}"""
        return try {
            val (code, text) = postJson("$BASE_URL/api/billing/google-play/verify", body, googleIdToken)
            val json = JsonValue.parse(text)?.asObj()
            if (code in 200..299 && json?.get("ok") == JsonValue.Bool(true)) {
                VerifyResult(ok = true, entitlement = parseEntitlement(json["entitlement"]?.asObj()))
            } else {
                VerifyResult(
                    ok = false,
                    error = json?.get("error")?.asString() ?: "Server returned HTTP $code"
                )
            }
        } catch (error: IOException) {
            VerifyResult(ok = false, error = error.message ?: "Network error verifying purchase")
        }
    }

    /** Reads the user's unified Free/Pro entitlement from `GET /api/billing/entitlements`. */
    fun fetchCloudEntitlement(googleIdToken: String?): UserEntitlement? {
        if (googleIdToken.isNullOrBlank()) return null
        return try {
            val (code, text) = getJson("$BASE_URL/api/billing/entitlements", googleIdToken)
            if (code !in 200..299) return null
            val json = JsonValue.parse(text)?.asObj() ?: return null
            if (json["ok"] != JsonValue.Bool(true)) return null
            parseEntitlement(json["entitlement"]?.asObj())
        } catch (_: IOException) {
            null
        }
    }

    /** Requests server-grounded AI coaching from `POST /api/coach/chat` when signed in. */
    fun askCloudCoach(
        fen: String,
        personaId: String,
        question: String,
        googleIdToken: String?,
        proPreview: Boolean
    ): String? {
        if (googleIdToken.isNullOrBlank()) return null
        val body = buildString {
            append("""{"fen":"${escapeJson(fen)}",""")
            append(""" "persona":"${escapeJson(personaId)}",""")
            append(""" "userQuestion":"${escapeJson(question)}"}""")
        }
        return try {
            val extra = if (proPreview) mapOf("X-Chessux-Pro-Preview" to "1") else emptyMap()
            val (code, text) = postJson("$BASE_URL/api/coach/chat", body, googleIdToken, extra)
            if (code !in 200..299) return null
            val json = JsonValue.parse(text)?.asObj() ?: return null
            if (json["ok"] != JsonValue.Bool(true)) return null
            json["reply"]?.asString()
        } catch (_: IOException) {
            null
        }
    }

    internal fun parseEntitlement(obj: JsonValue.Obj?): UserEntitlement {
        if (obj == null) return UserEntitlement.FREE
        val tier = if (obj["tier"]?.asString() == "pro") SubscriptionTier.PRO else SubscriptionTier.FREE
        val status = when (obj["status"]?.asString()) {
            "active" -> SubscriptionStatus.ACTIVE
            "trialing" -> SubscriptionStatus.TRIALING
            "past_due" -> SubscriptionStatus.PAST_DUE
            "canceled" -> SubscriptionStatus.CANCELED
            else -> SubscriptionStatus.NONE
        }
        val provider = when (obj["provider"]?.asString()) {
            "google_play" -> SubscriptionProvider.GOOGLE_PLAY
            "stripe" -> SubscriptionProvider.STRIPE
            "paddle" -> SubscriptionProvider.PADDLE
            "dev_preview" -> SubscriptionProvider.DEV_PREVIEW
            else -> SubscriptionProvider.NONE
        }
        val autoRenew = obj["autoRenewing"] == JsonValue.Bool(true)
        return UserEntitlement(
            tier = tier,
            status = status,
            provider = provider,
            currentPeriodEndMs = null,
            autoRenewing = autoRenew
        )
    }

    private fun getJson(urlString: String, bearerToken: String): Pair<Int, String> {
        val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Authorization", "Bearer $bearerToken")
        }
        return readConnection(conn)
    }

    private fun postJson(
        urlString: String,
        jsonBody: String,
        bearerToken: String,
        extraHeaders: Map<String, String> = emptyMap()
    ): Pair<Int, String> {
        val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("Authorization", "Bearer $bearerToken")
            for ((k, v) in extraHeaders) setRequestProperty(k, v)
        }
        conn.outputStream.use { it.write(jsonBody.toByteArray(Charsets.UTF_8)) }
        return readConnection(conn)
    }

    private fun readConnection(conn: HttpURLConnection): Pair<Int, String> {
        return try {
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            code to text
        } finally {
            conn.disconnect()
        }
    }

    internal fun escapeJson(raw: String): String = buildString(raw.length + 8) {
        for (ch in raw) {
            when (ch) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> append(ch)
            }
        }
    }
}
