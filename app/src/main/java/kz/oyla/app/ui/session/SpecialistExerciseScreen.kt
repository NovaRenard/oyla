package kz.oyla.app.ui.session

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Replay
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material3.Switch
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.NavigateNext
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.StopCircle
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Divider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kz.oyla.app.R
import kz.oyla.app.data.remote.SocketConnectionState
import kz.oyla.app.ui.components.OylaBackground
import kz.oyla.app.ui.components.OylaLogo
import kz.oyla.app.ui.components.OylaPrimaryButton
import kz.oyla.app.ui.theme.OylaBlue
import kz.oyla.app.ui.theme.OylaNavy
import kz.oyla.app.ui.theme.OylaTextMuted
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import kz.oyla.app.ui.play.ExerciseStage

@Composable
fun SpecialistExerciseScreen(
    viewModel: SpecialistSessionViewModel,
    onCompleted: () -> Unit,
    onOpenSummary: () -> Unit,
    onOpenSettings: () -> Unit,
    /** Library exercises for «Вставить игру»; empty on servers without the flexible plan. */
    games: List<kz.oyla.app.data.remote.dto.DeviceGame> = emptyList()
) {
    val state by viewModel.uiState.collectAsState()
    val exercise = state.exercise
    var showConfirmation by remember { mutableStateOf(false) }
    var showConnectionSettings by remember { mutableStateOf(false) }
    var showInsert by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { viewModel.restoreActiveSession() }
    LaunchedEffect(state.sessionEndedId) {
        if (state.sessionEndedId != null) { viewModel.consumeSessionEnd(); onCompleted() }
    }
    LaunchedEffect(state.session?.sessionId) { if (state.session != null) viewModel.loadCurrentExercise() }
    BackHandler(enabled = true) { }
    val childConnected = state.session?.childConnected == true

    val canInsert = state.plan != null && games.isNotEmpty()
    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize().background(PultBackground).safeDrawingPadding()) {
        PultTopBar(
            childName = state.session?.childName ?: "—", exercise = exercise, childConnected = childConnected,
            socketState = state.socketState, onSettings = { showConnectionSettings = true },
            plan = state.plan, onStep = viewModel::gotoExercise, onInsert = if (canInsert) ({ showInsert = true }) else null
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Column(Modifier.weight(.6f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Задание ${exercise.currentPosition} из ${exercise.totalExercises}",
                        color = PultMuted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.width(10.dp))
                    StatusChip(exercise.exerciseStatus)
                    state.currentPlanItem?.let { current ->
                        val plan = state.plan.orEmpty()
                        val sameType = plan.filter { it.sourceExerciseId == current.sourceExerciseId }
                        val label = buildString {
                            append(kz.oyla.app.ui.lesson.gameLabel(current.activityType))
                            if (sameType.size > 1) append(" · повтор ${sameType.indexOfFirst { it.isCurrent } + 1} из ${sameType.size}")
                            current.level?.let { append(" · ур. $it") }
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(label, color = Color(0xFF5B3DB8), fontSize = 12.sp, fontWeight = FontWeight.Bold,
                            modifier = Modifier.clip(RoundedCornerShape(50)).background(Color(0xFFEFE7FF)).padding(horizontal = 10.dp, vertical = 3.dp))
                    }
                    Spacer(Modifier.weight(1f))
                    Text("Экран ребёнка", color = PultMuted, fontSize = 13.sp)
                }
                Text(
                    exercise.exercise?.title ?: exercise.exercise?.instructionText ?: "Загружаем задание…",
                    color = PultInk, fontSize = 19.sp, fontWeight = FontWeight.Bold, maxLines = 1
                )
                Box(
                    Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(18.dp)).background(Color.White),
                    contentAlignment = Alignment.Center
                ) {
                    if (exercise.exercise?.activityType == "WHITEBOARD") {
                        Box(Modifier.fillMaxSize().padding(10.dp)) {
                            ActivityRenderer(
                                exercise = exercise, isSpecialist = true, mediaToken = viewModel.mediaToken, selectedAnswer = exercise.latestAnswer,
                                onSelectTool = viewModel::selectWhiteboardTool, onSelectColor = viewModel::selectWhiteboardColor, onSelectBrush = viewModel::selectWhiteboardBrush,
                                onStrokeStart = viewModel::beginWhiteboardStroke, onStrokePoint = viewModel::appendWhiteboardPoint, onStrokeEnd = viewModel::endWhiteboardStroke,
                                onUndo = viewModel::whiteboardUndo, onClear = viewModel::whiteboardClear, onChildPermission = viewModel::setChildDrawingEnabled
                            )
                        }
                    } else if (exercise.exercise != null) {
                        Box(Modifier.fillMaxWidth().aspectRatio(16f / 10f)) {
                            ExerciseStage(state = exercise, specialistView = true, mediaToken = viewModel.mediaToken, calm = state.calm)
                        }
                    } else {
                        Text("Задание появится здесь", color = PultMuted, fontSize = 16.sp)
                    }
                }
            }
            LivePanel(
                exercise = exercise, childConnected = childConnected, socketState = state.socketState,
                onShow = viewModel::launchExercise, onStart = viewModel::launchExercise, onCompleteExercise = viewModel::completeWhiteboardExercise,
                onNext = viewModel::nextExercise, onSummary = onOpenSummary, onComplete = { showConfirmation = true },
                help = HelpControls(
                    notice = state.helpNotice,
                    onHelp = viewModel::setHelp, onPrompt = viewModel::sendPrompt, onAnswerHelp = viewModel::setAnswerHelp
                ),
                flexible = if (state.plan != null) FlexibleControls(
                    canRepeat = state.currentPlanItem != null && !exercise.isCommandLoading,
                    canSkip = state.nextPendingItem != null && !exercise.isCommandLoading,
                    canInsert = canInsert && !exercise.isCommandLoading,
                    autoAdvance = state.autoAdvance, countdown = state.autoCountdown,
                    onRepeat = viewModel::repeatExercise, onSkip = viewModel::skipExercise,
                    onInsert = { showInsert = true }, onAutoAdvance = viewModel::setAutoAdvance
                ) else null,
                modifier = Modifier.weight(.4f).fillMaxHeight()
            )
        }
    }
    if (showInsert) InsertGameSheet(
        games = games, plan = state.plan.orEmpty(), current = state.currentPlanItem,
        onDismiss = { showInsert = false },
        onInsert = { items, startNow -> showInsert = false; viewModel.insertExercises(items, startNow) }
    )
    }
    if (showConfirmation) AlertDialog(
        onDismissRequest = { showConfirmation = false }, title = { Text("Закончить занятие?") },
        text = {
            Text(
                (if (exercise.planCompleted) "" else "Не все задания пройдены — непройденные в отметки не попадут. ") +
                    "Дальше итог: какие навыки тренировали и оценки 0–4 для CRM."
            )
        },
        confirmButton = { Button(onClick = { showConfirmation = false; onOpenSummary() }) { Text("К итогу") } },
        dismissButton = { Button(onClick = { showConfirmation = false }) { Text("Продолжить занятие") } }
    )
    if (showConnectionSettings) AlertDialog(
        onDismissRequest = { showConnectionSettings = false }, title = { Text("Статус подключения") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                ConnectionStatusLine("Сервер", serverLabel(state.socketState), serverColor(state.socketState))
                ConnectionStatusLine("Ребёнок", if (childConnected) "подключён" else "ожидание подключения", if (childConnected) Color(0xFF31B96A) else OylaTextMuted)
            }
        },
        confirmButton = { Button(onClick = { showConnectionSettings = false }) { Text("Закрыть") } },
        dismissButton = {
            Button(onClick = {
                showConnectionSettings = false
                onOpenSettings()
            }) { Text("Настройки устройства") }
        }
    )
}

private val PultBackground = Color(0xFFF3F5FA)
private val PultInk = Color(0xFF18213A)
private val PultMuted = Color(0xFF5B6680)
private val PultBlue = Color(0xFF1F4FD1)
private val PultGreen = Color(0xFF2EAD5B)
private val PultOrange = Color(0xFFF08C00)

@Composable
private fun PultTopBar(
    childName: String, exercise: ExerciseUiState, childConnected: Boolean, socketState: SocketConnectionState, onSettings: () -> Unit,
    plan: List<kz.oyla.app.data.remote.dto.PlanItemDto>? = null, onStep: (String) -> Unit = {}, onInsert: (() -> Unit)? = null
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().background(Color.White).padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(Color(0xFFFFB648)), contentAlignment = Alignment.Center) {
            Text(childName.trim().firstOrNull()?.uppercase() ?: "?", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp)
        }
        Spacer(Modifier.width(10.dp))
        Column {
            Text(childName, color = PultInk, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(if (childConnected && socketState == SocketConnectionState.CONNECTED) PultGreen else PultOrange))
                Spacer(Modifier.width(6.dp))
                Text(
                    (if (childConnected) "Ребёнок на связи" else "Ждём ребёнка") + " · " + formatTime(exercise.elapsedMillis),
                    color = PultMuted, fontSize = 13.sp
                )
            }
        }
        Spacer(Modifier.width(24.dp))
        if (plan != null) StepStrip(plan, onStep, onInsert, Modifier.weight(1f))
        else Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            (1..exercise.totalExercises.coerceAtLeast(1)).forEach { position ->
                val done = position < exercise.currentPosition || (position == exercise.currentPosition && exercise.exerciseStatus == ExerciseUiStatus.COMPLETED)
                val current = position == exercise.currentPosition && !done
                Box(Modifier.weight(1f).height(6.dp).clip(RoundedCornerShape(3.dp)).background(when { done -> PultGreen; current -> PultBlue; else -> Color(0xFFD5DBE8) }))
            }
        }
        Spacer(Modifier.width(16.dp))
        IconButton(onClick = onSettings) { Icon(Icons.Outlined.Settings, "Настройки подключения", tint = PultInk) }
    }
}

@Composable
private fun StatusChip(status: ExerciseUiStatus) {
    val (label, bg, fg) = when (status) {
        ExerciseUiStatus.PENDING -> Triple("Не показано", Color(0xFFEEF1F6), PultMuted)
        ExerciseUiStatus.SHOWN -> Triple("Ребёнок видит", Color(0xFFE6EDFF), PultBlue)
        ExerciseUiStatus.RUNNING -> Triple("Идёт", Color(0xFFE8F6EE), Color(0xFF1E7A43))
        ExerciseUiStatus.COMPLETED -> Triple("Выполнено", Color(0xFFE8F6EE), Color(0xFF1E7A43))
    }
    Text(label, color = fg, fontSize = 12.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(bg).padding(horizontal = 10.dp, vertical = 3.dp))
}

@Composable
private fun LivePanel(
    exercise: ExerciseUiState, childConnected: Boolean, socketState: SocketConnectionState,
    onShow: () -> Unit, onStart: () -> Unit, onCompleteExercise: () -> Unit, onNext: () -> Unit, onSummary: () -> Unit,
    onComplete: () -> Unit, flexible: FlexibleControls? = null, help: HelpControls? = null, modifier: Modifier
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(
            Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(18.dp)).background(Color.White).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Что делает ребёнок", color = PultMuted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                Spacer(Modifier.width(10.dp))
                if (exercise.progressTotal > 1) {
                    Box(Modifier.weight(1f).height(8.dp).clip(RoundedCornerShape(4.dp)).background(Color(0xFFEEF1F6))) {
                        Box(Modifier.fillMaxHeight().fillMaxWidth((exercise.progressDone.toFloat() / exercise.progressTotal).coerceIn(0f, 1f)).clip(RoundedCornerShape(4.dp)).background(PultGreen))
                    }
                    Spacer(Modifier.width(8.dp))
                    Text("${exercise.progressDone} из ${exercise.progressTotal}", color = PultInk, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
            }
            val log = exercise.answerLog.asReversed()
            if (log.isEmpty()) {
                Text(
                    when (exercise.exerciseStatus) {
                        ExerciseUiStatus.PENDING, ExerciseUiStatus.SHOWN -> "Нажмите «Начать задание»"
                        ExerciseUiStatus.RUNNING -> when (exercise.exercise?.activityType) {
                            "WHITEBOARD" -> "Ребёнок рисует"
                            "SAY_WORD" -> "Ребёнок говорит вслух. Назвал слово — нажмите «Сказал»"
                            else -> "Ждём действий ребёнка…"
                        }
                        ExerciseUiStatus.COMPLETED -> "Задание выполнено"
                    },
                    color = PultMuted, fontSize = 14.sp
                )
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                log.forEach { answer ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(24.dp).clip(CircleShape).background(if (answer.isCorrect) PultGreen else PultOrange), contentAlignment = Alignment.Center) {
                            Text(if (answer.isCorrect) "✓" else "×", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(answerText(answer, exercise.exercise), color = PultInk, fontSize = 14.sp, modifier = Modifier.weight(1f), maxLines = 2)
                        if (help != null && answer.attemptId != null) {
                            HelpBadge(answer.helpLevel) { help.onAnswerHelp(answer, answer.helpLevel.next()) }
                            Spacer(Modifier.width(6.dp))
                        }
                        Text(formatSeconds(answer.responseTimeMs), color = PultMuted, fontSize = 12.sp)
                    }
                }
            }
            exercise.errorMessage?.let { Text(it, color = MaterialTheme.colorScheme.error, fontSize = 13.sp) }
        }
        if (help != null && exercise.exerciseStatus == ExerciseUiStatus.RUNNING && exercise.exercise?.activityType !in SPECIALIST_COMPLETED_TYPES) {
            HelpPanel(exercise, help)
        }
        val primary = Modifier.fillMaxWidth().height(52.dp)
        val enabledCommands = !exercise.isCommandLoading
        when (exercise.exerciseStatus) {
            // Show + start are one action for the specialist.
            ExerciseUiStatus.PENDING, ExerciseUiStatus.SHOWN -> PultButton("Начать задание", Icons.Outlined.PlayArrow, onStart, childConnected && socketState == SocketConnectionState.CONNECTED && enabledCommands, primary)
            ExerciseUiStatus.RUNNING -> if (exercise.exercise?.activityType in SPECIALIST_COMPLETED_TYPES) {
                PultButton(if (exercise.exercise?.activityType == "SAY_WORD") "Сказал" else "Завершить рисунок", Icons.Outlined.CheckCircle, onCompleteExercise, enabledCommands, primary)
            } // Otherwise the child works and there is nothing to press: the room goes to the answers.
            ExerciseUiStatus.COMPLETED -> if (exercise.currentPosition < exercise.totalExercises) {
                val countdown = flexible?.countdown
                PultButton(if (countdown != null) "Следующее через $countdown с" else "Следующее задание", Icons.Outlined.NavigateNext, onNext, exercise.canMoveToNext(), primary)
            } else {
                PultButton("Посмотреть итог", Icons.Outlined.CheckCircle, onSummary, exercise.canOpenSummary(), primary)
            }
        }
        if (flexible != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                SecondaryAction("Ещё раз", "новый вариант", Icons.Outlined.Replay, flexible.canRepeat, flexible.onRepeat, Modifier.weight(1f))
                SecondaryAction("Пропустить", "без оценки", Icons.Outlined.SkipNext, flexible.canSkip, flexible.onSkip, Modifier.weight(1f))
                SecondaryAction("Вставить игру", "после текущей", Icons.Outlined.Add, flexible.canInsert, flexible.onInsert, Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Row(
                    Modifier.weight(1.15f).height(48.dp).clip(RoundedCornerShape(14.dp)).background(Color.White)
                        .clickable { flexible.onAutoAdvance(!flexible.autoAdvance) }.padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Автопереход", color = PultInk, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, modifier = Modifier.weight(1f))
                    Switch(checked = flexible.autoAdvance, onCheckedChange = flexible.onAutoAdvance)
                }
                FinishButton("Закончить", onComplete, Modifier.weight(.85f).height(48.dp))
            }
        } else FinishButton("Закончить и подвести итог", onComplete, Modifier.fillMaxWidth().height(44.dp))
    }
}

/** Asks before it ends the lesson and opens the summary. */
@Composable
private fun FinishButton(title: String, onClick: () -> Unit, modifier: Modifier) {
    Button(
        onClick = onClick,
        colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color(0xFFB42318)),
        shape = RoundedCornerShape(14.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp),
        modifier = modifier
    ) {
        Icon(Icons.Outlined.StopCircle, null); Spacer(Modifier.width(6.dp)); Text(title, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

/** Help marks and tablet prompts (pult «Как помогаете»). */
internal class HelpControls(
    val notice: String?,
    val onHelp: (kz.oyla.app.data.remote.dto.HelpLevel) -> Unit,
    val onPrompt: (kz.oyla.app.data.remote.dto.PromptKind) -> Unit,
    val onAnswerHelp: (AnswerUiModel, kz.oyla.app.data.remote.dto.HelpLevel) -> Unit
)

private val compactActions = true

private fun kz.oyla.app.data.remote.dto.HelpLevel.next() = when (this) {
    kz.oyla.app.data.remote.dto.HelpLevel.SELF -> kz.oyla.app.data.remote.dto.HelpLevel.PROMPT
    kz.oyla.app.data.remote.dto.HelpLevel.PROMPT -> kz.oyla.app.data.remote.dto.HelpLevel.HAND
    kz.oyla.app.data.remote.dto.HelpLevel.HAND -> kz.oyla.app.data.remote.dto.HelpLevel.SELF
}

internal fun helpLabel(level: kz.oyla.app.data.remote.dto.HelpLevel) = when (level) {
    kz.oyla.app.data.remote.dto.HelpLevel.SELF -> "Сам"
    kz.oyla.app.data.remote.dto.HelpLevel.PROMPT -> "С подсказкой"
    kz.oyla.app.data.remote.dto.HelpLevel.HAND -> "Рукой"
}

internal fun helpColor(level: kz.oyla.app.data.remote.dto.HelpLevel) = when (level) {
    kz.oyla.app.data.remote.dto.HelpLevel.SELF -> kz.oyla.app.ui.theme.Oyla.HelpSelf
    kz.oyla.app.data.remote.dto.HelpLevel.PROMPT -> kz.oyla.app.ui.theme.Oyla.HelpPrompt
    kz.oyla.app.data.remote.dto.HelpLevel.HAND -> kz.oyla.app.ui.theme.Oyla.HelpHand
}

/** A tappable chip on an answer: tap cycles Сам → С подсказкой → Рукой. */
@Composable
private fun HelpBadge(level: kz.oyla.app.data.remote.dto.HelpLevel, onClick: () -> Unit) {
    Text(
        helpLabel(level), color = if (level == kz.oyla.app.data.remote.dto.HelpLevel.SELF) kz.oyla.app.ui.theme.Oyla.TealDeep else PultInk,
        fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1,
        modifier = Modifier.clip(RoundedCornerShape(50)).border(2.dp, helpColor(level), RoundedCornerShape(50)).clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 3.dp)
    )
}

/**
 * «Как помогаете»: how the next answer counts (on their own, with a prompt, hand over hand) and three prompts the
 * tablet shows at once. A prompt marks the answer as prompted by itself.
 */
@Composable
private fun HelpPanel(exercise: ExerciseUiState, help: HelpControls) {
    val choice = exercise.exercise?.activityType in PROMPTABLE_CHOICE_TYPES
    val optionCount = exercise.exercise?.options?.size ?: 0
    val canReduce = choice && optionCount - exercise.reducedOptionIds.size > 2
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color.White).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Как помогаете", color = PultInk, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Text(help.notice ?: "отметится у следующего ответа", color = if (help.notice != null) kz.oyla.app.ui.theme.Oyla.TealDeep else PultMuted,
                fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        }
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(50)).background(Color(0xFFF0F3F8)).padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            kz.oyla.app.data.remote.dto.HelpLevel.entries.forEach { level ->
                val on = exercise.helpLevel == level
                val bg by androidx.compose.animation.animateColorAsState(if (on) helpColor(level) else Color(0xFFF0F3F8), label = "help")
                Text(
                    helpLabel(level), color = if (on) Color.White else PultInk, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.weight(1f).clip(RoundedCornerShape(50)).background(bg).clickable { help.onHelp(level) }.padding(vertical = 10.dp)
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
            PromptButton("Подсветить", "✦", choice, Modifier.weight(1f)) { help.onPrompt(kz.oyla.app.data.remote.dto.PromptKind.GLOW) }
            PromptButton("Повторить", "↻", true, Modifier.weight(1f)) { help.onPrompt(kz.oyla.app.data.remote.dto.PromptKind.REPEAT) }
            PromptButton("Убрать лишнее", "−", canReduce, Modifier.weight(1f)) { help.onPrompt(kz.oyla.app.data.remote.dto.PromptKind.REDUCE) }
        }
    }
}

@Composable
private fun PromptButton(title: String, glyph: String, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Row(
        modifier.height(42.dp).clip(RoundedCornerShape(12.dp)).background(if (enabled) Color(0xFFFFF3DC) else Color(0xFFF3F5FA))
            .clickable(enabled = enabled, onClick = onClick).padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center
    ) {
        Text(glyph, color = if (enabled) Color(0xFF8A5A00) else Color(0xFFB5BDCF), fontSize = 16.sp, fontWeight = FontWeight.Black)
        Spacer(Modifier.width(5.dp))
        Text(title, color = if (enabled) PultInk else Color(0xFFB5BDCF), fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

/** Plan editing on servers that support it; null keeps the old panel. */
internal class FlexibleControls(
    val canRepeat: Boolean, val canSkip: Boolean, val canInsert: Boolean,
    val autoAdvance: Boolean, val countdown: Int?,
    val onRepeat: () -> Unit, val onSkip: () -> Unit, val onInsert: () -> Unit, val onAutoAdvance: (Boolean) -> Unit
)

@Composable
private fun SecondaryAction(title: String, caption: String, icon: androidx.compose.ui.graphics.vector.ImageVector, enabled: Boolean, onClick: () -> Unit, modifier: Modifier) {
    Column(
        modifier.height(if (compactActions) 60.dp else 78.dp).clip(RoundedCornerShape(14.dp)).background(Color.White).clickable(enabled = enabled, onClick = onClick).padding(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
    ) {
        val tint = if (enabled) PultBlue else Color(0xFFB5BDCF)
        Icon(icon, null, tint = tint, modifier = Modifier.size(22.dp))
        Text(title, color = if (enabled) PultInk else Color(0xFFB5BDCF), fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        Text(caption, color = PultMuted, fontSize = 11.sp, maxLines = 1)
    }
}

/** Every exercise of the lesson as a tappable icon: green done, red skipped or with mistakes, blue current. */
@Composable
private fun StepStrip(plan: List<kz.oyla.app.data.remote.dto.PlanItemDto>, onStep: (String) -> Unit, onInsert: (() -> Unit)?, modifier: Modifier) {
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    val currentIndex = plan.indexOfFirst { it.isCurrent }
    LaunchedEffect(currentIndex, plan.size) { if (currentIndex > 2) listState.animateScrollToItem(currentIndex - 2) }
    androidx.compose.foundation.lazy.LazyRow(state = listState, modifier = modifier, horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
        items(plan.size) { index ->
            val item = plan[index]
            val done = item.status == "COMPLETED"
            val troubled = done && (item.skipped || item.incorrectAttempts > 0)
            val (bg, tint) = when {
                item.isCurrent -> PultBlue to Color.White
                troubled -> Color(0xFFFCE7E1) to Color(0xFFC0563F)
                done -> Color(0xFFE3F5EA) to Color(0xFF1E7A41)
                else -> Color(0xFFF0F2F7) to Color(0xFF8A93A8)
            }
            Box(
                Modifier.size(38.dp).clip(RoundedCornerShape(11.dp))
                    .clickable(enabled = !item.isCurrent && item.status == "PENDING") { onStep(item.sessionExerciseId) },
                contentAlignment = Alignment.Center
            ) { kz.oyla.app.ui.lesson.GameBadge(item.activityType, size = 38.dp, iconSize = 18.dp, background = bg, tint = tint) }
        }
        if (onInsert != null) item {
            Box(
                Modifier.size(38.dp).clip(RoundedCornerShape(11.dp)).border(2.dp, Color(0xFFB5BDCF), RoundedCornerShape(11.dp)).clickable(onClick = onInsert),
                contentAlignment = Alignment.Center
            ) { Icon(Icons.Outlined.Add, "Вставить игру", tint = PultMuted, modifier = Modifier.size(18.dp)) }
        }
    }
}

@Composable
private fun PultButton(text: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit, enabled: Boolean, modifier: Modifier) {
    Button(
        onClick = onClick, enabled = enabled, shape = RoundedCornerShape(14.dp), modifier = modifier,
        colors = ButtonDefaults.buttonColors(containerColor = PultBlue, contentColor = Color.White, disabledContainerColor = Color(0xFFD5DBE8), disabledContentColor = PultMuted)
    ) {
        Icon(icon, null); Spacer(Modifier.width(8.dp)); Text(text, fontSize = 16.sp, fontWeight = FontWeight.Bold)
    }
}

private fun answerText(answer: AnswerUiModel, exercise: ExerciseUiModel?): String {
    var label = answer.selectedOptionLabel.ifBlank { answer.selectedOptionId }
    if (exercise?.activityType == "MEMORY" && !answer.isCorrect) {
        val second = exercise.options.firstOrNull { it.id == answer.secondaryValue }?.label
        if (second != null) label = "$label + $second"
    }
    return if (answer.isCorrect) "$label — верно" else "$label — мимо"
}

private fun formatSeconds(millis: Long): String = "%.1f с".format(millis / 1000f)

@Composable
private fun ConnectionStatusLine(label: String, value: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(label, color = OylaTextMuted, fontSize = 16.sp); Spacer(Modifier.weight(1f)); Text("●  $value", color = color, fontSize = 16.sp, fontWeight = FontWeight.Bold)
    }
}

internal fun formatTime(millis: Long): String { val seconds = (millis / 1_000).coerceAtLeast(0); return "%02d:%02d".format(seconds / 60, seconds % 60) }
private fun serverLabel(state: SocketConnectionState) = when (state) { SocketConnectionState.CONNECTED -> "online"; SocketConnectionState.RECONNECTING, SocketConnectionState.CONNECTING -> "переподключение"; SocketConnectionState.DISCONNECTED -> "нет связи" }
private fun serverColor(state: SocketConnectionState) = if (state == SocketConnectionState.CONNECTED) Color(0xFF239A54) else OylaTextMuted
