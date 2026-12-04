package kz.oyla.app.ui.play

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.zIndex
import kz.oyla.app.ui.session.ExerciseOptionUiModel
import kz.oyla.app.ui.session.ExerciseUiState

/** Measuring wall geometry shared with the hint hand (artboard pixels). */
object HeightsWall {
    const val LEFT = 110f
    const val RIGHT = 1170f
    const val TOP = 262f
    const val FLOOR = 728f
    const val QUESTION_TOP = 170f
    private const val ROW_LEFT = 215f
    private const val ROW_RIGHT = 1065f

    /** The scale goes to 8, or higher if a child is taller. */
    fun scaleMax(children: List<ExerciseOptionUiModel>): Int = maxOf(8, children.maxOfOrNull { it.sequenceIndex ?: 0 } ?: 0)

    fun unit(scaleMax: Int): Float = (FLOOR - TOP - 22f) / scaleMax.coerceAtLeast(1)

    /** Centre x and width of the place of child [i] of [count]. */
    fun slot(i: Int, count: Int): Pair<Float, Float> {
        val w = (ROW_RIGHT - ROW_LEFT) / count.coerceAtLeast(1)
        return ROW_LEFT + w * (i + .5f) to w
    }

    fun figureWidth(count: Int): Float = minOf(124f, slot(0, count).second * .76f)
}

private fun questionText(question: String?): String = when (question) {
    HEIGHT_LOW -> "Кто самый низкий?"
    HEIGHT_HIGH -> "Кто самый высокий?"
    else -> "Молодец!"
}

private fun answerWord(question: String): String = if (question == HEIGHT_LOW) "низкий" else "высокий"

/** HEIGHTS: children at a measuring wall; tap the shortest, then the tallest. */
@Composable
fun HeightsGame(state: ExerciseUiState, interactive: Boolean, specialistView: Boolean, onMove: (String, String?) -> Unit) {
    val exercise = state.exercise ?: return
    val children = exercise.options.sortedBy { it.position }
    val questions = exercise.gameConfig?.groupLabels.orEmpty().filter { it == HEIGHT_LOW || it == HEIGHT_HIGH }.ifEmpty { listOf(HEIGHT_LOW, HEIGHT_HIGH) }
    val answeredLocal = remember(state.sessionExerciseId) { mutableStateListOf<String>() }
    val done = doneIds(state, answeredLocal)
    val current = heightsCurrentQuestion(questions, children, done)
    val shake = remember(state.sessionExerciseId) { mutableStateMapOf<String, Int>() }
    val scaleMax = HeightsWall.scaleMax(children)
    val unit = HeightsWall.unit(scaleMax)
    val figureW = HeightsWall.figureWidth(children.size)
    /** Which question each answered child was the answer to. */
    val medals = questions.mapNotNull { q -> heightsAnswer(children, q)?.takeIf { it.id in done }?.let { it.id to q } }.toMap()
    Box(Modifier.fillMaxSize()) {
        // The wall with the scale on both sides.
        At(HeightsWall.LEFT.toInt(), HeightsWall.TOP.toInt() - 20, (HeightsWall.RIGHT - HeightsWall.LEFT).toInt(), (HeightsWall.FLOOR - HeightsWall.TOP).toInt() + 20) {
            Canvas(Modifier.fillMaxSize()) {
                val k = size.width / (HeightsWall.RIGHT - HeightsWall.LEFT)
                val floor = size.height
                drawRoundRect(Color(0xFFFFF7E3), cornerRadius = CornerRadius(28f * k))
                drawRoundRect(Color(0xFFE9D3A6), cornerRadius = CornerRadius(28f * k), style = Stroke(6f * k))
                for (line in 1..scaleMax) {
                    val y = floor - line * unit * k
                    drawLine(Color(0xFFB9C3DA), Offset(70f * k, y), Offset(size.width - 70f * k, y), 3f * k, pathEffect = PathEffect.dashPathEffect(floatArrayOf(18f * k, 12f * k)))
                    drawLine(Color(0xFF5A6A8A), Offset(54f * k, y), Offset(78f * k, y), 5f * k, StrokeCap.Round)
                    drawLine(Color(0xFF5A6A8A), Offset(size.width - 78f * k, y), Offset(size.width - 54f * k, y), 5f * k, StrokeCap.Round)
                }
            }
        }
        for (line in 1..scaleMax) {
            val y = (HeightsWall.FLOOR - line * unit).toInt()
            listOf(HeightsWall.LEFT.toInt() + 4, HeightsWall.RIGHT.toInt() - 56).forEach { x ->
                At(x, y - 20, 52, 40) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("$line", color = Play.BlueDeep, fontSize = 28.us, fontWeight = FontWeight.Black)
                    }
                }
            }
        }
        // Floor.
        At(0, HeightsWall.FLOOR.toInt(), 1280, 800 - HeightsWall.FLOOR.toInt()) {
            Canvas(Modifier.fillMaxSize()) {
                drawRect(Color(0xFFD9B48A))
                drawRect(Color(0xFFC49A6C), size = Size(size.width, size.height * .16f))
            }
        }
        // The question, big.
        At(240, HeightsWall.QUESTION_TOP.toInt(), 800, 78) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Row(
                    Modifier.popIn(current ?: "done").clip(RoundedCornerShape(39.u)).background(Color.White).padding(horizontal = 30.u, vertical = 6.u),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.u)
                ) {
                    if (current != null) HeightArrow(current == HEIGHT_HIGH, Modifier.size(52.u))
                    Text(questionText(current), color = Play.Ink, fontSize = 44.us, fontWeight = FontWeight.Black, maxLines = 1)
                }
            }
        }
        children.forEachIndexed { i, child ->
            val (cx, _) = HeightsWall.slot(i, children.size)
            val h = (child.sequenceIndex ?: 1).coerceAtLeast(1) * unit
            val top = HeightsWall.FLOOR - h
            val medal = medals[child.id]
            val tapTop = (top - 50f).coerceAtLeast(HeightsWall.TOP)
            At((cx - figureW / 2f - 14f).toInt(), tapTop.toInt(), (figureW + 28f).toInt(), (HeightsWall.FLOOR - tapTop).toInt(), Modifier.zIndex(1f)) {
                Box(
                    Modifier.fillMaxSize()
                        .semantics { contentDescription = "ребёнок ${child.label}" }
                        .clickable(interactionSource = null, indication = null, enabled = interactive && current != null && medal == null, role = Role.Button) {
                            val q = current ?: return@clickable
                            onMove(child.id, q)
                            if (heightsAccepted(child, q, questions, children, done)) answeredLocal += child.id
                            else shake[child.id] = (shake[child.id] ?: 0) + 1
                        }
                )
            }
            At((cx - figureW / 2f).toInt(), top.toInt(), figureW.toInt(), h.toInt(), Modifier.wiggle(shake[child.id] ?: 0)) {
                Canvas(Modifier.fillMaxSize()) { drawKid(size.width, size.height, child.groupKey == "GIRL", child.position) }
                if (medal != null) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                        Medal(Modifier.padding(top = (minOf(figureW * .3f, h * .17f) * 2.3f).u).size(minOf(56f, figureW * .5f, h * .3f).u).popIn(child.id))
                    }
                    if (!specialistView) StarBurst(child.id, Modifier.fillMaxSize())
                }
            }
            // Name under the feet, and what the child turned out to be.
            At((cx - 80f).toInt(), HeightsWall.FLOOR.toInt() + 12, 160, 50) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    val text = when {
                        medal != null -> answerWord(medal)
                        specialistView -> "${child.label} · ${child.sequenceIndex ?: "?"}"
                        else -> child.label
                    }
                    Text(
                        text, color = if (medal != null) Color.White else Play.Ink, fontSize = 26.us, fontWeight = FontWeight.Black, maxLines = 1,
                        modifier = Modifier.clip(RoundedCornerShape(20.u)).background(if (medal != null) Play.Grass else Color(0xF2FFFFFF)).padding(horizontal = 14.u, vertical = 2.u)
                    )
                }
            }
            if (specialistView && medal == null) {
                val q = questions.firstOrNull { heightsAnswer(children, it)?.id == child.id }
                if (q != null) {
                    At((cx - 90f).toInt(), (top - 46f).toInt(), 180, 40) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(
                                "✓ ${answerWord(q)}", color = Play.GrassDeep, fontSize = 24.us, fontWeight = FontWeight.Black,
                                modifier = Modifier.clip(RoundedCornerShape(14.u)).background(Color.White).padding(horizontal = 10.u)
                            )
                        }
                    }
                }
            }
        }
        if (current == null && children.isNotEmpty() && !specialistView) StarBurst(state.sessionExerciseId ?: "heights", Modifier.fillMaxSize())
    }
}

/** Arrow down (lowest) or up (highest) beside the question. */
@Composable
private fun HeightArrow(up: Boolean, modifier: Modifier) {
    Canvas(modifier.clip(CircleShape).background(if (up) Play.Coral else Play.Blue)) {
        val w = size.width; val h = size.height
        val path = if (up) Path().apply {
            moveTo(w * .5f, h * .2f); lineTo(w * .78f, h * .52f); lineTo(w * .6f, h * .52f); lineTo(w * .6f, h * .8f)
            lineTo(w * .4f, h * .8f); lineTo(w * .4f, h * .52f); lineTo(w * .22f, h * .52f); close()
        } else Path().apply {
            moveTo(w * .5f, h * .8f); lineTo(w * .78f, h * .48f); lineTo(w * .6f, h * .48f); lineTo(w * .6f, h * .2f)
            lineTo(w * .4f, h * .2f); lineTo(w * .4f, h * .48f); lineTo(w * .22f, h * .48f); close()
        }
        drawPath(path, Color.White)
    }
}

/** Golden medal with a star, pinned on the chest of the right child. */
@Composable
private fun Medal(modifier: Modifier) {
    Canvas(modifier) {
        val r = size.minDimension / 2f
        val c = Offset(size.width / 2f, size.height / 2f)
        drawCircle(Color(0xFFC98E0F), r, c)
        drawCircle(Play.Sun, r * .84f, c)
        drawPath(starPath(c, r * .6f), Color.White)
    }
}

private val SkinTones = listOf(Color(0xFFFFD7B5), Color(0xFFF1C29B), Color(0xFFE0A97E), Color(0xFFFFE0C4), Color(0xFFD99C70), Color(0xFFF6CBA4))
private val HairColors = listOf(Color(0xFF5A3825), Color(0xFF2B2B2B), Color(0xFFC9862E), Color(0xFF8A4B2A), Color(0xFFE0B34A), Color(0xFF3D2A1E))
private val ShirtColors = listOf(Color(0xFFFF6B6B), Color(0xFF3E8EDE), Color(0xFF2EAD5B), Color(0xFFFFB648), Color(0xFF9B5DE5), Color(0xFF22C3C9), Color(0xFFFF8FA3), Color(0xFF7FB800))
private val TrouserColors = listOf(Color(0xFF2F4A7A), Color(0xFF5A4A3A), Color(0xFF3B6E8F), Color(0xFF4B3F72), Color(0xFF2E6B4F), Color(0xFF6B4A2E))
private val SkirtColors = listOf(Color(0xFFFF7FAF), Color(0xFF8E5BD9), Color(0xFFFF8A3D), Color(0xFF3E7CD6), Color(0xFF2EAD5B), Color(0xFFE5533D))

/** A child drawn in a [w]×[h] box, feet on the bottom edge; [position] picks the colours. */
private fun DrawScope.drawKid(w: Float, h: Float, girl: Boolean, position: Int) {
    val p = (position - 1).coerceAtLeast(0)
    val skin = SkinTones[p % SkinTones.size]
    val hair = HairColors[(p * 2 + 1) % HairColors.size]
    val shirt = ShirtColors[p % ShirtColors.size]
    val shoe = if (girl) Color(0xFFC9471F) else Color(0xFF3A3F55)
    val cx = w / 2f
    val r = minOf(w * .3f, h * .17f)
    val headCy = r * 1.15f
    val neck = headCy + r * .92f
    val shoeH = maxOf(h * .055f, 7f)
    val feet = h - shoeH * .55f
    val torsoBottom = neck + (feet - neck) * .48f
    val torsoW = w * .6f
    val legW = torsoW * .36f
    // Long hair behind the head.
    if (girl) drawRoundRect(hair, Offset(cx - r * 1.18f, headCy - r * .7f), Size(r * 2.36f, r * 2.2f), CornerRadius(r * .9f))
    // Legs (trousers or bare legs under a skirt).
    listOf(cx - torsoW * .26f, cx + torsoW * .26f).forEach { lx ->
        drawRoundRect(if (girl) skin else TrouserColors[p % TrouserColors.size], Offset(lx - legW / 2f, torsoBottom - 4f), Size(legW, feet - torsoBottom + 4f), CornerRadius(legW * .4f))
        drawOval(shoe, Offset(lx - legW * .75f, h - shoeH * 1.3f), Size(legW * 1.5f, shoeH * 1.3f))
    }
    // Arms with sleeves, then the T-shirt.
    val armW = w * .15f
    val armLen = (torsoBottom - neck) * 1.02f
    listOf(cx - torsoW / 2f - armW * .7f, cx + torsoW / 2f - armW * .3f).forEach { ax ->
        drawRoundRect(skin, Offset(ax, neck + r * .15f), Size(armW, armLen), CornerRadius(armW / 2f))
        drawRoundRect(shirt, Offset(ax - 1f, neck + r * .05f), Size(armW + 2f, armLen * .42f), CornerRadius(armW / 2f))
    }
    drawRoundRect(shirt, Offset(cx - torsoW / 2f, neck), Size(torsoW, torsoBottom - neck + 6f), CornerRadius(torsoW * .28f))
    if (girl) {
        val skirtBottom = torsoBottom + (feet - torsoBottom) * .46f
        drawPath(Path().apply {
            moveTo(cx - torsoW * .48f, torsoBottom - 6f); lineTo(cx + torsoW * .48f, torsoBottom - 6f)
            lineTo(cx + torsoW * .7f, skirtBottom); lineTo(cx - torsoW * .7f, skirtBottom); close()
        }, SkirtColors[p % SkirtColors.size])
    }
    // Head and face.
    drawCircle(skin, r * .28f, Offset(cx - r * .98f, headCy + r * .05f))
    drawCircle(skin, r * .28f, Offset(cx + r * .98f, headCy + r * .05f))
    drawCircle(skin, r, Offset(cx, headCy))
    drawArc(hair, 180f, 180f, true, Offset(cx - r * 1.04f, headCy - r * 1.1f), Size(r * 2.08f, r * 1.6f))
    if (!girl) drawRoundRect(hair, Offset(cx - r * .7f, headCy - r * .62f), Size(r * 1.1f, r * .34f), CornerRadius(r * .17f))
    else {
        drawCircle(Color(0xFFFF4F8B), r * .26f, Offset(cx + r * .9f, headCy - r * .7f))
        drawCircle(Color(0xFFFF4F8B), r * .26f, Offset(cx + r * .62f, headCy - r * .92f))
    }
    val eye = Color(0xFF26314F)
    drawCircle(eye, r * .12f, Offset(cx - r * .36f, headCy + r * .02f))
    drawCircle(eye, r * .12f, Offset(cx + r * .36f, headCy + r * .02f))
    drawCircle(Color(0x66FF6B8A), r * .14f, Offset(cx - r * .58f, headCy + r * .32f))
    drawCircle(Color(0x66FF6B8A), r * .14f, Offset(cx + r * .58f, headCy + r * .32f))
    drawArc(Color(0xFFC9471F), 20f, 140f, false, Offset(cx - r * .34f, headCy + r * .06f), Size(r * .68f, r * .5f), style = Stroke(r * .1f, cap = StrokeCap.Round))
}
