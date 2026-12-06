package kz.oyla.app.ui.skills

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.hypot
import kz.oyla.app.ui.theme.Oyla

/**
 * «Цветок навыков»: the 14 ABLLS domains as petals around a white centre. A petal fills from the centre as the
 * child gains points in its domain ([values] 0..1); with [from] the petals grow from the old state to the new
 * one. A tap picks a petal, which lifts out and gets a ring. Drawn on one Canvas with no alpha layers, so it
 * renders the same on Android 9.
 */
@Composable
fun SkillFlower(
    values: List<Float>,
    modifier: Modifier = Modifier,
    maxSize: Dp = 360.dp,
    from: List<Float>? = null,
    selected: Int = -1,
    onPick: ((Int) -> Unit)? = null,
    center: String? = null,
    caption: String? = null,
    showNumbers: Boolean = true,
    delayMs: Int = 0
) {
    val count = 14
    val growth = remember { Animatable(0f) }
    LaunchedEffect(values, from) {
        growth.snapTo(0f)
        kotlinx.coroutines.delay(delayMs.toLong())
        growth.animateTo(1f, tween(if (from != null) 1400 else 900, easing = FastOutSlowInEasing))
    }
    val lift by animateFloatAsState(if (selected >= 0) 1f else 0f, spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessMediumLow), label = "lift")
    // The flower shrinks to the space it gets, so the numbers stay on their petals.
    androidx.compose.foundation.layout.BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
    val size = minOf(maxSize, maxWidth, maxHeight)
    val small = size < 160.dp
    Box(
        Modifier.size(size).semantics {
            contentDescription = "Цветок навыков: " + values.mapIndexed { i, v -> "${Oyla.domainShort("${i + 1}")} ${(v * 100).toInt()}%" }.joinToString(", ")
        },
        contentAlignment = Alignment.Center
    ) {
        Canvas(
            Modifier.size(size).let { base ->
                if (onPick == null) base else base.pointerInput(values.size) {
                    detectTapGestures { tap ->
                        val c = Offset(this.size.width / 2f, this.size.height / 2f)
                        val d = tap - c
                        if (hypot(d.x, d.y) < this.size.width * 0.18f) return@detectTapGestures
                        // Petal 0 points up; angles grow clockwise.
                        val angle = (Math.toDegrees(atan2(d.x.toDouble(), -d.y.toDouble())) + 360.0) % 360.0
                        onPick(((angle + 360.0 / count / 2) / (360.0 / count)).toInt() % count)
                    }
                }
            }
        ) {
            val w = this.size.width
            val petalH = w * 0.47f
            val petalW = w * 0.16f
            val core = 0.34f
            val t = growth.value
            for (i in 0 until count) {
                val code = "${i + 1}"
                val target = values.getOrElse(i) { 0f }.coerceIn(0f, 1f)
                val start = from?.getOrNull(i)?.coerceIn(0f, 1f) ?: 0f
                // Petals open one after another, each a little later.
                val local = ((t * (1f + count * 0.04f)) - i * 0.04f).coerceIn(0f, 1f)
                val v = start + (target - start) * easeOutBack(local)
                val fill = core + (1 - core) * v.coerceIn(0f, 1.05f)
                val isSel = i == selected
                rotate(360f / count * i, pivot = Offset(w / 2, w / 2)) {
                    val liftPx = if (isSel) -w * 0.03f * lift else 0f
                    translate(left = w / 2 - petalW / 2, top = w / 2 - petalH + liftPx) {
                        // Pale whole petal, then the filled part scaled from the petal's base.
                        drawPetal(petalW, petalH, Oyla.domainSoft(code))
                        scale(fill, pivot = Offset(petalW / 2, petalH)) { drawPetal(petalW, petalH, Oyla.domainColor(code)) }
                        if (isSel) drawPetal(petalW, petalH, Oyla.domainDeep(code), Stroke(width = w * 0.012f))
                    }
                }
            }
            drawCircle(Color(0x1A1E2A4A), radius = w * 0.185f, center = Offset(w / 2, w / 2 + w * 0.012f))
            drawCircle(Color.White, radius = w * 0.18f, center = Offset(w / 2, w / 2))
            if (showNumbers && !small) {
                val r = w * 0.40f
                for (i in 0 until count) {
                    val a = (2 * PI / count * i).toFloat()
                    val p = Offset(w / 2 + r * kotlin.math.sin(a), w / 2 - r * kotlin.math.cos(a))
                    drawCircle(Color.White, radius = w * 0.034f, center = p)
                }
            }
        }
        if (showNumbers && !small) {
            // Numbers sit on the little white discs drawn above.
            val r = size * 0.40f
            for (i in 0 until count) {
                val a = 2 * PI / count * i
                Text(
                    "${i + 1}", color = Oyla.domainDeep("${i + 1}"), fontWeight = FontWeight.Black,
                    fontSize = (size.value * 0.038f).coerceAtLeast(10f).sp,
                    modifier = Modifier.align(Alignment.Center).offset(r * kotlin.math.sin(a).toFloat(), -r * kotlin.math.cos(a).toFloat())
                )
            }
        }
        if (center != null) Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(center, color = Oyla.Ink, fontWeight = FontWeight.Black, fontSize = (size.value * if (small) 0.16f else 0.09f).sp)
            if (caption != null && !small) Text(caption, color = Oyla.Muted, fontWeight = FontWeight.ExtraBold, fontSize = (size.value * 0.034f).coerceAtLeast(11f).sp)
        }
    }
    }
}

private fun easeOutBack(x: Float): Float {
    val c1 = 1.20158f; val c3 = c1 + 1
    return 1 + c3 * (x - 1) * (x - 1) * (x - 1) + c1 * (x - 1) * (x - 1)
}

/** A petal standing on its base at (w/2, h): round at the top, narrowing to the centre. */
private fun DrawScope.drawPetal(w: Float, h: Float, color: Color, style: androidx.compose.ui.graphics.drawscope.DrawStyle = androidx.compose.ui.graphics.drawscope.Fill) {
    val path = Path().apply {
        moveTo(w / 2, h)
        cubicTo(w * -0.05f, h * 0.72f, w * -0.08f, h * 0.18f, w / 2, 0f)
        cubicTo(w * 1.08f, h * 0.18f, w * 1.05f, h * 0.72f, w / 2, h)
        close()
    }
    drawPath(path, color, style = style)
}
