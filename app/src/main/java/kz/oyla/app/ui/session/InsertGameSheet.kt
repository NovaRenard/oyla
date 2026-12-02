package kz.oyla.app.ui.session

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kz.oyla.app.data.remote.dto.DeviceGame
import kz.oyla.app.data.remote.dto.LessonPlanItemInput
import kz.oyla.app.data.remote.dto.PlanItemDto
import kz.oyla.app.ui.lesson.GameBadge
import kz.oyla.app.ui.lesson.GameGroups
import kz.oyla.app.ui.lesson.gameLabel
import kz.oyla.app.ui.lesson.tilesFor

private val Ink = Color(0xFF0B2869)
private val Muted = Color(0xFF5B6680)
private val Blue = Color(0xFF256BF1)
private val Line = Color(0xFFE2E7F0)

/**
 * «Вставить игру» during a lesson: a side panel over the pult. Quick picks first (go back to what did not work,
 * the current game easier, a break), then any library game with level and repeats.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun InsertGameSheet(
    games: List<DeviceGame>,
    plan: List<PlanItemDto>,
    current: PlanItemDto?,
    onDismiss: () -> Unit,
    onInsert: (List<LessonPlanItemInput>, Boolean) -> Unit
) {
    val byId = remember(games) { games.associateBy { it.id } }
    var picked by remember { mutableStateOf<DeviceGame?>(null) }
    var level by remember { mutableIntStateOf(1) }
    var count by remember { mutableIntStateOf(1) }
    var startNow by remember { mutableStateOf(true) }

    val quick = buildList {
        current?.let { cur ->
            plan.lastOrNull { it.position < cur.position && it.status == "COMPLETED" && (it.skipped || it.incorrectAttempts > 0) }?.let { trouble ->
                add("Вернуться к «${gameLabel(trouble.activityType)}» — не получилось" to LessonPlanItemInput(trouble.sourceExerciseId, 1, trouble.level))
            }
            val game = byId[cur.sourceExerciseId]
            if (game?.generated == true && (cur.level ?: 1) > 1) {
                add("«${gameLabel(cur.activityType)}» полегче, ур. ${(cur.level ?: 2) - 1}" to LessonPlanItemInput(cur.sourceExerciseId, 1, (cur.level ?: 2) - 1))
            }
        }
        games.firstOrNull { it.activityType == "POP" && it.generated }?.let { add("Отдых: «Шарики»" to LessonPlanItemInput(it.id, 1, 1)) }
    }

    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier.fillMaxSize().background(Color(0x730B142D))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDismiss)
        )
        Column(
            Modifier.align(Alignment.CenterEnd).width(600.dp).fillMaxHeight()
                .clip(RoundedCornerShape(topStart = 26.dp, bottomStart = 26.dp)).background(Color.White)
                .safeDrawingPadding()
                .padding(horizontal = 24.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Вставить игру", color = Ink, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Text(current?.let { "Встанет сразу после «${gameLabel(it.activityType)}»" } ?: "Встанет после текущего задания", color = Muted, fontSize = 14.sp)
                }
                Box(Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(Color(0xFFF3F5FA)).clickable(onClick = onDismiss), contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.Close, "Закрыть", tint = Ink)
                }
            }
            if (quick.isNotEmpty()) {
                Text("БЫСТРО", color = Muted, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.4.sp)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    quick.forEachIndexed { index, (label, item) ->
                        Text(
                            label, color = if (index == 0) Color(0xFF1F4FD1) else Ink, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                            modifier = Modifier.clip(RoundedCornerShape(14.dp))
                                .background(if (index == 0) Color(0xFFEAF4FF) else Color.White)
                                .border(1.dp, if (index == 0) Color(0xFFCFE0FF) else Line, RoundedCornerShape(14.dp))
                                .clickable { onInsert(listOf(item), startNow) }
                                .padding(horizontal = 14.dp, vertical = 12.dp)
                        )
                    }
                }
            }
            Text("ЛЮБАЯ ИГРА", color = Muted, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.4.sp)
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val handMade = GameGroups.flatMap { (_, types) -> tilesFor(games, types, generated = false) }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    (GameGroups.flatMap { (_, types) -> tilesFor(games, types) } + handMade).forEach { (game, label) ->
                        val selected = picked?.id == game.id
                        Row(
                            Modifier.width(166.dp).height(56.dp).clip(RoundedCornerShape(14.dp))
                                .background(if (selected) Color(0xFFE7F0FF) else Color.White)
                                .border(if (selected) 2.dp else 1.dp, if (selected) Blue else Line, RoundedCornerShape(14.dp))
                                .clickable { picked = game; level = game.level ?: 1 }
                                .padding(horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            GameBadge(game.activityType, size = 32.dp, iconSize = 18.dp)
                            Text(label, color = Ink, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 15.sp)
                        }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.Bottom) {
                if (picked?.generated != false) Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Уровень", color = Muted, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Row(Modifier.clip(RoundedCornerShape(12.dp)).background(Color(0xFFF3F5FA)).padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        (1..3).forEach { n ->
                            Box(
                                Modifier.size(width = 44.dp, height = 40.dp).clip(RoundedCornerShape(9.dp)).background(if (level == n) Blue else Color.White).clickable { level = n },
                                contentAlignment = Alignment.Center
                            ) { Text("$n", color = if (level == n) Color.White else Muted, fontSize = 16.sp, fontWeight = FontWeight.Bold) }
                        }
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Сколько раз", color = Muted, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Row(Modifier.clip(RoundedCornerShape(12.dp)).background(Color(0xFFF3F5FA)).padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Stepper("−") { count = (count - 1).coerceAtLeast(1) }
                        Text("×$count", color = Ink, fontSize = 17.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.widthIn(min = 44.dp))
                        Stepper("+") { count = (count + 1).coerceAtMost(10) }
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { startNow = !startNow }) {
                Checkbox(checked = startNow, onCheckedChange = { startNow = it })
                Text("Начать её сразу, не дожидаясь конца текущего задания", color = Color(0xFF3A4660), fontSize = 14.sp)
            }
            val game = picked
            Button(
                onClick = { if (game != null) onInsert(listOf(LessonPlanItemInput(game.id, count, level.takeIf { game.generated })), startNow) },
                enabled = game != null,
                shape = RoundedCornerShape(18.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Blue),
                modifier = Modifier.fillMaxWidth().height(60.dp)
            ) {
                Text(
                    game?.let { "Вставить «${if (it.generated) gameLabel(it.activityType) else it.title}» ×$count" + if (it.generated) " · ур. $level" else "" } ?: "Выберите игру",
                    fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun Stepper(text: String, onClick: () -> Unit) {
    Box(Modifier.size(40.dp).clip(RoundedCornerShape(9.dp)).background(Color.White).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Text(text, color = Ink, fontSize = 20.sp, fontWeight = FontWeight.Bold)
    }
}
