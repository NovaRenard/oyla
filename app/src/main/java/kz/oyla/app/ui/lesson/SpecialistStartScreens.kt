package kz.oyla.app.ui.lesson

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.ChildCare
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kz.oyla.app.R
import kz.oyla.app.ui.components.UpdatePill
import kz.oyla.app.ui.theme.LoopingScene
import kz.oyla.app.ui.theme.Oyla

/** Colours of the painted world: warm paper, brown outlines, the yurt's red and Oylik's teal. */
internal object Meadow {
    val Paper = Color(0xFFFFF8E8)
    val PaperEdge = Color(0xFFE3C99A)
    val Line = Color(0xFF7A5233)
    val Coral = Brush.verticalGradient(listOf(Color(0xFFEE7A52), Color(0xFFCF4B28)))
    val CoralEdge = Color(0xFF8F2F16)
    val Teal = Brush.verticalGradient(listOf(Color(0xFFBDE8E0), Color(0xFF85CCC9)))
    val TealEdge = Color(0xFF3E8589)
    val Honey = Brush.verticalGradient(listOf(Color(0xFFFFE3A1), Color(0xFFFBC765)))
    val HoneyEdge = Color(0xFFB98028)
}

// ——— «Дом Ойлы»: the first screen, one main action over the living meadow ———

@Composable
internal fun StartScreen(state: ManagedLessonLaunchState, viewModel: ManagedLessonLaunchViewModel, onOpenSettings: () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val panel = (maxWidth * 0.40f).coerceIn(300.dp, 460.dp)
        LoopingScene(R.raw.oylik_home_loop, R.drawable.oylik_home_poster, Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 28.dp, vertical = 20.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Ойла", color = Oyla.Ink, fontSize = 34.sp, fontWeight = FontWeight.Black, lineHeight = 38.sp)
                UpdatePill()
            }
            Row(Modifier.align(Alignment.TopEnd), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                TabletPicker(state, viewModel)
                Box(Modifier.size(48.dp).clip(CircleShape).background(Meadow.Paper).clickable(role = Role.Button, onClick = onOpenSettings), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Settings, "Настройки", tint = Oyla.Ink)
                }
            }
            Column(Modifier.align(Alignment.BottomEnd).width(panel).padding(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Arriving(0) {
                    Column {
                        Text(greeting(state.specialist?.firstName), color = Oyla.Ink, fontSize = 27.sp, lineHeight = 32.sp, fontWeight = FontWeight.Black, maxLines = 2)
                        Text(state.errorMessage ?: "С кем сегодня поиграем?", color = if (state.errorMessage != null) Meadow.CoralEdge else Oyla.Ink, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Arriving(1) {
                    Puffy({ viewModel.setPane(HubPane.WHO) }, Modifier.fillMaxWidth(), 112.dp, Meadow.Coral, Meadow.CoralEdge, 34.dp, 9.dp) {
                        Ornament(Color(0x33FFE9B8), Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(24.dp))
                        Row(Modifier.fillMaxSize().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            Box(Modifier.size(64.dp).clip(CircleShape).background(Meadow.Paper), contentAlignment = Alignment.Center) {
                                Icon(Icons.Rounded.PlayArrow, null, tint = Color(0xFFCF4B28), modifier = Modifier.size(48.dp))
                            }
                            Text("Начать занятие", color = Color.White, fontSize = 27.sp, lineHeight = 30.sp, fontWeight = FontWeight.Black, maxLines = 2)
                        }
                    }
                }
                Arriving(2) {
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Tile("Дети", Icons.Rounded.ChildCare, Meadow.Honey, Meadow.HoneyEdge, Modifier.weight(1f)) { viewModel.setPane(HubPane.HOME) }
                        Tile("Наборы игр", Icons.Rounded.Extension, Meadow.Teal, Meadow.TealEdge, Modifier.weight(1f), viewModel::browsePacks)
                    }
                }
                state.recentChildren.firstOrNull()?.takeIf { state.lastLessons[it.id] != null }?.let { child ->
                    Arriving(3) {
                        Puffy({ viewModel.pickForLesson(child.id) }, Modifier.fillMaxWidth(), 60.dp, Brush.verticalGradient(listOf(Meadow.Paper, Meadow.Paper)), Meadow.PaperEdge, 30.dp, 5.dp) {
                            Row(Modifier.fillMaxSize().padding(start = 9.dp, end = 18.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                FriendAvatar(child, 44.dp)
                                Text("Ещё раз: ${child.firstName}", color = Oyla.Ink, fontSize = 19.sp, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, tint = Color(0xFFCF4B28))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Tile(label: String, icon: ImageVector, face: Brush, edge: Color, modifier: Modifier, onClick: () -> Unit) {
    Puffy(onClick, modifier, 118.dp, face, edge, 28.dp, 7.dp) {
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically)) {
            Icon(icon, null, tint = Oyla.Ink, modifier = Modifier.size(48.dp))
            Text(label, color = Oyla.Ink, fontSize = 20.sp, fontWeight = FontWeight.Black, maxLines = 1)
        }
    }
}

// ——— Shared pieces of the painted world ———

/** A thick painted button standing on its own edge; it sinks when touched. No alpha layers: Android 9 cuts them. */
@Composable
internal fun Puffy(onClick: () -> Unit, modifier: Modifier, height: Dp, face: Brush, edge: Color, corner: Dp, depth: Dp, content: @Composable BoxScope.() -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val drop by animateDpAsState(if (pressed) depth - 2.dp else 0.dp, label = "puffy")
    val shape = RoundedCornerShape(corner)
    Box(modifier.height(height + depth)) {
        Box(Modifier.matchParentSize().padding(top = depth).clip(shape).background(edge))
        Box(
            Modifier.fillMaxWidth().offset(y = drop).height(height).clip(shape).background(face).border(3.dp, edge, shape)
                .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick),
            content = content
        )
    }
}

/** Slides up into place with a soft bounce, one after another. */
@Composable
internal fun Arriving(order: Int, content: @Composable () -> Unit) {
    val shift = remember { Animatable(1f) }
    LaunchedEffect(Unit) { delay(60L + order * 80L); shift.animateTo(0f, Oyla.bouncy()) }
    Box(Modifier.graphicsLayer { translationY = shift.value * 56.dp.toPx() }) { content() }
}

/** A row of ram-horn curls («қошқар мүйіз»), the same curl that Oylik wears. */
@Composable
private fun Ornament(color: Color, modifier: Modifier) {
    Canvas(modifier) {
        val step = size.height * 1.9f
        val r = size.height * 0.26f
        val curl = Path().apply {
            moveTo(0f, size.height)
            cubicTo(0f, size.height * .2f, -r * 2.6f, size.height * .05f, -r * 2.5f, size.height * .5f)
            cubicTo(-r * 2.4f, size.height * .8f, -r * 1.2f, size.height * .75f, -r * 1.4f, size.height * .45f)
            moveTo(0f, size.height)
            cubicTo(0f, size.height * .2f, r * 2.6f, size.height * .05f, r * 2.5f, size.height * .5f)
            cubicTo(r * 2.4f, size.height * .8f, r * 1.2f, size.height * .75f, r * 1.4f, size.height * .45f)
        }
        val count = (size.width / step).toInt()
        val start = (size.width - (count - 1) * step) / 2
        repeat(count) { i -> translate(left = start + i * step) { drawPath(curl, color, style = Stroke(size.height * .13f, cap = StrokeCap.Round)) } }
        drawLine(color, Offset(0f, size.height), Offset(size.width, size.height), size.height * .13f)
    }
}
