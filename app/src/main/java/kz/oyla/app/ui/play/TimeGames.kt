package kz.oyla.app.ui.play

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import kz.oyla.app.ui.session.ExerciseOptionUiModel
import kz.oyla.app.ui.session.ExerciseUiState
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/* ---------- CLOCK ---------- */

/** Clock geometry shared with the hint hand. */
object ClockFace {
    const val CX = 640f
    const val CY = 388f
    const val R = 205f
    const val BUTTON_TOP = 622f
    const val BUTTON_W = 250f
    const val BUTTON_H = 124f
    private const val GAP = 34f

    fun buttonX(i: Int, count: Int): Float {
        val used = count * BUTTON_W + (count - 1) * GAP
        return 640f - used / 2f + i * (BUTTON_W + GAP)
    }
}

/** CLOCK: a big clock with hands; pick the time it shows. */
@Composable
fun ClockGame(state: ExerciseUiState, interactive: Boolean, specialistView: Boolean, onChoice: (String) -> Unit) {
    val exercise = state.exercise ?: return
    val config = exercise.gameConfig
    val hour = config?.operandA ?: 12
    val minute = config?.operandB ?: 0
    val options = remember(exercise.options) { exercise.options.sortedBy { it.label } }
    val solvedId = state.latestAnswer?.takeIf { it.isCorrect }?.selectedOptionId
    val wrongId = state.latestAnswer?.takeIf { !it.isCorrect }?.selectedOptionId
    val wrongTick = state.latestAnswer?.takeIf { !it.isCorrect }?.attemptNumber ?: 0
    Box(Modifier.fillMaxSize()) {
        val r = ClockFace.R
        At((ClockFace.CX - r).toInt(), (ClockFace.CY - r).toInt(), (2 * r).toInt(), (2 * r).toInt()) {
            AnalogClock(hour, minute, Modifier.fillMaxSize())
            for (n in 1..12) {
                val a = n * PI / 6
                val x = r + sin(a).toFloat() * r * .64f
                val y = r - cos(a).toFloat() * r * .64f
                Box(Modifier.offset((x - 36f).u, (y - 30f).u).size(72.u, 60.u), contentAlignment = Alignment.Center) {
                    Text("$n", color = Play.Ink, fontSize = 40.us, fontWeight = FontWeight.Black)
                }
            }
        }
        options.forEachIndexed { i, option ->
            val golden = option.id == solvedId || (specialistView && option.id == exercise.correctOptionId) || option.id == state.glowOptionId
            At(ClockFace.buttonX(i, options.size).toInt(), ClockFace.BUTTON_TOP.toInt(), ClockFace.BUTTON_W.toInt(), ClockFace.BUTTON_H.toInt(),
                Modifier.wiggle(if (option.id == wrongId) wrongTick else 0)) {
                ChunkyButton(
                    onClick = { onChoice(option.id) },
                    color = if (golden) Play.Sun else Color.White,
                    lipColor = if (golden) Play.SunDeep else Color(0xFFB9C9E6),
                    modifier = Modifier.fillMaxSize(),
                    shape = RoundedCornerShape(34.u),
                    enabled = interactive && solvedId == null,
                    description = option.label
                ) {
                    Text(option.label, color = if (golden) Color(0xFF7A4B00) else Play.BlueDeep, fontSize = 60.us, fontWeight = FontWeight.Black)
                }
            }
        }
        if (solvedId != null && !specialistView) StarBurst(state.sessionExerciseId ?: "clock", Modifier.fillMaxSize())
    }
}

/** Round wall clock: ticks, hour hand (short, dark) and minute hand (long, coral). */
@Composable
fun AnalogClock(hour: Int, minute: Int, modifier: Modifier = Modifier) {
    val (hourDeg, minuteDeg) = clockHandDegrees(hour, minute)
    Canvas(modifier) {
        val r = size.minDimension / 2f
        val c = Offset(size.width / 2f, size.height / 2f)
        drawCircle(Color(0x268C5A1E), r, c + Offset(0f, r * .04f))
        drawCircle(Play.Blue, r * .98f, c)
        drawCircle(Color.White, r * .9f, c)
        for (i in 0 until 60) {
            val big = i % 5 == 0
            val a = i * PI / 30
            val outer = r * .86f
            val inner = if (big) r * .79f else r * .83f
            drawLine(
                if (big) Play.Ink else Color(0xFF9AA8C0),
                Offset(c.x + sin(a).toFloat() * inner, c.y - cos(a).toFloat() * inner),
                Offset(c.x + sin(a).toFloat() * outer, c.y - cos(a).toFloat() * outer),
                if (big) r * .028f else r * .012f, StrokeCap.Round
            )
        }
        rotate(hourDeg, c) { drawLine(Play.Ink, c + Offset(0f, r * .08f), c - Offset(0f, r * .46f), r * .075f, StrokeCap.Round) }
        rotate(minuteDeg, c) { drawLine(Play.CoralDeep, c + Offset(0f, r * .1f), c - Offset(0f, r * .7f), r * .045f, StrokeCap.Round) }
        drawCircle(Play.Ink, r * .06f, c)
        drawCircle(Play.Sun, r * .028f, c)
    }
}

/* ---------- SEQUENCE ---------- */

/** Card, slot and day-bar geometry shared with the hint hand. */
object SequenceBoard {
    const val CARD_TOP = 166f
    const val SLOT_TOP = 418f
    const val CARD_H = 218f
    const val BAR_TOP = 680f
    const val GAP = 56f

    fun cardW(count: Int): Float = minOf(190f, (1180f - (count - 1) * GAP) / count.coerceAtLeast(1))

    fun x(i: Int, count: Int): Float {
        val w = cardW(count)
        val used = count * w + (count - 1) * GAP
        return 640f - used / 2f + i * (w + GAP)
    }
}

private fun dayTint(part: DayPart?): Pair<Color, Color> = when (part) {
    DayPart.MORNING -> Color(0xFFFFF3C2) to Color(0xFFFFCB3D)
    DayPart.DAY -> Color(0xFFDDF0FF) to Color(0xFF6DB8F2)
    DayPart.EVENING -> Color(0xFFFFE2C4) to Color(0xFFFF9442)
    DayPart.NIGHT -> Color(0xFFE6DBFF) to Color(0xFF9670E6)
    null -> Color.White to Color(0xFFD5DBE8)
}

/** SEQUENCE: put the events of the day in order — drag (or tap) the cards into slots 1 → 2 → 3. */
@Composable
fun SequenceGame(state: ExerciseUiState, interactive: Boolean, specialistView: Boolean, mediaToken: String?, onMove: (String, String?) -> Unit) {
    val exercise = state.exercise ?: return
    val events = remember(state.sessionExerciseId, exercise.options) { sequenceShowOrder(state.sessionExerciseId, exercise.options) }
    val n = events.size
    val showTime = (exercise.gameConfig?.level ?: 1) >= 2
    val placedLocal = remember(state.sessionExerciseId) { mutableStateListOf<String>() }
    val placed = doneIds(state, placedLocal)
    val shake = remember(state.sessionExerciseId) { mutableStateMapOf<String, Int>() }
    val w = SequenceBoard.cardW(n)
    val done = n > 0 && events.all { it.id in placed }
    fun place(event: ExerciseOptionUiModel, slot: Int) {
        onMove(event.id, "$slot")
        if (sequenceAccepted(event, slot, placed)) placedLocal += event.id
        else shake[event.id] = (shake[event.id] ?: 0) + 1
    }
    Box(Modifier.fillMaxSize()) {
        // Numbered slots with arrows between them.
        for (k in 1..n) {
            val x = SequenceBoard.x(k - 1, n)
            At(x.toInt(), SequenceBoard.SLOT_TOP.toInt(), w.toInt(), SequenceBoard.CARD_H.toInt()) {
                Canvas(Modifier.fillMaxSize()) {
                    val s = size.width / w
                    drawRoundRect(Color(0x99FFFFFF), cornerRadius = CornerRadius(30f * s))
                    drawRoundRect(Color(0xFF8C9AB8), cornerRadius = CornerRadius(30f * s), style = Stroke(5f * s, pathEffect = PathEffect.dashPathEffect(floatArrayOf(20f * s, 14f * s))))
                }
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("$k", color = Color(0xFFB9C3DA), fontSize = 110.us, fontWeight = FontWeight.Black)
                }
            }
            if (k < n) {
                At((x + w + 6f).toInt(), (SequenceBoard.SLOT_TOP + SequenceBoard.CARD_H / 2f - 26f).toInt(), (SequenceBoard.GAP - 12f).toInt(), 52) {
                    Canvas(Modifier.fillMaxSize()) {
                        val cy = size.height / 2f
                        drawLine(Play.Coral, Offset(size.width * .1f, cy), Offset(size.width * .82f, cy), size.height * .16f, StrokeCap.Round)
                        drawPath(Path().apply {
                            moveTo(size.width * .55f, cy - size.height * .32f); lineTo(size.width * .9f, cy); lineTo(size.width * .55f, cy + size.height * .32f)
                        }, Play.Coral, style = Stroke(size.height * .16f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                    }
                }
            }
        }
        DayBar()
        events.forEachIndexed { i, event ->
            val isPlaced = event.id in placed
            val (face, edge) = dayTint(dayPartOf(event.groupKey))
            DraggablePiece(
                key = "${state.sessionExerciseId}-${event.id}",
                home = Offset(SequenceBoard.x(i, n), SequenceBoard.CARD_TOP),
                side = SequenceBoard.CARD_H, width = w,
                settled = if (isPlaced) Offset(SequenceBoard.x((event.position - 1).coerceIn(0, n - 1), n), SequenceBoard.SLOT_TOP) else null,
                enabled = interactive && !isPlaced && !done,
                shake = shake[event.id] ?: 0,
                description = event.label,
                onDrop = { center ->
                    val slot = (1..n).firstOrNull { k ->
                        val x = SequenceBoard.x(k - 1, n)
                        center.x in (x - SequenceBoard.GAP / 2f)..(x + w + SequenceBoard.GAP / 2f) &&
                            center.y in (SequenceBoard.SLOT_TOP - 50f)..(SequenceBoard.SLOT_TOP + SequenceBoard.CARD_H + 40f)
                    }
                    if (slot != null) place(event, slot)
                }
            ) { dragging ->
                Box(
                    Modifier.fillMaxSize()
                        .clip(RoundedCornerShape(30.u)).background(face)
                        .border(if (dragging || isPlaced) 8.u else 5.u, if (dragging) Play.Sun else edge, RoundedCornerShape(30.u))
                        .clickable(interactionSource = null, indication = null, enabled = interactive && !isPlaced && !done, role = Role.Button) {
                            // Tap: into the first free slot.
                            val taken = events.filter { it.id in placed }.map { it.position }.toSet()
                            (1..n).firstOrNull { it !in taken }?.let { place(event, it) }
                        }
                ) {
                    Column(Modifier.fillMaxSize().padding(10.u), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.u)) {
                        if (showTime || specialistView) {
                            Text(
                                event.groupKey.orEmpty(), color = Color.White, fontSize = 24.us, fontWeight = FontWeight.Black,
                                modifier = Modifier.clip(RoundedCornerShape(14.u)).background(edge).padding(horizontal = 12.u)
                            )
                        }
                        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                            OptionPicture(event.copy(label = ""), mediaToken, Modifier.fillMaxSize(), textSize = 30)
                        }
                        Text(event.label, color = Play.Ink, fontSize = 25.us, fontWeight = FontWeight.Black, maxLines = 1, textAlign = TextAlign.Center)
                    }
                    if (specialistView && !isPlaced) {
                        Box(Modifier.fillMaxSize().padding(8.u), contentAlignment = Alignment.TopEnd) {
                            Text(
                                "${event.position}", color = Color.White, fontSize = 26.us, fontWeight = FontWeight.Black,
                                modifier = Modifier.clip(RoundedCornerShape(16.u)).background(Play.Grass).padding(horizontal = 10.u)
                            )
                        }
                    }
                }
                if (isPlaced && !specialistView) StarBurst(event.id, Modifier.fillMaxSize())
            }
        }
        if (done && !specialistView) StarBurst(state.sessionExerciseId ?: "sequence", Modifier.fillMaxSize())
    }
}

/** "Morning → night" strip: sun on the left, moon on the right. */
@Composable
private fun DayBar() {
    At(150, SequenceBoard.BAR_TOP.toInt(), 980, 84) {
        Canvas(Modifier.fillMaxSize()) {
            val h = size.height
            val barH = h * .42f
            drawRoundRect(
                Brush.horizontalGradient(listOf(Color(0xFFFFD54F), Color(0xFF8CCBFA), Color(0xFFFF9F4A), Color(0xFF6C4FC9))),
                Offset(h * .6f, (h - barH) / 2f), Size(size.width - h * 1.2f, barH), CornerRadius(barH / 2f)
            )
            // Sun.
            val sun = Offset(h / 2f, h / 2f)
            for (i in 0 until 8) {
                val a = i * PI / 4
                drawLine(Color(0xFFFFB300), sun + Offset(cos(a).toFloat() * h * .3f, sin(a).toFloat() * h * .3f), sun + Offset(cos(a).toFloat() * h * .46f, sin(a).toFloat() * h * .46f), h * .07f, StrokeCap.Round)
            }
            drawCircle(Color(0xFFFFC23D), h * .25f, sun)
            // Moon: a disc with a bite taken by a disc of the background colour of the bar end.
            val moon = Offset(size.width - h / 2f, h / 2f)
            drawCircle(Color(0xFF6C4FC9), h * .44f, moon)
            drawCircle(Color(0xFFFFE27A), h * .3f, moon)
            drawCircle(Color(0xFF6C4FC9), h * .26f, moon + Offset(h * .13f, -h * .1f))
            drawCircle(Color.White, h * .035f, moon + Offset(h * .2f, h * .2f))
        }
    }
}
