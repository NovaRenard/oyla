package kz.oyla.app.ui.lesson

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.DirectionsRun
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.CleanHands
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.EmojiPeople
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Handshake
import androidx.compose.material.icons.rounded.Hearing
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Mood
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Toys
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kz.oyla.app.R
import kz.oyla.app.data.remote.dto.ChildSkill
import kz.oyla.app.data.remote.dto.DeviceCatalogChild
import kz.oyla.app.ui.theme.Oyla

internal val SkillGroup.main get() = when (this) { SkillGroup.BODY -> Color(0xFFE98A6B); SkillGroup.SPEECH -> Color(0xFFF0B44A); SkillGroup.MIND -> Color(0xFF57B0AD); SkillGroup.SOCIAL -> Color(0xFF9A83CB) }
internal val SkillGroup.deep get() = when (this) { SkillGroup.BODY -> Color(0xFF93391B); SkillGroup.SPEECH -> Color(0xFF754C00); SkillGroup.MIND -> Color(0xFF135B59); SkillGroup.SOCIAL -> Color(0xFF523C88) }
internal val SkillGroup.soft get() = when (this) { SkillGroup.BODY -> Color(0xFFFBDCCF); SkillGroup.SPEECH -> Color(0xFFFCEAC4); SkillGroup.MIND -> Color(0xFFD3ECE8); SkillGroup.SOCIAL -> Color(0xFFE7DDF5) }

/** Secondary words and thin lines on paper. */
internal val PaperMuted = Color(0xFF6E4829)
internal val PaperLine = Color(0xFFF3E4C4)

/** «Амир Б.», as on the cards of the children. */
internal fun shortName(child: DeviceCatalogChild) = "${child.firstName} ${child.lastName?.take(1)?.let { "$it." }.orEmpty()}".trim()

/**
 * The child's profile: what the child can do (the flower, a petal opens its skills), what is being learned now and
 * how the last lesson went. One main action: «Собрать занятие».
 */
@Composable
internal fun ChildProfileScreen(state: ManagedLessonLaunchState, viewModel: ManagedLessonLaunchViewModel) {
    val child = state.child ?: return
    val profile = state.profile
    val asleep = profile == null || profile.scored() == 0
    val lesson = state.childLessons?.firstOrNull()
    val last = state.lastLessons[child.id]
    val fresh = profile != null && asleep && state.goals.isEmpty() && lesson == null && last == null
    PaintedPane {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            Column(Modifier.width(maxWidth * 0.55f).fillMaxHeight().padding(bottom = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                FriendFlower(ChildFriend.of(child).picture, profile?.let(::petals), asleep, viewModel.shownPetals, child.id, Modifier.weight(1f).fillMaxWidth()) { number ->
                    profile?.categories?.firstOrNull { Oyla.domainNumber(it.code) == number }?.let { viewModel.openSection(it.code) }
                }
                Row(Modifier.height(32.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    if (profile != null && !asleep) SkillGroup.entries.forEach { group -> LegendPill(group, (groupShare(profile, group) * 100).toInt()) }
                }
            }
            // After the flower: its tap area must not lie over the button.
            Box(Modifier.padding(start = 28.dp, top = 20.dp)) { PaperBack("К списку детей", viewModel::back) }
            Column(
                Modifier.align(Alignment.TopEnd).padding(end = 28.dp, top = 20.dp, bottom = 20.dp).width(maxWidth * 0.405f).fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(13.dp, if (fresh) Alignment.CenterVertically else Alignment.Top)
            ) {
                Column {
                    Text(shortName(child), color = Oyla.Ink, fontSize = 36.sp, lineHeight = 44.sp, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        listOfNotNull(ageText(child.birthDate), when {
                            profile == null -> if (state.profileLoading) "загружаем навыки…" else "навыки не загрузились"
                            fresh -> "ещё не играли"
                            asleep -> "навыки ещё не отмечены"
                            else -> "освоено ${profile.categories.sumOf { it.acquired }} из ${profile.categories.sumOf { it.total }} навыков"
                        }).joinToString(" · "),
                        color = PaperMuted, fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold
                    )
                }
                state.errorMessage?.let { PaperError(it) }
                if (fresh) {
                    PaperCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(horizontal = 22.dp, vertical = 18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Цветок пока спит", color = Oyla.Ink, fontSize = 22.sp, lineHeight = 26.sp, fontWeight = FontWeight.Black)
                            Text("Поиграйте вместе один раз. В конце занятия отметьте, что получилось, и первые лепестки раскрасятся. Или откройте лепесток и отметьте навыки сами.",
                                color = PaperMuted, fontSize = 17.sp, lineHeight = 24.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                    CoralButton("Собрать первое занятие", Modifier.fillMaxWidth(), icon = Icons.Rounded.PlayArrow, onClick = viewModel::buildLesson)
                    PaperPill("Взять готовый набор · ${state.templates.size}", Modifier.fillMaxWidth(), Icons.Rounded.Layers) { viewModel.setPane(HubPane.PACKS) }
                } else {
                    CoralButton("Собрать занятие", Modifier.fillMaxWidth(), icon = Icons.Rounded.PlayArrow, onClick = viewModel::buildLesson)
                    if (profile == null && !state.profileLoading) PaperPill("Загрузить ещё раз", Modifier.fillMaxWidth(), Icons.Rounded.Replay, onClick = viewModel::refreshSkills)
                    if (profile != null) GoalsCard(state, viewModel, Modifier.weight(1f, fill = false))
                    if (lesson != null || last != null) PaperCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Column {
                                Text(playedOn(lesson?.startedAt ?: last!!.startedAt), color = Oyla.Ink, fontSize = 20.sp, lineHeight = 24.sp, fontWeight = FontWeight.Black)
                                Text(lesson?.let(::lessonLine) ?: "${last!!.completedCount} ${gamesWord(last.completedCount)} из ${last.exerciseCount}",
                                    color = PaperMuted, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium)
                            }
                            if (lesson != null) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                PaperPill("Повторить", Modifier.weight(1f), Icons.Rounded.Replay) { viewModel.repeatLesson(lesson) }
                                Row(Modifier.weight(1f).height(48.dp).clip(RoundedCornerShape(16.dp)).clickable(role = Role.Button, onClick = viewModel::openLessons),
                                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
                                    Text("Все занятия", color = Oyla.Ink, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                                    Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, tint = Oyla.Ink, modifier = Modifier.size(20.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GoalsCard(state: ManagedLessonLaunchState, viewModel: ManagedLessonLaunchViewModel, modifier: Modifier) {
    val goals = state.goals
    val domains = state.skillDomains
    fun open(skill: ChildSkill) { domains[skill.id]?.let { viewModel.openSection(it, skill.subdomain.ifBlank { null }) } }
    PaperCard(modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 18.dp)) {
            Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
                // More than fit are reached by scrolling: the number tells there are more.
                Text("Сейчас учим" + if (goals.size > 3) " · ${goals.size}" else "", color = Oyla.Ink, fontSize = 20.sp, fontWeight = FontWeight.Black, modifier = Modifier.weight(1f))
                if (goals.isNotEmpty()) Box(Modifier.height(48.dp).clickable(role = Role.Button) { open(goals.first()) }, contentAlignment = Alignment.Center) {
                    Text("Изменить", color = PaperMuted, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                }
            }
            if (goals.isEmpty()) Text("Пока ничего. Откройте лепесток и нажмите «учить» у нужного навыка.", color = PaperMuted, fontSize = 16.sp, lineHeight = 22.sp,
                fontWeight = FontWeight.Medium, modifier = Modifier.padding(bottom = 16.dp))
            else LazyColumn(Modifier.padding(bottom = 4.dp)) {
                items(goals, key = { it.id }) { skill ->
                    val number = domains[skill.id]?.let(Oyla::domainNumber) ?: 0
                    val group = SkillGroup.of(number)
                    Box(Modifier.fillMaxWidth().height(2.dp).background(PaperLine))
                    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable { open(skill) }.padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text(skill.title, color = Oyla.Ink, fontSize = 17.sp, lineHeight = 21.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(Oyla.domainShort("$number"), color = PaperMuted, fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium, maxLines = 1)
                        }
                        Column(Modifier.width(98.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) { (1..4).forEach { Seed(it <= (skill.score ?: 0), group, 14.dp) } }
                            Text(scoreWord(skill.score), color = group.deep, fontSize = 14.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LegendPill(group: SkillGroup, percent: Int) {
    Row(Modifier.height(32.dp).clip(CircleShape).background(Meadow.Paper).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Box(Modifier.size(12.dp).clip(seedShape(12.dp)).background(group.main))
        Text(group.title, color = Oyla.Ink, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        Text("$percent%", color = group.deep, fontSize = 14.sp, fontWeight = FontWeight.Black, maxLines = 1)
    }
}

/** What a section is about, readable without its name. */
private fun domainIcon(number: Int): ImageVector = when (number) {
    1 -> Icons.Rounded.CleanHands
    2 -> Icons.AutoMirrored.Rounded.DirectionsRun
    3 -> Icons.Rounded.Draw
    4 -> Icons.Rounded.EmojiPeople
    5 -> Icons.Rounded.Forum
    6 -> Icons.Rounded.Public
    7 -> Icons.Rounded.TouchApp
    8 -> Icons.Rounded.Hearing
    9 -> Icons.Rounded.RecordVoiceOver
    10 -> Icons.Rounded.Handshake
    11 -> Icons.Rounded.Mood
    12 -> Icons.Rounded.Toys
    13 -> Icons.Rounded.School
    else -> Icons.Rounded.Calculate
}

/**
 * The flower with the child's friend as its heart: an icon on every petal, the section's name at its tip. A petal is
 * coloured from the centre by the share of points its section has; [asleep] leaves the petals white.
 *
 * Opening a child, the friend pops up, petals unfold one by one, then fill with colour. [seen] keeps what was already
 * shown by child id: coming back from a section only the changed petals move, from where they were.
 */
@Composable
private fun FriendFlower(@DrawableRes friend: Int, values: List<Float>?, asleep: Boolean, seen: MutableMap<String, List<Float>>, childId: String,
    modifier: Modifier, onPick: (Int) -> Unit) = BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
    val before = remember(childId) { seen[childId] }
    val unfold = remember(childId) { List(14) { Animatable(if (before == null) 0f else 1f) } }
    val heart = remember(childId) { Animatable(if (before == null) 0f else 1f) }
    val shown = remember(childId) { List(14) { Animatable(before?.getOrNull(it) ?: 0f) } }
    val wake = remember(childId) { Animatable(if (before == null || asleep) 0f else 1f) }
    LaunchedEffect(childId) {
        if (before != null) return@LaunchedEffect
        launch { heart.animateTo(1f, Oyla.bouncy()) }
        unfold.forEachIndexed { i, petal -> launch { delay(150L + i * 55L); petal.animateTo(1f, Oyla.bouncy()) } }
    }
    LaunchedEffect(childId, values, asleep) {
        val target = values ?: return@LaunchedEffect
        // The colour comes when the petals are open.
        val wait = if (childId in seen) 0L else 750L
        seen[childId] = target
        launch { delay(wait); wake.animateTo(if (asleep) 0f else 1f, tween(500)) }
        target.forEachIndexed { i, v -> launch { delay(wait + if (wait > 0) i * 45L else 0L); shown[i].animateTo(v.coerceIn(0f, 1f), tween(800, easing = FastOutSlowInEasing)) } }
    }
    val pick by rememberUpdatedState(onPick)
    // The names need about 100 dp on either side and two lines above and below.
    val size = minOf(maxWidth - 200.dp, maxHeight - 92.dp)
    val avatar by animateDpAsState(size * if (asleep) 0.36f else 0.31f, label = "friend")
    Canvas(Modifier.size(size).pointerInput(Unit) {
        detectTapGestures { tap ->
            val d = tap - Offset(this.size.width / 2f, this.size.height / 2f)
            val r = hypot(d.x, d.y) / this.size.width
            if (r < 0.18f || r > 0.5f) return@detectTapGestures
            val angle = (Math.toDegrees(atan2(d.x.toDouble(), -d.y.toDouble())) + 360.0) % 360.0
            pick(((angle + 360.0 / 28) / (360.0 / 14)).toInt() % 14 + 1)
        }
    }) {
        val s = this.size.width
        val w = s * 0.185f; val h = s * 0.485f
        val whole = petal(w, h); val filled = petal(w * 0.94f, h)
        for (i in 0 until 14) {
            val group = SkillGroup.of(i + 1)
            val open = unfold[i].value
            if (open <= 0f) continue
            rotate(360f / 14 * i) {
                translate(s / 2, s / 2) {
                    scale(open, open, pivot = Offset.Zero) {
                        drawPath(whole, lerp(Meadow.Paper, group.soft, wake.value))
                        drawPath(whole, lerp(Meadow.PaperEdge, Meadow.Paper, wake.value), style = Stroke(2.dp.toPx()))
                        val f = (0.40f + 0.60f * shown[i].value) * wake.value
                        if (f > 0f) scale(f, f, pivot = Offset.Zero) { drawPath(filled, group.main) }
                    }
                }
            }
        }
        drawCircle(Meadow.PaperEdge, radius = (avatar.toPx() / 2 + s * 0.012f) * heart.value)
    }
    Box(Modifier.size(avatar).graphicsLayer { scaleX = heart.value; scaleY = heart.value }.clip(CircleShape).background(Meadow.Paper), contentAlignment = Alignment.BottomCenter) {
        Image(painterResource(friend), null, Modifier.size(avatar).padding(top = avatar * 0.07f, start = avatar * 0.04f, end = avatar * 0.04f))
    }
    for (i in 0 until 14) {
        val a = 2 * PI / 14 * i
        val dx = sin(a).toFloat(); val dy = -cos(a).toFloat()
        val name = Oyla.domainShort("${i + 1}")
        val deep = SkillGroup.of(i + 1).deep
        val grow = Modifier.graphicsLayer { scaleX = unfold[i].value; scaleY = unfold[i].value }
        Box(
            Modifier.offset(size * 0.395f * dx, size * 0.395f * dy).size(44.dp).then(grow)
                .clickable(remember { MutableInteractionSource() }, null, role = Role.Button) { pick(i + 1) }
                .semantics { contentDescription = name + if (values != null && !asleep) ", ${(values[i] * 100).toInt()}%" else "" },
            contentAlignment = Alignment.Center
        ) {
            Box(Modifier.size(30.dp).clip(CircleShape).background(Meadow.Paper), contentAlignment = Alignment.Center) {
                Icon(domainIcon(i + 1), null, tint = deep, modifier = Modifier.size(21.dp))
            }
        }
        // The name touches the tip with its nearest side.
        // «Самообслуживание» is too long to stand between its neighbours: it goes above them.
        val reach = size / 2 + if (i == 0) 26.dp else 4.dp
        Text(
            if (name.length > 12) name.replaceFirst(' ', '\n') else name, color = Oyla.Ink, fontSize = 14.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
            modifier = Modifier.layout { measurable, constraints ->
                val text = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
                layout(text.width, text.height) {
                    text.place((reach.toPx() * dx + text.width / 2f * dx).roundToInt(), (reach.toPx() * dy + text.height / 2f * dy).roundToInt())
                }
            }.then(grow).clickable(remember { MutableInteractionSource() }, null) { pick(i + 1) }.clearAndSetSemantics { }
        )
    }
}

/** A petal growing up from (0, 0), narrow at both ends. */
private fun petal(w: Float, h: Float) = Path().apply {
    moveTo(0f, 0f)
    cubicTo(-w * .52f, -h * .30f, -w * .60f, -h * .84f, 0f, -h)
    cubicTo(w * .60f, -h * .84f, w * .52f, -h * .30f, 0f, 0f)
    close()
}

// ——— Shared pieces of the profile screens ———

@Composable
internal fun PaintedPane(content: @Composable BoxScope.() -> Unit) = Box(Modifier.fillMaxSize()) {
    Image(painterResource(R.drawable.meadow_soft), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    Box(Modifier.fillMaxSize().safeDrawingPadding(), content = content)
}

/** The header of a petal and of the lessons: back, the friend, a title with a line under it, actions on the right. */
@Composable
internal fun ProfileHeader(child: DeviceCatalogChild, title: String, line: String, error: String?, onBack: () -> Unit, backLabel: String = "К профилю", actions: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 28.dp, end = 28.dp, top = 20.dp).height(56.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        PaperBack(backLabel, onBack)
        FriendAvatar(child, 50.dp)
        Column(Modifier.weight(1f)) {
            Text(title, color = Oyla.Ink, fontSize = 25.sp, lineHeight = 30.sp, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(error ?: line, color = if (error != null) Meadow.CoralEdge else PaperMuted, fontSize = 15.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        actions()
    }
}

@Composable
internal fun PaperBack(label: String, onClick: () -> Unit) {
    Box(Modifier.size(48.dp).clip(CircleShape).background(Meadow.Paper).border(2.dp, Meadow.PaperEdge, CircleShape).clickable(role = Role.Button, onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(Icons.AutoMirrored.Rounded.ArrowBack, label, tint = Oyla.Ink, modifier = Modifier.size(26.dp))
    }
}

@Composable
internal fun PaperCard(modifier: Modifier, content: @Composable BoxScope.() -> Unit) {
    val shape = RoundedCornerShape(24.dp)
    Box(modifier.clip(shape).background(Meadow.Paper).border(2.dp, Meadow.PaperEdge, shape), content = content)
}

@Composable
private fun PaperError(text: String) = Text(text, color = Meadow.CoralEdge, fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.Bold,
    modifier = Modifier.clip(RoundedCornerShape(16.dp)).background(Meadow.Paper).padding(horizontal = 16.dp, vertical = 10.dp))

@Composable
internal fun PaperPill(text: String, modifier: Modifier = Modifier, icon: ImageVector? = null, pressed: Boolean = false, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    val ink = if (pressed) Color.White else Oyla.Ink
    Row(modifier.height(48.dp).clip(shape).background(if (pressed) Oyla.Ink else Meadow.Paper).border(2.dp, if (pressed) Oyla.Ink else Meadow.PaperEdge, shape)
        .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
        if (icon != null) Icon(icon, null, tint = ink, modifier = Modifier.size(20.dp))
        Text(text, color = ink, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
    }
}

private val CoralFace = Brush.verticalGradient(listOf(Color(0xFFDC5F36), Color(0xFFC44422)))
internal val SaveFace = Brush.verticalGradient(listOf(Color(0xFF17817C), Color(0xFF0F625E)))
internal val SaveEdge = Color(0xFF0A4643)

@Composable
internal fun CoralButton(text: String, modifier: Modifier = Modifier, height: Dp = 60.dp, fontSize: TextUnit = 21.sp, icon: ImageVector? = null,
    face: Brush = CoralFace, edge: Color = Meadow.CoralEdge, onClick: () -> Unit) {
    // As wide as its words unless the caller stretches it: Puffy fills whatever it is given.
    Puffy(onClick, modifier.width(IntrinsicSize.Max), height, face, edge, height / 3, 5.dp) {
        Row(Modifier.fillMaxHeight().align(Alignment.Center).padding(horizontal = 22.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (icon != null) Icon(icon, null, tint = Color.White, modifier = Modifier.size(26.dp))
            Text(text, color = Color.White, fontSize = fontSize, fontWeight = FontWeight.Black, maxLines = 1, softWrap = false, textAlign = TextAlign.Center)
        }
    }
}

private fun seedShape(size: Dp) = RoundedCornerShape(topStart = size / 2, topEnd = size / 2, bottomEnd = size / 2, bottomStart = size / 5)

/** One of the four seeds of a skill's score. */
@Composable
internal fun Seed(on: Boolean, group: SkillGroup, size: Dp) {
    val shape = seedShape(size)
    Box(Modifier.size(size).clip(shape).background(if (on) group.main else Meadow.Paper).border(2.dp, group.deep, shape))
}
