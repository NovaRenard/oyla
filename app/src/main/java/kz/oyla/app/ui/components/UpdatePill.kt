package kz.oyla.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kz.oyla.app.data.update.AppUpdater
import kz.oyla.app.ui.theme.Oyla

/**
 * Stands on the screens where nobody is playing. Looks for a new version every hour, downloads it quietly
 * and appears only when it can be installed at once.
 */
@Composable
fun UpdatePill(modifier: Modifier = Modifier, forAdults: Boolean = false) {
    val context = LocalContext.current
    val state by AppUpdater.state.collectAsState()
    LaunchedEffect(Unit) { while (true) { AppUpdater.check(context); delay(60 * 60_000L) } }
    val release = state.release
    if (state.file == null || release == null) return
    Row(
        modifier.heightIn(min = 52.dp).clip(CircleShape).background(Color(0xFFFFF8E8)).border(3.dp, Color(0xFF3E8589), CircleShape)
            .clickable(enabled = !state.installing, role = Role.Button) { AppUpdater.install(context) }.padding(horizontal = 18.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(Icons.Rounded.SystemUpdate, null, tint = Oyla.TealDeep, modifier = Modifier.size(26.dp))
        Text(
            when { state.installing -> "Готовим установку…"; state.error != null -> state.error!!; forAdults -> "Для взрослых: обновить Ойлу"; else -> "Обновить Ойлу до ${release.versionName}" },
            color = Oyla.Ink, fontSize = 17.sp, lineHeight = 21.sp, fontWeight = FontWeight.Black
        )
    }
}
