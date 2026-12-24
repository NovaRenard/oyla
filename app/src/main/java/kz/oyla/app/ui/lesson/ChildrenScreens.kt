package kz.oyla.app.ui.lesson

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kz.oyla.app.R
import kz.oyla.app.data.remote.dto.DeviceCatalogChild
import kz.oyla.app.ui.theme.Oyla

/** With more children than fit on one page the search button appears. */
internal const val ChildrenPerPage = 8

/** «Кто сегодня играет?»: one question, big cards; a tap leads to the games. */
@Composable
internal fun WhoPlaysScreen(state: ManagedLessonLaunchState, viewModel: ManagedLessonLaunchViewModel) =
    ChildrenPages("Кто сегодня играет?", state, state.recentChildren.named(state.childQuery), viewModel, filters = false) { viewModel.pickForLesson(it.id) }

/** «Дети»: the same cards; a tap opens the child's page with the skill flower. */
@Composable
internal fun ChildrenScreen(state: ManagedLessonLaunchState, viewModel: ManagedLessonLaunchViewModel) =
    ChildrenPages("Дети", state, state.visibleChildren, viewModel, filters = true) { viewModel.selectChild(it.id) }

@Composable
private fun ChildrenPages(
    title: String, state: ManagedLessonLaunchState, shown: List<DeviceCatalogChild>, viewModel: ManagedLessonLaunchViewModel,
    filters: Boolean, onPick: (DeviceCatalogChild) -> Unit
) {
    var searching by rememberSaveable { mutableStateOf(state.childQuery.isNotEmpty()) }
    Box(Modifier.fillMaxSize()) {
        Image(painterResource(R.drawable.meadow_soft), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(top = 18.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 28.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                PaperButton(Icons.AutoMirrored.Rounded.ArrowBack, "Назад") { viewModel.setPane(HubPane.START) }
                if (searching) NameField(state.childQuery, viewModel::setChildQuery, Modifier.weight(1f)) { viewModel.setChildQuery(""); searching = false }
                else {
                    Text(title, color = Oyla.Ink, fontSize = 32.sp, lineHeight = 36.sp, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).padding(start = 6.dp))
                    if (filters && state.children.isNotEmpty()) FilterButton(state, viewModel)
                    if (state.children.size > ChildrenPerPage) PaperButton(Icons.Rounded.Search, "Найти", label = "Найти") { searching = true }
                }
            }
            when {
                state.catalogLoading && state.children.isEmpty() -> Middle { CircularProgressIndicator(color = Oyla.TealDeep) }
                state.children.isEmpty() -> Middle { Words(state.errorMessage ?: "Детей пока нет. Добавьте их в кабинете центра.") }
                shown.isEmpty() -> Middle { Words(if (state.childQuery.isNotBlank()) "Никого не нашли по «${state.childQuery.trim()}»" else "Здесь пока никого нет") }
                // A few children stand in the middle, large.
                shown.size <= 4 && !searching -> Row(Modifier.fillMaxSize().padding(horizontal = 28.dp).padding(bottom = 40.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(22.dp, Alignment.CenterHorizontally)) {
                    shown.forEachIndexed { index, child ->
                        Box(Modifier.weight(1f, fill = false).widthIn(max = 250.dp)) { Arriving(index) { ChildCard(child, state, 300.dp) { onPick(child) } } }
                    }
                }
                else -> Pages(shown, state, onPick)
            }
        }
    }
}

/** Pages turned sideways. The open keyboard leaves room for one row, so the page size follows the height. */
@Composable
private fun Pages(shown: List<DeviceCatalogChild>, state: ManagedLessonLaunchState, onPick: (DeviceCatalogChild) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val gap = 18.dp
        val dots = 34.dp
        val columns = ((maxWidth - 56.dp + gap) / (190.dp + gap)).toInt().coerceIn(2, 6)
        val rows = if (maxHeight < 380.dp) 1 else 2
        val card = ((maxHeight - dots - gap * rows) / rows - 9.dp).coerceIn(120.dp, 250.dp)
        val pages = shown.chunked(columns * rows)
        val pager = rememberPagerState { pages.size }
        // A new search or filter starts from its first page.
        LaunchedEffect(state.childQuery, state.childFilter) { pager.scrollToPage(0) }
        Column(Modifier.fillMaxSize()) {
            HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth(), key = { pages.getOrNull(it)?.firstOrNull()?.id ?: it }, verticalAlignment = Alignment.Top) { page ->
                Column(Modifier.fillMaxSize().padding(horizontal = 28.dp), verticalArrangement = Arrangement.spacedBy(gap)) {
                    pages.getOrNull(page).orEmpty().chunked(columns).forEachIndexed { r, line ->
                        Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                            line.forEachIndexed { i, child -> Box(Modifier.weight(1f)) { Arriving((r * columns + i).coerceAtMost(7)) { ChildCard(child, state, card) { onPick(child) } } } }
                            repeat(columns - line.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().height(dots), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
                if (pages.size > 1) repeat(pages.size) { i ->
                    val color by animateColorAsState(if (i == pager.currentPage) Meadow.CoralEdge else Meadow.Paper, label = "dot")
                    Box(Modifier.size(13.dp).clip(CircleShape).background(color).border(2.dp, Meadow.Line, CircleShape))
                }
            }
        }
    }
}

@Composable
private fun ChildCard(child: DeviceCatalogChild, state: ManagedLessonLaunchState, height: Dp, onClick: () -> Unit) {
    val friend = ChildFriend.of(child)
    val small = height < 180.dp
    val last = state.lastLessons[child.id]?.startedAt
    val goals = state.flowers[child.id]?.goals ?: 0
    Puffy(onClick, Modifier.fillMaxWidth(), height, friend.face, friend.edge, 32.dp, 9.dp) {
        Column(Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically)) {
            FriendAvatar(child, height * if (small) 0.5f else 0.55f)
            Text("${child.firstName} ${child.lastName?.take(1)?.let { "$it." }.orEmpty()}".trim(), color = Oyla.Ink, fontSize = if (small) 19.sp else 22.sp, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis)
            // Over the open keyboard the card is low: the name matters more than the date.
            if (!small) Text(listOfNotNull(goals.takeIf { it > 0 }?.let { "$it ${goalsWord(it)}" }, last?.let { "играли ${hubShortDate(it)}" } ?: "первая игра").joinToString(", "),
                color = Oyla.Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun NameField(value: String, onChange: (String) -> Unit, modifier: Modifier, onClose: () -> Unit) {
    val focus = remember { FocusRequester() }
    val manager = LocalFocusManager.current
    LaunchedEffect(Unit) { focus.requestFocus() }
    Row(
        modifier.height(56.dp).clip(CircleShape).background(Meadow.Paper).border(3.dp, Meadow.PaperEdge, CircleShape).padding(start = 20.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(Icons.Rounded.Search, null, tint = Meadow.Line, modifier = Modifier.size(28.dp))
        BasicTextField(
            value, onChange, Modifier.weight(1f).focusRequester(focus), singleLine = true,
            textStyle = TextStyle(color = Oyla.Ink, fontSize = 21.sp, fontWeight = FontWeight.Bold),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { manager.clearFocus() }),
            decorationBox = { inner -> Box(contentAlignment = Alignment.CenterStart) { if (value.isEmpty()) Text("Имя или фамилия", color = Meadow.Line, fontSize = 21.sp, fontWeight = FontWeight.Bold); inner() } }
        )
        Box(Modifier.size(44.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onClose), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Close, "Закрыть поиск", tint = Oyla.Ink, modifier = Modifier.size(28.dp))
        }
    }
}

private fun filterLabel(filter: ChildFilter) = when (filter) {
    ChildFilter.ALL -> "Все дети"; ChildFilter.GOALS -> "С целями"; ChildFilter.IDLE -> "Давно не было"; ChildFilter.UNSCORED -> "Без оценки"
}

@Composable
private fun FilterButton(state: ManagedLessonLaunchState, viewModel: ManagedLessonLaunchViewModel) {
    var open by remember { mutableStateOf(false) }
    Box {
        PaperButton(Icons.Rounded.FilterList, "Кого показать", label = filterLabel(state.childFilter)) { open = true }
        DropdownMenu(open, { open = false }, containerColor = Meadow.Paper) {
            listOf(ChildFilter.ALL, ChildFilter.GOALS, ChildFilter.IDLE, ChildFilter.UNSCORED).forEach { filter ->
                DropdownMenuItem(
                    text = { Text("${filterLabel(filter)} · ${state.childCount(filter)}", color = Oyla.Ink, fontSize = 18.sp, fontWeight = FontWeight.Bold) },
                    trailingIcon = { if (filter == state.childFilter) Icon(Icons.Rounded.Check, null, tint = Oyla.TealDeep) },
                    onClick = { open = false; viewModel.setChildFilter(filter) }
                )
            }
        }
    }
}

/** A round paper button of the painted screens; with a label it becomes a pill. */
@Composable
internal fun PaperButton(icon: ImageVector, description: String, label: String? = null, onClick: () -> Unit) {
    Row(
        Modifier.height(56.dp).clip(CircleShape).background(Meadow.Paper).border(3.dp, Meadow.PaperEdge, CircleShape)
            .clickable(role = Role.Button, onClickLabel = description, onClick = onClick).padding(horizontal = if (label == null) 13.dp else 18.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(icon, if (label == null) description else null, tint = Oyla.Ink, modifier = Modifier.size(30.dp))
        if (label != null) Text(label, color = Oyla.Ink, fontSize = 19.sp, fontWeight = FontWeight.Black, maxLines = 1)
    }
}

@Composable
private fun Middle(content: @Composable () -> Unit) = Box(Modifier.fillMaxSize().padding(28.dp), contentAlignment = Alignment.Center) { content() }

@Composable
private fun Words(text: String) = Text(text, color = Oyla.Ink, fontSize = 21.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
    modifier = Modifier.clip(RoundedCornerShape(24.dp)).background(Meadow.Paper).padding(horizontal = 24.dp, vertical = 16.dp))
