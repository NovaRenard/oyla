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
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kz.oyla.app.data.remote.OylaWebSocketClient
import kz.oyla.app.data.remote.SocketConnectionState
import kz.oyla.app.data.remote.SocketEvent
import kz.oyla.app.data.remote.dto.SessionWebSocketEvent
import kz.oyla.app.data.session.ExerciseActionResult
import kz.oyla.app.data.session.SessionActionResult
import kz.oyla.app.data.session.SessionDetails
import kz.oyla.app.data.session.SessionRepository
import kz.oyla.app.data.remote.dto.ChildLessonAssignmentResponse
import kz.oyla.app.data.remote.dto.WhiteboardPointDto
import kz.oyla.app.data.remote.dto.WhiteboardTool
import kz.oyla.app.data.remote.dto.WhiteboardColor
import kz.oyla.app.data.remote.dto.WhiteboardBrushSize
import kz.oyla.app.data.remote.dto.WhiteboardClientEvent
import kz.oyla.app.domain.model.DeviceRole

data class ChildSessionUiState(
    val session: SessionDetails? = null,
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val socketState: SocketConnectionState = SocketConnectionState.DISCONNECTED,
    val connectionSuccessId: String? = null,
    val sessionEndedId: String? = null,
    val exercise: ExerciseUiState = ExerciseUiState(),
    val comfort: kz.oyla.app.data.local.LessonComfort = kz.oyla.app.data.local.LessonComfort()
)

class ChildSessionViewModel(
    private val repository: SessionRepository,
    private val webSocketClient: OylaWebSocketClient,
    val mediaToken: String? = null
) : ViewModel() {
    private val _uiState = MutableStateFlow(ChildSessionUiState())
    val uiState = _uiState.asStateFlow()
    private var socketJob: Job? = null
    private var timerJob: Job? = null
    private val answerSubmissionGuard = AnswerSubmissionGuard()
    private val answerMutex = Mutex()
    private data class StrokeBuffer(val points: MutableList<WhiteboardPointDto> = mutableListOf(), var flushJob: Job? = null)
    private val strokeBuffers = mutableMapOf<String, StrokeBuffer>()
    private val localStrokeIds = mutableSetOf<String>()

    fun connect(connectionCode: String) {
        if (_uiState.value.isLoading || !connectionCode.matches(Regex("\\d{4}"))) return
        _uiState.value = _uiState.value.copy(isLoading = true, errorMessage = null, connectionSuccessId = null)
        viewModelScope.launch {
            when (val result = repository.connectSession(connectionCode)) {
                is SessionActionResult.Success -> {
                    val session = result.value
                    _uiState.value = ChildSessionUiState(
                        session = session, connectionSuccessId = session.sessionId,
                        exercise = ExerciseUiState(sessionId = session.sessionId, childName = session.childName)
                    )
                    observeSocket(session)
                    loadCurrentExercise()
                }
                is SessionActionResult.Failure -> _uiState.value = _uiState.value.copy(isLoading = false, errorMessage = result.error.message)
            }
        }
    }

    fun acceptManagedAssignment(assignment: ChildLessonAssignmentResponse, onAccepted: () -> Unit) {
        if (_uiState.value.isLoading) return
        _uiState.value = _uiState.value.copy(isLoading = true, errorMessage = null, connectionSuccessId = null)
        viewModelScope.launch {
            val session = repository.adoptManagedChildAssignment(assignment)
            _uiState.value = ChildSessionUiState(
                session = session,
                connectionSuccessId = session.sessionId,
                exercise = ExerciseUiState(sessionId = session.sessionId, childName = session.childName)
            )
            observeSocket(session)
            loadCurrentExercise()
            onAccepted()
        }
    }

    fun restoreActiveSession() {
        if (_uiState.value.isLoading) return
        if (_uiState.value.session != null) {
            loadCurrentExercise()
            return
        }
        _uiState.value = _uiState.value.copy(isLoading = true, errorMessage = null)
        viewModelScope.launch {
            when (val result = repository.restoreActiveSession(DeviceRole.CHILD)) {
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

    fun consumeConnectionSuccess() { _uiState.value = _uiState.value.copy(connectionSuccessId = null) }
    fun consumeSessionEnd() { _uiState.value = _uiState.value.copy(sessionEndedId = null) }

    fun cancelSession(onCancelled: () -> Unit) {
        if (_uiState.value.isLoading) return
        _uiState.value = _uiState.value.copy(isLoading = true, errorMessage = null)
        viewModelScope.launch {
            when (val result = repository.cancelActiveSession()) {
                is SessionActionResult.Success -> {
                    socketJob?.cancel(); timerJob?.cancel(); _uiState.value = ChildSessionUiState(); onCancelled()
                }
                is SessionActionResult.Failure -> _uiState.value = _uiState.value.copy(isLoading = false, errorMessage = result.error.message)
            }
        }
    }

    fun submitAnswer(optionId: String) = submitGameAnswer(optionId, null)

    /**
     * Single-choice style exercises lock the board until the server answers. Multi-step games
     * (pairs, sorting, word building, maze) judge each move locally for instant feedback, so
     * their moves are queued and sent in order without blocking the child.
     */
    fun submitGameAnswer(optionId: String, secondaryValue: String?) {
        val state = _uiState.value
        val session = state.session ?: return
        val exercise = state.exercise
        val id = exercise.sessionExerciseId ?: return
        if (exercise.exerciseStatus != ExerciseUiStatus.RUNNING) return
        val multiStep = exercise.exercise?.activityType in MULTI_STEP_TYPES
        if (!multiStep && (exercise.isAnswerPending || !answerSubmissionGuard.tryAcquire())) return
        if (!multiStep) setExercise { it.copy(isAnswerPending = true, pendingOptionId = optionId, feedbackMessage = null, errorMessage = null) }
        viewModelScope.launch {
            val result = answerMutex.withLock {
                repository.submitAnswer(session, id, optionId, UUID.randomUUID().toString(), secondaryValue)
            }
            when (result) {
                is ExerciseActionResult.Success -> {
                    val answer = result.value.toUi()
                    val completed = result.value.exerciseStatus == "COMPLETED"
                    setExercise {
                        if (it.sessionExerciseId != id) return@setExercise it
                        it.copy(
                            latestAnswer = answer, attemptCount = answer.attemptNumber,
                            exerciseStatus = result.value.exerciseStatus.toExerciseUiStatus(),
                            answerLog = it.answerLog.withAnswer(answer),
                            progressDone = maxOf(it.progressDone, answer.progressDone),
                            progressTotal = answer.progressTotal.takeIf { total -> total > 0 } ?: it.progressTotal,
                            solvedOptionIds = if (multiStep && answer.isCorrect && optionId !in it.solvedOptionIds) it.solvedOptionIds + optionId else it.solvedOptionIds,
                            isAnswerPending = !multiStep && !answer.isCorrect,
                            pendingOptionId = if (!multiStep && !answer.isCorrect) optionId else null,
                            feedbackMessage = when {
                                multiStep && !completed -> null
                                !answer.isCorrect -> "Попробуй ещё раз"
                                completed && it.currentPosition == it.totalExercises -> "Все задания выполнены!\nОтличная работа!"
                                completed -> "Отлично! Жди следующее задание"
                                else -> null
                            }
                        )
                    }
                    if (completed) timerJob?.cancel()
                    if (!multiStep && !answer.isCorrect) {
                        delay(850); answerSubmissionGuard.release()
                        setExercise { it.copy(isAnswerPending = false, pendingOptionId = null) }
                    }
                }
                is ExerciseActionResult.Failure -> setExercise {
                    if (!multiStep) answerSubmissionGuard.release()
                    it.copy(isAnswerPending = false, pendingOptionId = null, errorMessage = result.message)
                }
            }
        }
    }

    fun repeatInstruction() { setExercise { it.copy(playInstructionRequest = it.playInstructionRequest + 1) } }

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
        if (state.exerciseStatus != ExerciseUiStatus.RUNNING || state.connectionState != SocketConnectionState.CONNECTED || !board.childDrawingEnabled) return null
        val stroke = WhiteboardStrokeUi(id, "CHILD", board.selectedTool, board.selectedTool.takeIf { it == WhiteboardTool.PEN }?.let { board.selectedColor }, board.selectedBrushSize, emptyList())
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
    fun whiteboardUndo() = run {
        val session = _uiState.value.session ?: return@run; val state = _uiState.value.exercise
        webSocketClient.sendWhiteboardEvent(session.sessionId, WhiteboardClientEvent("WHITEBOARD_UNDO", state.sessionExerciseId))
    }

    private fun loadCurrentExercise() {
        val session = _uiState.value.session ?: return
        viewModelScope.launch {
            when (val result = repository.getExerciseState(session)) {
                is ExerciseActionResult.Success -> applyStateSnapshot(result.value)
                is ExerciseActionResult.Failure -> setExercise { it.copy(errorMessage = result.message) }
            }
        }
    }

    private fun observeSocket(session: SessionDetails) {
        socketJob?.cancel()
        socketJob = viewModelScope.launch {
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
                answerSubmissionGuard.release()
                applyExerciseEvent(event, reset = true)
            }
            "EXERCISE_SHOWN" -> applyExerciseEvent(event)
            "EXERCISE_STARTED" -> applyExerciseEvent(event, requestAudio = true)
            "ANSWER_RECEIVED", "EXERCISE_COMPLETED" -> applyExerciseEvent(event)
            "WHITEBOARD_STROKE_STARTED", "WHITEBOARD_STROKE_POINTS", "WHITEBOARD_STROKE_COMPLETED", "WHITEBOARD_CLEARED", "WHITEBOARD_UNDONE", "WHITEBOARD_CHILD_PERMISSION_CHANGED" -> applyWhiteboardEvent(event)
            "COMFORT" -> _uiState.value = _uiState.value.copy(comfort = kz.oyla.app.data.local.LessonComfort(event.calm ?: false, event.voiceVolume ?: 100))
            "PROMPT" -> setExercise { ex ->
                if (event.sessionExerciseId != null && event.sessionExerciseId != ex.sessionExerciseId) return@setExercise ex
                when (event.kind) {
                    kz.oyla.app.data.remote.dto.PromptKind.GLOW -> ex.copy(glowOptionId = event.optionIds.firstOrNull(), glowRequest = ex.glowRequest + 1)
                    kz.oyla.app.data.remote.dto.PromptKind.REPEAT -> ex.copy(playInstructionRequest = ex.playInstructionRequest + 1)
                    kz.oyla.app.data.remote.dto.PromptKind.REDUCE -> ex.copy(reducedOptionIds = (ex.reducedOptionIds + event.optionIds).distinct())
                    null -> ex
                }
            }
            "EXERCISE_PLAN_COMPLETED" -> setExercise { it.copy(
                planCompleted = true, feedbackMessage = "Все задания выполнены!\nОтличная работа!", isAnswerPending = false, pendingOptionId = null
            ) }
            "SESSION_CANCELLED", "SESSION_COMPLETED" -> {
                socketJob?.cancel(); timerJob?.cancel()
                _uiState.value = _uiState.value.copy(errorMessage = "Занятие завершено", sessionEndedId = event.sessionId)
                viewModelScope.launch { repository.clearActiveSession() }
            }
        }
    }

    private fun applyStateSnapshot(state: kz.oyla.app.data.remote.dto.ExerciseStateResponse) {
        val old = _uiState.value.exercise
        setExercise { state.toUiState(old.sessionId, old.childName, old.connectionState) }
        state.startedAt?.takeIf { state.exerciseStatus == "RUNNING" }?.let(::startElapsedTicker)
        if (state.exerciseStatus == "COMPLETED") timerJob?.cancel()
    }

    private fun applyExerciseEvent(event: SessionWebSocketEvent, requestAudio: Boolean = false, reset: Boolean = false) {
        val old = _uiState.value.exercise
        val base = if (reset) old.resetForExerciseChange(
            newSessionExerciseId = event.sessionExerciseId,
            newExercise = event.exercise?.toUi() ?: old.exerciseKeptOnChange(event.sessionExerciseId, event.exerciseStatus),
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
                event.secondaryValue, event.progressDone ?: 0, event.progressTotal ?: 0)
        } else base.latestAnswer
        val completedFeedback = if (event.type == "EXERCISE_COMPLETED") {
            if ((event.currentPosition ?: base.currentPosition) == (event.totalExercises ?: base.totalExercises)) {
                "Все задания выполнены!\nОтличная работа!"
            } else "Отлично! Жди следующее задание"
        } else base.feedbackMessage
        setExercise {
            base.copy(
                sessionExerciseId = event.sessionExerciseId ?: base.sessionExerciseId,
                exercise = event.exercise?.toUi() ?: base.exercise,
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
                solvedOptionIds = event.solvedOptionIds?.let { ids -> (base.solvedOptionIds + ids).distinct() } ?: base.solvedOptionIds,
                answerLog = answer?.let(base.answerLog::withAnswer) ?: base.answerLog,
                feedbackMessage = completedFeedback,
                playInstructionRequest = base.playInstructionRequest + if (requestAudio) 1 else 0,
                reducedOptionIds = event.reducedOptionIds ?: base.reducedOptionIds,
                // The lit card goes dark once the child has answered right.
                glowOptionId = if (answer?.isCorrect == true) null else base.glowOptionId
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
    private fun applyWhiteboardEvent(event: SessionWebSocketEvent) = setExercise { state ->
        val board = state.whiteboard ?: state.exercise?.whiteboardConfig?.let(::defaultWhiteboard) ?: return@setExercise state
        when (event.type) {
            "WHITEBOARD_STROKE_STARTED" -> { val id = event.strokeId ?: return@setExercise state
                if (id in board.inProgress) state else state.copy(whiteboard = board.copy(inProgress = board.inProgress + (id to WhiteboardStrokeUi(id, event.actorRole.orEmpty(), checkNotNull(event.tool), event.color, checkNotNull(event.brushSize), emptyList())))) }
            "WHITEBOARD_STROKE_POINTS" -> { val id = event.strokeId ?: return@setExercise state
                if (id in localStrokeIds) state else board.inProgress[id]?.let { stroke -> state.copy(whiteboard = board.copy(inProgress = board.inProgress + (id to stroke.copy(points = stroke.points + event.points)))) } ?: state }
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
    override fun onCleared() { socketJob?.cancel(); timerJob?.cancel(); super.onCleared() }
}

/** The child gets no exercise with EXERCISE_CHANGED; a said word (SAY_WORD) stays on screen for its celebration. */
internal fun ExerciseUiState.exerciseKeptOnChange(changedId: String?, status: String?): ExerciseUiModel? =
    exercise?.takeIf { it.activityType == "SAY_WORD" && status == "COMPLETED" && changedId == sessionExerciseId }

/** Activity types whose child moves are judged locally and streamed to the server. */
internal val MULTI_STEP_TYPES = setOf(
    "MEMORY", "SORT", "WORD_BUILD", "MAZE", "POP", "SHADOW",
    "TYPE_WORD", "PHONETICS", "LABEL_SCENE", "BASKET", "CATEGORY_HOUSE", "MISSING", "PARKING", "ARROWS",
    "HEIGHTS", "SEQUENCE", "DIRECTIONS", "GRID_MATH",
    "SPLIT_WORD", "FIND_WORDS", "SORT_LETTERS", "TOWERS"
)

class ChildSessionViewModelFactory(
    private val repository: SessionRepository, private val webSocketClient: OylaWebSocketClient, private val mediaToken: String? = null
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T = ChildSessionViewModel(repository, webSocketClient, mediaToken) as T
}
