package kz.oyla.app.ui.play

import kz.oyla.app.data.remote.dto.GameExerciseConfigDto
import kz.oyla.app.ui.session.AnswerUiModel
import kz.oyla.app.ui.session.ExerciseOptionUiModel
import kz.oyla.app.ui.session.ExerciseUiModel
import kz.oyla.app.ui.session.ExerciseUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TowersRulesTest {
    private fun plates(vararg numbers: Int) = numbers.mapIndexed { i, n -> ExerciseOptionUiModel("p$n", "$n", "", i + 1, sequenceIndex = n) }
    /** The levels of the contract (section 6.6), the third one with its biggest numbers at the high and the low plates. */
    private val variants = listOf(plates(1, 2, 3), plates(1, 2, 3, 4, 5), plates(10, 9, 8, 7, 6), plates(9, 10, 1, 8, 7), plates(1, 3, 2, 5, 4))
    private fun answer(id: String, n: Int, correct: Boolean, bricks: String) = AnswerUiModel(id, id, correct, n, 0, secondaryValue = bricks)

    @Test fun `a tower is right only with exactly as many bricks as the digit`() {
        val five = plates(5).single()
        assertTrue(towerAccepted(five, 5, emptySet()))
        listOf(0, 1, 4, 6, 7).forEach { assertFalse("$it", towerAccepted(five, it, emptySet())) }
        assertFalse("a finished plate is locked", towerAccepted(five, 5, setOf("p5")))
        assertEquals("the label is enough", 4, towerNumber(ExerciseOptionUiModel("x", " 4 ", "", 1)))
        assertFalse(towerAccepted(ExerciseOptionUiModel("x", "?", "", 1), 0, emptySet()))
    }

    @Test fun `every plate can get too many bricks but never more than the server takes`() {
        assertEquals(listOf(5, 7, 12, 12, 7), variants.map(::towerCap))
        variants.forEach { all -> all.forEach { assertTrue(towerCap(all) >= towerNumber(it) + 2) } }
        assertEquals(TOWER_LIMIT, towerCap(plates(40))); assertEquals(2, towerCap(emptyList()))
    }

    @Test fun `the highest tower stays on the canvas, under the instruction and off every digit`() {
        variants.forEach { all ->
            val board = TowersBoard(all.size, towerCap(all))
            for (i in all.indices) {
                val towerTop = board.brickTop(i, board.cap - 1) - TowersBoard.STUD
                assertTrue("tower $i of ${all.size} reaches $towerTop", towerTop >= TowersBoard.TOWER_TOP - .01f)
                assertEquals("bricks stand on the plate, above its digit", board.plateTop(i), board.brickTop(i, 0) + board.brickH, .01f)
                assertTrue("bricks are too thin to count", board.brickH >= 32f)
                assertTrue(board.checkTop(i) >= board.plateTop(i) + TowersBoard.PLATE_H)
                assertTrue(board.checkTop(i) + TowersBoard.CHECK_H <= 800f)
                val left = board.centerX(i) - board.plateW / 2f; val right = board.centerX(i) + board.plateW / 2f
                assertTrue(left >= 0f && right <= TowersBoard.SUPPLY_LEFT); assertTrue(board.brickW < board.plateW)
                // No other plate (nor its tower and button) shares the column.
                if (i > 0) assertTrue(board.centerX(i - 1) + board.plateW / 2f < left)
            }
        }
        assertTrue(TowersBoard.SUPPLY_LEFT + TowersBoard.SUPPLY_W <= 1280f && TowersBoard.SUPPLY_TOP + TowersBoard.SUPPLY_H <= 800f)
        assertTrue("the next brick is clear of the progress beads", TowersBoard.supplyHome.y > 86f)
    }

    @Test fun `the top brick is easy to hit and the digit under it still adds`() {
        variants.forEach { all ->
            val board = TowersBoard(all.size, towerCap(all))
            for (i in all.indices) for (bricks in 1..board.cap) {
                val (top, height) = board.removeZone(i, bricks)
                val brick = board.brickTop(i, bricks - 1)
                assertTrue("$i/$bricks covers the brick", top <= brick && top + height >= brick + board.brickH - .01f)
                assertTrue("$i/$bricks is ${height}px", height >= 50f)
                assertTrue("$i/$bricks reaches the digit", top + height <= board.plateTop(i) + .01f); assertTrue(top >= 142f)
            }
        }
    }

    @Test fun `a dropped brick lands in the column it was let go over`() {
        variants.forEach { all ->
            val board = TowersBoard(all.size, towerCap(all))
            all.indices.forEach { i ->
                assertEquals(i, board.plateAt(board.centerX(i), board.plateTop(i))); assertEquals(i, board.plateAt(board.centerX(i) - board.plateW / 2f, 300f))
            }
            val home = TowersBoard.supplyHome
            assertNull(board.plateAt(home.x + TowersBoard.SUPPLY_BRICK_W / 2f, home.y + TowersBoard.SUPPLY_BRICK_H / 2f))
            assertNull(board.plateAt(-5f, 400f)); assertNull(board.plateAt(600f, 60f))
        }
    }

    @Test fun `hint adds a brick, then points at the check button and never at a finished plate`() {
        val all = plates(3, 1, 2); val board = TowersBoard(3, 5)
        fun hint(bricks: Map<String, Int>, vararg done: String) = towersHintPlan(all, bricks, done.toSet()).single()
        // The same gesture whatever the digit: one brick, not three.
        val first = hint(emptyMap()) as HintStep.Drag
        assertEquals(board.centerX(0), first.toX, .1f); assertNull(board.plateAt(first.fromX, first.fromY)); assertEquals(0, board.plateAt(first.toX, first.toY))
        assertEquals(first, hint(mapOf("p3" to 0)))
        assertEquals(HintStep.Tap(board.centerX(0), board.checkTop(0) + TowersBoard.CHECK_H / 2f), hint(mapOf("p3" to 3)))
        assertEquals("a tower ready to check comes first", board.centerX(2), (hint(mapOf("p3" to 1, "p2" to 2)) as HintStep.Tap).x, .1f)
        assertEquals(board.centerX(1), (hint(mapOf("p3" to 3), "p3") as HintStep.Drag).toX, .1f)
        // Too high: build another one, and take a brick off when there is no other.
        assertEquals(board.centerX(1), (hint(mapOf("p3" to 5)) as HintStep.Drag).toX, .1f)
        val off = hint(mapOf("p2" to 4), "p3", "p1") as HintStep.Tap
        val (top, height) = board.removeZone(2, 4)
        assertTrue(off.x == board.centerX(2) && off.y in top..top + height)
        assertTrue(towersHintPlan(all, emptyMap(), setOf("p1", "p2", "p3")).isEmpty())
        assertTrue(towersHintPlan(emptyList(), emptyMap(), emptySet()).isEmpty())
    }

    @Test fun `the stage knows the game and its hint survives a broken variant`() {
        fun state(options: List<ExerciseOptionUiModel>) = ExerciseUiState(sessionExerciseId = "se",
            exercise = ExerciseUiModel("e", "", null, options, activityType = "TOWERS", gameConfig = GameExerciseConfigDto(generate = true, level = 1)))
        assertTrue(hintPlan(state(plates(1, 2, 3))).single() is HintStep.Drag)
        assertTrue(hintPlan(state(emptyList())).isEmpty()); assertTrue(hintPlan(state(listOf(ExerciseOptionUiModel("x", "", "", 1)))).isEmpty())
        assertEquals(SceneKind.MEADOW, sceneFor("TOWERS"))
    }

    @Test fun `the pult shows the last wrong tower of a plate`() {
        val log = listOf(answer("p5", 1, false, "4"), answer("p5", 2, false, "7"), answer("p2", 3, true, "2"))
        assertEquals("7", towerRejected("p5", log)?.secondaryValue)
        assertNull(towerRejected("p2", log)); assertNull(towerRejected("p1", log))
        assertNull(towerRejected("p5", log + answer("p5", 4, true, "5")))
    }
}
