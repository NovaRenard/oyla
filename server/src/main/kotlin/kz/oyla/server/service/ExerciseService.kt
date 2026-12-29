package kz.oyla.server.service

import java.time.Clock
import java.time.Duration
import java.util.UUID
import kz.oyla.server.model.DeviceRole
import kz.oyla.server.model.ExerciseStatus
import kz.oyla.server.model.ActivityType
import kz.oyla.server.model.ExerciseSnapshot
import kz.oyla.server.model.GameExerciseConfig
import kz.oyla.server.model.isChoiceLike
import kz.oyla.server.model.isGame
import kz.oyla.server.model.isSpecialistCompleted
import kz.oyla.server.model.SessionStatus
import kz.oyla.server.model.dto.AnswerExerciseRequest
import kz.oyla.server.model.dto.AnswerExerciseResponse
import kz.oyla.server.model.dto.BasketNeedDto
import kz.oyla.server.model.dto.ExerciseDto
import kz.oyla.server.model.dto.ExerciseOptionDto
import kz.oyla.server.model.dto.ExerciseStateResponse
import kz.oyla.server.model.dto.ExerciseSummaryItemDto
import kz.oyla.server.model.dto.GameExerciseConfigDto
import kz.oyla.server.model.dto.NextExerciseRequest
import kz.oyla.server.model.dto.SessionSummaryResponse
import kz.oyla.server.model.dto.ShowExerciseRequest
import kz.oyla.server.model.dto.ShowExerciseResponse
import kz.oyla.server.model.dto.SpecialistExerciseDto
import kz.oyla.server.model.dto.StartExerciseRequest
import kz.oyla.server.model.dto.StartExerciseResponse
import kz.oyla.server.model.dto.WhiteboardExerciseConfigDto
import kz.oyla.server.repository.ExerciseAttemptRecord
import kz.oyla.server.repository.ExerciseRecord
import kz.oyla.server.repository.ExerciseRepository
import kz.oyla.server.repository.SessionExerciseRecord

class ExerciseService(
    private val exercises: ExerciseRepository,
    private val clock: Clock = Clock.systemUTC(),
    private val whiteboards: WhiteboardService? = null,
    private val locks: SessionLockRegistry = SessionLockRegistry()
) {
    /**
     * The help the next answer to an exercise carries, as the specialist set it (none = on their own). It lasts
     * until the child answers correctly: a wrong try after a prompt was still made with that prompt.
     */
    private val pendingHelp = java.util.concurrent.ConcurrentHashMap<UUID, kz.oyla.server.model.HelpLevel>()
    /** Wrong cards «Убрать лишнее» has taken away, so the next press takes another one. */
    private val reducedOptions = java.util.concurrent.ConcurrentHashMap<UUID, Set<String>>()

    companion object {
        val defaultPlan = listOf(
            "sound-r-rocket", "sound-r-fish", "sound-l-lamp", "sound-s-dog", "sound-sh-ball"
        )
        const val GroupA = "A"
        const val GroupB = "B"
        const val MazeFinish = "finish"
        const val MazeOffPath = "off_path"
        /** ARROWS: the mascot crashed into a stone, left the board or looped. */
        const val ArrowsCrash = "CRASH"
        /** Types whose moves carry a second value (card, group, slot, colour, object, spot colour, question, cell, arrow, basket letter, bricks). */
        private val SecondaryTypes = setOf(ActivityType.MEMORY, ActivityType.SORT, ActivityType.SHADOW, ActivityType.PHONETICS, ActivityType.LABEL_SCENE, ActivityType.PARKING,
            ActivityType.HEIGHTS, ActivityType.SEQUENCE, ActivityType.DIRECTIONS, ActivityType.SORT_LETTERS, ActivityType.TOWERS)
        /** Types that expose [kz.oyla.server.model.ExerciseSnapshotOption.isTarget] to both tablets. */
        private val TargetTypes = setOf(ActivityType.POP, ActivityType.CATEGORY_HOUSE, ActivityType.MISSING, ActivityType.GRID_MATH, ActivityType.SPLIT_WORD, ActivityType.FIND_WORDS)
        private val PhoneticColors = mapOf("V" to "красный", "C" to "синий", "H" to "синий", "S" to "зелёный")
        private val HeightQuestions = mapOf(GameGenerator.Lowest to "Самый низкий", GameGenerator.Highest to "Самый высокий")
        private val TapCountPattern = Regex("[0-9]{1,2}")
        private val BrickCountPattern = Regex("[1-9][0-9]?")
    }

    /** Creates missing plan positions only; legacy position 1 and its attempts stay untouched. */
    suspend fun ensureDefaultExercisePlan(sessionId: UUID) = locks.withLock(sessionId) {
        ensureDefaultExercisePlanLocked(sessionId)
    }

    /** Used by the in-memory HTTP host; PostgreSQL already persisted these in the lesson transaction. */
    suspend fun ensureSnapshotPlan(records: List<SessionExerciseRecord>) {
        if (records.isNotEmpty()) exercises.createSessionExercises(records)
    }

    private suspend fun ensureDefaultExercisePlanLocked(sessionId: UUID) {
        val existing = exercises.findSessionExercises(sessionId).associateBy { it.position }
        val now = clock.instant()
        val missing = defaultPlan.mapIndexedNotNull { index, exerciseId ->
            val position = index + 1
            if (existing.containsKey(position)) null else SessionExerciseRecord(
                id = UUID.randomUUID(), sessionId = sessionId, exerciseId = exerciseId,
                status = ExerciseStatus.PENDING, shownAt = null, startedAt = null, completedAt = null,
                createdAt = now, position = position, isCurrent = existing.isEmpty() && position == 1
            )
        }
        if (missing.isNotEmpty()) exercises.createSessionExercises(missing)
    }

    /** Managed lessons persist their whole plan at creation; only legacy sessions use the fixed plan. */
    private suspend fun ensurePlanLocked(authorized: AuthorizedSession) {
        if (!authorized.session.isManaged) ensureDefaultExercisePlanLocked(authorized.session.id)
    }

    suspend fun getExercise(id: String): ExerciseDto = exercises.findExercise(id)
        ?.takeIf { it.isActive }?.toDto() ?: throw ApiException.notFound("Упражнение не найдено")

    suspend fun show(authorized: AuthorizedSession, request: ShowExerciseRequest): ShowExerciseResponse {
        requireSpecialist(authorized)
        if (authorized.session.status != SessionStatus.READY || authorized.session.childDeviceId == null) {
            throw ApiException.conflict("Нельзя показать задание: ребёнок не подключён")
        }
        return locks.withLock(authorized.session.id) {
            ensurePlanLocked(authorized)
            val record = currentLocked(authorized.session.id)
            if (request.exerciseId != record.exerciseId) throw ApiException.conflict("Можно показать только текущее задание")
            val updated = when (record.status) {
                ExerciseStatus.PENDING -> record.copy(status = ExerciseStatus.SHOWN, shownAt = clock.instant())
                    .also { exercises.updateSessionExercise(it) }
                ExerciseStatus.SHOWN -> record // idempotent repeat of show
                ExerciseStatus.RUNNING -> throw ApiException.conflict("Упражнение уже запущено")
                ExerciseStatus.COMPLETED -> throw ApiException.conflict("Упражнение уже завершено")
            }
            ShowExerciseResponse(updated.id.toString(), updated.exerciseId, updated.status)
        }
    }

    suspend fun start(authorized: AuthorizedSession, request: StartExerciseRequest): StartExerciseResponse {
        requireSpecialist(authorized)
        val recordId = request.sessionExerciseId.toUuid()
        return locks.withLock(authorized.session.id) {
            ensurePlanLocked(authorized)
            val record = currentLocked(authorized.session.id).takeIf { it.id == recordId }
                ?: throw ApiException.notFound("Упражнение занятия не найдено")
            if (record.status != ExerciseStatus.SHOWN) {
                throw ApiException.conflict(
                    when (record.status) {
                        ExerciseStatus.PENDING -> "Упражнение ещё не показано"
                        ExerciseStatus.RUNNING -> "Упражнение уже запущено"
                        ExerciseStatus.COMPLETED -> "Упражнение уже завершено"
                        ExerciseStatus.SHOWN -> error("unreachable")
                    }
                )
            }
            val started = clock.instant()
            val updated = record.copy(status = ExerciseStatus.RUNNING, startedAt = started)
            exercises.updateSessionExercise(updated)
            if (updated.activityType() == ActivityType.WHITEBOARD) checkNotNull(whiteboards) { "Whiteboard service is required" }.initialize(updated)
            StartExerciseResponse(updated.id.toString(), updated.status, started.toString())
        }
    }

    suspend fun answer(authorized: AuthorizedSession, request: AnswerExerciseRequest): AnswerExerciseResponse {
        if (authorized.role != DeviceRole.CHILD) throw ApiException.forbidden()
        val sessionExerciseId = request.sessionExerciseId.toUuid()
        val eventId = request.clientEventId.toUuid()
        return locks.withLock(authorized.session.id) {
            ensurePlanLocked(authorized)
            val record = currentLocked(authorized.session.id).takeIf { it.id == sessionExerciseId }
                ?: throw ApiException.notFound("Упражнение занятия не найдено")
            val type = record.activityType()
            if (type.isSpecialistCompleted) throw ApiException.conflict("Это упражнение завершается специалистом")
            // Only the SecondaryTypes carry a second value; for the rest it is ignored and never persisted.
            val secondary = request.secondaryValue.takeIf { type in SecondaryTypes }
            exercises.findAttemptByClientEventId(eventId)?.let { duplicate ->
                if (duplicate.sessionExerciseId != sessionExerciseId || duplicate.selectedOptionId != request.selectedOptionId || duplicate.secondaryValue != secondary) {
                    throw ApiException.badRequest("Некорректный повтор ответа")
                }
                return@withLock responseFor(record, exercises.findAttempts(record.id), duplicate, record.status)
            }
            if (record.status == ExerciseStatus.COMPLETED) throw ApiException.conflict("Упражнение уже завершено")
            if (record.status != ExerciseStatus.RUNNING || record.startedAt == null) {
                throw ApiException.conflict("Упражнение ещё не началось")
            }
            val previous = exercises.findAttempts(record.id)
            val isCorrect = evaluate(record, request.selectedOptionId, secondary, previous)
            val acceptedAt = clock.instant()
            val help = pendingHelp[record.id] ?: kz.oyla.server.model.HelpLevel.SELF
            val attempt = ExerciseAttemptRecord(
                id = UUID.randomUUID(), sessionExerciseId = record.id, selectedOptionId = request.selectedOptionId,
                attemptNumber = previous.size + 1,
                isCorrect = isCorrect,
                responseTimeMs = Duration.between(record.startedAt, acceptedAt).toMillis().coerceAtLeast(0),
                clientEventId = eventId, createdAt = acceptedAt, secondaryValue = secondary, helpLevel = help
            )
            if (!exercises.createAttempt(attempt)) {
                val duplicate = checkNotNull(exercises.findAttemptByClientEventId(eventId))
                return@withLock responseFor(record, exercises.findAttempts(record.id), duplicate, record.status)
            }
            val attempts = previous + attempt
            val progress = progressFor(record, attempts)
            val completed = attempt.isCorrect && progress.done >= progress.total
            val status = if (completed) ExerciseStatus.COMPLETED else ExerciseStatus.RUNNING
            if (completed) exercises.updateSessionExercise(record.copy(status = status, completedAt = acceptedAt))
            if (attempt.isCorrect) pendingHelp.remove(record.id)
            if (completed) reducedOptions.remove(record.id)
            responseFor(record, attempts, attempt, status)
        }
    }

    /** Validates the child's move against the immutable snapshot and decides whether it is correct. */
    private suspend fun evaluate(record: SessionExerciseRecord, selectedOptionId: String, secondary: String?, previous: List<ExerciseAttemptRecord>): Boolean {
        val type = record.activityType()
        if (type.isChoiceLike) {
            val definition = definitionFor(record)
            val option = definition.options.firstOrNull { it.id == selectedOptionId } ?: throw foreignOption()
            return option.id == definition.correctOptionId
        }
        val options = checkNotNull(record.snapshot).options
        val solved = progressFor(record, previous).solvedOptionIds
        return when (type) {
            ActivityType.MEMORY -> {
                val first = options.firstOrNull { it.id == selectedOptionId } ?: throw foreignOption()
                val second = options.firstOrNull { it.id == secondary } ?: throw foreignOption()
                first.id == second.id && first.id !in solved
            }
            ActivityType.SORT -> {
                val item = options.firstOrNull { it.id == selectedOptionId } ?: throw foreignOption()
                if (secondary != GroupA && secondary != GroupB) throw ApiException.badRequest("Нужно указать корзину A или B")
                if (item.id in solved) throw ApiException.conflict("Уже разложено")
                item.groupKey == secondary
            }
            ActivityType.WORD_BUILD -> {
                val tile = options.firstOrNull { it.id == selectedOptionId } ?: throw foreignOption()
                val expected = options.firstOrNull { it.sequenceIndex == solved.size + 1 } ?: return false
                tile.id !in solved && tile.label.orEmpty().equals(expected.label.orEmpty(), ignoreCase = true)
            }
            ActivityType.POP -> {
                val balloon = options.firstOrNull { it.id == selectedOptionId } ?: throw foreignOption()
                if (balloon.id in solved) throw ApiException.conflict("Уже лопнул")
                balloon.isTarget == true
            }
            ActivityType.SYLLABLES -> {
                val taps = syllableTaps(selectedOptionId) ?: throw ApiException.badRequest("Некорректное число ударов")
                taps == checkNotNull(record.snapshot).gameConfig?.syllables.orEmpty().size
            }
            ActivityType.SHADOW -> {
                val picture = options.firstOrNull { it.id == selectedOptionId } ?: throw foreignOption()
                val shadow = options.firstOrNull { it.id == secondary } ?: throw foreignOption()
                if (picture.id in solved) throw ApiException.conflict("Уже на месте")
                picture.id == shadow.id
            }
            ActivityType.MAZE -> when (selectedOptionId) {
                MazeFinish -> true
                MazeOffPath -> false
                else -> throw ApiException.badRequest("Некорректное действие в лабиринте")
            }
            ActivityType.TYPE_WORD -> {
                val key = options.firstOrNull { it.id == selectedOptionId } ?: throw foreignOption()
                // Letters may repeat in a word, so the same key may be pressed again.
                val expected = checkNotNull(record.snapshot).gameConfig?.word.orEmpty().getOrNull(solved.size) ?: return false
                key.label.orEmpty().equals(expected.toString(), ignoreCase = true)
            }
            ActivityType.PHONETICS -> {
                val letter = options.firstOrNull { it.id == selectedOptionId } ?: throw foreignOption()
                if (secondary == null || secondary !in checkNotNull(record.snapshot).gameConfig?.groupLabels.orEmpty()) throw ApiException.badRequest("Нужно указать цвет из палитры")
                if (letter.groupKey == GameGenerator.NoSound) throw ApiException.badRequest("Мягкий и твёрдый знаки не раскрашиваются")
                if (letter.id in solved) throw ApiException.conflict("Уже раскрашено")
                letter.groupKey == secondary
            }
            ActivityType.LABEL_SCENE -> {
                val word = options.firstOrNull { it.id == selectedOptionId } ?: throw foreignOption()
                val target = options.firstOrNull { it.id == secondary } ?: throw foreignOption()
                if (word.id in solved) throw ApiException.conflict("Уже подписано")
                word.id == target.id
            }
            ActivityType.BASKET -> {
                val item = options.firstOrNull { it.id == selectedOptionId } ?: throw foreignOption()
                if (item.id in solved) throw ApiException.conflict("Уже в корзинке")
                val need = checkNotNull(record.snapshot).gameConfig?.requirements.orEmpty().firstOrNull { it.imageAssetKey == item.localImageAssetKey } ?: return false
                val placed = solved.count { id -> options.firstOrNull { it.id == id }?.localImageAssetKey == need.imageAssetKey }
                placed < need.count
            }
            ActivityType.CATEGORY_HOUSE, ActivityType.MISSING -> {
                val item = options.firstOrNull { it.id == selectedOptionId } ?: throw foreignOption()
                if (item.id in solved) throw ApiException.conflict("Уже выбрано")
                item.isTarget == true
            }
            ActivityType.PARKING -> {
                val car = options.firstOrNull { it.id == selectedOptionId } ?: throw foreignOption()
                if (secondary == null || secondary !in checkNotNull(record.snapshot).gameConfig?.groupLabels.orEmpty()) throw ApiException.badRequest("Нужно указать цвет места")
                if (car.id in solved) throw ApiException.conflict("Машинка уже на месте")
                car.groupKey == secondary
            }
            ActivityType.ARROWS -> {
                if (selectedOptionId == ArrowsCrash) return false
                val candy = options.firstOrNull { it.id == selectedOptionId } ?: throw foreignOption()
                candy.id == options.sortedBy { it.position }.firstOrNull { it.id !in solved }?.id
            }
            ActivityType.HEIGHTS -> {
                val child = options.firstOrNull { it.id == selectedOptionId } ?: throw foreignOption()
                if (secondary == null || secondary !in checkNotNull(record.snapshot).gameConfig?.groupLabels.orEmpty()) throw ApiException.badRequest("Нужно указать вопрос: самый низкий или самый высокий")
                if (previous.any { it.isCorrect && it.secondaryValue == secondary }) throw ApiException.conflict("На этот вопрос уже ответили")
                val heights = options.mapNotNull { it.sequenceIndex }
                child.sequenceIndex == if (secondary == GameGenerator.Lowest) heights.minOrNull() else heights.maxOrNull()
            }
            ActivityType.SEQUENCE -> {
                val event = options.firstOrNull { it.id == selectedOptionId } ?: throw foreignOption()
                val slot = secondary?.takeIf { it.matches(TapCountPattern) }?.toInt()?.takeIf { it in 1..options.size }
                    ?: throw ApiException.badRequest("Нужно указать ячейку от 1 до ${options.size}")
                if (event.id in solved) throw ApiException.conflict("Карточка уже на месте")
                event.position == slot
            }
            ActivityType.DIRECTIONS -> {
                val car = options.firstOrNull { it.id == selectedOptionId } ?: throw foreignOption()
                if (secondary == null || secondary !in checkNotNull(record.snapshot).gameConfig?.groupLabels.orEmpty()) throw ApiException.badRequest("Нужно указать стрелку")
                if (car.id in solved) throw ApiException.conflict("Машина уже соединена со стрелкой")
                car.groupKey == secondary
            }
            ActivityType.GRID_MATH -> {
                val cell = options.firstOrNull { it.id == selectedOptionId } ?: throw foreignOption()
                if (cell.groupKey != GameGenerator.GridResult) throw ApiException.badRequest("Закрашивать можно только клетки ответа")
                if (cell.id in solved) throw ApiException.conflict("Клетка уже закрашена")
                cell.isTarget == true
            }
            ActivityType.SPLIT_WORD -> {
                val gap = options.firstOrNull { it.id == selectedOptionId } ?: throw foreignOption()
                if (gap.id in solved) throw ApiException.conflict("Здесь уже стоит чёрточка")
                gap.isTarget == true
            }
            ActivityType.FIND_WORDS -> {
                val word = options.firstOrNull { it.id == selectedOptionId } ?: throw foreignOption()
                if (word.id in solved) throw ApiException.conflict("Это слово уже найдено")
                word.isTarget == true
            }
            ActivityType.SORT_LETTERS -> {
                val word = options.firstOrNull { it.id == selectedOptionId } ?: throw foreignOption()
                if (secondary == null || secondary !in checkNotNull(record.snapshot).gameConfig?.groupLabels.orEmpty()) throw ApiException.badRequest("Нужно указать букву корзины")
                if (word.id in solved) throw ApiException.conflict("Уже разложено")
                word.groupKey == secondary
            }
            ActivityType.TOWERS -> {
                val plate = options.firstOrNull { it.id == selectedOptionId } ?: throw foreignOption()
                val bricks = secondary?.takeIf { it.matches(BrickCountPattern) }?.toInt()?.takeIf { it <= GameGenerator.TowerCap }
                    ?: throw ApiException.badRequest("Нужно указать, сколько кубиков в башне: от 1 до ${GameGenerator.TowerCap}")
                if (plate.id in solved) throw ApiException.conflict("Эта башня уже готова")
                plate.sequenceIndex == bricks
            }
            else -> throw ApiException.conflict("Это упражнение завершается специалистом")
        }
    }

    private data class GameProgress(val done: Int, val total: Int, val solvedOptionIds: List<String>)

    /** Progress is derived from the attempt log only, so reconnecting clients restore the same board. */
    private fun progressFor(record: SessionExerciseRecord, attempts: List<ExerciseAttemptRecord>): GameProgress {
        val correct = attempts.filter { it.isCorrect }.map { it.selectedOptionId }
        val options = record.snapshot?.options.orEmpty()
        return when (record.activityType()) {
            ActivityType.WHITEBOARD, ActivityType.SAY_WORD -> GameProgress(0, 0, emptyList())
            ActivityType.MEMORY, ActivityType.SORT, ActivityType.SHADOW -> correct.distinct().let { GameProgress(it.size, options.size, it) }
            ActivityType.POP -> correct.distinct().let { GameProgress(it.size, options.count { option -> option.isTarget == true }, it) }
            ActivityType.WORD_BUILD -> GameProgress(correct.size, options.count { it.sequenceIndex != null }, correct)
            ActivityType.TYPE_WORD -> GameProgress(correct.size, record.snapshot?.gameConfig?.word.orEmpty().length, correct)
            // Ь and Ъ are outside the palette: nobody paints them, so they do not count.
            ActivityType.PHONETICS -> correct.distinct().let { GameProgress(it.size, options.count { option -> option.groupKey in record.snapshot?.gameConfig?.groupLabels.orEmpty() }, it) }
            ActivityType.LABEL_SCENE, ActivityType.PARKING, ActivityType.ARROWS, ActivityType.SEQUENCE, ActivityType.DIRECTIONS, ActivityType.SORT_LETTERS, ActivityType.TOWERS ->
                correct.distinct().let { GameProgress(it.size, options.size, it) }
            ActivityType.HEIGHTS -> {
                // A question counts once; the solved children are the ones named correctly.
                val questions = record.snapshot?.gameConfig?.groupLabels.orEmpty()
                val answered = attempts.filter { it.isCorrect }.mapNotNull { it.secondaryValue }.distinct().filter { it in questions }
                GameProgress(answered.size, questions.size, correct.distinct())
            }
            ActivityType.GRID_MATH -> correct.distinct().let { GameProgress(it.size, options.count { option -> option.groupKey == GameGenerator.GridResult && option.isTarget == true }, it) }
            ActivityType.CATEGORY_HOUSE, ActivityType.MISSING, ActivityType.SPLIT_WORD, ActivityType.FIND_WORDS -> correct.distinct().let { GameProgress(it.size, options.count { option -> option.isTarget == true }, it) }
            ActivityType.BASKET -> correct.distinct().let { GameProgress(it.size, record.snapshot?.gameConfig?.requirements.orEmpty().sumOf { need -> need.count }, it) }
            else -> GameProgress(if (correct.isEmpty()) 0 else 1, 1, emptyList())
        }
    }

    /** Rebuilds the response as it was when [attempt] was accepted (used for idempotent replays too). */
    private suspend fun responseFor(record: SessionExerciseRecord, attempts: List<ExerciseAttemptRecord>, attempt: ExerciseAttemptRecord, status: ExerciseStatus): AnswerExerciseResponse {
        val progress = progressFor(record, attempts.filter { it.attemptNumber <= attempt.attemptNumber })
        return AnswerExerciseResponse(
            attempt.sessionExerciseId.toString(), attempt.selectedOptionId, labelFor(record, attempt), attempt.isCorrect,
            attempt.attemptNumber, attempt.responseTimeMs, status, attempt.secondaryValue, progress.done, progress.total,
            attempt.id.toString(), attempt.helpLevel
        )
    }

    private fun foreignOption() = ApiException.badRequest("Выбранный вариант не относится к упражнению")

    /** SYLLABLES: the child's drum taps arrive as a decimal string, "1".."12". */
    private fun syllableTaps(value: String): Int? = value.takeIf { it.matches(TapCountPattern) }?.toInt()?.takeIf { it in 1..12 }

    suspend fun next(authorized: AuthorizedSession, request: NextExerciseRequest): ExerciseStateResponse {
        requireSpecialist(authorized)
        val currentId = request.currentSessionExerciseId.toUuid()
        return locks.withLock(authorized.session.id) {
            ensurePlanLocked(authorized)
            val current = currentLocked(authorized.session.id)
            if (current.id != currentId) throw ApiException.conflict("Текущее задание уже изменилось")
            if (current.status != ExerciseStatus.COMPLETED) throw ApiException.conflict("Сначала завершите текущее задание")
            if (current.position == exercises.findSessionExercises(authorized.session.id).size) throw ApiException.planCompleted()
            val next = exercises.findSessionExerciseByPosition(authorized.session.id, current.position + 1)
                ?: throw ApiException.conflict("Следующее задание не найдено")
            if (next.status != ExerciseStatus.PENDING) throw ApiException.conflict("Следующее задание уже недоступно")
            if (!exercises.setCurrentExercise(authorized.session.id, next.id)) {
                throw ApiException.conflict("Не удалось переключить задание")
            }
            stateForLocked(authorized)
        }
    }

    /** The whole running lesson for the specialist's step strip. */
    suspend fun plan(authorized: AuthorizedSession): List<kz.oyla.server.model.dto.PlanItemDto> {
        requireSpecialist(authorized)
        return exercises.findSessionExercises(authorized.session.id).map { record ->
            val attempts = exercises.findAttempts(record.id)
            kz.oyla.server.model.dto.PlanItemDto(
                sessionExerciseId = record.id.toString(), position = record.position, activityType = record.activityType(),
                title = record.snapshot?.title ?: record.exerciseId, status = record.status, isCurrent = record.isCurrent,
                attemptCount = attempts.size, incorrectAttempts = attempts.count { !it.isCorrect },
                skipped = record.isSkipped(attempts.size), level = record.snapshot?.gameConfig?.level,
                sourceExerciseId = record.snapshot?.sourceExerciseId ?: record.exerciseId
            )
        }
    }

    /** Source exercise and level of the current exercise, so «Ещё раз» can draw a fresh variant of it. */
    suspend fun currentSource(authorized: AuthorizedSession, currentSessionExerciseId: String): Pair<String, Int?> {
        requireSpecialist(authorized)
        val current = currentLocked(authorized.session.id)
        if (current.id != currentSessionExerciseId.toUuid()) throw ApiException.conflict("Текущее задание уже изменилось")
        val snapshot = current.snapshot ?: throw ApiException.conflict("Это задание нельзя повторить")
        return snapshot.sourceExerciseId to snapshot.gameConfig?.level
    }

    /**
     * Inserts [snapshots] right after the current exercise. With [jump] the lesson moves to the first of them at
     * once; an unfinished current exercise is then closed as skipped.
     */
    suspend fun insert(authorized: AuthorizedSession, snapshots: List<ExerciseSnapshot>, jump: Boolean): ExerciseStateResponse {
        requireSpecialist(authorized)
        requireManaged(authorized)
        if (snapshots.isEmpty()) throw ApiException.validation("Добавьте хотя бы одно упражнение")
        return locks.withLock(authorized.session.id) {
            val current = currentLocked(authorized.session.id)
            if (exercises.countSessionExercises(authorized.session.id) + snapshots.size > kz.oyla.server.service.MaxLessonPlanItems) {
                throw ApiException.conflict("В занятии может быть не больше ${kz.oyla.server.service.MaxLessonPlanItems} заданий")
            }
            val now = clock.instant()
            val records = snapshots.mapIndexed { index, snapshot ->
                SessionExerciseRecord(UUID.randomUUID(), authorized.session.id, snapshot.sourceExerciseId, ExerciseStatus.PENDING,
                    null, null, null, now, current.position + 1 + index, false, snapshot)
            }
            exercises.insertSessionExercisesAfter(authorized.session.id, current.position, records)
            if (jump) moveToLocked(authorized, current, records.first())
            stateForLocked(authorized)
        }
    }

    /** Jumps to any exercise that has not been done yet; an unfinished current one is closed as skipped. */
    suspend fun goTo(authorized: AuthorizedSession, sessionExerciseId: String): ExerciseStateResponse {
        requireSpecialist(authorized)
        requireManaged(authorized)
        val targetId = sessionExerciseId.toUuid()
        return locks.withLock(authorized.session.id) {
            val current = currentLocked(authorized.session.id)
            if (current.id == targetId) return@withLock stateForLocked(authorized)
            val target = exercises.findSessionExerciseById(targetId)?.takeIf { it.sessionId == authorized.session.id }
                ?: throw ApiException.notFound("Упражнение занятия не найдено")
            if (target.status != ExerciseStatus.PENDING) throw ApiException.conflict("Это задание уже пройдено. Нажмите «Ещё раз», чтобы повторить")
            moveToLocked(authorized, current, target)
            stateForLocked(authorized)
        }
    }

    private suspend fun moveToLocked(authorized: AuthorizedSession, current: SessionExerciseRecord, target: SessionExerciseRecord) {
        if (current.status != ExerciseStatus.COMPLETED) {
            val now = clock.instant()
            exercises.updateSessionExercise(current.copy(status = ExerciseStatus.COMPLETED, shownAt = current.shownAt ?: now,
                startedAt = current.startedAt ?: now, completedAt = now))
            if (current.activityType() == ActivityType.WHITEBOARD) whiteboards?.discardActiveStrokes(current.id)
        }
        if (!exercises.setCurrentExercise(authorized.session.id, target.id)) throw ApiException.conflict("Не удалось переключить задание")
    }

    private fun requireManaged(authorized: AuthorizedSession) {
        if (!authorized.session.isManaged || authorized.session.centerId == null) throw ApiException.conflict("Это занятие нельзя менять по ходу")
    }

    /** A game or choice closed with no answer at all was skipped by the specialist; a whiteboard and a spoken word have no answers. */
    private fun SessionExerciseRecord.isSkipped(attemptCount: Int) =
        status == ExerciseStatus.COMPLETED && attemptCount == 0 && !activityType().isSpecialistCompleted

    /** WHITEBOARD and SAY_WORD have no correctness model: only the specialist may complete them explicitly. */
    suspend fun completeWhiteboard(authorized: AuthorizedSession, sessionExerciseId: String): ExerciseStateResponse {
        requireSpecialist(authorized)
        val id = sessionExerciseId.toUuid()
        return locks.withLock(authorized.session.id) {
            ensurePlanLocked(authorized)
            val record = currentLocked(authorized.session.id).takeIf { it.id == id }
                ?: throw ApiException.notFound("Упражнение занятия не найдено")
            if (!record.activityType().isSpecialistCompleted) throw ApiException.conflict("Текущее упражнение завершает не специалист, а ответы ребёнка")
            if (record.status != ExerciseStatus.RUNNING) throw ApiException.conflict("Упражнение ещё не запущено или уже завершено")
            exercises.updateSessionExercise(record.copy(status = ExerciseStatus.COMPLETED, completedAt = clock.instant()))
            if (record.activityType() == ActivityType.WHITEBOARD) whiteboards?.discardActiveStrokes(record.id)
            stateForLocked(authorized)
        }
    }

    suspend fun stateFor(authorized: AuthorizedSession): ExerciseStateResponse {
        if (!authorized.session.isManaged) ensureDefaultExercisePlan(authorized.session.id)
        return stateForLocked(authorized)
    }

    private suspend fun stateForLocked(authorized: AuthorizedSession): ExerciseStateResponse {
        val record = exercises.findCurrentSessionExercise(authorized.session.id) ?: return ExerciseStateResponse()
        val definition = definitionFor(record)
        val attempts = exercises.findAttempts(record.id)
        val latest = attempts.maxByOrNull { it.attemptNumber }
        val progress = progressFor(record, attempts)
        val total = exercises.countSessionExercises(authorized.session.id)
        val planCompleted = exercises.countCompletedSessionExercises(authorized.session.id) == total
        val childCanSeeExercise = record.status != ExerciseStatus.PENDING
        return ExerciseStateResponse(
            sessionExerciseId = record.id.toString(), exerciseStatus = record.status,
            exercise = dtoFor(record, definition).takeIf { authorized.role == DeviceRole.SPECIALIST || childCanSeeExercise },
            correctOptionId = definition.correctOptionId.takeIf { authorized.role == DeviceRole.SPECIALIST && record.activityType().isChoiceLike },
            latestAnswer = latest?.let { responseFor(record, attempts, it, record.status) },
            attemptCount = attempts.size, startedAt = record.startedAt?.toString(),
            currentPosition = record.position, totalExercises = total, hasPrevious = record.position > 1,
            hasNext = record.position < total, planCompleted = planCompleted,
            whiteboardState = if (record.activityType() == ActivityType.WHITEBOARD) whiteboards?.snapshotFor(record) else null,
            progressDone = progress.done, progressTotal = progress.total, solvedOptionIds = progress.solvedOptionIds,
            helpLevel = if (authorized.role == DeviceRole.SPECIALIST) pendingHelp[record.id] ?: kz.oyla.server.model.HelpLevel.SELF else kz.oyla.server.model.HelpLevel.SELF,
            reducedOptionIds = reducedOptions[record.id].orEmpty().toList()
        )
    }

    /** «Сам / С подсказкой / Рукой» on the specialist tablet, for the next answer or for one already given. */
    suspend fun setHelp(authorized: AuthorizedSession, request: kz.oyla.server.model.dto.SetHelpRequest): kz.oyla.server.model.dto.HelpStateResponse {
        requireSpecialist(authorized)
        val sessionExerciseId = request.sessionExerciseId.toUuid()
        return locks.withLock(authorized.session.id) {
            val record = exercises.findSessionExerciseById(sessionExerciseId)?.takeIf { it.sessionId == authorized.session.id }
                ?: throw ApiException.notFound("Упражнение занятия не найдено")
            val attemptId = request.attemptId?.takeIf { it.isNotBlank() }?.toUuid()
            if (attemptId != null) {
                if (!exercises.updateAttemptHelp(attemptId, record.id, request.helpLevel)) throw ApiException.notFound("Ответ не найден")
                return@withLock kz.oyla.server.model.dto.HelpStateResponse(record.id.toString(), request.helpLevel, attemptId.toString())
            }
            if (!record.isCurrent || record.status == ExerciseStatus.COMPLETED) throw ApiException.conflict("Это задание уже не текущее")
            if (request.helpLevel == kz.oyla.server.model.HelpLevel.SELF) pendingHelp.remove(record.id) else pendingHelp[record.id] = request.helpLevel
            kz.oyla.server.model.dto.HelpStateResponse(record.id.toString(), request.helpLevel)
        }
    }

    /**
     * A prompt on the child tablet. GLOW lights up the answer and REDUCE takes one wrong card away (choice games
     * only); REPEAT says the task again. Any of them marks the next answer as prompted, unless the specialist
     * already chose hand over hand.
     */
    suspend fun prompt(authorized: AuthorizedSession, request: kz.oyla.server.model.dto.PromptRequest): kz.oyla.server.model.dto.PromptEvent {
        requireSpecialist(authorized)
        val sessionExerciseId = request.sessionExerciseId.toUuid()
        return locks.withLock(authorized.session.id) {
            val record = currentLocked(authorized.session.id).takeIf { it.id == sessionExerciseId }
                ?: throw ApiException.conflict("Это задание уже не текущее")
            if (record.status != ExerciseStatus.RUNNING) throw ApiException.conflict("Задание ещё не запущено")
            val type = record.activityType()
            val choice = type.isChoiceLike
            val definition = definitionFor(record)
            val optionIds = when (request.kind) {
                kz.oyla.server.model.PromptKind.REPEAT -> emptyList()
                kz.oyla.server.model.PromptKind.GLOW -> {
                    if (!choice || definition.correctOptionId.isBlank()) throw ApiException.conflict("В этой игре ответ не подсветить")
                    listOf(definition.correctOptionId)
                }
                kz.oyla.server.model.PromptKind.REDUCE -> {
                    if (!choice || definition.correctOptionId.isBlank()) throw ApiException.conflict("В этой игре нельзя убрать лишнее")
                    val removed = reducedOptions[record.id].orEmpty()
                    val wrong = definition.options.map { it.id }.filter { it != definition.correctOptionId && it !in removed }
                    // Two cards stay at least, so the child still chooses.
                    if (wrong.size <= 1) throw ApiException.conflict("Осталось два варианта: убирать больше нечего")
                    val pick = wrong.random()
                    reducedOptions[record.id] = removed + pick
                    listOf(pick)
                }
            }
            val help = pendingHelp.compute(record.id) { _, current ->
                if (current == kz.oyla.server.model.HelpLevel.HAND) current else kz.oyla.server.model.HelpLevel.PROMPT
            } ?: kz.oyla.server.model.HelpLevel.PROMPT
            kz.oyla.server.model.dto.PromptEvent(sessionId = authorized.session.id.toString(), sessionExerciseId = record.id.toString(),
                kind = request.kind, optionIds = optionIds, helpLevel = help)
        }
    }

    suspend fun specialistExercise(authorized: AuthorizedSession): SpecialistExerciseDto {
        requireSpecialist(authorized)
        val state = stateFor(authorized)
        return SpecialistExerciseDto(
            exercise = checkNotNull(state.exercise), correctOptionId = state.correctOptionId
        )
    }

    suspend fun summary(authorized: AuthorizedSession): SessionSummaryResponse {
        requireSpecialist(authorized)
        if (!authorized.session.isManaged) ensureDefaultExercisePlan(authorized.session.id)
        val plan = exercises.findSessionExercises(authorized.session.id)
        if (plan.isEmpty() || plan.any { it.status != ExerciseStatus.COMPLETED }) {
            throw ApiException.planNotCompleted()
        }
        val items = buildList { for (record in plan.sortedBy { it.position }) {
            val definition = definitionFor(record)
            val attempts = exercises.findAttempts(record.id)
            val startedAt = checkNotNull(record.startedAt); val completedAt = checkNotNull(record.completedAt)
            if (record.activityType() == ActivityType.WHITEBOARD) {
                val metrics = whiteboards?.metrics(record.id)
                add(ExerciseSummaryItemDto(
                    position = record.position, exerciseId = record.exerciseId, activityType = ActivityType.WHITEBOARD,
                    instructionText = definition.instructionText, attemptCount = 0, incorrectAttempts = 0,
                    firstAttemptCorrect = false, startedAt = startedAt.toString(), completedAt = completedAt.toString(),
                    durationMs = Duration.between(startedAt, completedAt).toMillis().coerceAtLeast(0),
                    strokeCount = metrics?.total ?: 0, childStrokeCount = metrics?.child ?: 0, specialistStrokeCount = metrics?.specialist ?: 0
                ))
            } else if (record.activityType().isGame) {
                val snapshot = checkNotNull(record.snapshot)
                val incorrect = attempts.count { !it.isCorrect }
                val duration = Duration.between(startedAt, completedAt).toMillis().coerceAtLeast(0)
                val correctLabel = if (snapshot.activityType.isChoiceLike) {
                    snapshot.options.firstOrNull { it.id == snapshot.correctOptionId }?.label
                } else null
                add(ExerciseSummaryItemDto(
                    position = record.position, exerciseId = record.exerciseId, activityType = snapshot.activityType,
                    instructionText = snapshot.instructionText, correctOptionLabel = correctLabel ?: snapshot.title,
                    attemptCount = attempts.size, incorrectAttempts = incorrect, firstAttemptCorrect = incorrect == 0 && attempts.isNotEmpty(),
                    timeToCorrectMs = duration, startedAt = startedAt.toString(), completedAt = completedAt.toString(), durationMs = duration
                ))
            } else {
                // Null when the specialist skipped the exercise.
                val correct = attempts.firstOrNull { it.isCorrect }
                if (correct == null && record.snapshot == null) throw ApiException.planNotCompleted()
                add(ExerciseSummaryItemDto(
                    position = record.position, exerciseId = record.exerciseId, activityType = ActivityType.SINGLE_CHOICE, instructionText = definition.instructionText,
                    correctOptionLabel = definition.options.firstOrNull { it.id == definition.correctOptionId }?.label.orEmpty(),
                    attemptCount = attempts.size, incorrectAttempts = attempts.count { !it.isCorrect },
                    firstAttemptCorrect = attempts.firstOrNull()?.isCorrect == true, timeToCorrectMs = correct?.responseTimeMs ?: 0,
                    startedAt = startedAt.toString(), completedAt = completedAt.toString(), durationMs = Duration.between(startedAt, completedAt).toMillis().coerceAtLeast(0)
                ))
            }
        } }
        val totalAttempts = items.sumOf { it.attemptCount }
        val firstCorrect = items.count { it.firstAttemptCorrect }
        val started = items.minOf { java.time.Instant.parse(it.startedAt) }
        val completed = items.maxOf { java.time.Instant.parse(it.completedAt) }
        return SessionSummaryResponse(
            sessionId = authorized.session.id.toString(), childName = authorized.session.childName,
            completedExercises = items.size, totalExercises = plan.size, totalAttempts = totalAttempts,
            incorrectAttempts = items.sumOf { it.incorrectAttempts }, firstAttemptCorrectCount = firstCorrect,
            firstAttemptCorrectPercent = firstCorrect * 100 / plan.size,
            activeDurationMs = Duration.between(started, completed).toMillis().coerceAtLeast(0),
            startedAt = started.toString(), completedAt = completed.toString(), exercises = items
        )
    }

    private suspend fun currentLocked(sessionId: UUID): SessionExerciseRecord =
        exercises.findCurrentSessionExercise(sessionId) ?: throw ApiException.conflict("Текущее задание не найдено")

    private suspend fun definitionFor(record: SessionExerciseRecord): ExerciseRecord = record.snapshot?.let { snapshot ->
        ExerciseRecord(snapshot.sourceExerciseId, snapshot.instructionText, snapshot.localAudioAssetKey, snapshot.correctOptionId.orEmpty(), true, clock.instant(),
            snapshot.options.map { option -> kz.oyla.server.repository.ExerciseOptionRecord(option.id, snapshot.sourceExerciseId, option.label.orEmpty(), option.localImageAssetKey.orEmpty(), option.position) })
    } ?: exercises.findExercise(record.exerciseId) ?: throw ApiException.notFound("Упражнение не найдено")

    private suspend fun dtoFor(record: SessionExerciseRecord, definition: ExerciseRecord): ExerciseDto = record.snapshot?.let { snapshot ->
        ExerciseDto(snapshot.sourceExerciseId, snapshot.instructionText, snapshot.localAudioAssetKey,
            // SEQUENCE cards keep their shuffled display order: their position is the correct place.
            (if (snapshot.activityType == ActivityType.SEQUENCE) snapshot.options else snapshot.options.sortedBy { it.position }).map { option ->
                ExerciseOptionDto(option.id, option.label.orEmpty(), option.localImageAssetKey.orEmpty(), option.position, option.imageUrl, option.groupKey, option.sequenceIndex,
                    isTarget = if (snapshot.activityType in TargetTypes) option.isTarget == true else null, cellIndex = option.cellIndex)
            },
            snapshot.title, snapshot.activityType.name, snapshot.audioUrl, snapshot.whiteboardConfig?.toDto(), gameConfigDto(snapshot))
    } ?: definition.toDto()

    /** Game settings for the tablets; REMEMBER also reveals its target so the child can see it first. */
    private fun gameConfigDto(snapshot: ExerciseSnapshot): GameExerciseConfigDto? {
        if (!snapshot.activityType.isGame) return null
        val config = snapshot.gameConfig ?: GameExerciseConfig()
        val remember = snapshot.activityType == ActivityType.REMEMBER
        return GameExerciseConfigDto(
            groupLabels = config.groupLabels,
            showTargetMs = if (remember) config.showTargetMs ?: GameExerciseConfig.DefaultShowTargetMs else config.showTargetMs,
            mazeLayout = config.mazeLayout, imageAssetKey = config.imageAssetKey, imageAssetId = config.imageAssetId,
            imageUrl = config.imageUrl ?: config.imageAssetId?.let { "/api/v1/media/$it" },
            targetOptionId = if (remember) snapshot.correctOptionId else null,
            syllables = config.syllables, countValue = config.countValue,
            generate = config.generate, level = config.level, mathOp = config.mathOp, operandA = config.operandA, operandB = config.operandB,
            word = config.word, category = config.category, categoryLabel = config.categoryLabel,
            requirements = config.requirements.map { BasketNeedDto(it.imageAssetKey, it.label, it.count) }, container = config.container,
            gridSize = config.gridSize, startCell = config.startCell, blockedCells = config.blockedCells, diagonals = config.diagonals, sound = config.sound
        )
    }

    private suspend fun labelFor(record: SessionExerciseRecord, attempt: ExerciseAttemptRecord): String {
        val optionId = attempt.selectedOptionId
        val snapshot = record.snapshot
        return when (record.activityType()) {
            ActivityType.MAZE -> if (optionId == MazeFinish) "Финиш" else "Сошёл с дорожки"
            ActivityType.SORT -> {
                val item = snapshot?.options?.firstOrNull { it.id == optionId }?.label ?: optionId
                val groupIndex = when (attempt.secondaryValue) { GroupA -> 0; GroupB -> 1; else -> -1 }
                val group = snapshot?.gameConfig?.groupLabels?.getOrNull(groupIndex) ?: attempt.secondaryValue.orEmpty()
                "$item → $group"
            }
            ActivityType.SHADOW -> {
                val picture = snapshot?.options?.firstOrNull { it.id == optionId }?.label ?: optionId
                val shadow = snapshot?.options?.firstOrNull { it.id == attempt.secondaryValue }?.label ?: attempt.secondaryValue.orEmpty()
                "$picture → $shadow"
            }
            ActivityType.SYLLABLES -> optionId.toIntOrNull()?.let { "$it ${beatsWord(it)}" } ?: optionId
            ActivityType.PHONETICS -> {
                val letter = snapshot?.options?.firstOrNull { it.id == optionId }?.label ?: optionId
                "$letter → ${PhoneticColors[attempt.secondaryValue] ?: attempt.secondaryValue.orEmpty()}"
            }
            ActivityType.LABEL_SCENE -> {
                val word = snapshot?.options?.firstOrNull { it.id == optionId }?.label ?: optionId
                val target = snapshot?.options?.firstOrNull { it.id == attempt.secondaryValue }?.label ?: attempt.secondaryValue.orEmpty()
                "$word → $target"
            }
            ActivityType.PARKING -> {
                val car = snapshot?.options?.firstOrNull { it.id == optionId }?.label ?: optionId
                "$car → ${attempt.secondaryValue?.let { GameGenerator.spotAdjective(it) }.orEmpty()} место"
            }
            ActivityType.ARROWS -> if (optionId == ArrowsCrash) "Врезался" else snapshot?.options?.firstOrNull { it.id == optionId }?.label ?: optionId
            ActivityType.HEIGHTS -> {
                val child = snapshot?.options?.firstOrNull { it.id == optionId }?.label ?: optionId
                "${HeightQuestions[attempt.secondaryValue] ?: attempt.secondaryValue.orEmpty()} → $child"
            }
            ActivityType.SEQUENCE -> "${snapshot?.options?.firstOrNull { it.id == optionId }?.label ?: optionId} → ${attempt.secondaryValue.orEmpty()}"
            ActivityType.DIRECTIONS -> {
                val car = snapshot?.options?.firstOrNull { it.id == optionId }?.label?.let { GameGenerator.carName(it) } ?: optionId
                "$car → ${GameGenerator.DirectionArrows[attempt.secondaryValue] ?: attempt.secondaryValue.orEmpty()}"
            }
            ActivityType.GRID_MATH -> {
                val cell = snapshot?.options?.firstOrNull { it.id == optionId }?.cellIndex
                val size = snapshot?.gameConfig?.gridSize
                if (cell == null || size == null || size <= 0) optionId else "Клетка ${cell / size + 1}-${cell % size + 1}"
            }
            ActivityType.SORT_LETTERS -> "${snapshot?.options?.firstOrNull { it.id == optionId }?.label ?: optionId} → ${attempt.secondaryValue.orEmpty()}"
            ActivityType.TOWERS -> {
                val plate = snapshot?.options?.firstOrNull { it.id == optionId }?.label ?: optionId
                "$plate → ${attempt.secondaryValue?.toIntOrNull()?.let { "$it ${bricksWord(it)}" } ?: attempt.secondaryValue.orEmpty()}"
            }
            ActivityType.MEMORY, ActivityType.WORD_BUILD, ActivityType.POP, ActivityType.TYPE_WORD, ActivityType.BASKET, ActivityType.CATEGORY_HOUSE, ActivityType.MISSING,
            ActivityType.SPLIT_WORD, ActivityType.FIND_WORDS ->
                snapshot?.options?.firstOrNull { it.id == optionId }?.label ?: optionId
            else -> definitionFor(record).options.firstOrNull { it.id == optionId }?.label ?: optionId
        }
    }

    private fun beatsWord(count: Int): String = plural(count, "удар", "удара", "ударов")
    private fun bricksWord(count: Int): String = plural(count, "кубик", "кубика", "кубиков")
    private fun plural(count: Int, one: String, few: String, many: String): String = when {
        count % 10 == 1 && count % 100 != 11 -> one
        count % 10 in 2..4 && count % 100 !in 12..14 -> few
        else -> many
    }

    private fun requireSpecialist(authorized: AuthorizedSession) {
        if (authorized.role != DeviceRole.SPECIALIST) throw ApiException.forbidden()
    }
    private fun String.toUuid(): UUID = runCatching { UUID.fromString(this) }
        .getOrElse { throw ApiException.badRequest("Некорректный идентификатор упражнения") }
    private fun ExerciseRecord.toDto() = ExerciseDto(
        id, instructionText, audioAssetKey,
        options.sortedBy { it.position }.map { ExerciseOptionDto(it.id, it.label, it.imageAssetKey, it.position) }
    )
    private fun SessionExerciseRecord.activityType() = snapshot?.activityType ?: ActivityType.SINGLE_CHOICE
    private fun kz.oyla.server.model.WhiteboardExerciseConfig.toDto() = WhiteboardExerciseConfigDto(backgroundAssetId, backgroundUrl, childDrawingInitiallyEnabled, availableColors, defaultColor, defaultBrushSize, allowEraser, allowClear, traceTemplate)
}
