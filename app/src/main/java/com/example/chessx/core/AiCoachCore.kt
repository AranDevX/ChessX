package com.example.chessx.core

import com.example.chessx.chess.Color
import com.example.chessx.chess.Move
import com.example.chessx.chess.PieceType
import com.example.chessx.chess.Position
import com.example.chessx.chess.San
import com.example.chessx.chess.Squares
import kotlin.math.abs

/**
 * 1:1 Kotlin parity port of Horizon 4 (`web/src/core/aiCoachPacket.ts` & `aiMoveVerifier.ts`).
 *
 * Guarantees ZERO hallucinated clickable moves on Android by verifying every SAN
 * mention natively with [Position.fromFen] + [San.parse] before producing UI chips!
 */
enum class CoachPersona(val id: String, val displayName: String, val roleTitle: String) {
    SALADIN("saladin", "Salahuddin (Saladin)", "Grand Strategist"),
    NAPOLEON("napoleon", "Napoleon Bonaparte", "Master Tactician"),
    HANNIBAL("hannibal", "Hannibal Barca", "Bold Innovator"),
    NEUTRAL_GM("neutral_gm", "Grandmaster Coach", "Objective Analyst")
}

data class VerifiedMoveChip(
    val san: String,
    val move: Move,
    val fenBefore: String,
    val fenAfter: String
)

sealed interface VerifiedTextSegment {
    data class Plain(val text: String) : VerifiedTextSegment
    data class MoveToken(val text: String, val chip: VerifiedMoveChip) : VerifiedTextSegment
}

data class MoveVerificationResult(
    val verifiedMoves: List<VerifiedMoveChip>,
    val rejectedTokens: List<String>,
    val segments: List<VerifiedTextSegment>
)

data class GroundedCoachPacket(
    val persona: CoachPersona,
    val fen: String,
    val sideToMove: Color,
    val materialSummary: String,
    val bestMoveSan: String?,
    val evalText: String,
    val userQuestion: String
)

object AiCoachCore {

    private val SAN_TOKEN_REGEX = Regex(
        "(?<![A-Za-z0-9_])(O-O-O|O-O|[KQRBN][a-h]?[1-8]?x?[a-h][1-8](?:=[QRBN])?[+#]?|[a-h]x[a-h][1-8](?:=[QRBN])?[+#]?|[a-h][1-8](?:=[QRBN])?[+#]?)(?![A-Za-z0-9_])"
    )
    private val DECIMAL_REGEX = Regex("[+-]?\\d+\\.\\d+")
    private val MOVE_NUM_REGEX = Regex("\\d+\\.\\s*$")
    private val NON_MOVE_SQUARES = setOf("a1", "a2", "a3", "a4", "b1", "b2", "c1", "d1", "e1", "f1", "g1", "h1")

    fun materialSummary(position: Position): String {
        var white = 0
        var black = 0
        for (sq in 0 until 64) {
            val piece = position.pieceAt(sq) ?: continue
            val value = when (piece.type) {
                PieceType.PAWN -> 100
                PieceType.KNIGHT -> 300
                PieceType.BISHOP -> 320
                PieceType.ROOK -> 500
                PieceType.QUEEN -> 900
                PieceType.KING -> 0
            }
            if (piece.color == Color.WHITE) white += value else black += value
        }
        val diff = white - black
        if (abs(diff) < 50) return "Material is roughly equal."
        val pawns = String.format(java.util.Locale.US, "%.1f", abs(diff) / 100.0).removeSuffix(".0")
        return if (diff > 0) "White leads by ~$pawns pawns." else "Black leads by ~$pawns pawns."
    }

    fun formatEval(whiteCp: Int, mateIn: Int? = null): String {
        if (mateIn != null) return if (mateIn > 0) "M$mateIn" else "-M${abs(mateIn)}"
        val score = whiteCp / 100.0
        val prefix = if (score > 0.05) "+" else ""
        return prefix + String.format(java.util.Locale.US, "%.1f", score)
    }

    fun buildPacket(
        persona: CoachPersona,
        fen: String,
        bestMove: Move?,
        whiteCp: Int,
        mateIn: Int? = null,
        userQuestion: String = ""
    ): GroundedCoachPacket {
        val pos = Position.fromFen(fen) ?: Position.INITIAL
        val bestSan = bestMove?.let { San.toSan(pos, it) }
        return GroundedCoachPacket(
            persona = persona,
            fen = pos.toFen(),
            sideToMove = pos.sideToMove,
            materialSummary = materialSummary(pos),
            bestMoveSan = bestSan,
            evalText = formatEval(whiteCp, mateIn),
            userQuestion = userQuestion.trim().take(400)
        )
    }

    fun synthesizeEngineGroundedCoaching(packet: GroundedCoachPacket): String {
        val side = packet.sideToMove.displayName
        val intro = "${packet.persona.displayName} (${packet.persona.roleTitle}):"
        val plan = if (packet.bestMoveSan != null) {
            "For $side here, ${packet.bestMoveSan} is Stockfish 19's verified top move (${packet.evalText}). Tap ${packet.bestMoveSan} below to preview it directly on the board."
        } else {
            "$side to move (eval ${packet.evalText})."
        }
        val habit = when (packet.persona) {
            CoachPersona.NAPOLEON -> "Seize initiative and check every forcing check and capture first."
            CoachPersona.HANNIBAL -> "Look for active counterplay and asymmetric imbalances before retreating."
            CoachPersona.NEUTRAL_GM -> "Prioritize piece coordination, king safety, and clean calculation."
            CoachPersona.SALADIN -> "Stay patient, guard every loose piece, and convert advantages calmly."
        }
        return "$intro\n\n$plan ${packet.materialSummary}\n\n$habit"
    }

    /**
     * Mathematically verifies every SAN move token in [text] against [baseFen]
     * (supporting both direct moves from [baseFen] and multi-move continuations).
     */
    fun extractAndVerifySanMoves(text: String, baseFen: String): MoveVerificationResult {
        val basePos = Position.fromFen(baseFen)
            ?: return MoveVerificationResult(
                verifiedMoves = emptyList(),
                rejectedTokens = emptyList(),
                segments = if (text.isNotEmpty()) listOf(VerifiedTextSegment.Plain(text)) else emptyList()
            )

        val segments = mutableListOf<VerifiedTextSegment>()
        val verifiedMap = LinkedHashMap<String, VerifiedMoveChip>()
        val rejected = mutableListOf<String>()

        var lastIndex = 0
        var continuationPos: Position? = null

        for (match in SAN_TOKEN_REGEX.findAll(text)) {
            val token = match.groupValues[1]
            val start = match.range.first
            val end = match.range.last + 1

            val gap = text.substring(lastIndex, start)
            val cleanedGap = gap
                .replace(DECIMAL_REGEX, "")
                .replace(MOVE_NUM_REGEX, "")
                .replace("...", "")
            if (cleanedGap.any { it == '.' || it == '\n' || it == '!' || it == '?' }) {
                continuationPos = null
            }

            var chip = tryApplySan(basePos, token)
            if (chip == null && continuationPos != null) {
                chip = tryApplySan(continuationPos, token)
            }

            if (chip != null) {
                if (start > lastIndex) {
                    segments += VerifiedTextSegment.Plain(text.substring(lastIndex, start))
                }
                segments += VerifiedTextSegment.MoveToken(token, chip)
                val key = "${chip.fenBefore}|${Squares.name(chip.move.from)}${Squares.name(chip.move.to)}"
                verifiedMap.putIfAbsent(key, chip)
                continuationPos = Position.fromFen(chip.fenAfter)
                lastIndex = end
            } else {
                val looksExplicit = token == "O-O" || token == "O-O-O" ||
                    token.firstOrNull()?.let { it in "KQRBN" } == true ||
                    'x' in token || '=' in token
                if (looksExplicit && token.lowercase() !in NON_MOVE_SQUARES) {
                    rejected += token
                }
                continuationPos = null
            }
        }

        if (lastIndex < text.length) {
            segments += VerifiedTextSegment.Plain(text.substring(lastIndex))
        }

        return MoveVerificationResult(
            verifiedMoves = verifiedMap.values.toList(),
            rejectedTokens = rejected,
            segments = segments
        )
    }

    private fun tryApplySan(position: Position, rawSan: String): VerifiedMoveChip? {
        val cleaned = rawSan.trimEnd('!', '?').trim()
        if (cleaned.isEmpty()) return null
        val move = San.parse(position, cleaned) ?: return null
        val san = San.toSan(position, move)
        val after = position.apply(move)
        return VerifiedMoveChip(
            san = san,
            move = move,
            fenBefore = position.toFen(),
            fenAfter = after.toFen()
        )
    }
}
