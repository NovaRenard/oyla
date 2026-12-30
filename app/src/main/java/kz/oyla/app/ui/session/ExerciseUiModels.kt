package kz.oyla.app.ui.session

import kz.oyla.app.data.remote.SocketConnectionState
import kz.oyla.app.data.remote.dto.AnswerExerciseResponse
import kz.oyla.app.data.remote.dto.ExerciseDto
import kz.oyla.app.data.remote.dto.ExerciseStateResponse
import kz.oyla.app.data.remote.dto.GameExerciseConfigDto
import kz.oyla.app.data.remote.dto.WhiteboardBrushSize
import kz.oyla.app.data.remote.dto.WhiteboardColor
import kz.oyla.app.data.remote.dto.WhiteboardExerciseConfigDto
import kz.oyla.app.data.remote.dto.WhiteboardPointDto
import kz.oyla.app.data.remote.dto.WhiteboardStateSnapshotDto
import kz.oyla.app.data.remote.dto.WhiteboardStrokeDto
import kz.oyla.app.data.remote.dto.WhiteboardTool
import kz.oyla.app.BuildConfig

sealed interface ExerciseImage {
    data class LocalAsset(val key: String) : ExerciseImage
    data class RemoteAsset(val url: String) : ExerciseImage
}

enum class ExerciseUiStatus { PENDING, SHOWN, RUNNING, COMPLETED }

data class ExerciseOptionUiModel(
    val id: String,
    val label: String,
    val imageAssetKey: String,
    val position: Int,
    val imageUrl: String? = null,
    val groupKey: String? = null,
    val sequenceIndex: Int? = null,
    val isTarget: Boolean? = null,
    val cellIndex: Int? = null
) {
    val image: ExerciseImage get() = imageUrl?.let(ExerciseImage::RemoteAsset) ?: ExerciseImage.LocalAsset(imageAssetKey)
    /** Letter tiles (WORD_BUILD) and text-only options have no picture. */
    val hasImage: Boolean get() = imageUrl != null || imageAssetKey.isNotBlank()
}

data class ExerciseUiModel(
    val id: String,
    val instructionText: String,
    val audioAssetKey: String?,
    val options: List<ExerciseOptionUiModel>,
    val correctOptionId: String? = null,
    val audioUrl: String? = null,
    val activityType: String = "SINGLE_CHOICE",
    val whiteboardConfig: WhiteboardExerciseConfigDto? = null,
    val gameConfig: GameExerciseConfigDto? = null,
    val title: String? = null
)

data class WhiteboardStrokeUi(
    val id: String, val actorRole: String, val tool: WhiteboardTool, val color: WhiteboardColor?,
    val brushSize: WhiteboardBrushSize, val points: List<WhiteboardPointDto>, val sequenceNumber: Int = Int.MAX_VALUE
)
data class WhiteboardUiState(
    val childDrawingEnabled: Boolean = true,
    val boardRevision: Int = 0,
    val clearRevision: Int = 0,
    val strokes: List<WhiteboardStrokeUi> = emptyList(),
    val inProgress: Map<String, WhiteboardStrokeUi> = emptyMap(),
    val selectedTool: WhiteboardTool = WhiteboardTool.PEN,
    val selectedColor: WhiteboardColor = WhiteboardColor.BLACK,
    val selectedBrushSize: WhiteboardBrushSize = WhiteboardBrushSize.MEDIUM
)

data class AnswerUiModel(
    val selectedOptionId: String,
    val selectedOptionLabel: String,
    val isCorrect: Boolean,
    val attemptNumber: Int,
    val responseTimeMs: Long,
    val secondaryValue: String? = null,
    val progressDone: Int = 0,
    val progressTotal: Int = 0,
    val attemptId: String? = null,
    val helpLevel: kz.oyla.app.data.remote.dto.HelpLevel = kz.oyla.app.data.remote.dto.HelpLevel.SELF
)

/** Games where the tablet can light up the answer or take a wrong card away (the server's choice-like types). */
internal val PROMPTABLE_CHOICE_TYPES = setOf(
    "SINGLE_CHOICE", "ODD_ONE", "REMEMBER", "COUNT", "MATH", "PAIRS", "PARTS", "CLOCK",
    "FIRST_SOUND", "INSERT_LETTER", "SPLIT_CHOICE"
)

/** The child sends no answers here; the specialist decides when the task is done. */
internal val SPECIALIST_COMPLETED_TYPES = setOf("WHITEBOARD", "SAY_WORD")

/** True when a socket event only tells that the exercise on the screen is finished, not that another one is open. */
internal fun isSameCompletedExercise(currentId: String?, eventId: String?, eventStatus: String?): Boolean =
    currentId != null && currentId == eventId && eventStatus == "COMPLETED"

data class ExerciseUiState(
    val sessionId: String = "",
    val childName: String = "",
    val connectionState: SocketConnectionState = SocketConnectionState.DISCONNECTED,
    val exercise: ExerciseUiModel? = null,
    val sessionExerciseId: String? = null,
    val exerciseStatus: ExerciseUiStatus = ExerciseUiStatus.PENDING,
    val latestAnswer: AnswerUiModel? = null,
    val attemptCount: Int = 0,
    val startedAt: String? = null,
    val currentPosition: Int = 1,
    val totalExercises: Int = 0,
    val hasNext: Boolean = false,
    val planCompleted: Boolean = false,
    val elapsedMillis: Long = 0,
    val isCommandLoading: Boolean = false,
    val isAnswerPending: Boolean = false,
    val pendingOptionId: String? = null,
    val feedbackMessage: String? = null,
    val playInstructionRequest: Int = 0,
    val errorMessage: String? = null,
    val whiteboard: WhiteboardUiState? = null,
    val progressDone: Int = 0,
    val progressTotal: Int = 0,
    /** MEMORY: matched cards, SORT: placed items, WORD_BUILD: used letter tiles. */
    val solvedOptionIds: List<String> = emptyList(),
    /** Every answer of the current exercise, newest last (specialist live log). */
    val answerLog: List<AnswerUiModel> = emptyList(),
    /** How the specialist helps with the next answer (pult). */
    val helpLevel: kz.oyla.app.data.remote.dto.HelpLevel = kz.oyla.app.data.remote.dto.HelpLevel.SELF,
    /** Wrong cards the specialist took away («Убрать лишнее»). */
    val reducedOptionIds: List<String> = emptyList(),
    /** The card lit up by «Подсветить» on the child tablet. */
    val glowOptionId: String? = null,
    /** Grows with every glow so the same card can light up again. */
    val glowRequest: Int = 0
)

internal fun String.toExerciseUiStatus(): ExerciseUiStatus = runCatching { ExerciseUiStatus.valueOf(this) }
    .getOrDefault(ExerciseUiStatus.PENDING)

internal fun ExerciseDto.toUi(correctOptionId: String? = null) = ExerciseUiModel(
    id = id, instructionText = instructionText, audioAssetKey = audioAssetKey,
    options = options.sortedBy { it.position }.map { ExerciseOptionUiModel(it.id, it.label, it.imageAssetKey, it.position, it.imageUrl.toAbsoluteMediaUrl(), it.groupKey, it.sequenceIndex, it.isTarget, it.cellIndex) },
    correctOptionId = correctOptionId, audioUrl = audioUrl.toAbsoluteMediaUrl(), activityType = activityType,
    whiteboardConfig = whiteboardConfig?.copy(backgroundUrl = whiteboardConfig.backgroundUrl.toAbsoluteMediaUrl()),
    gameConfig = gameConfig?.copy(imageUrl = gameConfig.imageUrl.toAbsoluteMediaUrl()),
    title = title
)

internal fun AnswerExerciseResponse.toUi() = AnswerUiModel(
    selectedOptionId, selectedOptionLabel, isCorrect, attemptNumber, responseTimeMs, secondaryValue, progressDone, progressTotal, attemptId, helpLevel
)

/** Appends an answer once, even when both the HTTP response and the WebSocket echo deliver it. */
internal fun List<AnswerUiModel>.withAnswer(answer: AnswerUiModel): List<AnswerUiModel> =
    if (any { it.attemptNumber == answer.attemptNumber }) this else (this + answer).sortedBy { it.attemptNumber }

internal fun ExerciseStateResponse.toUiState(sessionId: String, childName: String, connection: SocketConnectionState) = ExerciseUiState(
    sessionId = sessionId, childName = childName, connectionState = connection,
    exercise = exercise?.toUi(correctOptionId), sessionExerciseId = sessionExerciseId,
    exerciseStatus = exerciseStatus.toExerciseUiStatus(), latestAnswer = latestAnswer?.toUi(),
    attemptCount = attemptCount, startedAt = startedAt, currentPosition = currentPosition,
    totalExercises = totalExercises, hasNext = hasNext, planCompleted = planCompleted, whiteboard = whiteboardState?.toUi(exercise?.whiteboardConfig),
    progressDone = progressDone, progressTotal = progressTotal, solvedOptionIds = solvedOptionIds,
    answerLog = listOfNotNull(latestAnswer?.toUi()),
    helpLevel = helpLevel, reducedOptionIds = reducedOptionIds
)

/** A new plan position must never retain result, timer or audio state from its predecessor. */
internal fun ExerciseUiState.resetForExerciseChange(
    newSessionExerciseId: String?,
    newExercise: ExerciseUiModel?,
    newStatus: ExerciseUiStatus,
    newPosition: Int,
    newTotal: Int,
    newHasNext: Boolean,
    newPlanCompleted: Boolean,
    newWhiteboard: WhiteboardUiState? = null
) = ExerciseUiState(
    sessionId = sessionId,
    childName = childName,
    connectionState = connectionState,
    exercise = newExercise,
    sessionExerciseId = newSessionExerciseId,
    exerciseStatus = newStatus,
    currentPosition = newPosition,
    totalExercises = newTotal,
    hasNext = newHasNext,
    planCompleted = newPlanCompleted,
    whiteboard = newWhiteboard
)

internal fun ExerciseUiState.canMoveToNext() =
    exerciseStatus == ExerciseUiStatus.COMPLETED && currentPosition < totalExercises && !isCommandLoading

internal fun ExerciseUiState.canOpenSummary() =
    exerciseStatus == ExerciseUiStatus.COMPLETED && currentPosition == totalExercises && !isCommandLoading

private fun String?.toAbsoluteMediaUrl(): String? = this?.let { url ->
    if (url.startsWith("http://") || url.startsWith("https://")) url else "${BuildConfig.API_BASE_URL.trimEnd('/')}$url"
}

/** [config] seeds the selected colour/brush with the exercise defaults instead of black/medium. */
internal fun WhiteboardStateSnapshotDto.toUi(config: WhiteboardExerciseConfigDto? = null, keep: WhiteboardUiState? = null) = WhiteboardUiState(
    selectedTool = keep?.selectedTool ?: WhiteboardTool.PEN,
    selectedColor = keep?.selectedColor ?: config?.defaultColor ?: WhiteboardColor.BLACK,
    selectedBrushSize = keep?.selectedBrushSize ?: config?.defaultBrushSize ?: WhiteboardBrushSize.MEDIUM,
    childDrawingEnabled = childDrawingEnabled, boardRevision = boardRevision, clearRevision = clearRevision,
    strokes = strokes.sortedBy { it.sequenceNumber }.map { it.toUi() }
)
internal fun WhiteboardStrokeDto.toUi() = WhiteboardStrokeUi(id, actorRole, tool, color, brushSize, points, sequenceNumber)
