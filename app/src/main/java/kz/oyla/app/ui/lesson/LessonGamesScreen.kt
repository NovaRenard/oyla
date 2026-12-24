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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kz.oyla.app.data.remote.dto.DeviceGame
import kz.oyla.app.data.remote.dto.DeviceLessonTemplate
import kz.oyla.app.ui.theme.Oyla

private val Muted = Color(0xFF6E4829)

// ——— «Добавить игру» / «Чем заменить» ———

@Composable
internal fun LessonGamesScreen(state: ManagedLessonLaunchState, viewModel: ManagedLessonLaunchViewModel) {
    val swapped = state.swapGame?.let(state.queue::getOrNull)
    val tabs = remember(state.games, state.profiles, state.childId) { state.tabs() }
    val tab = state.gamesTab.takeIf { it in tabs } ?: tabs.first()
    val shelves = remember(state.games, state.profiles, state.childId, tab) { state.shelves(tab) }
    PaintedPane {
        Column(Modifier.fillMaxSize()) {
            TitleRow(if (swapped != null) "Чем заменить: ${gameName(swapped.game)}" else "Добавить игру",
                if (state.queueTotal == 0) "Пока без игр" else lessonSize(state.queueTotal), state.errorMessage, viewModel::back) {
                if (swapped == null) CoralButton("Готово", height = 48.dp, fontSize = 18.sp, icon = Icons.Rounded.Check, face = SaveFace, edge = SaveEdge, onClick = viewModel::back)
            }
            Row(Modifier.weight(1f).fillMaxWidth().padding(start = 28.dp, end = 22.dp, top = 10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.width(200.dp).fillMaxHeight().verticalScroll(rememberScrollState()).padding(top = 6.dp, bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    tabs.forEach { t -> TabButton(t, t == tab) { viewModel.setGamesTab(t) } }
                }
                key(tab) {
                    LazyVerticalGrid(GridCells.Adaptive(150.dp), Modifier.weight(1f).fillMaxHeight(), rememberLazyGridState(), PaddingValues(6.dp, 6.dp, 6.dp, 24.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        shelves.forEachIndexed { i, shelf ->
                            item(key = "shelf$i", span = { GridItemSpan(maxLineSpan) }) {
                                Row { Text(shelf.title, color = shelf.group?.deep ?: Oyla.Ink, fontSize = 18.sp, lineHeight = 22.sp, fontWeight = FontWeight.Black, maxLines = 2, overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.clip(RoundedCornerShape(16.dp)).background(Meadow.Paper).padding(horizontal = 14.dp, vertical = 5.dp)) }
                            }
                            items(shelf.games, key = { "$i:${it.id}" }) { game ->
                                ShelfGame(game, inside = state.queue.any { it.game.id == game.id }, swapping = swapped != null) { viewModel.tapGame(game) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TabButton(tab: GamesTab, on: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    val bg by animateColorAsState(if (on) Chosen else Meadow.Paper, label = "tab")
    Row(Modifier.fillMaxWidth().height(60.dp).clip(shape).background(bg).border(3.dp, if (on) ChosenEdge else Meadow.PaperEdge, shape).clickable(role = Role.Tab, onClick = onClick)
        .semantics { selected = on }.padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(22.dp).clip(RoundedCornerShape(11.dp, 11.dp, 11.dp, 5.dp)).background(tab.group?.main ?: if (tab == GamesTab.GOALS) ChosenEdge else Color(0xFF8A7A62)))
        Text(when (tab) { GamesTab.GOALS -> "Под цели"; GamesTab.ALL -> "Все игры"; else -> tab.group!!.title }, color = Oyla.Ink, fontSize = 18.sp, fontWeight = FontWeight.Black, maxLines = 1)
    }
}

@Composable
private fun ShelfGame(game: DeviceGame, inside: Boolean, swapping: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    val edge by animateColorAsState(if (inside) Color(0xFF17817C) else Meadow.PaperEdge, label = "edge")
    val dot by animateColorAsState(if (inside) Color(0xFF17817C) else Color(0xFFCF4B28), label = "dot")
    Column(Modifier.fillMaxWidth().clip(shape).background(Meadow.Paper).border(if (inside) 4.dp else 2.dp, edge, shape)
        .clickable(role = Role.Button, onClickLabel = when { swapping -> "Поставить"; inside -> "Убрать из занятия"; else -> "Добавить" }, onClick = onClick)) {
        Box(Modifier.padding(if (inside) 4.dp else 2.dp)) {
            GamePicture(game.activityType, Modifier.fillMaxWidth().aspectRatio(1.7f).clip(RoundedCornerShape(topStart = 17.dp, topEnd = 17.dp)))
            Box(Modifier.align(Alignment.BottomEnd).offset((-6).dp, 14.dp).size(40.dp).clip(CircleShape).background(dot).border(3.dp, Meadow.Paper, CircleShape), contentAlignment = Alignment.Center) {
                Icon(if (inside) Icons.Rounded.Check else Icons.Rounded.Add, if (inside) "Уже в занятии" else null, tint = Color.White, modifier = Modifier.size(24.dp))
            }
        }
        Column(Modifier.fillMaxWidth().height(84.dp).padding(start = 12.dp, end = 12.dp, top = 4.dp)) {
            Text(gameName(game), color = Oyla.Ink, fontSize = 16.sp, lineHeight = 19.sp, fontWeight = FontWeight.Black, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(end = 38.dp))
            Text(gameLine(game), color = Muted, fontSize = 14.sp, lineHeight = 17.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

// ——— «Готовые наборы» ———

@Composable
internal fun ReadyPacksScreen(state: ManagedLessonLaunchState, viewModel: ManagedLessonLaunchViewModel) {
    var deleting by remember { mutableStateOf<DeviceLessonTemplate?>(null) }
    var saving by remember { mutableStateOf(false) }
    val packs = state.visibleTemplates
    PaintedPane {
        Column(Modifier.fillMaxSize()) {
            TitleRow("Готовые наборы", state.savedMessage ?: if (state.child != null) "Возьмите целиком, потом игры можно менять" else "Выберите набор, потом того, кто играет", state.errorMessage, viewModel::back) { PackFilterButton(state, viewModel) }
            LazyVerticalGrid(GridCells.Adaptive(250.dp), Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(28.dp, 16.dp, 28.dp, 24.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                if (state.queue.isNotEmpty()) item(key = "save") {
                    PackCard(state.queue.map { it.game.activityType }, "Сохранить это занятие", "${state.queueTotal} ${gamesWord(state.queueTotal)}, чтобы сыграть ещё раз", honey = true, menu = null) { if (!state.isLoading) saving = true }
                }
                items(packs, key = { it.id }) { pack ->
                    val mine = state.isMine(pack)
                    PackCard(pack.exercises.map { it.activityType }, pack.name,
                        "${pack.exerciseCount} ${gamesWord(pack.exerciseCount)}, ${when { mine -> "мой набор"; pack.ownership == "SYSTEM" -> "набор Ойлы"; else -> "набор центра" }}", honey = false,
                        menu = if (!mine) null else ({ close ->
                            if (state.child != null) DropdownMenuItem(text = { MenuText("Изменить набор") }, onClick = { close(); viewModel.editPack(pack.id) })
                            DropdownMenuItem(text = { MenuText("Удалить", Meadow.CoralEdge) }, onClick = { close(); deleting = pack })
                        })) { viewModel.takePack(pack.id) }
                }
                if (packs.isEmpty()) item(key = "none", span = { GridItemSpan(maxLineSpan) }) {
                    Text(if (state.packFilter == PackFilter.MINE) "Своих наборов пока нет. Соберите занятие и сохраните его здесь." else "Наборов пока нет",
                        color = Oyla.Ink, fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clip(RoundedCornerShape(20.dp)).background(Meadow.Paper).padding(20.dp))
                }
            }
        }
    }
    if (saving) SavePackDialog(state, viewModel) { saving = false }
    deleting?.let { pack ->
        AlertDialog(
            onDismissRequest = { deleting = null }, containerColor = Meadow.Paper, titleContentColor = Oyla.Ink, textContentColor = Muted,
            title = { Text("Удалить набор «${pack.name}»?", fontWeight = FontWeight.Black) },
            text = { Text("Он пропадёт из ваших наборов. Прошлые занятия по нему останутся в истории.", fontSize = 16.sp) },
            confirmButton = { TextButton({ deleting = null; viewModel.deletePack(pack.id) }) { Text("Удалить", color = Meadow.CoralEdge, fontSize = 17.sp, fontWeight = FontWeight.Black) } },
            dismissButton = { TextButton({ deleting = null }) { Text("Отмена", color = Muted, fontSize = 17.sp) } }
        )
    }
}

@Composable
private fun PackCard(types: List<String>, name: String, line: String, honey: Boolean, menu: (@Composable (close: () -> Unit) -> Unit)?, onClick: () -> Unit) {
    val shape = RoundedCornerShape(24.dp)
    // Three different pictures tell more than three games of one kind.
    val shown = types.distinct().take(3)
    Box(Modifier.fillMaxWidth().clip(shape).background(if (honey) Chosen else Meadow.Paper).border(2.dp, if (honey) ChosenEdge else Meadow.PaperEdge, shape).clickable(role = Role.Button, onClick = onClick)) {
        Column {
            Row(Modifier.padding(2.dp).fillMaxWidth().height(126.dp).clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                GamePicture(shown.firstOrNull().orEmpty(), Modifier.weight(2f).fillMaxHeight())
                if (shown.size > 1) Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(3.dp)) { shown.drop(1).forEach { GamePicture(it, Modifier.weight(1f).fillMaxWidth()) } }
            }
            Column(Modifier.fillMaxWidth().height(82.dp).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically)) {
                Text(name, color = Oyla.Ink, fontSize = 18.sp, lineHeight = 22.sp, fontWeight = FontWeight.Black, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(line, color = Muted, fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (menu != null) Box(Modifier.align(Alignment.TopEnd).padding(8.dp)) {
            var open by remember { mutableStateOf(false) }
            Box(Modifier.size(44.dp).clip(CircleShape).background(Meadow.Paper).border(2.dp, Meadow.PaperEdge, CircleShape).clickable(role = Role.Button) { open = true }, contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.MoreVert, "Что сделать с набором", tint = Oyla.Ink)
            }
            DropdownMenu(open, { open = false }, containerColor = Meadow.Paper) { menu { open = false } }
        }
    }
}

@Composable
private fun PackFilterButton(state: ManagedLessonLaunchState, viewModel: ManagedLessonLaunchViewModel) {
    fun label(filter: PackFilter) = when (filter) { PackFilter.ALL -> "Все наборы"; PackFilter.MINE -> "Мои"; PackFilter.CENTER -> "Нашего центра"; PackFilter.OYLA -> "От Ойлы" }
    var open by remember { mutableStateOf(false) }
    Box {
        PaperPill(label(state.packFilter), icon = Icons.Rounded.FilterList) { open = true }
        DropdownMenu(open, { open = false }, containerColor = Meadow.Paper) {
            PackFilter.entries.forEach { filter ->
                DropdownMenuItem(text = { MenuText(label(filter)) }, trailingIcon = { if (filter == state.packFilter) Icon(Icons.Rounded.Check, null, tint = Oyla.TealDeep) }, onClick = { open = false; viewModel.setPackFilter(filter) })
            }
        }
    }
}

@Composable
private fun MenuText(text: String, color: Color = Oyla.Ink) = Text(text, color = color, fontSize = 18.sp, fontWeight = FontWeight.Bold)

@Composable
private fun TitleRow(title: String, line: String, error: String?, onBack: () -> Unit, actions: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 28.dp, end = 28.dp, top = 20.dp).height(56.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        PaperBack("Назад", onBack)
        Column(Modifier.weight(1f)) {
            Text(title, color = Oyla.Ink, fontSize = 25.sp, lineHeight = 30.sp, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(error ?: line, color = if (error != null) Meadow.CoralEdge else Muted, fontSize = 15.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        actions()
    }
}
