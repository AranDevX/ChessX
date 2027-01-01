package com.example.chessx.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.chessx.billing.PlayBillingManager
import com.example.chessx.core.CoachId
import com.example.chessx.core.Entitlements
import com.example.chessx.core.PlanActivityKind
import com.example.chessx.core.SubscriptionProvider
import com.example.chessx.core.SubscriptionStatus
import com.example.chessx.core.SubscriptionTier
import com.example.chessx.core.TrainingPlanEngine
import com.example.chessx.core.UserEntitlement
import com.example.chessx.pgn.PgnParseResult
import com.example.chessx.pgn.PgnParser
import com.example.chessx.ui.theme.ChessXTheme

private enum class ChessuxTab(val label: String, val glyph: String) {
    REVIEW("Review", "♟"),
    SPRINT("Sprint", "⚡"),
    TRAIN("Train", "⚔"),
    COACH("Coach", "✦"),
    PRO("Pro", "♛")
}

/**
 * Root of the Chessux Android UI.
 *
 * Hosts the 5-tab Chessux workspace (Review / PGN Import, Free Unlimited Puzzle Sprint,
 * Training Arsenal Hub, Stockfish-Grounded AI Super Coach, and Google Play Pro Billing)
 * and switches cleanly to [GameScreen] once a game is loaded or shared from another app.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChessXApp(
    incomingPgn: String,
    incomingPgnId: Int,
    modifier: Modifier = Modifier,
    billingManager: PlayBillingManager? = null
) {
    var activeTab by rememberSaveable { mutableStateOf(ChessuxTab.REVIEW) }
    var pgnText by rememberSaveable { mutableStateOf("") }
    // The PGN currently open on the board screen, or null while on the main shell.
    var loadedPgn by rememberSaveable { mutableStateOf<String?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    // Unified Free/Pro entitlement (backed by Google Play Billing v7+ when attached)
    var localPreview by rememberSaveable {
        mutableStateOf(billingManager?.isEarlyAccessPreviewEnabled() ?: false)
    }
    val billingEntitlement by (billingManager?.entitlement?.collectAsState()
        ?: remember { mutableStateOf(UserEntitlement.FREE) })
    val billingStatus by (billingManager?.statusMessage?.collectAsState()
        ?: remember { mutableStateOf<String?>(null) })

    val effectiveEntitlement = if (billingManager != null) {
        billingEntitlement
    } else if (localPreview) {
        UserEntitlement(
            tier = SubscriptionTier.PRO,
            status = SubscriptionStatus.ACTIVE,
            provider = SubscriptionProvider.DEV_PREVIEW
        )
    } else {
        UserEntitlement.FREE
    }

    var trainingPlan by remember {
        mutableStateOf(
            TrainingPlanEngine.compilePlan(
                coachId = CoachId.SALADIN,
                currentElo = 1200,
                targetElo = 1500,
                minutesPerDay = 15
            )
        )
    }

    // When another app shares a PGN with Chessux, put it in the import text box.
    LaunchedEffect(incomingPgnId) {
        if (incomingPgn.isNotBlank()) {
            pgnText = incomingPgn
            loadedPgn = null
            activeTab = ChessuxTab.REVIEW
            errorMessage = null
        }
    }

    fun openGame(text: String) {
        when (val result = PgnParser.parse(text)) {
            is PgnParseResult.Success -> {
                errorMessage = null
                loadedPgn = text
                trainingPlan = TrainingPlanEngine.recordCompletion(trainingPlan, PlanActivityKind.GAME_REVIEW)
            }
            is PgnParseResult.Failure -> errorMessage = result.message
        }
    }

    val currentPgn = loadedPgn
    if (currentPgn != null) {
        GameScreen(
            pgn = currentPgn,
            onBack = { loadedPgn = null },
            modifier = modifier
        )
        return
    }

    val proActive = Entitlements.isProActive(effectiveEntitlement)

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "CHESSUX",
                            fontWeight = FontWeight.ExtraBold
                        )
                        if (proActive) {
                            Text(
                                text = "PRO",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            )
        },
        bottomBar = {
            NavigationBar {
                ChessuxTab.entries.forEach { tab ->
                    NavigationBarItem(
                        selected = activeTab == tab,
                        onClick = { activeTab = tab },
                        icon = { Text(tab.glyph) },
                        label = { Text(tab.label) }
                    )
                }
            }
        }
    ) { innerPadding ->
        val contentModifier = Modifier.padding(innerPadding)
        when (activeTab) {
            ChessuxTab.REVIEW -> ReviewImportContent(
                pgnText = pgnText,
                errorMessage = errorMessage,
                onPgnTextChange = {
                    pgnText = it
                    if (errorMessage != null) errorMessage = null
                },
                onLoadClick = { openGame(pgnText) },
                onClearClick = {
                    pgnText = ""
                    errorMessage = null
                },
                onSampleClick = {
                    pgnText = SAMPLE_PGN
                    openGame(SAMPLE_PGN)
                },
                onOpenGame = { text -> openGame(text) },
                onOpenSprint = { activeTab = ChessuxTab.SPRINT },
                modifier = contentModifier
            )

            ChessuxTab.SPRINT -> PuzzleSprintScreen(
                onSprintCompleted = {
                    trainingPlan = TrainingPlanEngine.recordCompletion(
                        trainingPlan,
                        PlanActivityKind.PUZZLE_SPRINT
                    )
                },
                modifier = contentModifier
            )

            ChessuxTab.TRAIN -> TrainingHubScreen(
                entitlement = effectiveEntitlement,
                plan = trainingPlan,
                onUpdatePlan = { trainingPlan = it },
                onOpenPro = { activeTab = ChessuxTab.PRO },
                modifier = contentModifier
            )

            ChessuxTab.COACH -> AiCoachScreen(
                entitlement = effectiveEntitlement,
                modifier = contentModifier
            )

            ChessuxTab.PRO -> ProUpgradeScreen(
                entitlement = effectiveEntitlement,
                statusMessage = billingStatus,
                earlyAccessEnabled = localPreview,
                onSubscribeProduct = { activity, productId ->
                    billingManager?.launchSubscription(activity, productId)
                },
                onRestorePurchases = { billingManager?.restorePurchases() },
                onToggleEarlyAccess = { enabled ->
                    localPreview = enabled
                    billingManager?.setEarlyAccessPreview(enabled)
                },
                modifier = contentModifier
            )
        }
    }
}

/** The Review & PGN import home tab: Chess.com import, PGN paste, sample game, and Free Sprint jump. */
@Composable
private fun ReviewImportContent(
    pgnText: String,
    errorMessage: String?,
    onPgnTextChange: (String) -> Unit,
    onLoadClick: () -> Unit,
    onClearClick: () -> Unit,
    onSampleClick: () -> Unit,
    onOpenGame: (String) -> Unit,
    onOpenSprint: () -> Unit,
    modifier: Modifier = Modifier
) {
    val focusManager = LocalFocusManager.current

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Free Unlimited Puzzle Sprint",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Train 3-Min Blitz, 5-Min Classic, and Survival tactics offline anytime — plus local Stockfish 19 Game Review.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Button(
                    onClick = onOpenSprint,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Launch Puzzle Sprint")
                }
            }
        }

        ChessComCard(onOpenGame = onOpenGame)

        Text(
            text = "Paste a PGN game",
            style = MaterialTheme.typography.titleMedium
        )

        OutlinedTextField(
            value = pgnText,
            onValueChange = onPgnTextChange,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 140.dp),
            minLines = 6,
            maxLines = 12,
            placeholder = {
                Text("Example:\n[White \"Paul Morphy\"]\n[Black \"Duke Karl\"]\n\n1. e4 e5 2. Nf3 Nc6 1-0")
            },
            textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace)
        )

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    focusManager.clearFocus()
                    onLoadClick()
                },
                enabled = pgnText.isNotBlank(),
                modifier = Modifier.weight(1f)
            ) {
                Text("Review PGN")
            }

            OutlinedButton(
                onClick = {
                    focusManager.clearFocus()
                    onClearClick()
                },
                enabled = pgnText.isNotEmpty()
            ) {
                Text("Clear")
            }
        }

        TextButton(
            onClick = {
                focusManager.clearFocus()
                onSampleClick()
            }
        ) {
            Text("Try a sample game")
        }

        if (errorMessage != null) {
            ErrorCard(message = errorMessage)
        } else {
            Text(
                text = "Tip: share any PGN from Chess.com or open a .pgn file directly with Chessux.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun ErrorCard(message: String) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer
        )
    ) {
        Text(
            text = message,
            modifier = Modifier.padding(16.dp),
            color = MaterialTheme.colorScheme.onErrorContainer,
            style = MaterialTheme.typography.bodyMedium
        )
    }
}

/** A short, well-known game so the app can be tested without a real PGN file. */
private const val SAMPLE_PGN = """
[Event "Paris"]
[Site "Paris FRA"]
[Date "1858.??.??"]
[White "Paul Morphy"]
[Black "Duke Karl / Count Isouard"]
[Result "1-0"]

1.e4 e5 2.Nf3 d6 3.d4 Bg4 4.dxe5 Bxf3 5.Qxf3 dxe5 6.Bc4 Nf6 7.Qb3 Qe7
8.Nc3 c6 9.Bg5 b5 10.Nxb5 cxb5 11.Bxb5+ Nbd7 12.O-O-O Rd8 13.Rxd7 Rxd7
14.Rd1 Qe6 15.Bxd7+ Nxd7 16.Qb8+ Nxb8 17.Rd8# 1-0
"""

@Preview(showBackground = true)
@Composable
private fun ChessXAppPreview() {
    ChessXTheme {
        ChessXApp(incomingPgn = "", incomingPgnId = 0)
    }
}
