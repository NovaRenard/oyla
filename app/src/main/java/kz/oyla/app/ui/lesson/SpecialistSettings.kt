package kz.oyla.app.ui.lesson

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Face
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Spa
import androidx.compose.material.icons.rounded.TabletAndroid
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import kz.oyla.app.BuildConfig
import kz.oyla.app.R
import kz.oyla.app.data.local.LessonComfort
import kz.oyla.app.data.update.AppUpdater
import kz.oyla.app.ui.session.rememberExerciseAudioPlayer
import kz.oyla.app.ui.theme.Oyla

/** The specialist's settings: who leads, which child tablet, Oylik's voice, calm mode, and about the app. */
@Composable
fun SpecialistSettings(
    viewModel: ManagedLessonLaunchViewModel, centerName: String, deviceName: String,
    comfort: LessonComfort, onComfort: (LessonComfort) -> Unit, onBack: () -> Unit,
    onChangeMode: (() -> Unit)?, onChangePin: (() -> Unit)?
) {
    val state by viewModel.uiState.collectAsState()
    LaunchedEffect(Unit) { viewModel.watchChildDevices() }
    DisposableEffect(Unit) { onDispose(viewModel::stopWatchingChildDevices) }
    Box(Modifier.fillMaxSize()) {
        Image(painterResource(R.drawable.meadow_soft), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 28.dp).padding(top = 18.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                PaperButton(Icons.AutoMirrored.Rounded.ArrowBack, "Назад", onClick = onBack)
                Text("Настройки", color = Oyla.Ink, fontSize = 32.sp, lineHeight = 36.sp, fontWeight = FontWeight.Black)
            }
            Row(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 20.dp), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                    Leader(state, viewModel)
                    Tablet(state, viewModel)
                    About(centerName, deviceName, onChangeMode, onChangePin)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                    Voice(comfort, onComfort)
                    Calm(comfort, onComfort)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Leader(state: ManagedLessonLaunchState, viewModel: ManagedLessonLaunchViewModel) = Sheet(Icons.Rounded.Face, "Кто ведёт", Meadow.Honey) {
    if (state.specialists.isEmpty()) Note("Специалистов пока нет. Добавьте их в кабинете центра.")
    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        state.specialists.forEach { s -> Choice(specialistName(s), s.id == state.specialistId) { viewModel.selectSpecialist(s.id) } }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Tablet(state: ManagedLessonLaunchState, viewModel: ManagedLessonLaunchViewModel) = Sheet(Icons.Rounded.TabletAndroid, "Планшет ребёнка", Meadow.Teal) {
    when {
        state.childDevices.isNotEmpty() -> {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                state.childDevices.forEach { d -> Choice(d.name, d.id == state.childDeviceId) { viewModel.selectChildDevice(d.id) } }
            }
            Note("На связи")
        }
        state.devicesLoaded -> Note("Не в сети. Включите планшет ребёнка и откройте на нём Ойлу, он появится здесь сам.")
        else -> Note("Ищем планшет…")
    }
}

@Composable
private fun Voice(comfort: LessonComfort, onComfort: (LessonComfort) -> Unit) = Sheet(Icons.AutoMirrored.Rounded.VolumeUp, "Голос Ойлика", Meadow.Honey) {
    val audio = rememberExerciseAudioPlayer()
    var value by remember(comfort.voiceVolume) { mutableFloatStateOf(comfort.voiceVolume.toFloat()) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Slider(
            value, { value = it }, Modifier.weight(1f), valueRange = 0f..100f, steps = 9,
            onValueChangeFinished = {
                val volume = value.roundToInt()
                onComfort(comfort.copy(voiceVolume = volume))
                audio.volume = volume / 100f
                audio.playPhrase("Молодец!")
            },
            colors = SliderDefaults.colors(thumbColor = Color(0xFFCF4B28), activeTrackColor = Color(0xFFEE7A52), inactiveTrackColor = Meadow.PaperEdge,
                activeTickColor = Color.Transparent, inactiveTickColor = Color.Transparent)
        )
        Text(if (value < 1f) "без голоса" else "${value.roundToInt()}%", color = Oyla.Ink, fontSize = 19.sp, fontWeight = FontWeight.Black, maxLines = 1)
    }
    Note("Так громко Ойлик говорит на планшете ребёнка.")
}

@Composable
private fun Calm(comfort: LessonComfort, onComfort: (LessonComfort) -> Unit) = Sheet(Icons.Rounded.Spa, "Спокойный режим", Meadow.Teal, trailing = {
    Switch(comfort.calm, { onComfort(comfort.copy(calm = it)) }, colors = SwitchDefaults.colors(checkedTrackColor = Oyla.TealDeep, uncheckedTrackColor = Meadow.Paper, uncheckedBorderColor = Meadow.Line, uncheckedThumbColor = Meadow.Line))
}) { Note("Меньше движения в играх, для детей, которым трудно, когда всё шевелится.") }

@Composable
private fun About(centerName: String, deviceName: String, onChangeMode: (() -> Unit)?, onChangePin: (() -> Unit)?) = Sheet(Icons.Rounded.Info, "Об Ойле", Meadow.Honey) {
    Note("$centerName · $deviceName\nВерсия ${BuildConfig.VERSION_NAME}")
    if (AppUpdater.enabled) Update()
    if (onChangeMode != null || onChangePin != null) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        onChangeMode?.let { Choice("Сменить режим", false, it) }
        onChangePin?.let { Choice("Сменить PIN", false, it) }
    }
}

@Composable
private fun Update() {
    val context = LocalContext.current
    val update by AppUpdater.state.collectAsState()
    val version = update.release?.versionName
    val progress = update.progress
    (update.error ?: when {
        update.installing -> "Готовим установку…"
        update.file != null -> "Версия $version скачана"
        version != null -> "Скачиваем версию $version" + (progress?.let { ", ${(it * 100).toInt()}%" } ?: "…")
        update.checking -> "Проверяем…"
        update.checked -> "Это последняя версия"
        else -> null
    })?.let { Note(it) }
    if (update.file != null) Choice("Обновить", true) { AppUpdater.install(context) }
    else if (version == null) Choice("Проверить обновления", false) { AppUpdater.check(context, byHand = true) }
}

/** A paper sheet with a round icon and a heading. */
@Composable
private fun Sheet(icon: ImageVector, title: String, badge: Brush, trailing: (@Composable () -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(28.dp)
    Column(Modifier.fillMaxWidth().clip(shape).background(Meadow.Paper).border(3.dp, Meadow.PaperEdge, shape).padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(44.dp).clip(CircleShape).background(badge), contentAlignment = Alignment.Center) { Icon(icon, null, tint = Oyla.Ink, modifier = Modifier.size(26.dp)) }
            Text(title, color = Oyla.Ink, fontSize = 22.sp, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            trailing?.invoke()
        }
        content()
    }
}

@Composable
private fun Note(text: String) = Text(text, color = Meadow.Line, fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.Bold)

@Composable
private fun Choice(label: String, on: Boolean, onClick: () -> Unit) {
    val face by animateColorAsState(if (on) Oyla.TealDeep else Color.White, label = "choice")
    Text(label, color = if (on) Color.White else Oyla.Ink, fontSize = 18.sp, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis,
        modifier = Modifier.clip(CircleShape).background(face).border(2.dp, if (on) Meadow.TealEdge else Meadow.PaperEdge, CircleShape)
            .clickable(role = Role.RadioButton, onClick = onClick).padding(horizontal = 18.dp, vertical = 11.dp))
}
