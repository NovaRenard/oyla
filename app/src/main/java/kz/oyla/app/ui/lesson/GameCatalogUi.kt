package kz.oyla.app.ui.lesson

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kz.oyla.app.data.remote.dto.DeviceGame

/** Short, child-friendly name of each game type, shown on cards, tiles and the step strip. */
internal fun gameLabel(type: String) = when (type) {
    "SINGLE_CHOICE" -> "Выбор"
    "ODD_ONE" -> "Лишнее"
    "REMEMBER" -> "Запомни"
    "MEMORY" -> "Пары"
    "SORT" -> "Разложи"
    "WORD_BUILD" -> "Слово"
    "MAZE" -> "Лабиринт"
    "WHITEBOARD" -> "Рисуем"
    "POP" -> "Шарики"
    "SYLLABLES" -> "Барабан"
    "SHADOW" -> "Тени"
    "COUNT" -> "Счёт"
    "MATH" -> "Примеры"
    "PAIRS" -> "Пары-счёт"
    "PARTS" -> "По частям"
    "TYPE_WORD" -> "Напечатай"
    "PHONETICS" -> "Звуки"
    "LABEL_SCENE" -> "Подпиши"
    "BASKET" -> "Корзинка"
    "CATEGORY_HOUSE" -> "Домик"
    "MISSING" -> "Что пропало"
    "PARKING" -> "Парковка"
    "ARROWS" -> "Стрелки"
    "HEIGHTS" -> "Кто выше?"
    "CLOCK" -> "Который час?"
    "SEQUENCE" -> "По порядку"
    "DIRECTIONS" -> "Куда едет машина?"
    "GRID_MATH" -> "Сложи узоры"
    "FIRST_SOUND" -> "Первый звук"
    "INSERT_LETTER" -> "Вставь букву"
    "SPLIT_CHOICE" -> "Где слоги?"
    "SPLIT_WORD" -> "Раздели слово"
    "FIND_WORDS" -> "Найди слова"
    "SORT_LETTERS" -> "Буквы по корзинам"
    "SAY_WORD" -> "Придумай слово"
    "TOWERS" -> "Собери башенки"
    else -> "Игра"
}

internal fun gameColor(type: String) = when (type) {
    "SINGLE_CHOICE", "ODD_ONE", "HEIGHTS", "DIRECTIONS" -> Color(0xFF4C9BFF)
    "REMEMBER", "MEMORY", "PARTS", "MISSING", "SEQUENCE" -> Color(0xFF9B6BFF)
    "SORT", "SHADOW", "BASKET", "CATEGORY_HOUSE", "PARKING" -> Color(0xFF2EBD8C)
    "WORD_BUILD", "SYLLABLES", "TYPE_WORD", "PHONETICS", "LABEL_SCENE",
    "FIRST_SOUND", "INSERT_LETTER", "SPLIT_CHOICE", "SPLIT_WORD", "FIND_WORDS", "SORT_LETTERS", "SAY_WORD" -> Color(0xFFE8703F)
    "MAZE", "WHITEBOARD", "ARROWS" -> Color(0xFFE8558A)
    "POP", "COUNT", "MATH", "PAIRS", "CLOCK", "GRID_MATH", "TOWERS" -> Color(0xFFE58A00)
    else -> Color(0xFF7A8CFF)
}

/** Palette sections of the lesson builder, by the skill a game trains. */
internal val GameGroups: List<Pair<String, List<String>>> = listOf(
    "Внимание и выбор" to listOf("SINGLE_CHOICE", "ODD_ONE", "SHADOW", "MISSING", "ARROWS", "HEIGHTS", "DIRECTIONS"),
    "Память" to listOf("REMEMBER", "MEMORY", "PARTS", "SEQUENCE"),
    "Речь и чтение" to listOf(
        "FIRST_SOUND", "PHONETICS", "SYLLABLES", "SPLIT_CHOICE", "SPLIT_WORD", "WORD_BUILD", "TYPE_WORD", "LABEL_SCENE",
        "INSERT_LETTER", "FIND_WORDS", "SORT_LETTERS", "SAY_WORD"
    ),
    "Счёт" to listOf("COUNT", "TOWERS", "MATH", "PAIRS", "CLOCK", "GRID_MATH", "POP"),
    "Руки: перетащить, провести, нарисовать" to listOf("SORT", "BASKET", "CATEGORY_HOUSE", "PARKING", "MAZE", "WHITEBOARD")
)

/**
 * Builder tiles for one group: every generated game is a tile; when a type has several, each keeps its own
 * title. Hand-made exercises follow under their titles.
 */
internal fun tilesFor(games: List<DeviceGame>, types: List<String>, generated: Boolean = true): List<Pair<DeviceGame, String>> {
    val inGroup = games.filter { it.activityType in types && it.generated == generated }.sortedWith(compareBy<DeviceGame>({ types.indexOf(it.activityType) }, { !it.generated }, { it.title }))
    return inGroup.map { game ->
        val sameType = inGroup.count { it.activityType == game.activityType && it.generated == game.generated }
        game to if (game.generated && sameType == 1) gameLabel(game.activityType) else game.title
    }
}

/** Stroke icon of a game type, drawn from 24×24 SVG path data. */
private val IconPaths = mapOf(
    "SINGLE_CHOICE" to "M4 4h7v7H4zM13 4h7v7h-7zM4 13h7v7H4zM13 13h7v7h-7z",
    "ODD_ONE" to "M4 7a3 3 0 1 0 6 0a3 3 0 1 0-6 0M14 4h6v6h-6zM4 14h6v6H4zM14 14h6v6h-6z",
    "SHADOW" to "M12 3a6 6 0 1 0 0 12a6 6 0 1 0 0-12M6 21h12",
    "MISSING" to "M4 4h7v7H4zM13 13h7v7h-7zM13 4h7v7h-7",
    "ARROWS" to "M4 12h14M14 7l5 5-5 5",
    "HEIGHTS" to "M3 21h18M6 21v-6M12 21V5M18 21v-10",
    "DIRECTIONS" to "M12 3a9 9 0 1 0 0 18a9 9 0 1 0 0-18M12 7l3 8-3-2-3 2z",
    "SEQUENCE" to "M3 9h5v6H3zM16 9h5v6h-5zM9.5 12h5M12.5 10l2 2-2 2",
    "CLOCK" to "M12 3a9 9 0 1 0 0 18a9 9 0 1 0 0-18M12 7v5l3 2",
    "GRID_MATH" to "M3 4h7v7H3zM3 7.5h7M6.5 4v7M14 13h7v7h-7zM14 16.5h7M17.5 13v7M14 7.5h7M17.5 4v7M3 16.5h7",
    "REMEMBER" to "M2 12s4-7 10-7 10 7 10 7-4 7-10 7S2 12 2 12zM12 9a3 3 0 1 0 0 6a3 3 0 1 0 0-6",
    "MEMORY" to "M4 5h7v9H4zM13 10h7v9h-7z",
    "PARTS" to "M4 4h7v4a2 2 0 1 0 0 4v4H4zM13 4h7v16h-7v-5a2 2 0 1 0 0-4z",
    "WORD_BUILD" to "M4 7h16M4 12h10M4 17h6",
    "SYLLABLES" to "M5 8c0-2 14-2 14 0v8c0 2-14 2-14 0zM5 8c0 2 14 2 14 0",
    "PHONETICS" to "M3 12h2l2-6 4 12 3-9 2 3h5",
    "TYPE_WORD" to "M3 6h18v12H3zM7 10h1M11 10h1M15 10h1M8 14h8",
    "LABEL_SCENE" to "M3 12l9-9h8v8l-9 9zM16 8h.01",
    "COUNT" to "M7 7h.01M12 7h.01M17 7h.01M7 12h.01M12 12h.01M17 12h.01M7 17h.01M12 17h.01",
    "MATH" to "M5 8h6M8 5v6M14 8h5M5 16h6M14 15h5M14 18h5",
    "PAIRS" to "M6 6h5v5H6zM13 13h5v5h-5zM11 8.5h5M8 13v5",
    "POP" to "M12 3a5 6 0 1 0 0 12a5 6 0 1 0 0-12M12 15l-1 6",
    "SORT" to "M4 6h7M4 12h7M4 18h7M18 5v14M15 16l3 3 3-3",
    "BASKET" to "M3 10h18l-2 10H5zM7 10l3-6M17 10l-3-6",
    "CATEGORY_HOUSE" to "M4 11l8-7 8 7v9H4zM10 20v-6h4v6",
    "PARKING" to "M5 16v-5l2-5h10l2 5v5zM5 16v2M19 16v2M8 13h.01M16 13h.01",
    "MAZE" to "M4 4h16v16H4zM8 4v8h4M16 8v12M8 16h4",
    "FIRST_SOUND" to "M4 9h3l5-4v14l-5-4H4zM16 9c1.5 1.8 1.5 4.2 0 6M19 6.5c3 3.3 3 7.7 0 11",
    "INSERT_LETTER" to "M3 7h5v10H3zM16 7h5v10h-5zM12 5v8M9.5 10.5l2.5 2.5 2.5-2.5M10 17h4",
    "SPLIT_CHOICE" to "M4 6h5M12 6h8M4 12h8M15 12h5M4 18h3M10 18h4M17 18h3",
    "SPLIT_WORD" to "M3 8h6v8H3zM15 8h6v8h-6zM12 4v3M12 10.5v3M12 17v3",
    "FIND_WORDS" to "M10 4a6 6 0 1 0 0 12a6 6 0 1 0 0-12M14.5 14.5L20 20M7.5 10h5",
    "SORT_LETTERS" to "M3 13h7l-1 7H4zM14 13h7l-1 7h-5zM6.5 4v6M4.5 8l2 2 2-2M17.5 4v6M15.5 8l2 2 2-2",
    "SAY_WORD" to "M4 5h16v11h-8l-4 4v-4H4zM8 10.5h8",
    "TOWERS" to "M3 21h18M4 15h6v6H4zM14 15h6v6h-6zM14 9h6v6h-6zM14 3h6v6h-6z",
    "WHITEBOARD" to "M4 20l4-1 11-11-3-3L5 16zM14 6l3 3"
)

private val iconCache = mutableMapOf<Pair<String, Color>, ImageVector>()

private fun gameIcon(type: String, tint: Color): ImageVector = iconCache.getOrPut(type to tint) {
    val dots = type == "COUNT" || type == "PARKING" || type == "LABEL_SCENE"
    ImageVector.Builder(name = type, defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
        .addPath(
            pathData = addPathNodes(IconPaths[type] ?: IconPaths.getValue("SINGLE_CHOICE")),
            fill = null, stroke = SolidColor(tint), strokeLineWidth = if (dots) 3f else 2f,
            strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round
        ).build()
}

/** Coloured rounded square with the white stroke icon of a game type. */
@Composable
internal fun GameBadge(type: String, size: Dp = 36.dp, iconSize: Dp = 20.dp, background: Color = gameColor(type), tint: Color = Color.White) {
    Box(Modifier.size(size).clip(RoundedCornerShape(size * 0.28f)).background(background), contentAlignment = Alignment.Center) {
        Image(gameIcon(type, tint), contentDescription = null, modifier = Modifier.size(iconSize))
    }
}
