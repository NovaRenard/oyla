package kz.oyla.app.ui.play

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import kotlin.math.abs
import kz.oyla.app.ui.session.ExerciseUiState

/**
 * Artboard geometry of the TOWERS game for [count] plates and towers of up to [cap] bricks. Every plate has a column
 * of its own, so a tower never reaches another plate; bricks stand on the plate's top edge and leave its digit open.
 */
class TowersBoard(private val count: Int, val cap: Int) {
    val columnW: Float = (RIGHT - LEFT) / count.coerceAtLeast(1)
    val plateW: Float = minOf(200f, columnW - 34f)
    val brickW: Float = plateW * .62f
    val brickH: Float = minOf(MAX_BRICK_H, (HIGH_PLATE - STUD - TOWER_TOP) / cap.coerceAtLeast(1))

    fun centerX(i: Int): Float = LEFT + columnW * (i + .5f)
    /** The road winds: every other plate stands a little higher. */
    fun plateTop(i: Int): Float = if (i % 2 == 0) LOW_PLATE else HIGH_PLATE
    /** Top edge of brick [brick] (0 = the lowest) on plate [i], without its studs. */
    fun brickTop(i: Int, brick: Int): Float = plateTop(i) - (brick + 1) * brickH
    fun checkTop(i: Int): Float = plateTop(i) + PLATE_H + 10f

    /** Where a tap takes the top brick off: thin bricks get a bigger area, but never over the instruction. */
    fun removeZone(i: Int, bricks: Int): Pair<Float, Float> {
        val top = (brickTop(i, bricks - 1) - 20f).coerceAtLeast(TOWER_TOP - 6f)
        return top to minOf(maxOf(brickH + 20f, REMOVE_H), plateTop(i) - top)
    }

    /** The plate whose column a brick was dropped into. */
    fun plateAt(x: Float, y: Float): Int? =
        if (x < LEFT || x >= RIGHT || y < TOWER_TOP - 20f) null else ((x - LEFT) / columnW).toInt().takeIf { it in 0 until count }

    companion object {
        const val LEFT = 20f
        const val RIGHT = 1110f
        /** Below Ойлик and the instruction. */
        const val TOWER_TOP = 150f
        const val HIGH_PLATE = 560f
        const val LOW_PLATE = 596f
        const val PLATE_H = 84f
        const val CHECK_H = 92f
        const val STUD = 8f
        const val MAX_BRICK_H = 56f
        const val REMOVE_H = 72f
        const val SUPPLY_LEFT = 1124f
        const val SUPPLY_W = 140f
        const val SUPPLY_TOP = 430f
        const val SUPPLY_H = 190f
        const val SUPPLY_BRICK_W = 112f
        const val SUPPLY_BRICK_H = 56f
        val supplyHome = Point(SUPPLY_LEFT + (SUPPLY_W - SUPPLY_BRICK_W) / 2f, SUPPLY_TOP - 26f)
    }
}

/** Bricks the child is still arranging: they live on this tablet only, the server hears about confirmed towers. */
class TowersState {
    val bricks = mutableStateMapOf<String, Int>()
    val done = mutableStateListOf<String>()
    /** Plate → the height that was checked and wrong; the check button waits until the tower changes. */
    val rejected = mutableStateMapOf<String, Int>()
    var lastPlate by mutableStateOf<String?>(null)
    var taken by mutableIntStateOf(0)
}

private val BrickColors = listOf(
    Color(0xFFFFC93C) to Color(0xFFD99A12), Color(0xFFFF6B5E) to Color(0xFFC93F33),
    Color(0xFF4CC26A) to Color(0xFF2B8D45), Color(0xFF4C9BFF) to Color(0xFF2869C4)
)

/** TOWERS: put as many bricks on every plate as its digit says and press the check button. */
@Composable
fun TowersGame(state: ExerciseUiState, towers: TowersState, interactive: Boolean, specialistView: Boolean, onMove: (String, String?) -> Unit) {
    val exercise = state.exercise ?: return
    val plates = exercise.options.sortedBy { it.position }
    val cap = towerCap(plates)
    val board = TowersBoard(plates.size, cap)
    val done = doneIds(state, towers.done)
    val shake = remember(state.sessionExerciseId) { mutableStateMapOf<String, Int>() }
    fun bricksOn(id: String) = towers.bricks[id] ?: 0
    fun add(index: Int) {
        val plate = plates.getOrNull(index) ?: return
        if (!interactive || plate.id in done || bricksOn(plate.id) >= cap) return
        towers.bricks[plate.id] = bricksOn(plate.id) + 1
        towers.rejected -= plate.id
        towers.lastPlate = plate.id
        towers.taken++
    }
    Box(Modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize()) {
            withTransform({ scale(size.width / 1280f, size.height / 800f, Offset.Zero) }) { road(board, plates.size) }
        }
        plates.forEachIndexed { i, plate ->
            val ready = plate.id in done
            // The pult has no unconfirmed bricks: it shows the last tower the child had checked.
            val wrong = if (specialistView && !ready) towerRejected(plate.id, state.answerLog) else null
            val count = when {
                ready -> towerNumber(plate)
                specialistView -> (wrong?.secondaryValue?.toIntOrNull() ?: 0).coerceIn(0, cap)
                else -> bricksOn(plate.id)
            }
            val shakes = if (specialistView) wrong?.attemptNumber ?: 0 else shake[plate.id] ?: 0
            val cx = board.centerX(i)
            val top = board.plateTop(i)
            // Only the column shakes: turning a full-screen layer would throw the outer plates far away.
            Box(Modifier.offset((cx - board.plateW / 2f).u, 0.u).size(board.plateW.u, 800.u).wiggle(shakes)) {
                val plateTap = if (count == 0) 70f else 0f
                Box(
                    Modifier.offset(0.u, (top - plateTap).u).size(board.plateW.u, (TowersBoard.PLATE_H + plateTap).u)
                        .semantics { contentDescription = "табличка ${plate.label}, кубиков $count" }
                        .clickable(interactionSource = null, indication = null, enabled = interactive && !ready, role = Role.Button) { add(i) },
                    contentAlignment = Alignment.BottomCenter
                ) {
                    Box(
                        Modifier.size(board.plateW.u, TowersBoard.PLATE_H.u).clip(RoundedCornerShape(34.u))
                            .background(if (ready) Color(0xFFDDF7E3) else Color.White)
                            .border(5.u, if (ready) Play.Grass else Color(0xFFD5DEEA), RoundedCornerShape(34.u)),
                        contentAlignment = Alignment.Center
                    ) { Text(plate.label, color = if (ready) Play.GrassDeep else Play.Ink, fontSize = 60.us, fontWeight = FontWeight.Black, maxLines = 1) }
                }
                for (b in 0 until count) key(b) {
                    Brick(
                        b, Modifier.offset(((board.plateW - board.brickW) / 2f).u, (board.brickTop(i, b) - TowersBoard.STUD).u).size(board.brickW.u, (board.brickH + TowersBoard.STUD).u),
                        falls = !specialistView && !ready && towers.lastPlate == plate.id && b == count - 1
                    )
                }
                if (interactive && !ready && count > 0) {
                    val (zoneTop, zoneH) = board.removeZone(i, count)
                    Box(
                        Modifier.offset(0.u, zoneTop.u).size(board.plateW.u, zoneH.u)
                            .semantics { contentDescription = "снять верхний кубик" }
                            .clickable(interactionSource = null, indication = null, role = Role.Button) {
                                val now = bricksOn(plate.id)
                                if (now > 0) { towers.bricks[plate.id] = now - 1; towers.rejected -= plate.id; towers.lastPlate = null }
                            }
                    )
                }
            }
            Box(Modifier.offset((cx - board.plateW / 2f).u, board.checkTop(i).u).size(board.plateW.u, TowersBoard.CHECK_H.u), contentAlignment = Alignment.Center) {
                when {
                    ready -> Box(Modifier.size(64.u).clip(RoundedCornerShape(50)).background(Play.Grass), contentAlignment = Alignment.Center) { CheckGlyph(Modifier.size(50.u)) }
                    specialistView -> if (wrong != null) Pill("мимо: $count", size = 26, color = Color(0xFFC0563F))
                    count > 0 -> {
                        val waits = towers.rejected[plate.id] == count
                        ChunkyButton(
                            onClick = {
                                if (interactive && plate.id !in done) {
                                    val bricks = bricksOn(plate.id)
                                    if (bricks > 0 && towers.rejected[plate.id] != bricks) {
                                        onMove(plate.id, bricks.toString())
                                        if (towerAccepted(plate, bricks, done)) towers.done += plate.id
                                        else { towers.rejected[plate.id] = bricks; shake[plate.id] = (shake[plate.id] ?: 0) + 1 }
                                    }
                                }
                            },
                            color = if (waits) Color(0xFFC3CEDA) else Play.Grass, lipColor = if (waits) Color(0xFFA3B0BF) else Play.GrassDeep,
                            modifier = Modifier.size(minOf(150f, board.plateW).u, TowersBoard.CHECK_H.u), shape = RoundedCornerShape(32.u),
                            enabled = interactive && !waits, description = "Готово, проверить башню ${plate.label}"
                        ) { CheckGlyph(Modifier.size(66.u)) }
                    }
                }
            }
            if (ready && !specialistView) Box(Modifier.offset((cx - 160f).u, (top - 200f).u).size(320.u, 320.u)) { StarBurst(plate.id, Modifier.fillMaxSize()) }
        }
        Supply()
        val home = TowersBoard.supplyHome
        // The next brick already has the colour it gets on the tower being built.
        val next = towers.lastPlate?.takeIf { it !in done }?.let(::bricksOn) ?: 0
        if (!specialistView && !plates.all { it.id in done }) key(towers.taken) {
            DraggablePiece(
                key = towers.taken, home = Offset(home.x, home.y), side = TowersBoard.SUPPLY_BRICK_H, width = TowersBoard.SUPPLY_BRICK_W, enabled = interactive,
                onDrop = { board.plateAt(it.x, it.y)?.let(::add) }, description = "кубик"
            ) { Brick(next, Modifier.fillMaxSize(), falls = false) }
        }
    }
}

/** The crate the bricks come from; it never gets empty. */
@Composable
private fun Supply() {
    Canvas(Modifier.offset(TowersBoard.SUPPLY_LEFT.u, TowersBoard.SUPPLY_TOP.u).size(TowersBoard.SUPPLY_W.u, TowersBoard.SUPPLY_H.u)) {
        val k = size.width / TowersBoard.SUPPLY_W
        listOf(Offset(8f, 34f) to 3, Offset(70f, 34f) to 1, Offset(36f, 6f) to 2).forEach { (at, color) ->
            withTransform({ translate(at.x * k, at.y * k) }) { brick(62f * k, 44f * k, BrickColors[color]) }
        }
        drawRoundRect(Color(0xFFC98A4B), Offset(0f, 70f * k), Size(size.width, 120f * k), CornerRadius(18f * k))
        drawRoundRect(Color(0xFFE0A766), Offset(8f * k, 78f * k), Size(size.width - 16f * k, 44f * k), CornerRadius(12f * k))
        drawRoundRect(Color(0xFFE0A766), Offset(8f * k, 132f * k), Size(size.width - 16f * k, 48f * k), CornerRadius(12f * k))
    }
}

/** A toy brick; a new one falls onto the tower and bounces. */
@Composable
private fun Brick(index: Int, modifier: Modifier, falls: Boolean) {
    val calm = LocalPlay.current.calm
    val height = remember { Animatable(if (falls && !calm) 130f else 0f) }
    LaunchedEffect(Unit) { if (height.value != 0f) height.animateTo(0f, spring(dampingRatio = .35f, stiffness = Spring.StiffnessMediumLow)) }
    val px = LocalPlay.current.unit * LocalDensity.current.density
    Canvas(modifier.graphicsLayer { translationY = -abs(height.value) * px }) { brick(size.width, size.height, BrickColors[index % BrickColors.size]) }
}

private fun DrawScope.brick(w: Float, h: Float, colors: Pair<Color, Color>) {
    val (light, dark) = colors
    val stud = h * .12f
    listOf(.12f, .41f, .70f).forEach { drawRoundRect(dark, Offset(w * it, 0f), Size(w * .18f, stud * 2f), CornerRadius(stud * .5f)) }
    drawRoundRect(dark, Offset(0f, stud), Size(w, h - stud), CornerRadius(h * .14f))
    drawRoundRect(light, Offset(0f, stud), Size(w, (h - stud) * .84f), CornerRadius(h * .14f))
    drawRoundRect(Color.White.copy(alpha = .35f), Offset(w * .07f, stud + h * .1f), Size(w * .86f, h * .1f), CornerRadius(h * .05f))
}

private fun DrawScope.road(board: TowersBoard, count: Int) {
    if (count == 0) return
    val points = listOf(Offset(-60f, 660f)) + List(count) { Offset(board.centerX(it), board.plateTop(it) + TowersBoard.PLATE_H / 2f) } + Offset(1340f, 640f)
    val path = Path().apply {
        moveTo(points[0].x, points[0].y)
        points.zipWithNext { a, b -> val mid = (a.x + b.x) / 2f; cubicTo(mid, a.y, mid, b.y, b.x, b.y) }
    }
    drawPath(path, Color(0xFFD3EDB0), style = Stroke(128f, cap = StrokeCap.Round))
    drawPath(path, Color(0xFFF1FAD9), style = Stroke(108f, cap = StrokeCap.Round))
    // Little trees between the plates.
    List(count + 1) { TowersBoard.LEFT + board.columnW * it }.forEachIndexed { i, x ->
        val foot = 548f - (i % 2) * 14f
        val tx = x.coerceIn(44f, TowersBoard.RIGHT - 10f)
        drawRoundRect(Color(0xFF9A6A3F), Offset(tx - 6f, foot - 34f), Size(12f, 34f), CornerRadius(5f))
        drawCircle(Color(0xFF63B557), 27f, Offset(tx, foot - 54f))
        drawCircle(Color(0xFF7DCB6B), 18f, Offset(tx - 5f, foot - 61f))
    }
}
