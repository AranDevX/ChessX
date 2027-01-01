package com.example.chessx.ui

import android.app.Activity
import android.content.Intent
import androidx.core.net.toUri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.chessx.core.Entitlements
import com.example.chessx.core.ProPricingMeta
import com.example.chessx.core.SubscriptionProvider
import com.example.chessx.core.UserEntitlement
import com.example.chessx.net.ChessuxCloudClient

/**
 * Native Android Chessux Pro Upgrade & Google Play Billing (Google Pay) Screen (Horizon 5.2).
 *
 * Strictly Google Play Store compliant: transparent auto-renewal & cancellation
 * disclosure, real `chessux_pro_monthly` / `chessux_pro_yearly` SKU triggers,
 * Manage in Google Play button, and direct Privacy / Terms / Delete Account links.
 */
@Composable
fun ProUpgradeScreen(
    entitlement: UserEntitlement,
    statusMessage: String?,
    earlyAccessEnabled: Boolean,
    onSubscribeProduct: (activity: Activity, productId: String) -> Unit,
    onRestorePurchases: () -> Unit,
    onToggleEarlyAccess: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val activity = context as? Activity
    var yearlySelected by remember { mutableStateOf(true) }
    val proActive = Entitlements.isProActive(entitlement)
    val selectedProductId = if (yearlySelected) {
        ProPricingMeta.YEARLY_PRODUCT_ID
    } else {
        ProPricingMeta.MONTHLY_PRODUCT_ID
    }

    fun openExternalUrl(url: String) {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Chessux Pro",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = "Puzzle Sprint stays unlimited and free forever. Subscribe once via Google Play (Google Pay) to unlock Pro across Android and chessux.com.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = yearlySelected,
                onClick = { yearlySelected = true },
                label = { Text("Yearly · Save ${ProPricingMeta.YEARLY_SAVINGS_PCT}%") }
            )
            FilterChip(
                selected = !yearlySelected,
                onClick = { yearlySelected = false },
                label = { Text("Monthly") }
            )
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = if (yearlySelected) {
                        "${ProPricingMeta.YEARLY_DISPLAY_USD} (${ProPricingMeta.YEARLY_MONTHLY_EQUIV_USD})"
                    } else {
                        ProPricingMeta.MONTHLY_DISPLAY_USD
                    },
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = when {
                        proActive && entitlement.provider == SubscriptionProvider.GOOGLE_PLAY ->
                            "Active via Google Play · Synced to chessux.com"
                        proActive ->
                            "Early Access Pro Preview Active"
                        else ->
                            "SKU: $selectedProductId · Billed securely via Google Play / Google Pay"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.secondary
                )

                if (entitlement.provider == SubscriptionProvider.GOOGLE_PLAY && proActive) {
                    Button(
                        onClick = { openExternalUrl(ChessuxCloudClient.PLAY_SUBSCRIPTIONS_URL) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Manage in Google Play")
                    }
                } else {
                    Button(
                        onClick = {
                            if (activity != null) {
                                onSubscribeProduct(activity, selectedProductId)
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Subscribe with Google Pay")
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = onRestorePurchases,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Restore")
                    }
                    OutlinedButton(
                        onClick = { onToggleEarlyAccess(!earlyAccessEnabled) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(if (earlyAccessEnabled) "Exit Preview" else "Preview Pro")
                    }
                }

                if (!statusMessage.isNullOrBlank()) {
                    Text(
                        text = statusMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        Text(
            text = "Free vs Pro Comparison",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )

        ProPricingMeta.COMPARISON_ROWS.forEach { row ->
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = if (row.highlight) {
                        MaterialTheme.colorScheme.surface
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant
                    }
                )
            ) {
                Column(
                    modifier = Modifier.padding(11.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = row.feature,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Free: ${row.freeValue}  ·  Pro: ${row.proValue}",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (row.highlight) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        Text(
            text = "Subscriptions renew automatically through Google Play unless canceled at least 24 hours before the end of the current period. Manage or cancel anytime in Google Play.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TextButton(onClick = { openExternalUrl(ChessuxCloudClient.PRIVACY_URL) }) {
                Text("Privacy")
            }
            TextButton(onClick = { openExternalUrl(ChessuxCloudClient.TERMS_URL) }) {
                Text("Terms")
            }
            TextButton(onClick = { openExternalUrl(ChessuxCloudClient.DELETE_ACCOUNT_URL) }) {
                Text("Delete Account")
            }
        }
    }
}
