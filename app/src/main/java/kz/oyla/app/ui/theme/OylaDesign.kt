package kz.oyla.app.ui.theme

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * The specialist tablet's design language (mockups «Специалист»): navy ink on a light blue-grey page, teal for
 * skills and progress, coral for the one main action, soft white cards and springy motion.
 */
object Oyla {
    val Ink = Color(0xFF1E2A4A)
    val Muted = Color(0xFF56627E)
    val Page = Color(0xFFEEF3F8)
    val Card = Color(0xFFFFFFFF)
    val Line = Color(0xFFDFE6EF)
    val Soft = Color(0xFFF4F7FB)

    val Teal = Color(0xFF22C3C9)
    val TealDeep = Color(0xFF0B7C83)
    val TealDark = Color(0xFF075A60)
    val TealSoft = Color(0xFFE3F7F7)

    val Coral = Color(0xFFE0562F)
    val CoralShadow = Color(0xFFA63A1A)
    val CoralSoft = Color(0xFFFFE9E1)

    val Amber = Color(0xFFFFB648)
    val AmberSoft = Color(0xFFFFF3DC)
    val Violet = Color(0xFF8C7AE6)
    val VioletSoft = Color(0xFFEFEBFF)
    val Salmon = Color(0xFFFF8A65)

    /** 0–4 score ramp: from «не умеет» to «освоен». */
    val Score = listOf(Color(0xFFF9C9B8), Color(0xFFFFDF94), Color(0xFFA8E6E2), Color(0xFF4FC9CE), Color(0xFF11939B))
    fun scoreColor(score: Int?) = score?.let { Score[it.coerceIn(0, 4)] } ?: Color(0xFFE6EBF2)
    fun scoreInk(score: Int?) = if ((score ?: 0) >= 3) Color.White else Ink

    /** Help levels: on their own teal, prompted amber, hand over hand coral. */
    val HelpSelf = Teal
    val HelpPrompt = Amber
    val HelpHand = Salmon

    /**
     * Domain groups of the 14-petal flower: body (1–3) coral, speech (4, 5, 8, 9) amber, thinking (6, 7, 13, 14)
     * teal, people (10–12) violet.
     */
    /** Domain number 1–14 from its code («ABLLS_07» → 7). */
    fun domainNumber(code: String): Int = code.takeLastWhile { it.isDigit() }.toIntOrNull() ?: 0

    fun domainColor(code: String): Color = when (domainNumber(code)) {
        1, 2, 3 -> Salmon
        4, 5, 8, 9 -> Amber
        6, 7, 13, 14 -> Teal
        10, 11, 12 -> Violet
        else -> Teal
    }
    fun domainDeep(code: String): Color = when (domainNumber(code)) {
        1, 2, 3 -> Color(0xFFB23F1C)
        4, 5, 8, 9 -> Color(0xFF8A5A00)
        10, 11, 12 -> Color(0xFF5B46C2)
        else -> TealDeep
    }
    fun domainSoft(code: String): Color = when (domainNumber(code)) {
        1, 2, 3 -> CoralSoft
        4, 5, 8, 9 -> AmberSoft
        10, 11, 12 -> VioletSoft
        else -> TealSoft
    }

    /** Short names for chips and petals. */
    fun domainShort(code: String): String = DomainShort.getOrNull(domainNumber(code) - 1) ?: "Раздел ${domainNumber(code)}"
    private val DomainShort = listOf("Самообслуживание", "Крупная моторика", "Мелкая моторика", "Имитация", "Коммуникация", "Окружающий мир",
        "Сенсорика", "Понимание речи", "Активная речь", "Социальные навыки", "Эмоции", "Игра", "Академ. готовность", "Логика и счёт")

    /** Springy motion of the mockups: cubic-bezier(.34, 1.56, .64, 1) ≈ an underdamped spring. */
    fun <T> bouncy() = spring<T>(dampingRatio = 0.55f, stiffness = Spring.StiffnessMediumLow)
}

/**
 * The main action: a coral pill standing on its own darker shadow, pressed down when touched (no alpha layers,
 * so it draws correctly on Android 9).
 */
@Composable
fun PressableButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    color: Color = Oyla.Coral,
    shadow: Color = Oyla.CoralShadow,
    textColor: Color = Color.White,
    height: Dp = 60.dp,
    fontSize: TextUnit = 19.sp,
    depth: Dp = 6.dp,
    trailing: @Composable RowScope.() -> Unit = {}
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val drop by animateDpAsState(if (pressed && enabled) depth - 2.dp else 0.dp, label = "press")
    val face = if (enabled) color else Color(0xFFD5DCE6)
    val base = if (enabled) shadow else Color(0xFFB9C3D1)
    Box(modifier.height(height + depth).width(IntrinsicSize.Max)) {
        Box(Modifier.matchParentSize().padding(top = depth).clip(RoundedCornerShape(50)).background(base))
        Row(
            Modifier.fillMaxWidth().offset(y = drop).height(height).clip(RoundedCornerShape(50)).background(face)
                .clickable(interactionSource = interaction, indication = null, enabled = enabled, onClick = onClick)
                .padding(horizontal = 22.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally)
        ) {
            Text(text, color = if (enabled) textColor else Oyla.Muted, fontSize = fontSize, fontWeight = FontWeight.Black, maxLines = 1)
            trailing()
        }
    }
}

/** A white pill with a soft drop: the secondary action next to [PressableButton]. */
@Composable
fun SoftButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, height: Dp = 52.dp, color: Color = Oyla.Ink) =
    PressableButton(text, onClick, modifier, enabled, color = Color.White, shadow = Color(0xFFCBD5E1), textColor = color, height = height, fontSize = 17.sp, depth = 4.dp)

/** A small rounded label. */
@Composable
fun Chip(text: String, background: Color, color: Color, modifier: Modifier = Modifier, fontSize: TextUnit = 13.sp) {
    Text(text, color = color, fontSize = fontSize, fontWeight = FontWeight.ExtraBold, maxLines = 1,
        modifier = modifier.clip(RoundedCornerShape(50)).background(background).padding(horizontal = 10.dp, vertical = 4.dp))
}
