package kz.oyla.app.ui.lesson

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.Tablet
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.LocalTime
import java.time.Period
import java.time.format.DateTimeFormatter
import java.util.Locale
import kz.oyla.app.data.remote.dto.ChildSkill
import kz.oyla.app.data.remote.dto.ChildSkillCategory
import kz.oyla.app.data.remote.dto.DeviceCatalogChild
import kz.oyla.app.data.remote.dto.DeviceGame
import kz.oyla.app.data.remote.dto.DeviceLessonResponse
import kz.oyla.app.data.remote.dto.DeviceLessonTemplate
import kz.oyla.app.ui.play.Mascot
import kz.oyla.app.ui.skills.SkillFlower
import kz.oyla.app.ui.theme.Chip
import kz.oyla.app.ui.theme.Oyla
import kz.oyla.app.ui.theme.PressableButton
import kz.oyla.app.ui.theme.SoftButton

/**
 * The specialist's tablet, screen by screen as in the mockups: «Сегодня» (greeting, finding a child),
 * the child's cabinet (skill flower and a domain's skills), «Собрать занятие» (skills → games → lesson)
 * and «Наборы».
 */
@Composable
fun SpecialistHubScreen(
    viewModel: ManagedLessonLaunchViewModel,
    centerName: String,
    onOpenSettings: () -> Unit,
    onStarted: (DeviceLessonResponse) -> Unit
) {
    val state by viewModel.uiState.collectAsState()
    LaunchedEffect(Unit) { viewModel.loadCatalog(force = true); viewModel.watchChildDevices(); viewModel.refreshSkills() }
    DisposableEffect(Unit) { onDispose(viewModel::stopWatchingChildDevices) }
    LaunchedEffect(state.createdLesson?.sessionId) { state.createdLesson?.let { viewModel.consumeCreatedLesson(); onStarted(it) } }
    val pane = if (state.child == null) HubPane.HOME else state.pane
    BackHandler(enabled = pane != HubPane.HOME) { viewModel.setPane(if (pane == HubPane.CHILD) HubPane.HOME else HubPane.CHILD) }

    Box(Modifier.fillMaxSize().background(Oyla.Page).safeDrawingPadding()) {
        AnimatedContent(
            targetState = pane, label = "hub",
            transitionSpec = { (fadeIn() + slideInHorizontally { it / 12 }) togetherWith fadeOut() }
        ) { screen ->
            when (screen) {
                HubPane.HOME -> HomeScreen(state, centerName, viewModel, onOpenSettings)
                HubPane.CHILD -> ChildScreen(state, viewModel)
                HubPane.BUILD -> BuildScreen(state, viewModel)
                HubPane.PACKS -> PacksScreen(state, viewModel)
            }
        }
    }
}

// ——— Top bar of «Сегодня» and the child's cabinet ———

@Composable
private fun TopBar(state: ManagedLessonLaunchState, centerName: String, viewModel: ManagedLessonLaunchViewModel, onOpenSettings: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(52.dp).background(Oyla.Card).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Mascot(Modifier.size(32.dp))
        Column(Modifier.weight(1f)) {
            Text("Ойла", color = Oyla.Ink, fontSize = 20.sp, fontWeight = FontWeight.Black, lineHeight = 22.sp)
            Text(centerName, color = Oyla.Muted, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        TabletPicker(state, viewModel)
        HubPicker(
            icon = null, avatar = state.specialist?.firstName?.take(1),
            title = state.specialist?.let { "${it.firstName} ${it.lastName.orEmpty()}".trim() } ?: "Кто ведёт?",
            caption = state.specialist?.specialization ?: "ведёт занятие",
            options = state.specialists.map { it.id to "${it.firstName} ${it.lastName.orEmpty()}".trim() },
            onSelect = viewModel::selectSpecialist
        )
        Box(Modifier.size(38.dp).clip(CircleShape).background(Oyla.Page).clickable(onClick = onOpenSettings), contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.Settings, "Настройки", tint = Oyla.Ink)
        }
    }
}

@Composable
private fun TabletPicker(state: ManagedLessonLaunchState, viewModel: ManagedLessonLaunchViewModel) {
    val online = state.childDevice != null
    var open by remember { mutableStateOf(false) }
    val pulse = rememberInfiniteTransition(label = "tablet")
    val ring by pulse.animateFloat(1f, if (online) 1f else 1.8f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "ring")
    Box {
        Row(
            Modifier.height(36.dp).clip(RoundedCornerShape(50)).background(if (online) Oyla.TealSoft else Oyla.Page)
                .clickable(enabled = state.childDevices.size > 1) { open = true }.padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(Modifier.size(9.dp).graphicsLayer { scaleX = ring; scaleY = ring }.clip(CircleShape).background(if (online) Oyla.Teal else Color(0xFFB4BFCC)))
            Text(
                state.childDevice?.name?.takeIf { state.childDevices.size > 1 } ?: when { online -> "Планшет ребёнка"; state.devicesLoaded -> "Планшет не в сети"; else -> "Ищем планшет…" },
                color = if (online) Oyla.TealDark else Oyla.Muted, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1
            )
            if (state.childDevices.size > 1) Icon(Icons.Outlined.ExpandMore, "Сменить", tint = Oyla.Muted, modifier = Modifier.size(18.dp))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            state.childDevices.forEach { d -> DropdownMenuItem(text = { Text(d.name) }, onClick = { open = false; viewModel.selectChildDevice(d.id) }) }
        }
    }
}

@Composable
private fun HubPicker(icon: ImageVector?, avatar: String?, title: String, caption: String, captionColor: Color = Oyla.Muted, options: List<Pair<String, String>>, onSelect: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier.clip(RoundedCornerShape(50)).background(Oyla.Page).clickable(enabled = options.size > 1) { open = true }
                .padding(start = 3.dp, end = 12.dp, top = 3.dp, bottom = 3.dp).widthIn(max = 250.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(Modifier.size(30.dp).clip(CircleShape).background(if (icon != null) Oyla.Card else Oyla.Violet), contentAlignment = Alignment.Center) {
                if (icon != null) Icon(icon, null, tint = Oyla.Ink, modifier = Modifier.size(20.dp))
                else Text(avatar ?: "?", color = Color.White, fontWeight = FontWeight.Black, fontSize = 17.sp)
            }
            Column(Modifier.weight(1f, fill = false)) {
                Text(title, color = Oyla.Ink, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(caption, color = captionColor, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (options.size > 1) Icon(Icons.Outlined.ExpandMore, "Сменить", tint = Oyla.Muted)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { (id, label) -> DropdownMenuItem(text = { Text(label) }, onClick = { open = false; onSelect(id) }) }
        }
    }
}

// ——— «Сегодня»: greeting and finding a child ———

@Composable
private fun HomeScreen(state: ManagedLessonLaunchState, centerName: String, viewModel: ManagedLessonLaunchViewModel, onOpenSettings: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        TopBar(state, centerName, viewModel, onOpenSettings)
        Row(Modifier.weight(1f).fillMaxWidth().padding(start = 28.dp, end = 28.dp, top = 22.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Column {
                    Text(greeting(state.specialist?.firstName), color = Oyla.Ink, fontSize = 36.sp, fontWeight = FontWeight.Black,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, lineHeight = 40.sp)
                    Text("${todayLine()} · ${state.children.size} ${childrenWord(state.children.size)} в центре", color = Oyla.Muted, fontSize = 17.sp,
                        fontWeight = FontWeight.Bold, maxLines = 1)
                }
                SearchField(state.childQuery, viewModel::setChildQuery)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(ChildFilter.ALL to "Все", ChildFilter.GOALS to "С целями", ChildFilter.IDLE to "Давно не было", ChildFilter.UNSCORED to "Без оценки")
                        .forEach { (filter, label) -> FilterChip("$label · ${state.childCount(filter)}", state.childFilter == filter) { viewModel.setChildFilter(filter) } }
                }
                val children = state.visibleChildren
                when {
                    state.catalogLoading && state.children.isEmpty() -> Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Oyla.Teal) }
                    children.isEmpty() -> EmptyCard(
                        when {
                            state.children.isEmpty() -> "Детей пока нет. Добавьте их в кабинете центра или импортируйте из CRM."
                            state.childQuery.isNotBlank() -> "Никого не нашли по «${state.childQuery.trim()}»"
                            else -> "В этом фильтре никого нет"
                        }, Modifier.weight(1f)
                    )
                    else -> LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(children, key = { it.id }) { child -> Box(Modifier.animateItem()) { ChildRowCard(child, state) { viewModel.selectChild(child.id) } } }
                        item { Spacer(Modifier.height(16.dp)) }
                    }
                }
            }
            HomeAside(state, Modifier.width(300.dp).fillMaxHeight())
        }
    }
}

@Composable
private fun SearchField(value: String, onChange: (String) -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(56.dp).clip(RoundedCornerShape(18.dp)).background(Oyla.Card).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(Icons.Outlined.Search, null, tint = Oyla.Muted, modifier = Modifier.size(24.dp))
        BasicTextField(
            value = value, onValueChange = onChange, singleLine = true,
            textStyle = TextStyle(color = Oyla.Ink, fontSize = 18.sp, fontWeight = FontWeight.Bold),
            modifier = Modifier.weight(1f),
            decorationBox = { inner -> Box { if (value.isEmpty()) Text("Найти ребёнка по имени или фамилии", color = Oyla.Muted, fontSize = 18.sp, fontWeight = FontWeight.Bold); inner() } }
        )
        if (value.isNotEmpty()) Icon(Icons.Outlined.Close, "Очистить", tint = Oyla.Muted, modifier = Modifier.size(24.dp).clickable { onChange("") })
    }
}

@Composable
private fun FilterChip(label: String, on: Boolean, onClick: () -> Unit) {
    val bg by animateColorAsState(if (on) Oyla.Ink else Oyla.Card, label = "filter")
    Text(label, color = if (on) Color.White else Oyla.Ink, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false,
        modifier = Modifier.height(42.dp).clip(RoundedCornerShape(50)).background(bg).clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChildRowCard(child: DeviceCatalogChild, state: ManagedLessonLaunchState, onOpen: () -> Unit) {
    val flower = state.flowers[child.id]
    val last = state.lastLessons[child.id]
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Oyla.Card).clickable(onClick = onOpen).padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        if (flower != null && flower.values.isNotEmpty()) {
            SkillFlower(flowerValues(flower.domainCodes, flower.values), Modifier.size(92.dp), maxSize = 92.dp, showNumbers = false, center = child.firstName.take(1), delayMs = 0)
        } else Avatar(child.firstName, 72.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(fullName(child), color = Oyla.Ink, fontSize = 23.sp, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                ageText(child.birthDate)?.let { Chip(it, Oyla.Page, Oyla.Ink, fontSize = 14.sp) }
                if (flower != null && flower.goals > 0) Chip("★ целей: ${flower.goals}", Oyla.CoralSoft, Oyla.Coral, fontSize = 14.sp)
                when {
                    flower == null -> {}
                    flower.scored == 0 -> Chip("ABLLS не оценён", Oyla.Page, Oyla.Muted, fontSize = 14.sp)
                    else -> Chip("освоено ${(flower.total * 100).toInt()}% · оценка ${flower.assessedOn?.let(::hubShortDate) ?: ""}".trim(), Oyla.TealSoft, Oyla.TealDark, fontSize = 14.sp)
                }
            }
            Text(
                last?.let { "Прошлое занятие: ${hubShortDate(it.startedAt)} · ${it.completedCount} из ${it.exerciseCount} ${hubTasksWord(it.exerciseCount)}" } ?: "Ещё не занимались в Ойле",
                color = Oyla.Muted, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
        PressableButton("Открыть", onOpen, height = 50.dp, fontSize = 18.sp, depth = 5.dp)
    }
}

@Composable
private fun HomeAside(state: ManagedLessonLaunchState, modifier: Modifier) {
    val weekAgo = LocalDate.now().minusDays(7)
    val lessonsWeek = state.lastLessons.values.count { runCatching { !LocalDate.parse(it.startedAt.take(10)).isBefore(weekAgo) }.getOrDefault(false) }
    val goals = state.flowers.values.sumOf { it.goals }
    val unscored = state.children.count { (state.flowers[it.id]?.scored ?: 0) == 0 }
    val idleWithGoals = state.children.count { c -> (state.flowers[c.id]?.goals ?: 0) > 0 && state.lastLessons[c.id]?.startedAt?.let { runCatching { LocalDate.parse(it.take(10)).isBefore(weekAgo) }.getOrDefault(true) } != false }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Oyla.Card).padding(20.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.Top
        ) {
            Mascot(Modifier.size(70.dp))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("ОЙЛИК ПОДСКАЗЫВАЕТ", color = Oyla.TealDeep, fontSize = 13.sp, fontWeight = FontWeight.Black)
                Text(
                    when {
                        state.children.isEmpty() -> "Импортируйте детей из CRM — у каждого появится цветок навыков."
                        idleWithGoals > 0 -> "У $idleWithGoals ${childrenWord(idleWithGoals, genitive = true)} есть цели, но больше недели не было занятий."
                        unscored > 0 -> "$unscored ${childrenWord(unscored)} без оценки ABLLS: цветок появится после оценки в CRM."
                        else -> "Нажмите на ребёнка — откроется его цветок навыков и сборка занятия."
                    },
                    color = Oyla.Ink, fontSize = 17.sp, fontWeight = FontWeight.Bold, lineHeight = 23.sp
                )
            }
        }
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Oyla.Card).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Неделя", color = Oyla.Ink, fontSize = 18.sp, fontWeight = FontWeight.Black)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile("$lessonsWeek", "занятий", Modifier.weight(1f))
                StatTile("$goals", "целей", Modifier.weight(1f))
                StatTile("$unscored", "без оценки", Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun StatTile(value: String, label: String, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(16.dp)).background(Oyla.Page).padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(value, color = Oyla.Ink, fontSize = 28.sp, fontWeight = FontWeight.Black)
        Text(label, color = Oyla.Muted, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 2, lineHeight = 15.sp, softWrap = label.contains(' '))
    }
}

// ——— The child's profile: flower on the left, the domain's skills (tick to train) on the right ———

@Composable
private fun ChildScreen(state: ManagedLessonLaunchState, viewModel: ManagedLessonLaunchViewModel) {
    val child = state.child ?: return
    val profile = state.profile
    val categories = profile?.categories.orEmpty().sortedBy { Oyla.domainNumber(it.code) }
    val open = categories.firstOrNull { it.code == state.openDomain }
        ?: categories.firstOrNull { c -> c.skills.any { it.isGoal } } ?: categories.firstOrNull()
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().height(52.dp).background(Oyla.Card).padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            BackSquare { viewModel.setPane(HubPane.HOME) }
            Avatar(child.firstName, 36.dp)
            Column(Modifier.weight(1f)) {
                Text(fullName(child), color = Oyla.Ink, fontSize = 19.sp, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis, lineHeight = 21.sp)
                Text(
                    listOfNotNull(
                        ageText(child.birthDate),
                        when {
                            state.profileLoading && profile == null -> "загружаем навыки…"
                            profile?.lastAssessment != null -> "ABLLS" + (if (profile.lastAssessment.source == "CRM") " из CRM" else "") + " от ${hubShortDate(profile.lastAssessment.assessedOn)}"
                            profile != null -> "ABLLS ещё не оценён"
                            else -> null
                        }
                    ).joinToString(" · "),
                    color = Oyla.Muted, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, lineHeight = 14.sp
                )
            }
            SoftButton("Наборы · ${state.templates.size}", { viewModel.setPane(HubPane.PACKS) }, height = 40.dp)
            PressableButton("Собрать занятие", { viewModel.openGames(open?.code) },
                height = 40.dp, fontSize = 16.sp, depth = 3.dp) { Icon(Icons.AutoMirrored.Outlined.ArrowForward, null, tint = Color.White) }
        }
        state.errorMessage?.let { Text(it, color = Oyla.Coral, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 24.dp, top = 6.dp)) }
        Row(Modifier.weight(1f).fillMaxWidth().padding(14.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            if (profile == null) {
                EmptyCard(if (state.profileLoading) "Загружаем карту навыков…" else "Карта навыков появится, когда сервер её отдаст", Modifier.fillMaxHeight())
            } else {
                FlowerCard(categories, open, viewModel, Modifier.width(380.dp).fillMaxHeight())
                if (open != null) DomainCard(open, state, viewModel, Modifier.weight(1f).fillMaxHeight())
            }
        }
    }
}

private fun share(c: ChildSkillCategory): Float {
    val max = c.skills.sumOf { it.maxScore }
    return if (max == 0) 0f else c.skills.sumOf { it.score ?: 0 }.toFloat() / max
}

@Composable
private fun FlowerCard(categories: List<ChildSkillCategory>, open: ChildSkillCategory?, viewModel: ManagedLessonLaunchViewModel, modifier: Modifier) {
    val values = MutableList(14) { 0f }.also { list -> categories.forEach { c -> val n = Oyla.domainNumber(c.code); if (n in 1..14) list[n - 1] = share(c) } }
    val acquired = categories.sumOf { it.acquired }
    val total = categories.sumOf { it.total }
    Column(
        modifier.clip(RoundedCornerShape(24.dp)).background(Oyla.Card).padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text("Нажмите на лепесток — справа навыки раздела", color = Oyla.Muted, fontSize = 14.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        SkillFlower(
            values, Modifier.weight(1f).fillMaxWidth(), maxSize = 360.dp, selected = open?.let { Oyla.domainNumber(it.code) - 1 } ?: -1,
            onPick = { index -> viewModel.openDomain(categories.firstOrNull { Oyla.domainNumber(it.code) == index + 1 }?.code) },
            center = if (total == 0) "0%" else "${acquired * 100 / total}%", caption = "освоено из $total"
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            listOf("1" to "Тело", "4" to "Речь", "6" to "Мышление", "10" to "Общение").forEach { (code, label) ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Box(Modifier.size(11.dp).clip(RoundedCornerShape(4.dp)).background(Oyla.domainColor(code)))
                    Text(label, color = Oyla.Muted, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
                }
            }
        }
    }
}

private val ScoreLabels = listOf("не выполняет", "начал", "с помощью", "почти сам", "освоено")

@Composable
private fun DomainCard(category: ChildSkillCategory, state: ManagedLessonLaunchState, viewModel: ManagedLessonLaunchViewModel, modifier: Modifier) {
    val all = category.skills
    val skills = all.filter { !state.tabletOnly || it.tablet != "NONE" }
    val groups = skills.groupBy { it.subdomain.ifBlank { category.name } }.toList()
    val counts = (0..4).map { s -> all.count { it.score == s } }
    val unscored = all.count { it.score == null }
    Column(modifier.clip(RoundedCornerShape(24.dp)).background(Oyla.Card)) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(Oyla.domainColor(category.code)), contentAlignment = Alignment.Center) {
                Text("${Oyla.domainNumber(category.code)}", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Black)
            }
            Column(Modifier.weight(1f)) {
                Text(category.name.ifBlank { Oyla.domainShort(category.code) }, color = Oyla.Ink, fontSize = 18.sp, fontWeight = FontWeight.Black,
                    maxLines = 2, lineHeight = 20.sp, overflow = TextOverflow.Ellipsis)
                Text("освоено ${if (category.total == 0) 0 else category.acquired * 100 / category.total}% · ${all.size} навыков · на планшете ${all.count { it.tablet != "NONE" }}",
                    color = Oyla.Muted, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
            }
            SmallChip("Все", !state.tabletOnly) { viewModel.setTabletOnly(false) }
            SmallChip("Для планшета", state.tabletOnly) { viewModel.setTabletOnly(true) }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(6.dp).clip(RoundedCornerShape(3.dp)).background(Oyla.Page)) {
            (4 downTo 0).forEach { s -> if (counts[s] > 0) Box(Modifier.weight(counts[s].toFloat()).fillMaxHeight().background(Oyla.scoreColor(s))) }
            if (unscored > 0) Spacer(Modifier.weight(unscored.toFloat()))
        }
        LazyColumn(Modifier.weight(1f).padding(top = 4.dp)) {
            groups.forEach { (name, list) ->
                item(key = "g:$name") {
                    Text(name, color = Oyla.Muted, fontSize = 13.sp, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 2.dp))
                }
                items(list, key = { it.id }) { skill -> SkillLine(skill, Modifier.animateItem()) }
            }
            if (groups.isEmpty()) item { Text("В этом разделе нет навыков для планшета", color = Oyla.Muted, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(16.dp)) }
            item { Spacer(Modifier.height(8.dp)) }
        }
        Text("Баллы ABLLS: " + (4 downTo 0).joinToString("   ") { "$it — ${ScoreLabels[it]}" },
            color = Oyla.Muted, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth().background(Oyla.Page).padding(horizontal = 16.dp, vertical = 6.dp))
    }
}

@Composable
private fun SkillLine(skill: ChildSkill, modifier: Modifier) {
    val trainable = skill.tablet != "NONE"
    Row(
        modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(skill.code, color = Oyla.Muted, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.width(44.dp))
        Text(skill.title, color = if (trainable) Oyla.Ink else Oyla.Muted, fontSize = 16.sp, fontWeight = FontWeight.Bold, lineHeight = 19.sp,
            modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (skill.isGoal) Icon(Icons.Outlined.Star, "Цель", tint = Oyla.Coral, modifier = Modifier.size(20.dp))
        Text(
            when (skill.tablet) { "FULL" -> "планшет"; "PARTIAL" -> "частично"; else -> "вживую" },
            color = when (skill.tablet) { "FULL" -> Oyla.TealDeep; "PARTIAL" -> Color(0xFF8A5A00); else -> Oyla.Muted },
            fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.width(70.dp), maxLines = 1
        )
        ScorePill(skill.score, size = 30.dp)
    }
}

@Composable
internal fun Bar(value: Float, color: Color, modifier: Modifier = Modifier, height: Dp = 8.dp) {
    val animated by animateFloatAsState(value.coerceIn(0f, 1f), Oyla.bouncy(), label = "bar")
    Box(modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(50)).background(Oyla.Line)) {
        Box(Modifier.fillMaxWidth(animated.coerceIn(0f, 1f)).fillMaxHeight().clip(RoundedCornerShape(50)).background(color))
    }
}

@Composable
internal fun ScorePill(score: Int?, size: Dp = 32.dp, strong: Boolean = false) {
    Box(
        Modifier.size(size).clip(RoundedCornerShape(10.dp)).background(Oyla.scoreColor(score))
            .let { if (strong) it.border(3.dp, Oyla.Ink, RoundedCornerShape(10.dp)) else it },
        contentAlignment = Alignment.Center
    ) { Text(score?.toString() ?: "–", color = Oyla.scoreInk(score), fontSize = (size.value * 0.5f).sp, fontWeight = FontWeight.Black) }
}

// ——— Builder and packs: shared header ———

@Composable
private fun LessonHeader(state: ManagedLessonLaunchState, viewModel: ManagedLessonLaunchViewModel) {
    val child = state.child ?: return
    Row(
        Modifier.fillMaxWidth().height(52.dp).background(Oyla.Card).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        BackSquare { viewModel.setPane(HubPane.CHILD) }
        Avatar(child.firstName, 36.dp)
        Column(Modifier.weight(1f)) {
            Text("Занятие · ${child.firstName}", color = Oyla.Ink, fontSize = 19.sp, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Row(Modifier.clip(RoundedCornerShape(50)).background(Oyla.Page).padding(3.dp)) {
            listOf(HubPane.BUILD to "Игры", HubPane.PACKS to "Наборы · ${state.templates.size}").forEach { (pane, label) ->
                val on = state.pane == pane
                Text(label, color = if (on) Oyla.Ink else Oyla.Muted, fontSize = 16.sp, fontWeight = FontWeight.Black, maxLines = 1,
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(if (on) Oyla.Card else Oyla.Page).clickable { viewModel.setPane(pane) }
                        .padding(horizontal = 16.dp, vertical = 6.dp))
            }
        }
        TabletPicker(state, viewModel)
    }
}

// ——— «Собрать занятие» ———

@Composable
private fun BuildScreen(state: ManagedLessonLaunchState, viewModel: ManagedLessonLaunchViewModel) {
    Column(Modifier.fillMaxSize()) {
        LessonHeader(state, viewModel)
        Row(Modifier.weight(1f).fillMaxWidth().padding(10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SkillPicker(state, viewModel, Modifier.width(250.dp).fillMaxHeight())
            GamesColumn(state, viewModel, Modifier.weight(1f).fillMaxHeight())
            PlanColumn(state, viewModel, Modifier.width(270.dp).fillMaxHeight())
        }
    }
}

@Composable
private fun SkillPicker(state: ManagedLessonLaunchState, viewModel: ManagedLessonLaunchViewModel, modifier: Modifier) {
    val codes = (state.profile ?: state.profiles.values.firstOrNull())?.categories?.map { it.code }?.sortedBy { Oyla.domainNumber(it) }.orEmpty()
    val skills = state.buildSkills.sortedByDescending { it.id in state.pickedSkills }
    Column(modifier.clip(RoundedCornerShape(24.dp)).background(Oyla.Card), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp), verticalAlignment = Alignment.Bottom) {
            Text("Навыки", color = Oyla.Ink, fontSize = 19.sp, fontWeight = FontWeight.Black, modifier = Modifier.weight(1f))
            Text("выбрано ${state.pickedSkills.size}", color = Oyla.TealDeep, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
        }
        Column(Modifier.padding(horizontal = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            codes.chunked(7).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    row.forEach { code ->
                        val on = code in state.buildDomains
                        val bg by animateColorAsState(if (on) Oyla.domainColor(code) else Oyla.domainSoft(code), label = "domain")
                        Box(
                            Modifier.weight(1f).height(34.dp).clip(RoundedCornerShape(10.dp)).background(bg).clickable { viewModel.toggleBuildDomain(code) },
                            contentAlignment = Alignment.Center
                        ) { Text("${Oyla.domainNumber(code)}", color = if (on) Color.White else Oyla.domainDeep(code), fontSize = 15.sp, fontWeight = FontWeight.Black) }
                    }
                    repeat(7 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
            if (state.goalPlan != null && state.goalItems.isNotEmpty()) SmallChip("★ Занятие под цели", false, accent = Oyla.Coral, onClick = viewModel::buildForGoals)
        }
        if (state.buildDomains.isEmpty()) Text("Нажмите номер раздела — здесь появятся навыки ребёнка для планшета.",
            color = Oyla.Muted, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 16.dp))
        LazyColumn(Modifier.weight(1f)) {
            items(skills, key = { it.id }) { skill ->
                val on = skill.id in state.pickedSkills
                Row(
                    Modifier.animateItem().fillMaxWidth().background(if (on) Oyla.TealSoft else Color.Transparent)
                        .clickable { viewModel.togglePickedSkill(skill.id) }.padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    Box(
                        Modifier.size(24.dp).clip(RoundedCornerShape(7.dp)).background(if (on) Oyla.TealDeep else Color.White)
                            .let { if (on) it else it.border(2.dp, Color(0xFFC9D3E0), RoundedCornerShape(7.dp)) },
                        contentAlignment = Alignment.Center
                    ) { if (on) Icon(Icons.Outlined.Check, null, tint = Color.White, modifier = Modifier.size(16.dp)) }
                    Column(Modifier.weight(1f)) {
                        Text(skill.title, color = Oyla.Ink, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 18.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(listOfNotNull(skill.code, "цель".takeIf { skill.isGoal }, state.skillDomains[skill.id]?.let { "раздел ${Oyla.domainNumber(it)}" }).joinToString(" · "),
                            color = if (skill.isGoal) Oyla.Coral else Oyla.Muted, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    ScorePill(skill.score, size = 28.dp)
                }
            }
        }
    }
}

@Composable
private fun SmallChip(label: String, on: Boolean, accent: Color = Oyla.Ink, onClick: () -> Unit) {
    val bg by animateColorAsState(if (on) accent else Oyla.Page, label = "chip")
    Text(label, color = if (on) Color.White else accent, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(bg).clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 9.dp))
}

private fun levelText(level: Int?) = when (level) {
    1 -> "уровень 1 · с опорой"; 2 -> "уровень 2 · обычный"; 3 -> "уровень 3 · посложнее"; else -> null
}

@Composable
private fun GamesColumn(state: ManagedLessonLaunchState, viewModel: ManagedLessonLaunchViewModel, modifier: Modifier) {
    val games = state.visibleGames
    val byId = state.profile?.categories.orEmpty().flatMap { it.skills }.associateBy { it.id }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            when { state.pickedSkills.isNotEmpty() -> "Игры под навыки · ${games.size}"; state.buildDomains.isNotEmpty() -> "Игры разделов · ${games.size}"; else -> "Все игры · ${games.size}" },
            color = Oyla.Ink, fontSize = 18.sp, fontWeight = FontWeight.Black, maxLines = 1, modifier = Modifier.padding(start = 6.dp, top = 6.dp)
        )
        if (games.isEmpty()) EmptyCard("Под эти навыки игр пока нет. Отметьте другие навыки или разделы.", Modifier.weight(1f))
        else LazyVerticalGrid(GridCells.Adaptive(170.dp), Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(games, key = { it.id }) { game ->
                val inQueue = state.queue.filter { it.game.id == game.id }.sumOf { it.count }
                val tags = game.skillIds.filter { it in state.pickedSkills }.mapNotNull(byId::get)
                BigGameCard(game, if (game.generated) viewModel.suggestedLevel(game) else null, tags, inQueue, Modifier.animateItem()) { viewModel.addGame(game) }
            }
            item { Spacer(Modifier.height(8.dp)) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BigGameCard(game: DeviceGame, level: Int?, tags: List<ChildSkill>, inQueue: Int, modifier: Modifier, onAdd: () -> Unit) {
    val pop = remember { Animatable(1f) }
    var seen by remember { mutableStateOf(inQueue) }
    LaunchedEffect(inQueue) {
        if (inQueue > seen) { pop.animateTo(1.07f, tween(110)); pop.animateTo(1f, spring(dampingRatio = 0.4f, stiffness = 500f)) }
        seen = inQueue
    }
    Column(
        modifier.graphicsLayer { scaleX = pop.value; scaleY = pop.value }.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Oyla.Card)
            .border(3.dp, if (inQueue > 0) Oyla.Teal else Color.Transparent, RoundedCornerShape(18.dp)).clickable(onClick = onAdd).padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GameBadge(game.activityType, size = 44.dp, iconSize = 26.dp)
            Text(if (game.generated) gameLabel(game.activityType) else game.title, color = Oyla.Ink, fontSize = 16.sp, fontWeight = FontWeight.Black,
                lineHeight = 18.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        }
        Text(
            listOfNotNull(game.title.takeIf { game.generated && it != gameLabel(game.activityType) }, levelText(level) ?: gameLabel(game.activityType).takeIf { !game.generated })
                .joinToString(" · "),
            color = Oyla.Muted, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 2, lineHeight = 15.sp, overflow = TextOverflow.Ellipsis
        )
        if (tags.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            tags.take(3).forEach { Chip(it.code, Oyla.TealSoft, Oyla.TealDark, fontSize = 12.sp) }
            if (tags.size > 3) Chip("+${tags.size - 3}", Oyla.Page, Oyla.Muted, fontSize = 12.sp)
        }
        Box(
            Modifier.fillMaxWidth().height(38.dp).clip(RoundedCornerShape(12.dp)).background(if (inQueue > 0) Oyla.TealSoft else Oyla.Ink),
            contentAlignment = Alignment.Center
        ) {
            Text(if (inQueue > 0) "✓ В занятии ×$inQueue" else "+ Добавить", color = if (inQueue > 0) Oyla.TealDark else Color.White, fontSize = 15.sp, fontWeight = FontWeight.Black, maxLines = 1)
        }
    }
}

@Composable
private fun PlanColumn(state: ManagedLessonLaunchState, viewModel: ManagedLessonLaunchViewModel, modifier: Modifier) {
    var saveDialog by remember { mutableStateOf(false) }
    val picked = state.pickedSkills
    val covered = picked.count { id -> state.queue.any { id in it.game.skillIds } }
    Column(modifier.clip(RoundedCornerShape(24.dp)).background(Oyla.Card).padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text("Занятие", color = Oyla.Ink, fontSize = 19.sp, fontWeight = FontWeight.Black, modifier = Modifier.weight(1f))
            Text("${state.queueTotal} ${hubTasksWord(state.queueTotal)} · ~${state.queueTotal * 3} мин", color = Oyla.Muted, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
        }
        (state.editingTemplate?.let { "меняем набор «${it.name}»" } ?: state.queueBase?.let { "на основе «$it»" } ?: state.queueName?.let { "подобрано под цели" })
            ?.let { Text(it, color = Oyla.TealDeep, fontSize = 13.sp, fontWeight = FontWeight.Bold) }
        if (state.queue.isEmpty()) Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            Text("Нажмите «+ Добавить» у игры — она встанет сюда. Каждый повтор — новый вариант.", color = Oyla.Muted, fontSize = 15.sp,
                fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        } else LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            itemsIndexed(state.queue) { index, item -> PlanLine(index, item, state.queue.size, viewModel, Modifier.animateItem()) }
        }
        if (picked.isNotEmpty()) Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row { Text("Покрывает навыки", color = Oyla.Ink, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
                Text("$covered из ${picked.size}", color = Oyla.TealDeep, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold) }
            Bar(covered.toFloat() / picked.size, Oyla.Teal, height = 10.dp)
        }
        if (state.queue.isNotEmpty()) SoftButton(if (state.editingTemplateId != null) "Сохранить набор" else "Сохранить как набор", { saveDialog = true }, Modifier.fillMaxWidth(), height = 44.dp, enabled = !state.isLoading)
        StartButton(state, viewModel)
    }
    if (saveDialog) SaveDialog(state, viewModel) { saveDialog = false }
}

@Composable
private fun PlanLine(index: Int, item: BuiltItem, size: Int, viewModel: ManagedLessonLaunchViewModel, modifier: Modifier) {
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color(0xFFF3F6F9)).padding(horizontal = 8.dp, vertical = 7.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GameBadge(item.game.activityType, size = 30.dp, iconSize = 17.dp)
            Text("${index + 1}. ${if (item.game.generated) gameLabel(item.game.activityType) else item.game.title}", color = Oyla.Ink, fontSize = 15.sp,
                fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Icon(Icons.Outlined.KeyboardArrowUp, "Выше", tint = if (index > 0) Oyla.Ink else Oyla.Line,
                modifier = Modifier.size(24.dp).clip(CircleShape).clickable(enabled = index > 0) { viewModel.moveItem(index, -1) })
            Icon(Icons.Outlined.KeyboardArrowDown, "Ниже", tint = if (index < size - 1) Oyla.Ink else Oyla.Line,
                modifier = Modifier.size(24.dp).clip(CircleShape).clickable(enabled = index < size - 1) { viewModel.moveItem(index, 1) })
            Icon(Icons.Outlined.Close, "Убрать", tint = Oyla.Muted, modifier = Modifier.size(26.dp).clip(CircleShape).clickable { viewModel.removeItem(index) }.padding(3.dp))
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            if (item.game.generated) {
                Text("ур.", color = Oyla.Muted, fontSize = 12.sp, fontWeight = FontWeight.Black)
                (1..3).forEach { level ->
                    val on = (item.level ?: 1) == level
                    val bg by animateColorAsState(if (on) Oyla.TealDeep else Oyla.Card, label = "level")
                    Box(Modifier.size(26.dp).clip(RoundedCornerShape(8.dp)).background(bg).clickable { viewModel.setLevel(index, level) }, contentAlignment = Alignment.Center) {
                        Text("$level", color = if (on) Color.White else Oyla.Ink, fontSize = 13.sp, fontWeight = FontWeight.Black)
                    }
                }
            }
            Spacer(Modifier.weight(1f))
            MiniText("−", item.count > 1) { viewModel.changeCount(index, -1) }
            Text("×${item.count}", color = Oyla.Ink, fontSize = 14.sp, fontWeight = FontWeight.Black, textAlign = TextAlign.Center, modifier = Modifier.width(26.dp))
            MiniText("+", item.count < 10) { viewModel.changeCount(index, 1) }
        }
    }
}

@Composable
private fun MiniText(text: String, enabled: Boolean, onClick: () -> Unit) {
    Box(Modifier.size(26.dp).clip(RoundedCornerShape(8.dp)).background(Oyla.Card).clickable(enabled = enabled, onClick = onClick), contentAlignment = Alignment.Center) {
        Text(text, color = if (enabled) Oyla.Ink else Oyla.Line, fontSize = 16.sp, fontWeight = FontWeight.Black)
    }
}

@Composable
private fun StartButton(state: ManagedLessonLaunchState, viewModel: ManagedLessonLaunchViewModel) {
    val building = state.tab == LessonTab.BUILD
    val missing = when {
        state.specialistId == null -> "Выберите, кто ведёт занятие"
        building && state.queue.isEmpty() -> "Добавьте хотя бы одну игру"
        !building && state.lessonTemplateId == null -> "Выберите набор"
        state.childDeviceId == null -> "Включите детский планшет — он появится сам"
        else -> null
    }
    (state.errorMessage ?: state.savedMessage ?: missing)?.let {
        Text(it, color = if (state.errorMessage != null) Oyla.Coral else if (state.savedMessage != null) Oyla.TealDeep else Oyla.Muted,
            fontSize = 14.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
    }
    PressableButton(
        if (state.isLoading) "Запускаем…" else "▶  Начать занятие", viewModel::createLesson, Modifier.fillMaxWidth(),
        enabled = missing == null && !state.isLoading, height = 52.dp, fontSize = 19.sp
    )
}

@Composable
private fun SaveDialog(state: ManagedLessonLaunchState, viewModel: ManagedLessonLaunchViewModel, onClose: () -> Unit) {
    var name by remember { mutableStateOf(state.editingTemplate?.name ?: state.queueName ?: state.child?.let { "Для ${it.firstName}" } ?: "Мой набор") }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(if (state.editingTemplateId != null) "Сохранить набор" else "Новый набор") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Набор появится в «Моих наборах» на всех планшетах центра. Менять его сможете только вы.", color = Oyla.Muted)
                OutlinedTextField(value = name, onValueChange = { name = it.take(160) }, singleLine = true, label = { Text("Название") })
            }
        },
        confirmButton = { TextButton(onClick = { onClose(); viewModel.saveQueueAsTemplate(name) }, enabled = name.isNotBlank()) { Text("Сохранить") } },
        dismissButton = { TextButton(onClick = onClose) { Text("Отмена") } }
    )
}

// ——— «Мои наборы» ———

@Composable
private fun PacksScreen(state: ManagedLessonLaunchState, viewModel: ManagedLessonLaunchViewModel) {
    var confirmDelete by remember { mutableStateOf<DeviceLessonTemplate?>(null) }
    val packs = state.visibleTemplates
    val preview = state.templates.firstOrNull { it.id == state.lessonTemplateId } ?: packs.firstOrNull()
    LaunchedEffect(preview?.id) { if (preview != null && state.lessonTemplateId != preview.id) viewModel.takePack(preview.id) }
    Column(Modifier.fillMaxSize()) {
        LessonHeader(state, viewModel)
        Row(Modifier.weight(1f).fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(PackFilter.ALL to "Все", PackFilter.MINE to "Мои", PackFilter.CENTER to "Центра", PackFilter.OYLA to "Ойлы").forEach { (filter, label) ->
                        FilterChip(label, state.packFilter == filter) { viewModel.setPackFilter(filter) }
                    }
                }
                if (packs.isEmpty()) EmptyCard(if (state.packFilter == PackFilter.MINE) "Своих наборов пока нет: соберите занятие и сохраните его" else "Наборов нет", Modifier.weight(1f))
                else LazyVerticalGrid(GridCells.Fixed(2), Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(packs, key = { it.id }) { pack -> PackCard(pack, selected = pack.id == preview?.id, mine = state.isMine(pack)) { viewModel.takePack(pack.id) } }
                }
            }
            Column(Modifier.width(400.dp).fillMaxHeight().clip(RoundedCornerShape(26.dp)).background(Oyla.Card).padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (preview == null) { Text("Выберите набор", color = Oyla.Muted, fontSize = 16.sp); return@Column }
                val mine = state.isMine(preview)
                Text(preview.name, color = Oyla.Ink, fontSize = 22.sp, fontWeight = FontWeight.Black, maxLines = 2)
                Text("${preview.exerciseCount} ${hubTasksWord(preview.exerciseCount)} · ${ownerLabel(preview, mine)}", color = Oyla.Muted, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    itemsIndexed(preview.exercises) { index, exercise ->
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("${index + 1}", color = Oyla.Muted, fontSize = 15.sp, fontWeight = FontWeight.Black, modifier = Modifier.width(24.dp))
                            GameBadge(exercise.activityType, size = 34.dp, iconSize = 18.dp)
                            Text(exercise.title, color = Oyla.Ink, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            exercise.level?.let { Chip("ур.$it", Oyla.TealSoft, Oyla.TealDeep, fontSize = 12.sp) }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (mine) SoftButton("Изменить", { viewModel.openPackInBuilder(preview.id, edit = true) }, Modifier.weight(1f), height = 46.dp)
                    SoftButton("Копия", { viewModel.openPackInBuilder(preview.id, edit = false) }, Modifier.weight(1f), height = 46.dp,
                        enabled = state.builderAvailable && preview.exercises.all { it.exerciseId != null })
                    if (mine) SoftButton("Удалить", { confirmDelete = preview }, Modifier.weight(1f), height = 46.dp, color = Oyla.Coral)
                }
                StartButton(state, viewModel)
            }
        }
    }
    confirmDelete?.let { pack ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("Удалить набор «${pack.name}»?") },
            text = { Text("Он пропадёт из ваших наборов. Прошлые занятия по нему останутся в истории.") },
            confirmButton = { TextButton(onClick = { confirmDelete = null; viewModel.deletePack(pack.id) }) { Text("Удалить", color = Oyla.Coral) } },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("Отмена") } }
        )
    }
}

private fun ownerLabel(pack: DeviceLessonTemplate, mine: Boolean) = when {
    mine -> "мой набор"
    pack.ownership == "SYSTEM" -> "набор Ойлы"
    else -> "набор центра"
}

@Composable
private fun PackCard(pack: DeviceLessonTemplate, selected: Boolean, mine: Boolean, onClick: () -> Unit) {
    val types = pack.exercises.map { it.activityType }.distinct()
    Column(
        Modifier.fillMaxWidth().height(132.dp).clip(RoundedCornerShape(22.dp)).background(Oyla.Card)
            .border(3.dp, if (selected) Oyla.Teal else Color.Transparent, RoundedCornerShape(22.dp)).clickable(onClick = onClick).padding(14.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column {
            Text(pack.name, color = Oyla.Ink, fontSize = 18.sp, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${pack.exerciseCount} ${hubTasksWord(pack.exerciseCount)} · ${ownerLabel(pack, mine)}", color = Oyla.Muted, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            types.take(7).forEach { GameBadge(it, size = 30.dp, iconSize = 16.dp) }
            if (types.size > 7) Chip("+${types.size - 7}", Oyla.Page, Oyla.Muted, fontSize = 12.sp)
        }
    }
}

// ——— Small shared pieces ———

@Composable
private fun BackSquare(onClick: () -> Unit) {
    Box(Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(Oyla.Page).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Назад", tint = Oyla.Ink)
    }
}

@Composable
private fun Avatar(name: String, size: Dp) {
    Box(Modifier.size(size).clip(CircleShape).background(Oyla.Amber), contentAlignment = Alignment.Center) {
        Text(name.take(1).uppercase(), color = Color.White, fontSize = (size.value * 0.45f).sp, fontWeight = FontWeight.Black)
    }
}

@Composable
private fun EmptyCard(text: String, modifier: Modifier) {
    Box(modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(Oyla.Card).padding(24.dp), contentAlignment = Alignment.Center) {
        Text(text, color = Oyla.Muted, fontSize = 18.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
    }
}

private fun fullName(child: DeviceCatalogChild) = "${child.firstName} ${child.lastName.orEmpty()}".trim()

/** Server values in domain-code order → petal order 1…14. */
internal fun flowerValues(codes: List<String>, values: List<Float>): List<Float> {
    val out = MutableList(14) { 0f }
    codes.forEachIndexed { i, code -> val n = Oyla.domainNumber(code); if (n in 1..14) out[n - 1] = values.getOrElse(i) { 0f } }
    return out
}

private fun greeting(name: String?): String {
    val hour = LocalTime.now().hour
    val hello = when (hour) { in 5..11 -> "Доброе утро"; in 12..17 -> "Добрый день"; in 18..22 -> "Добрый вечер"; else -> "Доброй ночи" }
    return if (name.isNullOrBlank()) hello else "$hello, $name"
}

private fun todayLine(): String = LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale("ru")))
    .replaceFirstChar { it.titlecase(Locale("ru")) }

internal fun ageText(birthDate: String?): String? = runCatching {
    val p = Period.between(LocalDate.parse(birthDate!!.take(10)), LocalDate.now())
    val years = p.years
    val yWord = when { years % 10 == 1 && years % 100 != 11 -> "год"; years % 10 in 2..4 && years % 100 !in 12..14 -> "года"; else -> "лет" }
    if (p.months > 0) "$years $yWord ${p.months} мес" else "$years $yWord"
}.getOrNull()

private fun childrenWord(n: Int, genitive: Boolean = false): String {
    val mod10 = n % 10; val mod100 = n % 100
    return when {
        genitive -> if (mod10 == 1 && mod100 != 11) "ребёнка" else "детей"
        mod10 == 1 && mod100 != 11 -> "ребёнок"
        mod10 in 2..4 && mod100 !in 12..14 -> "ребёнка"
        else -> "детей"
    }
}

internal fun hubShortDate(iso: String): String = runCatching {
    val date = LocalDate.parse(iso.take(10))
    "%02d.%02d".format(date.dayOfMonth, date.monthValue)
}.getOrDefault(iso.take(10))

internal fun hubTasksWord(n: Int): String {
    val mod10 = n % 10; val mod100 = n % 100
    return when {
        mod10 == 1 && mod100 != 11 -> "задание"
        mod10 in 2..4 && mod100 !in 12..14 -> "задания"
        else -> "заданий"
    }
}
