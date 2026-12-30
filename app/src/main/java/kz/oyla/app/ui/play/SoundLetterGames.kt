package kz.oyla.app.ui.play

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import kz.oyla.app.ui.session.ExerciseOptionUiModel
import kz.oyla.app.ui.session.ExerciseUiState
import kz.oyla.app.ui.session.ExerciseUiStatus
import kz.oyla.app.ui.session.hasLocalExerciseDrawable
import kotlin.math.ceil

/*
 * Sounds, letters and syllables (section 6 of docs/game-generation-contract.md). The geometry
 * objects are shared with the hint hand.
 */

private val ExerciseUiState.solvedOption: ExerciseOptionUiModel?
    get() = latestAnswer?.takeIf { it.isCorrect }?.let { answer -> exercise?.options?.byId(answer.selectedOptionId) }

/** [word] with the letters for which [accent] is true in [color]. */
private fun accented(word: String, color: Color, accent: (Int) -> Boolean) = buildAnnotatedString {
    word.forEachIndexed { i, letter -> if (accent(i)) withStyle(SpanStyle(color = color)) { append(letter) } else append(letter) }
}

/** A big button of a choice game; the right one turns golden, a wrong one shakes. */
@Composable
private fun AnswerButton(
    state: ExerciseUiState, option: ExerciseOptionUiModel, x: Float, y: Float, w: Float, h: Float,
    interactive: Boolean, specialistView: Boolean, onChoice: (String) -> Unit, content: @Composable (golden: Boolean) -> Unit
) {
    val answer = state.latestAnswer
    val solvedId = answer?.takeIf { it.isCorrect }?.selectedOptionId
    val golden = option.id == solvedId || (specialistView && option.id == state.exercise?.correctOptionId) || option.id == state.glowOptionId
    At(x.toInt(), y.toInt(), w.toInt(), h.toInt(), Modifier.wiggle(if (answer != null && !answer.isCorrect && answer.selectedOptionId == option.id) answer.attemptNumber else 0)) {
        ChunkyButton(
            onClick = { onChoice(option.id) },
            color = if (golden) Play.Sun else Color.White, lipColor = if (golden) Play.SunDeep else Color(0xFFB9C9E6),
            modifier = Modifier.fillMaxSize(), shape = RoundedCornerShape(44.u), depth = 10,
            enabled = interactive && solvedId == null, description = option.label
        ) { content(golden) }
    }
}

@Composable
private fun LetterButtons(state: ExerciseUiState, options: List<ExerciseOptionUiModel>, slots: Pair<Float, List<Point>>, interactive: Boolean, specialistView: Boolean, onChoice: (String) -> Unit) {
    val (side, corners) = slots
    options.forEachIndexed { i, option ->
        AnswerButton(state, option, corners[i].x, corners[i].y, side, side, interactive, specialistView, onChoice) { golden ->
            Text(option.label.uppercase(), color = if (golden) Color(0xFF7A4B00) else LetterInks[i % LetterInks.size],
                fontSize = (side * .62f).toInt().us, fontWeight = FontWeight.Black, maxLines = 1)
        }
    }
}

/* ---------- FIRST_SOUND ---------- */

object FirstSoundBoard {
    fun letters(count: Int): Pair<Float, List<Point>> =
        if (count <= 3) gridSlots(count, 680f, 270f, 540f, 250f, 36f, 240f) else gridSlots(count, 680f, 160f, 540f, 560f, 36f, 240f)
}

/** FIRST_SOUND: one big picture and a few letters — which sound does the word start with? */
@Composable
fun FirstSoundGame(
    state: ExerciseUiState, interactive: Boolean, specialistView: Boolean, mediaToken: String?, onChoice: (String) -> Unit, onSay: (String) -> Unit
) {
    val exercise = state.exercise ?: return
    val config = exercise.gameConfig
    val word = config?.word.orEmpty().trim()
    val options = rememberShuffled(state, exercise.options)
    val solved = state.solvedOption != null
    val hasPicture = config?.imageUrl != null || hasLocalExerciseDrawable(config?.imageAssetKey)
    Box(Modifier.fillMaxSize()) {
        At(110, 164, 470, 470, if (solved) Modifier.pulsing(1f, 1.04f, 1000) else Modifier) {
            PictureCard(Modifier.fillMaxSize(), radius = 60, lip = Color(0x338C5A1E)) {
                // Without its picture (older tablet) the word itself keeps the task solvable.
                if (hasPicture) ConfigPicture(exercise, mediaToken, Modifier.fillMaxSize().padding(38.u))
                else Text(word.uppercase(), color = Play.Ink, fontSize = fitLetters(word.length, 420f, 110).us, fontWeight = FontWeight.Black, maxLines = 1)
            }
        }
        if (word.isNotEmpty()) {
            At(510, 540, 120, 126) {
                ChunkyButton({ onSay(word.lowercase()) }, Play.Coral, Play.CoralDeep, Modifier.fillMaxSize(), CircleShape, depth = 6, enabled = !specialistView, description = "Послушать слово") {
                    SpeakerGlyph(Modifier.size(64.u))
                }
            }
            if (hasPicture && (solved || specialistView)) {
                At(40, 676, 610, 96) {
                    Box(Modifier.fillMaxSize().then(if (solved) Modifier.popIn("word") else Modifier), contentAlignment = Alignment.Center) {
                        Text(accented(word.uppercase(), Play.CoralDeep) { it == 0 }, color = Play.Ink, fontSize = fitLetters(word.length, 580f, 68).us, fontWeight = FontWeight.Black, maxLines = 1)
                    }
                }
            }
        }
        LetterButtons(state, options, FirstSoundBoard.letters(options.size), interactive, specialistView, onChoice)
        if (solved && !specialistView) StarBurst(state.sessionExerciseId ?: "first", Modifier.fillMaxSize())
    }
}

/* ---------- INSERT_LETTER ---------- */

object InsertLetterBoard {
    const val CELL_TOP = 230f
    const val CELL_GAP = 10f
    fun cellW(letters: Int): Float = minOf(130f, (1180f - (letters - 1) * CELL_GAP) / letters.coerceAtLeast(1))
    fun letters(count: Int): Pair<Float, List<Point>> = gridSlots(count, 140f, 530f, 1000f, 190f, 50f, 180f)
}

/** INSERT_LETTER: a word with an empty cell; pick the letter that belongs there. */
@Composable
fun InsertLetterGame(state: ExerciseUiState, interactive: Boolean, specialistView: Boolean, onChoice: (String) -> Unit) {
    val exercise = state.exercise ?: return
    val word = exercise.gameConfig?.word.orEmpty().trim().uppercase()
    val gap = insertLetterGap(word, exercise.gameConfig?.operandA)
    val options = rememberShuffled(state, exercise.options)
    val solved = state.solvedOption != null
    val w = InsertLetterBoard.cellW(word.length)
    val font = (w * .74f).toInt()
    Box(Modifier.fillMaxSize()) {
        Row(Modifier.offset(0.u, InsertLetterBoard.CELL_TOP.u).size(1280.u, (w * 1.25f).u), horizontalArrangement = Arrangement.spacedBy(InsertLetterBoard.CELL_GAP.u, Alignment.CenterHorizontally)) {
            word.forEachIndexed { i, letter ->
                val shape = RoundedCornerShape((w * .22f).u)
                if (i == gap && !solved) {
                    Box(Modifier.size(w.u, (w * 1.25f).u).pulsing(1f, 1.05f), contentAlignment = Alignment.Center) {
                        Canvas(Modifier.fillMaxSize()) {
                            val line = size.width * .06f
                            drawRoundRect(Color(0xFFFFF1B8), cornerRadius = CornerRadius(size.width * .22f))
                            drawRoundRect(Play.CoralDeep, Offset(line / 2f, line / 2f), Size(size.width - line, size.height - line), CornerRadius(size.width * .2f),
                                style = Stroke(line, pathEffect = PathEffect.dashPathEffect(floatArrayOf(line * 3f, line * 2f))))
                        }
                        if (specialistView) Text(letter.toString(), color = Color(0xFFCBA25C), fontSize = font.us, fontWeight = FontWeight.Black)
                    }
                } else {
                    Box(
                        Modifier.size(w.u, (w * 1.25f).u).then(if (i == gap) Modifier.popIn("gap") else Modifier)
                            .clip(shape).background(if (i == gap) Play.Grass else Color.White),
                        contentAlignment = Alignment.Center
                    ) { Text(letter.toString(), color = if (i == gap) Color.White else Play.Ink, fontSize = font.us, fontWeight = FontWeight.Black) }
                }
            }
        }
        LetterButtons(state, options, InsertLetterBoard.letters(options.size), interactive, specialistView, onChoice)
        if (solved && !specialistView) StarBurst(state.sessionExerciseId ?: "insert", Modifier.fillMaxSize())
    }
}

/* ---------- SPLIT_CHOICE ---------- */

object SplitChoiceBoard {
    const val LEFT = 310f
    const val WIDTH = 660f
    private const val TOP = 330f
    private const val GAP = 20f
    fun height(count: Int): Float = minOf(132f, (440f - (count - 1) * GAP) / count.coerceAtLeast(1))
    fun y(i: Int, count: Int): Float = TOP + i * (height(count) + GAP)
}

/** SPLIT_CHOICE: the word and a few ways to cut it; pick the right one. */
@Composable
fun SplitChoiceGame(state: ExerciseUiState, interactive: Boolean, specialistView: Boolean, onChoice: (String) -> Unit) {
    val exercise = state.exercise ?: return
    val word = exercise.gameConfig?.word.orEmpty().trim().uppercase()
    val options = rememberShuffled(state, exercise.options)
    val h = SplitChoiceBoard.height(options.size)
    val font = minOf((h * .6f).toInt(), fitLetters(options.maxOfOrNull { it.label.length } ?: 1, SplitChoiceBoard.WIDTH - 60f, 80))
    Box(Modifier.fillMaxSize()) {
        At(140, 168, 1000, 140) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(word, color = Play.Ink, fontSize = fitLetters(word.length, 980f, 110).us, fontWeight = FontWeight.Black, maxLines = 1)
            }
        }
        options.forEachIndexed { i, option ->
            AnswerButton(state, option, SplitChoiceBoard.LEFT, SplitChoiceBoard.y(i, options.size), SplitChoiceBoard.WIDTH, h, interactive, specialistView, onChoice) { golden ->
                val label = option.label.uppercase()
                Text(accented(label, Play.CoralDeep) { label[it] == '-' }, color = if (golden) Color(0xFF7A4B00) else Play.BlueDeep,
                    fontSize = font.us, fontWeight = FontWeight.Black, maxLines = 1)
            }
        }
        if (state.solvedOption != null && !specialistView) StarBurst(state.sessionExerciseId ?: "split", Modifier.fillMaxSize())
    }
}

/* ---------- SPLIT_WORD ---------- */

/** Letters of a word with room between them; after every cut the rest moves [cutRoom] further away. */
data class SplitWordLayout(val letters: Int, val letterW: Float, val cuts: Set<Int>) {
    companion object {
        const val TOP = 330f
        /** Long words stand closer together, so that their letters stay big. */
        fun gap(letters: Int): Float = if (letters > 6) 40f else 64f
        fun cutRoom(letters: Int): Float = if (letters > 6) 44f else 56f
    }
    val gap: Float get() = gap(letters)
    val cutRoom: Float get() = cutRoom(letters)
    /** The dash of a cut, with air on both sides. */
    val dashW: Float get() = minOf(76f, gap + cutRoom - 24f)
    val letterH: Float get() = letterW * 1.25f
    private val left: Float get() = 640f - (letters * letterW + (letters - 1) * gap + cuts.size * cutRoom) / 2f
    fun x(i: Int): Float = left + i * (letterW + gap) + cuts.count { it < i } * cutRoom
    /** Middle of the gap after letter [letter]. */
    fun gapCenter(letter: Int): Float = (x(letter) + letterW + x(letter + 1)) / 2f
}

/** The letters are sized for the fully cut word, so they never change size on the way. */
fun splitWordLayout(letters: Int, targets: Int, cuts: Set<Int>): SplitWordLayout {
    val n = letters.coerceAtLeast(1)
    val room = 1200f - (n - 1) * SplitWordLayout.gap(n) - maxOf(targets, cuts.size) * SplitWordLayout.cutRoom(n)
    return SplitWordLayout(n, (room / n).coerceIn(24f, 150f), cuts)
}

/** SPLIT_WORD: tap between the letters to cut the word into syllables; the pieces move apart. */
@Composable
fun SplitWordGame(state: ExerciseUiState, interactive: Boolean, specialistView: Boolean, onMove: (String, String?) -> Unit) {
    val exercise = state.exercise ?: return
    val word = exercise.gameConfig?.word.orEmpty().trim().uppercase()
    if (word.isEmpty()) return
    val gaps = remember(exercise.options, word) { wordGaps(exercise.options, word.length) }
    val targets = gaps.map { it.option }.filter { it.isTarget == true }
    val cutLocal = remember(state.sessionExerciseId) { mutableStateListOf<String>() }
    val cutIds = doneIds(state, cutLocal)
    val cuts = gaps.filter { it.option.id in cutIds }.map { it.letter }.toSet()
    val wrong = remember(state.sessionExerciseId) { mutableStateMapOf<String, Int>() }
    val done = allDone(targets, cutIds)
    val layout = splitWordLayout(word.length, targets.size, cuts)
    val pieces = splitPieces(word.length, cuts)
    val wrongAt = gaps.associate { it.letter to (wrong[it.option.id] ?: 0) }
    val top = SplitWordLayout.TOP
    Box(Modifier.fillMaxSize()) {
        word.forEachIndexed { i, letter ->
            val x by animateFloatAsState(layout.x(i), spring(dampingRatio = .55f, stiffness = Spring.StiffnessLow), label = "letter")
            // Both neighbours of a wrong gap shake: they do not want to part.
            Box(Modifier.offset(x.u, top.u).size(layout.letterW.u, layout.letterH.u).wiggle((wrongAt[i] ?: 0) + (wrongAt[i - 1] ?: 0))) {
                PictureCard(Modifier.fillMaxSize(), radius = (layout.letterW * .24f).toInt(), lip = Color(0x338C5A1E)) {
                    Text(letter.toString(), color = if (cuts.isEmpty()) Play.Ink else LetterInks[pieces[i] % LetterInks.size],
                        fontSize = (layout.letterW * .74f).toInt().us, fontWeight = FontWeight.Black)
                }
            }
        }
        gaps.forEach { gap ->
            val id = gap.option.id
            val center = layout.gapCenter(gap.letter)
            val isCut = gap.letter in cuts
            // The touch area reaches to the middle of both letters.
            val touchW = layout.gap + layout.letterW
            Box(
                Modifier.offset((center - touchW / 2f).u, (top - 70f).u).size(touchW.u, (layout.letterH + 140f).u)
                    .semantics { contentDescription = gap.option.label }
                    .clickable(interactionSource = null, indication = null, enabled = interactive && !isCut && !done, role = Role.Button) {
                        onMove(id, null)
                        if (targetAccepted(gap.option, cutIds)) cutLocal += id else wrong[id] = (wrong[id] ?: 0) + 1
                    },
                contentAlignment = Alignment.Center
            ) {
                if (isCut) {
                    Box(Modifier.popIn(id).size(layout.dashW.u, 22.u).clip(RoundedCornerShape(50)).background(Play.CoralDeep))
                } else if (!done) {
                    val mark = if (specialistView && gap.option.isTarget == true) Play.Grass else Color(0xFFC98A5B)
                    Canvas(Modifier.size(12.u, (layout.letterH + 60f).u)) {
                        drawLine(mark, Offset(size.width / 2f, 0f), Offset(size.width / 2f, size.height), size.width * .6f, StrokeCap.Round,
                            PathEffect.dashPathEffect(floatArrayOf(size.width * 1.4f, size.width * 1.8f)))
                    }
                }
            }
        }
        if (done && !specialistView) StarBurst(state.sessionExerciseId ?: "cut", Modifier.fillMaxSize())
    }
}

/* ---------- FIND_WORDS ---------- */

/** Equal word cards: their size and top-left corners. */
data class WordBoard(val w: Float, val h: Float, val corners: List<Point>)

fun findWordsBoard(count: Int): WordBoard {
    val left = 230f; val top = 168f; val width = 1010f; val height = 596f; val gap = 24f
    val cols = when { count <= 3 -> 1; count <= 8 -> 2; else -> 3 }
    val rows = ceil(count / cols.toFloat()).toInt().coerceAtLeast(1)
    val w = minOf(480f, (width - (cols - 1) * gap) / cols)
    val h = minOf(150f, (height - (rows - 1) * gap) / rows)
    val y0 = top + (height - rows * h - (rows - 1) * gap) / 2f
    return WordBoard(w, h, List(count) { i ->
        val row = i / cols
        val inRow = minOf(cols, count - row * cols)
        Point(left + (width - inRow * w - (inRow - 1) * gap) / 2f + (i % cols) * (w + gap), y0 + row * (h + gap))
    })
}

/** FIND_WORDS: circle every word that has the letter. */
@Composable
fun FindWordsGame(state: ExerciseUiState, interactive: Boolean, specialistView: Boolean, onMove: (String, String?) -> Unit) {
    val exercise = state.exercise ?: return
    val letter = exercise.gameConfig?.sound.orEmpty().trim()
    val words = rememberShuffled(state, exercise.options)
    val foundLocal = remember(state.sessionExerciseId) { mutableStateListOf<String>() }
    val found = doneIds(state, foundLocal)
    val wrong = remember(state.sessionExerciseId) { mutableStateMapOf<String, Int>() }
    val done = allDone(words.filter { it.isTarget == true }, found)
    val board = findWordsBoard(words.size)
    val font = fitLetters(words.maxOfOrNull { it.label.length } ?: 1, board.w - 70f, 60, ratio = .66f)
    Box(Modifier.fillMaxSize()) {
        if (letter.isNotEmpty()) {
            At(40, 380, 160, 170, Modifier.pulsing(1f, 1.05f)) {
                PictureCard(Modifier.fillMaxSize(), radius = 48, face = Play.Coral, lip = Play.CoralDeep) {
                    Text(letter.uppercase(), color = Color.White, fontSize = fitLetters(letter.length, 140f, 110).us, fontWeight = FontWeight.Black, maxLines = 1)
                }
            }
        }
        words.forEachIndexed { i, word ->
            val isFound = word.id in found
            val ring by animateFloatAsState(if (isFound) 1f else 0f, tween(600, easing = FastOutSlowInEasing), label = "ring")
            At(board.corners[i].x.toInt(), board.corners[i].y.toInt(), board.w.toInt(), board.h.toInt(), Modifier.wiggle(wrong[word.id] ?: 0)) {
                PictureCard(
                    Modifier.fillMaxSize().semantics { contentDescription = word.label }
                        .clickable(interactionSource = null, indication = null, enabled = interactive && !isFound && !done, role = Role.Button) {
                            onMove(word.id, null)
                            if (targetAccepted(word, found)) foundLocal += word.id else wrong[word.id] = (wrong[word.id] ?: 0) + 1
                        },
                    radius = 36, lip = Color(0x33305A4A),
                    face = if (specialistView && word.isTarget == true && !isFound) Color(0xFFE3F7EA) else Color.White
                ) {
                    Text(accented(word.label, Play.GrassDeep) { isFound && word.label[it].toString().equals(letter, ignoreCase = true) },
                        color = Play.Ink, fontSize = font.us, fontWeight = FontWeight.Black, maxLines = 1)
                    // The word gets circled like with a pencil.
                    if (ring > 0f) Canvas(Modifier.fillMaxSize().padding(10.u)) {
                        drawArc(Play.Grass, -100f, 360f * ring, false, style = Stroke(size.height * .08f, cap = StrokeCap.Round))
                    }
                }
                if (isFound && !specialistView) StarBurst(word.id, Modifier.fillMaxSize())
            }
        }
        if (done && !specialistView) StarBurst(state.sessionExerciseId ?: "find", Modifier.fillMaxSize())
    }
}

/* ---------- SORT_LETTERS ---------- */

private val BasketFaces = listOf(Color(0xFF3E8EDE), Color(0xFFE5703D), Color(0xFF2E9E5B), Color(0xFF8A5CD6))

/** Word chips on top, baskets with their letters below. */
data class SortLettersBoard(val words: Int, val baskets: Int) {
    companion object {
        const val BASKET_TOP = 462f
        const val BASKET_H = 312f
        private const val CHIP_TOP = 168f
        private const val CHIP_AREA = 262f
        private const val GAP = 20f
        private const val HEAD = 104f
    }
    private val cols = when { words <= 4 -> words.coerceAtLeast(1); words <= 6 -> 3; words <= 8 -> 4; else -> 5 }
    private val rows = ceil(words / cols.toFloat()).toInt().coerceAtLeast(1)
    val chipW = minOf(300f, (1200f - (cols - 1) * GAP) / cols)
    val chipH = minOf(110f, (CHIP_AREA - (rows - 1) * GAP) / rows)
    val basketW = minOf(440f, (1200f - (baskets - 1) * GAP) / baskets.coerceAtLeast(1))
    val placedW = minOf(chipW, basketW - 32f)
    fun chipHome(i: Int): Offset {
        val row = i / cols
        val inRow = minOf(cols, words - row * cols)
        val y0 = CHIP_TOP + (CHIP_AREA - rows * chipH - (rows - 1) * GAP) / 2f
        return Offset(640f - (inRow * chipW + (inRow - 1) * GAP) / 2f + (i % cols) * (chipW + GAP), y0 + row * (chipH + GAP))
    }
    fun basketX(i: Int): Float = 640f - (baskets * basketW + (baskets - 1) * GAP) / 2f + i * (basketW + GAP)
    /** Words lie in the basket one under another; [inBasket] is how many it takes in the end. */
    fun placedH(inBasket: Int): Float = minOf(60f, (BASKET_H - HEAD - 16f) / inBasket.coerceAtLeast(1) - 8f).coerceAtLeast(10f)
    fun placed(basket: Int, place: Int, inBasket: Int): Offset =
        Offset(basketX(basket) + (basketW - placedW) / 2f, BASKET_TOP + HEAD + place * (placedH(inBasket) + 8f))
    fun basketAt(p: Offset): Int = (0 until baskets).firstOrNull { p.y > BASKET_TOP - 40f && p.x in (basketX(it) - GAP / 2f)..(basketX(it) + basketW + GAP / 2f) } ?: -1
}

fun sortLettersBoard(words: Int, baskets: Int) = SortLettersBoard(words, baskets)

/** SORT_LETTERS: drag every word into the basket of its highlighted letter. */
@Composable
fun SortLettersGame(state: ExerciseUiState, interactive: Boolean, specialistView: Boolean, onMove: (String, String?) -> Unit) {
    val exercise = state.exercise ?: return
    val baskets = exercise.gameConfig?.groupLabels.orEmpty().distinct()
    val words = rememberShuffled(state, exercise.options)
    val places = remember(exercise.options) { basketPlaces(exercise.options) }
    val placedLocal = remember(state.sessionExerciseId) { mutableStateListOf<String>() }
    val placed = doneIds(state, placedLocal)
    val shake = remember(state.sessionExerciseId) { mutableStateMapOf<String, Int>() }
    val done = allDone(words, placed)
    val board = sortLettersBoard(words.size, baskets.size)
    val longest = words.maxOfOrNull { it.label.length } ?: 1
    Box(Modifier.fillMaxSize()) {
        baskets.forEachIndexed { i, letter ->
            val face = BasketFaces[i % BasketFaces.size]
            At(board.basketX(i).toInt(), SortLettersBoard.BASKET_TOP.toInt(), board.basketW.toInt(), SortLettersBoard.BASKET_H.toInt()) {
                Box(Modifier.fillMaxSize().clip(RoundedCornerShape(40.u)).background(Color.White).border(10.u, face, RoundedCornerShape(40.u)).semantics { contentDescription = "корзина $letter" })
                Box(Modifier.size(board.basketW.u, 96.u).clip(RoundedCornerShape(40.u)).background(face), contentAlignment = Alignment.Center) {
                    Text(letter.uppercase(), color = Color.White, fontSize = 76.us, fontWeight = FontWeight.Black, maxLines = 1)
                }
            }
        }
        words.forEachIndexed { i, word ->
            val basket = baskets.indexOf(word.groupKey)
            val inPlace = word.id in placed && basket >= 0
            val inBasket = words.count { it.groupKey == word.groupKey }
            val placedH = board.placedH(inBasket)
            DraggablePiece(
                key = "${state.sessionExerciseId}-${word.id}",
                home = board.chipHome(i), side = board.chipH, width = board.chipW,
                settled = if (inPlace) board.placed(basket, places[word.id] ?: 0, inBasket) else null,
                settledSide = placedH, settledWidth = board.placedW,
                enabled = interactive && !inPlace && !done,
                shake = shake[word.id] ?: 0,
                description = word.label,
                onDrop = { center ->
                    baskets.getOrNull(board.basketAt(center))?.let { letter ->
                        onMove(word.id, letter)
                        if (sortLettersAccepted(word, letter, baskets, placed)) placedLocal += word.id
                        else shake[word.id] = (shake[word.id] ?: 0) + 1
                    }
                }
            ) { dragging ->
                Box(
                    Modifier.fillMaxSize().clip(RoundedCornerShape(if (inPlace) 18.u else 32.u)).background(if (inPlace) Color(0xFFFFF4DB) else Color.White)
                        .border(if (dragging) 6.u else 3.u, when {
                            dragging -> Play.Sun
                            specialistView && basket >= 0 -> BasketFaces[basket % BasketFaces.size]
                            else -> Color(0x33503C78)
                        }, RoundedCornerShape(if (inPlace) 18.u else 32.u)),
                    contentAlignment = Alignment.Center
                ) {
                    val font = if (inPlace) minOf((placedH * .66f).toInt(), fitLetters(longest, board.placedW - 24f, 40, .66f)) else fitLetters(longest, board.chipW - 36f, 58, .66f)
                    Text(accented(word.label, Play.CoralDeep) { it == word.sequenceIndex }, color = Play.Ink, fontSize = font.us, fontWeight = FontWeight.Black, maxLines = 1)
                }
                if (inPlace && !specialistView) StarBurst(word.id, Modifier.fillMaxSize())
            }
        }
        if (done && !specialistView) StarBurst(state.sessionExerciseId ?: "letters", Modifier.fillMaxSize())
    }
}

/* ---------- SAY_WORD ---------- */

/** SAY_WORD: Ойлик asks for a word; the child says it aloud and the specialist marks it on the pult. */
@Composable
fun SayWordGame(state: ExerciseUiState, specialistView: Boolean, onListen: () -> Unit) {
    val exercise = state.exercise ?: return
    val config = exercise.gameConfig
    val sound = config?.sound?.trim()?.takeIf { it.isNotEmpty() }
    val syllables = config?.operandA?.takeIf { it > 0 && sound == null }?.coerceAtMost(6)
    val text = exercise.instructionText.ifBlank { sayWordPrompt(syllables, sound) }
    val completed = state.exerciseStatus == ExerciseUiStatus.COMPLETED
    Box(Modifier.fillMaxSize()) {
        At(50, 230, 430, 430, Modifier.floating(amplitude = 14f, periodMs = 2600)) {
            Mascot(Modifier.fillMaxSize(), mood = when {
                completed -> MascotMood.HAPPY
                state.exerciseStatus == ExerciseUiStatus.SHOWN -> MascotMood.TALKING
                else -> MascotMood.NORMAL
            }, waving = true)
        }
        At(510, 160, 710, 480) {
            PictureCard(Modifier.fillMaxSize(), radius = 64, lip = Color(0x338C5A1E)) {
                Box(Modifier.fillMaxSize().padding(40.u), contentAlignment = Alignment.TopCenter) {
                    Text(text, color = Play.Ink, fontSize = (if (text.length > 44) 44 else 54).us, lineHeight = (if (text.length > 44) 52 else 64).us,
                        fontWeight = FontWeight.Black, textAlign = TextAlign.Center, maxLines = 4)
                }
            }
        }
        // As many blocks as syllables, or the letter to use.
        if (syllables != null) {
            Row(Modifier.offset(510.u, 450.u).size(710.u, 140.u), horizontalArrangement = Arrangement.spacedBy(18.u, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
                repeat(syllables) { i ->
                    Box(Modifier.size(94.u).floating(amplitude = 10f, periodMs = 1800, delayMs = i * 300).clip(RoundedCornerShape(28.u)).background(LetterInks[i % LetterInks.size]))
                }
            }
        } else if (sound != null) {
            At(790, 430, 150, 160, Modifier.pulsing(1f, 1.06f)) {
                PictureCard(Modifier.fillMaxSize(), radius = 44, face = Play.Coral, lip = Play.CoralDeep) {
                    Text(sound.uppercase(), color = Color.White, fontSize = fitLetters(sound.length, 130f, 104).us, fontWeight = FontWeight.Black, maxLines = 1)
                }
            }
        }
        At(1120, 560, 116, 122) {
            ChunkyButton(onListen, Play.Coral, Play.CoralDeep, Modifier.fillMaxSize(), CircleShape, depth = 6, enabled = !specialistView, description = "Послушать задание ещё раз") {
                SpeakerGlyph(Modifier.size(60.u))
            }
        }
        if (state.exerciseStatus == ExerciseUiStatus.RUNNING) {
            Box(Modifier.offset(510.u, 692.u).size(710.u, 80.u), contentAlignment = Alignment.Center) { Pill("Скажи вслух!", size = 40) }
        }
    }
}
