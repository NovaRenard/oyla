package kz.oyla.server.repository

import java.time.Instant
import java.util.UUID
import kz.oyla.server.model.SkillAssessmentRecord
import kz.oyla.server.model.SkillDomainRecord
import kz.oyla.server.model.SkillGoalRecord
import kz.oyla.server.model.SkillPracticeRecord
import kz.oyla.server.model.SkillRecord

interface SkillRepository {
    /** Active domains of the skill map, in display order. */
    suspend fun listDomains(): List<SkillDomainRecord>
    /** Active skills, by domain and then by their order in it. */
    suspend fun listSkills(): List<SkillRecord>

    /** Skills each exercise trains, for the given exercises only. */
    suspend fun exerciseSkills(exerciseIds: Collection<UUID>): Map<UUID, List<UUID>>
    suspend fun replaceExerciseSkills(exerciseId: UUID, skillIds: List<UUID>)

    /** Newest first: by assessment date, then by when it was entered. */
    suspend fun listAssessments(centerId: UUID, childId: UUID): List<SkillAssessmentRecord>
    suspend fun insertAssessment(record: SkillAssessmentRecord)
    suspend fun deleteAssessment(centerId: UUID, childId: UUID, id: UUID): Boolean

    suspend fun listGoals(centerId: UUID, childId: UUID): List<SkillGoalRecord>
    /** Makes [skillIds] the child's active goals: keeps matching ones, removes the rest, adds new ones. */
    suspend fun replaceActiveGoals(centerId: UUID, childId: UUID, skillIds: List<UUID>, now: Instant)
    suspend fun achieveGoals(centerId: UUID, childId: UUID, skillIds: Collection<UUID>, now: Instant)

    suspend fun practice(centerId: UUID, childId: UUID, since: Instant): Map<UUID, SkillPracticeRecord>
}
