package kz.oyla.app.ui.lesson

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import kz.oyla.app.data.remote.dto.ChildSkill
import kz.oyla.app.ui.theme.Oyla

private val Changed = Color(0xFFFFE9B8)
private val GoalRed = Color(0xFFC44422)

/** One petal opened: its subsections on the left, on the right skills with four seeds each. Nothing is stored until «Сохранить». */
@Composable
internal fun SkillSectionScreen(state: ManagedLessonLaunchState, viewModel: ManagedLessonLaunchViewModel) {
    val child = state.child ?: return
    val section = state.section ?: return
    val draft = state.draft
    val group = SkillGroup.of(Oyla.domainNumber(section.code))
    val list = subsections(section, state.tabletOnly)
    val open = list.firstOrNull { it.first == state.openSubsection } ?: list.firstOrNull()
    fun acquired(skills: List<ChildSkill>) = skills.count { (draft.score(it) ?: 0) >= it.maxScore }

    PaintedPane {
        Column(Modifier.fillMaxSize()) {
            ProfileHeader(child, Oyla.domainShort(section.code), state.skillsSaved ?: "${shortName(child)} · освоено ${acquired(section.skills)} из ${section.skills.size}", state.errorMessage, viewModel::back) {
                if (draft.count > 0 || state.savingSkills) {
                    if (!state.savingSkills) PaperPill("Отменить", onClick = viewModel::undoSkills)
                    CoralButton(if (state.savingSkills) "Сохраняем…" else "Сохранить · ${draft.count}", height = 50.dp, fontSize = 17.sp, face = SaveFace, edge = SaveEdge) { viewModel.saveSkills() }
                } else {
                    PaperPill("Только для планшета", pressed = state.tabletOnly) { viewModel.setTabletOnly(!state.tabletOnly) }
                    CoralButton("Играть в этот раздел", height = 50.dp, fontSize = 17.sp) { viewModel.buildForDomain(section.code) }
                }
            }
            Row(Modifier.weight(1f).fillMaxWidth().padding(start = 28.dp, end = 28.dp, top = 16.dp, bottom = 20.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                PaperCard(Modifier.width(282.dp).fillMaxHeight()) {
                    val scroll = rememberLazyListState()
                    LaunchedEffect(section.code) { list.indexOfFirst { it.first == open?.first }.takeIf { it > 0 }?.let { scroll.scrollToItem(it) } }
                    LazyColumn(state = scroll, contentPadding = PaddingValues(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        items(list, key = { it.first }) { (name, skills) ->
                            Row(
                                Modifier.fillMaxWidth().heightIn(min = 54.dp).clip(RoundedCornerShape(16.dp)).background(if (name == open?.first) group.soft else Color.Transparent)
                                    .clickable(role = Role.Tab) { viewModel.openSubsection(name) }.padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(name, color = Oyla.Ink, fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                Text("${acquired(skills)}/${skills.size}", color = group.deep, fontSize = 15.sp, fontWeight = FontWeight.Black, maxLines = 1)
                            }
                        }
                    }
                }
                PaperCard(Modifier.weight(1f).fillMaxHeight()) {
                    if (open == null) Text("Для планшета в этом разделе ничего нет: эти навыки проверяют вживую.", color = PaperMuted, fontSize = 17.sp, lineHeight = 24.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(20.dp))
                    else Column {
                        Text(open.first, color = Oyla.Ink, fontSize = 20.sp, lineHeight = 24.sp, fontWeight = FontWeight.Black, maxLines = 2, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 10.dp))
                        val scroll = rememberLazyListState()
                        LaunchedEffect(open.first) { scroll.scrollToItem(0) }
                        LazyColumn(Modifier.weight(1f), state = scroll) {
                            items(open.second, key = { it.id }) { SkillRow(it, draft, group, viewModel) }
                        }
                    }
                }
            }
        }
        if (state.askToSave) AskToSave(viewModel)
    }
}

@Composable
private fun SkillRow(skill: ChildSkill, draft: SkillDraft, group: SkillGroup, viewModel: ManagedLessonLaunchViewModel) {
    val score = draft.score(skill)
    val goal = draft.isGoal(skill)
    val face by animateColorAsState(if (draft.changes(skill)) Changed else Meadow.Paper, label = "row")
    val note = when {
        skill.id in draft.marks -> "было: ${scoreWord(skill.score)}"
        skill.tablet == "NONE" -> "только вживую"
        skill.tablet == "PARTIAL" -> "частично вживую"
        else -> null
    }
    Column(Modifier.fillMaxWidth().background(face)) {
        Box(Modifier.fillMaxWidth().height(2.dp).background(PaperLine))
        Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 20.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(1f)) {
                Text(skill.title, color = Oyla.Ink, fontSize = 17.sp, lineHeight = 21.sp, fontWeight = FontWeight.Bold)
                if (note != null) Text(note, color = PaperMuted, fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium)
            }
            // A learned skill is not offered for learning.
            if (goal || (score ?: 0) < skill.maxScore) Box(Modifier.width(74.dp).height(44.dp).clickable(role = Role.Switch) { viewModel.toggleGoal(skill) }, contentAlignment = Alignment.Center) {
                Box(Modifier.fillMaxWidth().height(30.dp).clip(CircleShape).background(if (goal) GoalRed else Meadow.Paper).border(2.dp, if (goal) GoalRed else Meadow.PaperEdge, CircleShape), contentAlignment = Alignment.Center) {
                    Text(if (goal) "учим" else "учить", color = if (goal) Color.White else PaperMuted, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }
            }
            Row {
                (1..skill.maxScore).forEach { n ->
                    Box(Modifier.width(34.dp).height(44.dp).clickable(role = Role.Button) { viewModel.tapSeed(skill, n) }.semantics { contentDescription = "${skill.title}: ${scoreWord(n)}" }, contentAlignment = Alignment.Center) {
                        Seed(n <= (score ?: 0), group, 22.dp)
                    }
                }
            }
            Text(scoreWord(score), color = if (score == null) PaperMuted else group.deep, fontSize = 14.sp, lineHeight = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(100.dp))
        }
    }
}

@Composable
private fun AskToSave(viewModel: ManagedLessonLaunchViewModel) = Dialog(viewModel::stayInSection) {
    PaperCard(Modifier.width(440.dp)) {
        Column(Modifier.padding(horizontal = 28.dp, vertical = 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text("Сохранить отметки?", color = Oyla.Ink, fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.Black)
            Text("Вы изменили навыки и ещё не сохранили их.", color = PaperMuted, fontSize = 17.sp, lineHeight = 24.sp, fontWeight = FontWeight.Medium)
            CoralButton("Сохранить и выйти", Modifier.fillMaxWidth(), height = 54.dp, fontSize = 18.sp, face = SaveFace, edge = SaveEdge) { viewModel.saveSkills(thenLeave = true) }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                PaperPill("Не сохранять", Modifier.weight(1f), onClick = viewModel::leaveWithoutSaving)
                PaperPill("Остаться", Modifier.weight(1f), onClick = viewModel::stayInSection)
            }
        }
    }
}
