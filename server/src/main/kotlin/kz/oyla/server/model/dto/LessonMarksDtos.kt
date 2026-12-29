package kz.oyla.server.model.dto

import kotlinx.serialization.Serializable
import kz.oyla.server.model.ActivityType
import kz.oyla.server.model.HelpLevel

/** One exercise of the lesson as it went for a skill: done or not, and with how much help. */
@Serializable data class LessonOutcomeDto(
    val position: Int,
    val title: String,
    /** The child finished it with a right answer (not skipped). */
    val solved: Boolean,
    /** The most help any answer to it needed. */
    val helpLevel: HelpLevel,
    val errors: Int
)

/** A skill the lesson trained, with the mark proposed from how the child did. */
@Serializable data class LessonSkillRowDto(
    val skillId: String,
    val code: String,
    val title: String,
    /** Domain code («1» … «14»). */
    val category: String,
    val subdomain: String,
    val maxScore: Int,
    /** The child's score before this lesson; null while never assessed. */
    val previousScore: Int? = null,
    val proposedScore: Int,
    /** Ticked by default: a first mark or a rise. A lower or equal mark waits for the specialist. */
    val include: Boolean,
    val isGoal: Boolean = false,
    val outcomes: List<LessonOutcomeDto>,
    /** The mark already saved for this lesson, if any. */
    val savedScore: Int? = null
)

@Serializable data class LessonExerciseRowDto(
    val position: Int,
    val title: String,
    val activityType: ActivityType,
    /** SOLVED (a finished whiteboard or spoken word too), SKIPPED (moved on without a right answer) or NOT_REACHED. */
    val result: String,
    val attempts: Int,
    val errors: Int,
    val helpLevel: HelpLevel,
    val durationMs: Long? = null
)

@Serializable data class LessonMarksSummaryDto(
    val sessionId: String,
    val childId: String,
    val childName: String,
    val specialistName: String? = null,
    val startedAt: String? = null,
    val durationMs: Long = 0,
    val exercisesDone: Int,
    val exercisesTotal: Int,
    /** Exercises by the most help they needed. */
    val helpSelf: Int,
    val helpPrompt: Int,
    val helpHand: Int,
    val skills: List<LessonSkillRowDto>,
    val exercises: List<LessonExerciseRowDto>,
    /** The child came from the CRM: marks can go there too. */
    val crmLinked: Boolean,
    /** When marks of this lesson were saved already. */
    val savedAt: String? = null,
    val savedNote: String? = null
)

@Serializable data class LessonMarkInput(val skillId: String, val score: Int)
@Serializable data class SaveLessonMarksRequest(val marks: List<LessonMarkInput>, val comment: String? = null, val sendToCrm: Boolean = true)

@Serializable data class GrownSkillDto(val skillId: String, val code: String, val title: String, val category: String, val from: Int? = null, val to: Int, val maxScore: Int)

@Serializable enum class CrmPushStatus { SENT, NOT_LINKED, NOT_REQUESTED, FAILED }

/** Saved marks and the flower before and after them: per domain, the share of its skills' points the child has. */
@Serializable data class LessonMarksResultDto(
    val assessmentId: String,
    val saved: Int,
    val domainCodes: List<String>,
    val before: List<Float>,
    val after: List<Float>,
    /** Share of all points of the map, before and after. */
    val totalBefore: Float,
    val totalAfter: Float,
    val grown: List<GrownSkillDto>,
    val crm: CrmPushStatus,
    val crmMessage: String? = null
)

/** The child's flower: per domain (in [domainCodes] order) the share of points, and the goals count. */
@Serializable data class ChildFlowerDto(
    val childId: String,
    val domainCodes: List<String>,
    val values: List<Float>,
    val total: Float,
    val scored: Int,
    val goals: Int,
    val assessedOn: String? = null
)
