package kz.oyla.app.ui.lesson

import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.TabletAndroid
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kz.oyla.app.R
import kz.oyla.app.data.remote.dto.DeviceGame
import kz.oyla.app.ui.theme.Oyla

private val Muted = Color(0xFF6E4829)
internal val Chosen = Color(0xFFFFE9B8)
internal val ChosenEdge = Color(0xFFB98028)

/** What a kind of game looks like on the child's tablet. */
@DrawableRes
internal fun gamePicture(type: String): Int = when (type) {
    "ODD_ONE" -> R.drawable.game_odd_one
    "REMEMBER" -> R.drawable.game_remember
    "MEMORY" -> R.drawable.game_memory
    "SORT" -> R.drawable.game_sort
    "WORD_BUILD" -> R.drawable.game_word_build
    "MAZE" -> R.drawable.game_maze
    "WHITEBOARD" -> R.drawable.game_whiteboard
    "POP" -> R.drawable.game_pop
    "SYLLABLES" -> R.drawable.game_syllables
    "SHADOW" -> R.drawable.game_shadow
    "COUNT" -> R.drawable.game_count
    "MATH" -> R.drawable.game_math
    "PAIRS" -> R.drawable.game_pairs
    "PARTS" -> R.drawable.game_parts
    "TYPE_WORD" -> R.drawable.game_type_word
    "PHONETICS" -> R.drawable.game_phonetics
    "LABEL_SCENE" -> R.drawable.game_label_scene
    "BASKET" -> R.drawable.game_basket
    "CATEGORY_HOUSE" -> R.drawable.game_category_house
    "MISSING" -> R.drawable.game_missing
    "PARKING" -> R.drawable.game_parking
    "ARROWS" -> R.drawable.game_arrows
    "HEIGHTS" -> R.drawable.game_heights
    "CLOCK" -> R.drawable.game_clock
    "SEQUENCE" -> R.drawable.game_sequence
    "DIRECTIONS" -> R.drawable.game_directions
    "GRID_MATH" -> R.drawable.game_grid_math
    // No pictures of their own yet: the closest existing ones.
    "FIRST_SOUND" -> R.drawable.game_phonetics
    "INSERT_LETTER" -> R.drawable.game_word_build
    "SPLIT_CHOICE", "SPLIT_WORD", "SAY_WORD" -> R.drawable.game_syllables
    "FIND_WORDS" -> R.drawable.game_label_scene
    "SORT_LETTERS" -> R.drawable.game_sort
    "TOWERS" -> R.drawable.game_count
    else -> R.drawable.game_single_choice
}

/** What the child does in it, in a few words. */
internal fun gameAction(type: String): String = when (type) {
    "ODD_ONE" -> "Находит, что тут лишнее"
    "REMEMBER" -> "Запоминает и находит картинку"
    "MEMORY" -> "Открывает две одинаковые"
    "SORT" -> "Раскладывает по корзинам"
    "WORD_BUILD" -> "Собирает слово из букв"
    "MAZE" -> "Проводит дорожку к выходу"
    "WHITEBOARD" -> "Рисует и обводит пальцем"
    "POP" -> "Лопает шарики с нужным звуком"
    "SYLLABLES" -> "Стучит слово по слогам"
    "SHADOW" -> "Ищет, чья это тень"
    "COUNT" -> "Считает, сколько картинок"
    "MATH" -> "Решает пример с картинками"
    "PAIRS" -> "Соединяет пары и считает"
    "PARTS" -> "Узнаёт картинку по кусочкам"
    "TYPE_WORD" -> "Печатает слово по буквам"
    "PHONETICS" -> "Раскрашивает звуки в слове"
    "LABEL_SCENE" -> "Ставит слова к картинкам"
    "BASKET" -> "Складывает в корзинку, что просят"
    "CATEGORY_HOUSE" -> "Селит вместе похожее"
    "MISSING" -> "Вспоминает, что пропало"
    "PARKING" -> "Паркует машинки по цвету"
    "ARROWS" -> "Ведёт по стрелкам"
    "HEIGHTS" -> "Находит, кто выше, кто ниже"
    "CLOCK" -> "Узнаёт время на часах"
    "SEQUENCE" -> "Раскладывает день по порядку"
    "DIRECTIONS" -> "Соединяет стрелку с машинкой"
    "GRID_MATH" -> "Складывает два узора"
    "FIRST_SOUND" -> "Слышит, с какого звука слово"
    "INSERT_LETTER" -> "Вставляет пропущенную букву"
    "SPLIT_CHOICE" -> "Находит, где слоги разделены верно"
    "SPLIT_WORD" -> "Делит слово на слоги"
    "FIND_WORDS" -> "Находит слова с нужной буквой"
    "SORT_LETTERS" -> "Раскладывает слова по буквам"
    "SAY_WORD" -> "Придумывает слово и говорит вслух"
    "TOWERS" -> "Ставит столько кубиков, сколько на цифре"
    else -> "Выбирает нужную картинку"
}

internal fun gameName(game: DeviceGame) = if (game.generated) gameLabel(game.activityType) else game.title
internal fun gameLine(game: DeviceGame) = game.title.takeIf { game.generated && it != gameLabel(game.activityType) } ?: gameAction(game.activityType)

private val LevelNames = listOf("полегче", "обычно", "посложнее")

@Composable
internal fun GamePicture(type: String, modifier: Modifier) = Image(painterResource(gamePicture(type)), null, modifier, contentScale = ContentScale.Crop)

// ——— «Занятие»: the games are already chosen, the adult only corrects them ———

@Composable
internal fun LessonPackScreen(state: ManagedLessonLaunchState, viewModel: ManagedLessonLaunchViewModel) {
    val child = state.child ?: return
    var lit by rememberSaveable(child.id) { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    val whole = state.wholePack
    val training = remember(state.queue, state.profiles, state.childId) { state.training() }
    val light = training.firstOrNull { it.id == lit }
    val total = whole?.exerciseCount ?: state.queueTotal
    Box(Modifier.fillMaxSize()) {
        PaintedPane {
            Column(Modifier.fillMaxSize()) {
                val from = state.editingTemplate?.let { "меняем набор «${it.name}»" } ?: whole?.let { "набор «${it.name}»" } ?: state.untouchedOffer?.note
                ProfileHeader(child, "Занятие · ${child.firstName}",
                    state.savedMessage ?: if (total == 0) (if (state.offering) "Подбираем игры…" else "Пока без игр") else listOfNotNull(lessonSize(total), from).joinToString(" · "),
                    state.errorMessage, viewModel::back, "Назад") {
                    if (state.editingTemplate != null && state.queue.isNotEmpty())
                        CoralButton(if (state.isLoading) "Сохраняем…" else "Сохранить набор", height = 48.dp, fontSize = 17.sp, face = SaveFace, edge = SaveEdge) { if (!state.isLoading) saving = true }
                    PaperPill("Готовые наборы", icon = Icons.Rounded.Layers) { viewModel.setPane(HubPane.PACKS) }
                }
                Row(Modifier.weight(1f).fillMaxWidth().padding(start = 22.dp, end = 28.dp, top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.weight(1f).fillMaxHeight()) {
                        when {
                            whole != null -> LazyVerticalGrid(GridCells.Adaptive(180.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(6.dp, 6.dp, 6.dp, 24.dp),
                                horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                                itemsIndexed(whole.exercises) { i, exercise -> GameCard(i + 1, exercise.activityType, exercise.title, gameAction(exercise.activityType), exercise.level, null, 1, null, false, Modifier, null) }
                            }
                            state.queue.isEmpty() -> Box(Modifier.fillMaxSize().padding(bottom = 24.dp), contentAlignment = Alignment.Center) {
                                if (!state.offering) PaperCard(Modifier.widthIn(max = 380.dp)) {
                                    Text("Добавьте игру или возьмите готовый набор", color = Oyla.Ink, fontSize = 20.sp, lineHeight = 27.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.padding(26.dp))
                                }
                            }
                            else -> QueueGrid(state, viewModel, light)
                        }
                    }
                    Column(Modifier.width(252.dp).fillMaxHeight().padding(top = 6.dp, bottom = 18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            if (training.isNotEmpty() && whole == null) TrainingCard(state, training, light, Modifier.weight(1f, fill = false)) { lit = if (lit == it) null else it }
                            if (whole == null) PaperPill("Добавить игру", Modifier.fillMaxWidth(), Icons.Rounded.Add) { viewModel.chooseGames() }
                        }
                        TabletCard(state, viewModel)
                        StartLesson(state, viewModel, total)
                    }
                }
            }
        }
        state.openGame?.let { index -> state.queue.getOrNull(index)?.let { GameSheet(state, viewModel, index, it) } }
    }
    if (saving) SavePackDialog(state, viewModel) { saving = false }
}

@Composable
private fun QueueGrid(state: ManagedLessonLaunchState, viewModel: ManagedLessonLaunchViewModel, light: Training?) {
    // Freshly offered games slide in one after another; scrolling and changes by hand do not repeat it.
    var arrived by remember(state.offered) { mutableStateOf(state.untouchedOffer == null) }
    LaunchedEffect(state.offered) { delay(1_000); arrived = true }
    val domains = remember(state.profiles, state.childId) { state.skillDomains }
    val keys = remember(state.queue) { val seen = mutableMapOf<String, Int>(); state.queue.map { val n = seen.getOrDefault(it.game.id, 0); seen[it.game.id] = n + 1; "${it.game.id}#$n" } }
    LazyVerticalGrid(GridCells.Adaptive(180.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(6.dp, 6.dp, 6.dp, 24.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        itemsIndexed(state.queue, key = { i, _ -> keys[i] }) { i, item ->
            val card = @Composable {
                GameCard(i + 1, item.game.activityType, gameName(item.game), gameLine(item.game), item.level.takeIf { item.game.generated },
                    mainDomain(item.game, domains)?.let { SkillGroup.of(Oyla.domainNumber(it)) }, item.count, light?.group?.takeIf { light.has(item.game) },
                    light != null && !light.has(item.game), Modifier) { viewModel.openGame(i) }
            }
            // Moves without fading: fading layers are cut on Android 9.
            Box(Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null)) { if (arrived) card() else Arriving(i.coerceAtMost(8), card) }
        }
    }
}

@Composable
private fun GameCard(number: Int, type: String, name: String, line: String, level: Int?, group: SkillGroup?, count: Int, ring: SkillGroup?, dim: Boolean, modifier: Modifier, onClick: (() -> Unit)?) {
    val shape = RoundedCornerShape(22.dp)
    val edge by animateColorAsState(ring?.main ?: Meadow.PaperEdge, label = "ring")
    val veil by animateColorAsState(if (dim) Color(0x99FFF8E8) else Color(0x00FFF8E8), label = "veil")
    Box(modifier.fillMaxWidth().clip(shape).background(Meadow.Paper).border(if (ring != null) 4.dp else 2.dp, edge, shape).then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)) {
        Column {
            Box(Modifier.padding(if (ring != null) 4.dp else 2.dp).fillMaxWidth()) {
                GamePicture(type, Modifier.fillMaxWidth().aspectRatio(1.72f).clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)))
                if (count > 1) Text("$count ${timesWord(count)}", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Black,
                    modifier = Modifier.align(Alignment.TopEnd).padding(8.dp).clip(CircleShape).background(Oyla.Ink).padding(horizontal = 11.dp, vertical = 5.dp))
                Box(Modifier.align(Alignment.BottomEnd).offset((-8).dp, 16.dp).size(34.dp).clip(CircleShape).background(Meadow.Paper).border(2.dp, Meadow.PaperEdge, CircleShape), contentAlignment = Alignment.Center) {
                    Text("$number", color = Oyla.Ink, fontSize = 16.sp, fontWeight = FontWeight.Black)
                }
            }
            Column(Modifier.fillMaxWidth().height(104.dp).padding(start = 13.dp, end = 13.dp, top = 5.dp, bottom = 11.dp)) {
                Text(name, color = Oyla.Ink, fontSize = 18.sp, lineHeight = 21.sp, fontWeight = FontWeight.Black, maxLines = if (level == null) 2 else 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(end = 34.dp))
                Text(line, color = Muted, fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (level != null) {
                    Spacer(Modifier.weight(1f))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        val seeds = group ?: SkillGroup.MIND
                        repeat(3) { Seed(it < level, seeds, 12.dp) }
                        Text(LevelNames[level.coerceIn(1, 3) - 1], color = seeds.deep, fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1, modifier = Modifier.padding(start = 3.dp))
                    }
                }
            }
        }
        Box(Modifier.matchParentSize().background(veil))
    }
}

/** Goals of the child with the number of games for each; a tap lights these games up. */
@Composable
private fun TrainingCard(state: ManagedLessonLaunchState, training: List<Training>, light: Training?, modifier: Modifier, onPick: (String) -> Unit) {
    PaperCard(modifier.fillMaxWidth()) {
        LazyColumn(contentPadding = PaddingValues(start = 8.dp, end = 8.dp, top = 12.dp, bottom = 8.dp)) {
            item { Text("Что тренируем", color = Oyla.Ink, fontSize = 19.sp, lineHeight = 24.sp, fontWeight = FontWeight.Black, modifier = Modifier.padding(start = 10.dp, bottom = 4.dp)) }
            items(training, key = { it.id }) { t ->
                val on = t.id == light?.id
                val bg by animateColorAsState(if (on) t.group.soft else Meadow.Paper, label = "goal")
                val games = state.queue.filter { t.has(it.game) }.sumOf { it.count }
                Row(Modifier.fillMaxWidth().heightIn(min = 54.dp).clip(RoundedCornerShape(16.dp)).background(bg).clickable(enabled = games > 0 || on, role = Role.Button) { onPick(t.id) }
                    .semantics { selected = on }.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Seed(games > 0, t.group, 16.dp)
                    Column(Modifier.weight(1f)) {
                        Text(t.title, color = Oyla.Ink, fontSize = 16.sp, lineHeight = 19.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(if (games > 0) "$games ${gamesWord(games)}" else "в этот раз без игр", color = t.group.deep, fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun TabletCard(state: ManagedLessonLaunchState, viewModel: ManagedLessonLaunchViewModel) {
    val device = state.childDevice
    val several = state.childDevices.size > 1
    var open by remember { mutableStateOf(false) }
    Box {
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Meadow.Paper).clickable(enabled = several) { open = true }.padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(Icons.Rounded.TabletAndroid, null, tint = if (device != null) SaveEdge else Color(0xFFA8401C), modifier = Modifier.size(28.dp))
            Column(Modifier.weight(1f)) {
                Text(when { device != null && several -> device.name; device != null -> "Планшет на связи"; state.devicesLoaded -> "Планшет не найден"; else -> "Ищем планшет…" },
                    color = Oyla.Ink, fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(if (device != null) "${state.child?.firstName.orEmpty()} увидит игры на нём" else "Включите детский планшет, он появится сам",
                    color = Muted, fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            if (several) Icon(Icons.Rounded.ExpandMore, "Выбрать другой планшет", tint = Oyla.Ink)
        }
        DropdownMenu(open, { open = false }, containerColor = Meadow.Paper) {
            state.childDevices.forEach { d -> DropdownMenuItem(text = { Text(d.name, color = Oyla.Ink, fontSize = 18.sp, fontWeight = FontWeight.Bold) }, onClick = { open = false; viewModel.selectChildDevice(d.id) }) }
        }
    }
}

@Composable
private fun StartLesson(state: ManagedLessonLaunchState, viewModel: ManagedLessonLaunchViewModel, games: Int) {
    val wait = when {
        state.isLoading -> "Запускаем…"
        games == 0 -> if (state.offering) "Подбираем игры…" else "Нужна хотя бы игра"
        state.specialistId == null && state.specialists.isEmpty() -> "Нет специалистов"
        state.specialistId != null && state.childDeviceId == null -> "Ждём планшет"
        else -> null
    }
    if (wait != null) Box(Modifier.fillMaxWidth().height(69.dp).drawBehind {
        val r = CornerRadius(22.dp.toPx())
        drawRoundRect(Color(0xFFF6E6C2), cornerRadius = r)
        drawRoundRect(Color(0xFFA8835A), cornerRadius = r, style = Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx()))))
    }, contentAlignment = Alignment.Center) { Text(wait, color = Muted, fontSize = 19.sp, fontWeight = FontWeight.Black, maxLines = 1) }
    // Without a remembered specialist the lesson cannot start: choose right here.
    else if (state.specialistId == null) {
        var open by remember { mutableStateOf(false) }
        Box {
            CoralButton("Кто ведёт занятие?", Modifier.fillMaxWidth(), 64.dp, 18.sp) { open = true }
            DropdownMenu(open, { open = false }, containerColor = Meadow.Paper) {
                state.specialists.forEach { s -> DropdownMenuItem(text = { Text(specialistName(s), color = Oyla.Ink, fontSize = 18.sp, fontWeight = FontWeight.Bold) }, onClick = { open = false; viewModel.selectSpecialist(s.id) }) }
            }
        }
    } else CoralButton("Начать занятие", Modifier.fillMaxWidth(), 64.dp, 20.sp, Icons.Rounded.PlayArrow, onClick = viewModel::createLesson)
}

// ——— One game: how hard, how many times, when; replace or take away ———

@Composable
private fun GameSheet(state: ManagedLessonLaunchState, viewModel: ManagedLessonLaunchViewModel, index: Int, item: BuiltItem) {
    val game = item.game
    val group = mainDomain(game, state.skillDomains)?.let { SkillGroup.of(Oyla.domainNumber(it)) } ?: SkillGroup.MIND
    val fit = state.fitLevel(game)
    val rise = remember { Animatable(1f) }
    LaunchedEffect(Unit) { rise.animateTo(0f, Oyla.bouncy()) }
    val still = remember { MutableInteractionSource() }
    Box(Modifier.fillMaxSize().background(Color(0x942E2110)).clickable(still, null, onClick = viewModel::closeGame).safeDrawingPadding().padding(16.dp), contentAlignment = Alignment.Center) {
        Column(Modifier.graphicsLayer { translationY = rise.value * 48.dp.toPx() }.widthIn(max = 760.dp).fillMaxWidth().clip(RoundedCornerShape(30.dp)).background(Meadow.Paper)
            .clickable(remember { MutableInteractionSource() }, null) {}.verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                GamePicture(game.activityType, Modifier.width(240.dp).aspectRatio(1.667f).clip(RoundedCornerShape(20.dp)))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(gameName(game), color = Oyla.Ink, fontSize = 29.sp, lineHeight = 34.sp, fontWeight = FontWeight.Black, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(top = 6.dp))
                        RoundPaper(Icons.Rounded.Close, "Закрыть", onClick = viewModel::closeGame)
                    }
                    Text(listOfNotNull(gameAction(game.activityType), gameLine(game).takeIf { it != gameAction(game.activityType) }).joinToString(". "), color = Oyla.Ink, fontSize = 17.sp, lineHeight = 23.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    val goal = state.goals.firstOrNull { it.id in game.skillIds }
                    (goal?.let { "Цель: ${it.title}" } ?: mainDomain(game, state.skillDomains)?.let(Oyla::domainShort))?.let {
                        Text(it, color = group.deep, fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 2.dp).clip(RoundedCornerShape(17.dp)).background(group.soft).padding(horizontal = 14.dp, vertical = 7.dp))
                    }
                }
            }
            if (game.generated) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SheetTitle("Насколько сложно")
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    listOf("Полегче" to "для знакомства", "Обычно" to "когда уже знакомо", "Посложнее" to "когда легко даётся").forEachIndexed { i, (name, note) ->
                        val on = (item.level ?: 1) == i + 1
                        val bg by animateColorAsState(if (on) Chosen else Color(0xFFFFFDF6), label = "level")
                        val shape = RoundedCornerShape(18.dp)
                        Column(Modifier.weight(1f).height(74.dp).clip(shape).background(bg).border(3.dp, if (on) ChosenEdge else Meadow.PaperEdge, shape)
                            .clickable(role = Role.RadioButton) { viewModel.setLevel(index, i + 1) }.semantics { selected = on }.padding(horizontal = 16.dp), verticalArrangement = Arrangement.Center) {
                            Text(name, color = Oyla.Ink, fontSize = 18.sp, lineHeight = 23.sp, fontWeight = FontWeight.Black, maxLines = 1)
                            Text(if (fit == i + 1) "подходит сейчас" else note, color = if (fit == i + 1) SaveEdge else Muted, fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                SheetTitle("Сколько раз")
                RoundPaper(Icons.Rounded.Remove, "Меньше", item.count > 1) { viewModel.changeCount(index, -1) }
                Text("${item.count}", color = Oyla.Ink, fontSize = 25.sp, fontWeight = FontWeight.Black, textAlign = TextAlign.Center, modifier = Modifier.width(34.dp))
                RoundPaper(Icons.Rounded.Add, "Больше", item.count < 10) { viewModel.changeCount(index, 1) }
                Spacer(Modifier.weight(1f))
                SheetTitle("${index + 1}-я из ${state.queue.size}")
                RoundPaper(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, "Играть раньше", index > 0) { viewModel.moveOpenGame(-1) }
                RoundPaper(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "Играть позже", index < state.queue.lastIndex) { viewModel.moveOpenGame(1) }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                PaperPill("Заменить", icon = Icons.Rounded.SwapHoriz) { viewModel.chooseGames(swap = true) }
                PaperPill("Убрать", icon = Icons.Rounded.Close, onClick = viewModel::dropOpenGame)
                Spacer(Modifier.weight(1f))
                CoralButton("Готово", height = 54.dp, fontSize = 20.sp, icon = Icons.Rounded.Check, face = SaveFace, edge = SaveEdge, onClick = viewModel::closeGame)
            }
        }
    }
}

@Composable
private fun SheetTitle(text: String) = Text(text, color = Oyla.Ink, fontSize = 18.sp, lineHeight = 23.sp, fontWeight = FontWeight.Black, maxLines = 1)

@Composable
private fun RoundPaper(icon: ImageVector, label: String, enabled: Boolean = true, size: Dp = 48.dp, onClick: () -> Unit) {
    Box(Modifier.size(size).clip(CircleShape).background(Meadow.Paper).border(2.dp, Meadow.PaperEdge, CircleShape).clickable(enabled = enabled, role = Role.Button, onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, label, tint = if (enabled) Oyla.Ink else Meadow.PaperEdge, modifier = Modifier.size(28.dp))
    }
}

@Composable
internal fun SavePackDialog(state: ManagedLessonLaunchState, viewModel: ManagedLessonLaunchViewModel, onClose: () -> Unit) {
    var name by remember { mutableStateOf(state.editingTemplate?.name ?: state.child?.let { "Для занятия: ${it.firstName}" } ?: "Мой набор") }
    AlertDialog(
        onDismissRequest = onClose, containerColor = Meadow.Paper, titleContentColor = Oyla.Ink, textContentColor = Muted,
        title = { Text(if (state.editingTemplate != null) "Сохранить набор" else "Новый набор", fontWeight = FontWeight.Black) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Набор появится на всех планшетах центра. Менять его сможете только вы.", fontSize = 16.sp)
                OutlinedTextField(name, { name = it.take(160) }, singleLine = true, label = { Text("Название") })
            }
        },
        confirmButton = { TextButton({ onClose(); viewModel.saveQueueAsTemplate(name) }, enabled = name.isNotBlank()) { Text("Сохранить", fontSize = 17.sp, fontWeight = FontWeight.Black) } },
        dismissButton = { TextButton(onClose) { Text("Отмена", color = Muted, fontSize = 17.sp) } }
    )
}
