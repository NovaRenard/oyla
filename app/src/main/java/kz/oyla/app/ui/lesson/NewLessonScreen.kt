package kz.oyla.app.ui.lesson

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Tablet
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kz.oyla.app.data.remote.dto.DeviceCatalogChild
import kz.oyla.app.data.remote.dto.DeviceLessonResponse
import kz.oyla.app.data.remote.dto.DeviceLessonTemplate
import kz.oyla.app.data.remote.dto.DeviceGame
import kz.oyla.app.data.remote.dto.ChildLastLesson
import kz.oyla.app.data.remote.dto.GoalPlan
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import kz.oyla.app.ui.components.OylaLogo
import kz.oyla.app.ui.theme.OylaBlue
import kz.oyla.app.ui.theme.OylaNavy
import kz.oyla.app.ui.theme.OylaTextMuted

private val Page = Color(0xFFF3F5FA)
private val Line = Color(0xFFE2E7F0)
private val Green = Color(0xFF2EAE5B)
private val Palette = listOf(
    Color(0xFFFF8A5B), Color(0xFF4C9BFF), Color(0xFF9B6BFF), Color(0xFF2EBD8C),
    Color(0xFFFFB938), Color(0xFFFF6B9A), Color(0xFF3CC4D6), Color(0xFF7A8CFF)
)

private fun colorFor(key: String) = Palette[(key.hashCode() and 0x7fffffff) % Palette.size]

/**
 * One screen to start a lesson: pick the child on the left, the lesson on the right, press
 * «Начать». The specialist and the child tablet are filled in automatically and can be changed
 * from the top bar.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NewLessonScreen(
    viewModel: ManagedLessonLaunchViewModel,
    centerName: String,
    onOpenSettings: () -> Unit,
    onStarted: (DeviceLessonResponse) -> Unit
) {
    val state by viewModel.uiState.collectAsState()
    LaunchedEffect(Unit) { viewModel.loadCatalog(force = true); viewModel.watchChildDevices() }
    DisposableEffect(Unit) { onDispose(viewModel::stopWatchingChildDevices) }
    LaunchedEffect(state.createdLesson?.sessionId) { state.createdLesson?.let { viewModel.consumeCreatedLesson(); onStarted(it) } }

    Column(Modifier.fillMaxSize().background(Page).safeDrawingPadding()) {
        // Top bar: who leads, which tablet, settings.
        Row(
            Modifier.fillMaxWidth().background(Color.White).padding(horizontal = 24.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            OylaLogo(Modifier.width(120.dp))
            Column(Modifier.weight(1f)) {
                Text("Новое занятие", color = OylaNavy, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                Text(centerName, color = OylaTextMuted, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Picker(
                icon = null,
                avatarText = state.specialist?.firstName?.take(1),
                title = state.specialist?.let { "${it.firstName} ${it.lastName.orEmpty()}".trim() } ?: "Выберите специалиста",
                caption = state.specialist?.specialization ?: "Ведёт занятие",
                options = state.specialists.map { it.id to "${it.firstName} ${it.lastName.orEmpty()}".trim() },
                onSelect = viewModel::selectSpecialist
            )
            Picker(
                icon = Icons.Outlined.Tablet,
                avatarText = null,
                title = state.childDevice?.name ?: if (state.devicesLoaded) "Нет планшета" else "Ищем планшет…",
                caption = if (state.childDevice != null) "● на связи" else "Включите детский планшет",
                captionColor = if (state.childDevice != null) Green else Color(0xFFD0582A),
                options = state.childDevices.map { it.id to it.name },
                onSelect = viewModel::selectChildDevice
            )
            Box(
                Modifier.size(52.dp).clip(RoundedCornerShape(16.dp)).background(Page).clickable(onClick = onOpenSettings),
                contentAlignment = Alignment.Center
            ) { Icon(Icons.Outlined.Settings, "Настройки", tint = OylaNavy) }
        }

        Row(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            // Children; hidden while building, the chosen child stays in the bottom bar.
            if (state.tab == LessonTab.READY) Column(Modifier.width(290.dp).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionTitle("С кем занимаемся")
                if (state.children.size > 4) SearchField(state.childQuery, viewModel::setChildQuery)
                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.weight(1f)) {
                    items(state.visibleChildren, key = { it.id }) { child ->
                        ChildRow(child, child.id == state.childId, state.lastLessons[child.id]) { viewModel.selectChild(child.id) }
                    }
                }
            }
            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (state.builderAvailable) {
                        Segmented(
                            options = listOf("Готовые · ${state.templates.size}" to LessonTab.READY, "+  Собрать своё" to LessonTab.BUILD),
                            selected = state.tab, onSelect = viewModel::setTab
                        )
                    } else SectionTitle("Что делаем · ${state.templates.size} занятий")
                    Spacer(Modifier.weight(1f))
                    if (state.tab == LessonTab.READY) Text("Сначала занятия вашего центра", color = OylaTextMuted, fontSize = 13.sp)
                }
                if (state.catalogLoading && state.templates.isEmpty()) CircularProgressIndicator(color = OylaBlue)
                state.errorMessage?.let { message ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(message, color = Color(0xFFC62828), modifier = Modifier.weight(1f))
                        if (state.templates.isEmpty()) Button(onClick = viewModel::retryCatalog) { Text("Повторить") }
                    }
                }
                if (state.tab == LessonTab.BUILD) {
                    BuilderPane(state, viewModel, Modifier.weight(1f))
                } else {
                    state.goalPlan?.let { plan ->
                        GoalsBanner(state.child?.firstName.orEmpty(), plan, tasks = state.goalItems.sumOf { it.count },
                            canBuild = state.builderAvailable && state.goalItems.isNotEmpty(), onBuild = viewModel::buildForGoals)
                    }
                    val last = state.childId?.let(state.lastLessons::get)
                    if (last != null) LastLessonBanner(state.child?.firstName.orEmpty(), last,
                        canRepeat = last.lessonTemplateId != null && state.templates.any { it.id == last.lessonTemplateId },
                        onRepeat = viewModel::repeatLastLesson)
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 240.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        items(sortedTemplates(state.templates), key = { it.id }) { template ->
                            LessonCard(template, template.id == state.lessonTemplateId) { viewModel.selectTemplate(template.id) }
                        }
                    }
                }
            }
        }

        // Start bar.
        var saveDialog by remember { mutableStateOf(false) }
        Row(
            Modifier.fillMaxWidth().background(Color.White).padding(horizontal = 24.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            val building = state.tab == LessonTab.BUILD
            val missing = when {
                state.specialistId == null -> "Выберите, кто ведёт занятие"
                state.childId == null -> "Выберите ребёнка"
                building && state.queue.isEmpty() -> "Тапните игры слева — они встанут в очередь"
                !building && state.lessonTemplateId == null -> "Выберите занятие"
                state.childDeviceId == null -> "Включите детский планшет — он появится сам"
                else -> null
            }
            val lessonName = if (building) state.builtLessonName else state.template?.name
            Column(Modifier.weight(1f)) {
                Text(
                    listOfNotNull(state.child?.let { "${it.firstName} ${it.lastName.orEmpty()}".trim() }, lessonName).joinToString(" · ").ifBlank { "Занятие ещё не выбрано" },
                    color = OylaNavy, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                Text(
                    state.savedMessage ?: missing ?: if (building) "${state.queueTotal} ${tasksWord(state.queueTotal)} · каждый повтор — новый вариант" else
                        state.template?.let { t -> "${t.exerciseCount} ${tasksWord(t.exerciseCount)}: " + t.exercises.map { gameLabel(it.activityType) }.foldRepeats() } ?: "",
                    color = if (missing == null || state.savedMessage != null) Green else OylaTextMuted, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
            if (building && state.queue.isNotEmpty()) {
                OutlinedAction("Сохранить для центра", enabled = !state.isLoading) { saveDialog = true }
            }
            if (!building && state.canEditTemplate) {
                OutlinedAction("Изменить состав", enabled = true, onClick = viewModel::editSelectedTemplate)
            }
            Button(
                onClick = viewModel::createLesson,
                enabled = missing == null && !state.isLoading,
                shape = RoundedCornerShape(18.dp),
                colors = ButtonDefaults.buttonColors(containerColor = OylaBlue),
                modifier = Modifier.heightIn(min = 60.dp).widthIn(min = 260.dp)
            ) {
                if (state.isLoading && state.templates.isNotEmpty()) CircularProgressIndicator(color = Color.White, modifier = Modifier.size(24.dp))
                else {
                    Icon(Icons.Outlined.PlayArrow, null)
                    Spacer(Modifier.width(8.dp))
                    Text(if (building) "Начать · ${state.queueTotal}" else "Начать занятие", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        if (saveDialog) SaveTemplateDialog(
            suggested = state.queueName?.let { name -> state.child?.let { "$name · ${it.firstName}" } ?: name }
                ?: state.queueBase?.let { "$it — вариант" } ?: state.child?.let { "Занятие для ${it.firstName}" } ?: "Своё занятие",
            onDismiss = { saveDialog = false },
            onSave = { name -> saveDialog = false; viewModel.saveQueueAsTemplate(name) }
        )
    }
}

/** «Корзинка ×2, Домик, Парковка ×2». */
private fun List<String>.foldRepeats(): String {
    val parts = mutableListOf<Pair<String, Int>>()
    forEach { label -> if (parts.lastOrNull()?.first == label) parts[parts.lastIndex] = label to parts.last().second + 1 else parts += label to 1 }
    return parts.joinToString(", ") { (label, n) -> if (n > 1) "$label ×$n" else label }
}

@Composable
private fun SearchField(value: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value, onValueChange = onChange, singleLine = true,
        placeholder = { Text("Найти ребёнка") },
        leadingIcon = { Icon(Icons.Outlined.Search, null) },
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun <T> Segmented(options: List<Pair<String, T>>, selected: T, onSelect: (T) -> Unit) {
    Row(Modifier.clip(RoundedCornerShape(14.dp)).background(Color(0xFFE6EAF2)).padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        options.forEach { (label, value) ->
            val active = value == selected
            Box(
                Modifier.clip(RoundedCornerShape(11.dp)).background(if (active) Color.White else Color.Transparent)
                    .clickable { onSelect(value) }.padding(horizontal = 18.dp, vertical = 10.dp)
            ) { Text(label, color = if (active) OylaNavy else Color(0xFF3A4660), fontSize = 15.sp, fontWeight = FontWeight.Bold) }
        }
    }
}

@Composable
private fun LastLessonBanner(childName: String, last: ChildLastLesson, canRepeat: Boolean, onRepeat: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color(0xFFEAF4FF)).border(1.dp, Color(0xFFCFE0FF), RoundedCornerShape(18.dp))
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Icon(Icons.Outlined.History, null, tint = OylaBlue)
        Column(Modifier.weight(1f)) {
            Text("Прошлое занятие${childName.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty()}: «${last.lessonName ?: "занятие"}»", color = OylaNavy, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${shortDate(last.startedAt)} · ${last.completedCount} из ${last.exerciseCount} ${tasksWord(last.exerciseCount)}", color = Color(0xFF3A4660), fontSize = 13.sp)
        }
        if (canRepeat) Text(
            "Повторить с новыми вариантами", color = OylaBlue, fontSize = 14.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(Color.White).clickable(onClick = onRepeat).padding(horizontal = 14.dp, vertical = 10.dp)
        )
    }
}

private val GoalBack = Color(0xFFFFF4DF)
private val GoalLine = Color(0xFFF5D9A6)
private val GoalInk = Color(0xFF8A5A08)

/**
 * The child's goals from the skill map, set on the web. One tap fills the builder with exercises
 * that train them; a goal nothing trains yet is shown faded, so the specialist knows why it is missing.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GoalsBanner(childName: String, plan: GoalPlan, tasks: Int, canBuild: Boolean, onBuild: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(GoalBack).border(1.dp, GoalLine, RoundedCornerShape(18.dp))
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Icon(Icons.Outlined.Flag, null, tint = GoalInk)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Цели${childName.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty()}", color = OylaNavy, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                plan.goals.forEach { goal ->
                    val trained = goal.exerciseIds.isNotEmpty()
                    Text(
                        "${goal.code} ${goal.title}", fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1,
                        color = if (trained) GoalInk else OylaTextMuted,
                        modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(if (trained) Color.White else Color.Transparent)
                            .border(1.dp, if (trained) GoalLine else Line, RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }
            val missing = plan.goals.filter { it.exerciseIds.isEmpty() }
            if (missing.isNotEmpty()) Text("Нет упражнений для: ${missing.joinToString { it.code }}", color = OylaTextMuted, fontSize = 12.sp)
        }
        if (canBuild) Column(
            Modifier.clip(RoundedCornerShape(14.dp)).background(GoalInk).clickable(onClick = onBuild).padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("Собрать под цели", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Text("$tasks ${tasksWord(tasks)}", color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp)
        }
    }
}

private val Months = listOf("янв", "фев", "мар", "апр", "мая", "июн", "июл", "авг", "сен", "окт", "ноя", "дек")
private fun shortDate(iso: String): String = runCatching {
    val date = java.time.Instant.parse(iso).atZone(java.time.ZoneId.systemDefault()).toLocalDate()
    "${date.dayOfMonth} ${Months[date.monthValue - 1]}"
}.getOrDefault("")

@Composable
private fun OutlinedAction(text: String, enabled: Boolean, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick, enabled = enabled, shape = RoundedCornerShape(18.dp),
        border = androidx.compose.foundation.BorderStroke(2.dp, Color(0xFFCFE0FF)),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = OylaBlue),
        modifier = Modifier.heightIn(min = 60.dp)
    ) { Text(text, fontSize = 16.sp, fontWeight = FontWeight.Bold) }
}

@Composable
private fun SaveTemplateDialog(suggested: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var name by remember { mutableStateOf(suggested) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Сохранить для центра") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Занятие появится среди готовых на всех планшетах центра.", color = OylaTextMuted)
                OutlinedTextField(value = name, onValueChange = { name = it.take(160) }, singleLine = true, label = { Text("Название") })
            }
        },
        confirmButton = { Button(onClick = { onSave(name) }, enabled = name.isNotBlank()) { Text("Сохранить") } },
        dismissButton = { OutlinedButton(onClick = onDismiss) { Text("Отмена") } }
    )
}

/** «Собрать своё»: game palette on the left, the lesson queue on the right. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BuilderPane(state: ManagedLessonLaunchState, viewModel: ManagedLessonLaunchViewModel, modifier: Modifier) {
    val counts = state.queue.groupBy { it.game.id }.mapValues { (_, items) -> items.sumOf { it.count } }
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            GameGroups.forEach { (title, types) ->
                val tiles = tilesFor(state.games, types)
                if (tiles.isEmpty()) return@forEach
                Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    Text(title.uppercase(), color = OylaTextMuted, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.4.sp)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        tiles.forEach { (game, label) -> GameTile(game, label, counts[game.id] ?: 0) { viewModel.addGame(game) } }
                    }
                }
            }
            val handMade = GameGroups.flatMap { (_, types) -> tilesFor(state.games, types, generated = false) }
            if (handMade.isNotEmpty()) Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Text("ГОТОВЫЕ УПРАЖНЕНИЯ БИБЛИОТЕКИ", color = OylaTextMuted, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.4.sp)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    handMade.forEach { (game, label) -> ExerciseChip(game, label, counts[game.id] ?: 0) { viewModel.addGame(game) } }
                }
            }
        }
        Column(
            Modifier.width(410.dp).fillMaxHeight().clip(RoundedCornerShape(22.dp)).background(Color.White).border(1.dp, Line, RoundedCornerShape(22.dp)).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Занятие · ${state.queueTotal} ${tasksWord(state.queueTotal)}", color = OylaNavy, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                if (state.queue.isNotEmpty()) Text("Очистить", color = OylaTextMuted, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = viewModel::clearQueue).padding(6.dp))
            }
            state.queueBase?.let { Text("на основе «$it»", color = OylaTextMuted, fontSize = 12.sp) }
            state.queueName?.let { Text("подобрано под цели ребёнка — можно менять", color = GoalInk, fontSize = 12.sp) }
            if (state.queue.isEmpty()) {
                Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                    Text("Тапните игру слева — она встанет сюда.\nПовторы задаются счётчиком ×.", color = OylaTextMuted, fontSize = 14.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
            } else {
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    itemsIndexed(state.queue) { index, item -> QueueRow(index, item, state.queue.size, viewModel) }
                }
            }
            Text("Уровень 1–3 меняет сложность сгенерированных игр.", color = OylaTextMuted, fontSize = 12.sp)
        }
    }
}

@Composable
private fun GameTile(game: DeviceGame, label: String, inQueue: Int, onAdd: () -> Unit) {
    Box {
        Row(
            Modifier.width(150.dp).height(62.dp).clip(RoundedCornerShape(14.dp)).background(Color.White).border(1.dp, Line, RoundedCornerShape(14.dp))
                .clickable(onClick = onAdd).padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            GameBadge(game.activityType)
            Text(label, color = OylaNavy, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 15.sp)
        }
        if (inQueue > 0) Box(
            Modifier.align(Alignment.TopEnd).padding(top = 0.dp).size(24.dp).clip(CircleShape).background(OylaBlue).border(2.dp, Page, CircleShape),
            contentAlignment = Alignment.Center
        ) { Text("$inQueue", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold) }
    }
}

/** A hand-made library exercise: a small chip, so the generated games stay in front. */
@Composable
internal fun ExerciseChip(game: DeviceGame, label: String, inQueue: Int, onAdd: () -> Unit) {
    Row(
        Modifier.clip(RoundedCornerShape(12.dp)).background(if (inQueue > 0) Color(0xFFE7F0FF) else Color.White)
            .border(1.dp, if (inQueue > 0) OylaBlue else Line, RoundedCornerShape(12.dp)).clickable(onClick = onAdd)
            .padding(start = 6.dp, end = 10.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        GameBadge(game.activityType, size = 24.dp, iconSize = 14.dp)
        Text(if (inQueue > 0) "$label · $inQueue" else label, color = OylaNavy, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
private fun QueueRow(index: Int, item: BuiltItem, size: Int, viewModel: ManagedLessonLaunchViewModel) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color(0xFFF8F9FC)).border(1.dp, Color(0xFFEDF0F6), RoundedCornerShape(14.dp)).padding(6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Column {
            SmallIcon(Icons.Outlined.KeyboardArrowUp, "Выше", enabled = index > 0) { viewModel.moveItem(index, -1) }
            SmallIcon(Icons.Outlined.KeyboardArrowDown, "Ниже", enabled = index < size - 1) { viewModel.moveItem(index, 1) }
        }
        GameBadge(item.game.activityType, size = 34.dp, iconSize = 18.dp)
        Column(Modifier.weight(1f)) {
            Text(item.game.title, color = OylaNavy, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (item.game.generated) Row(horizontalArrangement = Arrangement.spacedBy(3.dp), modifier = Modifier.padding(top = 3.dp)) {
                (1..3).forEach { level ->
                    val active = (item.level ?: 1) == level
                    Box(
                        Modifier.size(width = 28.dp, height = 24.dp).clip(RoundedCornerShape(6.dp)).background(if (active) OylaBlue else Color(0xFFE6EAF2))
                            .clickable { viewModel.setLevel(index, level) },
                        contentAlignment = Alignment.Center
                    ) { Text("$level", color = if (active) Color.White else OylaTextMuted, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                }
            } else Text(gameLabel(item.game.activityType), color = OylaTextMuted, fontSize = 12.sp)
        }
        Row(Modifier.clip(RoundedCornerShape(12.dp)).background(Page).padding(3.dp), verticalAlignment = Alignment.CenterVertically) {
            StepButton("−") { viewModel.changeCount(index, -1) }
            Text("×${item.count}", color = OylaNavy, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.widthIn(min = 34.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            StepButton("+") { viewModel.changeCount(index, 1) }
        }
        SmallIcon(Icons.Outlined.Close, "Убрать", enabled = true) { viewModel.removeItem(index) }
    }
}

@Composable
private fun StepButton(text: String, onClick: () -> Unit) {
    Box(Modifier.size(36.dp).clip(RoundedCornerShape(9.dp)).background(Color.White).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Text(text, color = OylaNavy, fontSize = 20.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun SmallIcon(icon: ImageVector, description: String, enabled: Boolean, onClick: () -> Unit) {
    Box(Modifier.size(30.dp).clip(RoundedCornerShape(8.dp)).clickable(enabled = enabled, onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, description, tint = if (enabled) Color(0xFF8A93A8) else Color(0xFFD5DBE8), modifier = Modifier.size(20.dp))
    }
}

/** Centre lessons first (the specialist made them), then Oyla ones, alphabetically. */
private fun sortedTemplates(templates: List<DeviceLessonTemplate>) =
    templates.sortedWith(compareBy<DeviceLessonTemplate> { it.ownership == "SYSTEM" }.thenBy { it.name })

@Composable
private fun SectionTitle(text: String) = Text(text, color = OylaNavy, fontSize = 18.sp, fontWeight = FontWeight.Bold)

@Composable
private fun Picker(
    icon: ImageVector?,
    avatarText: String?,
    title: String,
    caption: String,
    captionColor: Color = OylaTextMuted,
    options: List<Pair<String, String>>,
    onSelect: (String) -> Unit
) {
    var open by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier.clip(RoundedCornerShape(18.dp)).background(Page).clickable(enabled = options.size > 1) { open = true }
                .padding(horizontal = 12.dp, vertical = 8.dp).widthIn(max = 280.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(Modifier.size(40.dp).clip(CircleShape).background(if (icon != null) Color.White else colorFor(title)), contentAlignment = Alignment.Center) {
                if (icon != null) Icon(icon, null, tint = OylaNavy) else Text(avatarText ?: "?", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
            }
            Column(Modifier.weight(1f, fill = false)) {
                Text(title, color = OylaNavy, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(caption, color = captionColor, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (options.size > 1) Icon(Icons.Outlined.ExpandMore, "Сменить", tint = OylaTextMuted)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { (id, label) -> DropdownMenuItem(text = { Text(label) }, onClick = { open = false; onSelect(id) }) }
        }
    }
}

@Composable
private fun ChildRow(child: DeviceCatalogChild, selected: Boolean, last: ChildLastLesson?, onClick: () -> Unit) {
    val name = "${child.firstName} ${child.lastName.orEmpty()}".trim()
    val bg by animateColorAsState(if (selected) Color(0xFFE7F0FF) else Color.White, label = "child")
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(bg)
            .border(if (selected) 2.dp else 1.dp, if (selected) OylaBlue else Line, RoundedCornerShape(18.dp))
            .clickable(onClick = onClick).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(Modifier.size(46.dp).clip(CircleShape).background(colorFor(name)), contentAlignment = Alignment.Center) {
            Text(child.firstName.take(1), color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.Black)
        }
        Column(Modifier.weight(1f)) {
            Text(name, color = OylaNavy, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                last?.let { "Прошлое: ${it.lessonName ?: "занятие"} · ${shortDate(it.startedAt)}" } ?: child.birthDate ?: "Ещё не занимались",
                color = OylaTextMuted, fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
        if (selected) Icon(Icons.Outlined.CheckCircle, "Выбран", tint = OylaBlue)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LessonCard(template: DeviceLessonTemplate, selected: Boolean, onClick: () -> Unit) {
    val accent = colorFor(template.name)
    val types = template.exercises.map { it.activityType }.distinct()
    Column(
        Modifier.fillMaxWidth().height(112.dp).clip(RoundedCornerShape(18.dp)).background(Color.White)
            .border(if (selected) 3.dp else 1.dp, if (selected) OylaBlue else Line, RoundedCornerShape(18.dp))
            .clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.size(width = 6.dp, height = 38.dp).clip(RoundedCornerShape(3.dp)).background(accent))
            Column(Modifier.weight(1f)) {
                Text(template.name, color = OylaNavy, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "${template.exerciseCount} ${tasksWord(template.exerciseCount)} · ${if (template.ownership == "SYSTEM") "Oyla" else "Ваш центр"}",
                    color = OylaTextMuted, fontSize = 12.5.sp
                )
            }
            if (selected) Icon(Icons.Outlined.CheckCircle, "Выбрано", tint = OylaBlue, modifier = Modifier.size(24.dp))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            types.take(3).forEach { type ->
                Text(
                    gameLabel(type), color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1,
                    modifier = Modifier.clip(RoundedCornerShape(9.dp)).background(gameColor(type)).padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
            if (types.size > 3) Text(
                "+${types.size - 3}", color = Color(0xFF3A4660), fontSize = 12.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.clip(RoundedCornerShape(9.dp)).background(Color(0xFFE6EAF2)).padding(horizontal = 8.dp, vertical = 3.dp)
            )
        }
    }
}

private fun tasksWord(n: Int): String {
    val mod10 = n % 10; val mod100 = n % 100
    return when {
        mod10 == 1 && mod100 != 11 -> "задание"
        mod10 in 2..4 && mod100 !in 12..14 -> "задания"
        else -> "заданий"
    }
}
