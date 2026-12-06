package kz.oyla.server

import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.util.UUID
import kotlin.random.Random
import kotlinx.coroutines.runBlocking
import kz.oyla.server.model.ActivityType
import kz.oyla.server.model.CenterMembershipRecord
import kz.oyla.server.model.CenterRecord
import kz.oyla.server.model.CenterStatus
import kz.oyla.server.model.DeviceRole
import kz.oyla.server.model.ExerciseSnapshot
import kz.oyla.server.model.ExerciseSnapshotOption
import kz.oyla.server.model.ExerciseStatus
import kz.oyla.server.model.MembershipRole
import kz.oyla.server.model.MembershipStatus
import kz.oyla.server.model.SessionStatus
import kz.oyla.server.model.UserRecord
import kz.oyla.server.model.UserStatus
import kz.oyla.server.model.dto.AnswerExerciseRequest
import kz.oyla.server.model.dto.AnswerExerciseResponse
import kz.oyla.server.model.dto.BasketNeedDto
import kz.oyla.server.model.dto.CreateExerciseRequest
import kz.oyla.server.model.dto.CreateLessonTemplateRequest
import kz.oyla.server.model.dto.ExerciseOptionInput
import kz.oyla.server.model.dto.GameExerciseConfigDto
import kz.oyla.server.model.dto.LessonTemplateItemInput
import kz.oyla.server.model.dto.NextExerciseRequest
import kz.oyla.server.model.dto.ShowExerciseRequest
import kz.oyla.server.model.dto.StartExerciseRequest
import kz.oyla.server.model.dto.UpdateExerciseRequest
import kz.oyla.server.repository.InMemoryContentRepository
import kz.oyla.server.repository.InMemoryExerciseRepository
import kz.oyla.server.repository.InMemorySaasRepository
import kz.oyla.server.repository.SessionExerciseRecord
import kz.oyla.server.repository.SessionRecord
import kz.oyla.server.service.ApiException
import kz.oyla.server.service.AuthorizedSession
import kz.oyla.server.service.CenterContext
import kz.oyla.server.service.ContentService
import kz.oyla.server.service.ExerciseService
import kz.oyla.server.storage.LocalMediaStorage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Generated variants in sessions: snapshots, DTOs, judging, progress and journal labels of the new game types. */
class GeneratedGamesTest {

    // ---------- snapshots ----------

    @Test fun `generated content gets a fresh variant per lesson and keeps its constraints`() = runBlocking {
        val fixture = Fixture()
        val template = fixture.template(611, 307, 310)
        val first = fixture.content.snapshotTemplate(fixture.center, template).exercises
        val second = fixture.content.snapshotTemplate(fixture.center, template).exercises
        assertNotEquals(first.map { it.options.map { option -> option.id } }, second.map { it.options.map { option -> option.id } })
        val oddOne = first[0]
        assertEquals("animal", oddOne.gameConfig?.category); assertEquals("Животные", oddOne.gameConfig?.categoryLabel); assertTrue(oddOne.gameConfig!!.generate)
        assertEquals(1, oddOne.options.count { it.id == oddOne.correctOptionId })
        assertTrue(oddOne.options.none { it.id.startsWith("00000000-0000-0000-0000-") })
        assertEquals("Р", first[1].gameConfig?.sound)
        first[1].options.forEach { assertEquals(it.label!!.uppercase().contains("Р"), it.isTarget) }
        assertEquals("exercise_fish", first[2].gameConfig?.imageAssetKey)
        assertEquals(first[2].gameConfig?.countValue.toString(), first[2].options.single { it.id == first[2].correctOptionId }.label)
    }

    @Test fun `session DTO carries the new fields to both tablets`() = runBlocking {
        val fixture = Fixture(); fixture.load(792, 781, 771, 761)
        fixture.startCurrent()
        val arrows = checkNotNull(fixture.state(DeviceRole.CHILD).exercise)
        assertEquals("ARROWS", arrows.activityType)
        assertEquals(5, arrows.gameConfig?.gridSize); assertEquals(0, arrows.gameConfig?.startCell); assertEquals(2, arrows.gameConfig?.blockedCells?.size)
        assertEquals(true, arrows.gameConfig?.diagonals); assertEquals(true, arrows.gameConfig?.generate); assertEquals(2, arrows.gameConfig?.level)
        assertTrue(arrows.options.all { it.cellIndex != null && it.isTarget == null })
        assertNull(fixture.state(DeviceRole.SPECIALIST).correctOptionId)
        fixture.solveCurrent(); fixture.next(); fixture.startCurrent()

        val missing = checkNotNull(fixture.state(DeviceRole.CHILD).exercise)
        assertEquals(1, missing.options.count { it.isTarget == true }); assertTrue(missing.options.all { it.isTarget != null && it.cellIndex != null })
        fixture.solveCurrent(); fixture.next(); fixture.startCurrent()

        val house = checkNotNull(fixture.state(DeviceRole.SPECIALIST).exercise)
        assertNotNull(house.gameConfig?.category); assertNotNull(house.gameConfig?.categoryLabel)
        assertEquals(4, house.options.count { it.isTarget == true })
        fixture.solveCurrent(); fixture.next(); fixture.startCurrent()

        val basket = checkNotNull(fixture.state(DeviceRole.CHILD).exercise)
        assertEquals("basket", basket.gameConfig?.container); assertEquals(2, basket.gameConfig?.requirements?.size)
        assertTrue(basket.options.all { it.isTarget == null && it.imageAssetKey.isNotEmpty() })
    }

    // ---------- choice-like ----------

    @Test fun `MATH PAIRS and PARTS are judged like a single choice`() = runBlocking {
        val fixture = Fixture(); fixture.load(705, 711, 721)
        for (expected in listOf(ActivityType.MATH, ActivityType.PAIRS, ActivityType.PARTS)) {
            fixture.startCurrent()
            val snapshot = fixture.snapshot(); val dto = checkNotNull(fixture.state(DeviceRole.CHILD).exercise)
            assertEquals(expected.name, dto.activityType)
            assertNull(fixture.state(DeviceRole.CHILD).correctOptionId)
            assertEquals(snapshot.correctOptionId, fixture.state(DeviceRole.SPECIALIST).correctOptionId)
            val config = checkNotNull(dto.gameConfig)
            when (expected) {
                ActivityType.MATH -> { assertEquals("×", config.mathOp); assertEquals((config.operandA!! * config.operandB!!).toString(), fixture.correctLabel()) }
                ActivityType.PAIRS -> assertEquals((config.operandA!! * config.operandB!!).toString(), fixture.correctLabel())
                else -> assertEquals(config.imageAssetKey, snapshot.options.single { it.id == snapshot.correctOptionId }.localImageAssetKey)
            }
            assertApiError(400) { fixture.answer("foreign") }
            val wrong = fixture.answer(snapshot.options.first { it.id != snapshot.correctOptionId }.id)
            assertFalse(wrong.isCorrect); assertEquals(0, wrong.progressDone); assertEquals(1, wrong.progressTotal)
            val right = fixture.answer(checkNotNull(snapshot.correctOptionId))
            assertTrue(right.isCorrect); assertEquals(ExerciseStatus.COMPLETED, right.exerciseStatus); assertEquals(fixture.correctLabel(), right.selectedOptionLabel)
            if (expected != ActivityType.PARTS) fixture.next()
        }
        val summary = fixture.service.summary(fixture.specialist)
        assertEquals(listOf(ActivityType.MATH, ActivityType.PAIRS, ActivityType.PARTS), summary.exercises.map { it.activityType })
        assertTrue(summary.exercises.all { it.attemptCount == 2 && it.incorrectAttempts == 1 && !it.firstAttemptCorrect })
        assertTrue(summary.exercises[0].correctOptionLabel.toInt() > 0)
    }

    // ---------- multi-step ----------

    @Test fun `TYPE_WORD accepts the next letter and allows pressing the same key again`() = runBlocking {
        val fixture = Fixture()
        val exercise = fixture.create(ActivityType.TYPE_WORD, GameExerciseConfigDto(generate = true, level = 1, word = "мама", imageAssetKey = "exercise_cat"))
        assertEquals("МАМА", exercise.gameConfig?.word)
        fixture.loadCreated(exercise.id); fixture.startCurrent()
        val keys = fixture.snapshot().options.associate { it.label!! to it.id }
        assertEquals(8, keys.size); assertEquals("МАМА", fixture.state(DeviceRole.CHILD).exercise?.gameConfig?.word)
        val wrong = fixture.answer(keys.getValue("А"))
        assertFalse(wrong.isCorrect); assertEquals(0, wrong.progressDone); assertEquals(4, wrong.progressTotal); assertEquals("А", wrong.selectedOptionLabel)
        assertTrue(fixture.answer(keys.getValue("М")).isCorrect)
        assertTrue(fixture.answer(keys.getValue("А")).isCorrect)
        val again = fixture.answer(keys.getValue("М"))
        assertTrue(again.isCorrect); assertEquals(3, again.progressDone)
        assertApiError(400) { fixture.answer("foreign") }
        val done = fixture.answer(keys.getValue("А"))
        assertEquals(ExerciseStatus.COMPLETED, done.exerciseStatus); assertEquals(4, done.progressDone)
        assertEquals(listOf("М", "А", "М", "А").map { keys.getValue(it) }, fixture.state(DeviceRole.CHILD).solvedOptionIds)
    }

    @Test fun `PHONETICS checks the colour, rejects unknown colours and repeats`() = runBlocking {
        val fixture = Fixture()
        val exercise = fixture.create(ActivityType.PHONETICS, GameExerciseConfigDto(generate = true, level = 2, word = "Кит"))
        fixture.loadCreated(exercise.id); fixture.startCurrent()
        val letters = fixture.snapshot().options.sortedBy { it.position }
        assertEquals(listOf("К", "И", "Т"), letters.map { it.label }); assertEquals(listOf("C", "V", "C"), letters.map { it.groupKey })
        assertEquals(listOf("V", "C"), fixture.state(DeviceRole.CHILD).exercise?.gameConfig?.groupLabels)
        val wrong = fixture.answer(letters[0].id, "V")
        assertFalse(wrong.isCorrect); assertEquals("К → красный", wrong.selectedOptionLabel); assertEquals("V", wrong.secondaryValue); assertEquals(3, wrong.progressTotal)
        assertApiError(400) { fixture.answer(letters[0].id, "S") } // green is gone
        assertApiError(400) { fixture.answer(letters[0].id, null) }
        val right = fixture.answer(letters[0].id, "C")
        assertTrue(right.isCorrect); assertEquals("К → синий", right.selectedOptionLabel); assertEquals(1, right.progressDone)
        assertApiError(409) { fixture.answer(letters[0].id, "C") }
        fixture.answer(letters[1].id, "V")
        val done = fixture.answer(letters[2].id, "C")
        assertEquals(ExerciseStatus.COMPLETED, done.exerciseStatus); assertEquals("Т → синий", done.selectedOptionLabel)
    }

    @Test fun `LABEL_SCENE matches words to objects`() = runBlocking {
        val fixture = Fixture(); fixture.load(751); fixture.startCurrent()
        val objects = fixture.snapshot().options
        assertEquals(3, objects.size)
        val wrong = fixture.answer(objects[0].id, objects[1].id)
        assertFalse(wrong.isCorrect); assertEquals("${objects[0].label} → ${objects[1].label}", wrong.selectedOptionLabel)
        assertApiError(400) { fixture.answer(objects[0].id, "foreign") }
        assertTrue(fixture.answer(objects[0].id, objects[0].id).isCorrect)
        assertApiError(409) { fixture.answer(objects[0].id, objects[0].id) }
        fixture.answer(objects[1].id, objects[1].id)
        val done = fixture.answer(objects[2].id, objects[2].id)
        assertEquals(ExerciseStatus.COMPLETED, done.exerciseStatus); assertEquals(3, done.progressDone); assertEquals(3, done.progressTotal)
    }

    @Test fun `BASKET accepts only needed food up to the required count`() = runBlocking {
        val fixture = Fixture()
        val exercise = fixture.create(ActivityType.BASKET, GameExerciseConfigDto(generate = true, level = 1,
            requirements = listOf(BasketNeedDto("exercise_banana", "", 2), BasketNeedDto("exercise_apple", "", 1))))
        assertEquals(listOf("банан", "яблоко"), exercise.gameConfig?.requirements?.map { it.label })
        fixture.loadCreated(exercise.id); fixture.startCurrent()
        val options = fixture.snapshot().options
        val bananas = options.filter { it.localImageAssetKey == "exercise_banana" }; val apples = options.filter { it.localImageAssetKey == "exercise_apple" }
        val distractor = options.first { it.localImageAssetKey != "exercise_banana" && it.localImageAssetKey != "exercise_apple" }
        val notNeeded = fixture.answer(distractor.id)
        assertFalse(notNeeded.isCorrect); assertEquals(0, notNeeded.progressDone); assertEquals(3, notNeeded.progressTotal)
        // Level 1 adds one surplus item of a needed kind: once that kind is complete, the extra one is refused.
        val (surplusKind, need) = if (bananas.size > 2) bananas to 2 else apples to 1
        surplusKind.take(need).forEach { assertTrue(fixture.answer(it.id).isCorrect) }
        assertApiError(409) { fixture.answer(surplusKind[0].id) }
        assertFalse(fixture.answer(surplusKind[need].id).isCorrect)
        val rest = if (surplusKind === bananas) apples.take(1) else bananas.take(2)
        var last: AnswerExerciseResponse? = null
        rest.forEach { last = fixture.answer(it.id) }
        assertEquals(ExerciseStatus.COMPLETED, last?.exerciseStatus); assertEquals(3, last?.progressDone)
    }

    @Test fun `CATEGORY_HOUSE and MISSING behave like POP`() = runBlocking {
        val fixture = Fixture(); fixture.load(772, 782)
        for (expectedTargets in listOf(6, 2)) {
            fixture.startCurrent()
            val options = fixture.snapshot().options
            val targets = options.filter { it.isTarget == true }; val other = options.first { it.isTarget == false }
            assertEquals(expectedTargets, targets.size)
            val wrong = fixture.answer(other.id)
            assertFalse(wrong.isCorrect); assertEquals(other.label, wrong.selectedOptionLabel); assertEquals(expectedTargets, wrong.progressTotal)
            assertTrue(fixture.answer(targets[0].id).isCorrect)
            assertApiError(409) { fixture.answer(targets[0].id) }
            var last: AnswerExerciseResponse? = null
            targets.drop(1).forEach { last = fixture.answer(it.id) }
            assertEquals(ExerciseStatus.COMPLETED, (last ?: error("no answer")).exerciseStatus)
            assertEquals(targets.map { it.id }, fixture.state(DeviceRole.CHILD).solvedOptionIds)
            if (expectedTargets == 6) fixture.next()
        }
    }

    @Test fun `PARKING checks the spot colour`() = runBlocking {
        val fixture = Fixture(); fixture.load(787); fixture.startCurrent()
        val cars = fixture.snapshot().options; val palette = fixture.snapshot().gameConfig!!.groupLabels
        assertEquals(5, cars.size); assertEquals(5, palette.size)
        val car = cars[0]; val otherColor = palette.first { it != car.groupKey }
        val wrong = fixture.answer(car.id, otherColor)
        assertFalse(wrong.isCorrect); assertTrue(wrong.selectedOptionLabel.endsWith(" место")); assertTrue(wrong.selectedOptionLabel.startsWith("${car.label} → "))
        assertApiError(400) { fixture.answer(car.id, "BLACK") }
        val right = fixture.answer(car.id, car.groupKey)
        assertTrue(right.isCorrect); assertEquals(1, right.progressDone); assertEquals(5, right.progressTotal)
        assertApiError(409) { fixture.answer(car.id, car.groupKey) }
        var last: AnswerExerciseResponse? = null
        cars.drop(1).forEach { last = fixture.answer(it.id, it.groupKey) }
        assertEquals(ExerciseStatus.COMPLETED, last?.exerciseStatus)
    }

    @Test fun `PARKING journal label names the colours`() = runBlocking {
        val fixture = Fixture(); fixture.loadSnapshots(listOf(ExerciseSnapshot("x", ActivityType.PARKING, "Парковка", "Поставь", options = listOf(
            ExerciseSnapshotOption("car-red", "красная машинка", position = 1, groupKey = "RED"), ExerciseSnapshotOption("car-blue", "синяя машинка", position = 2, groupKey = "BLUE")),
            gameConfig = kz.oyla.server.model.GameExerciseConfig(generate = true, level = 1, groupLabels = listOf("BLUE", "RED")))))
        fixture.startCurrent()
        assertEquals("красная машинка → синее место", fixture.answer("car-red", "BLUE").selectedOptionLabel)
        assertEquals("красная машинка → красное место", fixture.answer("car-red", "RED").selectedOptionLabel)
    }

    @Test fun `ARROWS collects candies in order and counts crashes as mistakes`() = runBlocking {
        val fixture = Fixture(); fixture.load(793); fixture.startCurrent()
        val candies = fixture.snapshot().options.sortedBy { it.position }
        assertEquals(3, candies.size)
        val crash = fixture.answer("CRASH")
        assertFalse(crash.isCorrect); assertEquals("Врезался", crash.selectedOptionLabel); assertEquals(0, crash.progressDone); assertEquals(3, crash.progressTotal)
        assertFalse(fixture.answer(candies[1].id).isCorrect)
        val first = fixture.answer(candies[0].id)
        assertTrue(first.isCorrect); assertEquals("Конфета 1", first.selectedOptionLabel); assertEquals(1, first.progressDone)
        assertFalse(fixture.answer(candies[0].id).isCorrect)
        assertApiError(400) { fixture.answer("foreign") }
        assertTrue(fixture.answer(candies[1].id).isCorrect)
        val done = fixture.answer(candies[2].id)
        assertEquals(ExerciseStatus.COMPLETED, done.exerciseStatus); assertEquals(3, done.progressDone)
        assertEquals(candies.map { it.id }, fixture.state(DeviceRole.SPECIALIST).solvedOptionIds)
    }

    @Test fun `a lesson of every new type completes and summarises`() = runBlocking {
        val fixture = Fixture(); val ids = listOf(701, 712, 722, 732, 743, 753, 763, 773, 783, 788, 791)
        fixture.load(*ids.toIntArray())
        ids.forEachIndexed { index, _ ->
            fixture.startCurrent(); fixture.solveCurrent()
            assertEquals(ExerciseStatus.COMPLETED, fixture.current().status)
            if (index < ids.lastIndex) fixture.next()
        }
        val summary = fixture.service.summary(fixture.specialist)
        assertEquals(ids.size, summary.completedExercises); assertEquals(ids.size, summary.firstAttemptCorrectCount)
        assertEquals(listOf(ActivityType.MATH, ActivityType.PAIRS, ActivityType.PARTS, ActivityType.TYPE_WORD, ActivityType.PHONETICS, ActivityType.LABEL_SCENE,
            ActivityType.BASKET, ActivityType.CATEGORY_HOUSE, ActivityType.MISSING, ActivityType.PARKING, ActivityType.ARROWS), summary.exercises.map { it.activityType })
    }

    // ---------- time, order, directions, cells (V18) ----------

    @Test fun `CLOCK is judged like a single choice`() = runBlocking {
        val fixture = Fixture(); fixture.load(1012); fixture.startCurrent()
        val snapshot = fixture.snapshot(); val dto = checkNotNull(fixture.state(DeviceRole.CHILD).exercise)
        assertEquals("CLOCK", dto.activityType)
        val config = checkNotNull(dto.gameConfig)
        assertEquals("%02d:%02d".format(config.operandA, config.operandB), fixture.correctLabel())
        assertTrue(config.operandB in setOf(0, 15, 30, 45))
        assertNull(fixture.state(DeviceRole.CHILD).correctOptionId)
        assertEquals(snapshot.correctOptionId, fixture.state(DeviceRole.SPECIALIST).correctOptionId)
        val wrongOption = snapshot.options.first { it.id != snapshot.correctOptionId }
        val wrong = fixture.answer(wrongOption.id)
        assertFalse(wrong.isCorrect); assertEquals(wrongOption.label, wrong.selectedOptionLabel); assertEquals(0, wrong.progressDone); assertEquals(1, wrong.progressTotal)
        val right = fixture.answer(checkNotNull(snapshot.correctOptionId))
        assertTrue(right.isCorrect); assertEquals(ExerciseStatus.COMPLETED, right.exerciseStatus); assertEquals(fixture.correctLabel(), right.selectedOptionLabel)
    }

    @Test fun `HEIGHTS asks for the lowest and the highest child`() = runBlocking {
        val fixture = Fixture(); fixture.load(1003); fixture.startCurrent()
        val children = fixture.snapshot().options
        assertEquals(6, children.size); assertEquals(listOf("LOW", "HIGH"), fixture.state(DeviceRole.CHILD).exercise?.gameConfig?.groupLabels)
        val dto = checkNotNull(fixture.state(DeviceRole.CHILD).exercise)
        assertEquals(children.map { it.sequenceIndex }, dto.options.map { it.sequenceIndex }); assertTrue(dto.options.all { it.groupKey in setOf("BOY", "GIRL") })
        val lowest = children.minBy { it.sequenceIndex!! }; val highest = children.maxBy { it.sequenceIndex!! }
        val wrong = fixture.answer(highest.id, "LOW")
        assertFalse(wrong.isCorrect); assertEquals("Самый низкий → ${highest.label}", wrong.selectedOptionLabel); assertEquals("LOW", wrong.secondaryValue)
        assertEquals(0, wrong.progressDone); assertEquals(2, wrong.progressTotal)
        assertApiError(400) { fixture.answer(lowest.id, "MIDDLE") }
        assertApiError(400) { fixture.answer(lowest.id) }
        assertApiError(400) { fixture.answer("foreign", "LOW") }
        val low = fixture.answer(lowest.id, "LOW")
        assertTrue(low.isCorrect); assertEquals(1, low.progressDone); assertEquals(ExerciseStatus.RUNNING, low.exerciseStatus)
        assertApiError(409) { fixture.answer(lowest.id, "LOW") }
        assertFalse(fixture.answer(lowest.id, "HIGH").isCorrect)
        val high = fixture.answer(highest.id, "HIGH")
        assertTrue(high.isCorrect); assertEquals("Самый высокий → ${highest.label}", high.selectedOptionLabel)
        assertEquals(2, high.progressDone); assertEquals(ExerciseStatus.COMPLETED, high.exerciseStatus)
        assertEquals(listOf(lowest.id, highest.id), fixture.state(DeviceRole.CHILD).solvedOptionIds)
    }

    @Test fun `SEQUENCE keeps the shown order and accepts a card only in its own cell`() = runBlocking {
        val fixture = Fixture(); fixture.load(1023); fixture.startCurrent()
        val events = fixture.snapshot().options
        assertEquals(5, events.size)
        val dto = checkNotNull(fixture.state(DeviceRole.CHILD).exercise)
        // The tablet gets the cards in the shown order, not sorted by their correct place.
        assertEquals(events.map { it.id }, dto.options.map { it.id }); assertEquals(events.map { it.position }, dto.options.map { it.position })
        assertNotEquals(events.sortedBy { it.position }.map { it.id }, dto.options.map { it.id })
        assertEquals(events.map { it.groupKey }, dto.options.map { it.groupKey }); assertTrue(dto.options.all { it.imageAssetKey.startsWith("exercise_day_") })
        val first = events.first(); val wrongCell = if (first.position == 1) 2 else 1
        val wrong = fixture.answer(first.id, wrongCell.toString())
        assertFalse(wrong.isCorrect); assertEquals("${first.label} → $wrongCell", wrong.selectedOptionLabel); assertEquals(5, wrong.progressTotal)
        listOf("0", "6", "x", null).forEach { cell -> assertApiError(400) { fixture.answer(first.id, cell) } }
        val right = fixture.answer(first.id, first.position.toString())
        assertTrue(right.isCorrect); assertEquals(1, right.progressDone)
        assertApiError(409) { fixture.answer(first.id, first.position.toString()) }
        var last: AnswerExerciseResponse? = null
        events.drop(1).forEach { last = fixture.answer(it.id, it.position.toString()) }
        assertEquals(ExerciseStatus.COMPLETED, last?.exerciseStatus); assertEquals(5, last?.progressDone)
    }

    @Test fun `DIRECTIONS connects every car with an arrow of its direction`() = runBlocking {
        val fixture = Fixture(); fixture.load(1033); fixture.startCurrent()
        val cars = fixture.snapshot().options; val arrows = fixture.snapshot().gameConfig!!.groupLabels
        assertEquals(9, cars.size); assertEquals(cars.map { it.groupKey!! }.sorted(), arrows.sorted())
        assertEquals(arrows, fixture.state(DeviceRole.CHILD).exercise?.gameConfig?.groupLabels)
        val car = cars[0]; val otherArrow = arrows.first { it != car.groupKey }
        val wrong = fixture.answer(car.id, otherArrow)
        assertFalse(wrong.isCorrect); assertEquals(otherArrow, wrong.secondaryValue); assertEquals(9, wrong.progressTotal)
        assertTrue(wrong.selectedOptionLabel, wrong.selectedOptionLabel.endsWith(" → " + mapOf("N" to "↑", "NE" to "↗", "E" to "→", "SE" to "↘", "S" to "↓", "SW" to "↙", "W" to "←", "NW" to "↖").getValue(otherArrow)))
        assertApiError(400) { fixture.answer(car.id, "UP") }
        assertApiError(400) { fixture.answer(car.id) }
        val right = fixture.answer(car.id, car.groupKey)
        assertTrue(right.isCorrect); assertEquals(1, right.progressDone)
        assertApiError(409) { fixture.answer(car.id, car.groupKey) }
        var last: AnswerExerciseResponse? = null
        cars.drop(1).forEach { last = fixture.answer(it.id, it.groupKey) }
        assertEquals(ExerciseStatus.COMPLETED, last?.exerciseStatus); assertEquals(9, last?.progressDone)
    }

    @Test fun `GRID_MATH paints only the answer cells`() = runBlocking {
        val fixture = Fixture(); fixture.load(1043); fixture.startCurrent()
        val options = fixture.snapshot().options; val config = fixture.snapshot().gameConfig!!
        assertEquals(4, config.gridSize); assertTrue(config.mathOp in setOf("+", "-"))
        val answer = options.filter { it.groupKey == "R" }
        assertEquals(16, answer.size)
        val targets = answer.filter { it.isTarget == true }; val empty = answer.first { it.isTarget == false }
        val dto = checkNotNull(fixture.state(DeviceRole.CHILD).exercise)
        assertTrue(dto.options.all { it.cellIndex != null && it.isTarget != null })
        assertEquals(targets.map { it.id }, dto.options.filter { it.isTarget == true }.map { it.id })
        assertEquals(config.mathOp, dto.gameConfig?.mathOp); assertEquals(4, dto.gameConfig?.gridSize)
        assertApiError(400) { fixture.answer(options.first { it.groupKey == "A" }.id) }
        val wrong = fixture.answer(empty.id)
        assertFalse(wrong.isCorrect); assertEquals("Клетка ${empty.cellIndex!! / 4 + 1}-${empty.cellIndex!! % 4 + 1}", wrong.selectedOptionLabel)
        assertEquals(targets.size, wrong.progressTotal)
        assertTrue(fixture.answer(targets[0].id).isCorrect)
        assertApiError(409) { fixture.answer(targets[0].id) }
        var last: AnswerExerciseResponse? = null
        targets.drop(1).forEach { last = fixture.answer(it.id) }
        assertEquals(ExerciseStatus.COMPLETED, (last ?: fixture.state(DeviceRole.CHILD).latestAnswer)?.exerciseStatus)
        assertEquals(targets.map { it.id }, fixture.state(DeviceRole.SPECIALIST).solvedOptionIds)
    }

    @Test fun `V18 journal labels follow the contract`() = runBlocking {
        val fixture = Fixture()
        fun option(id: String, label: String?, position: Int, groupKey: String? = null, sequenceIndex: Int? = null, isTarget: Boolean? = null, cellIndex: Int? = null) =
            ExerciseSnapshotOption(id, label, position = position, groupKey = groupKey, sequenceIndex = sequenceIndex, isTarget = isTarget, cellIndex = cellIndex)
        fun config(level: Int = 1) = kz.oyla.server.model.GameExerciseConfig(generate = true, level = level)
        fixture.loadSnapshots(listOf(
            ExerciseSnapshot("h", ActivityType.HEIGHTS, "Кто выше?", "Найди", options = listOf(option("c1", "1-й", 1, "BOY", 5), option("c2", "2-й", 2, "GIRL", 3)),
                gameConfig = config().copy(groupLabels = listOf("LOW", "HIGH"))),
            ExerciseSnapshot("s", ActivityType.SEQUENCE, "Распорядок", "Расставь", options = listOf(
                option("lunch", "Обед", 2, "13:00"), option("wake", "Проснулся", 1, "07:00"))),
            ExerciseSnapshot("d", ActivityType.DIRECTIONS, "Машины", "Соедини", options = listOf(option("red", "RED", 1, "NE"), option("teal", "TEAL", 2, "S")),
                gameConfig = config().copy(groupLabels = listOf("S", "NE"))),
            ExerciseSnapshot("g", ActivityType.GRID_MATH, "Узоры", "Закрась", options = listOf(option("a", null, 1, "A", cellIndex = 5), option("r5", null, 2, "R", isTarget = true, cellIndex = 5),
                option("r0", null, 3, "R", isTarget = false, cellIndex = 0)), gameConfig = config().copy(gridSize = 3, mathOp = "+"))
        ))
        fixture.startCurrent()
        assertEquals("Самый низкий → 2-й", fixture.answer("c2", "LOW").selectedOptionLabel)
        assertEquals("Самый высокий → 1-й", fixture.answer("c1", "HIGH").selectedOptionLabel)
        fixture.next(); fixture.startCurrent()
        assertEquals(listOf("lunch", "wake"), fixture.state(DeviceRole.CHILD).exercise?.options?.map { it.id })
        assertEquals("Обед → 1", fixture.answer("lunch", "1").selectedOptionLabel)
        assertEquals("Обед → 2", fixture.answer("lunch", "2").selectedOptionLabel)
        assertEquals("Проснулся → 1", fixture.answer("wake", "1").selectedOptionLabel)
        fixture.next(); fixture.startCurrent()
        assertEquals("Красная → ↓", fixture.answer("red", "S").selectedOptionLabel)
        assertEquals("Красная → ↗", fixture.answer("red", "NE").selectedOptionLabel)
        assertEquals("Бирюзовая → ↓", fixture.answer("teal", "S").selectedOptionLabel)
        fixture.next(); fixture.startCurrent()
        assertEquals("Клетка 1-1", fixture.answer("r0").selectedOptionLabel)
        val done = fixture.answer("r5")
        assertEquals("Клетка 2-3", done.selectedOptionLabel); assertEquals(ExerciseStatus.COMPLETED, done.exerciseStatus)
    }

    @Test fun `a lesson of every V18 game at every level completes`() = runBlocking {
        val fixture = Fixture(seed = 5); val ids = listOf(1001, 1011, 1021, 1031, 1041, 1002, 1012, 1022, 1032, 1042, 1003, 1013, 1023, 1033, 1043)
        fixture.load(*ids.toIntArray())
        ids.forEachIndexed { index, _ ->
            fixture.startCurrent(); fixture.solveCurrent()
            assertEquals(ExerciseStatus.COMPLETED, fixture.current().status)
            if (index < ids.lastIndex) fixture.next()
        }
        val summary = fixture.service.summary(fixture.specialist)
        assertEquals(ids.size, summary.completedExercises); assertEquals(ids.size, summary.firstAttemptCorrectCount)
        assertEquals(List(3) { listOf(ActivityType.HEIGHTS, ActivityType.CLOCK, ActivityType.SEQUENCE, ActivityType.DIRECTIONS, ActivityType.GRID_MATH) }.flatten(), summary.exercises.map { it.activityType })
    }

    @Test fun `V18 types are generated only and GRID_MATH keeps its operator`() = runBlocking {
        val fixture = Fixture()
        V18Types.forEach { type ->
            assertRejected(fixture, type, GameExerciseConfigDto(), "Это упражнение составляется автоматически: включите генерацию и выберите уровень от 1 до 3")
            assertRejected(fixture, type, GameExerciseConfigDto(generate = true), "Выберите уровень сложности от 1 до 3")
            assertRejected(fixture, type, GameExerciseConfigDto(generate = true, level = 0), "Уровень сложности должен быть от 1 до 3")
            assertRejected(fixture, type, GameExerciseConfigDto(generate = true, level = 1), "Варианты этого упражнения составляются автоматически", listOf(ExerciseOptionInput(label = "07:00")))
            val created = fixture.create(type, GameExerciseConfigDto(generate = true, level = 3, mathOp = "-", operandA = 7, gridSize = 5, groupLabels = listOf("LOW")))
            assertEquals(true, created.gameConfig?.generate); assertEquals(3, created.gameConfig?.level)
            // Only the level (and the GRID_MATH operator) is kept.
            assertEquals(if (type == ActivityType.GRID_MATH) "-" else null, created.gameConfig?.mathOp)
            assertNull(created.gameConfig?.operandA); assertNull(created.gameConfig?.gridSize); assertEquals(emptyList<String>(), created.gameConfig?.groupLabels)
        }
        assertRejected(fixture, ActivityType.GRID_MATH, GameExerciseConfigDto(generate = true, level = 2, mathOp = "×"), "Действие должно быть +, - или ±")
        listOf("+", "±", " ").forEach { op -> fixture.create(ActivityType.GRID_MATH, GameExerciseConfigDto(generate = true, level = 2, mathOp = op)) }
        val minus = fixture.create(ActivityType.GRID_MATH, GameExerciseConfigDto(generate = true, level = 1, mathOp = "-"))
        fixture.loadCreated(minus.id)
        val snapshot = fixture.snapshot()
        assertEquals("-", snapshot.gameConfig?.mathOp); assertEquals(3, snapshot.gameConfig?.gridSize)
    }

    // ---------- content API ----------

    @Test fun `new types must be generated with a level and no options`() = runBlocking {
        val fixture = Fixture()
        assertRejected(fixture, ActivityType.MATH, GameExerciseConfigDto(), "Это упражнение составляется автоматически: включите генерацию и выберите уровень от 1 до 3")
        assertRejected(fixture, ActivityType.MATH, GameExerciseConfigDto(generate = true), "Выберите уровень сложности от 1 до 3")
        assertRejected(fixture, ActivityType.ARROWS, GameExerciseConfigDto(generate = true, level = 4), "Уровень сложности должен быть от 1 до 3")
        assertRejected(fixture, ActivityType.PARKING, GameExerciseConfigDto(generate = true, level = 1), "Варианты этого упражнения составляются автоматически", listOf(ExerciseOptionInput(label = "машинка")))
        assertRejected(fixture, ActivityType.MAZE, GameExerciseConfigDto(generate = true, level = 1, mazeLayout = "wave"), "Для этого вида упражнения генерация недоступна")
        assertRejected(fixture, ActivityType.CATEGORY_HOUSE, GameExerciseConfigDto(generate = true, level = 1, category = "динозавры"), "Неизвестная категория картинок")
        assertRejected(fixture, ActivityType.POP, GameExerciseConfigDto(generate = true, level = 1, sound = "Щ"), "Нет картинок со звуком Щ")
        assertRejected(fixture, ActivityType.PHONETICS, GameExerciseConfigDto(generate = true, level = 2, word = "мышь"), "Для раскраски звуков нужно слово без Ь и Ъ")
        assertRejected(fixture, ActivityType.MATH, GameExerciseConfigDto(generate = true, level = 1, mathOp = "÷"), "Действие должно быть +, -, × или ±")
        ActivityType.entries.filter { it.name in NewTypes }.forEach { type ->
            val created = fixture.create(type, GameExerciseConfigDto(generate = true, level = 2))
            assertEquals(type, created.activityType); assertEquals(true, created.gameConfig?.generate); assertEquals(2, created.gameConfig?.level)
        }
    }

    @Test fun `existing types may be generated from constraints and keep their old rules otherwise`() = runBlocking {
        val fixture = Fixture()
        val odd = fixture.create(ActivityType.ODD_ONE, GameExerciseConfigDto(generate = true, level = 2, category = "Фрукты", word = "лишнее"))
        assertEquals("fruit", odd.gameConfig?.category); assertEquals("Фрукты", odd.gameConfig?.categoryLabel); assertNull(odd.gameConfig?.word); assertTrue(odd.options.isEmpty())
        val count = fixture.create(ActivityType.COUNT, GameExerciseConfigDto(generate = true, imageAssetKey = "exercise_duck"))
        assertNull(count.gameConfig?.level)
        fixture.loadCreated(count.id)
        val snapshot = fixture.snapshot()
        assertEquals("exercise_duck", snapshot.gameConfig?.imageAssetKey); assertTrue(snapshot.gameConfig!!.countValue!! in 1..5)
        // Without generate the hand-made rules still apply.
        val error = runCatching { fixture.create(ActivityType.ODD_ONE, GameExerciseConfigDto()) }.exceptionOrNull()
        assertEquals("«Что лишнее» требует от 3 до 6 вариантов", (error as ApiException).clientMessage)
        // Irrelevant fields are dropped and updates are revalidated.
        val parking = fixture.create(ActivityType.PARKING, GameExerciseConfigDto(generate = true, level = 1, word = "КОТ", gridSize = 5))
        assertNull(parking.gameConfig?.word); assertNull(parking.gameConfig?.gridSize)
        val arrows = fixture.create(ActivityType.ARROWS, GameExerciseConfigDto(generate = true, level = 1, gridSize = 6, diagonals = true))
        assertEquals(6, arrows.gameConfig?.gridSize); assertEquals(true, arrows.gameConfig?.diagonals)
        val updated = fixture.content.updateExercise(fixture.context, UUID.fromString(arrows.id), UpdateExerciseRequest(gameConfig = GameExerciseConfigDto(generate = true, level = 3)), null)
        assertEquals(3, updated.gameConfig?.level); assertNull(updated.gameConfig?.gridSize)
        val rejected = runCatching { fixture.content.updateExercise(fixture.context, UUID.fromString(arrows.id), UpdateExerciseRequest(gameConfig = GameExerciseConfigDto(level = 1)), null) }.exceptionOrNull()
        assertEquals("VALIDATION_ERROR", (rejected as ApiException).errorCode)
    }

    // ---------- helpers ----------

    private suspend fun assertRejected(fixture: Fixture, type: ActivityType, config: GameExerciseConfigDto, message: String, options: List<ExerciseOptionInput> = emptyList()) {
        val error = runCatching { fixture.create(type, config, options) }.exceptionOrNull()
        assertTrue("$type $config must be rejected but was $error", error is ApiException)
        assertEquals("VALIDATION_ERROR", (error as ApiException).errorCode)
        assertEquals(message, error.clientMessage)
    }

    private suspend fun assertApiError(code: Int, block: suspend () -> Unit) {
        val error = runCatching { block() }.exceptionOrNull()
        assertTrue("expected ApiException $code but was $error", error is ApiException)
        assertEquals(code, (error as ApiException).httpCode)
    }

    private class Fixture(seed: Int = 11) {
        val clock = FixedClock(Instant.parse("2026-11-20T09:00:00Z"))
        val repository = InMemoryContentRepository()
        val content = ContentService(repository, InMemorySaasRepository(), LocalMediaStorage("build/test-media-generated"), clock, Random(seed))
        val exercises = InMemoryExerciseRepository()
        val service = ExerciseService(exercises, clock)
        val center: UUID = UUID.randomUUID()
        val context = context(center)
        private val sessionId = UUID.randomUUID()
        private val session = SessionRecord(sessionId, "1234", "Ребёнок", SessionStatus.READY, "specialist", "token", "child", "child-token", Instant.EPOCH, Instant.MAX, Instant.EPOCH, null, isManaged = true)
        val specialist = AuthorizedSession(session, DeviceRole.SPECIALIST)
        val child = AuthorizedSession(session, DeviceRole.CHILD)

        suspend fun template(vararg exercises: Int): UUID = UUID.fromString(content.createTemplate(context,
            CreateLessonTemplateRequest("Тест", null, exercises.map { LessonTemplateItemInput(id(it).toString()) }), null).id)
        suspend fun load(vararg exercises: Int) = loadSnapshots(content.snapshotTemplate(center, template(*exercises)).exercises)
        suspend fun loadCreated(exerciseId: String) = loadSnapshots(content.snapshotTemplate(center, UUID.fromString(content.createTemplate(context,
            CreateLessonTemplateRequest("Тест", null, listOf(LessonTemplateItemInput(exerciseId))), null).id)).exercises)
        suspend fun loadSnapshots(snapshots: List<ExerciseSnapshot>) {
            service.ensureSnapshotPlan(snapshots.mapIndexed { index, snapshot ->
                SessionExerciseRecord(UUID.randomUUID(), sessionId, snapshot.sourceExerciseId, ExerciseStatus.PENDING, null, null, null, Instant.EPOCH, index + 1, index == 0, snapshot)
            })
        }
        suspend fun create(type: ActivityType, config: GameExerciseConfigDto, options: List<ExerciseOptionInput> = emptyList()) =
            content.createExercise(context, CreateExerciseRequest("Игра", "Инструкция", type, options = options, gameConfig = config), null)
        suspend fun current() = checkNotNull(exercises.findCurrentSessionExercise(sessionId))
        suspend fun snapshot() = checkNotNull(current().snapshot)
        suspend fun correctLabel() = snapshot().let { s -> s.options.single { it.id == s.correctOptionId }.label!! }
        suspend fun startCurrent() {
            val record = current()
            service.show(specialist, ShowExerciseRequest(record.exerciseId))
            service.start(specialist, StartExerciseRequest(record.id.toString()))
        }
        suspend fun answer(selected: String, secondary: String? = null) =
            service.answer(child, AnswerExerciseRequest(current().id.toString(), selected, UUID.randomUUID().toString(), secondary))
        suspend fun next() = service.next(specialist, NextExerciseRequest(current().id.toString()))
        suspend fun state(role: DeviceRole) = service.stateFor(AuthorizedSession(session, role))

        /** Plays the current generated exercise perfectly, the way the tablet would. */
        suspend fun solveCurrent() {
            val snapshot = snapshot(); val options = snapshot.options.sortedBy { it.position }; val config = snapshot.gameConfig
            when (snapshot.activityType) {
                ActivityType.MATH, ActivityType.PAIRS, ActivityType.PARTS -> answer(checkNotNull(snapshot.correctOptionId))
                ActivityType.TYPE_WORD -> config!!.word!!.forEach { letter -> answer(options.first { it.label == letter.toString() }.id) }
                ActivityType.PHONETICS -> options.forEach { answer(it.id, it.groupKey) }
                ActivityType.LABEL_SCENE -> options.forEach { answer(it.id, it.id) }
                ActivityType.PARKING -> options.forEach { answer(it.id, it.groupKey) }
                ActivityType.CATEGORY_HOUSE, ActivityType.MISSING -> options.filter { it.isTarget == true }.forEach { answer(it.id) }
                ActivityType.ARROWS -> options.forEach { answer(it.id) }
                ActivityType.BASKET -> config!!.requirements.forEach { need -> options.filter { it.localImageAssetKey == need.imageAssetKey }.take(need.count).forEach { answer(it.id) } }
                ActivityType.CLOCK -> answer(checkNotNull(snapshot.correctOptionId))
                ActivityType.HEIGHTS -> config!!.groupLabels.forEach { question ->
                    answer((if (question == "LOW") options.minBy { it.sequenceIndex!! } else options.maxBy { it.sequenceIndex!! }).id, question)
                }
                ActivityType.SEQUENCE -> options.forEach { answer(it.id, it.position.toString()) }
                ActivityType.DIRECTIONS -> options.forEach { answer(it.id, it.groupKey) }
                ActivityType.GRID_MATH -> options.filter { it.groupKey == "R" && it.isTarget == true }.forEach { answer(it.id) }
                else -> error("not a new type")
            }
        }

        private fun context(centerId: UUID): CenterContext {
            val now = Instant.EPOCH; val userId = UUID.randomUUID()
            return CenterContext(
                UserRecord(userId, "owner@example.com", "hash", "Owner", null, UserStatus.ACTIVE, now, now, null),
                CenterRecord(centerId, "Центр", "center-$centerId", CenterStatus.ACTIVE, "Asia/Almaty", now, now),
                CenterMembershipRecord(UUID.randomUUID(), centerId, userId, MembershipRole.OWNER, MembershipStatus.ACTIVE, now, now)
            )
        }
    }

    private class FixedClock(private val current: Instant) : Clock() {
        override fun instant(): Instant = current
        override fun withZone(zone: ZoneId): Clock = this
        override fun getZone(): ZoneId = ZoneId.of("UTC")
    }

    private companion object {
        val NewTypes = setOf("MATH", "PAIRS", "PARTS", "TYPE_WORD", "PHONETICS", "LABEL_SCENE", "BASKET", "CATEGORY_HOUSE", "MISSING", "PARKING", "ARROWS")
        val V18Types = listOf(ActivityType.HEIGHTS, ActivityType.CLOCK, ActivityType.SEQUENCE, ActivityType.DIRECTIONS, ActivityType.GRID_MATH)
        fun id(suffix: Int): UUID = UUID.fromString("00000000-0000-0000-0000-%012d".format(suffix))
    }
}
