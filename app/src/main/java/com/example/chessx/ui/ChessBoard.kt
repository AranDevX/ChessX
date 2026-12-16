package com.example.chessx.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.chessx.chess.Color as ChessColor
import com.example.chessx.chess.Move
import com.example.chessx.chess.MoveGenerator
import com.example.chessx.chess.Piece
import com.example.chessx.chess.PieceType
import com.example.chessx.chess.Position
import com.example.chessx.chess.Squares
import com.example.chessx.ui.theme.ChessXTheme
import kotlin.math.hypot

private val LightSquare = ComposeColor(0xFFF0D9B5)
private val DarkSquare = ComposeColor(0xFFB58863)
private val SelectedTint = ComposeColor(0xFFF5F36B)
private val LastMoveTint = ComposeColor(0x80FFE066)
private val CheckTint = ComposeColor(0xB3FF5252)

// The engine's suggestion is drawn as a translucent blue "shadow" arrow.
private val BestMoveTint = ComposeColor(0x4D2F9BFF)
private val BestMoveArrow = ComposeColor(0xB31E88E5)
private val WhitePiece = ComposeColor.White
private val BlackPiece = ComposeColor(0xFF1B1B1B)
private val LabelOnLight = ComposeColor(0xFF8A6A48)
private val LabelOnDark = ComposeColor(0xFFF6E7CE)

/** The Unicode chess symbol for a piece type, e.g. KING -> "♚". */
fun pieceGlyph(type: PieceType): String = when (type) {
    PieceType.KING -> "\u265A"
    PieceType.QUEEN -> "\u265B"
    PieceType.ROOK -> "\u265C"
    PieceType.BISHOP -> "\u265D"
    PieceType.KNIGHT -> "\u265E"
    PieceType.PAWN -> "\u265F"
}

/**
 * Draws a chess board for [position] and reports taps through [onSquareClick].
 *
 * [legalMoves] are the moves of the currently selected piece; their target
 * squares get a dot (quiet move) or a ring (capture).
 * [lastMove] squares are highlighted, and [checkSquare] (the king in check)
 * is tinted red.
 * [bestMove] (the engine's suggestion for the side to move, when known) gets
 * a translucent blue arrow from its start square to its target square.
 */
@Composable
fun ChessBoard(
    position: Position,
    selectedSquare: Int?,
    legalMoves: List<Move>,
    lastMove: Move?,
    checkSquare: Int?,
    flipped: Boolean,
    onSquareClick: (Int) -> Unit,
    modifier: Modifier = Modifier,
    bestMove: Move? = null
) {
    BoxWithConstraints(
        modifier = modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(8.dp))
    ) {
        val squareSize = maxWidth / 8
        val density = LocalDensity.current
        val pieceFontSize = with(density) { (squareSize * 0.74f).toSp() }
        val labelFontSize = with(density) { (squareSize * 0.17f).toSp() }

        Column(modifier = Modifier.fillMaxSize()) {
            for (visualRow in 0 until 8) {
                Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    for (visualCol in 0 until 8) {
                        // Map the visual grid position to a real board square.
                        val file = if (flipped) 7 - visualCol else visualCol
                        val rank = if (flipped) visualRow else 7 - visualRow
                        val square = Squares.of(file, rank)

                        val piece = position.pieceAt(square)
                        val isLight = Squares.isLight(square)
                        val baseColor = if (isLight) LightSquare else DarkSquare

                        val isSelected = selectedSquare == square
                        val isLastMoveSquare = lastMove != null && (lastMove.from == square || lastMove.to == square)
                        val isBestMoveSquare = bestMove != null &&
                            (bestMove.from == square || bestMove.to == square)
                        val isCheckSquare = checkSquare == square
                        val target = legalMoves.firstOrNull { it.to == square }
                        val isCaptureTarget = target != null &&
                            (position.pieceAt(square) != null || target.isEnPassant)

                        val tint = when {
                            isCheckSquare -> CheckTint
                            isSelected -> SelectedTint
                            isBestMoveSquare -> BestMoveTint
                            isLastMoveSquare -> LastMoveTint
                            else -> null
                        }

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .background(baseColor)
                                .then(if (tint != null) Modifier.background(tint) else Modifier)
                                .clickable { onSquareClick(square) }
                                .semantics { contentDescription = describeSquare(square, piece) },
                            contentAlignment = Alignment.Center
                        ) {
                            if (piece != null) {
                                Text(
                                    text = pieceGlyph(piece.type),
                                    fontSize = pieceFontSize,
                                    style = TextStyle(
                                        color = if (piece.color == ChessColor.WHITE) WhitePiece else BlackPiece,
                                        shadow = if (piece.color == ChessColor.WHITE) {
                                            Shadow(
                                                color = ComposeColor(0x99000000),
                                                offset = Offset(1.5f, 2f),
                                                blurRadius = 2f
                                            )
                                        } else {
                                            null
                                        }
                                    )
                                )
                            }

                            // Legal-move hint: solid dot for a quiet move, ring for a capture.
                            if (target != null && piece == null) {
                                Box(
                                    modifier = Modifier
                                        .size(squareSize * 0.3f)
                                        .background(ComposeColor(0x55000000), CircleShape)
                                )
                            } else if (isCaptureTarget) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(2.dp)
                                        .border(
                                            width = squareSize * 0.07f,
                                            color = ComposeColor(0x66000000),
                                            shape = CircleShape
                                        )
                                )
                            }

                            // Board coordinates: files on the bottom row, ranks on the left column.
                            val labelColor = if (isLight) LabelOnLight else LabelOnDark
                            if (visualRow == 7) {
                                Text(
                                    text = ('a' + file).toString(),
                                    modifier = Modifier
                                        .align(Alignment.BottomStart)
                                        .padding(start = 2.dp, bottom = 1.dp),
                                    fontSize = labelFontSize,
                                    color = labelColor,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            if (visualCol == 0) {
                                Text(
                                    text = (rank + 1).toString(),
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(end = 2.dp, top = 1.dp),
                                    fontSize = labelFontSize,
                                    color = labelColor,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
            }
        }

        // The suggestion arrow sits above the pieces; it is translucent so the
        // pieces stay readable, and it ignores taps (Canvas is not clickable).
        if (bestMove != null) {
            Canvas(modifier = Modifier.matchParentSize()) {
                drawBestMoveArrow(move = bestMove, flipped = flipped)
            }
        }
    }
}

/**
 * Draws a straight, semi-transparent arrow from [move]'s start square to its
 * target square. Coordinates follow the visual board, so the arrow stays on the
 * right squares when the board is flipped.
 */
private fun DrawScope.drawBestMoveArrow(move: Move, flipped: Boolean) {
    val cell = size.minDimension / 8f
    if (cell <= 0f) return

    fun squareCenter(square: Int): Offset {
        val file = Squares.file(square)
        val rank = Squares.rank(square)
        val visualCol = if (flipped) 7 - file else file
        val visualRow = if (flipped) rank else 7 - rank
        return Offset((visualCol + 0.5f) * cell, (visualRow + 0.5f) * cell)
    }

    val start = squareCenter(move.from)
    val end = squareCenter(move.to)
    val dx = end.x - start.x
    val dy = end.y - start.y
    val length = hypot(dx, dy)
    if (length < 1f) return

    // Unit vector along the arrow, and one across it.
    val ux = dx / length
    val uy = dy / length
    val px = -uy
    val py = ux

    val shaftStart = Offset(start.x + ux * cell * 0.10f, start.y + uy * cell * 0.10f)
    val headLength = minOf(cell * 0.42f, length * 0.5f)
    val headHalfWidth = cell * 0.24f
    val base = Offset(end.x - ux * headLength, end.y - uy * headLength)

    drawLine(
        color = BestMoveArrow,
        start = shaftStart,
        // Run slightly into the arrowhead so there is no gap between the two.
        end = Offset(base.x + ux * cell * 0.04f, base.y + uy * cell * 0.04f),
        strokeWidth = cell * 0.15f,
        cap = StrokeCap.Round
    )

    val head = Path().apply {
        moveTo(end.x, end.y)
        lineTo(base.x + px * headHalfWidth, base.y + py * headHalfWidth)
        lineTo(base.x - px * headHalfWidth, base.y - py * headHalfWidth)
        close()
    }
    drawPath(path = head, color = BestMoveArrow)
}

private fun describeSquare(square: Int, piece: Piece?): String {
    val name = Squares.name(square)
    if (piece == null) return "$name, empty"
    val colorName = if (piece.color == ChessColor.WHITE) "White" else "Black"
    val pieceName = piece.type.name.lowercase()
    return "$name, $colorName $pieceName"
}

@Preview(showBackground = true, widthDp = 360)
@Composable
private fun ChessBoardPreview() {
    val position = Position.INITIAL
    val selected = Squares.fromName("e2")!!
    ChessXTheme {
        ChessBoard(
            position = position,
            selectedSquare = selected,
            legalMoves = MoveGenerator.legalMovesFrom(position, selected),
            lastMove = null,
            checkSquare = null,
            flipped = false,
            onSquareClick = {},
            modifier = Modifier.fillMaxWidth().padding(8.dp)
        )
    }
}
