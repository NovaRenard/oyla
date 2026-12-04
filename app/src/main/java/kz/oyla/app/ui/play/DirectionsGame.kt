package kz.oyla.app.ui.play

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.zIndex
import kotlinx.coroutines.delay
import kz.oyla.app.ui.session.ExerciseOptionUiModel
import kz.oyla.app.ui.session.ExerciseUiState

/** Arrow and car grids shared with the hint hand. */
object DirectionsBoard {
    private const val TOP = 172f
    private const val HEIGHT = 610f
    private const val WIDTH = 540f
    private const val GAP = 26f
    private const val MAX_SIDE = 172f
    const val ARROWS_LEFT = 50f
    const val CARS_LEFT = 690f

    fun arrows(count: Int): Pair<Float, List<Point>> = gridSlots(count, ARROWS_LEFT, TOP, WIDTH, HEIGHT, GAP, MAX_SIDE)
    fun cars(count: Int): Pair<Float, List<Point>> = gridSlots(count, CARS_LEFT, TOP, WIDTH, HEIGHT, GAP, MAX_SIDE)
}

/** Compass key → the arrow of the ARROWS game pointing the same way. */
private fun arrowDirOf(key: String?): ArrowDir = when (key) {
    "NE" -> ArrowDir.UP_RIGHT
    "E" -> ArrowDir.RIGHT
    "SE" -> ArrowDir.DOWN_RIGHT
    "S" -> ArrowDir.DOWN
    "SW" -> ArrowDir.DOWN_LEFT
    "W" -> ArrowDir.LEFT
    "NW" -> ArrowDir.UP_LEFT
    else -> ArrowDir.UP
}

private val WrongRed = Color(0xFFE5533D)

/** DIRECTIONS: connect each arrow with the car that drives that way (drag a line, or tap arrow then car). */
@Composable
fun DirectionsGame(state: ExerciseUiState, interactive: Boolean, specialistView: Boolean, onMove: (String, String?) -> Unit) {
    val exercise = state.exercise ?: return
    val arrows = exercise.gameConfig?.groupLabels.orEmpty()
    val cars = exercise.options
    val drawn = remember(state.sessionExerciseId) { mutableStateMapOf<String, Int>() }
    val connectedOrder = (state.solvedOptionIds + drawn.keys).distinct()
    val links = directionLinks(arrows, cars, connectedOrder, drawn)
    val connected = links.keys
    val usedArrows = links.values.toSet()
    // A linked arrow takes its car's colour so pairs stay readable even where lines run under other tiles.
    val arrowColor = links.entries.associate { (carId, arrow) -> arrow to parkingColor(cars.first { it.id == carId }.label) }
    val done = cars.isNotEmpty() && cars.all { it.id in connected }
    var selected by remember(state.sessionExerciseId) { mutableStateOf<Int?>(null) }
    var dragFrom by remember(state.sessionExerciseId) { mutableStateOf<Int?>(null) }
    var dragPoint by remember(state.sessionExerciseId) { mutableStateOf(Offset.Zero) }
    var wrong by remember(state.sessionExerciseId) { mutableStateOf<Pair<Int, String>?>(null) }
    var wrongTick by remember(state.sessionExerciseId) { mutableIntStateOf(0) }
    val shake = remember(state.sessionExerciseId) { mutableStateMapOf<String, Int>() }
    LaunchedEffect(wrongTick) { if (wrongTick > 0) { delay(700); wrong = null } }
    val (arrowSide, arrowCorners) = DirectionsBoard.arrows(arrows.size)
    val (carSide, carCorners) = DirectionsBoard.cars(cars.size)
    fun arrowCenter(i: Int): Offset = arrowCorners.getOrNull(i)?.let { Offset(it.x + arrowSide / 2f, it.y + arrowSide / 2f) } ?: Offset.Zero
    fun carCenter(i: Int): Offset = carCorners.getOrNull(i)?.let { Offset(it.x + carSide / 2f, it.y + carSide / 2f) } ?: Offset.Zero
    fun carAt(p: Offset): Int? = carCorners.indexOfFirst { c -> p.x in (c.x - 10f)..(c.x + carSide + 10f) && p.y in (c.y - 10f)..(c.y + carSide + 10f) }.takeIf { it >= 0 }
    fun connect(arrow: Int, carIndex: Int?) {
        val car = cars.getOrNull(carIndex ?: return) ?: return
        val key = arrows.getOrNull(arrow) ?: return
        if (car.id in connected || arrow in usedArrows) return
        onMove(car.id, key)
        if (directionAccepted(car, key, arrows, connected)) drawn[car.id] = arrow
        else {
            wrong = arrow to car.id
            wrongTick++
            shake[car.id] = (shake[car.id] ?: 0) + 1
        }
    }
    val latestConnect by rememberUpdatedState<(Int, Int?) -> Unit> { arrow, carIndex -> connect(arrow, carIndex) }
    val unitPx = LocalPlay.current.unit * LocalDensity.current.density
    Box(Modifier.fillMaxSize()) {
        // Lines: the connected pairs, the line being drawn and a wrong one snapping back.
        Canvas(Modifier.fillMaxSize()) {
            val k = size.width / 1280f
            links.forEach { (carId, arrow) ->
                val ci = cars.indexOfFirst { it.id == carId }
                val color = parkingColor(cars[ci].label)
                drawLine(Color(0x33000000), arrowCenter(arrow) * k + Offset(0f, 4f * k), carCenter(ci) * k + Offset(0f, 4f * k), 14f * k, StrokeCap.Round)
                drawLine(color, arrowCenter(arrow) * k, carCenter(ci) * k, 12f * k, StrokeCap.Round)
            }
            val from = dragFrom
            if (from != null) {
                drawLine(Play.Sun, arrowCenter(from) * k, dragPoint * k, 12f * k, StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(26f * k, 16f * k)))
                drawCircle(Play.Sun, 16f * k, dragPoint * k)
            }
            wrong?.let { (arrow, carId) ->
                val ci = cars.indexOfFirst { it.id == carId }
                if (ci >= 0) drawLine(WrongRed, arrowCenter(arrow) * k, carCenter(ci) * k, 12f * k, StrokeCap.Round)
            }
        }
        arrows.forEachIndexed { i, key ->
            val corner = arrowCorners[i]
            val used = i in usedArrows
            val isSelected = selected == i || dragFrom == i
            At(corner.x.toInt(), corner.y.toInt(), arrowSide.toInt(), arrowSide.toInt(), Modifier.zIndex(1f)) {
                Box(
                    Modifier.fillMaxSize()
                        .pointerInput(interactive, used, done, arrows, cars) {
                            if (!interactive || used || done) return@pointerInput
                            detectDragGestures(
                                onDragStart = { at -> selected = null; dragFrom = i; dragPoint = Offset(corner.x, corner.y) + at / unitPx },
                                onDrag = { change, delta -> change.consume(); dragPoint += delta / unitPx },
                                onDragEnd = { val p = dragPoint; dragFrom = null; latestConnect(i, carAt(p)) },
                                onDragCancel = { dragFrom = null }
                            )
                        }
                ) {
                    Box(
                        Modifier.fillMaxSize().padding(8.u)
                            .clip(CircleShape)
                            .background(Color.White)
                            .border(if (isSelected || used) 10.u else 7.u, when { isSelected -> Play.Sun; used -> arrowColor[i] ?: Play.Grass; else -> Color(0xFF9CC8F0) }, CircleShape)
                            .semantics { contentDescription = "стрелка ${directionSymbol(key)}" }
                            .clickable(interactionSource = null, indication = null, enabled = interactive && !used && !done, role = Role.Button) {
                                selected = if (selected == i) null else i
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        ArrowTile(arrowDirOf(key), Modifier.fillMaxSize().padding((arrowSide * .14f).u), color = if (used) arrowColor[i] ?: Play.Grass else Play.Blue)
                    }
                    if (used) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopEnd) {
                        Box(Modifier.size(44.u).clip(CircleShape).background(Play.Grass), contentAlignment = Alignment.Center) { CheckGlyph(Modifier.size(30.u)) }
                    }
                }
            }
        }
        cars.forEachIndexed { i, car ->
            val corner = carCorners[i]
            val isConnected = car.id in connected
            val degrees = directionDegrees(car.groupKey) ?: 0f
            val color = parkingColor(car.label)
            At(corner.x.toInt(), corner.y.toInt(), carSide.toInt(), carSide.toInt(), Modifier.zIndex(1f).wiggle(shake[car.id] ?: 0)) {
                Box(
                    Modifier.fillMaxSize()
                        .clip(RoundedCornerShape(36.u))
                        .background(Color(0xFF8A93A8))
                        .border(if (isConnected) 8.u else 0.u, if (isConnected) color else Color.Transparent, RoundedCornerShape(36.u))
                        .semantics { contentDescription = "машина ${car.label}" }
                        .clickable(interactionSource = null, indication = null, enabled = interactive && !isConnected && !done && selected != null, role = Role.Button) {
                            selected?.let { connect(it, i) }
                            selected = null
                        }
                ) {
                    Canvas(Modifier.fillMaxSize()) {
                        val s = size.minDimension
                        // Road marks under the car, then the car turned to where it drives.
                        drawRoundRect(Color(0xFF9EA7BB), Offset(s * .06f, s * .06f), androidx.compose.ui.geometry.Size(s * .88f, s * .88f), CornerRadius(s * .18f), style = Stroke(s * .02f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(s * .06f, s * .05f))))
                        rotate(degrees) {
                            val w = s * .44f
                            val h = s * .7f
                            drawTopCar(color, Offset((size.width - w) / 2f, (size.height - h) / 2f), w, h)
                        }
                    }
                    if (specialistView && !isConnected) {
                        Box(Modifier.fillMaxSize().padding(6.u), contentAlignment = Alignment.BottomEnd) {
                            Text(
                                directionSymbol(car.groupKey), color = Color.White, fontSize = 30.us, fontWeight = FontWeight.Black,
                                modifier = Modifier.clip(RoundedCornerShape(14.u)).background(Play.Grass).padding(horizontal = 10.u)
                            )
                        }
                    }
                }
                if (isConnected && !specialistView) StarBurst(car.id, Modifier.fillMaxSize())
            }
        }
        if (done && !specialistView) StarBurst(state.sessionExerciseId ?: "directions", Modifier.fillMaxSize())
    }
}

/** The car of a DIRECTIONS option, for previews: index of [car] in [cars]. */
internal fun directionsCarIndex(cars: List<ExerciseOptionUiModel>, dirKey: String?): Int = cars.indexOfFirst { it.groupKey == dirKey }
