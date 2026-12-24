package kz.oyla.app.ui.lesson

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ExpandMore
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.LocalTime
import java.time.Period
import kz.oyla.app.data.remote.dto.DeviceLessonResponse
import kz.oyla.app.ui.theme.Oyla

/**
 * The specialist's tablet, screen by screen: the start, who plays, the child's profile and past lessons,
 * the lesson's games (LessonPackScreen.kt), the list to add from and the packs (LessonGamesScreen.kt).
 */
@Composable
fun SpecialistHubScreen(
    viewModel: ManagedLessonLaunchViewModel,
    onOpenSettings: () -> Unit,
    onStarted: (DeviceLessonResponse) -> Unit
) {
    val state by viewModel.uiState.collectAsState()
    LaunchedEffect(Unit) { viewModel.backFromLesson(); viewModel.loadCatalog(force = true); viewModel.watchChildDevices(); viewModel.refreshSkills() }
    DisposableEffect(Unit) { onDispose(viewModel::stopWatchingChildDevices) }
    LaunchedEffect(state.createdLesson?.sessionId) { state.createdLesson?.let { viewModel.consumeCreatedLesson(); onStarted(it) } }
    val pane = state.shownPane
    BackHandler(enabled = state.backPane != null, onBack = viewModel::back)

    Box(Modifier.fillMaxSize().background(Oyla.Page)) {
        AnimatedContent(
            targetState = pane, label = "hub",
            transitionSpec = { (fadeIn() + slideInHorizontally { it / 12 }) togetherWith fadeOut() }
        ) { screen ->
            // The painted screens fill the display edge to edge and keep clear of the system bars themselves.
            when (screen) {
                HubPane.START -> StartScreen(state, viewModel, onOpenSettings)
                HubPane.WHO -> WhoPlaysScreen(state, viewModel)
                HubPane.HOME -> ChildrenScreen(state, viewModel)
                HubPane.CHILD -> ChildProfileScreen(state, viewModel)
                HubPane.SECTION -> SkillSectionScreen(state, viewModel)
                HubPane.LESSONS -> ChildLessonsScreen(state, viewModel)
                HubPane.BUILD -> LessonPackScreen(state, viewModel)
                HubPane.GAMES -> LessonGamesScreen(state, viewModel)
                HubPane.PACKS -> ReadyPacksScreen(state, viewModel)
            }
        }
    }
}

@Composable
internal fun TabletPicker(state: ManagedLessonLaunchState, viewModel: ManagedLessonLaunchViewModel) {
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

internal fun specialistName(s: kz.oyla.app.data.remote.dto.DeviceCatalogSpecialist) = "${s.firstName} ${s.lastName.orEmpty()}".trim()

/** Server values in domain-code order → petal order 1…14. */
internal fun flowerValues(codes: List<String>, values: List<Float>): List<Float> {
    val out = MutableList(14) { 0f }
    codes.forEachIndexed { i, code -> val n = Oyla.domainNumber(code); if (n in 1..14) out[n - 1] = values.getOrElse(i) { 0f } }
    return out
}

internal fun greeting(name: String?): String {
    val hour = LocalTime.now().hour
    val hello = when (hour) { in 5..11 -> "Доброе утро"; in 12..17 -> "Добрый день"; in 18..22 -> "Добрый вечер"; else -> "Доброй ночи" }
    return if (name.isNullOrBlank()) hello else "$hello, $name"
}

internal fun ageText(birthDate: String?): String? = runCatching {
    val p = Period.between(LocalDate.parse(birthDate!!.take(10)), LocalDate.now())
    val years = p.years
    val yWord = when { years % 10 == 1 && years % 100 != 11 -> "год"; years % 10 in 2..4 && years % 100 !in 12..14 -> "года"; else -> "лет" }
    if (p.months > 0) "$years $yWord ${p.months} мес" else "$years $yWord"
}.getOrNull()

internal fun hubShortDate(iso: String): String = runCatching {
    val date = LocalDate.parse(iso.take(10))
    "%02d.%02d".format(date.dayOfMonth, date.monthValue)
}.getOrDefault(iso.take(10))
