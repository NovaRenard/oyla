package kz.oyla.app.ui.play

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import kotlinx.coroutines.delay
import kz.oyla.app.ui.session.ExerciseUiState

/** Grid geometry shared with the hint hand: A, operator, B, "=", answer grid R in one row. */
object GridMathBoard {
    const val TOP = 236f
    const val GRID = 320f
    private const val SIGN = 100f
    const val A_LEFT = 60f
    const val B_LEFT = A_LEFT + GRID + SIGN
    const val R_LEFT = B_LEFT + GRID + SIGN
    const val OP_LEFT = A_LEFT + GRID
    const val EQ_LEFT = B_LEFT + GRID
    const val SIGN_W = SIGN

    /** Top-left corner of [cell] in a grid starting at [left]. */
    fun cell(left: Float, cell: Int, n: Int): Offset {
        val side = GRID / n
        return Offset(left + (cell % n) * side, TOP + (cell / n) * side)
    }
}

private val Navy = Color(0xFF26357A)
private val Periwinkle = Color(0xFF9DAEFF)
private val FlashRed = Color(0xFFFF8A80)

/** Worksheet grid: white cells, navy lines, [filled] cells periwinkle. */
private fun DrawScope.drawPatternGrid(n: Int, filled: Set<Int>) {
    val side = size.width / n
    drawRect(Color.White)
    filled.forEach { c -> if (c in 0 until n * n) drawRect(Periwinkle, Offset((c % n) * side, (c / n) * side), Size(side, side)) }
    val line = size.width * .016f
    for (i in 1 until n) {
        drawLine(Navy, Offset(i * side, 0f), Offset(i * side, size.height), line)
        drawLine(Navy, Offset(0f, i * side), Offset(size.width, i * side), line)
    }
    drawRect(Navy, style = Stroke(line * 2f))
}

/** GRID_MATH: A ± B on N×N grids; colour the cells of the answer grid. */
@Composable
fun GridMathGame(state: ExerciseUiState, interactive: Boolean, specialistView: Boolean, onMove: (String, String?) -> Unit) {
    val exercise = state.exercise ?: return
    val config = exercise.gameConfig
    val n = (config?.gridSize ?: 3).coerceIn(2, 6)
    val options = exercise.options
    val a = gridCellsOf(options, "A").mapNotNull { it.cellIndex }.toSet()
    val b = gridCellsOf(options, "B").mapNotNull { it.cellIndex }.toSet()
    val answer = gridCellsOf(options, "R").sortedBy { it.cellIndex }
    val minus = isMinusOp(config?.mathOp)
    val filledLocal = remember(state.sessionExerciseId) { mutableStateListOf<String>() }
    val filled = doneIds(state, filledLocal)
    val flash = remember(state.sessionExerciseId) { mutableStateMapOf<String, Int>() }
    val targets = answer.filter { it.isTarget == true }
    val done = targets.isNotEmpty() && targets.all { it.id in filled }
    val side = GridMathBoard.GRID / n
    Box(Modifier.fillMaxSize()) {
        val g = GridMathBoard.GRID.toInt()
        val top = GridMathBoard.TOP.toInt()
        At(GridMathBoard.A_LEFT.toInt(), top, g, g) { Canvas(Modifier.fillMaxSize()) { drawPatternGrid(n, a) } }
        At(GridMathBoard.B_LEFT.toInt(), top, g, g) { Canvas(Modifier.fillMaxSize()) { drawPatternGrid(n, b) } }
        listOf(GridMathBoard.OP_LEFT to (if (minus) "−" else "+"), GridMathBoard.EQ_LEFT to "=").forEach { (x, sign) ->
            At(x.toInt(), top, GridMathBoard.SIGN_W.toInt(), g) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(sign, color = if (sign == "=") Navy else Play.CoralDeep, fontSize = 120.us, fontWeight = FontWeight.Black)
                }
            }
        }
        // Answer grid: a golden frame, then one tappable square per cell.
        At(GridMathBoard.R_LEFT.toInt() - 14, top - 14, g + 28, g + 28) {
            Box(Modifier.fillMaxSize().background(if (done) Play.Sun else Color(0xFFFFE08A)))
        }
        At(GridMathBoard.R_LEFT.toInt(), top, g, g) { Canvas(Modifier.fillMaxSize()) { drawPatternGrid(n, emptySet()) } }
        answer.forEach { cell -> key(cell.id) {
            val index = cell.cellIndex ?: return@forEach
            val corner = GridMathBoard.cell(GridMathBoard.R_LEFT, index, n)
            val isFilled = cell.id in filled
            var red by remember(state.sessionExerciseId, cell.id) { mutableStateOf(false) }
            val tick = flash[cell.id] ?: 0
            LaunchedEffect(tick) { if (tick > 0) { red = true; delay(600); red = false } }
            At(corner.x.toInt(), corner.y.toInt(), side.toInt(), side.toInt()) {
                Box(
                    Modifier.fillMaxSize()
                        .semantics { contentDescription = "клетка ${index / n + 1}-${index % n + 1}" }
                        .clickable(interactionSource = null, indication = null, enabled = interactive && !isFilled && !done, role = Role.Button) {
                            onMove(cell.id, null)
                            if (gridMathAccepted(cell, filled)) filledLocal += cell.id
                            else flash[cell.id] = tick + 1
                        }
                ) {
                    Canvas(Modifier.fillMaxSize()) {
                        val inset = size.width * .045f
                        when {
                            isFilled -> drawRect(Periwinkle, Offset(inset, inset), Size(size.width - 2 * inset, size.height - 2 * inset))
                            red -> drawRect(FlashRed, Offset(inset, inset), Size(size.width - 2 * inset, size.height - 2 * inset))
                            specialistView && cell.isTarget == true -> drawRoundRect(
                                Play.Grass, Offset(inset * 3f, inset * 3f), Size(size.width - 6 * inset, size.height - 6 * inset), CornerRadius(inset * 2f),
                                style = Stroke(inset, pathEffect = PathEffect.dashPathEffect(floatArrayOf(inset * 3f, inset * 2f)))
                            )
                        }
                    }
                    if (isFilled && !specialistView) StarBurst(cell.id, Modifier.fillMaxSize())
                }
            }
        } }
        if (done && !specialistView) StarBurst(state.sessionExerciseId ?: "grid", Modifier.fillMaxSize())
    }
}
