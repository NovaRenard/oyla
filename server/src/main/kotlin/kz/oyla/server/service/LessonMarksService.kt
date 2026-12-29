package kz.oyla.server.service

import java.time.Clock
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import kz.oyla.server.integration.CrmScoresPush
import kz.oyla.server.model.ActivityType
import kz.oyla.server.model.isSpecialistCompleted
import kz.oyla.server.model.ChildStatus
import kz.oyla.server.model.ExerciseStatus
import kz.oyla.server.model.HelpLevel
import kz.oyla.server.model.SkillAssessmentRecord
import kz.oyla.server.model.SkillAssessmentSource
import kz.oyla.server.model.SkillGoalStatus
import kz.oyla.server.model.SkillRecord
import kz.oyla.server.model.SpecialistStatus
import kz.oyla.server.model.dto.ChildFlowerDto
import kz.oyla.server.model.dto.ChildLessonDto
import kz.oyla.server.model.dto.ChildLessonGameDto
import kz.oyla.server.model.dto.CrmPushStatus
import kz.oyla.server.model.dto.GrownSkillDto
import kz.oyla.server.model.dto.LessonExerciseRowDto
import kz.oyla.server.model.dto.LessonMarkInput
import kz.oyla.server.model.dto.LessonMarksResultDto
import kz.oyla.server.model.dto.LessonMarksSummaryDto
import kz.oyla.server.model.dto.LessonOutcomeDto
import kz.oyla.server.model.dto.LessonPlanItemInput
import kz.oyla.server.model.dto.LessonSkillRowDto
import kz.oyla.server.model.dto.SaveChildSkillsRequest
import kz.oyla.server.model.dto.SaveLessonMarksRequest
import kz.oyla.server.repository.ExerciseAttemptRecord
import kz.oyla.server.repository.ExerciseRepository
import kz.oyla.server.repository.SaasRepository
import kz.oyla.server.repository.SessionExerciseRecord
import kz.oyla.server.repository.SessionRepository
import kz.oyla.server.repository.SkillRepository

/**
 * The lesson summary on the specialist tablet, by skill: every skill the lesson's exercises train, how each
 * exercise went (solved or not, with how much help), and a proposed 0–4 mark. Marks become an assessment only
 * when the specialist confirms them, and then optionally go to the centre's CRM too.
 *
 * Proposed mark from the exercises that trained the skill: almost all solved on their own → max; more than half
 * on their own → 3; at least half on their own or after a prompt → 2; anything solved, even hand over hand → 1;
 * nothing solved → 0. One exercise alone never proposes the maximum.
 */
class LessonMarksService(
    private val skills: SkillRepository,
    private val exercises: ExerciseRepository,
    private val sessions: SessionRepository,
    private val tenants: SaasRepository,
    private val crm: CrmSkillSource? = null,
    private val clock: Clock = Clock.systemUTC()
) {
    suspend fun summary(authorized: AuthorizedSession): LessonMarksSummaryDto {
        val lesson = lessonOf(authorized)
        val catalog = skills.listSkills().associateBy { it.id }
        val assessments = skills.listAssessments(lesson.centerId, lesson.childId)
        val saved = assessments.firstOrNull { it.sessionId == lesson.sessionId }
        val before = scores(assessments.filter { it.sessionId != lesson.sessionId })
        val goals = skills.listGoals(lesson.centerId, lesson.childId).filter { it.status == SkillGoalStatus.ACTIVE }.map { it.skillId }.toSet()
        val plan = exercises.findSessionExercises(lesson.sessionId).sortedBy { it.position }
        val played = plan.map { record -> Played(record, exercises.findAttempts(record.id)) }
        val links = skills.exerciseSkills(played.mapNotNull { it.sourceId }.distinct())

        val outcomesBySkill = linkedMapOf<UUID, MutableList<LessonOutcomeDto>>()
        // Only exercises the child actually answered say something about a skill: a skipped or unreached one does not.
        played.filter { (it.solved || it.attempts.isNotEmpty()) && !it.record.activityType().isSpecialistCompleted }.forEach { item ->
            val outcome = LessonOutcomeDto(item.record.position, item.title, item.solved, item.help, item.attempts.count { !it.isCorrect })
            item.sourceId?.let(links::get).orEmpty().forEach { skillId -> outcomesBySkill.getOrPut(skillId) { mutableListOf() } += outcome }
        }
        val order = skills.listSkills().withIndex().associate { it.value.id to it.index }
        val rows = outcomesBySkill.entries.mapNotNull { (skillId, outcomes) ->
            val skill = catalog[skillId] ?: return@mapNotNull null
            val previous = before[skillId]
            val proposed = propose(outcomes, skill.maxScore)
            LessonSkillRowDto(skill.id.toString(), skill.code, skill.title, skill.domain, skill.subdomain, skill.maxScore, previous, proposed,
                // A first «0» from a single miss is not worth sending by default; the specialist can still tick it.
                include = if (previous == null) proposed > 0 || outcomes.size >= 2 else proposed > previous, isGoal = skillId in goals, outcomes = outcomes, savedScore = saved?.scores?.get(skillId))
        }.sortedWith(compareByDescending<LessonSkillRowDto> { it.isGoal }.thenBy { order[UUID.fromString(it.skillId)] ?: Int.MAX_VALUE })

        val reached = played.filter { it.reached }
        val specialistName = authorized.session.specialistId?.let { tenants.findSpecialist(lesson.centerId, it) }?.let { listOfNotNull(it.firstName, it.lastName).joinToString(" ") }
        return LessonMarksSummaryDto(
            sessionId = lesson.sessionId.toString(), childId = lesson.childId.toString(), childName = authorized.session.childName,
            specialistName = specialistName, startedAt = reached.mapNotNull { it.record.startedAt }.minOrNull()?.toString(),
            durationMs = duration(reached),
            exercisesDone = played.count { it.solved || it.played }, exercisesTotal = plan.size,
            helpSelf = reached.count { it.solved && it.help == HelpLevel.SELF }, helpPrompt = reached.count { it.solved && it.help == HelpLevel.PROMPT },
            helpHand = reached.count { it.solved && it.help == HelpLevel.HAND },
            skills = rows,
            exercises = played.map { item ->
                LessonExerciseRowDto(item.record.position, item.title, item.record.activityType(),
                    when { item.solved || item.played -> "SOLVED"; item.reached -> "SKIPPED"; else -> "NOT_REACHED" },
                    item.attempts.size, item.attempts.count { !it.isCorrect }, item.help,
                    item.record.startedAt?.let { start -> item.record.completedAt?.let { Duration.between(start, it).toMillis().coerceAtLeast(0) } })
            },
            crmLinked = crm?.isLinked(lesson.centerId, lesson.childId) == true,
            savedAt = saved?.createdAt?.toString(), savedNote = saved?.note
        )
    }

    /**
     * «Отправить»: the confirmed marks become the child's assessment for this lesson (a repeat replaces it), then go
     * to the CRM when the child is linked and [SaveLessonMarksRequest.sendToCrm] is set. A CRM failure keeps the
     * marks in Oyla and says so.
     */
    suspend fun save(authorized: AuthorizedSession, request: SaveLessonMarksRequest): LessonMarksResultDto {
        val lesson = lessonOf(authorized)
        if (request.marks.isEmpty()) throw ApiException.validation("Отметьте хотя бы один навык")
        if (request.marks.size > MaxMarks) throw ApiException.validation("За занятие можно отметить не больше $MaxMarks навыков")
        val catalogList = skills.listSkills()
        val catalog = catalogList.associateBy { it.id }
        val marks = checked(request.marks, catalog)
        val comment = request.comment?.trim()?.takeIf { it.isNotEmpty() }?.also { if (it.length > 1000) throw ApiException.validation("Комментарий слишком длинный") }
        val zone = zoneOf(lesson.centerId)
        val lessonDate = (authorized.session.startedAt ?: authorized.session.createdAt).atZone(zone).toLocalDate()
            .let { val today = LocalDate.now(clock.withZone(zone)); if (it.isAfter(today)) today else it }

        val existing = skills.listAssessments(lesson.centerId, lesson.childId)
        val others = existing.filter { it.sessionId != lesson.sessionId }
        val before = scores(others)
        val now = clock.instant()
        val record = SkillAssessmentRecord(UUID.randomUUID(), lesson.centerId, lesson.childId, lessonDate, authorized.session.specialistId, null,
            comment ?: "Занятие на планшете", now, marks, SkillAssessmentSource.OYLA, null, lesson.sessionId)
        existing.filter { it.sessionId == lesson.sessionId }.forEach { skills.deleteAssessment(lesson.centerId, lesson.childId, it.id) }
        skills.insertAssessment(record)
        skills.achieveGoals(lesson.centerId, lesson.childId, marks.filter { (id, score) -> score >= catalog.getValue(id).maxScore }.keys, now)
        val after = scores(skills.listAssessments(lesson.centerId, lesson.childId))

        val (crmStatus, crmMessage) = if (!request.sendToCrm) CrmPushStatus.NOT_REQUESTED to null else pushToCrm(lesson.centerId, lesson.childId,
            CrmScoresPush("oyla-lesson-${lesson.sessionId}", lessonDate, marks.mapKeys { (id, _) -> catalog.getValue(id).externalId },
                listOfNotNull("Ойла, занятие ${lessonDate.format(RuDate)}", comment).joinToString(": ")))
        val domains = skills.listDomains()
        val grown = marks.entries.mapNotNull { (id, score) ->
            val skill = catalog.getValue(id); val from = before[id]
            if (from != null && score <= from) null else GrownSkillDto(id.toString(), skill.code, skill.title, skill.domain, from, score, skill.maxScore)
        }.sortedByDescending { it.to - (it.from ?: 0) }
        return LessonMarksResultDto(record.id.toString(), marks.size, domains.map { it.code },
            flower(domains.map { it.code }, catalogList, before), flower(domains.map { it.code }, catalogList, after),
            total(catalogList, before), total(catalogList, after), grown, crmStatus, crmMessage)
    }

    /**
     * «Сохранить» in the child's profile on the tablet: marks the specialist set by hand become a new assessment of
     * today (older ones stay as the history), goals change as asked, and a CRM-linked child's marks go to the CRM too.
     */
    suspend fun saveByHand(centerId: UUID, childId: UUID, request: SaveChildSkillsRequest): Pair<CrmPushStatus, String?> {
        tenants.findChild(centerId, childId)?.takeIf { it.status == ChildStatus.ACTIVE } ?: throw ApiException.childNotFound()
        val specialistId = runCatching { UUID.fromString(request.specialistId.trim()) }.getOrElse { throw ApiException.validation("Некорректный специалист") }
        tenants.findSpecialist(centerId, specialistId)?.takeIf { it.status == SpecialistStatus.ACTIVE } ?: throw ApiException.specialistNotFound()
        if (request.marks.isEmpty() && request.addGoals.isEmpty() && request.removeGoals.isEmpty()) throw ApiException.validation("Нет изменений")
        val catalog = skills.listSkills().associateBy { it.id }
        val marks = checked(request.marks, catalog)
        val add = request.addGoals.map { skillId(it, catalog) }
        val remove = request.removeGoals.map { skillId(it, catalog) }.toSet()
        val now = clock.instant()
        if (add.isNotEmpty() || remove.isNotEmpty()) {
            val active = skills.listGoals(centerId, childId).filter { it.status == SkillGoalStatus.ACTIVE }.map { it.skillId }
            val goals = (active + add).distinct().filter { it !in remove }
            if (goals.size > SkillService.MaxActiveGoals && goals.size > active.size) throw ApiException.validation("Учить сразу можно не больше ${SkillService.MaxActiveGoals} навыков")
            skills.replaceActiveGoals(centerId, childId, goals, now)
        }
        if (marks.isEmpty()) return CrmPushStatus.NOT_REQUESTED to null
        val today = LocalDate.now(clock.withZone(zoneOf(centerId)))
        val record = SkillAssessmentRecord(UUID.randomUUID(), centerId, childId, today, specialistId, null, "Отметки в профиле на планшете", now, marks)
        skills.insertAssessment(record)
        skills.achieveGoals(centerId, childId, marks.filter { (id, score) -> score >= catalog.getValue(id).maxScore }.keys, now)
        return pushToCrm(centerId, childId, CrmScoresPush("oyla-marks-${record.id}", today, marks.mapKeys { (id, _) -> catalog.getValue(id).externalId },
            "Ойла, отметки специалиста ${today.format(RuDate)}"))
    }

    /** The child's latest lessons, newest first, for «Занятия» on the tablet. Lessons where no game was opened are left out. */
    suspend fun childLessons(centerId: UUID, childId: UUID): List<ChildLessonDto> {
        tenants.findChild(centerId, childId) ?: throw ApiException.childNotFound()
        val catalog = skills.listSkills().associateBy { it.id }
        val assessments = skills.listAssessments(centerId, childId)
        val names = hashMapOf<UUID, String?>()
        return sessions.listManagedLessons(centerId, childId).sortedByDescending { it.session.startedAt ?: it.session.createdAt }.take(MaxLessons).mapNotNull { lesson ->
            val session = lesson.session
            val attempts = exercises.findSessionAttempts(session.id).groupBy { it.sessionExerciseId }
            val played = exercises.findSessionExercises(session.id).sortedBy { it.position }.map { Played(it, attempts[it.id].orEmpty()) }
            val reached = played.filter { it.reached }
            if (reached.isEmpty()) return@mapNotNull null
            val specialist = session.specialistId?.let { id ->
                names.getOrPut(id) { tenants.findSpecialistForHistory(centerId, id)?.let { listOfNotNull(it.firstName, it.lastName).joinToString(" ") } }
            }
            ChildLessonDto(session.id.toString(), session.templateNameSnapshot, specialist, (session.startedAt ?: session.createdAt).toString(), duration(reached),
                played.map { item ->
                    ChildLessonGameDto(item.title, item.record.activityType(),
                        when { item.solved -> "SOLVED"; item.played -> "PLAYED"; item.reached -> "SKIPPED"; else -> "NOT_REACHED" }, item.help)
                },
                grownIn(session.id, assessments, catalog), items(played))
        }
    }

    /** What the marks of the lesson raised, against everything known before them. */
    private fun grownIn(sessionId: UUID, newestFirst: List<SkillAssessmentRecord>, catalog: Map<UUID, SkillRecord>): List<GrownSkillDto> {
        val index = newestFirst.indexOfFirst { it.sessionId == sessionId }
        if (index < 0) return emptyList()
        val older = newestFirst.drop(index + 1)
        return newestFirst[index].scores.mapNotNull { (id, score) ->
            val skill = catalog[id] ?: return@mapNotNull null
            val from = older.firstNotNullOfOrNull { it.scores[id] }
            if (score <= (from ?: 0)) null else GrownSkillDto(id.toString(), skill.code, skill.title, skill.domain, from, score, skill.maxScore)
        }.sortedByDescending { it.to - (it.from ?: 0) }
    }

    /** The lesson in the builder's shape, repeats in a row folded together. */
    private fun items(played: List<Played>): List<LessonPlanItemInput> = buildList {
        played.forEach { item ->
            val source = item.sourceId?.toString() ?: return@forEach
            val level = item.record.snapshot?.gameConfig?.takeIf { it.generate == true }?.level
            val last = lastOrNull()
            if (last != null && last.exerciseId == source && last.level == level) this[lastIndex] = last.copy(count = last.count + 1)
            else add(LessonPlanItemInput(source, 1, level))
        }
    }

    /** Mini flowers for the children list on the specialist tablet. */
    suspend fun flowers(centerId: UUID, childIds: List<UUID>): List<ChildFlowerDto> {
        val catalog = skills.listSkills()
        val codes = skills.listDomains().map { it.code }
        return childIds.map { childId ->
            val assessments = skills.listAssessments(centerId, childId)
            val current = scores(assessments)
            ChildFlowerDto(childId.toString(), codes, flower(codes, catalog, current), total(catalog, current), current.size,
                skills.listGoals(centerId, childId).count { it.status == SkillGoalStatus.ACTIVE }, assessments.firstOrNull()?.assessedOn?.toString())
        }
    }

    private fun skillId(raw: String, catalog: Map<UUID, SkillRecord>): UUID =
        runCatching { UUID.fromString(raw.trim()) }.getOrElse { throw ApiException.validation("Некорректный навык") }.also { if (it !in catalog) throw ApiException.validation("Неизвестный навык") }

    private fun checked(inputs: List<LessonMarkInput>, catalog: Map<UUID, SkillRecord>): Map<UUID, Int> {
        val marks = linkedMapOf<UUID, Int>()
        inputs.forEach { input ->
            val skill = catalog.getValue(skillId(input.skillId, catalog))
            if (input.score !in 0..skill.maxScore) throw ApiException.validation("Оценка навыка ${skill.code} должна быть от 0 до ${skill.maxScore}")
            if (marks.put(skill.id, input.score) != null) throw ApiException.validation("Навык отмечен дважды")
        }
        return marks
    }

    private suspend fun zoneOf(centerId: UUID): ZoneId =
        tenants.findCenter(centerId)?.timezone?.let { runCatching { ZoneId.of(it) }.getOrNull() } ?: ZoneId.of("UTC")

    /** The marks are already saved in Oyla: a CRM failure is reported, not thrown. */
    private suspend fun pushToCrm(centerId: UUID, childId: UUID, push: CrmScoresPush): Pair<CrmPushStatus, String?> {
        val source = crm?.takeIf { it.isLinked(centerId, childId) } ?: return CrmPushStatus.NOT_LINKED to null
        return runCatching { source.pushLessonScores(centerId, childId, push); CrmPushStatus.SENT to null }
            .getOrElse { CrmPushStatus.FAILED to ((it as? ApiException)?.clientMessage ?: "CRM сейчас недоступна") }
    }

    private fun duration(reached: List<Played>): Long {
        val started = reached.mapNotNull { it.record.startedAt }.minOrNull() ?: return 0
        val finished = reached.mapNotNull { it.record.completedAt ?: it.attempts.maxOfOrNull { a -> a.createdAt } }.maxOrNull() ?: return 0
        return Duration.between(started, finished).toMillis().coerceAtLeast(0)
    }

    private data class Lesson(val sessionId: UUID, val centerId: UUID, val childId: UUID)

    private inner class Played(val record: SessionExerciseRecord, val attempts: List<ExerciseAttemptRecord>) {
        val sourceId: UUID? = record.snapshot?.sourceExerciseId?.let { runCatching { UUID.fromString(it) }.getOrNull() }
        val title: String = record.snapshot?.title ?: record.snapshot?.instructionText ?: record.exerciseId
        val reached: Boolean = record.startedAt != null || attempts.isNotEmpty()
        /** Finished on a right answer; a skipped one ends without it (or with no answer at all). */
        val solved: Boolean = record.status == ExerciseStatus.COMPLETED && attempts.lastOrNull()?.isCorrect == true
        /** A drawing or a spoken word: it has no answers, the specialist finished it. */
        val played: Boolean = record.status == ExerciseStatus.COMPLETED && record.activityType().isSpecialistCompleted
        val help: HelpLevel = attempts.maxOfOrNull { it.helpLevel } ?: HelpLevel.SELF
    }

    private suspend fun lessonOf(authorized: AuthorizedSession): Lesson {
        if (authorized.role != kz.oyla.server.model.DeviceRole.SPECIALIST) throw ApiException.forbidden()
        val centerId = authorized.session.centerId ?: throw ApiException.conflict("У этого занятия нет навыков: оно не из центра")
        val detail = sessions.getManagedLesson(centerId, authorized.session.id) ?: throw ApiException.notFound("Занятие не найдено")
        return Lesson(authorized.session.id, centerId, detail.lesson.participant.childId)
    }

    private fun propose(outcomes: List<LessonOutcomeDto>, maxScore: Int): Int {
        val n = outcomes.size
        // Two or more wrong tries count as needing a prompt, even when nobody prompted.
        val self = outcomes.count { it.solved && it.helpLevel == HelpLevel.SELF && it.errors <= 1 }
        val prompted = outcomes.count { it.solved && (it.helpLevel == HelpLevel.PROMPT || (it.helpLevel == HelpLevel.SELF && it.errors > 1)) }
        val hand = outcomes.count { it.solved && it.helpLevel == HelpLevel.HAND }
        val score = when {
            self * 5 >= n * 4 -> maxScore
            self * 2 > n -> 3
            (self + prompted) * 2 >= n -> 2
            self + prompted + hand > 0 -> 1
            else -> 0
        }
        return if (n < 2) score.coerceAtMost(maxScore - 1) else score.coerceIn(0, maxScore)
    }

    private fun scores(newestFirst: List<SkillAssessmentRecord>): Map<UUID, Int> {
        val result = hashMapOf<UUID, Int>()
        newestFirst.forEach { assessment -> assessment.scores.forEach { (skillId, score) -> result.putIfAbsent(skillId, score) } }
        return result
    }

    private fun flower(codes: List<String>, catalog: List<SkillRecord>, current: Map<UUID, Int>): List<Float> {
        val byDomain = catalog.groupBy { it.domain }
        return codes.map { code ->
            val items = byDomain[code].orEmpty()
            val max = items.sumOf { it.maxScore }
            if (max == 0) 0f else items.sumOf { current[it.id] ?: 0 }.toFloat() / max
        }
    }

    private fun total(catalog: List<SkillRecord>, current: Map<UUID, Int>): Float {
        val max = catalog.sumOf { it.maxScore }
        return if (max == 0) 0f else catalog.sumOf { current[it.id] ?: 0 }.toFloat() / max
    }

    private fun SessionExerciseRecord.activityType() = snapshot?.activityType ?: ActivityType.SINGLE_CHOICE

    private companion object {
        const val MaxMarks = 200
        const val MaxLessons = 60
        val RuDate: java.time.format.DateTimeFormatter = java.time.format.DateTimeFormatter.ofPattern("dd.MM.yyyy")
    }
}
