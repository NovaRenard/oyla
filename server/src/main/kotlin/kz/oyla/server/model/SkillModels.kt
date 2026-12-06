package kz.oyla.server.model

import java.time.Instant
import java.time.LocalDate
import java.util.UUID
import kotlinx.serialization.Serializable

/** A domain of the centre's ABLLS map (14 of them: «1. Самообслуживание» … «14. Логическое мышление…»). */
data class SkillDomainRecord(val code: String, val letter: String, val name: String, val sortOrder: Int)

/** Whether a skill can be practised and measured on the tablet: fully, partly, or not at all. */
@Serializable
enum class SkillTablet { FULL, PARTIAL, NONE }

/**
 * A skill of the centre's ABLLS map. [externalId] is the skill number in the CRM, which is also its [code];
 * scores run from 0 (cannot do it) to [maxScore] (fully masters it).
 */
data class SkillRecord(
    val id: UUID,
    val domain: String,
    val code: String,
    val title: String,
    val sortOrder: Int,
    val externalId: Int,
    val subdomain: String,
    val subdomainOrder: Int,
    val maxScore: Int = MaxSkillScore,
    val tablet: SkillTablet = SkillTablet.NONE
)

const val MaxSkillScore = 4

/**
 * A coarse reading of a 0–4 score for places that show three states: not yet (0), in progress
 * (1…max−1, usually with help), mastered (max).
 */
@Serializable
enum class SkillLevel {
    NOT_ACQUIRED, PROMPTED, ACQUIRED;
    companion object {
        fun of(score: Int, maxScore: Int = MaxSkillScore): SkillLevel = when {
            score <= 0 -> NOT_ACQUIRED
            score >= maxScore -> ACQUIRED
            else -> PROMPTED
        }
    }
}

@Serializable
enum class SkillGoalStatus { ACTIVE, ACHIEVED, REMOVED }

/** Who put an assessment into Oyla: a specialist here, or a copy of the child's scores from the CRM. */
@Serializable
enum class SkillAssessmentSource { OYLA, CRM }

data class SkillAssessmentRecord(
    val id: UUID,
    val centerId: UUID,
    val childId: UUID,
    val assessedOn: LocalDate,
    val specialistId: UUID?,
    /** Null for marks confirmed on the specialist tablet after a lesson ([sessionId] is set then). */
    val createdByUserId: UUID?,
    val note: String?,
    val createdAt: Instant,
    /** skillId → score 0..maxScore. */
    val scores: Map<UUID, Int>,
    val source: SkillAssessmentSource = SkillAssessmentSource.OYLA,
    /** For a CRM copy: which CRM assessments it was taken from, to skip re-importing the same state. */
    val externalRef: String? = null,
    /** The lesson whose marks these are, for marks set on the specialist tablet. */
    val sessionId: UUID? = null
)

data class SkillGoalRecord(
    val id: UUID,
    val centerId: UUID,
    val childId: UUID,
    val skillId: UUID,
    val status: SkillGoalStatus,
    val createdAt: Instant,
    val closedAt: Instant?
)

/** How a child did on exercises that train a skill, from lesson attempts. */
data class SkillPracticeRecord(val attempts: Int, val correct: Int, val lastPracticedAt: Instant?)

/** A child's current ABLLS state in the CRM (`GET /children/{id}/ablls`). */
data class CrmChildAblls(
    val completedAssessmentId: String?,
    val completedOn: LocalDate?,
    val draftAssessmentId: String?,
    val draftOn: LocalDate?,
    val draftUpdatedAt: Instant?,
    val scores: List<CrmSkillScore>
)

/** [skillId] is the CRM skill number; [fromOyla] marks a score Oyla wrote. */
data class CrmSkillScore(val skillId: Int, val score: Int, val fromOyla: Boolean, val scoredAt: Instant?)
