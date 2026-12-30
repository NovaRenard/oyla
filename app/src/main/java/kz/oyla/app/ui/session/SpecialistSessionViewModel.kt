package kz.oyla.app.ui.session

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kz.oyla.app.data.remote.OylaWebSocketClient
import kz.oyla.app.data.remote.SocketConnectionState
import kz.oyla.app.data.remote.SocketEvent
import kz.oyla.app.data.remote.dto.SessionSummaryResponse
import kz.oyla.app.data.remote.dto.SessionWebSocketEvent
import kz.oyla.app.data.remote.dto.WhiteboardPointDto
import kz.oyla.app.data.remote.dto.WhiteboardTool
import kz.oyla.app.data.remote.dto.WhiteboardColor
import kz.oyla.app.data.remote.dto.WhiteboardBrushSize
import kz.oyla.app.data.remote.dto.WhiteboardClientEvent
import kz.oyla.app.data.session.ExerciseActionResult
import kz.oyla.app.data.session.SessionActionResult
import kz.oyla.app.data.session.SessionDetails
import kz.oyla.app.data.session.SessionRepository
import kz.oyla.app.data.remote.dto.DeviceLessonResponse
import kz.oyla.app.domain.model.DeviceRole

data class SpecialistSessionUiState(
    val session: SessionDetails? = null,
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val socketState: SocketConnectionState = SocketConnectionState.DISCONNECTED,
    val creationSuccessId: String? = null,
    val sessionEndedId: String? = null,
    val summary: SessionSummaryResponse? = null,
    val exercise: ExerciseUiState = ExerciseUiState(),
    /** Null when the server predates the flexible plan: the panel then keeps the plain progress bar. */
    val plan: List<kz.oyla.app.data.remote.dto.PlanItemDto>? = null,
    /** The next exercise starts by itself a few seconds after the child finishes. */
    val autoAdvance: Boolean = true,
    /** Seconds left before the automatic move, while it is counting. */
    val autoCountdown: Int? = null,
    /** The new lesson summary with proposed 0–4 marks; null until loaded. */
    val marks: kz.oyla.app.data.remote.dto.LessonMarksSummary? = null,
    val marksLoading: Boolean = false,
    val marksSaving: Boolean = false,
    val marksError: String? = null,
    /** After «Отправить»: flower before → after, grown skills and the CRM status. */
    val marksResult: kz.oyla.app.data.remote.dto.LessonMarksResult? = null,
    /** A short line after a prompt or help mark («Подсказка отправлена»). */
    val helpNotice: String? = null,
    /** Calm mode is on: the preview moves as little as the child's screen. */
    val calm: Boolean = false
) {
    val currentPlanItem get() = plan?.firstOrNull { it.isCurrent }
    /** The first exercise after the current one that has not been done yet. */
    val nextPendingItem get() = currentPlanItem?.let { current -> plan?.firstOrNull { it.position > current.position && it.status == "PENDING" } }
}

class SpecialistSessionViewModel(
    private val repository: SessionRepository,
    private val webSocketClient: OylaWebSocketClient,
    val mediaToken: String? = null,
    private val comfort: kotlinx.coroutines.flow.Flow<kz.oyla.app.data.local.LessonComfort> = kotlinx.coroutines.flow.flowOf(kz.oyla.app.data.local.LessonComfort())
) : ViewModel() {
    private val _uiState = MutableStateFlow(SpecialistSessionUiState())
    val uiState = _uiState.asStateFlow()
    private var socketJob: Job? = null
    private var timerJob: Job? = null
    private val nextExerciseGuard = NextExerciseGuard()
    private data class StrokeBuffer(val points: MutableList<WhiteboardPointDto> = mutableListOf(), var flushJob: Job? = null)
    private val strokeBuffers = mutableMapOf<String, StrokeBuffer>()
    private val localStrokeIds = mutableSetOf<String>()
    private var planJob: Job? = null
    private var autoJob: Job? = null

    fun createSession(childName: String) {
        if (_uiState.value.isLoading || childName.trim().isEmpty()) return
        _uiState.value = _uiState.value.copy(isLoading = true, errorMessage = null, creationSuccessId = null)
        viewModelScope.launch {
            when (val result = repository.createSession(childName)) {
                is SessionActionResult.Success -> {
                    val session = result.value.copy(childName = childName.trim())
                    _uiState.value = SpecialistSessionUiState(
                        session = session, creationSuccessId = session.sessionId,
                        exercise = ExerciseUiState(sessionId = session.sessionId, childName = session.childName)
                    )
                    observeSocket(session)
                }
                is SessionActionResult.Failure -> _uiState.value = _uiState.value.copy(isLoading = false, errorMessage = result.error.message)
            }
        }
    }

    fun startManagedLesson(lesson: DeviceLessonResponse) {
        if (_uiState.value.isLoading) return
        _uiState.value = _uiState.value.copy(isLoading = true, errorMessage = null)
        viewModelScope.launch {
            val session = repository.adoptManagedSpecialistLesson(lesson)
            _uiState.value = SpecialistSessionUiState(
                session = session,
                creationSuccessId = session.sessionId,
                exercise = ExerciseUiState(sessionId = session.sessionId, childName = session.childName)
            )
            observeSocket(session)
            loadCurrentExercise()
        }
    }

    fun restoreActiveSession() {
        if (_uiState.value.isLoading || _uiState.value.session != null) return
        _uiState.value = _uiState.value.copy(isLoading = true, errorMessage = null)
        viewModelScope.launch {
            when (val result = repository.restoreActiveSession(DeviceRole.SPECIALIST)) {
                is SessionActionResult.Success -> {
                    val session = result.value
                    _uiState.value = _uiState.value.copy(
                        session = session, isLoading = false,
                        exercise = _uiState.value.exercise.copy(sessionId = session.sessionId, childName = session.childName)
                    )
                    observeSocket(session)
                    loadCurrentExercise()
                }
                is SessionActionResult.Failure -> _uiState.value = _uiState.value.copy(isLoading = false, errorMessage = result.error.message)
                null -> _uiState.value = _uiState.value.copy(isLoading = false)
            }
        }
    }

    fun consumeCreationSuccess() { _uiState.value = _uiState.value.copy(creationSuccessId = null) }
    fun consumeSessionEnd() { _uiState.value = _uiState.value.copy(sessionEndedId = null) }

    /** Kept under the old name for the current screen; it now loads any current plan position. */
    fun loadFirstExercise() = loadCurrentExercise()

    fun loadCurrentExercise() {
        val session = _uiState.value.session ?: return
        if (_uiState.value.exercise.isCommandLoading) return
        setExercise { it.copy(isCommandLoading = true, errorMessage = null) }
        viewModelScope.launch {
            when (val result = repository.getExerciseState(session)) {
                is ExerciseActionResult.Success -> applyStateSnapshot(result.value)
                is ExerciseActionResult.Failure -> setExercise { it.copy(errorMessage = result.message) }
            }
            setExercise { it.copy(isCommandLoading = false) }
            refreshPlan()
        }
    }

    fun showExercise() = command("Не удалось показать задание") { session, state ->
        val exercise = state.exercise.exercise ?: return@command null
        repository.showExercise(session, exercise.id).also { result ->
            if (result is ExerciseActionResult.Success) setExercise {
                it.copy(sessionExerciseId = result.value.sessionExerciseId, exerciseStatus = result.value.status.toExerciseUiStatus())
            }
        }
    }

    fun startExercise() = command("Не удалось начать задание") { session, state ->
        val id = state.exercise.sessionExerciseId ?: return@command null
        repository.startExercise(session, id).also { result ->
            if (result is ExerciseActionResult.Success) setExercise {
                it.copy(exerciseStatus = result.value.status.toExerciseUiStatus(), startedAt = result.value.startedAt)
            }.also { startElapsedTicker(result.value.startedAt) }
        }
    }

    /**
     * One tap for the specialist: the server still needs "show" then "start", but they are
     * sent back to back so the child goes straight into the task.
     */
    fun launchExercise() {
        val state = _uiState.value
        val session = state.session ?: return
        if (state.exercise.isCommandLoading) return
        setExercise { it.copy(isCommandLoading = true, errorMessage = null) }
        viewModelScope.launch {
            launchCurrent(session)
            setExercise { it.copy(isCommandLoading = false) }
        }
    }

    private suspend fun launchCurrent(session: SessionDetails) {
        var current = _uiState.value.exercise
        if (current.exerciseStatus == ExerciseUiStatus.PENDING) {
            val exercise = current.exercise ?: return
            when (val shown = repository.showExercise(session, exercise.id)) {
                is ExerciseActionResult.Success -> setExercise {
                    it.copy(sessionExerciseId = shown.value.sessionExerciseId, exerciseStatus = shown.value.status.toExerciseUiStatus())
                }
                is ExerciseActionResult.Failure -> { setExercise { it.copy(errorMessage = shown.message.ifBlank { "Не удалось показать задание" }) }; return }
            }
            current = _uiState.value.exercise
        }
        if (current.exerciseStatus == ExerciseUiStatus.SHOWN) {
            val id = current.sessionExerciseId ?: return
            when (val started = repository.startExercise(session, id)) {
                is ExerciseActionResult.Success -> {
                    setExercise { it.copy(exerciseStatus = started.value.status.toExerciseUiStatus(), startedAt = started.value.startedAt) }
                    startElapsedTicker(started.value.startedAt)
                }
                is ExerciseActionResult.Failure -> setExercise { it.copy(errorMessage = started.message.ifBlank { "Не удалось начать задание" }) }
            }
        }
    }

    /** "Next" opens the following task and starts it right away. */
    fun nextExercise() {
        cancelAutoAdvance()
        val state = _uiState.value
        val session = state.session ?: return
        val id = state.exercise.sessionExerciseId ?: return
        if (!state.exercise.canMoveToNext() || !nextExerciseGuard.tryAcquire()) return
        setExercise { it.copy(isCommandLoading = true, errorMessage = null) }
        viewModelScope.launch {
            when (val result = repository.nextExercise(session, id)) {
                is ExerciseActionResult.Success -> { applyStateSnapshot(result.value); launchCurrent(session) }
                is ExerciseActionResult.Failure -> setExercise { it.copy(errorMessage = result.message.ifBlank { "Не удалось открыть следующее задание" }) }
            }
            nextExerciseGuard.release()
            setExercise { it.copy(isCommandLoading = false) }
        }
    }

    /** «Ещё раз»: a fresh variant of the current exercise follows at once; an unfinished one is closed as skipped. */
    fun repeatExercise() = planCommand("Не удалось повторить задание", launch = true) { session, state ->
        val id = state.exercise.sessionExerciseId ?: return@planCommand null
        repository.repeatExercise(session, id)
    }

    /** «Пропустить»: moves to the next exercise that has not been done, closing the current one without a mark. */
    fun skipExercise() = planCommand("Не удалось пропустить задание", launch = true) { session, state ->
        val target = state.nextPendingItem ?: return@planCommand null
        repository.gotoExercise(session, target.sessionExerciseId)
    }

    /** Tap on a step in the strip: jump to any exercise that is still ahead. */
    fun gotoExercise(sessionExerciseId: String) = planCommand("Не удалось перейти к заданию", launch = true) { session, state ->
        val target = state.plan?.firstOrNull { it.sessionExerciseId == sessionExerciseId } ?: return@planCommand null
        if (target.isCurrent || target.status != "PENDING") return@planCommand null
        repository.gotoExercise(session, sessionExerciseId)
    }

    /** «Вставить игру»: right after the current exercise; with [startNow] the lesson moves to it immediately. */
    fun insertExercises(items: List<kz.oyla.app.data.remote.dto.LessonPlanItemInput>, startNow: Boolean) =
        planCommand("Не удалось вставить игру", launch = startNow) { session, _ -> repository.insertExercises(session, items, startNow) }

    fun setAutoAdvance(enabled: Boolean) {
        _uiState.value = _uiState.value.copy(autoAdvance = enabled)
        if (!enabled) cancelAutoAdvance()
    }

    private fun planCommand(
        fallback: String, launch: Boolean,
        block: suspend (SessionDetails, SpecialistSessionUiState) -> ExerciseActionResult<kz.oyla.app.data.remote.dto.ExerciseStateResponse>?
    ) {
        val state = _uiState.value
        val session = state.session ?: return
        if (state.exercise.isCommandLoading) return
        cancelAutoAdvance()
        setExercise { it.copy(isCommandLoading = true, errorMessage = null) }
        viewModelScope.launch {
            when (val result = block(session, _uiState.value)) {
                is ExerciseActionResult.Success -> {
                    applyStateSnapshot(result.value)
                    if (launch && result.value.exerciseStatus == "PENDING") launchCurrent(session)
                }
                is ExerciseActionResult.Failure -> setExercise { it.copy(errorMessage = result.message.ifBlank { fallback }) }
                null -> Unit
            }
            setExercise { it.copy(isCommandLoading = false) }
            refreshPlan()
        }
    }

    /** Coalesces the bursts of socket events into one plan request. */
    private fun refreshPlan() {
        val session = _uiState.value.session ?: return
        planJob?.cancel()
        planJob = viewModelScope.launch {
            delay(150)
            when (val result = repository.getPlan(session)) {
                is ExerciseActionResult.Success -> _uiState.value = _uiState.value.copy(plan = result.value)
                is ExerciseActionResult.Failure -> Unit // keep the last known strip
                null -> _uiState.value = _uiState.value.copy(plan = null)
            }
        }
    }

    private fun scheduleAutoAdvance() {
        val state = _uiState.value
        if (!state.autoAdvance || autoJob?.isActive == true) return
        val exercise = state.exercise
        if (exercise.exerciseStatus != ExerciseUiStatus.COMPLETED || exercise.planCompleted || exercise.currentPosition >= exercise.totalExercises) return
        if (exercise.exercise?.activityType == "WHITEBOARD") return
        autoJob = viewModelScope.launch {
            for (left in 2 downTo 1) {
                _uiState.value = _uiState.value.copy(autoCountdown = left)
                delay(1_000)
            }
            _uiState.value = _uiState.value.copy(autoCountdown = null)
            autoJob = null
            nextExercise()
        }
    }

    fun cancelAutoAdvance() {
        autoJob?.cancel(); autoJob = null
        if (_uiState.value.autoCountdown != null) _uiState.value = _uiState.value.copy(autoCountdown = null)
    }

    /** «Сам / С подсказкой / Рукой» for the next answer of the current exercise. */
    fun setHelp(level: kz.oyla.app.data.remote.dto.HelpLevel) {
        val state = _uiState.value
        val session = state.session ?: return
        val id = state.exercise.sessionExerciseId ?: return
        val before = state.exercise.helpLevel
        setExercise { it.copy(helpLevel = level) }
        viewModelScope.launch {
            when (val result = repository.setHelp(session, kz.oyla.app.data.remote.dto.SetHelpRequest(id, level))) {
                is ExerciseActionResult.Success -> Unit
                is ExerciseActionResult.Failure -> { setExercise { it.copy(helpLevel = before) }; notice(result.message) }
            }
        }
    }

    /** Corrects the help of an answer already given (tap on its badge in the log). */
    fun setAnswerHelp(answer: AnswerUiModel, level: kz.oyla.app.data.remote.dto.HelpLevel) {
        val state = _uiState.value
        val session = state.session ?: return
        val id = state.exercise.sessionExerciseId ?: return
        val attemptId = answer.attemptId ?: return
        setExercise { ex -> ex.copy(answerLog = ex.answerLog.map { if (it.attemptId == attemptId) it.copy(helpLevel = level) else it }) }
        viewModelScope.launch {
            val result = repository.setHelp(session, kz.oyla.app.data.remote.dto.SetHelpRequest(id, level, attemptId))
            if (result is ExerciseActionResult.Failure) {
                setExercise { ex -> ex.copy(answerLog = ex.answerLog.map { if (it.attemptId == attemptId) it.copy(helpLevel = answer.helpLevel) else it }) }
                notice(result.message)
            }
        }
    }

    /** A prompt on the child tablet: light up the answer, say the task again, or take a wrong card away. */
    fun sendPrompt(kind: kz.oyla.app.data.remote.dto.PromptKind) {
        val state = _uiState.value
        val session = state.session ?: return
        val id = state.exercise.sessionExerciseId ?: return
        viewModelScope.launch {
            when (val result = repository.prompt(session, kz.oyla.app.data.remote.dto.PromptRequest(id, kind))) {
                is ExerciseActionResult.Success -> {
                    applyPrompt(result.value.sessionExerciseId, result.value.kind, result.value.optionIds, result.value.helpLevel)
                    notice(when (kind) {
                        kz.oyla.app.data.remote.dto.PromptKind.GLOW -> "Ответ подсвечен на планшете"
                        kz.oyla.app.data.remote.dto.PromptKind.REPEAT -> "Задание прозвучит ещё раз"
                        kz.oyla.app.data.remote.dto.PromptKind.REDUCE -> "Одна лишняя карточка убрана"
                    })
                }
                is ExerciseActionResult.Failure -> notice(result.message)
            }
        }
    }

    private fun applyPrompt(sessionExerciseId: String?, kind: kz.oyla.app.data.remote.dto.PromptKind?, optionIds: List<String>, help: kz.oyla.app.data.remote.dto.HelpLevel?) =
        setExercise { ex ->
            if (sessionExerciseId != null && sessionExerciseId != ex.sessionExerciseId) return@setExercise ex
            ex.copy(
                helpLevel = help ?: ex.helpLevel,
                reducedOptionIds = if (kind == kz.oyla.app.data.remote.dto.PromptKind.REDUCE) (ex.reducedOptionIds + optionIds).distinct() else ex.reducedOptionIds
            )
        }

    private var noticeJob: Job? = null
    private fun notice(text: String) {
        noticeJob?.cancel()
        _uiState.value = _uiState.value.copy(helpNotice = text)
        noticeJob = viewModelScope.launch { delay(2_500); _uiState.value = _uiState.value.copy(helpNotice = null) }
    }

    /** The new summary: what the lesson trained and the proposed 0–4 marks. */
    fun loadMarks(force: Boolean = false) {
        val session = _uiState.value.session ?: return
        if (_uiState.value.marksLoading || (_uiState.value.marks != null && !force)) return
        _uiState.value = _uiState.value.copy(marksLoading = true, marksError = null)
        viewModelScope.launch {
            when (val result = repository.skillSummary(session)) {
                is ExerciseActionResult.Success -> _uiState.value = _uiState.value.copy(marks = result.value, marksLoading = false)
                is ExerciseActionResult.Failure -> _uiState.value = _uiState.value.copy(marksLoading = false, marksError = result.message)
            }
        }
    }

    /**
     * Saves the marks (and sends them to the CRM when [sendToCrm]), then completes the session. The result stays in
     * the state for the «Отправлено» screen even though the session itself is cleared.
     */
    fun saveMarks(marks: List<kz.oyla.app.data.remote.dto.LessonMarkInput>, comment: String?, sendToCrm: Boolean) {
        val session = _uiState.value.session ?: return
        if (_uiState.value.marksSaving) return
        _uiState.value = _uiState.value.copy(marksSaving = true, marksError = null)
        viewModelScope.launch {
            when (val result = repository.saveSkillMarks(session, kz.oyla.app.data.remote.dto.SaveLessonMarksRequest(marks, comment?.takeIf { it.isNotBlank() }, sendToCrm))) {
                is ExerciseActionResult.Success -> {
                    val saved = result.value
                    val child = _uiState.value.marks
                    // The result is kept first and the socket closed, so the «session completed» echo cannot send
                    // the screen home before «Отправлено» shows.
                    socketJob?.cancel()
                    _uiState.value = _uiState.value.copy(marksResult = saved)
                    when (val done = repository.completeActiveSession()) {
                        is SessionActionResult.Success -> {
                            socketJob?.cancel(); timerJob?.cancel(); cancelAutoAdvance()
                            _uiState.value = SpecialistSessionUiState(marks = child, marksResult = saved)
                        }
                        is SessionActionResult.Failure -> _uiState.value = _uiState.value.copy(marksSaving = false, marksResult = saved, marksError = done.error.message)
                    }
                }
                is ExerciseActionResult.Failure -> _uiState.value = _uiState.value.copy(marksSaving = false, marksError = result.message)
            }
        }
    }

    /** Leaves the «Отправлено» screen. */
    fun clearMarksResult() { _uiState.value = SpecialistSessionUiState() }

    /** WHITEBOARD and SAY_WORD: the specialist says the task is done. */
    fun completeWhiteboardExercise() = command("Не удалось завершить задание") { session, state ->
        val id = state.exercise.sessionExerciseId ?: return@command null
        repository.completeWhiteboardExercise(session, id).also {
            if (it is ExerciseActionResult.Success) { applyStateSnapshot(it.value); scheduleAutoAdvance() }
        }
    }

    fun selectWhiteboardTool(tool: WhiteboardTool) = setExercise { state ->
        val config = state.exercise?.whiteboardConfig ?: return@setExercise state
        if (tool == WhiteboardTool.ERASER && !config.allowEraser) state else state.copy(whiteboard = (state.whiteboard ?: defaultWhiteboard(config)).copy(selectedTool = tool))
    }
    fun selectWhiteboardColor(color: WhiteboardColor) = setExercise { state ->
        val config = state.exercise?.whiteboardConfig ?: return@setExercise state
        if (color !in config.availableColors) state else state.copy(whiteboard = (state.whiteboard ?: defaultWhiteboard(config)).copy(selectedTool = WhiteboardTool.PEN, selectedColor = color))
    }
    fun selectWhiteboardBrush(size: WhiteboardBrushSize) = setExercise { state ->
        val config = state.exercise?.whiteboardConfig ?: return@setExercise state
        state.copy(whiteboard = (state.whiteboard ?: defaultWhiteboard(config)).copy(selectedBrushSize = size))
    }
    fun beginWhiteboardStroke(point: WhiteboardPointDto): String? {
        val state = _uiState.value.exercise; val session = _uiState.value.session ?: return null; val config = state.exercise?.whiteboardConfig ?: return null
        val board = state.whiteboard ?: defaultWhiteboard(config); val id = UUID.randomUUID().toString()
        if (state.exerciseStatus != ExerciseUiStatus.RUNNING || state.connectionState != SocketConnectionState.CONNECTED) return null
        val stroke = WhiteboardStrokeUi(id, "SPECIALIST", board.selectedTool, board.selectedTool.takeIf { it == WhiteboardTool.PEN }?.let { board.selectedColor }, board.selectedBrushSize, emptyList())
        if (!webSocketClient.sendWhiteboardEvent(session.sessionId, WhiteboardClientEvent("WHITEBOARD_STROKE_STARTED", state.sessionExerciseId, id, stroke.tool, stroke.color, stroke.brushSize))) return null
        localStrokeIds += id; strokeBuffers[id] = StrokeBuffer()
        setExercise { it.copy(whiteboard = board.copy(inProgress = board.inProgress + (id to stroke))) }
        appendWhiteboardPoint(id, point)
        return id
    }
    fun appendWhiteboardPoint(strokeId: String, point: WhiteboardPointDto) {
        setExercise { state -> val board = state.whiteboard ?: return@setExercise state; val stroke = board.inProgress[strokeId] ?: return@setExercise state
            state.copy(whiteboard = board.copy(inProgress = board.inProgress + (strokeId to stroke.copy(points = stroke.points + point)))) }
        val buffer = strokeBuffers[strokeId] ?: return; buffer.points += point
        if (buffer.points.size >= 12) flushWhiteboardPoints(strokeId) else if (buffer.flushJob == null) buffer.flushJob = viewModelScope.launch { delay(32); flushWhiteboardPoints(strokeId) }
    }
    fun endWhiteboardStroke(strokeId: String) {
        flushWhiteboardPoints(strokeId); val session = _uiState.value.session ?: return; val state = _uiState.value.exercise
        if (webSocketClient.sendWhiteboardEvent(session.sessionId, WhiteboardClientEvent("WHITEBOARD_STROKE_COMPLETED", state.sessionExerciseId, strokeId, clientEventId = UUID.randomUUID().toString()))) strokeBuffers.remove(strokeId)?.flushJob?.cancel()
    }
    fun whiteboardUndo() = sendWhiteboardSimple("WHITEBOARD_UNDO")
    fun whiteboardClear() = sendWhiteboardSimple("WHITEBOARD_CLEAR")
    fun setChildDrawingEnabled(enabled: Boolean) = sendWhiteboardSimple("WHITEBOARD_CHILD_PERMISSION_CHANGED", enabled)

    fun loadSummary() {
        val session = _uiState.value.session ?: return
        if (_uiState.value.isLoading || _uiState.value.summary != null) return
        _uiState.value = _uiState.value.copy(isLoading = true, errorMessage = null)
        viewModelScope.launch {
            when (val result = repository.getSummary(session)) {
                is ExerciseActionResult.Success -> _uiState.value = _uiState.value.copy(summary = result.value, isLoading = false)
                is ExerciseActionResult.Failure -> _uiState.value = _uiState.value.copy(isLoading = false, errorMessage = result.message)
            }
        }
    }

    fun completeSession(onCompleted: () -> Unit) {
        if (_uiState.value.isLoading) return
        _uiState.value = _uiState.value.copy(isLoading = true, errorMessage = null)
        viewModelScope.launch {
            when (val result = repository.completeActiveSession()) {
                is SessionActionResult.Success -> {
                    socketJob?.cancel(); timerJob?.cancel(); cancelAutoAdvance(); _uiState.value = SpecialistSessionUiState(); onCompleted()
                }
                is SessionActionResult.Failure -> _uiState.value = _uiState.value.copy(isLoading = false, errorMessage = result.error.message)
            }
        }
    }

    fun cancelSession(onCancelled: () -> Unit) {
        if (_uiState.value.isLoading) return
        _uiState.value = _uiState.value.copy(isLoading = true, errorMessage = null)
        viewModelScope.launch {
            when (val result = repository.cancelActiveSession()) {
                is SessionActionResult.Success -> {
                    socketJob?.cancel(); timerJob?.cancel(); _uiState.value = SpecialistSessionUiState(); onCancelled()
                }
                is SessionActionResult.Failure -> _uiState.value = _uiState.value.copy(isLoading = false, errorMessage = result.error.message)
            }
        }
    }

    private fun command(fallback: String, block: suspend (SessionDetails, SpecialistSessionUiState) -> ExerciseActionResult<*>?) {
        val state = _uiState.value
        val session = state.session ?: return
        if (state.exercise.isCommandLoading) return
        setExercise { it.copy(isCommandLoading = true, errorMessage = null) }
        viewModelScope.launch {
            val result = block(session, _uiState.value)
            if (result is ExerciseActionResult.Failure) setExercise { it.copy(errorMessage = result.message.ifBlank { fallback }) }
            setExercise { it.copy(isCommandLoading = false) }
        }
    }

    private fun observeSocket(session: SessionDetails) {
        socketJob?.cancel()
        socketJob = viewModelScope.launch {
            // The server keeps it for the lesson, so a child tablet that joins later gets it too.
            launch {
                comfort.combine(_uiState.map { it.socketState }.distinctUntilChanged()) { value, socket -> value to socket }.collect { (value, socket) ->
                    _uiState.value = _uiState.value.copy(calm = value.calm)
                    if (socket == SocketConnectionState.CONNECTED) repository.setComfort(session, value)
                }
            }
            webSocketClient.observeSession(session.sessionId, session.token).collect { event ->
                when (event) {
                    is SocketEvent.ConnectionState -> {
                        _uiState.value = _uiState.value.copy(socketState = event.state)
                        setExercise { it.copy(connectionState = event.state) }
                    }
                    is SocketEvent.ServerEvent -> handleServerEvent(session, event.event)
                }
            }
        }
    }

    private fun handleServerEvent(session: SessionDetails, event: SessionWebSocketEvent) {
        when (event.type) {
            "STATE_SNAPSHOT", "CHILD_CONNECTED" -> {
                val current = _uiState.value.session ?: session
                _uiState.value = _uiState.value.copy(session = current.copy(
                    status = event.status ?: current.status, childConnected = event.childConnected ?: current.childConnected
                ))
                if (event.type == "STATE_SNAPSHOT" && event.sessionExerciseId != null) applyExerciseEvent(event, reset = true)
            }
            "EXERCISE_CHANGED" -> {
                // «Сказал» is announced this way too: the same exercise, now completed. Its countdown goes on.
                if (!isSameCompletedExercise(_uiState.value.exercise.sessionExerciseId, event.sessionExerciseId, event.exerciseStatus)) cancelAutoAdvance()
                applyExerciseEvent(event, reset = true); refreshPlan()
            }
            "EXERCISE_SHOWN", "EXERCISE_STARTED" -> applyExerciseEvent(event)
            "ANSWER_RECEIVED", "EXERCISE_COMPLETED" -> {
                applyExerciseEvent(event)
                refreshPlan()
                if (_uiState.value.exercise.exerciseStatus == ExerciseUiStatus.COMPLETED) scheduleAutoAdvance()
            }
            "WHITEBOARD_STROKE_STARTED", "WHITEBOARD_STROKE_POINTS", "WHITEBOARD_STROKE_COMPLETED", "WHITEBOARD_CLEARED", "WHITEBOARD_UNDONE", "WHITEBOARD_CHILD_PERMISSION_CHANGED" -> applyWhiteboardEvent(event)
            "PROMPT" -> applyPrompt(event.sessionExerciseId, event.kind, event.optionIds, event.helpLevel)
            "EXERCISE_PLAN_COMPLETED" -> { cancelAutoAdvance(); setExercise { it.copy(planCompleted = true) }; refreshPlan() }
            "SESSION_CANCELLED", "SESSION_COMPLETED" -> {
                socketJob?.cancel(); timerJob?.cancel()
                if (_uiState.value.marksSaving || _uiState.value.marksResult != null) return
                _uiState.value = _uiState.value.copy(errorMessage = "Занятие завершено", sessionEndedId = event.sessionId)
                viewModelScope.launch { repository.clearActiveSession() }
            }
        }
    }

    private fun applyStateSnapshot(state: kz.oyla.app.data.remote.dto.ExerciseStateResponse) {
        val old = _uiState.value.exercise
        val restored = state.toUiState(old.sessionId, old.childName, old.connectionState)
        setExercise { restored.copy(isCommandLoading = old.isCommandLoading) }
        state.startedAt?.takeIf { state.exerciseStatus == "RUNNING" }?.let(::startElapsedTicker)
        if (state.exerciseStatus == "COMPLETED") timerJob?.cancel()
    }

    private fun applyExerciseEvent(event: SessionWebSocketEvent, reset: Boolean = false) {
        val old = _uiState.value.exercise
        val base = if (reset) old.resetForExerciseChange(
            newSessionExerciseId = event.sessionExerciseId,
            newExercise = event.exercise?.toUi(event.correctOptionId),
            newStatus = (event.exerciseStatus ?: "PENDING").toExerciseUiStatus(),
            newPosition = event.currentPosition ?: old.currentPosition,
            newTotal = event.totalExercises ?: old.totalExercises,
            newHasNext = event.hasNext ?: ((event.currentPosition ?: old.currentPosition) < (event.totalExercises ?: old.totalExercises)),
            newPlanCompleted = event.planCompleted ?: false,
            newWhiteboard = event.whiteboardState?.toUi(event.exercise?.whiteboardConfig ?: old.exercise?.whiteboardConfig)
        ) else old
        val answer = event.latestAnswer?.toUi() ?: if (event.selectedOptionId != null && event.isCorrect != null) {
            AnswerUiModel(event.selectedOptionId, event.selectedOptionLabel.orEmpty(), event.isCorrect,
                event.attemptNumber ?: base.attemptCount + 1, event.responseTimeMs ?: 0,
                event.secondaryValue, event.progressDone ?: 0, event.progressTotal ?: 0,
                event.attemptId, event.helpLevel ?: kz.oyla.app.data.remote.dto.HelpLevel.SELF)
        } else base.latestAnswer
        setExercise {
            base.copy(
                sessionExerciseId = event.sessionExerciseId ?: base.sessionExerciseId,
                exercise = event.exercise?.toUi(event.correctOptionId ?: base.exercise?.correctOptionId) ?: base.exercise,
                exerciseStatus = (event.exerciseStatus ?: base.exerciseStatus.name).toExerciseUiStatus(),
                latestAnswer = answer, attemptCount = event.attemptCount ?: event.attemptNumber ?: base.attemptCount,
                startedAt = event.startedAt ?: base.startedAt,
                currentPosition = event.currentPosition ?: base.currentPosition,
                totalExercises = event.totalExercises ?: base.totalExercises,
                hasNext = event.hasNext ?: base.hasNext,
                planCompleted = event.planCompleted ?: base.planCompleted,
                whiteboard = event.whiteboardState?.toUi(base.exercise?.whiteboardConfig, base.whiteboard) ?: base.whiteboard,
                progressDone = event.progressDone?.let { done -> maxOf(done, if (reset) 0 else base.progressDone) } ?: base.progressDone,
                progressTotal = event.progressTotal ?: base.progressTotal,
                solvedOptionIds = when {
                    event.solvedOptionIds != null -> (base.solvedOptionIds + event.solvedOptionIds).distinct()
                    event.type == "ANSWER_RECEIVED" && event.isCorrect == true && event.selectedOptionId != null &&
                        base.exercise?.activityType in MULTI_STEP_TYPES -> (base.solvedOptionIds + event.selectedOptionId).distinct()
                    else -> base.solvedOptionIds
                },
                answerLog = if (event.type == "ANSWER_RECEIVED" && answer != null) base.answerLog.withAnswer(answer) else base.answerLog,
                // The server forgets the help after a right answer; a wrong one keeps it for the next try.
                helpLevel = if (event.type == "ANSWER_RECEIVED" && event.isCorrect == true) kz.oyla.app.data.remote.dto.HelpLevel.SELF else base.helpLevel,
                reducedOptionIds = event.reducedOptionIds ?: base.reducedOptionIds
            )
        }
        event.startedAt?.let(::startElapsedTicker)
        if (event.exerciseStatus == "COMPLETED") timerJob?.cancel()
    }

    private fun startElapsedTicker(startedAt: String) {
        timerJob?.cancel()
        val started = runCatching { Instant.parse(startedAt) }.getOrNull() ?: return
        timerJob = viewModelScope.launch {
            while (isActive && _uiState.value.exercise.exerciseStatus == ExerciseUiStatus.RUNNING) {
                setExercise { it.copy(elapsedMillis = (Instant.now().toEpochMilli() - started.toEpochMilli()).coerceAtLeast(0)) }
                delay(1_000)
            }
        }
    }

    private fun setExercise(update: (ExerciseUiState) -> ExerciseUiState) {
        _uiState.value = _uiState.value.copy(exercise = update(_uiState.value.exercise))
    }
    private fun flushWhiteboardPoints(strokeId: String) {
        val buffer = strokeBuffers[strokeId] ?: return; buffer.flushJob?.cancel(); buffer.flushJob = null
        val points = buffer.points.toList(); buffer.points.clear(); if (points.isEmpty()) return
        val session = _uiState.value.session ?: return; val state = _uiState.value.exercise
        webSocketClient.sendWhiteboardEvent(session.sessionId, WhiteboardClientEvent("WHITEBOARD_STROKE_POINTS", state.sessionExerciseId, strokeId, points = points))
    }
    private fun sendWhiteboardSimple(type: String, enabled: Boolean? = null) {
        val session = _uiState.value.session ?: return; val state = _uiState.value.exercise
        webSocketClient.sendWhiteboardEvent(session.sessionId, WhiteboardClientEvent(type, state.sessionExerciseId, childDrawingEnabled = enabled))
    }
    private fun applyWhiteboardEvent(event: SessionWebSocketEvent) = setExercise { state ->
        val board = state.whiteboard ?: state.exercise?.whiteboardConfig?.let(::defaultWhiteboard) ?: return@setExercise state
        when (event.type) {
            "WHITEBOARD_STROKE_STARTED" -> {
                val id = event.strokeId ?: return@setExercise state
                if (id in board.inProgress) state else state.copy(whiteboard = board.copy(inProgress = board.inProgress + (id to WhiteboardStrokeUi(id, event.actorRole.orEmpty(), checkNotNull(event.tool), event.color, checkNotNull(event.brushSize), emptyList()))))
            }
            "WHITEBOARD_STROKE_POINTS" -> {
                val id = event.strokeId ?: return@setExercise state
                if (id in localStrokeIds) state else board.inProgress[id]?.let { stroke -> state.copy(whiteboard = board.copy(inProgress = board.inProgress + (id to stroke.copy(points = stroke.points + event.points)))) } ?: state
            }
            "WHITEBOARD_STROKE_COMPLETED" -> event.stroke?.toUi()?.let { stroke -> localStrokeIds.remove(stroke.id); state.copy(whiteboard = board.copy(strokes = (board.strokes.filterNot { it.id == stroke.id } + stroke).sortedBy { it.sequenceNumber }, inProgress = board.inProgress - stroke.id)) } ?: state
            "WHITEBOARD_CLEARED" -> state.copy(whiteboard = board.copy(strokes = emptyList(), inProgress = emptyMap(), clearRevision = event.clearRevision ?: board.clearRevision, boardRevision = event.boardRevision ?: board.boardRevision))
            "WHITEBOARD_UNDONE" -> state.copy(whiteboard = board.copy(strokes = board.strokes.filterNot { it.id == event.strokeId }, boardRevision = event.boardRevision ?: board.boardRevision))
            "WHITEBOARD_CHILD_PERMISSION_CHANGED" -> {
                val enabled = event.childDrawingEnabled ?: board.childDrawingEnabled
                state.copy(whiteboard = board.copy(
                    childDrawingEnabled = enabled,
                    inProgress = if (enabled) board.inProgress else board.inProgress.filterValues { it.actorRole != "CHILD" },
                    boardRevision = event.boardRevision ?: board.boardRevision
                ))
            }
            else -> state
        }
    }
    private fun defaultWhiteboard(config: kz.oyla.app.data.remote.dto.WhiteboardExerciseConfigDto) = WhiteboardUiState(selectedColor = config.defaultColor, selectedBrushSize = config.defaultBrushSize, childDrawingEnabled = config.childDrawingInitiallyEnabled)
    override fun onCleared() { socketJob?.cancel(); timerJob?.cancel(); autoJob?.cancel(); planJob?.cancel(); super.onCleared() }
}

class SpecialistSessionViewModelFactory(
    private val repository: SessionRepository, private val webSocketClient: OylaWebSocketClient, private val mediaToken: String? = null,
    private val comfort: kotlinx.coroutines.flow.Flow<kz.oyla.app.data.local.LessonComfort>
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T = SpecialistSessionViewModel(repository, webSocketClient, mediaToken, comfort) as T
}
