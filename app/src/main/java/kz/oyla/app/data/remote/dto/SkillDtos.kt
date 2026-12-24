package kz.oyla.app.data.remote.dto

import kotlinx.serialization.Serializable

/** One skill of the centre's ABLLS map as the child has it now; [score] 0..[maxScore], null while never assessed. */
@Serializable data class ChildSkill(
    val id: String,
    val code: String,
    val title: String,
    val subdomain: String = "",
    val maxScore: Int = 4,
    /** FULL, PARTIAL or NONE: whether the tablet can train and measure it. */
    val tablet: String = "NONE",
    val score: Int? = null,
    val previousScore: Int? = null,
    val assessedOn: String? = null,
    val isGoal: Boolean = false
)

/** A domain of the map («1» … «14») with the child's skills in it. */
@Serializable data class ChildSkillCategory(
    val code: String,
    val letter: String = "",
    val name: String,
    val total: Int,
    val scored: Int = 0,
    val acquired: Int = 0,
    val prompted: Int = 0,
    val acquiredDelta: Int = 0,
    val skills: List<ChildSkill> = emptyList()
)

@Serializable data class SkillAssessmentSummary(
    val id: String,
    val assessedOn: String,
    val specialistName: String? = null,
    val note: String? = null,
    val scoredCount: Int = 0,
    val source: String = "OYLA"
)

@Serializable data class ChildSkillProfile(
    val childId: String,
    val categories: List<ChildSkillCategory> = emptyList(),
    val lastAssessment: SkillAssessmentSummary? = null,
    val crmLinked: Boolean = false
)

/** Marks and goals the specialist changed in the child's profile; goals as differences, so those set on the web stay. */
@Serializable data class SaveChildSkillsRequest(
    val specialistId: String,
    val marks: List<LessonMarkInput> = emptyList(),
    val addGoals: List<String> = emptyList(),
    val removeGoals: List<String> = emptyList()
)

/** The profile after saving; [crm] is SENT, NOT_LINKED, NOT_REQUESTED or FAILED. */
@Serializable data class ChildSkillsSaved(val profile: ChildSkillProfile, val crm: String, val crmMessage: String? = null)

/** One game of a past lesson; [result] is SOLVED, PLAYED (the whiteboard), SKIPPED or NOT_REACHED. */
@Serializable data class ChildLessonGame(val title: String, val activityType: String, val result: String, val helpLevel: HelpLevel = HelpLevel.SELF) {
    val done get() = result == "SOLVED" || result == "PLAYED"
}

@Serializable data class ChildLesson(
    val id: String,
    val name: String? = null,
    val specialistName: String? = null,
    val startedAt: String,
    val durationMs: Long = 0,
    val games: List<ChildLessonGame> = emptyList(),
    val grown: List<GrownSkill> = emptyList(),
    /** The lesson in the builder's shape, to run it again. */
    val items: List<LessonPlanItemInput> = emptyList()
)

/** Mini flower for the children list: per domain the share of points the child has. */
@Serializable data class ChildFlower(
    val childId: String,
    val domainCodes: List<String> = emptyList(),
    val values: List<Float> = emptyList(),
    val total: Float = 0f,
    val scored: Int = 0,
    val goals: Int = 0,
    val assessedOn: String? = null
)

@Serializable enum class HelpLevel { SELF, PROMPT, HAND }
@Serializable enum class PromptKind { GLOW, REPEAT, REDUCE }

@Serializable data class SetHelpRequest(val sessionExerciseId: String, val helpLevel: HelpLevel, val attemptId: String? = null)
@Serializable data class HelpStateResponse(val sessionExerciseId: String, val helpLevel: HelpLevel, val attemptId: String? = null)
@Serializable data class PromptRequest(val sessionExerciseId: String, val kind: PromptKind)
@Serializable data class PromptEventDto(
    val sessionExerciseId: String,
    val kind: PromptKind,
    val optionIds: List<String> = emptyList(),
    val helpLevel: HelpLevel = HelpLevel.PROMPT
)

@Serializable data class LessonOutcome(val position: Int, val title: String, val solved: Boolean, val helpLevel: HelpLevel = HelpLevel.SELF, val errors: Int = 0)

@Serializable data class LessonSkillRow(
    val skillId: String,
    val code: String,
    val title: String,
    val category: String,
    val subdomain: String = "",
    val maxScore: Int = 4,
    val previousScore: Int? = null,
    val proposedScore: Int,
    val include: Boolean = true,
    val isGoal: Boolean = false,
    val outcomes: List<LessonOutcome> = emptyList(),
    val savedScore: Int? = null
)

@Serializable data class LessonExerciseRow(
    val position: Int,
    val title: String,
    val activityType: String,
    /** SOLVED, SKIPPED or NOT_REACHED. */
    val result: String,
    val attempts: Int = 0,
    val errors: Int = 0,
    val helpLevel: HelpLevel = HelpLevel.SELF,
    val durationMs: Long? = null
)

@Serializable data class LessonMarksSummary(
    val sessionId: String,
    val childId: String,
    val childName: String,
    val specialistName: String? = null,
    val startedAt: String? = null,
    val durationMs: Long = 0,
    val exercisesDone: Int = 0,
    val exercisesTotal: Int = 0,
    val helpSelf: Int = 0,
    val helpPrompt: Int = 0,
    val helpHand: Int = 0,
    val skills: List<LessonSkillRow> = emptyList(),
    val exercises: List<LessonExerciseRow> = emptyList(),
    val crmLinked: Boolean = false,
    val savedAt: String? = null,
    val savedNote: String? = null
)

@Serializable data class LessonMarkInput(val skillId: String, val score: Int)
@Serializable data class SaveLessonMarksRequest(val marks: List<LessonMarkInput>, val comment: String? = null, val sendToCrm: Boolean = true)

@Serializable data class GrownSkill(val skillId: String, val code: String, val title: String, val category: String, val from: Int? = null, val to: Int, val maxScore: Int = 4)

@Serializable data class LessonMarksResult(
    val assessmentId: String,
    val saved: Int,
    val domainCodes: List<String> = emptyList(),
    val before: List<Float> = emptyList(),
    val after: List<Float> = emptyList(),
    val totalBefore: Float = 0f,
    val totalAfter: Float = 0f,
    val grown: List<GrownSkill> = emptyList(),
    /** SENT, NOT_LINKED, NOT_REQUESTED or FAILED. */
    val crm: String,
    val crmMessage: String? = null
)
