package kz.oyla.server.model.dto

import kotlinx.serialization.Serializable
import kz.oyla.server.model.SkillCategory
import kz.oyla.server.model.SkillGoalStatus
import kz.oyla.server.model.SkillLevel

@Serializable data class SkillDto(val id: String, val code: String, val title: String, val category: SkillCategory)
@Serializable data class SkillCategoryDto(val code: SkillCategory, val letter: String, val name: String, val skills: List<SkillDto>)

@Serializable data class ExerciseSkillsDto(val exerciseId: String, val skillIds: List<String>)
@Serializable data class ReplaceExerciseSkillsRequest(val skillIds: List<String>)

@Serializable data class SkillPracticeDto(val attempts: Int, val correct: Int, val lastPracticedAt: String? = null)

@Serializable data class ChildSkillDto(
    val id: String,
    val code: String,
    val title: String,
    /** Level from the newest assessment that scored this skill; null while never assessed. */
    val level: SkillLevel? = null,
    /** Level before the newest assessment, to show progress. */
    val previousLevel: SkillLevel? = null,
    val assessedOn: String? = null,
    val isGoal: Boolean = false,
    val practice: SkillPracticeDto? = null
)

@Serializable data class ChildSkillCategoryDto(
    val code: SkillCategory,
    val letter: String,
    val name: String,
    val total: Int,
    val acquired: Int,
    val prompted: Int,
    /** Acquired skills gained since the state before the newest assessment. */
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
    val createdAt: String
)

@Serializable data class SkillScoreDto(val skillId: String, val code: String, val level: SkillLevel)
@Serializable data class SkillAssessmentDto(val summary: SkillAssessmentSummaryDto, val scores: List<SkillScoreDto>)

@Serializable data class SkillScoreInput(val skillId: String, val level: SkillLevel)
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
    val category: SkillCategory,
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
    val practiceSince: String
)

/** One active goal in a goal-based lesson plan; [exerciseIds] lists every exercise that trains it. */
@Serializable data class GoalPlanGoalDto(val skillId: String, val code: String, val title: String, val category: SkillCategory, val level: SkillLevel? = null, val exerciseIds: List<String>)
/** Ready-to-run lesson items for the specialist tablet, in the same shape a lesson built by hand uses. */
@Serializable data class GoalPlanDto(val childId: String, val goals: List<GoalPlanGoalDto>, val items: List<LessonPlanItemInput>, val name: String)
