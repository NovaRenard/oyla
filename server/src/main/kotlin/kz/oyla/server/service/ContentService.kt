package kz.oyla.server.service

import java.io.BufferedInputStream
import java.io.InputStream
import java.time.Clock
import java.util.UUID
import kotlin.random.Random
import kz.oyla.server.model.ActivityType
import kz.oyla.server.model.AuditActorType
import kz.oyla.server.model.AuditLogRecord
import kz.oyla.server.model.ContentExerciseOptionRecord
import kz.oyla.server.model.ContentExerciseRecord
import kz.oyla.server.model.ContentOwnership
import kz.oyla.server.model.ContentStatus
import kz.oyla.server.model.ExerciseSnapshot
import kz.oyla.server.model.ExerciseSnapshotOption
import kz.oyla.server.model.GameExerciseConfig
import kz.oyla.server.model.isChoiceLike
import kz.oyla.server.model.isGame
import kz.oyla.server.model.isGeneratedOnly
import kz.oyla.server.model.BasketNeed
import kz.oyla.server.model.dto.BasketNeedDto
import kz.oyla.server.model.LessonTemplateItemRecord
import kz.oyla.server.model.LessonTemplateRecord
import kz.oyla.server.model.LessonTemplateSnapshot
import kz.oyla.server.model.MediaAssetRecord
import kz.oyla.server.model.MediaType
import kz.oyla.server.model.MembershipRole
import kz.oyla.server.model.WhiteboardExerciseConfig
import kz.oyla.server.model.dto.ContentExerciseDto
import kz.oyla.server.model.dto.CreateExerciseRequest
import kz.oyla.server.model.dto.CreateLessonTemplateRequest
import kz.oyla.server.model.dto.DeviceLessonTemplateDto
import kz.oyla.server.model.dto.ExerciseOptionContentDto
import kz.oyla.server.model.dto.ExerciseOptionInput
import kz.oyla.server.model.dto.GameExerciseConfigDto
import kz.oyla.server.model.dto.LessonTemplateDto
import kz.oyla.server.model.dto.LessonTemplateItemDto
import kz.oyla.server.model.dto.LessonTemplateItemInput
import kz.oyla.server.model.dto.MediaAssetDto
import kz.oyla.server.model.dto.UpdateExerciseRequest
import kz.oyla.server.model.dto.UpdateLessonTemplateRequest
import kz.oyla.server.model.dto.WhiteboardExerciseConfigDto
import kz.oyla.server.repository.ContentExerciseFilter
import kz.oyla.server.repository.ContentRepository
import kz.oyla.server.repository.LessonTemplateFilter
import kz.oyla.server.repository.SaasRepository
import kz.oyla.server.storage.MediaStorage
import kz.oyla.server.storage.MediaTooLargeException

class ContentService(
    private val repository: ContentRepository,
    private val tenants: SaasRepository,
    private val storage: MediaStorage,
    private val clock: Clock = Clock.systemUTC(),
    /** Draws the concrete variant of every `generate = true` exercise at snapshot time. */
    private val random: Random = Random.Default,
    /** A copy keeps the skills its source trains. */
    private val skills: kz.oyla.server.repository.SkillRepository? = null
) {
    suspend fun listExercises(context: CenterContext, filter: ContentExerciseFilter): List<ContentExerciseDto> = buildList {
        for (exercise in repository.listExercises(context.center.id, filter)) add(exercise.toDto(repository.templateUsageCount(exercise.id)))
    }

    suspend fun exercise(context: CenterContext, id: UUID): ContentExerciseDto =
        (repository.findExerciseAccessible(context.center.id, id) ?: throw ApiException.notFound("Упражнение не найдено"))
            .toDto(repository.templateUsageCount(id))

    suspend fun createExercise(context: CenterContext, request: CreateExerciseRequest, ipAddress: String?): ContentExerciseDto {
        requireEditor(context)
        val now = clock.instant()
        val record = newExercise(context.center.id, request, now)
        repository.insertExercise(record)
        audit(context, "EXERCISE_CREATED", "EXERCISE", record.id, ipAddress)
        return record.toDto(0)
    }

    suspend fun updateExercise(context: CenterContext, id: UUID, request: UpdateExerciseRequest, ipAddress: String?): ContentExerciseDto {
        requireEditor(context)
        val current = repository.findExerciseAccessible(context.center.id, id) ?: throw ApiException.notFound("Упражнение не найдено")
        if (current.ownership != ContentOwnership.CENTER) throw ApiException.forbidden()
        val title = request.title?.required("Название", 160) ?: current.title
        val instruction = request.instructionText?.required("Инструкция", 1000) ?: current.instructionText
        val audio = request.instructionAudioAssetId?.uuidOrNull("Аудио") ?: current.instructionAudioAssetId
        validateMedia(context.center.id, audio, MediaType.AUDIO)
        val options = if (current.activityType != ActivityType.WHITEBOARD) request.options?.let { options(context.center.id, id, current.activityType, it) } ?: current.options else emptyList()
        val whiteboard = if (current.activityType == ActivityType.WHITEBOARD) request.whiteboardConfig?.let { whiteboardConfig(context.center.id, it) } ?: current.whiteboardConfig else null
        val game = if (current.activityType.isGame) request.gameConfig?.let { gameConfig(context.center.id, current.activityType, it) } ?: current.gameConfig else null
        validateDefinition(current.activityType, options, whiteboard, game)
        val updated = current.copy(title = title, instructionText = instruction, instructionAudioAssetId = audio, options = options, whiteboardConfig = whiteboard, gameConfig = game, updatedAt = clock.instant())
        if (!repository.updateExercise(updated)) throw ApiException.notFound("Упражнение не найдено")
        audit(context, "EXERCISE_UPDATED", "EXERCISE", id, ipAddress)
        return updated.toDto(repository.templateUsageCount(id))
    }

    suspend fun archiveExercise(context: CenterContext, id: UUID, restore: Boolean, ipAddress: String?): ContentExerciseDto {
        requireEditor(context)
        val current = repository.findExerciseAccessible(context.center.id, id) ?: throw ApiException.notFound("Упражнение не найдено")
        if (current.ownership != ContentOwnership.CENTER) throw ApiException.forbidden()
        if (!restore && repository.activeTemplateUsageCount(id) > 0) {
            throw ApiException.conflict("Упражнение используется в активных шаблонах. Сначала измените или архивируйте их.")
        }
        val updated = current.copy(status = if (restore) ContentStatus.ACTIVE else ContentStatus.ARCHIVED, updatedAt = clock.instant())
        repository.updateExercise(updated)
        audit(context, if (restore) "EXERCISE_RESTORED" else "EXERCISE_ARCHIVED", "EXERCISE", id, ipAddress)
        return updated.toDto(repository.templateUsageCount(id))
    }

    suspend fun duplicateExercise(context: CenterContext, id: UUID, ipAddress: String?): ContentExerciseDto {
        requireEditor(context)
        val source = repository.findExerciseAccessible(context.center.id, id) ?: throw ApiException.notFound("Упражнение не найдено")
        val now = clock.instant(); val copiedId = UUID.randomUUID()
        val copied = source.copy(id = copiedId, centerId = context.center.id, ownership = ContentOwnership.CENTER, title = "${source.title} — копия", createdAt = now, updatedAt = now,
            options = source.options.mapIndexed { index, option -> option.copy(id = UUID.randomUUID(), exerciseId = copiedId, sortOrder = index + 1) }, legacyKey = null)
        repository.insertExercise(copied)
        skills?.let { links -> links.exerciseSkills(listOf(source.id))[source.id]?.let { links.replaceExerciseSkills(copiedId, it) } }
        audit(context, "EXERCISE_DUPLICATED", "EXERCISE", copiedId, ipAddress)
        return copied.toDto(0)
    }

    suspend fun listTemplates(context: CenterContext, filter: LessonTemplateFilter): List<LessonTemplateDto> = buildList {
        for (template in repository.listTemplates(context.center.id, filter)) add(template.toDto(context.center.id))
    }
    suspend fun template(context: CenterContext, id: UUID): LessonTemplateDto =
        (repository.findTemplateAccessible(context.center.id, id) ?: throw ApiException.notFound("Шаблон занятия не найден")).toDto(context.center.id)

    suspend fun createTemplate(context: CenterContext, request: CreateLessonTemplateRequest, ipAddress: String?): LessonTemplateDto {
        requireEditor(context)
        val now = clock.instant(); val id = UUID.randomUUID(); val items = templateItems(context.center.id, id, request.items)
        val record = LessonTemplateRecord(id, context.center.id, ContentOwnership.CENTER, request.name.required("Название", 160), request.description?.optional(1000), ContentStatus.ACTIVE, now, now, items)
        repository.insertTemplate(record); audit(context, "LESSON_TEMPLATE_CREATED", "LESSON_TEMPLATE", id, ipAddress)
        return record.toDto(context.center.id)
    }

    suspend fun updateTemplate(context: CenterContext, id: UUID, request: UpdateLessonTemplateRequest, ipAddress: String?): LessonTemplateDto {
        requireEditor(context)
        val current = repository.findTemplateAccessible(context.center.id, id) ?: throw ApiException.notFound("Шаблон занятия не найден")
        if (current.ownership != ContentOwnership.CENTER) throw ApiException.forbidden()
        val itemIds = request.items?.let { validateTemplateExerciseIds(context.center.id, it) }
        val updated = current.copy(name = request.name?.required("Название",160) ?: current.name, description = request.description?.optional(1000) ?: current.description, updatedAt = clock.instant())
        if (!repository.updateTemplate(updated)) throw ApiException.notFound("Шаблон занятия не найден")
        if (itemIds != null && !repository.replaceTemplateItems(id, itemIds)) throw ApiException.notFound("Шаблон занятия не найден")
        audit(context, "LESSON_TEMPLATE_UPDATED", "LESSON_TEMPLATE", id, ipAddress)
        return (repository.findTemplateAccessible(context.center.id,id) ?: updated).toDto(context.center.id)
    }

    suspend fun replaceTemplateItems(context: CenterContext, id: UUID, items: List<LessonTemplateItemInput>, ipAddress: String?): LessonTemplateDto {
        requireEditor(context)
        val template = repository.findTemplateAccessible(context.center.id,id) ?: throw ApiException.notFound("Шаблон занятия не найден")
        if(template.ownership != ContentOwnership.CENTER) throw ApiException.forbidden()
        if(!repository.replaceTemplateItems(id,validateTemplateExerciseIds(context.center.id,items))) throw ApiException.notFound("Шаблон занятия не найден")
        audit(context,"LESSON_TEMPLATE_UPDATED","LESSON_TEMPLATE",id,ipAddress)
        return checkNotNull(repository.findTemplateAccessible(context.center.id,id)).toDto(context.center.id)
    }

    suspend fun archiveTemplate(context: CenterContext, id: UUID, restore: Boolean, ipAddress: String?): LessonTemplateDto {
        requireEditor(context); val current=repository.findTemplateAccessible(context.center.id,id) ?: throw ApiException.notFound("Шаблон занятия не найден")
        if(current.ownership != ContentOwnership.CENTER) throw ApiException.forbidden()
        val updated=current.copy(status=if(restore) ContentStatus.ACTIVE else ContentStatus.ARCHIVED,updatedAt=clock.instant())
        repository.updateTemplate(updated);audit(context,if(restore) "LESSON_TEMPLATE_RESTORED" else "LESSON_TEMPLATE_ARCHIVED","LESSON_TEMPLATE",id,ipAddress)
        return updated.toDto(context.center.id)
    }

    suspend fun duplicateTemplate(context: CenterContext,id:UUID,ipAddress:String?):LessonTemplateDto {
        requireEditor(context);val source=repository.findTemplateAccessible(context.center.id,id) ?: throw ApiException.notFound("Шаблон занятия не найден")
        val target=UUID.randomUUID();val now=clock.instant();val items=templateItems(context.center.id,target,source.items.map{LessonTemplateItemInput(it.exerciseId.toString())})
        val copied=source.copy(id=target,centerId=context.center.id,ownership=ContentOwnership.CENTER,name="${source.name} — копия",createdAt=now,updatedAt=now,items=items)
        repository.insertTemplate(copied);audit(context,"LESSON_TEMPLATE_DUPLICATED","LESSON_TEMPLATE",target,ipAddress);return copied.toDto(context.center.id)
    }

    suspend fun deviceTemplates(centerId: UUID): List<DeviceLessonTemplateDto> = repository.listTemplates(centerId, LessonTemplateFilter(status = ContentStatus.ACTIVE)).map {
        val exercises=it.items.sortedBy{item->item.position}.mapNotNull{item->repository.findExerciseAccessible(centerId,item.exerciseId)?.let { e -> item to e }}
            .map{(item,exercise)->kz.oyla.server.model.dto.DeviceTemplateExerciseDto(exercise.title,exercise.activityType.name,exercise.id.toString(),item.level ?: exercise.gameConfig?.level)}
        DeviceLessonTemplateDto(it.id.toString(),it.name,it.description,it.ownership,it.items.size,exercises,it.authorSpecialistId?.toString(),it.updatedAt.toString())
    }

    /** Every active exercise the specialist tablet may put into a lesson it builds itself. */
    suspend fun deviceGameCatalog(centerId: UUID): List<kz.oyla.server.model.dto.DeviceGameDto> =
        repository.listExercises(centerId, ContentExerciseFilter(status = ContentStatus.ACTIVE)).map {
            kz.oyla.server.model.dto.DeviceGameDto(it.id.toString(), it.title, it.activityType.name, it.ownership,
                it.gameConfig?.generate == true && GameGenerator.supports(it.activityType), it.gameConfig?.level)
        }

    /**
     * Snapshots for a lesson built on the tablet or for exercises inserted into a running lesson:
     * every item repeated `count` times; generated games are drawn afresh for every repeat, at `level` when given.
     */
    suspend fun snapshotItems(centerId: UUID, items: List<kz.oyla.server.model.dto.LessonPlanItemInput>, maxTotal: Int = MaxBuiltLessonItems): List<ExerciseSnapshot> {
        if (items.isEmpty()) throw ApiException.validation("Добавьте хотя бы одно упражнение")
        if (items.any { it.count !in 1..10 }) throw ApiException.validation("Одно упражнение можно повторить от 1 до 10 раз")
        if (items.any { level -> level.level != null && level.level !in 1..3 }) throw ApiException.validation("Уровень — от 1 до 3")
        if (items.sumOf { it.count } > maxTotal) throw ApiException.validation("В занятии может быть не больше $maxTotal заданий")
        return buildList { for (item in items) {
            val exercise = repository.findExerciseAccessible(centerId, item.exerciseId.uuidOrNull("Упражнение"))
                ?.takeIf { it.status == ContentStatus.ACTIVE } ?: throw ApiException.validation("Упражнение недоступно этому центру")
            repeat(item.count) { add(exercise.toSnapshot(item.level)) }
        } }
    }

    /** «Сохранить для центра» on the specialist tablet: the built lesson becomes a centre template. */
    suspend fun createDeviceTemplate(centerId: UUID, deviceId: UUID, request: kz.oyla.server.model.dto.SaveDeviceTemplateRequest): DeviceLessonTemplateDto {
        val now = clock.instant(); val id = UUID.randomUUID()
        val author = request.specialistId?.takeIf { it.isNotBlank() }?.let { deviceAuthor(centerId, it) }
        val record = LessonTemplateRecord(id, centerId, ContentOwnership.CENTER, request.name.required("Название", 160), null, ContentStatus.ACTIVE, now, now,
            deviceTemplateItems(centerId, id, request.items), author)
        repository.insertTemplate(record)
        tenants.recordAudit(AuditLogRecord(UUID.randomUUID(), centerId, AuditActorType.DEVICE, deviceId, "LESSON_TEMPLATE_CREATED", "LESSON_TEMPLATE", id, "{}", null, now))
        return deviceTemplates(centerId).first { it.id == id.toString() }
    }

    /** «Изменить» on the tablet: only a lesson its specialist saved there; Oyla's and the centre's own stay as they are. */
    suspend fun updateDeviceTemplate(centerId: UUID, deviceId: UUID, id: UUID, request: kz.oyla.server.model.dto.SaveDeviceTemplateRequest): DeviceLessonTemplateDto {
        val current = ownDeviceTemplate(centerId, id, request.specialistId)
        val items = deviceTemplateItems(centerId, id, request.items)
        val now = clock.instant()
        if (!repository.updateTemplate(current.copy(name = request.name.required("Название", 160), updatedAt = now))) throw ApiException.notFound("Шаблон занятия не найден")
        if (!repository.replaceTemplateItems(id, items.map { it.exerciseId }, items.map { it.level })) throw ApiException.notFound("Шаблон занятия не найден")
        tenants.recordAudit(AuditLogRecord(UUID.randomUUID(), centerId, AuditActorType.DEVICE, deviceId, "LESSON_TEMPLATE_UPDATED", "LESSON_TEMPLATE", id, "{}", null, now))
        return deviceTemplates(centerId).first { it.id == id.toString() }
    }

    /** «Удалить» on the tablet archives the lesson: past lessons keep their copy, a methodist can restore it on the web. */
    suspend fun archiveDeviceTemplate(centerId: UUID, deviceId: UUID, id: UUID, specialistId: String?) {
        val current = ownDeviceTemplate(centerId, id, specialistId)
        val now = clock.instant()
        repository.updateTemplate(current.copy(status = ContentStatus.ARCHIVED, updatedAt = now))
        tenants.recordAudit(AuditLogRecord(UUID.randomUUID(), centerId, AuditActorType.DEVICE, deviceId, "LESSON_TEMPLATE_ARCHIVED", "LESSON_TEMPLATE", id, "{}", null, now))
    }

    private suspend fun ownDeviceTemplate(centerId: UUID, id: UUID, specialistId: String?): LessonTemplateRecord {
        val current = repository.findTemplateAccessible(centerId, id)?.takeIf { it.status == ContentStatus.ACTIVE } ?: throw ApiException.notFound("Шаблон занятия не найден")
        val author = specialistId?.takeIf { it.isNotBlank() }?.uuidOrNull("Специалист")
        if (current.ownership != ContentOwnership.CENTER || current.centerId != centerId || current.authorSpecialistId == null || current.authorSpecialistId != author) {
            throw ApiException.conflict("Это занятие можно только скопировать: менять можно свои занятия")
        }
        return current
    }

    private suspend fun deviceAuthor(centerId: UUID, raw: String): UUID {
        val id = raw.uuidOrNull("Специалист")
        tenants.findSpecialist(centerId, id) ?: throw ApiException.specialistNotFound()
        return id
    }

    /** Repeats unfold into separate positions; a generated game keeps the level chosen on the tablet. */
    private suspend fun deviceTemplateItems(centerId: UUID, templateId: UUID, items: List<kz.oyla.server.model.dto.LessonPlanItemInput>): List<LessonTemplateItemRecord> {
        if (items.isEmpty()) throw ApiException.validation("Добавьте хотя бы одно упражнение")
        if (items.any { it.count !in 1..10 }) throw ApiException.validation("Одно упражнение можно повторить от 1 до 10 раз")
        if (items.any { it.level != null && it.level !in 1..3 }) throw ApiException.validation("Уровень — от 1 до 3")
        val inputs = items.flatMap { item -> List(item.count) { LessonTemplateItemInput(item.exerciseId) } }
        val levels = items.flatMap { item -> List(item.count) { item.level } }
        return templateItems(centerId, templateId, inputs).mapIndexed { index, record -> record.copy(level = levels[index]) }
    }

    /** Called before managed-session creation; all mutable definitions are copied here. */
    suspend fun snapshotTemplate(centerId: UUID, id: UUID): LessonTemplateSnapshot {
        val template=repository.findTemplateAccessible(centerId,id)?.takeIf { it.status==ContentStatus.ACTIVE } ?: throw ApiException.notFound("Шаблон занятия недоступен")
        if(template.items.isEmpty()) throw ApiException.validation("Шаблон должен содержать хотя бы одно упражнение")
        val exercises=buildList { for (item in template.items.sortedBy{it.position}) {
            val exercise=repository.findExerciseAccessible(centerId,item.exerciseId)?.takeIf { it.status==ContentStatus.ACTIVE } ?: throw ApiException.conflict("Шаблон содержит недоступное упражнение")
            add(exercise.toSnapshot(item.level))
        } }
        return LessonTemplateSnapshot(template.id,template.name,template.description,exercises)
    }

    suspend fun upload(context: CenterContext, type: MediaType, originalFilename: String, mimeType: String?, input: InputStream, ipAddress: String?): MediaAssetDto {
        requireEditor(context);val accepted=AllowedMedia[type]?.get(mimeType?.substringBefore(';')?.lowercase()) ?: throw ApiException.validation("Этот тип файла не поддерживается")
        val safeName=originalFilename.substringAfterLast('/').substringAfterLast('\\').take(255).ifBlank { "upload${accepted.extension}" }
        val buffered=BufferedInputStream(input);buffered.mark(32);val header=ByteArray(32);val read=buffered.read(header);buffered.reset()
        if(!matchesSignature(type,accepted.mime,header,read)) throw ApiException.validation("Содержимое файла не соответствует заявленному типу")
        val stored=try { storage.store(buffered,accepted.extension,accepted.maxBytes) } catch(_:MediaTooLargeException) { throw ApiException.validation("Файл превышает допустимый размер") }
        val asset=MediaAssetRecord(UUID.randomUUID(),context.center.id,ContentOwnership.CENTER,type,stored.storageKey,safeName,accepted.mime,stored.sizeBytes,clock.instant())
        try { repository.insertMedia(asset) } catch(exception:Exception) { storage.delete(stored.storageKey);throw exception }
        audit(context,"MEDIA_UPLOADED","MEDIA",asset.id,ipAddress);return asset.toDto()
    }

    suspend fun openMedia(centerId: UUID, id: UUID): Pair<MediaAssetRecord,InputStream> {
        val asset=repository.findMediaAccessible(centerId,id) ?: throw ApiException.notFound("Файл не найден")
        return asset to (storage.open(asset.storageKey) ?: throw ApiException.notFound("Файл не найден"))
    }

    private suspend fun newExercise(centerId:UUID,request:CreateExerciseRequest,now:java.time.Instant):ContentExerciseRecord {
        val id=UUID.randomUUID();val audio=request.instructionAudioAssetId?.uuidOrNull("Аудио");validateMedia(centerId,audio,MediaType.AUDIO)
        val options=if (request.activityType != ActivityType.WHITEBOARD) options(centerId,id,request.activityType,request.options) else emptyList()
        val whiteboard=if (request.activityType == ActivityType.WHITEBOARD) request.whiteboardConfig?.let { whiteboardConfig(centerId,it) } else null
        val game=if (request.activityType.isGame) gameConfig(centerId,request.activityType,request.gameConfig ?: GameExerciseConfigDto()) else null
        validateDefinition(request.activityType, options, whiteboard, game)
        return ContentExerciseRecord(id,centerId,ContentOwnership.CENTER,request.activityType,request.title.required("Название",160),request.instructionText.required("Инструкция",1000),audio,null,ContentStatus.ACTIVE,now,now,options,whiteboard,gameConfig=game)
    }
    private suspend fun options(centerId:UUID,exerciseId:UUID,type:ActivityType,values:List<ExerciseOptionInput>):List<ContentExerciseOptionRecord> {
        if(values.mapNotNull{it.id}.let{it.size != it.toSet().size}) throw ApiException.validation("Варианты не должны повторяться")
        if(values.size > MaxOptions) throw ApiException.validation("Не больше $MaxOptions вариантов")
        return buildList { values.forEachIndexed { index,value ->
            val image=value.imageAssetId?.uuidOrNull("Изображение");validateMedia(centerId,image,MediaType.IMAGE)
            // Correctness, groups and letter order are only meaningful for their own activity type.
            val correct = value.isCorrect && (type.isChoiceLike || type == ActivityType.POP)
            val group = value.groupKey?.trim()?.uppercase()?.takeIf { type == ActivityType.SORT }
            val sequence = value.sequenceIndex?.takeIf { type == ActivityType.WORD_BUILD }
            add(ContentExerciseOptionRecord(value.id?.uuidOrNull("Вариант") ?: UUID.randomUUID(),exerciseId,value.label?.optional(160),image,null,index+1,correct,group,sequence))
        } }
    }
    /** Type-specific rules; internal so tests can run them over the seeded SYSTEM content. */
    internal fun validateDefinition(type: ActivityType, options:List<ContentExerciseOptionRecord>, whiteboard: WhiteboardExerciseConfig?, game: GameExerciseConfig? = null) {
        fun requireContent() { if(options.any{it.label.isNullOrBlank() && it.imageAssetId==null && it.localImageAssetKey==null}) throw ApiException.validation("У варианта нужны название или изображение") }
        fun requireSingleCorrect(message: String) { if(options.count{it.isCorrect} != 1) throw ApiException.validation(message) }
        fun requirePicture(message: String) { if(game?.imageAssetKey.isNullOrBlank() && game?.imageAssetId == null) throw ApiException.validation(message) }
        if (game?.generate == true) { validateGenerated(type, options, game); return }
        if (type.isGeneratedOnly) throw ApiException.validation("Это упражнение составляется автоматически: включите генерацию и выберите уровень от 1 до 3")
        when(type) {
            ActivityType.SINGLE_CHOICE -> {
                if(options.size !in 2..6) throw ApiException.validation("SINGLE_CHOICE требует от 2 до 6 вариантов")
                if(options.count{it.isCorrect} != 1) throw ApiException.validation("Нужен ровно один правильный вариант")
                if(options.any{it.label.isNullOrBlank() && it.imageAssetId==null && it.localImageAssetKey==null}) throw ApiException.validation("У варианта нужны название или изображение")
            }
            ActivityType.ODD_ONE -> {
                if(options.size !in 3..6) throw ApiException.validation("«Что лишнее» требует от 3 до 6 вариантов")
                requireSingleCorrect("Отметьте ровно один лишний вариант"); requireContent()
            }
            ActivityType.REMEMBER -> {
                if(options.size !in 3..9) throw ApiException.validation("«Запомни и найди» требует от 3 до 9 вариантов")
                requireSingleCorrect("Отметьте ровно одну картинку для запоминания"); requireContent()
                val ms = game?.showTargetMs
                if(ms != null && ms !in 1000..10000) throw ApiException.validation("Время показа должно быть от 1000 до 10000 мс")
            }
            ActivityType.MEMORY -> {
                if(options.size !in 2..8) throw ApiException.validation("«Найди пару» требует от 2 до 8 карточек")
                requireContent()
            }
            ActivityType.SORT -> {
                if(options.size !in 2..8) throw ApiException.validation("«Разложи по группам» требует от 2 до 8 предметов")
                requireContent()
                if(options.any{it.groupKey != "A" && it.groupKey != "B"}) throw ApiException.validation("Каждый предмет должен относиться к группе A или B")
                if(options.none{it.groupKey=="A"} || options.none{it.groupKey=="B"}) throw ApiException.validation("В обеих группах должен быть хотя бы один предмет")
                val labels = game?.groupLabels.orEmpty()
                if(labels.size != 2 || labels.any{it.isBlank() || it.length > 16}) throw ApiException.validation("Нужны две подписи групп не длиннее 16 символов")
            }
            ActivityType.WORD_BUILD -> {
                if(options.size !in 2..10) throw ApiException.validation("«Собери слово» требует от 2 до 10 букв")
                if(options.any{it.label.isNullOrBlank() || it.label.length > 2}) throw ApiException.validation("Каждая плитка должна содержать букву (не больше 2 символов)")
                val sequence = options.mapNotNull{it.sequenceIndex}.sorted()
                if(sequence.size < 2 || sequence != (1..sequence.size).toList()) throw ApiException.validation("Порядок букв слова должен идти от 1 без пропусков и повторов")
                if(game?.imageAssetKey.isNullOrBlank() && game?.imageAssetId == null) throw ApiException.validation("Для слова нужна картинка")
            }
            ActivityType.POP -> {
                if(options.size !in 3..9) throw ApiException.validation("«Лопни шарики» требует от 3 до 9 шариков")
                requireContent()
                if(options.none{it.isCorrect}) throw ApiException.validation("Отметьте хотя бы один шарик, который нужно лопнуть")
                if(options.all{it.isCorrect}) throw ApiException.validation("Нужен хотя бы один шарик, который лопать не нужно")
            }
            ActivityType.SYLLABLES -> {
                if(options.isNotEmpty()) throw ApiException.validation("«Слоги» не использует варианты ответа")
                val syllables = game?.syllables.orEmpty()
                if(syllables.size !in 2..6 || syllables.any{it.isBlank() || it.length > 4}) throw ApiException.validation("Нужно от 2 до 6 слогов, каждый не длиннее 4 символов")
                requirePicture("Для слова нужна картинка")
            }
            ActivityType.SHADOW -> {
                if(options.size !in 2..5) throw ApiException.validation("«Найди тень» требует от 2 до 5 картинок")
                if(options.any{it.imageAssetId==null && it.localImageAssetKey.isNullOrBlank()}) throw ApiException.validation("У каждого варианта должна быть картинка")
            }
            ActivityType.COUNT -> {
                if(options.size !in 2..6) throw ApiException.validation("«Сколько?» требует от 2 до 6 вариантов")
                val numbers = options.map { option -> option.label?.takeIf { it.matches(CountLabelPattern) }?.toInt()?.takeIf { it in 1..10 } }
                if(numbers.any{it == null}) throw ApiException.validation("Каждый вариант должен быть числом от 1 до 10")
                if(numbers.distinct().size != numbers.size) throw ApiException.validation("Числа в вариантах не должны повторяться")
                requireSingleCorrect("Отметьте ровно один правильный ответ")
                val count = game?.countValue
                if(count == null || count !in 1..10) throw ApiException.validation("Укажите количество предметов от 1 до 10")
                if(numbers[options.indexOfFirst{it.isCorrect}] != count) throw ApiException.validation("Правильный ответ должен совпадать с количеством предметов")
                requirePicture("Нужна картинка предмета для счёта")
            }
            ActivityType.MAZE -> {
                if(options.isNotEmpty()) throw ApiException.validation("Лабиринт не использует варианты ответа")
                if(game?.mazeLayout !in GameExerciseConfig.MazeLayouts) throw ApiException.validation("Выберите форму лабиринта: wave, zigzag или spiral")
            }
            ActivityType.MATH, ActivityType.PAIRS, ActivityType.PARTS, ActivityType.TYPE_WORD, ActivityType.PHONETICS, ActivityType.LABEL_SCENE,
            ActivityType.BASKET, ActivityType.CATEGORY_HOUSE, ActivityType.MISSING, ActivityType.PARKING, ActivityType.ARROWS,
            ActivityType.HEIGHTS, ActivityType.CLOCK, ActivityType.SEQUENCE, ActivityType.DIRECTIONS, ActivityType.GRID_MATH,
            ActivityType.FIRST_SOUND, ActivityType.INSERT_LETTER, ActivityType.SPLIT_CHOICE, ActivityType.SPLIT_WORD, ActivityType.FIND_WORDS, ActivityType.SORT_LETTERS, ActivityType.SAY_WORD,
            ActivityType.TOWERS -> error("unreachable: generated only")
            ActivityType.WHITEBOARD -> {
                val config = whiteboard ?: throw ApiException.validation("Для WHITEBOARD нужны настройки доски")
                if (config.availableColors.size !in 4..6 || config.availableColors.distinct().size != config.availableColors.size) throw ApiException.validation("Палитра доски должна содержать от 4 до 6 разных цветов")
                if (config.defaultColor !in config.availableColors) throw ApiException.validation("Основной цвет должен быть в палитре")
                if (config.traceTemplate != null && config.traceTemplate !in WhiteboardExerciseConfig.TraceTemplates) throw ApiException.validation("Неизвестный шаблон доски")
                if (options.isNotEmpty()) throw ApiException.validation("WHITEBOARD не использует варианты ответа")
            }
        }
    }
    /**
     * `generate = true`: level 1..3, no hand-made options for the generated-only types, and the constraints must
     * let the generator build a variant (tried with several seeds so a rare dead end is caught too).
     */
    private fun validateGenerated(type: ActivityType, options: List<ContentExerciseOptionRecord>, game: GameExerciseConfig) {
        if (!GameGenerator.supports(type)) throw ApiException.validation("Для этого вида упражнения генерация недоступна")
        val level = game.level
        if (type.isGeneratedOnly && level == null) throw ApiException.validation("Выберите уровень сложности от 1 до 3")
        if (level != null && level !in 1..3) throw ApiException.validation("Уровень сложности должен быть от 1 до 3")
        if (type.isGeneratedOnly && options.isNotEmpty()) throw ApiException.validation("Варианты этого упражнения составляются автоматически")
        if (type == ActivityType.REMEMBER) { val ms = game.showTargetMs; if (ms != null && ms !in 1000..10000) throw ApiException.validation("Время показа должно быть от 1000 до 10000 мс") }
        repeat(GenerationChecks) { seed ->
            try { GameGenerator.generate(type, game, Random(seed)) }
            catch (error: GenerationException) { throw ApiException.validation(error.message ?: "Не удалось составить упражнение с такими условиями") }
        }
    }
    /** Keeps only the fields relevant to [type]; derived fields (imageUrl, targetOptionId) are never stored. */
    private suspend fun gameConfig(centerId: UUID, type: ActivityType, input: GameExerciseConfigDto): GameExerciseConfig {
        val specific = when(type) {
            ActivityType.SORT -> GameExerciseConfig(groupLabels = input.groupLabels.map { it.trim() })
            ActivityType.REMEMBER -> GameExerciseConfig(showTargetMs = input.showTargetMs, category = category(input.category, allowShapes = true))
            ActivityType.MAZE -> GameExerciseConfig(mazeLayout = input.mazeLayout?.trim()?.lowercase())
            ActivityType.WORD_BUILD -> pictureConfig(centerId, input)
            ActivityType.SYLLABLES -> pictureConfig(centerId, input).copy(syllables = input.syllables.map { it.trim() })
            ActivityType.COUNT -> pictureConfig(centerId, input).copy(countValue = input.countValue)
            ActivityType.ODD_ONE, ActivityType.MEMORY, ActivityType.SHADOW, ActivityType.LABEL_SCENE, ActivityType.CATEGORY_HOUSE, ActivityType.MISSING ->
                GameExerciseConfig(category = category(input.category))
            ActivityType.POP -> GameExerciseConfig(sound = input.sound?.trim()?.uppercase()?.ifEmpty { null })
            ActivityType.MATH -> pictureConfig(centerId, input).copy(mathOp = input.mathOp?.trim()?.ifEmpty { null }, operandA = input.operandA, operandB = input.operandB)
            ActivityType.PAIRS -> GameExerciseConfig(operandA = input.operandA, operandB = input.operandB)
            ActivityType.PARTS -> pictureConfig(centerId, input).copy(imageAssetId = null, category = category(input.category))
            ActivityType.TYPE_WORD -> pictureConfig(centerId, input).copy(word = word(input.word))
            ActivityType.PHONETICS -> pictureConfig(centerId, input).copy(imageAssetId = null, word = word(input.word))
            ActivityType.BASKET -> GameExerciseConfig(container = input.container?.trim()?.lowercase()?.ifEmpty { null },
                requirements = input.requirements.map { need -> BasketNeed(need.imageAssetKey.trim(), PicturePool.byKey(need.imageAssetKey.trim())?.word ?: need.label.trim(), need.count) })
            ActivityType.ARROWS -> GameExerciseConfig(gridSize = input.gridSize, startCell = input.startCell, blockedCells = input.blockedCells, diagonals = input.diagonals)
            ActivityType.GRID_MATH -> GameExerciseConfig(mathOp = input.mathOp?.trim()?.ifEmpty { null })
            ActivityType.FIRST_SOUND -> pictureConfig(centerId, input).copy(imageAssetId = null, groupLabels = letters(input.groupLabels))
            ActivityType.INSERT_LETTER -> GameExerciseConfig(groupLabels = letters(input.groupLabels), word = word(input.word), operandA = input.operandA)
            ActivityType.SPLIT_CHOICE, ActivityType.SPLIT_WORD -> GameExerciseConfig(word = word(input.word))
            ActivityType.FIND_WORDS -> GameExerciseConfig(sound = input.sound?.trim()?.uppercase()?.ifEmpty { null })
            ActivityType.SORT_LETTERS -> GameExerciseConfig(groupLabels = letters(input.groupLabels))
            ActivityType.SAY_WORD -> GameExerciseConfig(sound = input.sound?.trim()?.uppercase()?.ifEmpty { null }, operandA = input.operandA)
            // Only the level is configurable for these.
            ActivityType.HEIGHTS, ActivityType.CLOCK, ActivityType.SEQUENCE, ActivityType.DIRECTIONS,
            ActivityType.TOWERS, ActivityType.PARKING, ActivityType.SINGLE_CHOICE, ActivityType.WHITEBOARD -> GameExerciseConfig()
        }
        return specific.copy(generate = input.generate, level = input.level)
    }
    /** A picture category key (or its Russian label), normalised to the key; REMEMBER also accepts "shape". */
    private fun category(value: String?, allowShapes: Boolean = false): String? {
        val trimmed = value?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (allowShapes && trimmed.equals(GameGenerator.ShapeCategory, ignoreCase = true)) return GameGenerator.ShapeCategory
        return PicturePool.categoryKeyFor(trimmed) ?: throw ApiException.validation("Неизвестная категория картинок")
    }
    private fun letters(values: List<String>): List<String> = values.map { it.trim().uppercase() }
    private fun word(value: String?): String? = value?.trim()?.uppercase()?.takeIf { it.isNotEmpty() }
    /** WORD_BUILD, SYLLABLES and COUNT picture: an APK asset key or an uploaded IMAGE of this center. */
    private suspend fun pictureConfig(centerId: UUID, input: GameExerciseConfigDto): GameExerciseConfig {
        val image = input.imageAssetId?.takeIf { it.isNotBlank() }?.uuidOrNull("Изображение")
        validateMedia(centerId, image, MediaType.IMAGE)
        val key = input.imageAssetKey?.trim()?.takeIf { it.isNotEmpty() }
        if (key != null && (key.length > 120 || !key.matches(AssetKeyPattern))) throw ApiException.validation("Некорректный ключ картинки")
        return GameExerciseConfig(imageAssetKey = key, imageAssetId = image?.toString())
    }
    private suspend fun whiteboardConfig(centerId: UUID, input: WhiteboardExerciseConfigDto): WhiteboardExerciseConfig {
        val background = input.backgroundAssetId?.uuidOrNull("Фон")
        validateMedia(centerId, background, MediaType.IMAGE)
        val template = input.traceTemplate?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
        return WhiteboardExerciseConfig(background?.toString(), null, input.childDrawingInitiallyEnabled, input.availableColors, input.defaultColor, input.defaultBrushSize, input.allowEraser, input.allowClear, template)
    }
    private suspend fun templateItems(centerId:UUID,templateId:UUID,values:List<LessonTemplateItemInput>):List<LessonTemplateItemRecord> =
        validateTemplateExerciseIds(centerId,values).mapIndexed { index,id -> LessonTemplateItemRecord(UUID.randomUUID(),templateId,id,index+1) }
    private suspend fun validateTemplateExerciseIds(centerId:UUID,values:List<LessonTemplateItemInput>):List<UUID> {
        if(values.size !in 1..30) throw ApiException.validation("Шаблон должен содержать от 1 до 30 упражнений")
        return buildList { for (input in values) {
            val id=input.exerciseId.uuidOrNull("Упражнение")
            val exercise=repository.findExerciseAccessible(centerId,id) ?: throw ApiException.validation("Упражнение недоступно этому центру")
            if(exercise.status != ContentStatus.ACTIVE) throw ApiException.validation("Архивное упражнение нельзя добавить в шаблон")
            add(id)
        } }
    }
    private suspend fun validateMedia(centerId:UUID,id:UUID?,type:MediaType) { if(id != null && repository.findMediaAccessible(centerId,id,type)==null) throw ApiException.validation("Медиафайл недоступен") }
    private fun requireEditor(context:CenterContext) { if(context.membership.role !in setOf(MembershipRole.OWNER,MembershipRole.ADMIN,MembershipRole.METHODIST)) throw ApiException.forbidden() }
    private suspend fun audit(context:CenterContext,action:String,entity:String,id:UUID,ip:String?) { tenants.recordAudit(AuditLogRecord(UUID.randomUUID(),context.center.id,AuditActorType.USER,context.user.id,action,entity,id,"{}",ip,clock.instant())) }

    private fun ContentExerciseRecord.toDto(usage:Int)=ContentExerciseDto(id.toString(),ownership,activityType,title,instructionText,instructionAudioAssetId?.toString(),instructionAudioAssetId?.url(),localAudioAssetKey,status,
        options.sortedBy{it.sortOrder}.map { option -> ExerciseOptionContentDto(option.id.toString(),option.label,option.imageAssetId?.toString(),option.imageAssetId?.url(),option.localImageAssetKey,option.sortOrder,option.isCorrect,option.groupKey,option.sequenceIndex) },whiteboardConfig?.toDto(),usage,createdAt.toString(),updatedAt.toString(),gameConfig?.toDto())
    private suspend fun LessonTemplateRecord.toDto(centerId:UUID):LessonTemplateDto {
        val itemDtos = buildList { for (item in items.sortedBy { it.position }) {
            val exercise=repository.findExerciseAccessible(centerId,item.exerciseId)
            add(LessonTemplateItemDto(item.id.toString(),item.exerciseId.toString(),item.position,exercise?.title,exercise?.activityType))
        } }
        return LessonTemplateDto(id.toString(),ownership,name,description,status,items.size,itemDtos,createdAt.toString(),updatedAt.toString())
    }
    private fun MediaAssetRecord.toDto()=MediaAssetDto(id.toString(),ownership,type,originalFilename,mimeType,sizeBytes,id.url(),createdAt.toString())
    /** `generate = true` content gets a fresh random variant; everything else is copied as stored. */
    private fun ContentExerciseRecord.toSnapshot(level: Int? = null): ExerciseSnapshot {
        val stored = gameConfig
        if (stored == null || !stored.generate || !GameGenerator.supports(activityType)) return copiedSnapshot()
        val game = if (level != null) stored.copy(level = level) else stored
        val generated = try { GameGenerator.generate(activityType, game, random) }
            catch (error: GenerationException) { throw ApiException.conflict("Не удалось составить упражнение «$title»: ${error.message}") }
        return ExerciseSnapshot(id.toString(), activityType, title, GameTexts.instruction(activityType, instructionText, generated.gameConfig), instructionAudioAssetId?.toString(), instructionAudioAssetId?.url(), localAudioAssetKey,
            generated.options, generated.correctOptionId?.takeIf { activityType.isChoiceLike }, null,
            generated.gameConfig.copy(imageUrl = generated.gameConfig.imageAssetId?.let { "/api/v1/media/$it" }, targetOptionId = null))
    }
    private fun ContentExerciseRecord.copiedSnapshot()=ExerciseSnapshot(id.toString(),activityType,title,instructionText,instructionAudioAssetId?.toString(),instructionAudioAssetId?.url(),localAudioAssetKey,
        options.sortedBy{it.sortOrder}.map { ExerciseSnapshotOption(it.id.toString(),it.label,it.imageAssetId?.toString(),it.imageAssetId?.url(),it.localImageAssetKey,it.sortOrder,it.groupKey,it.sequenceIndex,it.isCorrect.takeIf { activityType == ActivityType.POP }) },
        options.singleOrNull{it.isCorrect}?.id?.toString()?.takeIf { activityType.isChoiceLike },whiteboardConfig?.copy(backgroundUrl = whiteboardConfig.backgroundAssetId?.let { "/api/v1/media/$it" }),
        gameConfig?.copy(imageUrl = gameConfig.imageAssetId?.let { "/api/v1/media/$it" }, targetOptionId = null))
    private fun GameExerciseConfig.toDto() = GameExerciseConfigDto(groupLabels, showTargetMs, mazeLayout, imageAssetKey, imageAssetId, imageAssetId?.let { "/api/v1/media/$it" }, syllables = syllables, countValue = countValue,
        generate = generate, level = level, mathOp = mathOp, operandA = operandA, operandB = operandB, word = word, category = category, categoryLabel = categoryLabel ?: PicturePool.categoryLabel(category),
        requirements = requirements.map { BasketNeedDto(it.imageAssetKey, it.label, it.count) }, container = container, gridSize = gridSize, startCell = startCell,
        blockedCells = blockedCells, diagonals = diagonals, sound = sound)
    private fun WhiteboardExerciseConfig.toDto() = WhiteboardExerciseConfigDto(backgroundAssetId, backgroundAssetId?.let { "/api/v1/media/$it" }, childDrawingInitiallyEnabled, availableColors, defaultColor, defaultBrushSize, allowEraser, allowClear, traceTemplate)
    private fun UUID.url()="/api/v1/media/$this"
    private fun String.required(label:String,max:Int):String=trim().takeIf{it.isNotEmpty() && it.length<=max} ?: throw ApiException.validation("$label обязательно и не длиннее $max символов")
    private fun String.optional(max:Int):String?=trim().takeIf{it.isNotEmpty()}?.takeIf{it.length<=max} ?: if(trim().isEmpty()) null else throw ApiException.validation("Поле не длиннее $max символов")
    private fun String.uuidOrNull(label:String):UUID=runCatching{UUID.fromString(this)}.getOrElse{throw ApiException.validation("Некорректный идентификатор: $label")}

    private data class AcceptedMedia(val mime:String,val extension:String,val maxBytes:Long)
    private fun matchesSignature(type: MediaType, mime: String, bytes: ByteArray, count: Int): Boolean {
        fun starts(vararg expected: Int): Boolean = count >= expected.size && expected.indices.all { index ->
            (bytes[index].toInt() and 0xff) == expected[index]
        }
        fun hasFrameSync(mask: Int, expected: Int): Boolean = count >= 2 &&
            (bytes[0].toInt() and 0xff) == 0xff && (bytes[1].toInt() and mask) == expected
        return when (type) {
            MediaType.IMAGE -> when (mime) {
                "image/jpeg" -> starts(0xff, 0xd8, 0xff)
                "image/png" -> starts(0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a)
                "image/webp" -> starts(0x52, 0x49, 0x46, 0x46) && count >= 12 && String(bytes, 8, 4) == "WEBP"
                else -> false
            }
            MediaType.AUDIO -> when (mime) {
                "audio/mpeg" -> starts(0x49, 0x44, 0x33) || hasFrameSync(0xe0, 0xe0)
                "audio/mp4" -> count >= 12 && String(bytes, 4, 4) == "ftyp"
                "audio/aac" -> hasFrameSync(0xf6, 0xf0)
                "audio/ogg" -> starts(0x4f, 0x67, 0x67, 0x53)
                "audio/wav" -> starts(0x52, 0x49, 0x46, 0x46) && count >= 12 && String(bytes, 8, 4) == "WAVE"
                else -> false
            }
        }
    }
    private companion object {
        const val MaxOptions = 10
        const val GenerationChecks = 8
        val AssetKeyPattern = Regex("[a-z0-9_]+")
        val CountLabelPattern = Regex("[0-9]{1,2}")
        val AllowedMedia = mapOf(
            MediaType.IMAGE to mapOf(
                "image/jpeg" to AcceptedMedia("image/jpeg", ".jpg", 5L * 1024 * 1024),
                "image/png" to AcceptedMedia("image/png", ".png", 5L * 1024 * 1024),
                "image/webp" to AcceptedMedia("image/webp", ".webp", 5L * 1024 * 1024)
            ),
            MediaType.AUDIO to mapOf(
                "audio/mpeg" to AcceptedMedia("audio/mpeg", ".mp3", 10L * 1024 * 1024),
                "audio/mp4" to AcceptedMedia("audio/mp4", ".m4a", 10L * 1024 * 1024),
                "audio/aac" to AcceptedMedia("audio/aac", ".aac", 10L * 1024 * 1024),
                "audio/ogg" to AcceptedMedia("audio/ogg", ".ogg", 10L * 1024 * 1024),
                "audio/wav" to AcceptedMedia("audio/wav", ".wav", 10L * 1024 * 1024)
            )
        )
    }
}

/** A lesson built on the tablet starts with at most this many exercises. */
const val MaxBuiltLessonItems = 40
/** Exercises inserted while the lesson runs may grow it up to this size. */
const val MaxLessonPlanItems = 100
