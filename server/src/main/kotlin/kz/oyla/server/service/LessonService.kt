package kz.oyla.server.service

import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.util.UUID
import kz.oyla.server.model.AuditActorType
import kz.oyla.server.model.AuditLogRecord
import kz.oyla.server.model.CenterStatus
import kz.oyla.server.model.ChildStatus
import kz.oyla.server.model.DeviceRecord
import kz.oyla.server.model.DeviceRole
import kz.oyla.server.model.DeviceStatus
import kz.oyla.server.model.SessionStatus
import kz.oyla.server.model.SpecialistStatus
import kz.oyla.server.model.dto.ChildLessonAssignmentResponse
import kz.oyla.server.model.dto.CreateDeviceLessonRequest
import kz.oyla.server.model.dto.DeviceLessonResponse
import kz.oyla.server.model.dto.DeviceDto
import kz.oyla.server.model.dto.LessonDetailsDto
import kz.oyla.server.model.dto.LessonDto
import kz.oyla.server.model.dto.LessonExerciseDto
import kz.oyla.server.repository.ChildListFilter
import kz.oyla.server.repository.LessonParticipantRecord
import kz.oyla.server.repository.ManagedLessonRecord
import kz.oyla.server.repository.SaasRepository
import kz.oyla.server.repository.SessionRecord
import kz.oyla.server.repository.SessionRepository
import kz.oyla.server.repository.SessionExerciseRecord
import kz.oyla.server.model.ExerciseStatus
import kz.oyla.server.model.ActivityType
import kz.oyla.server.model.isSpecialistCompleted
import kz.oyla.server.repository.SpecialistListFilter
import kz.oyla.server.util.CodeGenerator

/** Managed SaaS lesson identity and history. Exercise execution remains in ExerciseService. */
class LessonService(
    private val tenants: SaasRepository,
    private val sessions: SessionRepository,
    private val exercises: ExerciseService,
    private val content: ContentService,
    private val config: SaasConfig,
    private val codes: CodeGenerator = CodeGenerator(),
    private val clock: Clock = Clock.systemUTC()
) {
    suspend fun create(device: DeviceRecord, request: CreateDeviceLessonRequest): DeviceLessonResponse {
        val specialistDevice = requireActiveDevice(device, DeviceRole.SPECIALIST)
        val center = tenants.findCenter(specialistDevice.centerId)?.takeIf { it.status == CenterStatus.ACTIVE } ?: throw ApiException.forbidden()
        val specialistId = request.specialistId.uuid("Специалист")
        val childId = request.childId.uuid("Ребёнок")
        val childDeviceId = request.childDeviceId.uuid("Детский планшет")
        val templateId = if (request.items.isEmpty()) request.lessonTemplateId.uuid("Шаблон занятия") else null
        val specialist = tenants.findSpecialist(center.id, specialistId)?.takeIf { it.status == SpecialistStatus.ACTIVE } ?: throw ApiException.specialistNotFound()
        val child = tenants.findChild(center.id, childId)?.takeIf { it.status == ChildStatus.ACTIVE } ?: throw ApiException.childNotFound()
        val childDevice = tenants.findDevice(center.id, childDeviceId)
            ?.takeIf { it.role == DeviceRole.CHILD && it.status == DeviceStatus.ACTIVE && it.lastSeenAt?.isAfter(clock.instant().minus(config.onlineWindow)) == true }
            ?: throw ApiException.conflict("Детский планшет недоступен")
        if (sessions.isManagedDeviceBusy(specialistDevice.id) || sessions.isManagedDeviceBusy(childDevice.id)) {
            throw ApiException.conflict("Один из планшетов уже участвует в активном занятии")
        }
        val template = if (templateId != null) content.snapshotTemplate(center.id, templateId) else kz.oyla.server.model.LessonTemplateSnapshot(
            id = BuiltLessonMarker,
            name = request.name?.trim()?.take(160)?.takeIf { it.isNotEmpty() } ?: "Своё занятие",
            description = null,
            exercises = content.snapshotItems(center.id, request.items)
        )
        if (template.exercises.any { it.activityType == ActivityType.WHITEBOARD }) {
            if (!specialistDevice.supportsWhiteboard() || !childDevice.supportsWhiteboard()) {
                throw ApiException.conflict("Шаблон содержит «Белую доску». Обновите оба планшета до версии Oyla 2.0 или новее")
            }
        }
        val now = clock.instant()
        repeat(50) {
            val session = SessionRecord(
                id = UUID.randomUUID(), connectionCode = codes.nextConnectionCode(), childName = child.fullName(), status = SessionStatus.READY,
                specialistDeviceId = specialistDevice.id.toString(), specialistToken = codes.nextAccessToken(), childDeviceId = childDevice.id.toString(),
                childToken = codes.nextAccessToken(), createdAt = now, expiresAt = now.plus(Duration.ofDays(365)), connectedAt = now, completedAt = null,
                centerId = center.id, specialistId = specialist.id, specialistDeviceUuid = specialistDevice.id, startedAt = now, isManaged = true,
                lessonTemplateId = template.id.takeIf { it != BuiltLessonMarker }, templateNameSnapshot = template.name
            )
            val participant = LessonParticipantRecord(UUID.randomUUID(), session.id, child.id, childDevice.id, now)
            val snapshotRows = template.exercises.mapIndexed { index, snapshot ->
                SessionExerciseRecord(UUID.randomUUID(), session.id, snapshot.sourceExerciseId, ExerciseStatus.PENDING, null, null, null, now, index + 1, index == 0, snapshot)
            }
            if (sessions.createManagedSession(session, participant, snapshotRows)) {
                exercises.ensureSnapshotPlan(snapshotRows)
                tenants.recordAudit(AuditLogRecord(UUID.randomUUID(), center.id, AuditActorType.DEVICE, specialistDevice.id, "LESSON_CREATED", "LESSON", session.id, "{}", null, now))
                tenants.recordAudit(AuditLogRecord(UUID.randomUUID(), center.id, AuditActorType.DEVICE, specialistDevice.id, "LESSON_STARTED", "LESSON", session.id, "{}", null, now))
                return session.toDeviceResponse(specialist.fullName(), child.id, child.fullName(), template.exercises.size)
            }
        }
        throw ApiException.conflict("Не удалось создать занятие")
    }

    suspend fun childAssignment(device: DeviceRecord): ChildLessonAssignmentResponse? {
        val active = requireActiveDevice(device, DeviceRole.CHILD)
        val lesson = sessions.currentChildAssignment(active.id) ?: return null
        if (lesson.session.centerId != active.centerId || lesson.participant.deviceId != active.id) return null
        val child = tenants.findChild(active.centerId, lesson.participant.childId) ?: return null
        return ChildLessonAssignmentResponse(lesson.session.id.toString(), child.id.toString(), child.fullName(), checkNotNull(lesson.session.childToken), lesson.session.status, checkNotNull(lesson.session.startedAt).toString())
    }

    suspend fun currentSpecialistLesson(device: DeviceRecord): DeviceLessonResponse? {
        val active = requireActiveDevice(device, DeviceRole.SPECIALIST)
        val lesson = sessions.currentSpecialistLesson(active.id) ?: return null
        if (lesson.session.centerId != active.centerId) return null
        val specialist = tenants.findSpecialist(active.centerId, checkNotNull(lesson.session.specialistId)) ?: return null
        val child = tenants.findChild(active.centerId, lesson.participant.childId) ?: return null
        return lesson.session.toDeviceResponse(specialist.fullName(), child.id, child.fullName(), lesson.exerciseCount)
    }

    /** The newest lesson of every active child, for «В прошлый раз…» on the specialist tablet. */
    suspend fun childrenLastLessons(device: DeviceRecord): List<kz.oyla.server.model.dto.ChildLastLessonDto> {
        val active = requireActiveDevice(device, DeviceRole.SPECIALIST)
        return sessions.listManagedLessons(active.centerId)
            .groupBy { it.participant.childId }
            .mapNotNull { (childId, lessons) ->
                val last = lessons.maxByOrNull { it.session.startedAt ?: it.session.createdAt } ?: return@mapNotNull null
                val detail = sessions.getManagedLesson(active.centerId, last.session.id)
                kz.oyla.server.model.dto.ChildLastLessonDto(
                    childId = childId.toString(), lessonName = last.session.templateNameSnapshot,
                    lessonTemplateId = last.session.lessonTemplateId?.toString(),
                    startedAt = (last.session.startedAt ?: last.session.createdAt).toString(),
                    exerciseCount = last.exerciseCount,
                    completedCount = detail?.exercises?.count { it.status == ExerciseStatus.COMPLETED && it.attemptCount > 0 || it.status == ExerciseStatus.COMPLETED && it.activityType.isSpecialistCompleted } ?: 0,
                    status = last.session.status
                )
            }
    }

    suspend fun availableChildDevices(device: DeviceRecord): List<DeviceDto> {
        val active = requireActiveDevice(device, DeviceRole.SPECIALIST)
        val now = clock.instant()
        return tenants.listDevices(active.centerId, kz.oyla.server.repository.DeviceListFilter(DeviceRole.CHILD, DeviceStatus.ACTIVE, now.minus(config.onlineWindow), true))
            .filterNot { sessions.isManagedDeviceBusy(it.id) }
            .map { it.toDto(now) }
    }

    suspend fun listForWeb(context: CenterContext, childId: UUID? = null, specialistId: UUID? = null, status: SessionStatus? = null): List<LessonDto> =
        sessions.listManagedLessons(context.center.id, childId, specialistId, status).map { lessonDto(context.center.id, it) }

    suspend fun detailsForWeb(context: CenterContext, sessionId: UUID): LessonDetailsDto {
        val record = sessions.getManagedLesson(context.center.id, sessionId) ?: throw ApiException.notFound("Занятие не найдено")
        val lesson = lessonDto(context.center.id, record.lesson)
        val specialistDevice = tenants.findDeviceForHistory(context.center.id, checkNotNull(record.lesson.session.specialistDeviceUuid)) ?: throw ApiException.notFound("Планшет не найден")
        val childDevice = tenants.findDeviceForHistory(context.center.id, record.lesson.participant.deviceId) ?: throw ApiException.notFound("Планшет не найден")
        return LessonDetailsDto(lesson, specialistDevice.id.toString(), specialistDevice.name, childDevice.id.toString(), childDevice.name,
            record.exercises.map { LessonExerciseDto(it.position, it.exerciseId, it.instructionText, it.status, it.attemptCount, it.incorrectAttempts, it.timeToCorrectMs, it.activityType, it.durationMs, it.strokeCount, it.childStrokeCount, it.specialistStrokeCount) })
    }

    suspend fun ensureChildInCenter(context: CenterContext, childId: UUID) {
        tenants.findChild(context.center.id, childId) ?: throw ApiException.childNotFound()
    }
    suspend fun ensureSpecialistInCenter(context: CenterContext, specialistId: UUID) {
        tenants.findSpecialist(context.center.id, specialistId) ?: throw ApiException.specialistNotFound()
    }

    suspend fun recordCompletion(session: SessionRecord) {
        if (!session.isManaged || session.centerId == null) return
        tenants.recordAudit(AuditLogRecord(UUID.randomUUID(), session.centerId, AuditActorType.DEVICE, session.specialistDeviceUuid, "LESSON_COMPLETED", "LESSON", session.id, "{}", null, clock.instant()))
    }
    suspend fun recordCancellation(session: SessionRecord) {
        if (!session.isManaged || session.centerId == null) return
        tenants.recordAudit(AuditLogRecord(UUID.randomUUID(), session.centerId, AuditActorType.DEVICE, session.specialistDeviceUuid, "LESSON_CANCELLED", "LESSON", session.id, "{}", null, clock.instant()))
    }

    private suspend fun requireActiveDevice(principal: DeviceRecord, requiredRole: DeviceRole): DeviceRecord {
        val device = tenants.findDevice(principal.centerId, principal.id) ?: throw ApiException.deviceUnlinked()
        if (device.status == DeviceStatus.BLOCKED) throw ApiException.deviceBlocked()
        if (device.status != DeviceStatus.ACTIVE || device.tokenRevokedAt != null) throw ApiException.deviceUnlinked()
        if (device.role != requiredRole) throw ApiException.forbidden()
        if (tenants.findCenter(device.centerId)?.status != CenterStatus.ACTIVE) throw ApiException.forbidden()
        return device
    }
    private suspend fun lessonDto(centerId: UUID, record: ManagedLessonRecord): LessonDto {
        val specialist = tenants.findSpecialistForHistory(centerId, checkNotNull(record.session.specialistId)) ?: throw ApiException.notFound("Специалист не найден")
        val child = tenants.findChildForHistory(centerId, record.participant.childId) ?: throw ApiException.notFound("Ребёнок не найден")
        val started = checkNotNull(record.session.startedAt)
        val duration = record.session.completedAt?.let { Duration.between(started, it).toMillis().coerceAtLeast(0) }
        return LessonDto(record.session.id.toString(), child.id.toString(), child.fullName(), specialist.id.toString(), specialist.fullName(), record.session.status, started.toString(), record.session.completedAt?.toString(), duration, record.exerciseCount, record.session.templateNameSnapshot)
    }
    private fun SessionRecord.toDeviceResponse(specialistName: String, childId: UUID, childName: String, exerciseCount: Int) = DeviceLessonResponse(
        sessionId = id.toString(),
        specialistId = checkNotNull(specialistId).toString(),
        specialistName = specialistName,
        childId = childId.toString(),
        childName = childName,
        childDeviceId = checkNotNull(childDeviceId),
        status = status,
        sessionToken = checkNotNull(specialistToken),
        startedAt = checkNotNull(startedAt).toString(),
        templateName = templateNameSnapshot,
        exerciseCount = exerciseCount
    )
    private fun DeviceRecord.toDto(now: Instant) = DeviceDto(id.toString(), name, role, status, appVersion, androidVersion, model, lastSeenAt?.toString(), activatedAt?.toString(), lastSeenAt?.isAfter(now.minus(config.onlineWindow)) == true)
    private fun kz.oyla.server.model.ChildRecord.fullName() = listOf(firstName, lastName).filterNotNull().joinToString(" ")
    private fun kz.oyla.server.model.SpecialistRecord.fullName() = listOf(firstName, lastName).filterNotNull().joinToString(" ")
    /** Old clients never receive a whiteboard assignment; 2.0 is the first capability release. */
    private fun DeviceRecord.supportsWhiteboard(): Boolean {
        val numbers = appVersion.orEmpty().split('.', '-', '_').mapNotNull { it.toIntOrNull() }
        return numbers.firstOrNull()?.let { major -> major > 2 || (major == 2 && (numbers.getOrNull(1) ?: 0) >= 0) } == true
    }
    private companion object {
        /** Stands in for the template id of a lesson built on the tablet; never stored. */
        val BuiltLessonMarker: UUID = UUID(0, 0)
    }
    private fun String.uuid(label: String): UUID = runCatching { UUID.fromString(this) }.getOrElse { throw ApiException.validation("Некорректный идентификатор: $label") }
}
