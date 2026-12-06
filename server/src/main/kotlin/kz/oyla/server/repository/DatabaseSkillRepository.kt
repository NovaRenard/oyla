package kz.oyla.server.repository

import java.sql.Connection
import java.sql.PreparedStatement
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kz.oyla.server.model.SkillAssessmentRecord
import kz.oyla.server.model.SkillAssessmentSource
import kz.oyla.server.model.SkillDomainRecord
import kz.oyla.server.model.SkillGoalRecord
import kz.oyla.server.model.SkillGoalStatus
import kz.oyla.server.model.SkillPracticeRecord
import kz.oyla.server.model.SkillRecord
import kz.oyla.server.model.SkillTablet
import org.jetbrains.exposed.sql.statements.jdbc.JdbcConnectionImpl
import org.jetbrains.exposed.sql.transactions.TransactionManager
import org.jetbrains.exposed.sql.transactions.transaction

class DatabaseSkillRepository : SkillRepository {
    override suspend fun listDomains(): List<SkillDomainRecord> = database {
        connection.prepareStatement("SELECT code, letter, name, sort_order FROM skill_categories WHERE active ORDER BY sort_order").use { statement ->
            statement.executeQuery().use { result ->
                buildList { while (result.next()) add(SkillDomainRecord(result.getString("code"), result.getString("letter"), result.getString("name"), result.getInt("sort_order"))) }
            }
        }
    }

    override suspend fun listSkills(): List<SkillRecord> = database {
        connection.prepareStatement(
            """SELECT s.* FROM skills s JOIN skill_categories c ON c.code = s.category_code
               WHERE s.active AND c.active ORDER BY c.sort_order, s.sort_order"""
        ).use { statement ->
            statement.executeQuery().use { result ->
                buildList {
                    while (result.next()) add(SkillRecord(
                        result.getObject("id", UUID::class.java), result.getString("category_code"), result.getString("code"), result.getString("title"),
                        result.getInt("sort_order"), result.getInt("external_id"), result.getString("subdomain").orEmpty(), result.getInt("subdomain_order"),
                        result.getInt("max_score"), SkillTablet.valueOf(result.getString("tablet"))
                    ))
                }
            }
        }
    }

    override suspend fun exerciseSkills(exerciseIds: Collection<UUID>): Map<UUID, List<UUID>> {
        if (exerciseIds.isEmpty()) return emptyMap()
        return database {
            connection.prepareStatement(
                """SELECT es.exercise_id, es.skill_id FROM content_exercise_skills es JOIN skills s ON s.id = es.skill_id
                   JOIN skill_categories c ON c.code = s.category_code
                   WHERE es.exercise_id = ANY(?) AND s.active AND c.active ORDER BY c.sort_order, s.sort_order"""
            ).use { statement ->
                statement.setArray(1, connection.createArrayOf("uuid", exerciseIds.toTypedArray()))
                statement.executeQuery().use { result ->
                    val links = linkedMapOf<UUID, MutableList<UUID>>()
                    while (result.next()) links.getOrPut(result.getObject("exercise_id", UUID::class.java)) { mutableListOf() } += result.getObject("skill_id", UUID::class.java)
                    links
                }
            }
        }
    }

    override suspend fun replaceExerciseSkills(exerciseId: UUID, skillIds: List<UUID>) = database {
        connection.prepareStatement("DELETE FROM content_exercise_skills WHERE exercise_id = ?").use { it.setObject(1, exerciseId); it.executeUpdate() }
        connection.prepareStatement("INSERT INTO content_exercise_skills (exercise_id, skill_id) VALUES (?, ?)").use { statement ->
            skillIds.distinct().forEach { skillId -> statement.setObject(1, exerciseId); statement.setObject(2, skillId); statement.addBatch() }
            statement.executeBatch()
        }
        Unit
    }

    override suspend fun listAssessments(centerId: UUID, childId: UUID): List<SkillAssessmentRecord> = database {
        val headers = connection.prepareStatement(
            "SELECT * FROM child_skill_assessments WHERE center_id = ? AND child_id = ? ORDER BY assessed_on DESC, created_at DESC, id"
        ).use { statement ->
            statement.setObject(1, centerId); statement.setObject(2, childId)
            statement.executeQuery().use { result ->
                buildList {
                    while (result.next()) add(SkillAssessmentRecord(
                        result.getObject("id", UUID::class.java), result.getObject("center_id", UUID::class.java), result.getObject("child_id", UUID::class.java),
                        result.getObject("assessed_on", java.time.LocalDate::class.java), result.getObject("specialist_id", UUID::class.java),
                        result.getObject("created_by_user_id", UUID::class.java), result.getString("note"), result.getTimestamp("created_at").toInstant(), emptyMap(),
                        SkillAssessmentSource.valueOf(result.getString("source")), result.getString("external_ref"),
                        result.getObject("session_id", UUID::class.java)
                    ))
                }
            }
        }
        if (headers.isEmpty()) return@database headers
        val scores = connection.prepareStatement(
            """SELECT sc.assessment_id, sc.skill_id, sc.score FROM child_skill_scores sc
               JOIN child_skill_assessments a ON a.id = sc.assessment_id WHERE a.center_id = ? AND a.child_id = ?"""
        ).use { statement ->
            statement.setObject(1, centerId); statement.setObject(2, childId)
            statement.executeQuery().use { result ->
                val byAssessment = hashMapOf<UUID, MutableMap<UUID, Int>>()
                while (result.next()) byAssessment.getOrPut(result.getObject("assessment_id", UUID::class.java)) { linkedMapOf() }[result.getObject("skill_id", UUID::class.java)] = result.getInt("score")
                byAssessment
            }
        }
        headers.map { it.copy(scores = scores[it.id].orEmpty()) }
    }

    override suspend fun insertAssessment(record: SkillAssessmentRecord) = database {
        connection.prepareStatement(
            """INSERT INTO child_skill_assessments (id, center_id, child_id, assessed_on, specialist_id, created_by_user_id, note, created_at, source, external_ref, session_id)
               VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)"""
        ).use { statement ->
            statement.setObject(1, record.id); statement.setObject(2, record.centerId); statement.setObject(3, record.childId); statement.setObject(4, record.assessedOn)
            statement.setObject(5, record.specialistId); statement.setObject(6, record.createdByUserId); statement.setString(7, record.note); statement.setInstant(8, record.createdAt)
            statement.setString(9, record.source.name); statement.setString(10, record.externalRef); statement.setObject(11, record.sessionId)
            statement.executeUpdate()
        }
        connection.prepareStatement("INSERT INTO child_skill_scores (assessment_id, skill_id, score) VALUES (?, ?, ?)").use { statement ->
            record.scores.forEach { (skillId, score) -> statement.setObject(1, record.id); statement.setObject(2, skillId); statement.setShort(3, score.toShort()); statement.addBatch() }
            statement.executeBatch()
        }
        Unit
    }

    override suspend fun deleteAssessment(centerId: UUID, childId: UUID, id: UUID): Boolean = database {
        connection.prepareStatement("DELETE FROM child_skill_assessments WHERE id = ? AND center_id = ? AND child_id = ?").use { statement ->
            statement.setObject(1, id); statement.setObject(2, centerId); statement.setObject(3, childId); statement.executeUpdate() == 1
        }
    }

    override suspend fun listGoals(centerId: UUID, childId: UUID): List<SkillGoalRecord> = database { connection.goals(centerId, childId) }

    override suspend fun replaceActiveGoals(centerId: UUID, childId: UUID, skillIds: List<UUID>, now: Instant) = database {
        val wanted = skillIds.toSet()
        val active = connection.goals(centerId, childId).filter { it.status == SkillGoalStatus.ACTIVE }
        connection.prepareStatement("UPDATE child_skill_goals SET status = 'REMOVED', closed_at = ? WHERE id = ? AND status = 'ACTIVE'").use { statement ->
            active.filter { it.skillId !in wanted }.forEach { goal -> statement.setInstant(1, now); statement.setObject(2, goal.id); statement.addBatch() }
            statement.executeBatch()
        }
        val existing = active.map { it.skillId }.toSet()
        connection.prepareStatement("INSERT INTO child_skill_goals (id, center_id, child_id, skill_id, status, created_at) VALUES (?, ?, ?, ?, 'ACTIVE', ?)").use { statement ->
            skillIds.distinct().filter { it !in existing }.forEach { skillId ->
                statement.setObject(1, UUID.randomUUID()); statement.setObject(2, centerId); statement.setObject(3, childId); statement.setObject(4, skillId); statement.setInstant(5, now); statement.addBatch()
            }
            statement.executeBatch()
        }
        Unit
    }

    override suspend fun achieveGoals(centerId: UUID, childId: UUID, skillIds: Collection<UUID>, now: Instant) {
        if (skillIds.isEmpty()) return
        database {
            connection.prepareStatement(
                "UPDATE child_skill_goals SET status = 'ACHIEVED', closed_at = ? WHERE center_id = ? AND child_id = ? AND status = 'ACTIVE' AND skill_id = ANY(?)"
            ).use { statement ->
                statement.setInstant(1, now); statement.setObject(2, centerId); statement.setObject(3, childId)
                statement.setArray(4, connection.createArrayOf("uuid", skillIds.toTypedArray())); statement.executeUpdate()
            }
        }
    }

    // Attempts are recorded per lesson exercise, not per child, so a lesson with several
    // children credits each of them; Oyla lessons are one child per tablet in practice.
    override suspend fun practice(centerId: UUID, childId: UUID, since: Instant): Map<UUID, SkillPracticeRecord> = database {
        connection.prepareStatement(
            """SELECT es.skill_id, COUNT(a.id) AS attempts, COUNT(a.id) FILTER (WHERE a.is_correct) AS correct, MAX(a.created_at) AS last_at
               FROM lesson_participants p
               JOIN sessions s ON s.id = p.session_id
               JOIN session_exercises se ON se.session_id = s.id
               JOIN attempts a ON a.session_exercise_id = se.id
               JOIN content_exercise_skills es ON es.exercise_id = se.source_exercise_id
               WHERE p.child_id = ? AND s.center_id = ? AND a.created_at >= ?
               GROUP BY es.skill_id"""
        ).use { statement ->
            statement.setObject(1, childId); statement.setObject(2, centerId); statement.setInstant(3, since)
            statement.executeQuery().use { result ->
                buildMap {
                    while (result.next()) put(result.getObject("skill_id", UUID::class.java),
                        SkillPracticeRecord(result.getInt("attempts"), result.getInt("correct"), result.getTimestamp("last_at")?.toInstant()))
                }
            }
        }
    }

    private fun Connection.goals(centerId: UUID, childId: UUID): List<SkillGoalRecord> =
        prepareStatement("SELECT * FROM child_skill_goals WHERE center_id = ? AND child_id = ? ORDER BY created_at, id").use { statement ->
            statement.setObject(1, centerId); statement.setObject(2, childId)
            statement.executeQuery().use { result ->
                buildList {
                    while (result.next()) add(SkillGoalRecord(result.getObject("id", UUID::class.java), result.getObject("center_id", UUID::class.java),
                        result.getObject("child_id", UUID::class.java), result.getObject("skill_id", UUID::class.java), SkillGoalStatus.valueOf(result.getString("status")),
                        result.getTimestamp("created_at").toInstant(), result.getTimestamp("closed_at")?.toInstant()))
                }
            }
        }

    private fun PreparedStatement.setInstant(index: Int, value: Instant?) = setTimestamp(index, value?.let(java.sql.Timestamp::from))
    private val connection: Connection get() = (TransactionManager.current().connection as JdbcConnectionImpl).connection
    private suspend fun <T> database(block: () -> T): T = withContext(Dispatchers.IO) { transaction { block() } }
}
