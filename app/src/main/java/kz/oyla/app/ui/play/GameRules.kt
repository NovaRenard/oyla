package kz.oyla.app.ui.play

import kz.oyla.app.data.remote.dto.BasketNeedDto
import kz.oyla.app.ui.session.ExerciseOptionUiModel
import kotlin.math.ceil
import kotlin.math.sqrt
import kotlin.random.Random

/*
 * Pure rules of the generated games (no Compose). The tablet judges every move with these for
 * instant feedback; the server re-checks the same rules (docs/game-generation-contract.md).
 */

/* ---------- TYPE_WORD ---------- */

/** The key is right when it is the next letter of [word] after [typed] correct presses. */
fun typeWordAccepts(word: String, typed: Int, keyLabel: String): Boolean {
    val expected = word.getOrNull(typed) ?: return false
    return keyLabel.trim().equals(expected.toString(), ignoreCase = true)
}

/* ---------- PHONETICS / PARKING ---------- */

/** A letter (or car) takes [colorKey] when the colour is on the palette and is its own colour. */
fun colorMoveAccepted(item: ExerciseOptionUiModel, colorKey: String, palette: List<String>, done: Set<String>): Boolean =
    item.id !in done && colorKey in palette && item.groupKey == colorKey

/** PHONETICS: the letters that have a sound; Ь and Ъ (group "N") stay grey and do not count. */
fun phoneticsPaintable(letters: List<ExerciseOptionUiModel>, palette: List<String>): List<ExerciseOptionUiModel> =
    letters.filter { it.groupKey in palette }

/** Everything in [items] is done; an empty list is never "done". */
fun allDone(items: List<ExerciseOptionUiModel>, done: Set<String>): Boolean = items.isNotEmpty() && items.all { it.id in done }

/* ---------- LABEL_SCENE ---------- */

fun labelAccepted(wordId: String, objectId: String, labelled: Set<String>): Boolean = wordId == objectId && objectId !in labelled

/* ---------- POP-like: CATEGORY_HOUSE, MISSING ---------- */

fun targetAccepted(item: ExerciseOptionUiModel, done: Set<String>): Boolean = item.isTarget == true && item.id !in done

/* ---------- BASKET ---------- */

/** The item fits when its kind is asked for and fewer of that kind than needed are already inside. */
fun basketAccepts(item: ExerciseOptionUiModel, requirements: List<BasketNeedDto>, placed: List<ExerciseOptionUiModel>): Boolean {
    if (placed.any { it.id == item.id }) return false
    val need = requirements.firstOrNull { it.imageAssetKey == item.imageAssetKey } ?: return false
    return placed.count { it.imageAssetKey == item.imageAssetKey } < need.count
}

/* ---------- PARKING ---------- */

/** One parking bay of a colour; a colour gets as many bays as it has cars (at least one). */
data class ParkingBay(val color: String, val index: Int)

fun parkingBays(palette: List<String>, cars: List<ExerciseOptionUiModel>): List<ParkingBay> {
    val colors = palette.distinct()
    val result = mutableListOf<ParkingBay>()
    colors.forEach { color ->
        val count = maxOf(1, palette.count { it == color }, cars.count { it.groupKey == color })
        repeat(count) { result += ParkingBay(color, result.size) }
    }
    return result
}

/* ---------- ARROWS ---------- */

enum class ArrowDir(val dx: Int, val dy: Int, val diagonal: Boolean, val degrees: Float) {
    UP(0, -1, false, -90f), RIGHT(1, 0, false, 0f), DOWN(0, 1, false, 90f), LEFT(-1, 0, false, 180f),
    UP_RIGHT(1, -1, true, -45f), DOWN_RIGHT(1, 1, true, 45f), DOWN_LEFT(-1, 1, true, 135f), UP_LEFT(-1, -1, true, -135f)
}

enum class ArrowOutcome { REACHED, NO_ARROW, OFF_GRID, STONE, LOOP, TOO_LONG }

/** Cells the mascot visits (start first) and why it stopped; [bump] is the move that failed. */
data class ArrowRun(val cells: List<Int>, val outcome: ArrowOutcome, val bump: ArrowDir? = null) {
    val crashed: Boolean get() = outcome != ArrowOutcome.REACHED
}

const val ARROWS_MAX_STEPS = 40

/**
 * Walks from [start] following the arrows until the mascot reaches [target], steps off the
 * grid or onto a stone, lands on a cell without an arrow, comes back to a visited cell or
 * walks [maxSteps] cells.
 */
fun simulateArrows(
    gridSize: Int, start: Int, target: Int, arrows: Map<Int, ArrowDir>, blocked: Set<Int>, maxSteps: Int = ARROWS_MAX_STEPS
): ArrowRun {
    val n = gridSize.coerceAtLeast(1)
    val path = mutableListOf(start)
    if (start == target) return ArrowRun(path, ArrowOutcome.REACHED)
    val seen = mutableSetOf(start)
    var cell = start
    while (true) {
        val dir = arrows[cell] ?: return ArrowRun(path, ArrowOutcome.NO_ARROW)
        val row = cell / n + dir.dy
        val col = cell % n + dir.dx
        if (row !in 0 until n || col !in 0 until n) return ArrowRun(path, ArrowOutcome.OFF_GRID, dir)
        val next = row * n + col
        if (next in blocked) return ArrowRun(path, ArrowOutcome.STONE, dir)
        if (path.size > maxSteps) return ArrowRun(path, ArrowOutcome.TOO_LONG)
        path += next
        if (next == target) return ArrowRun(path, ArrowOutcome.REACHED)
        if (!seen.add(next)) return ArrowRun(path, ArrowOutcome.LOOP)
        cell = next
    }
}

/** Shortest route from [start] to [target] (both included) around the stones, or null. */
fun arrowsShortestPath(gridSize: Int, start: Int, target: Int, blocked: Set<Int>, diagonals: Boolean): List<Int>? {
    val n = gridSize.coerceAtLeast(1)
    if (start !in 0 until n * n || target !in 0 until n * n) return null
    val dirs = ArrowDir.entries.filter { diagonals || !it.diagonal }
    val previous = HashMap<Int, Int>()
    val queue = ArrayDeque(listOf(start))
    val seen = mutableSetOf(start)
    while (queue.isNotEmpty()) {
        val cell = queue.removeFirst()
        if (cell == target) {
            val route = mutableListOf(target)
            while (route.last() != start) route += previous.getValue(route.last())
            return route.reversed()
        }
        for (dir in dirs) {
            val row = cell / n + dir.dy
            val col = cell % n + dir.dx
            if (row !in 0 until n || col !in 0 until n) continue
            val next = row * n + col
            if (next in blocked || !seen.add(next)) continue
            previous[next] = cell
            queue.addLast(next)
        }
    }
    return null
}

/** The arrow that leads from [from] to the neighbouring cell [to]. */
fun arrowBetween(gridSize: Int, from: Int, to: Int): ArrowDir? {
    val dx = to % gridSize - from % gridSize
    val dy = to / gridSize - from / gridSize
    return ArrowDir.entries.firstOrNull { it.dx == dx && it.dy == dy }
}

/** Candies still to collect, in order. */
fun remainingCandies(candies: List<ExerciseOptionUiModel>, collected: Set<String>): List<ExerciseOptionUiModel> =
    candies.sortedBy { it.position }.filter { it.id !in collected }

/** Where the mascot stands: on the last collected candy, or on the start cell. */
fun arrowsStartCell(candies: List<ExerciseOptionUiModel>, collected: Set<String>, startCell: Int): Int =
    candies.sortedBy { it.position }.lastOrNull { it.id in collected }?.cellIndex ?: startCell

/* ---------- HEIGHTS ---------- */

const val HEIGHT_LOW = "LOW"
const val HEIGHT_HIGH = "HIGH"

/** The child who answers [question]: the shortest for LOW, the tallest for HIGH (height = `sequenceIndex`). */
fun heightsAnswer(children: List<ExerciseOptionUiModel>, question: String): ExerciseOptionUiModel? {
    val measured = children.filter { it.sequenceIndex != null }
    return when (question) {
        HEIGHT_LOW -> measured.minByOrNull { it.sequenceIndex!! }
        HEIGHT_HIGH -> measured.maxByOrNull { it.sequenceIndex!! }
        else -> null
    }
}

/** Questions already answered right: their answer child is among [done]. */
fun heightsAnswered(questions: List<String>, children: List<ExerciseOptionUiModel>, done: Set<String>): List<String> =
    questions.filter { q -> heightsAnswer(children, q)?.id?.let { it in done } == true }

/** The question being asked now (the first one not answered yet), or null when all are answered. */
fun heightsCurrentQuestion(questions: List<String>, children: List<ExerciseOptionUiModel>, done: Set<String>): String? =
    questions.firstOrNull { q -> heightsAnswer(children, q)?.id?.let { it !in done } ?: false }

/** Tapping [child] answers [question] right when the question is asked and the child is its answer. */
fun heightsAccepted(
    child: ExerciseOptionUiModel, question: String, questions: List<String>, children: List<ExerciseOptionUiModel>, done: Set<String>
): Boolean = question in questions && child.id !in done && heightsAnswer(children, question)?.id == child.id

/* ---------- CLOCK ---------- */

/** Hour and minute hand angles in degrees, clockwise from 12. */
fun clockHandDegrees(hour: Int, minute: Int): Pair<Float, Float> {
    val m = minute.coerceIn(0, 59)
    return ((hour % 12 + m / 60f) * 30f) to (m * 6f)
}

/* ---------- SEQUENCE ---------- */

/** The event goes into slot [slot] (1-based) when that is its place in the day and it is not placed yet. */
fun sequenceAccepted(event: ExerciseOptionUiModel, slot: Int, done: Set<String>): Boolean = event.id !in done && event.position == slot

/**
 * Order of the cards on top: stable per task and never already the right order (the client
 * receives the events sorted by their place, so it mixes them itself).
 */
fun sequenceShowOrder(seed: String?, events: List<ExerciseOptionUiModel>): List<ExerciseOptionUiModel> {
    var order = events.shuffled(Random((seed ?: "").hashCode() + 101))
    val right = events.sortedBy { it.position }.map { it.id }
    if (order.size > 1 && order.map { it.id } == right) order = order.drop(1) + order.first()
    return order
}

enum class DayPart { MORNING, DAY, EVENING, NIGHT }

/** Part of the day of a "HH:MM" time: before 10:00 morning, before 17:00 day, before 20:00 evening, else night. */
fun dayPartOf(time: String?): DayPart? {
    val parts = time?.trim()?.split(":") ?: return null
    val h = parts.getOrNull(0)?.trim()?.toIntOrNull() ?: return null
    val m = parts.getOrNull(1)?.trim()?.toIntOrNull() ?: 0
    val minutes = h * 60 + m
    return when {
        minutes < 10 * 60 -> DayPart.MORNING
        minutes < 17 * 60 -> DayPart.DAY
        minutes < 20 * 60 -> DayPart.EVENING
        else -> DayPart.NIGHT
    }
}

/* ---------- DIRECTIONS ---------- */

/** Compass keys clockwise from up; N = up. */
val DirectionKeys = listOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")
private val DirectionSymbols = listOf("↑", "↗", "→", "↘", "↓", "↙", "←", "↖")

/** Rotation of an up-pointing picture for [key], clockwise degrees (null for an unknown key). */
fun directionDegrees(key: String?): Float? = DirectionKeys.indexOf(key).takeIf { it >= 0 }?.let { it * 45f }

fun directionSymbol(key: String?): String = DirectionKeys.indexOf(key).takeIf { it >= 0 }?.let { DirectionSymbols[it] } ?: "?"

/** The arrow [dirKey] goes to [car] when that arrow exists, the car drives that way and is not connected yet. */
fun directionAccepted(car: ExerciseOptionUiModel, dirKey: String, arrows: List<String>, done: Set<String>): Boolean =
    colorMoveAccepted(car, dirKey, arrows, done)

/**
 * Which arrow each connected car is linked to (car id → arrow index). Each arrow serves one car;
 * [preferred] keeps the arrow the child actually drew from, the rest take the first free arrow
 * of their direction, in [connected] order.
 */
fun directionLinks(
    arrows: List<String>, cars: List<ExerciseOptionUiModel>, connected: List<String>, preferred: Map<String, Int> = emptyMap()
): Map<String, Int> {
    val links = LinkedHashMap<String, Int>()
    val used = mutableSetOf<Int>()
    val byId = cars.associateBy { it.id }
    val ids = connected.distinct()
    ids.forEach { id ->
        val car = byId[id] ?: return@forEach
        val p = preferred[id] ?: return@forEach
        if (arrows.getOrNull(p) == car.groupKey && used.add(p)) links[id] = p
    }
    ids.forEach { id ->
        if (id in links) return@forEach
        val car = byId[id] ?: return@forEach
        val index = arrows.indices.firstOrNull { it !in used && arrows[it] == car.groupKey } ?: return@forEach
        used += index
        links[id] = index
    }
    return links
}

/* ---------- GRID_MATH ---------- */

/** Cells of one grid ("A", "B" or "R"). */
fun gridCellsOf(options: List<ExerciseOptionUiModel>, group: String): List<ExerciseOptionUiModel> =
    options.filter { it.groupKey == group && it.cellIndex != null }

/** A cell of the answer grid takes the colour when it must be coloured and is not yet (like POP). */
fun gridMathAccepted(cell: ExerciseOptionUiModel, done: Set<String>): Boolean = cell.groupKey == "R" && targetAccepted(cell, done)

fun isMinusOp(op: String?): Boolean = op?.trim() in setOf("-", "−", "–")

/** What the cells of A and B give: A ∪ B for "+", A \ B for "−". */
fun gridMathExpected(a: Set<Int>, b: Set<Int>, op: String?): Set<Int> = if (isMinusOp(op)) a - b else a + b

/* ---------- INSERT_LETTER ---------- */

/** Index of the missing letter, or null when the variant points outside the word. */
fun insertLetterGap(word: String, index: Int?): Int? = index?.takeIf { it in word.indices }

/* ---------- SPLIT_WORD ---------- */

/** A place between two letters: [letter] is the index of the letter before it. */
data class WordGap(val letter: Int, val option: ExerciseOptionUiModel)

/** The gaps of a word of [letters] letters, left to right; gaps outside the word are ignored. */
fun wordGaps(options: List<ExerciseOptionUiModel>, letters: Int): List<WordGap> =
    options.map { WordGap(it.cellIndex ?: (it.position - 1), it) }
        .filter { it.letter in 0 until letters - 1 }.distinctBy { it.letter }.sortedBy { it.letter }

/** Which piece (0-based) every letter belongs to once the word is cut after the letters [cuts]. */
fun splitPieces(letters: Int, cuts: Set<Int>): List<Int> = List(letters.coerceAtLeast(0)) { i -> cuts.count { it < i } }

/* ---------- SORT_LETTERS ---------- */

/** The word goes to the basket of its highlighted letter. */
fun sortLettersAccepted(word: ExerciseOptionUiModel, letter: String, baskets: List<String>, done: Set<String>): Boolean =
    colorMoveAccepted(word, letter, baskets, done)

/** Place of every word inside its basket (word id → 0, 1, …), the same whatever order they are sorted in. */
fun basketPlaces(words: List<ExerciseOptionUiModel>): Map<String, Int> =
    words.groupBy { it.groupKey }.values.flatMap { group -> group.mapIndexed { i, word -> word.id to i } }.toMap()

/* ---------- SAY_WORD ---------- */

/** What to think up, when the exercise has no text of its own. */
fun sayWordPrompt(syllables: Int?, sound: String?): String = when {
    !sound.isNullOrBlank() -> "Придумай слово с буквой «${sound.trim().uppercase()}»"
    syllables != null && syllables > 0 -> "Придумай слово из $syllables ${if (syllables % 10 == 1 && syllables % 100 != 11) "слога" else "слогов"}"
    else -> "Придумай слово"
}

/* ---------- TOWERS ---------- */

/** The server takes no more bricks than this in one tower. */
const val TOWER_LIMIT = 12

/** How many bricks the plate asks for. */
fun towerNumber(plate: ExerciseOptionUiModel): Int = plate.sequenceIndex ?: plate.label.trim().toIntOrNull() ?: 0

/** A tower may get two bricks too many: the game never stops the child at the right number. */
fun towerCap(plates: List<ExerciseOptionUiModel>): Int = ((plates.maxOfOrNull(::towerNumber) ?: 0) + 2).coerceIn(2, TOWER_LIMIT)

fun towerAccepted(plate: ExerciseOptionUiModel, bricks: Int, done: Set<String>): Boolean =
    plate.id !in done && bricks > 0 && towerNumber(plate) == bricks

/** The last checked tower of a plate when it was wrong (what the pult shows of an unfinished plate). */
fun towerRejected(plateId: String, log: List<kz.oyla.app.ui.session.AnswerUiModel>): kz.oyla.app.ui.session.AnswerUiModel? =
    log.filter { it.selectedOptionId == plateId }.maxByOrNull { it.attemptNumber }?.takeIf { !it.isCorrect }

/* ---------- Layout helpers ---------- */

/** Letter size (artboard pixels) that keeps [chars] letters inside [width], not above [max]. */
fun fitLetters(chars: Int, width: Float, max: Int, ratio: Float = .74f): Int =
    minOf(max.toFloat(), width / (chars.coerceAtLeast(1) * ratio)).toInt().coerceAtLeast(12)

/** A plain point (the rules stay free of Compose types). */
data class Point(val x: Float, val y: Float)

/** Side and top-left corners of [count] equal squares fitted and centred into a box (a short last row is centred too). */
fun gridSlots(count: Int, left: Float, top: Float, width: Float, height: Float, gap: Float, maxSide: Float): Pair<Float, List<Point>> {
    val fit = fitGrid(count, width, height, gap, maxSide)
    val usedH = fit.rows * fit.side + (fit.rows - 1) * gap
    val y0 = top + (height - usedH) / 2f
    return fit.side to List(count.coerceAtLeast(0)) { i ->
        val row = i / fit.cols
        val inRow = minOf(fit.cols, count - row * fit.cols)
        val usedW = inRow * fit.side + (inRow - 1) * gap
        Point(left + (width - usedW) / 2f + (i % fit.cols) * (fit.side + gap), y0 + row * (fit.side + gap))
    }
}

/** Columns, rows and square side to fit [count] pictures into a [width]×[height] box. */
data class GridFit(val cols: Int, val rows: Int, val side: Float)

fun fitGrid(count: Int, width: Float, height: Float, gap: Float, maxSide: Float = 200f): GridFit {
    val n = count.coerceAtLeast(1)
    var best = GridFit(1, n, 0f)
    for (cols in 1..n) {
        val rows = ceil(n / cols.toFloat()).toInt()
        val side = minOf((width - (cols - 1) * gap) / cols, (height - (rows - 1) * gap) / rows, maxSide)
        if (side > best.side) best = GridFit(cols, rows, side)
    }
    return best
}

/** Top-left corners for [count] pieces of [side] around a central prop, in a stable order. */
fun scatterSlots(count: Int, seed: String?, side: Float = 110f): List<Pair<Float, Float>> {
    val step = side + 14f
    val slots = mutableListOf<Pair<Float, Float>>()
    // Left and right columns beside the prop, then a strip along the bottom.
    for (row in 0 until 4) {
        val y = 270f + row * step
        if (y + side > 790f) break
        slots += 24f to y; slots += (1256f - side) to y
        slots += (24f + step) to y; slots += (1256f - side - step) to y
    }
    var x = 24f + 2 * step
    while (x + side <= 1256f - 2 * step) { slots += x to (790f - side); x += step }
    val ordered = slots.shuffled(Random((seed ?: "").hashCode() + 31))
    return List(count) { i ->
        if (i < ordered.size) ordered[i]
        else ordered[i % ordered.size].let { (sx, sy) -> (sx + 26f).coerceAtMost(1256f - side) to (sy - 26f) }
    }
}

/** Slight variety for the size of a square scatter piece when there are many of them. */
fun scatterSide(count: Int): Float = when {
    count <= 16 -> 110f
    count <= 20 -> 100f
    else -> 90f
}

internal fun sqrtCeil(n: Int): Int = ceil(sqrt(n.toDouble())).toInt()
