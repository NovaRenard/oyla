package kz.oyla.server.model.dto

import kotlinx.serialization.Serializable
import kz.oyla.server.model.ExerciseStatus
import kz.oyla.server.model.SessionStatus
import kz.oyla.server.model.ActivityType

@Serializable data class CreateDeviceLessonRequest(
    val specialistId: String,
    val childId: String,
    val childDeviceId: String,
    /** Keeps previously released specialist tablets compatible while they update. */
    val lessonTemplateId: String = "00000000-0000-0000-0000-000000000201",
    /** Non-empty: a lesson the specialist built on the tablet; [lessonTemplateId] is then ignored. */
    val items: List<LessonPlanItemInput> = emptyList(),
    val name: String? = null
)

/** One line of a lesson built on the tablet: an exercise repeated [count] times, generated games at [level]. */
@Serializable data class LessonPlanItemInput(val exerciseId: String, val count: Int = 1, val level: Int? = null)

/** [specialistId] is who saves it on the tablet: the lesson becomes theirs («Мои»). */
@Serializable data class SaveDeviceTemplateRequest(val name: String, val items: List<LessonPlanItemInput>, val specialistId: String? = null)

/** An exercise the specialist tablet may put into a lesson it builds. */
@Serializable data class DeviceGameDto(
    val id: String,
    val title: String,
    val activityType: String,
    val ownership: kz.oyla.server.model.ContentOwnership,
    val generated: Boolean,
    val level: Int? = null,
    /** Skills of the centre's ABLLS map this exercise trains. */
    val skillIds: List<String> = emptyList()
)

@Serializable data class ChildLastLessonDto(
    val childId: String,
    val lessonName: String? = null,
    val lessonTemplateId: String? = null,
    val startedAt: String,
    val exerciseCount: Int,
    val completedCount: Int,
    val status: SessionStatus
)

@Serializable data class InsertPlanItemsRequest(val items: List<LessonPlanItemInput>, val jump: Boolean = false)
@Serializable data class RepeatExerciseRequest(val currentSessionExerciseId: String, val level: Int? = null)
@Serializable data class GotoExerciseRequest(val sessionExerciseId: String)

/** One row of the running lesson as the specialist sees it in the step strip. */
@Serializable data class PlanItemDto(
    val sessionExerciseId: String,
    val position: Int,
    val activityType: ActivityType,
    val title: String,
    val status: ExerciseStatus,
    val isCurrent: Boolean,
    val attemptCount: Int,
    val incorrectAttempts: Int,
    /** Completed by the specialist without the child finishing it. */
    val skipped: Boolean,
    val level: Int? = null,
    val sourceExerciseId: String
)

/** This response is device-only: its specialist session token is never exposed through web history APIs. */
@Serializable data class DeviceLessonResponse(
    val sessionId: String,
    val specialistId: String,
    val specialistName: String,
    val childId: String,
    val childName: String,
    val childDeviceId: String,
    val status: SessionStatus,
    val sessionToken: String,
    val startedAt: String,
    val templateName: String? = null,
    val exerciseCount: Int = 0
)

@Serializable data class ChildLessonAssignmentResponse(
    val sessionId: String,
    val childId: String,
    val childName: String,
    val sessionToken: String,
    val status: SessionStatus,
    val assignedAt: String
)

@Serializable data class LessonDto(
    val id: String,
    val childId: String,
    val childName: String,
    val specialistId: String,
    val specialistName: String,
    val status: SessionStatus,
    val startedAt: String,
    val completedAt: String? = null,
    val durationMs: Long? = null,
    val exerciseCount: Int = 0,
    val templateName: String? = null
)

@Serializable data class LessonExerciseDto(
    val position: Int,
    val exerciseId: String,
    val instructionText: String,
    val status: ExerciseStatus,
    val attemptCount: Int,
    val incorrectAttempts: Int,
    val timeToCorrectMs: Long? = null,
    val activityType: ActivityType = ActivityType.SINGLE_CHOICE,
    val durationMs: Long? = null,
    val strokeCount: Int? = null,
    val childStrokeCount: Int? = null,
    val specialistStrokeCount: Int? = null
)

@Serializable data class LessonDetailsDto(
    val lesson: LessonDto,
    val specialistDeviceId: String,
    val specialistDeviceName: String,
    val childDeviceId: String,
    val childDeviceName: String,
    val exercises: List<LessonExerciseDto>
)
