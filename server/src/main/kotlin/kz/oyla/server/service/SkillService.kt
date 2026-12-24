package kz.oyla.server.service

import java.time.Clock
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import kz.oyla.server.model.ContentOwnership
import kz.oyla.server.model.MembershipRole
import kz.oyla.server.model.SkillAssessmentRecord
import kz.oyla.server.model.CrmChildAblls
import kz.oyla.server.model.SkillAssessmentSource
import kz.oyla.server.model.SkillGoalRecord
import kz.oyla.server.model.SkillGoalStatus
import kz.oyla.server.model.SkillLevel
import kz.oyla.server.model.SkillRecord
import kz.oyla.server.model.dto.ChildSkillCategoryDto
import kz.oyla.server.model.dto.GoalPlanDto
import kz.oyla.server.model.dto.GoalPlanGoalDto
import kz.oyla.server.model.dto.LessonPlanItemInput
import kz.oyla.server.model.dto.ChildSkillDto
import kz.oyla.server.model.dto.ChildSkillProfileDto
import kz.oyla.server.model.dto.CreateSkillAssessmentRequest
import kz.oyla.server.model.dto.CrmSkillSyncDto
import kz.oyla.server.model.dto.CrmSkillSyncStatus
import kz.oyla.server.model.dto.ExerciseSkillsDto
import kz.oyla.server.model.dto.SkillAssessmentDto
import kz.oyla.server.model.dto.SkillAssessmentSummaryDto
import kz.oyla.server.model.dto.SkillCategoryDto
import kz.oyla.server.model.dto.SkillDto
import kz.oyla.server.model.dto.SkillGoalDto
import kz.oyla.server.model.dto.SkillPracticeDto
import kz.oyla.server.model.dto.SkillScoreDto
import kz.oyla.server.repository.ContentExerciseFilter
import kz.oyla.server.repository.ContentRepository
import kz.oyla.server.repository.SaasRepository
import kz.oyla.server.repository.SkillRepository

/** The child's ABLLS state in the centre's CRM, for children imported from it. */
interface CrmSkillSource {
    /** The child is linked to an active CRM connection. */
    suspend fun isLinked(centerId: UUID, childId: UUID): Boolean
    /** Throws [ApiException] when the child is not linked or the CRM cannot be reached. */
    suspend fun childAblls(centerId: UUID, childId: UUID): CrmChildAblls
    /** Sends a lesson's marks (CRM skill number → score); throws [ApiException] when the CRM cannot take them. */
    suspend fun pushLessonScores(centerId: UUID, childId: UUID, push: kz.oyla.server.integration.CrmScoresPush): kz.oyla.server.integration.CrmScoresPushResult =
        throw ApiException.integrationNotConnected()
}

/**
 * The centre's ABLLS skill map (the same map as in its CRM, scored 0–4): the catalogue, which skills
 * each exercise trains, and per-child assessments and goals. A child's current score of a skill is
 * the one from the newest assessment that scored it, so a partial re-assessment keeps the other
 * skills as they were. A CRM-linked child's scores can be copied in from the CRM as an assessment.
 */
class SkillService(
    private val skills: SkillRepository,
    private val tenants: SaasRepository,
    private val content: ContentRepository,
    private val clock: Clock = Clock.systemUTC(),
    private val practiceWindow: Duration = Duration.ofDays(30),
    private val crm: CrmSkillSource? = null
) {
    suspend fun catalog(): List<SkillCategoryDto> {
        val all = skills.listSkills().groupBy { it.domain }
        return skills.listDomains().map { domain ->
            SkillCategoryDto(domain.code, domain.letter, domain.name, all[domain.code].orEmpty().map { it.toDto() })
        }
    }

    /** Skill links of every exercise the centre can see, for filtering the library by category. */
    suspend fun exerciseLinks(context: CenterContext): List<ExerciseSkillsDto> {
        val ids = content.listExercises(context.center.id, ContentExerciseFilter()).map { it.id }
        return skills.exerciseSkills(ids).map { (exerciseId, skillIds) -> ExerciseSkillsDto(exerciseId.toString(), skillIds.map(UUID::toString)) }
    }

    suspend fun exerciseSkills(context: CenterContext, exerciseId: UUID): ExerciseSkillsDto {
        content.findExerciseAccessible(context.center.id, exerciseId) ?: throw exerciseNotFound()
        return ExerciseSkillsDto(exerciseId.toString(), skills.exerciseSkills(listOf(exerciseId))[exerciseId].orEmpty().map(UUID::toString))
    }

    suspend fun replaceExerciseSkills(context: CenterContext, exerciseId: UUID, rawSkillIds: List<String>): ExerciseSkillsDto {
        if (context.membership.role !in editorRoles) throw ApiException.forbidden()
        val exercise = content.findExerciseAccessible(context.center.id, exerciseId) ?: throw exerciseNotFound()
        if (exercise.ownership != ContentOwnership.CENTER || exercise.centerId != context.center.id) {
            throw ApiException.conflict("Навыки системного упражнения менять нельзя. Создайте копию и настройте её")
        }
        if (rawSkillIds.size > MaxExerciseSkills) throw ApiException.validation("Упражнение может тренировать не больше $MaxExerciseSkills навыков")
        val order = skills.listSkills().withIndex().associate { it.value.id to it.index }
        val skillIds = resolveSkills(rawSkillIds).map { it.id }.sortedBy { order.getValue(it) }
        skills.replaceExerciseSkills(exerciseId, skillIds)
        return ExerciseSkillsDto(exerciseId.toString(), skillIds.map(UUID::toString))
    }

    suspend fun profile(context: CenterContext, childId: UUID): ChildSkillProfileDto {
        requireChild(context, childId)
        return profile(context.center.id, childId)
    }

    /** The same profile for the specialist tablet of the centre. */
    suspend fun deviceProfile(centerId: UUID, childId: UUID): ChildSkillProfileDto {
        tenants.findChild(centerId, childId) ?: throw ApiException.childNotFound()
        return profile(centerId, childId)
    }

    /** Skill links of the given exercises, for the tablet's game catalogue. */
    suspend fun skillIdsOf(exerciseIds: List<UUID>): Map<UUID, List<String>> = skills.exerciseSkills(exerciseIds).mapValues { (_, ids) -> ids.map(UUID::toString) }

    private suspend fun profile(centerId: UUID, childId: UUID): ChildSkillProfileDto {
        val catalog = skills.listSkills()
        val assessments = skills.listAssessments(centerId, childId)
        val current = scores(assessments)
        val before = scores(assessments.drop(1))
        val goals = skills.listGoals(centerId, childId)
        val goalSkillIds = goals.filter { it.status == SkillGoalStatus.ACTIVE }.map { it.skillId }.toSet()
        val since = clock.instant().minus(practiceWindow)
        val practice = skills.practice(centerId, childId, since)
        val byDomain = catalog.groupBy { it.domain }
        val compare = assessments.size >= 2
        val categories = skills.listDomains().map { domain ->
            val items = byDomain[domain.code].orEmpty()
            fun mastered(state: Map<UUID, CurrentScore>) = items.count { skill -> state[skill.id]?.let { it.score >= skill.maxScore } == true }
            ChildSkillCategoryDto(
                code = domain.code, letter = domain.letter, name = domain.name, total = items.size,
                scored = items.count { it.id in current },
                acquired = mastered(current),
                prompted = items.count { skill -> current[skill.id]?.let { it.score in 1 until skill.maxScore } == true },
                acquiredDelta = if (compare) mastered(current) - mastered(before) else 0,
                skills = items.map { skill ->
                    val now = current[skill.id]
                    val previous = if (compare) before[skill.id] else null
                    ChildSkillDto(
                        skill.id.toString(), skill.code, skill.title, skill.subdomain, skill.maxScore, skill.tablet,
                        now?.score, previous?.score, now?.let { SkillLevel.of(it.score, skill.maxScore) }, previous?.let { SkillLevel.of(it.score, skill.maxScore) },
                        now?.date?.toString(), now?.source, skill.id in goalSkillIds,
                        practice[skill.id]?.let { SkillPracticeDto(it.attempts, it.correct, it.lastPracticedAt?.toString()) }
                    )
                }
            )
        }
        val names = specialistNames(centerId, assessments.take(2))
        return ChildSkillProfileDto(childId.toString(), categories, assessments.getOrNull(0)?.summary(names), assessments.getOrNull(1)?.summary(names),
            goals.filter { it.status == SkillGoalStatus.ACTIVE }.mapNotNull { it.toDto(catalog) }, since.toString(),
            crm?.isLinked(centerId, childId) == true)
    }

    suspend fun assessments(context: CenterContext, childId: UUID): List<SkillAssessmentSummaryDto> {
        requireChild(context, childId)
        val all = skills.listAssessments(context.center.id, childId)
        val names = specialistNames(context, all)
        return all.map { it.summary(names) }
    }

    suspend fun assessment(context: CenterContext, childId: UUID, assessmentId: UUID): SkillAssessmentDto {
        requireChild(context, childId)
        val record = skills.listAssessments(context.center.id, childId).firstOrNull { it.id == assessmentId } ?: throw assessmentNotFound()
        return record.toDto(skills.listSkills(), specialistNames(context, listOf(record)))
    }

    suspend fun createAssessment(context: CenterContext, childId: UUID, request: CreateSkillAssessmentRequest): SkillAssessmentDto {
        requireChild(context, childId)
        if (request.scores.isEmpty()) throw ApiException.validation("Отметьте хотя бы один навык")
        val catalog = skills.listSkills().associateBy { it.id }
        val scores = linkedMapOf<UUID, Int>()
        request.scores.forEach { input ->
            val id = input.skillId.toUuid("Некорректный навык")
            val skill = catalog[id] ?: throw ApiException.validation("Неизвестный навык")
            val score = input.score ?: when (input.level) {
                SkillLevel.NOT_ACQUIRED -> 0
                SkillLevel.PROMPTED -> (skill.maxScore / 2).coerceAtLeast(1)
                SkillLevel.ACQUIRED -> skill.maxScore
                null -> throw ApiException.validation("Укажите оценку навыка")
            }
            if (score !in 0..skill.maxScore) throw ApiException.validation("Оценка навыка ${skill.code} должна быть от 0 до ${skill.maxScore}")
            if (scores.put(id, score) != null) throw ApiException.validation("Навык отмечен дважды")
        }
        val today = LocalDate.now(clock.withZone(centerZone(context)))
        val assessedOn = request.assessedOn?.trim()?.takeIf { it.isNotEmpty() }?.let {
            runCatching { LocalDate.parse(it) }.getOrElse { throw ApiException.validation("Некорректная дата оценки") }
        } ?: today
        if (assessedOn.isAfter(today) || assessedOn.isBefore(today.minusYears(5))) throw ApiException.validation("Дата оценки вне допустимого диапазона")
        val specialistId = request.specialistId?.takeIf { it.isNotBlank() }?.toUuid("Некорректный специалист")?.also {
            tenants.findSpecialist(context.center.id, it) ?: throw ApiException.specialistNotFound()
        }
        val note = request.note?.trim()?.takeIf { it.isNotEmpty() }?.also { if (it.length > 1000) throw ApiException.validation("Комментарий слишком длинный") }
        val now = clock.instant()
        val record = SkillAssessmentRecord(UUID.randomUUID(), context.center.id, childId, assessedOn, specialistId, context.user.id, note, now, scores)
        skills.insertAssessment(record)
        // A goal is met once an assessment shows the skill fully mastered.
        skills.achieveGoals(context.center.id, childId, scores.filter { (id, score) -> score >= catalog.getValue(id).maxScore }.keys, now)
        return record.toDto(catalog.values.toList(), specialistNames(context, listOf(record)))
    }

    /**
     * Copies the child's current ABLLS scores from the CRM into Oyla as one assessment (source CRM),
     * dated when the CRM last changed them, so newer specialist assessments in Oyla still win. The
     * previous CRM copy is replaced; an unchanged CRM state is not copied again.
     */
    suspend fun syncFromCrm(context: CenterContext, childId: UUID): CrmSkillSyncDto {
        requireChild(context, childId)
        val source = crm ?: throw ApiException.integrationNotConnected()
        val state = source.childAblls(context.center.id, childId)
        val catalog = skills.listSkills()
        val byNumber = catalog.associateBy { it.externalId }
        val scores = linkedMapOf<UUID, Int>()
        var skipped = 0
        state.scores.forEach { item ->
            val skill = byNumber[item.skillId]
            if (skill == null || item.score !in 0..skill.maxScore) skipped++ else scores[skill.id] = item.score
        }
        if (scores.isEmpty()) return CrmSkillSyncDto(CrmSkillSyncStatus.EMPTY, 0, skipped)
        val reference = listOfNotNull(state.completedAssessmentId?.let { "completed:$it" }, state.draftAssessmentId?.let { "draft:$it@${state.draftUpdatedAt}" })
            .joinToString("|").take(200)
        val existing = skills.listAssessments(context.center.id, childId).filter { it.source == SkillAssessmentSource.CRM }
        val names = emptyMap<UUID, String>()
        existing.firstOrNull { it.externalRef == reference && it.scores == scores }?.let {
            return CrmSkillSyncDto(CrmSkillSyncStatus.UNCHANGED, scores.size, skipped, it.summary(names))
        }
        val zone = centerZone(context)
        val today = LocalDate.now(clock.withZone(zone))
        // Dated by the CRM's last change: draft scores edited after the draft's own date are that recent.
        val draftChangedOn = listOfNotNull(state.draftOn, state.draftUpdatedAt?.atZone(zone)?.toLocalDate()).maxOrNull()
        val assessedOn = (draftChangedOn ?: state.completedOn ?: today).let { if (it.isAfter(today)) today else it }
        val note = buildList {
            state.completedOn?.let { add("итоговая оценка от ${it.format(RuDate)}") }
            state.draftOn?.let { add("текущая оценка от ${it.format(RuDate)}") }
        }.joinToString(", ").let { if (it.isEmpty()) "Оценка ABLLS из CRM" else "Из CRM: $it" }
        val now = clock.instant()
        val record = SkillAssessmentRecord(UUID.randomUUID(), context.center.id, childId, assessedOn, null, context.user.id, note, now, scores,
            SkillAssessmentSource.CRM, reference.ifEmpty { null })
        skills.insertAssessment(record)
        existing.forEach { skills.deleteAssessment(context.center.id, childId, it.id) }
        val byId = catalog.associateBy { it.id }
        skills.achieveGoals(context.center.id, childId, scores.filter { (id, score) -> score >= byId.getValue(id).maxScore }.keys, now)
        return CrmSkillSyncDto(CrmSkillSyncStatus.UPDATED, scores.size, skipped, record.summary(names))
    }

    suspend fun deleteAssessment(context: CenterContext, childId: UUID, assessmentId: UUID) {
        requireChild(context, childId)
        val record = skills.listAssessments(context.center.id, childId).firstOrNull { it.id == assessmentId } ?: throw assessmentNotFound()
        if (context.membership.role !in managementRoles && record.createdByUserId != context.user.id) throw ApiException.forbidden()
        if (!skills.deleteAssessment(context.center.id, childId, assessmentId)) throw assessmentNotFound()
    }

    suspend fun replaceGoals(context: CenterContext, childId: UUID, rawSkillIds: List<String>): List<SkillGoalDto> {
        requireChild(context, childId)
        if (rawSkillIds.size > MaxActiveGoals) throw ApiException.validation("Можно выбрать не больше $MaxActiveGoals целей")
        val selected = resolveSkills(rawSkillIds)
        skills.replaceActiveGoals(context.center.id, childId, selected.map { it.id }, clock.instant())
        val catalog = skills.listSkills()
        return skills.listGoals(context.center.id, childId).filter { it.status == SkillGoalStatus.ACTIVE }.mapNotNull { it.toDto(catalog) }
    }

    /**
     * «Собрать занятие под цели» on the specialist tablet: for every active goal, up to two exercises that
     * train that skill. Generated games are repeated twice (each repeat is a new variant) at a level that
     * follows the child's current level of the skill. A goal without exercises is still listed, so the
     * tablet can say so.
     */
    suspend fun goalPlan(centerId: UUID, childId: UUID): GoalPlanDto {
        tenants.findChild(centerId, childId)?.takeIf { it.status == kz.oyla.server.model.ChildStatus.ACTIVE } ?: throw ApiException.childNotFound()
        val catalog = skills.listSkills().associateBy { it.id }
        val goals = skills.listGoals(centerId, childId).filter { it.status == SkillGoalStatus.ACTIVE && it.skillId in catalog }.sortedBy { it.createdAt }
        val current = scores(skills.listAssessments(centerId, childId))
        val exercises = content.listExercises(centerId, ContentExerciseFilter(status = kz.oyla.server.model.ContentStatus.ACTIVE))
        val links = skills.exerciseSkills(exercises.map { it.id })
        val goalSkillIds = goals.map { it.skillId }.toSet()
        // Exercises that train several goals at once go first; the centre's own exercises before Oyla's.
        val ranked = exercises.sortedWith(compareByDescending<kz.oyla.server.model.ContentExerciseRecord> { e -> links[e.id].orEmpty().count { it in goalSkillIds } }
            .thenBy { if (it.ownership == ContentOwnership.CENTER) 0 else 1 }.thenBy { it.title })
        val used = linkedMapOf<UUID, LessonPlanItemInput>()
        val goalDtos = goals.map { goal ->
            val skill = catalog.getValue(goal.skillId)
            val matching = ranked.filter { goal.skillId in links[it.id].orEmpty() }
            val usedTypes = used.keys.mapNotNull { id -> exercises.firstOrNull { it.id == id }?.activityType }.toMutableSet()
            // Prefer game types not yet in the lesson, so the child does not see the same game twice.
            val picked = (matching.filter { it.activityType !in usedTypes } + matching).distinctBy { it.id }
                .filter { it.id !in used }.take(ExercisesPerGoal)
            picked.forEach { exercise ->
                val generated = exercise.gameConfig?.generate == true && GameGenerator.supports(exercise.activityType)
                // Game difficulty follows the score: 0–1 easy, 2–3 middle, mastered hard.
                val score = current[goal.skillId]?.score
                val level = if (!generated) null else when { score == null || score <= 1 -> 1; score < skill.maxScore -> 2; else -> 3 }
                if (used.values.sumOf { it.count } < MaxGoalPlanTasks) used[exercise.id] = LessonPlanItemInput(exercise.id.toString(), if (generated) 2 else 1, level)
            }
            val score = current[goal.skillId]?.score
            GoalPlanGoalDto(skill.id.toString(), skill.code, skill.title, skill.domain, score?.let { SkillLevel.of(it, skill.maxScore) }, score, skill.maxScore,
                matching.map { it.id.toString() })
        }
        val codes = goals.map { catalog.getValue(it.skillId).code }
        return GoalPlanDto(childId.toString(), goalDtos, used.values.toList(), if (codes.isEmpty()) "Под цели" else "Под цели: ${codes.take(4).joinToString(", ")}")
    }

    private suspend fun resolveSkills(raw: List<String>): List<SkillRecord> {
        val catalog = skills.listSkills().associateBy { it.id }
        val ids = raw.map { it.toUuid("Некорректный навык") }
        if (ids.toSet().size != ids.size) throw ApiException.validation("Навык указан дважды")
        return ids.map { catalog[it] ?: throw ApiException.validation("Неизвестный навык") }
    }

    private suspend fun requireChild(context: CenterContext, childId: UUID) {
        tenants.findChild(context.center.id, childId) ?: throw ApiException.childNotFound()
    }

    private suspend fun specialistNames(context: CenterContext, records: List<SkillAssessmentRecord>): Map<UUID, String> = specialistNames(context.center.id, records)
    private suspend fun specialistNames(centerId: UUID, records: List<SkillAssessmentRecord>): Map<UUID, String> =
        records.mapNotNull { it.specialistId }.distinct().mapNotNull { id ->
            tenants.findSpecialist(centerId, id)?.let { id to listOfNotNull(it.firstName, it.lastName).joinToString(" ") }
        }.toMap()

    private fun centerZone(context: CenterContext): ZoneId = runCatching { ZoneId.of(context.center.timezone) }.getOrDefault(ZoneId.of("UTC"))

    private data class CurrentScore(val score: Int, val date: LocalDate, val source: SkillAssessmentSource)

    /** skillId → score from the newest assessment that scored each skill; [newestFirst] as the repository orders it. */
    private fun scores(newestFirst: List<SkillAssessmentRecord>): Map<UUID, CurrentScore> {
        val result = hashMapOf<UUID, CurrentScore>()
        newestFirst.forEach { assessment -> assessment.scores.forEach { (skillId, score) -> result.putIfAbsent(skillId, CurrentScore(score, assessment.assessedOn, assessment.source)) } }
        return result
    }

    private fun SkillRecord.toDto() = SkillDto(id.toString(), code, title, domain, subdomain, maxScore, tablet)
    private fun SkillAssessmentRecord.summary(names: Map<UUID, String>) = SkillAssessmentSummaryDto(
        id.toString(), assessedOn.toString(), specialistId?.toString(), specialistId?.let(names::get), note, scores.size, createdAt.toString(), source
    )
    private fun SkillAssessmentRecord.toDto(catalog: List<SkillRecord>, names: Map<UUID, String>): SkillAssessmentDto {
        val order = catalog.withIndex().associate { it.value.id to it.index }
        val byId = catalog.associateBy { it.id }
        return SkillAssessmentDto(summary(names), scores.entries.sortedBy { order[it.key] ?: Int.MAX_VALUE }
            .map { (skillId, score) -> SkillScoreDto(skillId.toString(), byId[skillId]?.code.orEmpty(), score, SkillLevel.of(score, byId[skillId]?.maxScore ?: kz.oyla.server.model.MaxSkillScore)) })
    }
    /** Null for a goal on a skill no longer in the map. */
    private fun SkillGoalRecord.toDto(catalog: List<SkillRecord>): SkillGoalDto? {
        val skill = catalog.firstOrNull { it.id == skillId } ?: return null
        return SkillGoalDto(id.toString(), skillId.toString(), skill.code, skill.title, skill.domain, status, createdAt.toString(), closedAt?.toString())
    }
    private fun String.toUuid(message: String): UUID = runCatching { UUID.fromString(trim()) }.getOrElse { throw ApiException.validation(message) }

    companion object {
        const val MaxActiveGoals = 10
        private const val MaxExerciseSkills = 8
        private const val ExercisesPerGoal = 2
        private const val MaxGoalPlanTasks = 12
        private val RuDate: java.time.format.DateTimeFormatter = java.time.format.DateTimeFormatter.ofPattern("dd.MM.yyyy")
        private val editorRoles = setOf(MembershipRole.OWNER, MembershipRole.ADMIN, MembershipRole.METHODIST)
        private val managementRoles = setOf(MembershipRole.OWNER, MembershipRole.ADMIN)
        private fun exerciseNotFound() = ApiException.notFound("Упражнение не найдено")
        private fun assessmentNotFound() = ApiException.skillAssessmentNotFound()
    }
}
