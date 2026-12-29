package kz.oyla.server

import java.util.UUID
import kotlin.random.Random
import kz.oyla.server.model.ActivityType
import kz.oyla.server.model.BasketNeed
import kz.oyla.server.model.ContentExerciseOptionRecord
import kz.oyla.server.model.GameExerciseConfig
import kz.oyla.server.repository.InMemoryContentRepository
import kz.oyla.server.repository.InMemorySaasRepository
import kz.oyla.server.service.ApiException
import kz.oyla.server.service.ContentService
import kz.oyla.server.service.GameGenerator
import kz.oyla.server.service.GeneratedExercise
import kz.oyla.server.service.GenerationException
import kz.oyla.server.storage.LocalMediaStorage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kz.oyla.server.service.PicturePool
import kz.oyla.server.service.WordPool

/** GameGenerator: every type × level over many seeds keeps the contract's invariants. */
class GameGeneratorTest {
    private val seeds = 0 until 60
    private val content = ContentService(InMemoryContentRepository(), InMemorySaasRepository(), LocalMediaStorage("build/test-media-generator"))
    private val poolKeys = PicturePool.Pictures.map { it.key }.toSet()
    private val dayKeys = GameGenerator.DayEvents.map { it.key }.toSet()
    private val choiceLike = setOf(ActivityType.ODD_ONE, ActivityType.REMEMBER, ActivityType.COUNT, ActivityType.MATH, ActivityType.PAIRS, ActivityType.PARTS, ActivityType.CLOCK,
        ActivityType.FIRST_SOUND, ActivityType.INSERT_LETTER, ActivityType.SPLIT_CHOICE)

    private fun forAll(type: ActivityType, config: GameExerciseConfig = GameExerciseConfig(), check: (level: Int, GeneratedExercise) -> Unit) {
        for (level in 1..3) for (seed in seeds) {
            val generated = GameGenerator.generate(type, config.copy(generate = true, level = level), Random(seed * 31 + level))
            try {
                commonInvariants(type, level, generated)
                check(level, generated)
            } catch (error: AssertionError) {
                throw AssertionError("$type level $level seed $seed: ${error.message}\n$generated", error)
            }
        }
    }

    private fun commonInvariants(type: ActivityType, level: Int, generated: GeneratedExercise) {
        val options = generated.options
        assertTrue(generated.gameConfig.generate); assertEquals(level, generated.gameConfig.level)
        assertEquals(options.size, options.map { it.id }.distinct().size)
        options.forEach { assertEquals(4, UUID.fromString(it.id).version()) }
        // SEQUENCE: the list is the shuffled display order and the position is the correct place.
        if (type == ActivityType.SEQUENCE) assertEquals((1..options.size).toList(), options.map { it.position }.sorted())
        else assertEquals((1..options.size).toList(), options.map { it.position })
        options.mapNotNull { it.localImageAssetKey }.forEach { key ->
            assertTrue("$key is not an APK picture", key in poolKeys || key.startsWith("shape_") || key == GameGenerator.CandyKey || key in dayKeys)
        }
        if (type in choiceLike) {
            assertNotNull(generated.correctOptionId)
            assertEquals(1, options.count { it.id == generated.correctOptionId })
        } else assertNull(generated.correctOptionId)
    }

    /** Old types must still pass the hand-made content rules that the tablets were built against. */
    private fun assertValidAsContent(type: ActivityType, generated: GeneratedExercise) {
        val exerciseId = UUID.randomUUID()
        val records = generated.options.map { option ->
            ContentExerciseOptionRecord(UUID.fromString(option.id), exerciseId, option.label, null, option.localImageAssetKey, option.position,
                option.id == generated.correctOptionId || option.isTarget == true, option.groupKey, option.sequenceIndex)
        }
        val error = runCatching { content.validateDefinition(type, records, null, generated.gameConfig.copy(generate = false)) }.exceptionOrNull()
        assertNull("invalid as content: ${(error as? ApiException)?.clientMessage}", error)
    }

    private fun answerLabel(generated: GeneratedExercise) = generated.options.single { it.id == generated.correctOptionId }.label!!

    // ---------- existing types ----------

    @Test fun `ODD_ONE has one picture from another category`() {
        forAll(ActivityType.ODD_ONE) { level, g ->
            assertEquals(level + 3, g.options.size)
            val category = checkNotNull(g.gameConfig.category)
            assertEquals(PicturePool.categoryLabel(category), g.gameConfig.categoryLabel)
            g.options.forEach { option -> assertEquals(option.id == g.correctOptionId, PicturePool.byKey(option.localImageAssetKey)!!.category != category) }
            assertValidAsContent(ActivityType.ODD_ONE, g)
        }
        forAll(ActivityType.ODD_ONE, GameExerciseConfig(category = "food")) { _, g ->
            assertEquals("food", g.gameConfig.category); assertTrue(g.options.size in 4..5) // only 4 food pictures
        }
    }

    @Test fun `COUNT numbers follow the level and keep the content picture`() {
        forAll(ActivityType.COUNT, GameExerciseConfig(imageAssetKey = "exercise_fish")) { level, g ->
            val count = checkNotNull(g.gameConfig.countValue)
            assertTrue(count in 1..listOf(5, 8, 10)[level - 1])
            assertEquals(count.toString(), answerLabel(g)); assertEquals("exercise_fish", g.gameConfig.imageAssetKey)
            assertEquals(if (level == 1) 3 else 4, g.options.size)
            assertValidAsContent(ActivityType.COUNT, g)
        }
        forAll(ActivityType.COUNT) { _, g -> assertTrue(g.gameConfig.imageAssetKey in poolKeys) }
    }

    @Test fun `MEMORY SHADOW and REMEMBER sizes follow the level`() {
        forAll(ActivityType.MEMORY) { level, g -> assertEquals(listOf(3, 4, 6)[level - 1], g.options.size); assertValidAsContent(ActivityType.MEMORY, g) }
        forAll(ActivityType.MEMORY, GameExerciseConfig(category = "animal")) { _, g -> assertTrue(g.options.all { PicturePool.byKey(it.localImageAssetKey)!!.category == "animal" }) }
        forAll(ActivityType.SHADOW) { level, g ->
            assertEquals(listOf(3, 4, 4)[level - 1], g.options.size)
            if (level == 3) assertEquals(1, g.options.map { PicturePool.byKey(it.localImageAssetKey)!!.category }.distinct().size)
            assertValidAsContent(ActivityType.SHADOW, g)
        }
        forAll(ActivityType.REMEMBER) { level, g -> assertEquals(listOf(4, 6, 9)[level - 1], g.options.size); assertValidAsContent(ActivityType.REMEMBER, g) }
        forAll(ActivityType.REMEMBER, GameExerciseConfig(category = GameGenerator.ShapeCategory, showTargetMs = 3000)) { _, g ->
            assertTrue(g.options.all { it.localImageAssetKey!!.startsWith("shape_") }); assertEquals(3000, g.gameConfig.showTargetMs)
            assertEquals(g.options.size, g.options.map { it.localImageAssetKey }.distinct().size)
        }
    }

    @Test fun `SYLLABLES and WORD_BUILD words follow the level`() {
        forAll(ActivityType.SYLLABLES) { level, g ->
            val picture = checkNotNull(PicturePool.byKey(g.gameConfig.imageAssetKey))
            assertEquals(picture.syllables, g.gameConfig.syllables)
            assertTrue(g.gameConfig.syllables.size in listOf(1..2, 2..3, 3..6)[level - 1]); assertTrue(g.options.isEmpty())
        }
        forAll(ActivityType.SYLLABLES, GameExerciseConfig(imageAssetKey = "exercise_rocket")) { _, g -> assertEquals(listOf("РА", "КЕ", "ТА"), g.gameConfig.syllables) }
        forAll(ActivityType.WORD_BUILD) { level, g ->
            val word = PicturePool.byKey(g.gameConfig.imageAssetKey)!!.upperWord
            assertTrue(word.length in listOf(3..3, 4..5, 6..6)[level - 1])
            assertEquals(word, g.options.filter { it.sequenceIndex != null }.sortedBy { it.sequenceIndex }.joinToString("") { it.label!! })
            val distractors = g.options.filter { it.sequenceIndex == null }
            assertEquals(2, distractors.size); assertTrue(distractors.none { it.label!![0] in word })
            assertValidAsContent(ActivityType.WORD_BUILD, g)
        }
        forAll(ActivityType.WORD_BUILD, GameExerciseConfig(imageAssetKey = "exercise_cat")) { _, g ->
            assertEquals("КОТ", g.options.filter { it.sequenceIndex != null }.sortedBy { it.sequenceIndex }.joinToString("") { it.label!! })
        }
    }

    @Test fun `POP targets are exactly the words with the sound`() {
        forAll(ActivityType.POP, GameExerciseConfig(sound = "Р")) { level, g ->
            assertEquals(listOf(6, 8, 9)[level - 1], g.options.size); assertEquals("Р", g.gameConfig.sound)
            g.options.forEach { assertEquals(it.label, it.isTarget, it.label!!.uppercase().contains("Р")) }
            assertValidAsContent(ActivityType.POP, g)
        }
        forAll(ActivityType.POP) { _, g ->
            val sound = checkNotNull(g.gameConfig.sound)
            g.options.forEach { assertEquals(it.isTarget, it.label!!.uppercase().contains(sound)) }
        }
    }

    @Test fun `SORT by sounds and by categories`() {
        forAll(ActivityType.SORT, GameExerciseConfig(groupLabels = listOf("С", "Ш"))) { level, g ->
            assertEquals(listOf(4, 6, 8)[level - 1], g.options.size)
            g.options.forEach { option ->
                val word = option.label!!.uppercase()
                val (own, other) = if (option.groupKey == "A") "С" to "Ш" else "Ш" to "С"
                assertTrue(word.contains(own) && !word.contains(other))
            }
            assertValidAsContent(ActivityType.SORT, g)
        }
        forAll(ActivityType.SORT, GameExerciseConfig(groupLabels = listOf("Фрукты", "Овощи"))) { _, g ->
            g.options.forEach { assertEquals(if (it.groupKey == "A") "fruit" else "vegetable", PicturePool.byKey(it.localImageAssetKey)!!.category) }
            assertEquals(listOf("Фрукты", "Овощи"), g.gameConfig.groupLabels)
        }
        forAll(ActivityType.SORT) { _, g -> assertEquals(2, g.gameConfig.groupLabels.size); assertValidAsContent(ActivityType.SORT, g) }
    }

    // ---------- new types ----------

    @Test fun `MATH examples follow the operator ranges`() {
        for (op in listOf("+", "-", "×", "±")) forAll(ActivityType.MATH, GameExerciseConfig(mathOp = op)) { level, g ->
            val config = g.gameConfig; val a = config.operandA!!; val b = config.operandB!!
            val concrete = config.mathOp!!
            if (op == "±") assertTrue(concrete in setOf("+", "-")) else assertEquals(op, concrete)
            val answer = when (concrete) { "+" -> a + b; "-" -> a - b; else -> a * b }
            when (concrete) {
                "+" -> assertTrue(a >= 1 && b >= 1 && a + b <= listOf(5, 10, 20)[level - 1])
                "-" -> assertTrue(a in 2..listOf(5, 10, 20)[level - 1] && b in 1 until a)
                else -> { assertTrue(a in 2..listOf(3, 5, 9)[level - 1]); assertTrue(b in 2..listOf(3, 5, 5)[level - 1]) }
            }
            assertEquals(answer.toString(), answerLabel(g)); assertEquals(4, g.options.size)
            assertEquals(4, g.options.map { it.label }.distinct().size)
            assertTrue(g.options.all { it.label!!.toInt() >= 0 }); assertTrue(config.imageAssetKey in poolKeys)
        }
        val fixed = GameGenerator.generate(ActivityType.MATH, GameExerciseConfig(generate = true, mathOp = "+", operandA = 2, operandB = 3, imageAssetKey = "exercise_apple"), Random(1))
        assertEquals("5", answerLabel(fixed)); assertEquals("exercise_apple", fixed.gameConfig.imageAssetKey)
    }

    @Test fun `PAIRS answer is cups times plates`() {
        forAll(ActivityType.PAIRS) { level, g ->
            val a = g.gameConfig.operandA!!; val b = g.gameConfig.operandB!!
            val range = listOf(2..3, 2..4, 3..5)[level - 1]
            assertTrue(a in range && b in range)
            assertEquals((a * b).toString(), answerLabel(g)); assertEquals(4, g.options.map { it.label }.distinct().size)
        }
    }

    @Test fun `PARTS picks distractors by level`() {
        forAll(ActivityType.PARTS) { level, g ->
            assertEquals(4, g.options.size)
            val target = g.options.single { it.id == g.correctOptionId }
            assertEquals(g.gameConfig.imageAssetKey, target.localImageAssetKey)
            val categories = g.options.map { PicturePool.byKey(it.localImageAssetKey)!!.category }
            if (level == 1) assertEquals(4, categories.distinct().size)
            if (level == 3) assertEquals(1, categories.distinct().size)
            assertEquals(4, g.options.map { it.localImageAssetKey }.distinct().size)
        }
    }

    @Test fun `TYPE_WORD keys are unique and contain every letter`() {
        forAll(ActivityType.TYPE_WORD) { level, g ->
            val word = checkNotNull(g.gameConfig.word)
            assertTrue(word.length in listOf(3..3, 4..5, 6..12)[level - 1])
            assertEquals(listOf(8, 10, 12)[level - 1], g.options.size)
            val keys = g.options.map { it.label!! }
            assertEquals(keys.size, keys.distinct().size); assertTrue(word.all { it.toString() in keys })
            assertEquals(word, PicturePool.byKey(g.gameConfig.imageAssetKey)?.upperWord)
        }
        val custom = GameGenerator.generate(ActivityType.TYPE_WORD, GameExerciseConfig(generate = true, level = 1, word = "мама"), Random(3))
        assertEquals("МАМА", custom.gameConfig.word); assertEquals(8, custom.options.size)
    }

    @Test fun `PHONETICS colours letters by the classification rule`() {
        fun classes(word: String, level: Int = 2) = word.indices.joinToString("") { GameGenerator.phoneticClass(word, it, level) }
        assertEquals("CVC", classes("КИТ", 1)); assertEquals("CVCC", classes("ЦИРК", 1))
        mapOf(
            "КИТ" to "SVH", "МЯЧ" to "SVS", "ЛИМОН" to "SVHVH", "КОТ" to "HVH", "РЕКА" to "SVHV", "ЁЖ" to "VH", "ЛЮК" to "SVH",
            // Ж, Ш, Ц stay hard before И, Е, Ё and Ь; Ч, Щ, Й are soft before anything.
            "ЦИРК" to "HVHH", "ЖИРАФ" to "HVHVH", "ШЁЛК" to "HVHH", "МЫШЬ" to "HVHN", "ЧАШКА" to "SVHHV", "ЩУКА" to "SVHV", "ЧАЙ" to "SVS", "МАЙКА" to "HVSHV",
            // Before Ь a consonant is soft, before Ъ it is hard; softness never spreads to the letter before («КОСТИ»).
            "МЕДВЕДЬ" to "SVHSVSN", "КОНЬ" to "HVSN", "СЪЕЗД" to "HNVHH", "СЕМЬЯ" to "SVSNV", "КОСТИ" to "HVHSV"
        ).forEach { (word, expected) -> assertEquals(word, expected, classes(word)); assertEquals(word, expected, classes(word, 3)) }

        forAll(ActivityType.PHONETICS) { level, g ->
            val word = checkNotNull(g.gameConfig.word)
            assertTrue(word.length in listOf(3..4, 4..5, 5..7)[level - 1]); if (level == 1) assertFalse(word.contains('Ь') || word.contains('Ъ'))
            assertEquals(if (level == 1) listOf("V", "C") else listOf("V", "H", "S"), g.gameConfig.groupLabels)
            assertEquals(word, g.options.joinToString("") { it.label!! })
            g.options.forEachIndexed { index, option ->
                assertEquals(GameGenerator.phoneticClass(word, index, level), option.groupKey)
                assertEquals(word, option.label !in listOf("Ь", "Ъ"), option.groupKey in g.gameConfig.groupLabels)
            }
        }
        fun mouse(level: Int) = GameGenerator.generate(ActivityType.PHONETICS, GameExerciseConfig(generate = true, level = level, word = "мышь"), Random(1))
        assertTrue(runCatching { mouse(1) }.exceptionOrNull() is GenerationException)
        assertEquals(listOf("H", "V", "H", "N"), mouse(2).options.map { it.groupKey })
        assertTrue("words with Ь come up", (0 until 200).any { GameGenerator.generate(ActivityType.PHONETICS, GameExerciseConfig(level = 3), Random(it)).options.any { letter -> letter.groupKey == "N" } })
    }

    @Test fun `LABEL_SCENE MISSING and CATEGORY_HOUSE layouts`() {
        forAll(ActivityType.LABEL_SCENE) { level, g ->
            assertEquals(listOf(3, 4, 6)[level - 1], g.options.size)
            assertTrue(g.options.all { it.cellIndex in 0..8 }); assertEquals(g.options.size, g.options.map { it.cellIndex }.distinct().size)
            assertEquals(g.options.size, g.options.map { it.label }.distinct().size)
        }
        forAll(ActivityType.MISSING) { level, g ->
            assertEquals(listOf(5, 6, 8)[level - 1], g.options.size); assertEquals(level, g.options.count { it.isTarget == true })
            assertTrue(g.options.all { it.isTarget != null && it.cellIndex in 0..8 }); assertEquals(g.options.size, g.options.map { it.cellIndex }.distinct().size)
        }
        forAll(ActivityType.CATEGORY_HOUSE) { level, g ->
            val category = checkNotNull(g.gameConfig.category); assertEquals(PicturePool.categoryLabel(category), g.gameConfig.categoryLabel)
            assertEquals(listOf(4, 6, 9)[level - 1], g.options.count { it.isTarget == true })
            assertEquals(listOf(4, 5, 5)[level - 1], g.options.count { it.isTarget == false })
            g.options.forEach { assertEquals(it.isTarget, PicturePool.byKey(it.localImageAssetKey)!!.category == category) }
            assertEquals(g.options.size, g.options.map { it.localImageAssetKey }.distinct().size)
        }
    }

    @Test fun `BASKET requirements can be met and distractors follow the level`() {
        for (container in listOf("basket", "bottle")) forAll(ActivityType.BASKET, GameExerciseConfig(container = container)) { level, g ->
            val needs = g.gameConfig.requirements
            assertEquals(container, g.gameConfig.container)
            assertEquals(listOf(2, 3, 4)[level - 1], needs.size); assertEquals(needs.size, needs.map { it.imageAssetKey }.distinct().size)
            needs.forEach { need ->
                assertTrue(need.count in 1..listOf(2, 3, 3)[level - 1])
                assertEquals(PicturePool.byKey(need.imageAssetKey)!!.word, need.label)
                assertTrue(g.options.count { it.localImageAssetKey == need.imageAssetKey } >= need.count)
            }
            val allowed = if (container == "bottle") setOf("fruit") else PicturePool.FoodCategories
            assertTrue(g.options.all { PicturePool.byKey(it.localImageAssetKey)!!.category in allowed })
            val distractorKinds = g.options.map { it.localImageAssetKey }.toSet() - needs.map { it.imageAssetKey }.toSet()
            when (level) { 1 -> assertEquals(1, distractorKinds.size); 2 -> assertEquals(2, distractorKinds.size); else -> assertTrue(distractorKinds.size in 3..4) }
            assertTrue(g.options.size <= 16)
        }
        val fixed = GameGenerator.generate(ActivityType.BASKET, GameExerciseConfig(generate = true, level = 1, requirements = listOf(BasketNeed("exercise_banana", "x", 2))), Random(5))
        assertEquals(listOf(BasketNeed("exercise_banana", "банан", 2)), fixed.gameConfig.requirements)
    }

    @Test fun `PARKING spots match the cars`() {
        forAll(ActivityType.PARKING) { level, g ->
            val cars = listOf(3, 5, 7)[level - 1]
            assertEquals(cars, g.options.size); assertEquals(cars, g.gameConfig.groupLabels.size)
            assertEquals(listOf(3, 4, 5)[level - 1], g.gameConfig.groupLabels.distinct().size)
            assertTrue(g.gameConfig.groupLabels.all { it in GameExerciseConfig.ParkingColors })
            assertEquals(g.gameConfig.groupLabels.sorted(), g.options.map { it.groupKey!! }.sorted())
            assertTrue(g.options.all { it.label!!.endsWith("машинка") })
        }
    }

    @Test fun `ARROWS candies are always reachable`() {
        forAll(ActivityType.ARROWS) { level, g ->
            val config = g.gameConfig; val size = config.gridSize!!; val start = config.startCell!!
            assertEquals(listOf(4, 5, 6)[level - 1], size); assertEquals(0, start)
            assertEquals(listOf(1, 2, 3)[level - 1], g.options.size); assertEquals(listOf(0, 2, 4)[level - 1], config.blockedCells.size)
            assertEquals(level >= 2, config.diagonals)
            val cells = g.options.map { it.cellIndex!! }
            assertEquals(cells.size, cells.distinct().size)
            assertTrue(cells.none { it == start || it in config.blockedCells || it !in 0 until size * size })
            assertTrue(start !in config.blockedCells)
            val reachable = GameGenerator.reachableCells(size, start, config.blockedCells.toSet(), config.diagonals)
            assertTrue("unreachable candy", cells.all { it in reachable })
            assertEquals((1..g.options.size).map { "Конфета $it" }, g.options.map { it.label })
        }
        // A wall of stones that cuts the board is rejected rather than producing an unwinnable board.
        val wall = runCatching { GameGenerator.generate(ActivityType.ARROWS, GameExerciseConfig(generate = true, level = 1, blockedCells = listOf(1, 4, 5)), Random(1)) }.exceptionOrNull()
        assertTrue(wall is GenerationException)
        assertEquals(setOf(0, 1, 2, 3), GameGenerator.reachableCells(4, 0, setOf(4, 5, 6, 7), diagonals = true).let { it })
        // No corner cutting between two stones.
        assertFalse(5 in GameGenerator.reachableCells(4, 0, setOf(1, 4), diagonals = true))
    }

    // ---------- time, order, directions, cells ----------

    @Test fun `HEIGHTS children have distinct heights with the level gap`() {
        forAll(ActivityType.HEIGHTS) { level, g ->
            val sizes = when (level) { 1 -> setOf(3); 2 -> setOf(4, 5); else -> setOf(6) }
            assertTrue("${g.options.size} children", g.options.size in sizes)
            assertEquals(listOf("LOW", "HIGH"), g.gameConfig.groupLabels)
            val heights = g.options.map { checkNotNull(it.sequenceIndex) }
            assertTrue(heights.all { it in 2..8 }); assertEquals(heights.size, heights.distinct().size)
            val gap = if (level == 1) 2 else 1
            assertTrue("gaps of $heights", heights.sorted().zipWithNext().all { (a, b) -> b - a >= gap })
            assertTrue(g.options.all { it.groupKey in setOf("BOY", "GIRL") })
            assertEquals((1..g.options.size).map { "$it-й" }, g.options.map { it.label })
            assertTrue(g.options.all { it.isTarget == null && it.cellIndex == null && it.localImageAssetKey == null })
        }
        // Over many seeds every height and both looks appear, and the row is not always sorted.
        val all = (0 until 200).map { GameGenerator.generate(ActivityType.HEIGHTS, GameExerciseConfig(generate = true, level = 3), Random(it)) }
        assertEquals((2..8).toSet(), all.flatMap { g -> g.options.map { it.sequenceIndex!! } }.toSet())
        assertEquals(setOf("BOY", "GIRL"), all.flatMap { g -> g.options.map { it.groupKey!! } }.toSet())
        assertTrue(all.any { g -> g.options.map { it.sequenceIndex!! }.let { it != it.sorted() } })
    }

    @Test fun `CLOCK offers four unique times with the right distractors`() {
        val label = Regex("""(0[1-9]|1[0-2]):[0-5][05]""")
        forAll(ActivityType.CLOCK) { level, g ->
            val hour = checkNotNull(g.gameConfig.operandA); val minute = checkNotNull(g.gameConfig.operandB)
            assertTrue(hour in 1..12); assertTrue(minute in 0..55 && minute % 5 == 0)
            assertEquals(4, g.options.size)
            val labels = g.options.map { it.label!! }
            assertEquals(4, labels.distinct().size)
            labels.forEach { assertTrue(it, it.matches(label)) }
            assertEquals("%02d:%02d".format(hour, minute), answerLabel(g))
            val wrong = g.options.filter { it.id != g.correctOptionId }.map { option -> option.label!!.split(":").map { it.toInt() } }
            when (level) {
                1 -> { assertEquals(0, minute); assertTrue(wrong.all { it[1] == 0 && it[0] != hour }) }
                2 -> {
                    assertTrue(minute in setOf(0, 15, 30, 45))
                    assertTrue(wrong.all { it[1] == minute && it[0] != hour })
                    assertTrue(wrong.map { it[0] }.containsAll(listOf(hour % 12 + 1, (hour + 10) % 12 + 1)))
                }
                else -> {
                    val swapped = listOf(if (minute == 0) 12 else minute / 5, hour % 12 * 5)
                    val allowed = setOf(swapped, listOf(hour % 12 + 1, minute), listOf((hour + 10) % 12 + 1, minute), listOf(hour, (minute + 15) % 60), listOf(hour, (minute + 45) % 60))
                    assertTrue("$wrong", wrong.all { it in allowed })
                    if (swapped != listOf(hour, minute)) assertTrue("swapped hands $swapped missing in $wrong", swapped in wrong)
                }
            }
        }
        // Formatting: one-digit hours and minutes get a leading zero.
        assertEquals("07:05", GameGenerator.clockLabel(7, 5)); assertEquals("12:30", GameGenerator.clockLabel(12, 30))
        val minutes = (0 until 300).map { GameGenerator.generate(ActivityType.CLOCK, GameExerciseConfig(generate = true, level = 3), Random(it)).gameConfig.operandB!! }.toSet()
        assertEquals((0..55 step 5).toSet(), minutes)
    }

    @Test fun `SEQUENCE shows the day events shuffled with their correct places`() {
        val pool = GameGenerator.DayEvents.associateBy { it.key }
        assertEquals(8, pool.size)
        forAll(ActivityType.SEQUENCE) { level, g ->
            assertEquals(listOf(3, 4, 5)[level - 1], g.options.size)
            g.options.forEach { option ->
                val event = checkNotNull(pool[option.localImageAssetKey]) { "${option.localImageAssetKey} is not a day event" }
                assertEquals(event.label, option.label); assertEquals(event.time, option.groupKey)
            }
            assertEquals(g.options.size, g.options.map { it.localImageAssetKey }.distinct().size)
            val byPlace = g.options.sortedBy { it.position }
            assertEquals(byPlace.map { it.groupKey!! }.sorted(), byPlace.map { it.groupKey!! })
            assertNotEquals("the shown order must differ from the correct one", byPlace.map { it.id }, g.options.map { it.id })
            if (level == 1) assertEquals(3, g.options.map { pool.getValue(it.localImageAssetKey!!).partOfDay }.distinct().size)
        }
        // Morning before 10:00, day before 17:00, evening before 20:00, then night.
        assertEquals(listOf(0, 0, 0, 1, 1, 1, 2, 3), GameGenerator.DayEvents.map { it.partOfDay })
    }

    @Test fun `DIRECTIONS cars and arrows have the same directions`() {
        forAll(ActivityType.DIRECTIONS) { level, g ->
            val cars = g.options.map { it.groupKey!! }; val arrows = g.gameConfig.groupLabels
            assertEquals(listOf(4, 6, 9)[level - 1], cars.size)
            assertEquals(cars.sorted(), arrows.sorted())
            assertTrue(cars.all { it in GameGenerator.Directions })
            val colors = g.options.map { it.label!! }
            assertEquals(colors.size, colors.distinct().size); assertTrue(colors.all { it in GameGenerator.DirectionColors })
            when (level) {
                1 -> assertEquals(setOf("N", "E", "S", "W"), cars.toSet())
                2 -> { assertTrue(cars.containsAll(listOf("N", "E", "S", "W"))); assertEquals(6, cars.distinct().size) }
                else -> { assertEquals(GameGenerator.Directions.toSet(), cars.toSet()); assertEquals(1, cars.groupingBy { it }.eachCount().count { it.value == 2 }) }
            }
            assertNotEquals("cars and arrows are shuffled separately", cars, arrows)
        }
        assertEquals("Бирюзовая", GameGenerator.carName("TEAL")); assertEquals("Красная", GameGenerator.carName("RED"))
    }

    @Test fun `GRID_MATH answer cells follow the operator rules`() {
        val operators = mutableMapOf<Int, MutableSet<String>>()
        forAll(ActivityType.GRID_MATH) { level, g ->
            val size = checkNotNull(g.gameConfig.gridSize); val op = checkNotNull(g.gameConfig.mathOp)
            assertEquals(if (level == 3) 4 else 3, size)
            assertTrue(op in setOf("+", "-")); if (level == 1) assertEquals("+", op)
            operators.getOrPut(level) { mutableSetOf() } += op
            val a = g.options.filter { it.groupKey == "A" }.map { it.cellIndex!! }.toSet()
            val b = g.options.filter { it.groupKey == "B" }.map { it.cellIndex!! }.toSet()
            val r = g.options.filter { it.groupKey == "R" }
            assertEquals(g.options.size, a.size + b.size + r.size)
            assertEquals((0 until size * size).toList(), r.map { it.cellIndex })
            assertTrue((a + b).all { it in 0 until size * size })
            val aRange = when (level) { 1 -> 2..3; 2 -> 3..5; else -> 4..7 }
            assertTrue("A has ${a.size}", a.size in aRange)
            if (level == 1) assertTrue("B has ${b.size}", b.size in 2..3)
            val target = r.filter { it.isTarget == true }.map { it.cellIndex!! }.toSet()
            assertTrue(r.all { it.isTarget != null })
            if (op == "+") { assertTrue((a intersect b).isEmpty()); assertEquals(a + b, target); assertTrue(target.size < size * size) }
            else { assertTrue(a.containsAll(b)); assertTrue(b.isNotEmpty() && b != a); assertEquals(a - b, target) }
            assertTrue(target.isNotEmpty())
        }
        assertEquals(mapOf(1 to setOf("+"), 2 to setOf("+", "-"), 3 to setOf("+", "-")), operators)
        // The content operator is a constraint; "±" mixes.
        for (level in 1..3) for (seed in 0 until 30) {
            assertEquals("-", GameGenerator.generate(ActivityType.GRID_MATH, GameExerciseConfig(generate = true, level = level, mathOp = "-"), Random(seed)).gameConfig.mathOp)
            assertEquals("+", GameGenerator.generate(ActivityType.GRID_MATH, GameExerciseConfig(generate = true, level = level, mathOp = "+"), Random(seed)).gameConfig.mathOp)
        }
        assertEquals(setOf("+", "-"), (0 until 40).map { GameGenerator.generate(ActivityType.GRID_MATH, GameExerciseConfig(generate = true, level = 1, mathOp = "±"), Random(it)).gameConfig.mathOp }.toSet())
    }

    // ---------- sounds, letters, syllables (section 6) ----------

    @Test fun `the extended pool has five words for each of the twelve letters and stays out of the old games`() {
        assertEquals(60, PicturePool.Extended.size)
        assertEquals(60, PicturePool.Extended.map { it.key }.distinct().size); assertEquals(60, PicturePool.Extended.map { it.word }.distinct().size)
        val letters = PicturePool.FirstSoundPairs.flatMap { it.toList() }
        assertEquals(letters.associateWith { 5 }, PicturePool.Extended.groupingBy { it.firstLetter }.eachCount().toSortedMap(compareBy { letters.indexOf(it) }))
        PicturePool.Extended.forEach { picture ->
            assertTrue(picture.key.startsWith("photo_") && picture.key !in poolKeys)
            assertEquals(picture, PicturePool.byKey(picture.key)); assertTrue(PicturePool.isExtended(picture.key))
        }
        // Tablets that were not updated have no photos: the old generators never return or accept one.
        for (type in GameGenerator.Supported - ActivityType.FIRST_SOUND) {
            forAll(type) { _, g ->
                assertFalse((g.options.map { it.localImageAssetKey } + g.gameConfig.imageAssetKey + g.gameConfig.requirements.map { it.imageAssetKey }).any { PicturePool.isExtended(it) })
            }
            val error = runCatching { GameGenerator.generate(type, GameExerciseConfig(generate = true, imageAssetKey = "photo_cat"), Random(1)) }.exceptionOrNull()
            assertTrue(type.name, error is GenerationException)
        }
    }

    @Test fun `FIRST_SOUND asks for the first letter of the photo`() {
        val twins = PicturePool.FirstSoundPairs.flatMap { (a, b) -> listOf(a to b, b to a) }.toMap()
        val asked = mutableSetOf<String>()
        forAll(ActivityType.FIRST_SOUND) { level, g ->
            val picture = PicturePool.Extended.single { it.key == g.gameConfig.imageAssetKey }
            assertEquals(picture.upperWord, g.gameConfig.word)
            val answer = answerLabel(g); val labels = g.options.map { it.label!! }
            assertEquals(picture.upperWord.take(1), answer); asked += answer
            assertEquals(labels.size, labels.toSet().size); assertEquals(if (level == 3) 4 else 2, labels.size)
            when (level) {
                1 -> { val other = labels.single { it != answer }; assertTrue("$answer–$other", GameGenerator.farApart(answer, other)); assertNotEquals(twins[answer], other) }
                2 -> assertEquals(setOf(answer, twins[answer]), labels.toSet())
                else -> assertTrue(twins.getValue(answer) in labels)
            }
        }
        assertTrue(asked.size >= 10)
        for ((a, b) in PicturePool.FirstSoundPairs) forAll(ActivityType.FIRST_SOUND, GameExerciseConfig(groupLabels = listOf(a, b))) { _, g ->
            assertEquals(setOf(a, b), g.options.map { it.label }.toSet()); assertEquals(g.gameConfig.word!!.take(1), answerLabel(g))
        }
        forAll(ActivityType.FIRST_SOUND, GameExerciseConfig(imageAssetKey = "photo_acorn")) { _, g -> assertEquals("ЖЁЛУДЬ", g.gameConfig.word); assertEquals("Ж", answerLabel(g)) }
    }

    @Test fun `the word pool is spelled right and points at the taught letter`() {
        assertEquals(WordPool.Spelling.size, WordPool.Spelling.map { it.word }.distinct().size)
        WordPool.Spelling.forEach { assertEquals(it.word, it.letter, it.upperWord[it.index].toString()) }
        assertEquals(mapOf("Ъ" to 8, "Ь" to 10, "Ё" to 11, "Е" to 5), WordPool.Spelling.groupingBy { it.letter }.eachCount())
        // The gaps of the sheet «Вставь Ь или Ъ», «Вставь Е или Ё».
        val gaps = WordPool.Spelling.associate { it.word to it.word.replaceRange(it.index, it.index + 1, "_") }
        listOf("об_езд", "с_ёмка", "п_ёт", "под_ём", "сем_я", "об_явление", "руч_и", "под_езд", "в_юга", "об_ём", "друз_я", "солов_и",
            "м_д", "м_дведь", "л_д", "кл_н", "зв_зда", "ор_л", "л_песток", "п_сик", "бер_за", "реб_нок", "с_годня", "в_сна", "самол_т", "тел_нок", "р_брышко", "зв_зды"
        ).forEach { assertTrue(it, it in gaps.values) }
        assertEquals(WordPool.Splittable.size, WordPool.Splittable.toSet().size)
        // Open syllables only: one consonant and one vowel each.
        WordPool.Splittable.forEach { word -> WordPool.syllables(word).forEach { assertTrue("$word: $it", it.length == 2 && it[1] in "АОУЫЭЕЁИЮЯ") } }
        mapOf("МАМА" to "МА-МА", "КОРОВА" to "КО-РО-ВА", "ГРУША" to "ГРУ-ША", "САМОЛЁТ" to "СА-МО-ЛЁТ", "ПАУК" to "ПА-УК", "ПОЕЗД" to "ПО-ЕЗД").forEach { (word, expected) -> assertEquals(expected, WordPool.syllables(word).joinToString("-")) }
        listOf("ЛОЖКА", "СЕМЬЯ", "КОНЬКИ", "МАЙКА", "СЪЁМКА", "КОТ", "ЛЁД").forEach { assertTrue(it, runCatching { WordPool.syllables(it) }.exceptionOrNull() is GenerationException) }
    }

    @Test fun `INSERT_LETTER hides one letter that has a single answer`() {
        val levels = listOf(setOf("Е", "Ё"), setOf("Ь", "Ъ"), setOf("Ь", "Ъ", "Е", "Ё"))
        val asked = mutableMapOf<Int, MutableSet<String>>()
        forAll(ActivityType.INSERT_LETTER) { level, g ->
            val word = g.gameConfig.word!!
            assertEquals(levels[level - 1], g.options.map { it.label }.toSet()); assertEquals(levels[level - 1].size, g.options.size)
            assertEquals(word[g.gameConfig.operandA!!].toString(), answerLabel(g)); asked.getOrPut(level) { mutableSetOf() } += answerLabel(g)
            assertTrue(WordPool.find(word)!!.index == g.gameConfig.operandA)
            // «звезды» and «звёзды» are both words, so «Е или Ё?» is never asked about them.
            assertNotEquals("ЗВЁЗДЫ", word.takeIf { "Е" in levels[level - 1] })
        }
        assertEquals(levels, listOf(1, 2, 3).map { asked[it] })
        fun make(word: String, index: Int? = null, letters: List<String> = emptyList(), level: Int = 1) =
            GameGenerator.generate(ActivityType.INSERT_LETTER, GameExerciseConfig(generate = true, level = level, word = word, operandA = index, groupLabels = letters), Random(3))
        make("семья").let { assertEquals(3, it.gameConfig.operandA); assertEquals("Ь", answerLabel(it)); assertEquals(setOf("Ь", "Ъ"), it.options.map { o -> o.label }.toSet()) }
        make("мель", 3).let { assertEquals("Ь", answerLabel(it)) }
        make("конь", level = 2).let { assertEquals(3, it.gameConfig.operandA) }
        make("звёзды", letters = listOf("Ё", "Ь")).let { assertEquals("Ё", answerLabel(it)) }
        val refused = listOf<() -> Unit>({ make("кот") }, { make("небо") }, { make("звёзды") }, { make("деревце") }, { make("семья", 0) }, { make("семья", 9) },
            { make("семья", 3, listOf("Е", "Ё")) }, { make("семья", letters = listOf("Ь")) }, { make("семья", letters = listOf("Ь", "А")) }, { make("home") })
        refused.forEachIndexed { i, build -> assertTrue("case $i", runCatching(build).exceptionOrNull() is GenerationException) }
    }

    @Test fun `SPLIT_CHOICE and SPLIT_WORD know the syllables`() {
        forAll(ActivityType.SPLIT_CHOICE) { level, g ->
            val word = g.gameConfig.word!!; val right = answerLabel(g); val labels = g.options.map { it.label!! }
            assertEquals(WordPool.syllables(word), g.gameConfig.syllables); assertEquals(g.gameConfig.syllables.joinToString("-"), right)
            assertTrue(g.gameConfig.syllables.size in listOf(2..2, 3..3, 2..3)[level - 1])
            assertEquals(3, labels.toSet().size); assertTrue(word in labels)
            labels.forEach { assertEquals(word, it.replace("-", "")) }
            val wrong = labels.single { it != word && it != right }
            assertEquals(right.count { it == '-' }, wrong.count { it == '-' }); assertTrue(wrong.split("-").all { it.isNotEmpty() })
        }
        forAll(ActivityType.SPLIT_WORD) { level, g ->
            val word = g.gameConfig.word!!; val syllables = g.gameConfig.syllables
            assertTrue(syllables.size in listOf(2..2, 3..3, 3..4)[level - 1])
            assertEquals(word.length - 1, g.options.size); assertEquals((0 until word.length - 1).toList(), g.options.map { it.cellIndex })
            g.options.forEach { gap -> assertEquals(word.take(gap.cellIndex!! + 1) + "-" + word.drop(gap.cellIndex + 1), gap.label) }
            assertEquals(syllables.size - 1, g.options.count { it.isTarget == true })
            val cuts = g.options.filter { it.isTarget == true }.map { it.cellIndex!! + 1 }
            assertEquals(syllables, (listOf(0) + cuts + word.length).zipWithNext { a, b -> word.substring(a, b) })
        }
        val own = GameGenerator.generate(ActivityType.SPLIT_CHOICE, GameExerciseConfig(generate = true, level = 1, word = "мама"), Random(1))
        assertEquals(setOf("МА-МА", "МАМ-А", "МАМА"), own.options.map { it.label }.toSet())
        for (type in listOf(ActivityType.SPLIT_CHOICE, ActivityType.SPLIT_WORD)) for (word in listOf("ложка", "дом", "семья", "аэ", "мa")) if (type != ActivityType.SPLIT_WORD || word != "аэ")
            assertTrue("$type $word", runCatching { GameGenerator.generate(type, GameExerciseConfig(generate = true, level = 1, word = word), Random(1)) }.exceptionOrNull() is GenerationException)
    }

    @Test fun `FIND_WORDS and SORT_LETTERS put every word where it belongs`() {
        val sounds = mutableSetOf<String?>()
        for (constraint in listOf(null, "Ь", "Ъ")) forAll(ActivityType.FIND_WORDS, GameExerciseConfig(sound = constraint)) { level, g ->
            val sound = g.gameConfig.sound!!; sounds += sound; if (constraint != null) assertEquals(constraint, sound)
            assertEquals(listOf(6, 8, 9)[level - 1], g.options.size); assertEquals(listOf(3, 4, 4)[level - 1], g.options.count { it.isTarget == true })
            assertEquals(g.options.size, g.options.map { it.label }.toSet().size)
            g.options.forEach { assertEquals(it.label, it.label!!.uppercase().contains(sound), it.isTarget); assertEquals(it.label, it.label.lowercase()) }
        }
        assertEquals(setOf<String?>("Ь", "Ъ"), sounds)

        val pairs = WordPool.Letters.flatMap { a -> WordPool.Letters.filter { it != a }.map { listOf(a, it) } }
        for (labels in listOf(emptyList(), WordPool.Letters, listOf("Ь", "Ъ", "Ё")) + pairs) forAll(ActivityType.SORT_LETTERS, GameExerciseConfig(groupLabels = labels)) { level, g ->
            val baskets = g.gameConfig.groupLabels
            assertEquals(labels.ifEmpty { listOf(listOf("Е", "Ё"), listOf("Ь", "Ъ"), listOf("Ь", "Ъ", "Е", "Ё"))[level - 1] }, baskets)
            assertEquals(baskets.toSet(), g.options.map { it.groupKey }.toSet()); assertEquals(g.options.size, g.options.map { it.label }.toSet().size)
            if (labels.isEmpty()) { assertEquals(listOf(4, 6, 8)[level - 1], g.options.size); assertEquals(1, g.options.groupingBy { it.groupKey }.eachCount().values.toSet().size) }
            g.options.forEach { word ->
                assertEquals(word.groupKey, word.label!!.uppercase()[word.sequenceIndex!!].toString())
                if (baskets.size == 2) assertFalse("${word.label} fits both $baskets", baskets.all { it in word.label.uppercase() })
            }
        }
    }

    @Test fun `SAY_WORD carries exactly one condition and no options`() {
        val signs = mutableSetOf<String?>()
        forAll(ActivityType.SAY_WORD) { level, g ->
            assertTrue(g.options.isEmpty()); assertTrue((g.gameConfig.operandA == null) != (g.gameConfig.sound == null))
            if (level == 3) signs += g.gameConfig.sound else assertEquals(level + 1, g.gameConfig.operandA)
        }
        assertEquals(setOf<String?>("Ь", "Ъ"), signs)
        forAll(ActivityType.SAY_WORD, GameExerciseConfig(sound = "р")) { _, g -> assertEquals("Р", g.gameConfig.sound); assertNull(g.gameConfig.operandA) }
        forAll(ActivityType.SAY_WORD, GameExerciseConfig(operandA = 4)) { _, g -> assertEquals(4, g.gameConfig.operandA); assertNull(g.gameConfig.sound) }
    }

    @Test fun `TOWERS puts the numbers of the level along the road`() {
        val orders = mutableSetOf<List<Int>>(); val seen = mutableSetOf<Int>()
        forAll(ActivityType.TOWERS) { level, g ->
            val numbers = g.options.map { it.sequenceIndex!! }
            assertEquals(numbers.map { it.toString() }, g.options.map { it.label })
            assertTrue(g.options.all { it.groupKey == null && it.isTarget == null && it.localImageAssetKey == null })
            assertEquals(GameExerciseConfig(generate = true, level = level), g.gameConfig)
            when (level) {
                1 -> assertEquals(listOf(1, 2, 3), numbers)
                2 -> assertEquals(listOf(1, 2, 3, 4, 5), numbers)
                else -> {
                    assertEquals(5, numbers.toSet().size); assertEquals(5, numbers.size); assertTrue(numbers.all { it in 1..10 })
                    assertNotEquals(numbers.sorted(), numbers); orders += numbers; seen += numbers
                }
            }
        }
        assertTrue(orders.size > 10); assertEquals((1..10).toSet(), seen)
    }

    @Test fun `generation is deterministic for a seed and varies between seeds`() {
        for (type in GameGenerator.Supported) {
            val config = GameExerciseConfig(generate = true, level = 2)
            val a = GameGenerator.generate(type, config, Random(42)); val b = GameGenerator.generate(type, config, Random(42))
            assertEquals(type.name, a, b)
            // SAY_WORD has only its condition, fixed on levels 1 and 2; TOWERS is 1..5 in order on level 2.
            if (type != ActivityType.SYLLABLES && type != ActivityType.SAY_WORD && type != ActivityType.TOWERS) {
                val variants = (0 until 20).map { seed -> GameGenerator.generate(type, config, Random(seed)).let { g -> g.options.map { it.copy(id = "") } to g.gameConfig } }.toSet()
                assertTrue("$type always generates the same variant", variants.size > 1)
            }
        }
    }

    @Test fun `impossible constraints fail with a Russian message`() {
        listOf(
            ActivityType.POP to GameExerciseConfig(sound = "Щ"),
            ActivityType.SORT to GameExerciseConfig(groupLabels = listOf("Р", "Р")),
            ActivityType.SORT to GameExerciseConfig(groupLabels = listOf("Кошки", "Собаки")),
            ActivityType.MATH to GameExerciseConfig(mathOp = "/"),
            ActivityType.GRID_MATH to GameExerciseConfig(mathOp = "×"),
            ActivityType.ODD_ONE to GameExerciseConfig(category = "dinosaurs"),
            ActivityType.BASKET to GameExerciseConfig(container = "box"),
            ActivityType.ARROWS to GameExerciseConfig(gridSize = 12),
            ActivityType.WORD_BUILD to GameExerciseConfig(imageAssetKey = "exercise_mama"),
            ActivityType.MAZE to GameExerciseConfig(),
            ActivityType.FIRST_SOUND to GameExerciseConfig(groupLabels = listOf("Б")),
            ActivityType.FIRST_SOUND to GameExerciseConfig(groupLabels = listOf("Б", "М")),
            ActivityType.FIRST_SOUND to GameExerciseConfig(groupLabels = listOf("Б", "П"), imageAssetKey = "photo_cat"),
            ActivityType.FIRST_SOUND to GameExerciseConfig(imageAssetKey = "exercise_apple"),
            ActivityType.FIRST_SOUND to GameExerciseConfig(imageAssetKey = "photo_unknown"),
            ActivityType.INSERT_LETTER to GameExerciseConfig(operandA = 2),
            ActivityType.FIND_WORDS to GameExerciseConfig(sound = "Р"),
            ActivityType.SORT_LETTERS to GameExerciseConfig(groupLabels = listOf("Ь")),
            ActivityType.SORT_LETTERS to GameExerciseConfig(groupLabels = listOf("Ь", "О")),
            ActivityType.SAY_WORD to GameExerciseConfig(operandA = 2, sound = "Ь"),
            ActivityType.SAY_WORD to GameExerciseConfig(operandA = 5),
            ActivityType.SAY_WORD to GameExerciseConfig(sound = "ШЩ")
        ).forEach { (type, config) ->
            val error = runCatching { GameGenerator.generate(type, config.copy(generate = true, level = 1), Random(1)) }.exceptionOrNull()
            assertTrue("$type $config must fail", error is GenerationException)
            assertTrue(error!!.message!!.any { it in 'А'..'я' })
        }
        assertTrue(runCatching { GameGenerator.generate(ActivityType.MATH, GameExerciseConfig(generate = true, level = 4), Random(1)) }.exceptionOrNull() is GenerationException)
    }
}
