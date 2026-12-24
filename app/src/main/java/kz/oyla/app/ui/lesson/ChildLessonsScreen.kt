package kz.oyla.app.ui.lesson

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kz.oyla.app.data.remote.dto.ChildLesson
import kz.oyla.app.data.remote.dto.ChildLessonGame
import kz.oyla.app.data.remote.dto.HelpLevel
import kz.oyla.app.ui.theme.Oyla

private class How(val words: String, val dot: Color, val face: Color, val ink: Color)

private val Alone = How("без помощи", SkillGroup.MIND.main, SkillGroup.MIND.soft, SkillGroup.MIND.deep)
private val Prompted = How("с подсказкой", SkillGroup.SPEECH.main, SkillGroup.SPEECH.soft, SkillGroup.SPEECH.deep)
private val Together = How("вместе, рука в руке", SkillGroup.BODY.main, SkillGroup.BODY.soft, SkillGroup.BODY.deep)
private val Drawn = How("порисовали", SkillGroup.MIND.main, SkillGroup.MIND.soft, SkillGroup.MIND.deep)
private val Skipped = How("пропустили", Meadow.Paper, Color(0xFFF1E8D6), PaperMuted)
private val NotReached = How("не дошли", Meadow.Paper, Color(0xFFF1E8D6), PaperMuted)

private fun how(game: ChildLessonGame) = when (game.result) {
    "SOLVED" -> when (game.helpLevel) { HelpLevel.SELF -> Alone; HelpLevel.PROMPT -> Prompted; HelpLevel.HAND -> Together }
    "PLAYED" -> Drawn
    "SKIPPED" -> Skipped
    else -> NotReached
}

/** «Занятия»: lessons by day on the left, on the right how each game went and which skills grew. */
@Composable
internal fun ChildLessonsScreen(state: ManagedLessonLaunchState, viewModel: ManagedLessonLaunchViewModel) {
    val child = state.child ?: return
    val lessons = state.childLessons.orEmpty()
    val open = lessons.firstOrNull { it.id == state.openLesson } ?: lessons.firstOrNull()
    PaintedPane {
        Column(Modifier.fillMaxSize()) {
            ProfileHeader(child, "Занятия", listOfNotNull(shortName(child), lessonsInMonth(lessons)).joinToString(" · "), state.errorMessage, viewModel::back) {
                if (open != null) CoralButton("Повторить это занятие", height = 50.dp, fontSize = 17.sp, icon = Icons.Rounded.Replay) { viewModel.repeatLesson(open) }
            }
            Row(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 28.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                LazyColumn(Modifier.width(300.dp).fillMaxHeight(), contentPadding = PaddingValues(top = 16.dp, bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(lessons, key = { it.id }) { LessonCard(it, it.id == open?.id) { viewModel.pickLesson(it.id) } }
                }
                if (open != null) PaperCard(Modifier.weight(1f).fillMaxHeight().padding(top = 16.dp, bottom = 20.dp)) { LessonDetails(open) }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LessonCard(lesson: ChildLesson, on: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    Column(
        Modifier.fillMaxWidth().heightIn(min = 88.dp).clip(shape).background(if (on) Color(0xFFFFE9B8) else Meadow.Paper)
            .border(if (on) 3.dp else 2.dp, if (on) Meadow.HoneyEdge else Meadow.PaperEdge, shape).clickable(role = Role.Tab, onClick = onClick).padding(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp, Alignment.CenterVertically)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(dayOf(lesson.startedAt), color = Oyla.Ink, fontSize = 18.sp, fontWeight = FontWeight.Black, maxLines = 1, modifier = Modifier.alignByBaseline())
            Text(weekdayOf(lesson.startedAt), color = PaperMuted, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.alignByBaseline())
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            lesson.games.forEach { Box(Modifier.size(18.dp).clip(CircleShape).background(how(it).dot).border(2.dp, PaperMuted, CircleShape)) }
        }
    }
}

@Composable
private fun LessonDetails(lesson: ChildLesson) {
    val scroll = rememberLazyListState()
    LaunchedEffect(lesson.id) { scroll.scrollToItem(0) }
    LazyColumn(state = scroll, contentPadding = PaddingValues(horizontal = 24.dp, vertical = 18.dp)) {
        item {
            Row(Modifier.fillMaxWidth().padding(bottom = 14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(lessonHead(lesson), color = Oyla.Ink, fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.Black, modifier = Modifier.weight(1f).alignByBaseline())
                lesson.specialistName?.let { Text(it, color = PaperMuted, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, modifier = Modifier.alignByBaseline()) }
            }
        }
        items(lesson.games.chunked(2)) { pair ->
            Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                pair.forEach { game ->
                    val how = how(game)
                    Column(Modifier.weight(1f).heightIn(min = 60.dp).clip(RoundedCornerShape(16.dp)).background(how.face).padding(horizontal = 14.dp, vertical = 9.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(game.title, color = Oyla.Ink, fontSize = 17.sp, lineHeight = 21.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(how.words, color = how.ink, fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold)
                    }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        item {
            Text(if (lesson.grown.isEmpty()) "В этот раз без новых шагов" else "Подросло", color = Oyla.Ink, fontSize = 19.sp, lineHeight = 24.sp, fontWeight = FontWeight.Black, modifier = Modifier.padding(top = 8.dp, bottom = 12.dp))
        }
        items(lesson.grown, key = { it.skillId }) { grown ->
            Box(Modifier.fillMaxWidth().height(2.dp).background(PaperLine))
            Row(Modifier.fillMaxWidth().heightIn(min = 46.dp).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(grown.title, color = Oyla.Ink, fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Text(scoreWord(grown.from), color = PaperMuted, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, tint = Oyla.Ink, modifier = Modifier.size(18.dp))
                Text(scoreWord(grown.to), color = SkillGroup.MIND.deep, fontSize = 16.sp, fontWeight = FontWeight.Black)
            }
        }
    }
}
