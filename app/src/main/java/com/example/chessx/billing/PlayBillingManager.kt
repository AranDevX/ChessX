package com.example.chessx.billing

import android.app.Activity
import android.content.Context
import android.util.Log
import androidx.core.content.edit
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import com.example.chessx.core.ProPricingMeta
import com.example.chessx.core.SubscriptionProvider
import com.example.chessx.core.SubscriptionStatus
import com.example.chessx.core.SubscriptionTier
import com.example.chessx.core.UserEntitlement
import com.example.chessx.net.ChessuxCloudClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Production Google Play Billing v7+ (Google Pay) subscription manager for Chessux Android.
 *
 * Manages `chessux_pro_monthly` ($4.99/mo) and `chessux_pro_yearly` ($34.99/yr):
 *   1. Connects cleanly to Google Play Store BillingClient.
 *   2. Queries live subscription ProductDetails & localized regional pricing.
 *   3. Launches the native Google Play / Google Pay checkout sheet (`launchSubscription`).
 *   4. Acknowledges purchases within Play Store's 3-day requirement and posts the
 *      `purchaseToken` to `https://chessux.com/api/billing/google-play/verify` so Pro
 *      unlocks seamlessly across both Android and `chessux.com`.
 */
class PlayBillingManager(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _entitlement = MutableStateFlow(loadInitialEntitlement())
    val entitlement: StateFlow<UserEntitlement> = _entitlement.asStateFlow()

    private val _products = MutableStateFlow<Map<String, ProductDetails>>(emptyMap())
    val products: StateFlow<Map<String, ProductDetails>> = _products.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private val _connected = MutableStateFlow(false)
    val connected: StateFlow<Boolean> = _connected.asStateFlow()

    /** Optional Google ID token when user is signed in for cloud sync to `chessux.com`. */
    @Volatile
    var googleIdToken: String? = null

    private val purchasesUpdatedListener = PurchasesUpdatedListener { billingResult, purchases ->
        when (billingResult.responseCode) {
            BillingClient.BillingResponseCode.OK -> {
                purchases.orEmpty().forEach { handlePurchase(it) }
            }
            BillingClient.BillingResponseCode.USER_CANCELED -> {
                _statusMessage.value = "Checkout canceled — no charge was made."
            }
            else -> {
                _statusMessage.value =
                    "Google Play Billing: ${billingResult.debugMessage.ifBlank { "code ${billingResult.responseCode}" }}"
            }
        }
    }

    private val billingClient: BillingClient = BillingClient.newBuilder(appContext)
        .setListener(purchasesUpdatedListener)
        .enablePendingPurchases(
            PendingPurchasesParams.newBuilder()
                .enableOneTimeProducts()
                .enablePrepaidPlans()
                .build()
        )
        .build()

    fun startConnection() {
        if (billingClient.isReady) {
            querySubscriptions()
            restorePurchases()
            return
        }
        try {
            billingClient.startConnection(object : BillingClientStateListener {
                override fun onBillingSetupFinished(result: BillingResult) {
                    if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                        _connected.value = true
                        querySubscriptions()
                        restorePurchases()
                    } else {
                        _connected.value = false
                        Log.i(TAG, "Play Billing setup unavailable: ${result.responseCode}")
                    }
                }

                override fun onBillingServiceDisconnected() {
                    _connected.value = false
                }
            })
        } catch (error: Exception) {
            Log.w(TAG, "Could not start BillingClient: ${error.message}")
            _connected.value = false
        }
    }

    private fun querySubscriptions() {
        val productList = listOf(
            ProPricingMeta.MONTHLY_PRODUCT_ID,
            ProPricingMeta.YEARLY_PRODUCT_ID
        ).map { id ->
            QueryProductDetailsParams.Product.newBuilder()
                .setProductId(id)
                .setProductType(BillingClient.ProductType.SUBS)
                .build()
        }
        val params = QueryProductDetailsParams.newBuilder()
            .setProductList(productList)
            .build()

        billingClient.queryProductDetailsAsync(params) { result, detailsList ->
            if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                _products.value = detailsList.associateBy { it.productId }
            }
        }
    }

    fun restorePurchases() {
        if (!billingClient.isReady) return
        val params = QueryPurchasesParams.newBuilder()
            .setProductType(BillingClient.ProductType.SUBS)
            .build()
        billingClient.queryPurchasesAsync(params) { result, purchases ->
            if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                val activePurchase = purchases.firstOrNull {
                    it.purchaseState == Purchase.PurchaseState.PURCHASED
                }
                if (activePurchase != null) {
                    handlePurchase(activePurchase)
                }
            }
        }
    }

    /** Launches the native Google Play / Google Pay subscription checkout flow. */
    fun launchSubscription(activity: Activity, productId: String) {
        val details = _products.value[productId]
        val offerToken = details?.subscriptionOfferDetails?.firstOrNull()?.offerToken
        if (details == null || offerToken == null) {
            _statusMessage.value =
                "Google Play SKU '$productId' activates once published to your Play Console test track. " +
                    "Use Early Access Pro Preview below to test every Pro feature right now."
            return
        }

        val productParams = BillingFlowParams.ProductDetailsParams.newBuilder()
            .setProductDetails(details)
            .setOfferToken(offerToken)
            .build()
        val flowParams = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(listOf(productParams))
            .build()

        val result = billingClient.launchBillingFlow(activity, flowParams)
        if (result.responseCode != BillingClient.BillingResponseCode.OK) {
            _statusMessage.value = "Could not open Google Play checkout (code ${result.responseCode})."
        }
    }

    /** Toggles local Early Access Pro preview prior to Play Console launch. */
    fun setEarlyAccessPreview(enabled: Boolean) {
        prefs.edit { putBoolean(KEY_PRO_PREVIEW, enabled) }
        if (_entitlement.value.provider != SubscriptionProvider.GOOGLE_PLAY) {
            _entitlement.value = if (enabled) {
                UserEntitlement(
                    tier = SubscriptionTier.PRO,
                    status = SubscriptionStatus.ACTIVE,
                    provider = SubscriptionProvider.DEV_PREVIEW,
                    autoRenewing = false
                )
            } else {
                UserEntitlement.FREE
            }
        }
    }

    fun isEarlyAccessPreviewEnabled(): Boolean = prefs.getBoolean(KEY_PRO_PREVIEW, false)

    private fun handlePurchase(purchase: Purchase) {
        if (purchase.purchaseState != Purchase.PurchaseState.PURCHASED) return
        val productId = purchase.products.firstOrNull() ?: ProPricingMeta.MONTHLY_PRODUCT_ID

        if (!purchase.isAcknowledged) {
            val ackParams = AcknowledgePurchaseParams.newBuilder()
                .setPurchaseToken(purchase.purchaseToken)
                .build()
            billingClient.acknowledgePurchase(ackParams) { ackResult ->
                if (ackResult.responseCode == BillingClient.BillingResponseCode.OK) {
                    Log.i(TAG, "Acknowledged Play Billing purchase for $productId")
                }
            }
        }

        _entitlement.value = UserEntitlement(
            tier = SubscriptionTier.PRO,
            status = SubscriptionStatus.ACTIVE,
            provider = SubscriptionProvider.GOOGLE_PLAY,
            autoRenewing = purchase.isAutoRenewing
        )
        _statusMessage.value = "Chessux Pro unlocked via Google Play!"

        // Sync verified purchase token to chessux.com Cloudflare D1 backend
        scope.launch {
            val verifyRes = ChessuxCloudClient.verifyGooglePlayPurchase(
                purchaseToken = purchase.purchaseToken,
                productId = productId,
                googleIdToken = googleIdToken
            )
            if (verifyRes.ok && verifyRes.entitlement != null) {
                _entitlement.value = verifyRes.entitlement
            }
        }
    }

    private fun loadInitialEntitlement(): UserEntitlement {
        return if (prefs.getBoolean(KEY_PRO_PREVIEW, false)) {
            UserEntitlement(
                tier = SubscriptionTier.PRO,
                status = SubscriptionStatus.ACTIVE,
                provider = SubscriptionProvider.DEV_PREVIEW,
                autoRenewing = false
            )
        } else {
            UserEntitlement.FREE
        }
    }

    fun destroy() {
        scope.cancel()
        if (billingClient.isReady) {
            billingClient.endConnection()
        }
    }

    companion object {
        private const val TAG = "Chessux/Billing"
        private const val PREFS_NAME = "chessux_billing_prefs"
        private const val KEY_PRO_PREVIEW = "early_access_pro_preview"
    }
}
