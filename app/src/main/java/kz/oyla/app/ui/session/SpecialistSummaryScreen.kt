package kz.oyla.app.ui.session

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kz.oyla.app.data.remote.dto.HelpLevel
import kz.oyla.app.data.remote.dto.LessonExerciseRow
import kz.oyla.app.data.remote.dto.LessonMarkInput
import kz.oyla.app.data.remote.dto.LessonMarksResult
import kz.oyla.app.data.remote.dto.LessonMarksSummary
import kz.oyla.app.data.remote.dto.LessonSkillRow
import kz.oyla.app.ui.lesson.GameBadge
import kz.oyla.app.ui.lesson.flowerValues
import kz.oyla.app.ui.skills.SkillFlower
import kz.oyla.app.ui.theme.Chip
import kz.oyla.app.ui.theme.Oyla
import kz.oyla.app.ui.theme.PressableButton
import kz.oyla.app.ui.theme.SoftButton

/**
 * «Итог занятия» (mockup «Итог»): what the lesson trained, a proposed 0–4 mark per skill that the specialist can
 * change or leave out, a comment, and one coral «Сохранить и отправить». After it the «Отправлено» screen shows
 * how the flower grew.
 */
@Composable
fun SpecialistSummaryScreen(viewModel: SpecialistSessionViewModel, onCompleted: () -> Unit) {
    val state by viewModel.uiState.collectAsState()
    LaunchedEffect(Unit) { if (state.marksResult == null) viewModel.restoreActiveSession() }
    LaunchedEffect(state.session?.sessionId) { if (state.session != null) viewModel.loadMarks() }
    LaunchedEffect(state.sessionEndedId) {
        if (state.sessionEndedId != null && state.marksResult == null) { viewModel.consumeSessionEnd(); onCompleted() }
    }
    BackHandler(enabled = true) { }
    Box(Modifier.fillMaxSize().background(Oyla.Page).safeDrawingPadding()) {
        val result = state.marksResult
        val marks = state.marks
        when {
            result != null -> SentScreen(marks, result) { viewModel.clearMarksResult(); onCompleted() }
            marks != null -> MarksScreen(marks, state.marksSaving, state.marksError, viewModel, onCompleted)
            else -> Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                if (state.marksLoading || state.isLoading || state.marksError == null) CircularProgressIndicator(color = Oyla.Teal)
                else {
                    Text(state.marksError ?: "", color = Oyla.Ink, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(16.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        SoftButton("Повторить", { viewModel.loadMarks(force = true) })
                        PressableButton("Закончить без отметок", { viewModel.completeSession(onCompleted) }, enabled = !state.isLoading)
                    }
                }
            }
        }
    }
}

// ——— Marks ———

@Composable
private fun MarksScreen(
    marks: LessonMarksSummary, saving: Boolean, error: String?, viewModel: SpecialistSessionViewModel, onCompleted: () -> Unit
) {
    val scores = remember(marks.sessionId) { mutableStateMapOf<String, Int>().apply { marks.skills.forEach { put(it.skillId, it.savedScore ?: it.proposedScore) } } }
    val included = remember(marks.sessionId) { mutableStateMapOf<String, Boolean>().apply { marks.skills.forEach { put(it.skillId, it.savedScore != null || it.include) } } }
    var comment by remember(marks.sessionId) { mutableStateOf(marks.savedNote.orEmpty()) }
    var sendToCrm by remember(marks.sessionId) { mutableStateOf(marks.crmLinked) }
    var confirmSkip by remember { mutableStateOf(false) }
    val chosen = marks.skills.filter { included[it.skillId] == true }

    Column(Modifier.fillMaxSize()) {
        SummaryHeader(marks)
        Row(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Column(
                Modifier.width(330.dp).fillMaxHeight().clip(RoundedCornerShape(26.dp)).background(Oyla.Card).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Задания · ${marks.exercisesDone} из ${marks.exercisesTotal}", color = Oyla.Ink, fontSize = 17.sp, fontWeight = FontWeight.Black)
                LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(marks.exercises, key = { it.position }) { ExerciseLine(it) }
                }
            }
            Column(
                Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(26.dp)).background(Oyla.Card).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Навыки · отмечено ${chosen.size} из ${marks.skills.size}", color = Oyla.Ink, fontSize = 17.sp, fontWeight = FontWeight.Black)
                        Text("Оценку предложила Ойла по ответам. Нажмите цифру, чтобы поменять; галочка — отправить.",
                            color = Oyla.Muted, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                    }
                    ScoreKey()
                }
                if (marks.skills.isEmpty()) Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text("Эти игры пока не привязаны к навыкам ABLLS.\nОтметок нет — можно просто закончить.", color = Oyla.Muted, fontSize = 15.sp,
                        fontWeight = FontWeight.Bold, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                } else LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(marks.skills, key = { it.skillId }) { skill ->
                        SkillMarkRow(
                            skill, scores[skill.skillId] ?: skill.proposedScore, included[skill.skillId] == true,
                            onScore = { scores[skill.skillId] = it; included[skill.skillId] = true },
                            onInclude = { included[skill.skillId] = it }
                        )
                    }
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().background(Oyla.Card).padding(horizontal = 22.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            OutlinedTextField(
                value = comment, onValueChange = { comment = it.take(1500) }, singleLine = true,
                placeholder = { Text("Комментарий к занятию (уйдёт в CRM)") }, modifier = Modifier.weight(1f)
            )
            if (marks.crmLinked) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("В CRM", color = Oyla.Ink, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                Switch(sendToCrm, { sendToCrm = it }, colors = SwitchDefaults.colors(checkedTrackColor = Oyla.Teal, checkedThumbColor = Color.White))
            }
            SoftButton("Без отметок", { confirmSkip = true }, enabled = !saving)
            PressableButton(
                when {
                    saving -> "Сохраняем…"
                    chosen.isEmpty() -> "Закончить занятие"
                    marks.crmLinked && sendToCrm -> "Отправить · ${chosen.size}"
                    else -> "Сохранить · ${chosen.size}"
                },
                {
                    viewModel.saveMarks(chosen.map { LessonMarkInput(it.skillId, scores[it.skillId] ?: it.proposedScore) }, comment, marks.crmLinked && sendToCrm)
                },
                Modifier.widthIn(min = 230.dp), enabled = !saving, height = 56.dp
            )
        }
        error?.let {
            Text(it, color = Oyla.Coral, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.fillMaxWidth().background(Oyla.CoralSoft).padding(horizontal = 22.dp, vertical = 6.dp))
        }
    }
    if (confirmSkip) AlertDialog(
        onDismissRequest = { confirmSkip = false },
        title = { Text("Закончить без отметок?") },
        text = { Text("Ответы ребёнка сохранятся, но оценки навыков не изменятся и в CRM ничего не уйдёт.") },
        confirmButton = { TextButton(onClick = { confirmSkip = false; viewModel.completeSession(onCompleted) }) { Text("Закончить", color = Oyla.Coral) } },
        dismissButton = { TextButton(onClick = { confirmSkip = false }) { Text("Назад к отметкам") } }
    )
}

@Composable
private fun SummaryHeader(marks: LessonMarksSummary) {
    Row(
        Modifier.fillMaxWidth().background(Oyla.Card).padding(horizontal = 22.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Box(Modifier.size(48.dp).clip(CircleShape).background(Oyla.Amber), contentAlignment = Alignment.Center) {
            Text(marks.childName.take(1), color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Black)
        }
        Column(Modifier.weight(1f)) {
            Text("Итог занятия · ${marks.childName}", color = Oyla.Ink, fontSize = 22.sp, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(listOfNotNull(marks.specialistName, formatTime(marks.durationMs), "заданий ${marks.exercisesDone} из ${marks.exercisesTotal}").joinToString(" · "),
                color = Oyla.Muted, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        }
        HelpCount("Сам", marks.helpSelf, Oyla.HelpSelf)
        HelpCount("С подсказкой", marks.helpPrompt, Oyla.HelpPrompt)
        HelpCount("Рукой", marks.helpHand, Oyla.HelpHand)
    }
}

@Composable
private fun HelpCount(label: String, count: Int, color: Color) {
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(Oyla.Soft).padding(start = 6.dp, end = 12.dp, top = 5.dp, bottom = 5.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(Modifier.size(28.dp).clip(CircleShape).background(color), contentAlignment = Alignment.Center) {
            Text("$count", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Black)
        }
        Text(label, color = Oyla.Ink, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
    }
}

@Composable
private fun ExerciseLine(row: LessonExerciseRow) {
    val (mark, color) = when (row.result) {
        "SOLVED" -> (if (row.errors == 0) "✓" else "✓ ${row.errors}×") to Oyla.Teal
        "SKIPPED" -> "пропущено" to Oyla.Muted
        else -> "не дошли" to Color(0xFFB5BDCF)
    }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Oyla.Soft).padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        GameBadge(row.activityType, size = 30.dp, iconSize = 16.dp)
        Text(row.title, color = Oyla.Ink, fontSize = 13.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (row.result == "SOLVED" && row.helpLevel != HelpLevel.SELF) Box(Modifier.size(10.dp).clip(CircleShape).background(helpColor(row.helpLevel)))
        Text(mark, color = color, fontSize = 13.sp, fontWeight = FontWeight.Black)
    }
}

@Composable
private fun SkillMarkRow(skill: LessonSkillRow, score: Int, include: Boolean, onScore: (Int) -> Unit, onInclude: (Boolean) -> Unit) {
    val bg by animateColorAsState(if (include) Oyla.Soft else Oyla.Card, label = "row")
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(bg).border(1.dp, Oyla.Line, RoundedCornerShape(16.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        CheckBox(include) { onInclude(!include) }
        Box(Modifier.size(10.dp).clip(CircleShape).background(Oyla.domainColor(skill.category)))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(skill.code, color = Oyla.Muted, fontSize = 12.sp, fontWeight = FontWeight.Black)
                if (skill.isGoal) Icon(Icons.Outlined.Star, "Цель", tint = Oyla.Coral, modifier = Modifier.size(15.dp))
                Text(skill.title, color = Oyla.Ink, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                skill.outcomes.take(10).forEach { o ->
                    Box(Modifier.size(12.dp).clip(CircleShape).background(if (o.solved) helpColor(o.helpLevel) else Oyla.Line))
                }
                Text(outcomeText(skill), color = Oyla.Muted, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("было", color = Oyla.Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            MiniScore(skill.previousScore, 26.dp)
        }
        Text("→", color = Oyla.Muted, fontSize = 18.sp, fontWeight = FontWeight.Black)
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            (0..skill.maxScore.coerceIn(1, 4)).forEach { value ->
                val on = value == score
                val size by animateFloatAsState(if (on) 40f else 32f, Oyla.bouncy(), label = "score")
                Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                    Box(
                        Modifier.size(size.dp).clip(RoundedCornerShape(11.dp)).background(if (on && include) Oyla.scoreColor(value) else Oyla.Card)
                            .border(if (on) 3.dp else 1.dp, if (on) Oyla.Ink else Oyla.Line, RoundedCornerShape(11.dp)).clickable { onScore(value) },
                        contentAlignment = Alignment.Center
                    ) {
                        Text("$value", color = if (on && include) Oyla.scoreInk(value) else Oyla.Ink, fontSize = 16.sp, fontWeight = FontWeight.Black)
                    }
                }
            }
        }
    }
}

private fun outcomeText(skill: LessonSkillRow): String {
    val solved = skill.outcomes.count { it.solved }
    val self = skill.outcomes.count { it.solved && it.helpLevel == HelpLevel.SELF && it.errors <= 1 }
    return if (skill.outcomes.isEmpty()) "нет ответов" else "решено $solved из ${skill.outcomes.size} · сам $self"
}

@Composable
private fun CheckBox(on: Boolean, onClick: () -> Unit) {
    val bg by animateColorAsState(if (on) Oyla.Teal else Oyla.Card, label = "check")
    Box(
        Modifier.size(28.dp).clip(RoundedCornerShape(8.dp)).background(bg).border(2.dp, if (on) Oyla.Teal else Oyla.Line, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) { if (on) Icon(Icons.Outlined.Check, "Отправить", tint = Color.White, modifier = Modifier.size(18.dp)) }
}

@Composable
private fun MiniScore(score: Int?, size: Dp) {
    Box(Modifier.size(size).clip(RoundedCornerShape(8.dp)).background(Oyla.scoreColor(score)), contentAlignment = Alignment.Center) {
        Text(score?.toString() ?: "–", color = Oyla.scoreInk(score), fontSize = (size.value * 0.5f).sp, fontWeight = FontWeight.Black)
    }
}

@Composable
private fun ScoreKey() {
    Column(horizontalAlignment = Alignment.End) {
        Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) { (0..4).forEach { MiniScore(it, 20.dp) } }
        Text("0 не умеет · 4 освоен", color = Oyla.Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
    }
}

// ——— Sent ———

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SentScreen(marks: LessonMarksSummary?, result: LessonMarksResult, onDone: () -> Unit) {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    Row(Modifier.fillMaxSize().padding(28.dp), horizontalArrangement = Arrangement.spacedBy(28.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (result.domainCodes.isNotEmpty()) SkillFlower(
                flowerValues(result.domainCodes, result.after), Modifier.fillMaxWidth().height(420.dp), maxSize = 420.dp, from = flowerValues(result.domainCodes, result.before),
                center = "${(result.totalAfter * 100).toInt()}%",
                caption = if (result.totalAfter > result.totalBefore) "было ${(result.totalBefore * 100).toInt()}%" else "освоено", delayMs = 300
            )
            Text("Цветок ${marks?.childName?.let { "— $it" }.orEmpty()}", color = Oyla.Muted, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            AnimatedVisibility(shown, enter = fadeIn() + scaleIn(initialScale = 0.8f)) {
                Box(Modifier.size(72.dp).clip(CircleShape).background(Oyla.Teal), contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.Check, null, tint = Color.White, modifier = Modifier.size(42.dp))
                }
            }
            Text(if (result.crm == "SENT") "Отправлено в CRM" else "Отметки сохранены", color = Oyla.Ink, fontSize = 32.sp, fontWeight = FontWeight.Black)
            CrmLine(result)
            if (result.grown.isNotEmpty()) {
                Text("Выросло · ${result.grown.size}", color = Oyla.Ink, fontSize = 18.sp, fontWeight = FontWeight.Black)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    result.grown.take(6).forEach { g ->
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Oyla.Card).padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(Modifier.size(10.dp).clip(CircleShape).background(Oyla.domainColor(g.category)))
                            Text(g.code, color = Oyla.Muted, fontSize = 12.sp, fontWeight = FontWeight.Black)
                            Text(g.title, color = Oyla.Ink, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            MiniScore(g.from, 26.dp)
                            Text("→", color = Oyla.Muted, fontSize = 16.sp, fontWeight = FontWeight.Black)
                            MiniScore(g.to, 26.dp)
                        }
                    }
                    if (result.grown.size > 6) Chip("и ещё ${result.grown.size - 6}", Oyla.TealSoft, Oyla.TealDeep)
                }
            } else Text("Отмечено навыков: ${result.saved}", color = Oyla.Muted, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            PressableButton("К детям", onDone, Modifier.widthIn(min = 240.dp), height = 58.dp)
        }
    }
}

@Composable
private fun CrmLine(result: LessonMarksResult) {
    val (text, bg, fg) = when (result.crm) {
        "SENT" -> Triple("Оценки ушли в карту ABLLS ребёнка в CRM", Oyla.TealSoft, Oyla.TealDeep)
        "NOT_LINKED" -> Triple("Ребёнок не связан с CRM — оценки сохранены в Ойле", Oyla.AmberSoft, Color(0xFF8A5A00))
        "NOT_REQUESTED" -> Triple("Сохранено в Ойле, в CRM не отправляли", Oyla.Soft, Oyla.Muted)
        else -> Triple("CRM не ответила${result.crmMessage?.let { ": $it" }.orEmpty()}. Оценки сохранены в Ойле.", Oyla.CoralSoft, Oyla.Coral)
    }
    Text(text, color = fg, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold,
        modifier = Modifier.clip(RoundedCornerShape(14.dp)).background(bg).padding(horizontal = 14.dp, vertical = 10.dp))
}
