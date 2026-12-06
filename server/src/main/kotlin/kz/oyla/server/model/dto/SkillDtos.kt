package kz.oyla.server.model.dto

import kotlinx.serialization.Serializable
import kz.oyla.server.model.SkillAssessmentSource
import kz.oyla.server.model.SkillGoalStatus
import kz.oyla.server.model.SkillLevel
import kz.oyla.server.model.SkillTablet

/** A skill of the centre's ABLLS map; [code] is its number in the CRM, [category] the domain code. */
@Serializable data class SkillDto(
    val id: String,
    val code: String,
    val title: String,
    val category: String,
    val subdomain: String,
    val maxScore: Int,
    val tablet: SkillTablet
)
/** A domain of the map («1. Самообслуживание» …): [letter] is its number. */
@Serializable data class SkillCategoryDto(val code: String, val letter: String, val name: String, val skills: List<SkillDto>)

@Serializable data class ExerciseSkillsDto(val exerciseId: String, val skillIds: List<String>)
@Serializable data class ReplaceExerciseSkillsRequest(val skillIds: List<String>)

@Serializable data class SkillPracticeDto(val attempts: Int, val correct: Int, val lastPracticedAt: String? = null)

@Serializable data class ChildSkillDto(
    val id: String,
    val code: String,
    val title: String,
    val subdomain: String,
    val maxScore: Int,
    val tablet: SkillTablet,
    /** Score 0..[maxScore] from the newest assessment that scored this skill; null while never assessed. */
    val score: Int? = null,
    /** Score before the newest assessment, to show progress. */
    val previousScore: Int? = null,
    /** [score] read as not yet / in progress / mastered. */
    val level: SkillLevel? = null,
    val previousLevel: SkillLevel? = null,
    val assessedOn: String? = null,
    /** Where the current score came from. */
    val source: SkillAssessmentSource? = null,
    val isGoal: Boolean = false,
    val practice: SkillPracticeDto? = null
)

@Serializable data class ChildSkillCategoryDto(
    val code: String,
    val letter: String,
    val name: String,
    val total: Int,
    /** Skills with any score. */
    val scored: Int,
    /** Skills at their maximum score. */
    val acquired: Int,
    /** Skills scored above 0 but below the maximum. */
    val prompted: Int,
    /** Mastered skills gained since the state before the newest assessment. */
    val acquiredDelta: Int,
    val skills: List<ChildSkillDto>
)

@Serializable data class SkillAssessmentSummaryDto(
    val id: String,
    val assessedOn: String,
    val specialistId: String? = null,
    val specialistName: String? = null,
    val note: String? = null,
    val scoredCount: Int,
    val createdAt: String,
    val source: SkillAssessmentSource = SkillAssessmentSource.OYLA
)

@Serializable data class SkillScoreDto(val skillId: String, val code: String, val score: Int, val level: SkillLevel)
@Serializable data class SkillAssessmentDto(val summary: SkillAssessmentSummaryDto, val scores: List<SkillScoreDto>)

/** A score 0..maxScore; [level] is accepted from older clients when [score] is absent (0, 2, max). */
@Serializable data class SkillScoreInput(val skillId: String, val score: Int? = null, val level: SkillLevel? = null)
@Serializable data class CreateSkillAssessmentRequest(
    /** yyyy-MM-dd; today when omitted. */
    val assessedOn: String? = null,
    val specialistId: String? = null,
    val note: String? = null,
    val scores: List<SkillScoreInput>
)

@Serializable data class SkillGoalDto(
    val id: String,
    val skillId: String,
    val code: String,
    val title: String,
    val category: String,
    val status: SkillGoalStatus,
    val createdAt: String,
    val closedAt: String? = null
)
@Serializable data class ReplaceSkillGoalsRequest(val skillIds: List<String>)

@Serializable data class ChildSkillProfileDto(
    val childId: String,
    val categories: List<ChildSkillCategoryDto>,
    val lastAssessment: SkillAssessmentSummaryDto? = null,
    val previousAssessment: SkillAssessmentSummaryDto? = null,
    val goals: List<SkillGoalDto>,
    /** Practice counts cover lessons since this moment. */
    val practiceSince: String,
    /** The child came from the CRM and the CRM connection is active: its ABLLS scores can be pulled. */
    val crmLinked: Boolean = false
)

@Serializable enum class CrmSkillSyncStatus { UPDATED, UNCHANGED, EMPTY }
/** Result of pulling a child's ABLLS scores from the CRM: [imported] scores, [skipped] ones for skills Oyla does not know. */
@Serializable data class CrmSkillSyncDto(
    val status: CrmSkillSyncStatus,
    val imported: Int,
    val skipped: Int,
    val assessment: SkillAssessmentSummaryDto? = null
)

/** One active goal in a goal-based lesson plan; [exerciseIds] lists every exercise that trains it. */
@Serializable data class GoalPlanGoalDto(
    val skillId: String,
    val code: String,
    val title: String,
    val category: String,
    val level: SkillLevel? = null,
    val score: Int? = null,
    val maxScore: Int = kz.oyla.server.model.MaxSkillScore,
    val exerciseIds: List<String>
)
/** Ready-to-run lesson items for the specialist tablet, in the same shape a lesson built by hand uses. */
@Serializable data class GoalPlanDto(val childId: String, val goals: List<GoalPlanGoalDto>, val items: List<LessonPlanItemInput>, val name: String)
