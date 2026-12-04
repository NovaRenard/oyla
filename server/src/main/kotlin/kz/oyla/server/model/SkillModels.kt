package kz.oyla.server.model

import java.time.Instant
import java.time.LocalDate
import java.util.UUID
import kotlinx.serialization.Serializable

/** The five ABLLS-based areas the centre tracks. [letter] prefixes every skill code (А1, Л7…). */
@Serializable
enum class SkillCategory(val letter: String, val title: String) {
    ACADEMIC_READINESS("А", "Академическая готовность"),
    PLAY_SKILLS("И", "Игровые навыки"),
    COGNITIVE("Л", "Логические и познавательные процессы"),
    SENSORY("С", "Сенсорное развитие"),
    FINE_MOTOR("М", "Мелкая моторика")
}

/** An assessment score: the child cannot do it yet, does it with a prompt, or does it on their own. */
@Serializable
enum class SkillLevel(val value: Int) {
    NOT_ACQUIRED(0), PROMPTED(1), ACQUIRED(2);
    companion object { fun of(value: Int) = entries.first { it.value == value } }
}

@Serializable
enum class SkillGoalStatus { ACTIVE, ACHIEVED, REMOVED }

data class SkillRecord(val id: UUID, val category: SkillCategory, val code: String, val title: String, val sortOrder: Int)

data class SkillAssessmentRecord(
    val id: UUID,
    val centerId: UUID,
    val childId: UUID,
    val assessedOn: LocalDate,
    val specialistId: UUID?,
    val createdByUserId: UUID,
    val note: String?,
    val createdAt: Instant,
    val scores: Map<UUID, SkillLevel>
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
