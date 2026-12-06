package kz.oyla.server.repository

import java.time.Instant
import java.util.UUID
import kz.oyla.server.model.ContentOwnership
import kz.oyla.server.model.SkillAssessmentRecord
import kz.oyla.server.model.SkillGoalRecord
import kz.oyla.server.model.SkillGoalStatus
import kz.oyla.server.model.SkillPracticeRecord
import kz.oyla.server.model.SkillRecord
import kz.oyla.server.model.SystemSkillCatalog

/** Test double. System exercises fall back to the catalogue's default skills, as the migration seeds them. */
class InMemorySkillRepository(private val content: ContentRepository) : SkillRepository {
    private val links = hashMapOf<UUID, List<UUID>>()
    private val assessments = linkedMapOf<UUID, SkillAssessmentRecord>()
    private val goals = linkedMapOf<UUID, SkillGoalRecord>()

    override suspend fun listDomains() = SystemSkillCatalog.domains
    override suspend fun listSkills(): List<SkillRecord> = SystemSkillCatalog.skills

    override suspend fun exerciseSkills(exerciseIds: Collection<UUID>): Map<UUID, List<UUID>> = buildMap {
        exerciseIds.forEach { id ->
            val explicit = synchronized(this@InMemorySkillRepository) { links[id] }
            val skills = explicit ?: content.findExercise(id)?.takeIf { it.ownership == ContentOwnership.SYSTEM }
                ?.let { exercise -> SystemSkillCatalog.skillsByActivityType[exercise.activityType].orEmpty().map { it.id } }.orEmpty()
            if (skills.isNotEmpty()) put(id, skills)
        }
    }

    override suspend fun replaceExerciseSkills(exerciseId: UUID, skillIds: List<UUID>) = synchronized(this) { links[exerciseId] = skillIds.distinct() }

    override suspend fun listAssessments(centerId: UUID, childId: UUID) = synchronized(this) {
        assessments.values.filter { it.centerId == centerId && it.childId == childId }
            .sortedWith(compareByDescending<SkillAssessmentRecord> { it.assessedOn }.thenByDescending { it.createdAt })
    }
    override suspend fun insertAssessment(record: SkillAssessmentRecord) = synchronized(this) { assessments[record.id] = record }
    override suspend fun deleteAssessment(centerId: UUID, childId: UUID, id: UUID) = synchronized(this) {
        assessments[id]?.takeIf { it.centerId == centerId && it.childId == childId }?.let { assessments.remove(id); true } ?: false
    }

    override suspend fun listGoals(centerId: UUID, childId: UUID) = synchronized(this) { goals.values.filter { it.centerId == centerId && it.childId == childId } }
    override suspend fun replaceActiveGoals(centerId: UUID, childId: UUID, skillIds: List<UUID>, now: Instant) = synchronized(this) {
        val active = goals.values.filter { it.centerId == centerId && it.childId == childId && it.status == SkillGoalStatus.ACTIVE }
        active.filter { it.skillId !in skillIds }.forEach { goals[it.id] = it.copy(status = SkillGoalStatus.REMOVED, closedAt = now) }
        val existing = active.map { it.skillId }.toSet()
        skillIds.distinct().filter { it !in existing }.forEach { skillId ->
            val goal = SkillGoalRecord(UUID.randomUUID(), centerId, childId, skillId, SkillGoalStatus.ACTIVE, now, null); goals[goal.id] = goal
        }
    }
    override suspend fun achieveGoals(centerId: UUID, childId: UUID, skillIds: Collection<UUID>, now: Instant) = synchronized(this) {
        goals.values.filter { it.centerId == centerId && it.childId == childId && it.status == SkillGoalStatus.ACTIVE && it.skillId in skillIds }
            .forEach { goals[it.id] = it.copy(status = SkillGoalStatus.ACHIEVED, closedAt = now) }
    }

    override suspend fun practice(centerId: UUID, childId: UUID, since: Instant): Map<UUID, SkillPracticeRecord> = emptyMap()
}
