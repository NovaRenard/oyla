package kz.oyla.app.data.remote.dto

import kotlinx.serialization.Serializable
import kz.oyla.app.domain.model.DeviceRole

@Serializable data class DeviceCatalogChild(
    val id: String,
    val firstName: String,
    val lastName: String? = null,
    val birthDate: String? = null,
    val status: String,
    /** The child's place in the centre; null on older servers. */
    val friendNumber: Int? = null
)

@Serializable data class DeviceCatalogSpecialist(
    val id: String,
    val firstName: String,
    val lastName: String? = null,
    val specialization: String? = null,
    val status: String
)

@Serializable data class AvailableChildDevice(
    val id: String,
    val name: String,
    val role: DeviceRole,
    val status: String,
    val isOnline: Boolean
)

@Serializable data class DeviceLessonTemplate(
    val id: String,
    val name: String,
    val description: String? = null,
    val ownership: String,
    val exerciseCount: Int,
    val exercises: List<DeviceTemplateExercise> = emptyList(),
    /** Saved on a tablet by this specialist: only they change or remove it. Null for the centre's and Oyla's lessons. */
    val authorSpecialistId: String? = null,
    val updatedAt: String? = null
)
@Serializable data class DeviceTemplateExercise(val title: String, val activityType: String, val exerciseId: String? = null, val level: Int? = null)

/** One line of a lesson built on the tablet: an exercise repeated [count] times, generated games at [level]. */
@Serializable data class LessonPlanItemInput(val exerciseId: String, val count: Int = 1, val level: Int? = null)

/** An exercise from the centre library that the specialist may put into a lesson. */
@Serializable data class DeviceGame(
    val id: String,
    val title: String,
    val activityType: String,
    val ownership: String,
    val generated: Boolean = false,
    val level: Int? = null,
    /** Skills of the ABLLS map this game trains. */
    val skillIds: List<String> = emptyList()
)

/** An active goal of the child from the skill map; [exerciseIds] are all exercises that train it. */
@Serializable data class GoalPlanGoal(
    val skillId: String,
    val code: String,
    val title: String,
    val category: String = "",
    val level: String? = null,
    val exerciseIds: List<String> = emptyList()
)

/** «Собрать занятие под цели»: the server picks exercises for the child's goals in the builder's own item shape. */
@Serializable data class GoalPlan(
    val childId: String,
    val goals: List<GoalPlanGoal> = emptyList(),
    val items: List<LessonPlanItemInput> = emptyList(),
    val name: String = "Под цели"
)

@Serializable data class SaveDeviceTemplateRequest(val name: String, val items: List<LessonPlanItemInput>, val specialistId: String? = null)

@Serializable data class ChildLastLesson(
    val childId: String,
    val lessonName: String? = null,
    val lessonTemplateId: String? = null,
    val startedAt: String,
    val exerciseCount: Int,
    val completedCount: Int = 0,
    val status: String
)

@Serializable data class CreateDeviceLessonRequest(
    val specialistId: String,
    val childId: String,
    val childDeviceId: String,
    val lessonTemplateId: String = "00000000-0000-0000-0000-000000000201",
    /** Non-empty for a lesson built on the tablet; the server then ignores [lessonTemplateId]. */
    val items: List<LessonPlanItemInput> = emptyList(),
    val name: String? = null
)

@Serializable data class DeviceLessonResponse(
    val sessionId: String,
    val specialistId: String,
    val specialistName: String,
    val childId: String,
    val childName: String,
    val childDeviceId: String,
    val status: String,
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
    val status: String,
    val assignedAt: String
)
