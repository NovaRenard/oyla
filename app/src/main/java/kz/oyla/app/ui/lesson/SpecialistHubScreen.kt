package kz.oyla.app.ui.lesson

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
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
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kz.oyla.app.data.remote.dto.ChildSkill
import kz.oyla.app.data.remote.dto.ChildSkillCategory
import kz.oyla.app.data.remote.dto.DeviceCatalogChild
import kz.oyla.app.data.remote.dto.DeviceGame
import kz.oyla.app.data.remote.dto.DeviceLessonResponse
import kz.oyla.app.data.remote.dto.DeviceLessonTemplate
import kz.oyla.app.ui.skills.SkillFlower
import kz.oyla.app.ui.theme.Chip
import kz.oyla.app.ui.theme.Oyla
import kz.oyla.app.ui.theme.PressableButton
import kz.oyla.app.ui.theme.SoftButton

/**
 * The specialist's home (mockups «Сегодня», «Ребёнок», «Собрать занятие», «Наборы»): children with their skill
 * flowers on the left; for the chosen child their skill map, the lesson builder by ABLLS domain, and lesson
 * packs; one coral «Начать занятие» at the bottom.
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

    Column(Modifier.fillMaxSize().background(Oyla.Page).safeDrawingPadding()) {
        HubTopBar(state, centerName, viewModel, onOpenSettings)
        Row(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            ChildrenColumn(state, viewModel, Modifier.width(292.dp).fillMaxHeight())
            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val child = state.child
                if (child == null) {
                    EmptyCard(if (state.catalogLoading) "Загружаем детей…" else "Выберите ребёнка слева", Modifier.weight(1f))
                } else {
                    ChildHeader(child, state, viewModel)
                    state.errorMessage?.let { Text(it, color = Oyla.Coral, fontSize = 14.sp, fontWeight = FontWeight.Bold) }
                    AnimatedContent(
                        targetState = state.pane, label = "pane", modifier = Modifier.weight(1f),
                        transitionSpec = { (fadeIn() + slideInVertically { it / 16 }) togetherWith fadeOut() }
                    ) { pane ->
                        when (pane) {
                            HubPane.SKILLS -> SkillsPane(state, viewModel)
                            HubPane.BUILD -> BuildPane(state, viewModel)
                            HubPane.PACKS -> PacksPane(state, viewModel)
                        }
                    }
                }
            }
        }
        StartBar(state, viewModel)
    }
}

// ——— Top bar ———

@Composable
private fun HubTopBar(state: ManagedLessonLaunchState, centerName: String, viewModel: ManagedLessonLaunchViewModel, onOpenSettings: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(Oyla.Card).padding(horizontal = 22.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("ойла", color = Oyla.TealDeep, fontSize = 30.sp, fontWeight = FontWeight.Black)
        Column(Modifier.weight(1f)) {
            Text("Занятия", color = Oyla.Ink, fontSize = 20.sp, fontWeight = FontWeight.Black)
            Text(centerName, color = Oyla.Muted, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        HubPicker(
            icon = null, avatar = state.specialist?.firstName?.take(1),
            title = state.specialist?.let { "${it.firstName} ${it.lastName.orEmpty()}".trim() } ?: "Кто ведёт?",
            caption = state.specialist?.specialization ?: "ведёт занятие",
            options = state.specialists.map { it.id to "${it.firstName} ${it.lastName.orEmpty()}".trim() },
            onSelect = viewModel::selectSpecialist
        )
        HubPicker(
            icon = Icons.Outlined.Tablet, avatar = null,
            title = state.childDevice?.name ?: if (state.devicesLoaded) "Нет планшета" else "Ищем планшет…",
            caption = if (state.childDevice != null) "● детский планшет на связи" else "включите детский планшет",
            captionColor = if (state.childDevice != null) Oyla.TealDeep else Oyla.Coral,
            options = state.childDevices.map { it.id to it.name },
            onSelect = viewModel::selectChildDevice
        )
        Box(Modifier.size(48.dp).clip(CircleShape).background(Oyla.Page).clickable(onClick = onOpenSettings), contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.Settings, "Настройки", tint = Oyla.Ink)
        }
    }
}

@Composable
private fun HubPicker(icon: ImageVector?, avatar: String?, title: String, caption: String, captionColor: Color = Oyla.Muted, options: List<Pair<String, String>>, onSelect: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier.clip(RoundedCornerShape(50)).background(Oyla.Page).clickable(enabled = options.size > 1) { open = true }
                .padding(start = 6.dp, end = 14.dp, top = 6.dp, bottom = 6.dp).widthIn(max = 270.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(Modifier.size(38.dp).clip(CircleShape).background(if (icon != null) Oyla.Card else Oyla.Amber), contentAlignment = Alignment.Center) {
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

// ——— Children ———

@Composable
private fun ChildrenColumn(state: ManagedLessonLaunchState, viewModel: ManagedLessonLaunchViewModel, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Дети · ${state.children.size}", color = Oyla.Ink, fontSize = 18.sp, fontWeight = FontWeight.Black)
        if (state.children.size > 6) Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(50)).background(Oyla.Card).padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Outlined.Search, null, tint = Oyla.Muted)
            androidx.compose.foundation.text.BasicTextField(
                value = state.childQuery, onValueChange = viewModel::setChildQuery, singleLine = true,
                textStyle = androidx.compose.ui.text.TextStyle(color = Oyla.Ink, fontSize = 16.sp, fontWeight = FontWeight.Bold),
                modifier = Modifier.weight(1f).padding(horizontal = 8.dp, vertical = 12.dp),
                decorationBox = { inner -> if (state.childQuery.isEmpty()) Text("Найти ребёнка", color = Oyla.Muted, fontSize = 16.sp); inner() }
            )
        }
        if (state.catalogLoading && state.children.isEmpty()) CircularProgressIndicator(color = Oyla.Teal)
        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.weight(1f)) {
            items(state.visibleChildren, key = { it.id }) { child ->
                ChildCard(child, child.id == state.childId, state) { viewModel.selectChild(child.id) }
            }
        }
    }
}

@Composable
private fun ChildCard(child: DeviceCatalogChild, selected: Boolean, state: ManagedLessonLaunchState, onClick: () -> Unit) {
    val flower = state.flowers[child.id]
    val last = state.lastLessons[child.id]
    val border by animateColorAsState(if (selected) Oyla.Teal else Color.Transparent, label = "childBorder")
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Oyla.Card).border(3.dp, border, RoundedCornerShape(22.dp))
            .clickable(onClick = onClick).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (flower != null && flower.values.isNotEmpty()) {
            SkillFlower(flowerValues(flower.domainCodes, flower.values), Modifier.size(62.dp), maxSize = 62.dp, showNumbers = false, center = child.firstName.take(1), delayMs = 0)
        } else {
            Box(Modifier.size(62.dp).clip(CircleShape).background(Oyla.Amber), contentAlignment = Alignment.Center) {
                Text(child.firstName.take(1), color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Black)
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("${child.firstName} ${child.lastName.orEmpty()}".trim(), color = Oyla.Ink, fontSize = 17.sp, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                last?.let { "Прошлое: ${it.lessonName ?: "занятие"} · ${hubShortDate(it.startedAt)}" } ?: "Ещё не занимались",
                color = Oyla.Muted, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            if (flower != null && flower.goals > 0) Chip("целей: ${flower.goals}", Oyla.CoralSoft, Oyla.Coral, fontSize = 11.sp)
        }
    }
}

/** Server values in domain-code order → petal order 1…14. */
internal fun flowerValues(codes: List<String>, values: List<Float>): List<Float> {
    val out = MutableList(14) { 0f }
    codes.forEachIndexed { i, code -> val n = Oyla.domainNumber(code); if (n in 1..14) out[n - 1] = values.getOrElse(i) { 0f } }
    return out
}

// ——— Child header and pane switch ———

@Composable
private fun ChildHeader(child: DeviceCatalogChild, state: ManagedLessonLaunchState, viewModel: ManagedLessonLaunchViewModel) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Column(Modifier.weight(1f)) {
            Text("${child.firstName} ${child.lastName.orEmpty()}".trim(), color = Oyla.Ink, fontSize = 28.sp, fontWeight = FontWeight.Black, maxLines = 1)
            val profile = state.profile
            Text(
                when {
                    state.profileLoading && profile == null -> "Загружаем навыки…"
                    profile?.lastAssessment != null -> "Оценка от ${hubShortDate(profile.lastAssessment.assessedOn)}" +
                        (if (profile.lastAssessment.source == "CRM") " · из CRM" else "") + " · целей ${profile.categories.sumOf { c -> c.skills.count { it.isGoal } }}"
                    profile != null -> "Навыки ещё не оценены"
                    else -> "Карта навыков недоступна"
                },
                color = Oyla.Muted, fontSize = 14.sp, fontWeight = FontWeight.Bold
            )
        }
        PaneTabs(state.pane, viewModel::setPane, templates = state.templates.size, queue = state.queueTotal)
    }
}

@Composable
private fun PaneTabs(selected: HubPane, onSelect: (HubPane) -> Unit, templates: Int, queue: Int) {
    Row(Modifier.clip(RoundedCornerShape(50)).background(Oyla.Card).padding(5.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        listOf(HubPane.SKILLS to "Навыки", HubPane.BUILD to (if (queue > 0) "Занятие · $queue" else "Собрать занятие"), HubPane.PACKS to "Наборы · $templates").forEach { (pane, label) ->
            val on = pane == selected
            val bg by animateColorAsState(if (on) Oyla.Ink else Oyla.Card, label = "tab")
            Text(label, color = if (on) Color.White else Oyla.Ink, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold,
                modifier = Modifier.clip(RoundedCornerShape(50)).background(bg).clickable { onSelect(pane) }.padding(horizontal = 18.dp, vertical = 10.dp))
        }
    }
}

// ——— Skills pane ———

@Composable
private fun SkillsPane(state: ManagedLessonLaunchState, viewModel: ManagedLessonLaunchViewModel) {
    val profile = state.profile
    if (profile == null) {
        EmptyCard(if (state.profileLoading) "Загружаем карту навыков…" else "Карта навыков появится, когда сервер её отдаст", Modifier.fillMaxSize())
        return
    }
    val categories = profile.categories.sortedBy { Oyla.domainNumber(it.code) }
    val values = MutableList(14) { 0f }.also { list -> categories.forEach { c -> val n = Oyla.domainNumber(c.code); if (n in 1..14) list[n - 1] = share(c) } }
    val total = categories.sumOf { c -> c.skills.sumOf { it.score ?: 0 } }.toFloat() / categories.sumOf { c -> c.skills.sumOf { it.maxScore } }.coerceAtLeast(1)
    val open = categories.firstOrNull { it.code == state.openDomain }
    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Column(
            Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(28.dp)).background(Oyla.Card).padding(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("Цветок навыков", color = Oyla.Ink, fontSize = 17.sp, fontWeight = FontWeight.Black, modifier = Modifier.fillMaxWidth())
            SkillFlower(
                values, Modifier.weight(1f).fillMaxWidth(), maxSize = 420.dp, selected = open?.let { Oyla.domainNumber(it.code) - 1 } ?: -1,
                onPick = { index -> viewModel.openDomain(categories.firstOrNull { Oyla.domainNumber(it.code) == index + 1 }?.code) },
                center = "${(total * 100).toInt()}%", caption = "баллов из ${categories.sumOf { it.total }}"
            )
        }
        Box(Modifier.weight(1.15f).fillMaxHeight().clip(RoundedCornerShape(28.dp)).background(Oyla.Card)) {
            if (open == null) DomainList(categories, viewModel::openDomain)
            else DomainDetail(open, state.tabletOnly, viewModel)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FlowRow4() {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf("1" to "Тело", "4" to "Речь", "6" to "Мышление", "10" to "Общение").forEach { (code, label) ->
            Chip(label, Oyla.domainSoft(code), Oyla.domainDeep(code))
        }
    }
}

private fun share(c: ChildSkillCategory): Float {
    val max = c.skills.sumOf { it.maxScore }
    return if (max == 0) 0f else c.skills.sumOf { it.score ?: 0 }.toFloat() / max
}

@Composable
private fun DomainList(categories: List<ChildSkillCategory>, onOpen: (String) -> Unit) {
    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { Text("Разделы ABLLS", color = Oyla.Ink, fontSize = 19.sp, fontWeight = FontWeight.Black, modifier = Modifier.padding(bottom = 4.dp)) }
        items(categories, key = { it.code }) { c ->
            val value = share(c)
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Oyla.Soft).clickable { onOpen(c.code) }.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(Modifier.size(34.dp).clip(CircleShape).background(Oyla.domainColor(c.code)), contentAlignment = Alignment.Center) {
                    Text("${Oyla.domainNumber(c.code)}", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Black)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(c.name.ifBlank { Oyla.domainShort(c.code) }, color = Oyla.Ink, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold,
                            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        Text("${(value * 100).toInt()}%", color = Oyla.Ink, fontSize = 14.sp, fontWeight = FontWeight.Black)
                    }
                    Bar(value, Oyla.domainColor(c.code))
                    Text("освоено ${c.acquired} из ${c.total}", color = Oyla.Muted, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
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
private fun DomainDetail(category: ChildSkillCategory, tabletOnly: Boolean, viewModel: ManagedLessonLaunchViewModel) {
    val skills = category.skills.filter { !tabletOnly || it.tablet != "NONE" }
    val groups = skills.groupBy { it.subdomain.ifBlank { category.name } }
    var expanded by rememberSaveable(category.code) { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.size(40.dp).clip(CircleShape).background(Oyla.Page).clickable { viewModel.openDomain(null) }, contentAlignment = Alignment.Center) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Все разделы", tint = Oyla.Ink)
            }
            Box(Modifier.size(34.dp).clip(CircleShape).background(Oyla.domainColor(category.code)), contentAlignment = Alignment.Center) {
                Text("${Oyla.domainNumber(category.code)}", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Black)
            }
            Column(Modifier.weight(1f)) {
                Text(category.name.ifBlank { Oyla.domainShort(category.code) }, color = Oyla.Ink, fontSize = 18.sp, fontWeight = FontWeight.Black,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("освоено ${category.acquired} из ${category.total} · с помощью ${category.prompted}", color = Oyla.Muted, fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Только для планшета", color = Oyla.Ink, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1,
                overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Switch(checked = tabletOnly, onCheckedChange = viewModel::setTabletOnly,
                colors = SwitchDefaults.colors(checkedTrackColor = Oyla.Teal, checkedThumbColor = Color.White))
        }
        PressableButton("Собрать занятие по разделу", { viewModel.buildForDomain(category.code) }, Modifier.fillMaxWidth(), height = 46.dp, fontSize = 16.sp, depth = 4.dp)
        ScoreLegend()
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.weight(1f)) {
            groups.forEach { (name, list) ->
                item(key = "g:$name") {
                    val isOpen = expanded == name
                    Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Oyla.Soft)
                            .clickable { expanded = if (isOpen) null else name }.padding(12.dp).animateContentSize(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(name, color = Oyla.Ink, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f), maxLines = 2)
                            Text("${list.count { it.score != null && it.score >= it.maxScore }}/${list.size}", color = Oyla.Muted, fontSize = 13.sp, fontWeight = FontWeight.Black)
                            Icon(if (isOpen) Icons.Outlined.KeyboardArrowUp else Icons.Outlined.KeyboardArrowDown, null, tint = Oyla.Muted)
                        }
                        Beads(list)
                        if (isOpen) list.forEach { SkillLine(it) }
                    }
                }
            }
            if (groups.isEmpty()) item { Text("В этом разделе нет навыков для планшета", color = Oyla.Muted, fontSize = 14.sp) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Beads(skills: List<ChildSkill>) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        skills.forEach { skill ->
            Box(Modifier.size(14.dp).clip(CircleShape).background(Oyla.scoreColor(skill.score))
                .let { if (skill.isGoal) it.border(2.dp, Oyla.Coral, CircleShape) else it })
        }
    }
}

@Composable
private fun SkillLine(skill: ChildSkill) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
        Text(skill.code, color = Oyla.Muted, fontSize = 12.sp, fontWeight = FontWeight.Black, modifier = Modifier.width(44.dp))
        Text(skill.title, color = Oyla.Ink, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (skill.isGoal) Icon(Icons.Outlined.Star, "Цель", tint = Oyla.Coral, modifier = Modifier.size(18.dp))
        if (skill.tablet != "NONE") Icon(Icons.Outlined.Tablet, "Можно на планшете", tint = Oyla.TealDeep, modifier = Modifier.size(18.dp))
        ScorePill(skill.score)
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

@Composable
private fun ScoreLegend() {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Оценка:", color = Oyla.Muted, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        (0..4).forEach { ScorePill(it, size = 22.dp) }
        Text("0 → 4 освоен", color = Oyla.Muted, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

// ——— Build pane ———

/** Ready-made «days»: domains by number. */
private val Presets = listOf(
    "День логики" to setOf(13, 14),
    "Речь" to setOf(4, 5, 8, 9),
    "Моторика" to setOf(1, 2, 3),
    "Общение и игра" to setOf(10, 11, 12),
    "Внимание и мир" to setOf(6, 7)
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BuildPane(state: ManagedLessonLaunchState, viewModel: ManagedLessonLaunchViewModel) {
    val codes = (state.profile ?: state.profiles.values.firstOrNull())?.categories?.map { it.code }?.sortedBy { Oyla.domainNumber(it) }.orEmpty()
    val byNumber = codes.associateBy { Oyla.domainNumber(it) }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.horizontalScroll(androidx.compose.foundation.rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Presets.forEach { (label, numbers) ->
                val set = numbers.mapNotNull(byNumber::get).toSet()
                val on = set.isNotEmpty() && state.buildDomains == set
                PresetChip(label, on, enabled = set.isNotEmpty()) { viewModel.applyPreset(if (on) emptySet() else set) }
            }
            if (state.goalPlan != null && state.goalItems.isNotEmpty()) PresetChip("★ Под цели", false, enabled = true, accent = Oyla.Coral, onClick = viewModel::buildForGoals)
        }
        if (codes.isNotEmpty()) Row(Modifier.horizontalScroll(androidx.compose.foundation.rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            codes.forEach { code ->
                val on = code in state.buildDomains
                val covered = code in state.queueDomains
                val bg by animateColorAsState(if (on) Oyla.domainColor(code) else Oyla.Card, label = "dom")
                Row(
                    Modifier.clip(RoundedCornerShape(50)).background(bg).border(2.dp, if (covered) Oyla.domainDeep(code) else Color.Transparent, RoundedCornerShape(50))
                        .clickable { viewModel.toggleBuildDomain(code) }.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text("${Oyla.domainNumber(code)}", color = if (on) Color.White else Oyla.domainDeep(code), fontSize = 13.sp, fontWeight = FontWeight.Black)
                    Text(Oyla.domainShort(code), color = if (on) Color.White else Oyla.Ink, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
                }
            }
        }
        Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            val games = state.visibleGames
            Column(Modifier.weight(1.15f).fillMaxHeight().clip(RoundedCornerShape(26.dp)).background(Oyla.Card).padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    if (state.buildDomains.isEmpty()) "Все игры · ${games.size}" else "Игры для выбранных разделов · ${games.size}",
                    color = Oyla.Ink, fontSize = 16.sp, fontWeight = FontWeight.Black
                )
                if (games.isEmpty()) Text("Для этих разделов пока нет игр. Выберите другие разделы.", color = Oyla.Muted, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                LazyVerticalGrid(GridCells.Adaptive(136.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(games, key = { it.id }) { game ->
                        GameCard(game, state.queue.filter { it.game.id == game.id }.sumOf { it.count }, state.skillDomains) { viewModel.addGame(game) }
                    }
                }
            }
            QueueCard(state, viewModel, Modifier.weight(1f).fillMaxHeight())
        }
    }
}

@Composable
private fun PresetChip(label: String, on: Boolean, enabled: Boolean, accent: Color = Oyla.Ink, onClick: () -> Unit) {
    val bg by animateColorAsState(if (on) accent else Oyla.Card, label = "preset")
    Text(label, color = when { !enabled -> Oyla.Line; on -> Color.White; else -> accent }, fontSize = 15.sp, fontWeight = FontWeight.Black, maxLines = 1, softWrap = false,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(bg).clickable(enabled = enabled, onClick = onClick).padding(horizontal = 16.dp, vertical = 9.dp))
}

@Composable
private fun GameCard(game: DeviceGame, inQueue: Int, domains: Map<String, String>, onAdd: () -> Unit) {
    val gameDomains = game.skillIds.mapNotNull(domains::get).distinct().sortedBy { Oyla.domainNumber(it) }
    Column(
        Modifier.fillMaxWidth().height(88.dp).clip(RoundedCornerShape(18.dp)).background(Oyla.Soft)
            .border(2.dp, if (inQueue > 0) Oyla.Teal else Color.Transparent, RoundedCornerShape(18.dp)).clickable(onClick = onAdd).padding(10.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GameBadge(game.activityType, size = 34.dp, iconSize = 18.dp)
            Column(Modifier.weight(1f)) {
                Text(if (game.generated) gameLabel(game.activityType) else game.title, color = Oyla.Ink, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold,
                    maxLines = if (game.generated) 1 else 2, overflow = TextOverflow.Ellipsis)
                // Several generated games share one label: the real title (and level) tells them apart.
                if (game.generated) Text(listOfNotNull(game.title.takeIf { it != gameLabel(game.activityType) }, game.level?.let { "ур. $it" }).joinToString(" · "),
                    color = Oyla.Muted, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            gameDomains.take(5).forEach { code ->
                Box(Modifier.size(20.dp).clip(CircleShape).background(Oyla.domainColor(code)), contentAlignment = Alignment.Center) {
                    Text("${Oyla.domainNumber(code)}", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Black)
                }
            }
            Spacer(Modifier.weight(1f))
            if (inQueue > 0) Text("в занятии ×$inQueue", color = Oyla.TealDeep, fontSize = 12.sp, fontWeight = FontWeight.Black, maxLines = 1)
            else Text("+ добавить", color = Oyla.TealDeep, fontSize = 12.sp, fontWeight = FontWeight.Black)
        }
    }
}

@Composable
private fun QueueCard(state: ManagedLessonLaunchState, viewModel: ManagedLessonLaunchViewModel, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(26.dp)).background(Oyla.Card).padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Занятие · ${state.queueTotal} ${hubTasksWord(state.queueTotal)}", color = Oyla.Ink, fontSize = 16.sp, fontWeight = FontWeight.Black)
                (state.editingTemplate?.let { "меняем набор «${it.name}»" } ?: state.queueBase?.let { "на основе «$it»" } ?: state.queueName?.let { "подобрано под цели" })
                    ?.let { Text(it, color = Oyla.TealDeep, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
            }
            if (state.queue.isNotEmpty()) Text("Очистить", color = Oyla.Muted, fontSize = 13.sp, fontWeight = FontWeight.Black,
                modifier = Modifier.clip(RoundedCornerShape(50)).clickable(onClick = viewModel::clearQueue).padding(8.dp))
        }
        Coverage(state)
        if (state.queue.isEmpty()) Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            Text("Тапните игру слева — она встанет сюда.\nКаждый повтор — новый вариант.", color = Oyla.Muted, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        } else LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            itemsIndexed(state.queue) { index, item -> QueueLine(index, item, state.queue.size, viewModel) }
        }
    }
}

/** Which of the 14 domains the queued games train. */
@Composable
private fun Coverage(state: ManagedLessonLaunchState) {
    val covered = state.queueDomains
    Row(horizontalArrangement = Arrangement.spacedBy(3.dp), modifier = Modifier.fillMaxWidth()) {
        (1..14).forEach { n ->
            val code = state.skillDomains.values.firstOrNull { Oyla.domainNumber(it) == n }
            val on = code != null && code in covered
            Box(Modifier.weight(1f).height(8.dp).clip(RoundedCornerShape(50)).background(if (on) Oyla.domainColor("$n") else Oyla.Line))
        }
    }
}

@Composable
private fun QueueLine(index: Int, item: BuiltItem, size: Int, viewModel: ManagedLessonLaunchViewModel) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Oyla.Soft).padding(horizontal = 8.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("${index + 1}", color = Oyla.Muted, fontSize = 13.sp, fontWeight = FontWeight.Black)
            GameBadge(item.game.activityType, size = 28.dp, iconSize = 15.dp)
            Text(if (item.game.generated) gameLabel(item.game.activityType) else item.game.title, color = Oyla.Ink, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Icon(Icons.Outlined.KeyboardArrowUp, "Выше", tint = if (index > 0) Oyla.Ink else Oyla.Line,
                modifier = Modifier.size(26.dp).clickable(enabled = index > 0) { viewModel.moveItem(index, -1) })
            Icon(Icons.Outlined.KeyboardArrowDown, "Ниже", tint = if (index < size - 1) Oyla.Ink else Oyla.Line,
                modifier = Modifier.size(26.dp).clickable(enabled = index < size - 1) { viewModel.moveItem(index, 1) })
            Icon(Icons.Outlined.Close, "Убрать", tint = Oyla.Muted, modifier = Modifier.size(24.dp).clickable { viewModel.removeItem(index) })
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            if (item.game.generated) (1..3).forEach { level ->
                val on = (item.level ?: 1) == level
                Text("ур.$level", color = if (on) Color.White else Oyla.Muted, fontSize = 11.sp, fontWeight = FontWeight.Black, maxLines = 1, softWrap = false,
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(if (on) Oyla.TealDeep else Oyla.Card)
                        .clickable { viewModel.setLevel(index, level) }.padding(horizontal = 7.dp, vertical = 3.dp))
            }
            Spacer(Modifier.weight(1f))
            RoundIcon("−") { viewModel.changeCount(index, -1) }
            Text("×${item.count}", color = Oyla.Ink, fontSize = 14.sp, fontWeight = FontWeight.Black)
            RoundIcon("+") { viewModel.changeCount(index, 1) }
        }
    }
}

@Composable
private fun RoundIcon(text: String, onClick: () -> Unit) {
    Box(Modifier.size(28.dp).clip(CircleShape).background(Oyla.Card).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Text(text, color = Oyla.Ink, fontSize = 17.sp, fontWeight = FontWeight.Black)
    }
}

// ——— Packs pane ———

@Composable
private fun PacksPane(state: ManagedLessonLaunchState, viewModel: ManagedLessonLaunchViewModel) {
    var previewId by rememberSaveable { mutableStateOf(state.lessonTemplateId) }
    var confirmDelete by remember { mutableStateOf<DeviceLessonTemplate?>(null) }
    val packs = state.visibleTemplates
    val preview = state.templates.firstOrNull { it.id == previewId } ?: packs.firstOrNull()
    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Column(Modifier.weight(1.3f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(PackFilter.ALL to "Все", PackFilter.MINE to "Мои", PackFilter.CENTER to "Центра", PackFilter.OYLA to "Ойлы").forEach { (filter, label) ->
                    PresetChip(label, state.packFilter == filter, enabled = true) { viewModel.setPackFilter(filter) }
                }
            }
            if (packs.isEmpty()) EmptyCard(if (state.packFilter == PackFilter.MINE) "Своих наборов пока нет: соберите занятие и сохраните его" else "Наборов нет", Modifier.weight(1f))
            LazyVerticalGrid(GridCells.Adaptive(230.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.weight(1f)) {
                items(packs, key = { it.id }) { pack ->
                    PackCard(pack, selected = pack.id == preview?.id, taken = pack.id == state.lessonTemplateId && state.tab == LessonTab.READY, mine = state.isMine(pack)) { previewId = pack.id }
                }
            }
        }
        Column(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(26.dp)).background(Oyla.Card).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (preview == null) { Text("Выберите набор", color = Oyla.Muted, fontSize = 15.sp); return@Column }
            val mine = state.isMine(preview)
            Text(preview.name, color = Oyla.Ink, fontSize = 20.sp, fontWeight = FontWeight.Black, maxLines = 2)
            Text("${preview.exerciseCount} ${hubTasksWord(preview.exerciseCount)} · ${ownerLabel(preview, mine)}", color = Oyla.Muted, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                itemsIndexed(preview.exercises) { index, exercise ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("${index + 1}", color = Oyla.Muted, fontSize = 13.sp, fontWeight = FontWeight.Black, modifier = Modifier.width(20.dp))
                        GameBadge(exercise.activityType, size = 28.dp, iconSize = 15.dp)
                        Text(exercise.title, color = Oyla.Ink, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        exercise.level?.let { Chip("ур.$it", Oyla.TealSoft, Oyla.TealDeep, fontSize = 11.sp) }
                    }
                }
            }
            PressableButton("Взять в занятие", { viewModel.takePack(preview.id) }, Modifier.fillMaxWidth(), height = 52.dp, fontSize = 17.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (mine) SoftButton("Изменить", { viewModel.openPackInBuilder(preview.id, edit = true) }, Modifier.weight(1f), height = 46.dp)
                SoftButton("Копия", { viewModel.openPackInBuilder(preview.id, edit = false) }, Modifier.weight(1f), height = 46.dp,
                    enabled = state.builderAvailable && preview.exercises.all { it.exerciseId != null })
                if (mine) SoftButton("Удалить", { confirmDelete = preview }, Modifier.weight(1f), height = 46.dp, color = Oyla.Coral)
            }
            if (!mine) Text("Набор центра или Ойлы можно только скопировать и изменить копию.", color = Oyla.Muted, fontSize = 12.sp, fontWeight = FontWeight.Bold)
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
private fun PackCard(pack: DeviceLessonTemplate, selected: Boolean, taken: Boolean, mine: Boolean, onClick: () -> Unit) {
    val types = pack.exercises.map { it.activityType }.distinct()
    Column(
        Modifier.fillMaxWidth().height(118.dp).clip(RoundedCornerShape(22.dp)).background(Oyla.Card)
            .border(3.dp, if (selected) Oyla.Teal else Color.Transparent, RoundedCornerShape(22.dp)).clickable(onClick = onClick).padding(12.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text(pack.name, color = Oyla.Ink, fontSize = 16.sp, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${pack.exerciseCount} ${hubTasksWord(pack.exerciseCount)} · ${ownerLabel(pack, mine)}", color = Oyla.Muted, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
            if (taken) Chip("в занятии", Oyla.Teal, Color.White, fontSize = 11.sp)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            types.take(6).forEach { GameBadge(it, size = 26.dp, iconSize = 14.dp) }
            if (types.size > 6) Chip("+${types.size - 6}", Oyla.Page, Oyla.Muted, fontSize = 11.sp)
        }
    }
}

// ——— Start bar ———

@Composable
private fun StartBar(state: ManagedLessonLaunchState, viewModel: ManagedLessonLaunchViewModel) {
    var saveDialog by remember { mutableStateOf(false) }
    val building = state.tab == LessonTab.BUILD && state.queue.isNotEmpty()
    val missing = when {
        state.specialistId == null -> "Выберите, кто ведёт занятие"
        state.childId == null -> "Выберите ребёнка"
        !building && state.lessonTemplateId == null -> "Соберите занятие или возьмите набор"
        state.childDeviceId == null -> "Включите детский планшет — он появится сам"
        else -> null
    }
    Row(
        Modifier.fillMaxWidth().background(Oyla.Card).padding(horizontal = 22.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Column(Modifier.weight(1f)) {
            val name = if (building) (state.editingTemplate?.name ?: state.builtLessonName) else state.template?.name
            Text(listOfNotNull(state.child?.firstName, name).joinToString(" · ").ifBlank { "Занятие ещё не выбрано" },
                color = Oyla.Ink, fontSize = 19.sp, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                state.savedMessage ?: missing ?: if (building) "${state.queueTotal} ${hubTasksWord(state.queueTotal)} · разделов ${state.queueDomains.size} из 14"
                else state.template?.let { "${it.exerciseCount} ${hubTasksWord(it.exerciseCount)} · набор" }.orEmpty(),
                color = if (missing == null || state.savedMessage != null) Oyla.TealDeep else Oyla.Muted, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
        if (building) SoftButton(if (state.editingTemplateId != null) "Сохранить набор" else "Сохранить как набор", { saveDialog = true }, enabled = !state.isLoading)
        PressableButton(
            if (building) "Начать · ${state.queueTotal}" else "Начать занятие", viewModel::createLesson,
            Modifier.widthIn(min = 260.dp), enabled = missing == null && !state.isLoading, height = 58.dp
        )
    }
    if (saveDialog) {
        var name by remember { mutableStateOf(state.editingTemplate?.name ?: state.queueName ?: state.child?.let { "Для ${it.firstName}" } ?: "Мой набор") }
        AlertDialog(
            onDismissRequest = { saveDialog = false },
            title = { Text(if (state.editingTemplateId != null) "Сохранить набор" else "Новый набор") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Набор появится в «Моих» на всех планшетах центра. Менять его сможете только вы.", color = Oyla.Muted)
                    OutlinedTextField(value = name, onValueChange = { name = it.take(160) }, singleLine = true, label = { Text("Название") })
                }
            },
            confirmButton = { TextButton(onClick = { saveDialog = false; viewModel.saveQueueAsTemplate(name) }, enabled = name.isNotBlank()) { Text("Сохранить") } },
            dismissButton = { TextButton(onClick = { saveDialog = false }) { Text("Отмена") } }
        )
    }
}

@Composable
private fun EmptyCard(text: String, modifier: Modifier) {
    Box(modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(Oyla.Card), contentAlignment = Alignment.Center) {
        Text(text, color = Oyla.Muted, fontSize = 17.sp, fontWeight = FontWeight.Bold)
    }
}

internal fun hubShortDate(iso: String): String = runCatching {
    val date = java.time.LocalDate.parse(iso.take(10))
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
