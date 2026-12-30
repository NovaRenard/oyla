package kz.oyla.app.ui.play

import kz.oyla.app.data.remote.dto.GameExerciseConfigDto
import kz.oyla.app.ui.session.ExerciseOptionUiModel
import kz.oyla.app.ui.session.ExerciseUiModel
import kz.oyla.app.ui.session.ExerciseUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SoundLetterRulesTest {
    private fun option(id: String, group: String? = null, target: Boolean? = null, cell: Int? = null, position: Int = 1) =
        ExerciseOptionUiModel(id, id, "", position, groupKey = group, isTarget = target, cellIndex = cell)
    private fun state(type: String, config: GameExerciseConfigDto?, options: List<ExerciseOptionUiModel>) =
        ExerciseUiState(sessionExerciseId = "se", exercise = ExerciseUiModel("e", "", null, options, activityType = type, gameConfig = config))

    private val types = listOf("FIRST_SOUND", "INSERT_LETTER", "SPLIT_CHOICE", "SPLIT_WORD", "FIND_WORDS", "SORT_LETTERS", "SAY_WORD")

    @Test fun `soft and hard signs are not painted and not waited for`() {
        val palette = listOf("V", "H", "S")
        val word = listOf(option("к", "H"), option("о", "V", position = 2), option("н", "S", position = 3), option("ь", "N", position = 4))
        assertEquals(listOf("к", "о", "н"), phoneticsPaintable(word, palette).map { it.id })
        assertFalse(allDone(phoneticsPaintable(word, palette), setOf("к", "о")))
        assertTrue(allDone(phoneticsPaintable(word, palette), setOf("к", "о", "н")))
        assertFalse(colorMoveAccepted(word.last(), "N", palette, emptySet()))
        assertFalse(allDone(emptyList(), setOf("к")))
    }

    @Test fun `phonetics hint skips a sign and drags the green paint to a soft letter`() {
        val options = listOf(option("ь", "N"), option("н", "S", position = 2))
        val config = GameExerciseConfigDto(groupLabels = listOf("V", "H", "S"), word = "ЬН")
        val drag = hintPlan(state("PHONETICS", config, options)).single() as HintStep.Drag
        val layout = phoneticsLayout(2, 3)
        assertEquals(layout.paletteX[2] + PhoneticsLayout.PALETTE_SIDE / 2f, drag.fromX, .1f)
        assertEquals(layout.cellX[1] + layout.cellW / 2f, drag.toX, .1f)
        assertTrue(hintPlan(state("PHONETICS", config, options.take(1))).isEmpty())
    }

    @Test fun `missing letter must be inside the word`() {
        assertEquals(2, insertLetterGap("СЕМЬЯ", 2))
        assertNull(insertLetterGap("СЕМЬЯ", 5)); assertNull(insertLetterGap("СЕМЬЯ", -1)); assertNull(insertLetterGap("СЕМЬЯ", null)); assertNull(insertLetterGap("", 0))
    }

    @Test fun `gaps are ordered and those outside the word ignored`() {
        val gaps = wordGaps(listOf(option("c", cell = 2), option("a", position = 1), option("b", cell = 1), option("out", cell = 3), option("bad", cell = -1)), 4)
        assertEquals(listOf(0, 1, 2), gaps.map { it.letter }); assertEquals(listOf("a", "b", "c"), gaps.map { it.option.id })
        assertTrue(wordGaps(listOf(option("a", cell = 0)), 0).isEmpty())
        assertEquals(listOf(0, 0, 1, 1, 2, 2), splitPieces(6, setOf(1, 3)))
    }

    @Test fun `cut pieces move apart and stay on the board`() {
        val before = splitWordLayout(4, 1, emptySet()); val after = splitWordLayout(4, 1, setOf(1))
        assertEquals(before.letterW, after.letterW, 0f)
        assertEquals(before.x(2) - before.x(1) + before.cutRoom, after.x(2) - after.x(1), .1f)
        assertEquals(before.x(1) - before.x(0), after.x(1) - after.x(0), .1f)
        for (n in 2..10) {
            val cuts = (1 until n - 1 step 2).toSet()
            val layout = splitWordLayout(n, cuts.size, cuts)
            assertTrue("$n", layout.x(0) >= 0f && layout.x(n - 1) + layout.letterW <= 1280f)
        }
    }

    @Test fun `letters of long words stay big and the dash fits its gap`() {
        val long = splitWordLayout(8, 3, setOf(1, 3, 5))
        assertTrue("${long.letterW}", long.letterW >= 95f)
        for (n in 2..10) {
            val layout = splitWordLayout(n, 1, setOf(0))
            assertTrue("$n", layout.dashW < layout.x(1) - layout.x(0) - layout.letterW)
        }
    }

    @Test fun `word goes to the basket of its highlighted letter`() {
        val word = option("подъём", group = "Ъ")
        assertTrue(sortLettersAccepted(word, "Ъ", listOf("Ъ", "Ё"), emptySet()))
        assertFalse(sortLettersAccepted(word, "Ё", listOf("Ъ", "Ё"), emptySet()))
        assertFalse(sortLettersAccepted(word, "Ъ", listOf("Ь", "Ё"), emptySet()))
        assertFalse(sortLettersAccepted(word, "Ъ", listOf("Ъ", "Ё"), setOf("подъём")))
        assertEquals(mapOf("a" to 0, "b" to 0, "c" to 1), basketPlaces(listOf(option("a", "Ь"), option("b", "Ъ"), option("c", "Ь"))))
    }

    @Test fun `sorting board keeps chips above the baskets and everything on the artboard`() {
        for (words in 1..10) for (baskets in 2..4) {
            val board = sortLettersBoard(words, baskets)
            repeat(words) { i ->
                val home = board.chipHome(i)
                assertTrue(home.x >= 0f && home.x + board.chipW <= 1280f && home.y + board.chipH <= SortLettersBoard.BASKET_TOP)
            }
            repeat(baskets) { b ->
                assertEquals(b, board.basketAt(androidx.compose.ui.geometry.Offset(board.basketX(b) + board.basketW / 2f, 600f)))
                assertTrue(board.placed(b, words - 1, words).y + board.placedH(words) <= SortLettersBoard.BASKET_TOP + SortLettersBoard.BASKET_H)
            }
            assertEquals(-1, board.basketAt(androidx.compose.ui.geometry.Offset(640f, 200f)))
        }
    }

    @Test fun `letters and words to choose from fit the artboard`() {
        for (n in 1..9) {
            for ((side, corners) in listOf(FirstSoundBoard.letters(n), InsertLetterBoard.letters(n))) {
                assertEquals(n, corners.size); assertTrue(side > 60f)
                assertTrue(corners.all { it.x >= 0f && it.x + side <= 1280f && it.y >= 150f && it.y + side <= 800f })
            }
            val board = findWordsBoard(n)
            assertTrue(board.corners.all { it.x >= 200f && it.x + board.w <= 1280f && it.y >= 150f && it.y + board.h <= 800f })
            assertTrue(SplitChoiceBoard.y(n - 1, n) + SplitChoiceBoard.height(n) <= 800f)
        }
    }

    @Test fun `prompt names the syllables or the letter`() {
        assertEquals("Придумай слово из 2 слогов", sayWordPrompt(2, null))
        assertEquals("Придумай слово из 1 слога", sayWordPrompt(1, null))
        assertEquals("Придумай слово с буквой «Ь»", sayWordPrompt(null, "ь"))
        assertEquals("Придумай слово", sayWordPrompt(null, null))
    }

    @Test fun `hint of a broken variant is empty and never throws`() {
        val broken = listOf(null, GameExerciseConfigDto(), GameExerciseConfigDto(word = "", groupLabels = emptyList(), operandA = 99))
        for (type in types) for (config in broken) {
            assertTrue(type, hintPlan(state(type, config, emptyList())).isEmpty())
            assertNotNull(hintPlan(state(type, config, listOf(option("x", cell = 50)))))
        }
    }

    @Test fun `every new game has its own scene`() {
        types.forEach { assertTrue(it, sceneFor(it) != SceneKind.SKY) }
        assertEquals(12, fitLetters(100, 100f, 80)); assertEquals(80, fitLetters(1, 500f, 80))
    }
}
