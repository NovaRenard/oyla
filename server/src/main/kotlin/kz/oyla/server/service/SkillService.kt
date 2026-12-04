package kz.oyla.server.service

import java.time.Clock
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import kz.oyla.server.model.ContentOwnership
import kz.oyla.server.model.MembershipRole
import kz.oyla.server.model.SkillAssessmentRecord
import kz.oyla.server.model.SkillCategory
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

/**
 * ABLLS-based skill map: the skill catalogue, which skills each exercise trains, and per-child
 * assessments and goals. A child's current level of a skill is the one from the newest
 * assessment that scored it, so a partial re-assessment keeps the other skills as they were.
 */
class SkillService(
    private val skills: SkillRepository,
    private val tenants: SaasRepository,
    private val content: ContentRepository,
    private val clock: Clock = Clock.systemUTC(),
    private val practiceWindow: Duration = Duration.ofDays(30)
) {
    suspend fun catalog(): List<SkillCategoryDto> {
        val all = skills.listSkills()
        return SkillCategory.entries.map { category ->
            SkillCategoryDto(category, category.letter, category.title, all.filter { it.category == category }.map { it.toDto() })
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
        val catalog = skills.listSkills()
        val assessments = skills.listAssessments(context.center.id, childId)
        val current = levels(assessments)
        val before = levels(assessments.drop(1))
        val goals = skills.listGoals(context.center.id, childId)
        val goalSkillIds = goals.filter { it.status == SkillGoalStatus.ACTIVE }.map { it.skillId }.toSet()
        val since = clock.instant().minus(practiceWindow)
        val practice = skills.practice(context.center.id, childId, since)
        val categories = SkillCategory.entries.map { category ->
            val items = catalog.filter { it.category == category }
            ChildSkillCategoryDto(
                code = category, letter = category.letter, name = category.title, total = items.size,
                acquired = items.count { current[it.id]?.first == SkillLevel.ACQUIRED },
                prompted = items.count { current[it.id]?.first == SkillLevel.PROMPTED },
                acquiredDelta = if (assessments.size < 2) 0 else
                    items.count { current[it.id]?.first == SkillLevel.ACQUIRED } - items.count { before[it.id]?.first == SkillLevel.ACQUIRED },
                skills = items.map { skill ->
                    ChildSkillDto(
                        skill.id.toString(), skill.code, skill.title, current[skill.id]?.first,
                        if (assessments.size < 2) null else before[skill.id]?.first,
                        current[skill.id]?.second?.toString(), skill.id in goalSkillIds,
                        practice[skill.id]?.let { SkillPracticeDto(it.attempts, it.correct, it.lastPracticedAt?.toString()) }
                    )
                }
            )
        }
        val names = specialistNames(context, assessments.take(2))
        return ChildSkillProfileDto(childId.toString(), categories, assessments.getOrNull(0)?.summary(names), assessments.getOrNull(1)?.summary(names),
            goals.filter { it.status == SkillGoalStatus.ACTIVE }.map { it.toDto(catalog) }, since.toString())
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
        val scores = linkedMapOf<UUID, SkillLevel>()
        request.scores.forEach { input ->
            val id = input.skillId.toUuid("Некорректный навык")
            if (id !in catalog) throw ApiException.validation("Неизвестный навык")
            if (scores.put(id, input.level) != null) throw ApiException.validation("Навык отмечен дважды")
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
        // A goal is met once an assessment shows the skill done without help.
        skills.achieveGoals(context.center.id, childId, scores.filterValues { it == SkillLevel.ACQUIRED }.keys, now)
        return record.toDto(catalog.values.toList(), specialistNames(context, listOf(record)))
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
        return skills.listGoals(context.center.id, childId).filter { it.status == SkillGoalStatus.ACTIVE }.map { it.toDto(catalog) }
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
        val goals = skills.listGoals(centerId, childId).filter { it.status == SkillGoalStatus.ACTIVE }.sortedBy { it.createdAt }
        val current = levels(skills.listAssessments(centerId, childId))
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
                val level = if (!generated) null else when (current[goal.skillId]?.first) { SkillLevel.PROMPTED -> 2; SkillLevel.ACQUIRED -> 3; else -> 1 }
                if (used.values.sumOf { it.count } < MaxGoalPlanTasks) used[exercise.id] = LessonPlanItemInput(exercise.id.toString(), if (generated) 2 else 1, level)
            }
            GoalPlanGoalDto(skill.id.toString(), skill.code, skill.title, skill.category, current[goal.skillId]?.first, matching.map { it.id.toString() })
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

    private suspend fun specialistNames(context: CenterContext, records: List<SkillAssessmentRecord>): Map<UUID, String> =
        records.mapNotNull { it.specialistId }.distinct().mapNotNull { id ->
            tenants.findSpecialist(context.center.id, id)?.let { id to listOfNotNull(it.firstName, it.lastName).joinToString(" ") }
        }.toMap()

    private fun centerZone(context: CenterContext): ZoneId = runCatching { ZoneId.of(context.center.timezone) }.getOrDefault(ZoneId.of("UTC"))

    /** skillId → (level, date) from the newest assessment that scored each skill; [newestFirst] as the repository orders it. */
    private fun levels(newestFirst: List<SkillAssessmentRecord>): Map<UUID, Pair<SkillLevel, LocalDate>> {
        val result = hashMapOf<UUID, Pair<SkillLevel, LocalDate>>()
        newestFirst.forEach { assessment -> assessment.scores.forEach { (skillId, level) -> result.putIfAbsent(skillId, level to assessment.assessedOn) } }
        return result
    }

    private fun SkillRecord.toDto() = SkillDto(id.toString(), code, title, category)
    private fun SkillAssessmentRecord.summary(names: Map<UUID, String>) = SkillAssessmentSummaryDto(
        id.toString(), assessedOn.toString(), specialistId?.toString(), specialistId?.let(names::get), note, scores.size, createdAt.toString()
    )
    private fun SkillAssessmentRecord.toDto(catalog: List<SkillRecord>, names: Map<UUID, String>): SkillAssessmentDto {
        val order = catalog.withIndex().associate { it.value.id to it.index }
        val byId = catalog.associateBy { it.id }
        return SkillAssessmentDto(summary(names), scores.entries.sortedBy { order[it.key] ?: Int.MAX_VALUE }
            .map { (skillId, level) -> SkillScoreDto(skillId.toString(), byId[skillId]?.code.orEmpty(), level) })
    }
    private fun SkillGoalRecord.toDto(catalog: List<SkillRecord>): SkillGoalDto {
        val skill = catalog.first { it.id == skillId }
        return SkillGoalDto(id.toString(), skillId.toString(), skill.code, skill.title, skill.category, status, createdAt.toString(), closedAt?.toString())
    }
    private fun String.toUuid(message: String): UUID = runCatching { UUID.fromString(trim()) }.getOrElse { throw ApiException.validation(message) }

    private companion object {
        const val MaxExerciseSkills = 8
        const val MaxActiveGoals = 10
        const val ExercisesPerGoal = 2
        const val MaxGoalPlanTasks = 12
        val editorRoles = setOf(MembershipRole.OWNER, MembershipRole.ADMIN, MembershipRole.METHODIST)
        val managementRoles = setOf(MembershipRole.OWNER, MembershipRole.ADMIN)
        fun exerciseNotFound() = ApiException.notFound("Упражнение не найдено")
        fun assessmentNotFound() = ApiException.skillAssessmentNotFound()
    }
}
