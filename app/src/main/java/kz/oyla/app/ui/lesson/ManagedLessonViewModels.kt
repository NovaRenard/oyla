package kz.oyla.app.ui.lesson

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kz.oyla.app.data.remote.DeviceAuthGateway
import kz.oyla.app.data.remote.NetworkResult
import kz.oyla.app.data.remote.dto.AvailableChildDevice
import kz.oyla.app.data.remote.dto.ChildLessonAssignmentResponse
import kz.oyla.app.data.remote.dto.CreateDeviceLessonRequest
import kz.oyla.app.data.remote.dto.DeviceCatalogChild
import kz.oyla.app.data.remote.dto.DeviceCatalogSpecialist
import kz.oyla.app.data.remote.dto.DeviceLessonResponse
import kz.oyla.app.data.remote.dto.DeviceLessonTemplate
import kz.oyla.app.data.remote.dto.DeviceGame
import kz.oyla.app.data.remote.dto.ChildLastLesson
import kz.oyla.app.data.remote.dto.GoalPlan
import kz.oyla.app.data.remote.dto.LessonPlanItemInput
import kz.oyla.app.data.remote.dto.SaveDeviceTemplateRequest
import kz.oyla.app.data.session.SessionRepository
import kz.oyla.app.data.local.LastSpecialistStorage

enum class LessonTab { READY, BUILD }

/** The specialist's screens: «Дом Ойлы», who plays today, all children, one child's profile with a petal opened and past lessons, the lesson's games, the list to add from and the packs. */
enum class HubPane { START, WHO, HOME, CHILD, SECTION, LESSONS, BUILD, GAMES, PACKS }

/** Quick filters of the children list on the specialist's home. */
enum class ChildFilter { ALL, GOALS, UNSCORED, IDLE }

/** Packs filter: all, saved by this specialist, saved for this child's name, the centre's, Oyla's. */
enum class PackFilter { ALL, MINE, CENTER, OYLA }

private val KazakhLetters = mapOf('ә' to 'а', 'і' to 'и', 'ң' to 'н', 'ғ' to 'г', 'ү' to 'у', 'ұ' to 'у', 'қ' to 'к', 'ө' to 'о', 'һ' to 'х', 'ё' to 'е')
private fun nameKey(text: String) = text.lowercase().map { KazakhLetters[it] ?: it }.joinToString("")

/** Children whose name matches every word typed, in any order; «Айгерим» also finds «Әйгерім». */
internal fun List<DeviceCatalogChild>.named(query: String): List<DeviceCatalogChild> {
    val words = nameKey(query).split(' ').filter { it.isNotBlank() }
    if (words.isEmpty()) return this
    return filter { c -> val name = nameKey("${c.firstName} ${c.lastName.orEmpty()}"); words.all { it in name } }
}

/** One line of the lesson the specialist builds: an exercise repeated [count] times at [level]. */
data class BuiltItem(val game: DeviceGame, val count: Int = 1, val level: Int? = game.level)

/** Games the app put into the lesson; [note] says where they come from. With [keepsName] the name stays after changes by hand. */
data class OfferedLesson(val items: List<BuiltItem>, val name: String, val note: String? = null, val keepsName: Boolean = false)

data class ManagedLessonLaunchState(
    val tab: LessonTab = LessonTab.READY,
    /** Empty on servers without the lesson builder: «Собрать своё» is then hidden. */
    val games: List<DeviceGame> = emptyList(),
    val lastLessons: Map<String, ChildLastLesson> = emptyMap(),
    val queue: List<BuiltItem> = emptyList(),
    /** Name of the ready lesson the queue was copied from, if any. */
    val queueBase: String? = null,
    /** Set when the queue came from «Собрать под цели»: the lesson keeps that name. */
    val queueName: String? = null,
    /** What the app itself last put into the builder (games for the goals, a past lesson). */
    val offered: OfferedLesson? = null,
    /** Goal plans by child id; a child without an entry has not been loaded or the server has no skill map. */
    val goalPlans: Map<String, GoalPlan> = emptyMap(),
    val childQuery: String = "",
    val savedMessage: String? = null,
    val children: List<DeviceCatalogChild> = emptyList(),
    val specialists: List<DeviceCatalogSpecialist> = emptyList(),
    val childDevices: List<AvailableChildDevice> = emptyList(),
    val templates: List<DeviceLessonTemplate> = emptyList(),
    val specialistId: String? = null,
    val childId: String? = null,
    val childDeviceId: String? = null,
    val lessonTemplateId: String? = null,
    val isLoading: Boolean = false,
    val catalogLoading: Boolean = false,
    val catalogLoaded: Boolean = false,
    val devicesLoaded: Boolean = false,
    val errorMessage: String? = null,
    val createdLesson: DeviceLessonResponse? = null,
    val recoveredLesson: DeviceLessonResponse? = null,
    val pane: HubPane = HubPane.START,
    /** Where «Назад» leads from the builder and the packs: the screen the lesson was started from. */
    val lessonBack: HubPane = HubPane.CHILD,
    val childFilter: ChildFilter = ChildFilter.ALL,
    /** The app is looking for games to offer. */
    val offering: Boolean = false,
    /** The line of the lesson opened for settings, and the one a new game is being chosen for. */
    val openGame: Int? = null,
    val swapGame: Int? = null,
    val gamesTab: GamesTab = GamesTab.ALL,
    /** A pack chosen on the first screen, before the child. */
    val packForLesson: String? = null,
    /** Mini flowers by child id; empty on servers without the skill map. */
    val flowers: Map<String, kz.oyla.app.data.remote.dto.ChildFlower> = emptyMap(),
    /** Full skill maps by child id, loaded when a child is picked. */
    val profiles: Map<String, kz.oyla.app.data.remote.dto.ChildSkillProfile> = emptyMap(),
    val profileLoading: Boolean = false,
    /** The petal opened in the profile (domain code) and its subsection; the first suitable one when null. */
    val openDomain: String? = null,
    val openSubsection: String? = null,
    /** Marks and goals changed in the profile and not saved yet. */
    val draft: SkillDraft = SkillDraft(),
    val savingSkills: Boolean = false,
    /** «Сохранить отметки?» is on the screen. */
    val askToSave: Boolean = false,
    /** «Сохранено сегодня, …» after a save in the open section. */
    val skillsSaved: String? = null,
    /** Past lessons by child id; no entry while loading and on servers without the history. */
    val lessons: Map<String, List<kz.oyla.app.data.remote.dto.ChildLesson>> = emptyMap(),
    val openLesson: String? = null,
    val tabletOnly: Boolean = false,
    val packFilter: PackFilter = PackFilter.ALL,
    /** The specialist's own pack being changed in the builder: saving updates it instead of making a new one. */
    val editingTemplateId: String? = null
) {
    /** The cabinet and the builder need a child; the packs can also be looked through without one. */
    val shownPane: HubPane get() = if (child == null && pane in setOf(HubPane.CHILD, HubPane.SECTION, HubPane.LESSONS, HubPane.BUILD, HubPane.GAMES)) HubPane.HOME else pane
    val backPane: HubPane? get() = when (shownPane) {
        HubPane.START -> null
        HubPane.WHO -> if (packForLesson != null) HubPane.PACKS else HubPane.START
        HubPane.HOME -> HubPane.START
        HubPane.CHILD -> HubPane.HOME
        HubPane.SECTION, HubPane.LESSONS -> HubPane.CHILD
        HubPane.BUILD -> lessonBack
        HubPane.GAMES -> HubPane.BUILD
        // Without the game catalog there is no lesson screen behind the packs.
        HubPane.PACKS -> if (child != null && builderAvailable) HubPane.BUILD else lessonBack
    }
    /** Those who played last come first, then the others by name. */
    val recentChildren: List<DeviceCatalogChild> get() = children
        .sortedWith(compareByDescending<DeviceCatalogChild> { lastLessons[it.id]?.startedAt.orEmpty() }.thenBy { "${it.firstName} ${it.lastName.orEmpty()}".lowercase() })
    val profile get() = childId?.let(profiles::get)
    val flower get() = childId?.let(flowers::get)
    val childLessons get() = childId?.let(lessons::get)
    /** Goals of the saved profile, in the map's order. */
    val goals: List<kz.oyla.app.data.remote.dto.ChildSkill> get() = profile?.allSkills().orEmpty().filter { it.isGoal }
    val section get() = profile?.categories?.firstOrNull { it.code == openDomain }
    /** Skill id → domain code, from the chosen child's map (the same map for every child). */
    val skillDomains: Map<String, String> get() = (profile ?: profiles.values.firstOrNull())?.categories
        ?.flatMap { c -> c.skills.map { it.id to c.code } }?.toMap().orEmpty()
    val editingTemplate get() = editingTemplateId?.let { id -> templates.firstOrNull { it.id == id } }
    fun isMine(template: DeviceLessonTemplate) = template.authorSpecialistId != null && template.authorSpecialistId == specialistId
    val visibleTemplates: List<DeviceLessonTemplate> get() = templates.filter { t ->
        when (packFilter) {
            PackFilter.ALL -> true
            PackFilter.MINE -> isMine(t)
            PackFilter.CENTER -> t.ownership == "CENTER" && !isMine(t)
            PackFilter.OYLA -> t.ownership == "SYSTEM"
        }
    }.sortedWith(compareByDescending<DeviceLessonTemplate> { isMine(it) }.thenByDescending { it.ownership == "CENTER" }.thenBy { it.name })
    val specialist get() = specialists.firstOrNull { it.id == specialistId }
    val child get() = children.firstOrNull { it.id == childId }
    val childDevice get() = childDevices.firstOrNull { it.id == childDeviceId }
    val template get() = templates.firstOrNull { it.id == lessonTemplateId }
    /** A pack with games this tablet does not know: it is played as it is. */
    val wholePack get() = template?.takeIf { tab == LessonTab.READY && queue.isEmpty() }
    val builderAvailable get() = games.isNotEmpty()
    val queueTotal get() = queue.sumOf { it.count }
    val visibleChildren: List<DeviceCatalogChild> get() {
        val weekAgo = java.time.LocalDate.now().minusDays(7)
        return recentChildren.named(childQuery).filter { c ->
            when (childFilter) {
                ChildFilter.ALL -> true
                ChildFilter.GOALS -> (flowers[c.id]?.goals ?: 0) > 0
                ChildFilter.UNSCORED -> (flowers[c.id]?.scored ?: 0) == 0
                ChildFilter.IDLE -> lastLessons[c.id]?.startedAt?.let { runCatching { java.time.LocalDate.parse(it.take(10)).isBefore(weekAgo) }.getOrDefault(true) } ?: true
            }
        }
    }
    fun childCount(filter: ChildFilter) = copy(childFilter = filter, childQuery = "").visibleChildren.size
    val goalPlan get() = childId?.let(goalPlans::get)?.takeIf { it.goals.isNotEmpty() }
    /** The plan can fill the builder only with exercises this tablet knows from the game catalog. */
    val goalItems get() = goalPlan?.items.orEmpty().mapNotNull { item -> games.firstOrNull { it.id == item.exerciseId }?.let { BuiltItem(it, item.count, item.level ?: it.level) } }
    /** The offered games while nobody has touched them. */
    val untouchedOffer get() = offered?.takeIf { queue.isNotEmpty() && queue == it.items }
    val builtLessonName get() = queueName ?: untouchedOffer?.name ?: queueBase?.let { "$it — изменённое" } ?: "Своё занятие"
    /** A ready lesson can be opened in the builder only when the server tells which exercises it holds. */
    val canEditTemplate get() = builderAvailable && template?.exercises?.isNotEmpty() == true && template?.exercises?.all { it.exerciseId != null } == true
}

class ManagedLessonLaunchViewModel(
    private val gateway: DeviceAuthGateway,
    private val deviceToken: String,
    private val sessions: SessionRepository,
    private val lastSpecialists: LastSpecialistStorage
) : ViewModel() {
    private val _uiState = MutableStateFlow(ManagedLessonLaunchState())
    val uiState = _uiState.asStateFlow()

    // Own guard: restoreCurrentLesson() runs at the same moment and must not swallow the catalog load.
    private var catalogJob: Job? = null

    fun loadCatalog(force: Boolean = false) {
        if (catalogJob?.isActive == true || (!force && _uiState.value.children.isNotEmpty() && _uiState.value.specialists.isNotEmpty() && _uiState.value.templates.isNotEmpty())) return
        _uiState.value = _uiState.value.copy(errorMessage = null, catalogLoading = true)
        catalogJob = viewModelScope.launch {
            val children = gateway.children(deviceToken)
            val specialists = gateway.specialists(deviceToken)
            val templates = gateway.lessonTemplates(deviceToken)
            // Optional: older servers answer 404 and the tablet keeps the ready lessons only.
            val games = (gateway.gameCatalog(deviceToken) as? NetworkResult.Success)?.data.orEmpty()
            val last = (gateway.childrenLastLessons(deviceToken) as? NetworkResult.Success)?.data.orEmpty()
            val flowers = (gateway.childrenFlowers(deviceToken) as? NetworkResult.Success)?.data.orEmpty()
            if (children is NetworkResult.Success && specialists is NetworkResult.Success && templates is NetworkResult.Success) {
                val lastSpecialist = lastSpecialists.getLastSpecialistId()
                _uiState.value = _uiState.value.copy(
                    children = children.data,
                    specialists = specialists.data,
                    templates = templates.data,
                    games = games,
                    lastLessons = last.associateBy { it.childId },
                    flowers = flowers.associateBy { it.childId },
                    tab = if (games.isEmpty()) LessonTab.READY else _uiState.value.tab,
                    specialistId = _uiState.value.specialistId
                        ?: lastSpecialist?.takeIf { id -> specialists.data.any { it.id == id } }
                        ?: specialists.data.singleOrNull()?.id,
                    childId = _uiState.value.childId ?: children.data.singleOrNull()?.id,
                    lessonTemplateId = _uiState.value.lessonTemplateId?.takeIf { id -> templates.data.any { it.id == id } },
                    catalogLoading = false, catalogLoaded = true
                )
                // After the state above is published, so a fast answer is not overwritten by it.
                _uiState.value.childId?.let { loadGoalPlan(it); loadProfile(it); loadLessons(it) }
            } else _uiState.value = _uiState.value.copy(catalogLoading = false, errorMessage = errorMessage(children, specialists, templates))
        }
    }

    fun selectSpecialist(id: String) {
        _uiState.value = _uiState.value.copy(specialistId = id, errorMessage = null)
        viewModelScope.launch { lastSpecialists.saveLastSpecialistId(id) }
    }
    fun selectChild(id: String) {
        val same = _uiState.value.childId == id
        shownPetals.remove(id)
        _uiState.value = _uiState.value.copy(childId = id, childQuery = "", errorMessage = null, pane = HubPane.CHILD, lessonBack = HubPane.CHILD,
            openDomain = null, openSubsection = null, draft = SkillDraft(), askToSave = false, skillsSaved = null, openLesson = null,
            openGame = null, swapGame = null,
            queue = if (same) _uiState.value.queue else emptyList(), queueBase = if (same) _uiState.value.queueBase else null,
            queueName = if (same) _uiState.value.queueName else null, editingTemplateId = if (same) _uiState.value.editingTemplateId else null)
        loadGoalPlan(id); loadProfile(id); loadLessons(id)
    }

    /** From «Кто сегодня играет?»: the child is chosen, and the games are already there. */
    fun pickForLesson(id: String) {
        val pack = _uiState.value.packForLesson
        selectChild(id)
        when {
            // Older servers do not tell the tablet about single games.
            _uiState.value.catalogLoaded && !_uiState.value.builderAvailable ->
                if (pack != null) takeWhole(pack) else _uiState.value = _uiState.value.copy(pane = HubPane.PACKS, tab = LessonTab.READY, savedMessage = null)
            pack != null -> takePack(pack)
            _uiState.value.queue.isEmpty() || _uiState.value.untouchedOffer != null -> offerLesson(id)
            else -> showLesson()
        }
        _uiState.value = _uiState.value.copy(lessonBack = HubPane.WHO)
    }
    /** «Наборы игр» from the first screen: the pack first, then who plays. */
    fun browsePacks() {
        offerJob?.cancel()
        _uiState.value = _uiState.value.copy(childId = null, pane = HubPane.PACKS, lessonBack = HubPane.START, packForLesson = null, lessonTemplateId = null, errorMessage = null, savedMessage = null)
        clearQueue()
    }

    private var offerJob: Job? = null

    /** Opens the lesson and fills it as soon as the goals and the past lessons are known, unless a game was added meanwhile. */
    private fun offerLesson(childId: String) {
        clearQueue()
        showLesson()
        _uiState.value = _uiState.value.copy(offering = true)
        offerJob = viewModelScope.launch {
            catalogJob?.join(); goalPlanJob?.join(); lessonsJob?.join()
            val state = _uiState.value
            if (state.childId != childId) return@launch
            _uiState.value = state.copy(offering = false)
            if (state.queue.isEmpty() && state.wholePack == null) state.offer()?.let(::put)
        }
    }
    private fun showLesson() {
        _uiState.value = _uiState.value.copy(pane = HubPane.BUILD, openGame = null, swapGame = null, errorMessage = null, savedMessage = null)
    }
    private fun put(offer: OfferedLesson) {
        _uiState.value = _uiState.value.copy(queue = offer.items, offered = offer, queueName = offer.name.takeIf { offer.keepsName },
            queueBase = offer.name.takeUnless { offer.keepsName || it == "Своё занятие" }, editingTemplateId = null, offering = false, tab = LessonTab.BUILD)
    }

    private var profileJob: Job? = null

    /** The child's skill map, fresh each time they are picked (marks change after every lesson). */
    private fun loadProfile(childId: String) {
        profileJob?.cancel()
        _uiState.value = _uiState.value.copy(profileLoading = true)
        profileJob = viewModelScope.launch {
            val profile = (gateway.childSkills(deviceToken, childId) as? NetworkResult.Success)?.data
            _uiState.value = _uiState.value.copy(profileLoading = false,
                profiles = if (profile == null) _uiState.value.profiles else _uiState.value.profiles + (childId to profile))
        }
    }

    /** After a lesson the child's flower and map have changed. */
    fun refreshSkills() {
        viewModelScope.launch {
            (gateway.childrenFlowers(deviceToken) as? NetworkResult.Success)?.data?.let { list ->
                _uiState.value = _uiState.value.copy(flowers = list.associateBy { it.childId })
            }
        }
        _uiState.value.childId?.let { loadProfile(it); loadLessons(it) }
    }

    private var lessonsJob: Job? = null

    /** Petals as last drawn, by child id: the flower unfolds when a child is opened and only grows on the way back from a section. */
    val shownPetals = mutableMapOf<String, List<Float>>()

    private fun loadLessons(childId: String) {
        lessonsJob?.cancel()
        lessonsJob = viewModelScope.launch {
            val lessons = (gateway.childLessons(deviceToken, childId) as? NetworkResult.Success)?.data ?: return@launch
            _uiState.value = _uiState.value.copy(lessons = _uiState.value.lessons + (childId to lessons))
        }
    }

    /** A petal (or a goal, then its subsection) opened from the profile. */
    fun openSection(domain: String, subsection: String? = null) {
        val list = _uiState.value.profile?.categories?.firstOrNull { it.code == domain }?.let { subsections(it, tabletOnly = false) }.orEmpty()
        _uiState.value = _uiState.value.copy(pane = HubPane.SECTION, openDomain = domain, openSubsection = subsection ?: startSubsection(list), tabletOnly = false,
            draft = SkillDraft(), skillsSaved = null, errorMessage = null)
    }
    fun openSubsection(name: String) { _uiState.value = _uiState.value.copy(openSubsection = name) }

    fun tapSeed(skill: kz.oyla.app.data.remote.dto.ChildSkill, seed: Int) = editDraft { it.tapSeed(skill, seed) }
    fun toggleGoal(skill: kz.oyla.app.data.remote.dto.ChildSkill) {
        val state = _uiState.value
        val next = state.draft.toggleGoal(skill)
        if (next.isGoal(skill) && state.profile?.allSkills().orEmpty().count(next::isGoal) > MaxGoals)
            _uiState.value = state.copy(errorMessage = "Учить сразу можно не больше $MaxGoals навыков")
        else editDraft { next }
    }
    fun undoSkills() = editDraft { SkillDraft() }
    private fun editDraft(change: (SkillDraft) -> SkillDraft) {
        val state = _uiState.value
        if (!state.savingSkills) _uiState.value = state.copy(draft = change(state.draft), skillsSaved = null, errorMessage = null)
    }

    /** «Назад» of the screen and of the system: unsaved marks are asked about first. */
    fun back() {
        val state = _uiState.value
        if (state.savingSkills) return
        if (state.openGame != null) return closeGame()
        if (state.shownPane == HubPane.SECTION && state.draft.count > 0) _uiState.value = state.copy(askToSave = true)
        else state.backPane?.let(::setPane)
    }
    fun stayInSection() { _uiState.value = _uiState.value.copy(askToSave = false) }
    fun leaveWithoutSaving() { _uiState.value = _uiState.value.copy(askToSave = false, draft = SkillDraft()); setPane(HubPane.CHILD) }

    /** Marks and goals go to the server together; until it answers well, they stay in the draft. */
    fun saveSkills(thenLeave: Boolean = false) {
        val state = _uiState.value
        val childId = state.childId ?: return
        if (state.savingSkills || state.draft.count == 0) return
        val specialist = state.specialist ?: run {
            _uiState.value = state.copy(askToSave = false, errorMessage = "Выберите в настройках, кто ведёт занятия: отметки сохраняются с именем")
            return
        }
        _uiState.value = state.copy(savingSkills = true, askToSave = false, errorMessage = null)
        viewModelScope.launch {
            val result = gateway.saveChildSkills(deviceToken, childId, state.draft.request(specialist.id))
            if (result !is NetworkResult.Success) {
                val old = result is NetworkResult.HttpError && result.errorCode == null && result.statusCode in setOf(404, 405)
                _uiState.value = _uiState.value.copy(savingSkills = false,
                    errorMessage = if (old) "Сервер ещё не умеет сохранять отметки, его нужно обновить" else errorMessage(result))
                return@launch
            }
            // An answer to an earlier load must not bring the old scores back.
            profileJob?.cancel()
            val crm = if (result.data.crm == "FAILED") ". В CRM не ушло: ${result.data.crmMessage ?: "нет связи"}" else ""
            _uiState.value = _uiState.value.copy(savingSkills = false, draft = SkillDraft(), profileLoading = false,
                profiles = _uiState.value.profiles + (childId to result.data.profile),
                skillsSaved = "Сохранено сегодня, ${specialistName(specialist)}$crm",
                pane = if (thenLeave) HubPane.CHILD else _uiState.value.pane)
            loadGoalPlan(childId)
            (gateway.childrenFlowers(deviceToken) as? NetworkResult.Success)?.data?.let { list -> _uiState.value = _uiState.value.copy(flowers = list.associateBy { it.childId }) }
        }
    }

    /** «Собрать занятие» of the profile: games are already in it, unless the specialist was building something. */
    fun buildLesson() {
        val state = _uiState.value
        val id = state.childId ?: return
        when {
            state.catalogLoaded && !state.builderAvailable -> setPane(HubPane.PACKS)
            state.queue.isEmpty() || state.untouchedOffer != null -> offerLesson(id)
            else -> showLesson()
        }
        _uiState.value = _uiState.value.copy(lessonBack = HubPane.CHILD)
    }

    fun openLessons() { _uiState.value = _uiState.value.copy(pane = HubPane.LESSONS, openLesson = null, errorMessage = null) }
    fun pickLesson(id: String) { _uiState.value = _uiState.value.copy(openLesson = id, errorMessage = null) }

    /** The games of a past lesson go into the builder; generated ones get new variants on the server. */
    fun repeatLesson(lesson: kz.oyla.app.data.remote.dto.ChildLesson) {
        val state = _uiState.value
        val items = state.lessonItems(lesson)
        if (items.isEmpty()) { _uiState.value = state.copy(errorMessage = "Игр этого занятия больше нет в библиотеке"); return }
        offerJob?.cancel()
        showLesson()
        put(OfferedLesson(items, packName(lesson.name) ?: "Своё занятие", "повтор занятия ${dayOf(lesson.startedAt)}"))
        _uiState.value = _uiState.value.copy(lessonBack = state.shownPane)
    }

    fun setPane(pane: HubPane) {
        val state = _uiState.value
        // Back from «кто играет» to the packs: nobody is chosen again.
        if (pane == HubPane.PACKS && state.packForLesson != null) return browsePacks()
        val leaving = pane == HubPane.START
        _uiState.value = state.copy(pane = pane, errorMessage = null, savedMessage = null, openGame = null, swapGame = null, packForLesson = state.packForLesson.takeUnless { leaving },
            childQuery = if (leaving) "" else state.childQuery, childFilter = if (leaving) ChildFilter.ALL else state.childFilter)
    }
    fun setTabletOnly(value: Boolean) { _uiState.value = _uiState.value.copy(tabletOnly = value) }
    fun setPackFilter(filter: PackFilter) { _uiState.value = _uiState.value.copy(packFilter = filter) }
    fun setChildFilter(filter: ChildFilter) { _uiState.value = _uiState.value.copy(childFilter = filter) }

    /** «Играть в этот раздел»: its games at once; a lesson changed by hand stays, and the section's games are shown to add. */
    fun buildForDomain(code: String) {
        val state = _uiState.value
        val offer = state.offerFor(code) ?: run { _uiState.value = state.copy(errorMessage = "В этом разделе пока нет игр для планшета"); return }
        offerJob?.cancel()
        if (state.queue.isEmpty() || state.untouchedOffer != null) { showLesson(); put(offer) }
        else _uiState.value = state.copy(pane = HubPane.GAMES, gamesTab = SkillGroup.of(kz.oyla.app.ui.theme.Oyla.domainNumber(code)).tab, openGame = null, swapGame = null, errorMessage = null, savedMessage = null)
        _uiState.value = _uiState.value.copy(lessonBack = HubPane.SECTION)
    }

    // ——— The lesson's games ———

    fun openGame(index: Int) { if (index in _uiState.value.queue.indices) _uiState.value = _uiState.value.copy(openGame = index, savedMessage = null) }
    fun closeGame() { _uiState.value = _uiState.value.copy(openGame = null) }
    /** «Раньше» and «Позже» of the open game: it stays open at its new place. */
    fun moveOpenGame(delta: Int) {
        val index = _uiState.value.openGame ?: return
        if (index + delta !in _uiState.value.queue.indices) return
        moveItem(index, delta)
        _uiState.value = _uiState.value.copy(openGame = index + delta)
    }
    fun dropOpenGame() {
        val index = _uiState.value.openGame ?: return
        closeGame(); removeItem(index)
    }
    /** «Добавить игру», or with [swap] «Заменить» for the open game: its shelf opens first. */
    fun chooseGames(swap: Boolean = false) {
        val state = _uiState.value
        val index = state.openGame.takeIf { swap }
        val group = index?.let { state.queue.getOrNull(it) }?.let { mainDomain(it.game, state.skillDomains) }?.let { SkillGroup.of(kz.oyla.app.ui.theme.Oyla.domainNumber(it)).tab }
        val tabs = state.tabs()
        _uiState.value = state.copy(pane = HubPane.GAMES, swapGame = index, openGame = null, gamesTab = group?.takeIf { it in tabs } ?: tabs.first(), errorMessage = null, savedMessage = null)
    }
    fun setGamesTab(tab: GamesTab) { _uiState.value = _uiState.value.copy(gamesTab = tab) }
    /** A tap on a game of the list: puts it in place of the one being replaced, else adds it or takes it off. */
    fun tapGame(game: DeviceGame) {
        val state = _uiState.value
        val swap = state.swapGame
        if (swap != null) {
            editQueue { queue -> queue.mapIndexed { i, x -> if (i == swap) state.item(game) else x } }
            _uiState.value = _uiState.value.copy(pane = HubPane.BUILD, swapGame = null)
        } else if (state.queue.any { it.game.id == game.id }) editQueue { queue -> queue.filterNot { it.game.id == game.id } }
        else addGame(game)
    }

    /** A tap on a pack: its games go into the lesson, where they can be changed. Without a child, who plays is asked first. */
    fun takePack(id: String) {
        val state = _uiState.value
        val pack = state.templates.firstOrNull { it.id == id } ?: return
        if (state.child == null) { _uiState.value = state.copy(packForLesson = id, pane = HubPane.WHO, childQuery = "", errorMessage = null, savedMessage = null); return }
        val items = state.packItems(pack) ?: return takeWhole(id)
        offerJob?.cancel()
        showLesson()
        put(OfferedLesson(items, pack.name, "готовый набор «${pack.name}»"))
    }
    private fun takeWhole(id: String) {
        offerJob?.cancel()
        clearQueue()
        showLesson()
        _uiState.value = _uiState.value.copy(lessonTemplateId = id, tab = LessonTab.READY, offering = false)
    }

    /** «Изменить» of the specialist's own pack: saving updates it. */
    fun editPack(id: String) {
        val state = _uiState.value
        val pack = state.templates.firstOrNull { it.id == id } ?: return
        val items = state.packItems(pack) ?: run { _uiState.value = state.copy(errorMessage = "В наборе есть игры, которых нет на этом планшете"); return }
        offerJob?.cancel()
        showLesson()
        _uiState.value = _uiState.value.copy(queue = items, queueBase = pack.name, queueName = pack.name, offered = null, editingTemplateId = pack.id.takeIf { state.isMine(pack) }, offering = false, tab = LessonTab.BUILD)
    }

    fun deletePack(id: String) {
        val state = _uiState.value
        val specialistId = state.specialistId ?: return
        if (state.isLoading) return
        _uiState.value = state.copy(isLoading = true, errorMessage = null)
        viewModelScope.launch {
            when (val result = gateway.deleteTemplate(deviceToken, id, specialistId)) {
                is NetworkResult.Success -> _uiState.value = _uiState.value.copy(isLoading = false,
                    templates = _uiState.value.templates.filterNot { it.id == id },
                    lessonTemplateId = _uiState.value.lessonTemplateId?.takeIf { it != id },
                    editingTemplateId = _uiState.value.editingTemplateId?.takeIf { it != id },
                    savedMessage = "Набор удалён")
                else -> _uiState.value = _uiState.value.copy(isLoading = false, errorMessage = errorMessage(result))
            }
        }
    }

    private var goalPlanJob: Job? = null

    /** Goals change on the web between lessons, so the plan is fetched afresh each time a child is picked. */
    private fun loadGoalPlan(childId: String) {
        goalPlanJob?.cancel()
        goalPlanJob = viewModelScope.launch {
            val plan = (gateway.goalPlan(deviceToken, childId) as? NetworkResult.Success)?.data ?: return@launch
            _uiState.value = _uiState.value.copy(goalPlans = _uiState.value.goalPlans + (childId to plan))
        }
    }

    /** «Собрать под цели»: the server's plan goes into the builder, where it can still be changed. */
    fun buildForGoals() {
        val state = _uiState.value
        val plan = state.goalPlan ?: return
        val items = state.goalItems
        if (items.isEmpty()) return
        _uiState.value = state.copy(queue = items, queueBase = null, queueName = plan.name, offered = OfferedLesson(items, plan.name, "подобрано под цели", keepsName = true), tab = LessonTab.BUILD, errorMessage = null, savedMessage = null)
    }
    fun selectChildDevice(id: String) { _uiState.value = _uiState.value.copy(childDeviceId = id, errorMessage = null) }
    fun selectTemplate(id: String) { _uiState.value = _uiState.value.copy(lessonTemplateId = id, errorMessage = null) }
    fun setTab(tab: LessonTab) { _uiState.value = _uiState.value.copy(tab = tab, errorMessage = null, savedMessage = null) }
    fun setChildQuery(query: String) { _uiState.value = _uiState.value.copy(childQuery = query.take(40)) }

    fun addGame(game: DeviceGame) = editQueue { it + _uiState.value.item(game) }
    fun changeCount(index: Int, delta: Int) = editQueue { queue ->
        val item = queue.getOrNull(index) ?: return@editQueue queue
        val count = item.count + delta
        if (count <= 0) queue.filterIndexed { i, _ -> i != index } else queue.mapIndexed { i, x -> if (i == index) x.copy(count = count.coerceAtMost(10)) else x }
    }
    fun setLevel(index: Int, level: Int) = editQueue { queue -> queue.mapIndexed { i, x -> if (i == index && x.game.generated) x.copy(level = level) else x } }
    fun removeItem(index: Int) = editQueue { queue -> queue.filterIndexed { i, _ -> i != index } }
    fun moveItem(index: Int, delta: Int) = editQueue { queue ->
        val target = index + delta
        if (index !in queue.indices || target !in queue.indices) queue else queue.toMutableList().apply { add(target, removeAt(index)) }
    }
    fun clearQueue() {
        offerJob?.cancel()
        _uiState.value = _uiState.value.copy(queue = emptyList(), queueBase = null, queueName = null, offered = null, editingTemplateId = null, offering = false, openGame = null, swapGame = null, tab = LessonTab.BUILD)
    }

    private fun editQueue(update: (List<BuiltItem>) -> List<BuiltItem>) {
        _uiState.value = _uiState.value.copy(queue = update(_uiState.value.queue), tab = LessonTab.BUILD, errorMessage = null, savedMessage = null)
    }

    /** «Изменить состав»: the selected ready lesson is copied into the builder, consecutive repeats folded together. */
    fun editSelectedTemplate() {
        val state = _uiState.value
        val template = state.template ?: return
        val byId = state.games.associateBy { it.id }
        val items = mutableListOf<BuiltItem>()
        template.exercises.forEach { exercise ->
            val game = exercise.exerciseId?.let(byId::get) ?: return@forEach
            val last = items.lastOrNull()
            if (last != null && last.game.id == game.id) items[items.lastIndex] = last.copy(count = last.count + 1)
            else items += BuiltItem(game, 1, exercise.level ?: game.level)
        }
        _uiState.value = state.copy(queue = items, queueBase = template.name, queueName = null, tab = LessonTab.BUILD, errorMessage = null, savedMessage = null)
    }

    /** «Повторить»: picks the child's last ready lesson again; generated games get new variants on the server. */
    fun repeatLastLesson() {
        val state = _uiState.value
        val last = state.childId?.let(state.lastLessons::get) ?: return
        val templateId = last.lessonTemplateId?.takeIf { id -> state.templates.any { it.id == id } } ?: return
        _uiState.value = state.copy(lessonTemplateId = templateId, tab = LessonTab.READY, errorMessage = null)
    }

    fun saveQueueAsTemplate(name: String) {
        val state = _uiState.value
        if (state.queue.isEmpty() || state.isLoading || name.isBlank()) return
        _uiState.value = state.copy(isLoading = true, errorMessage = null, savedMessage = null)
        viewModelScope.launch {
            val request = SaveDeviceTemplateRequest(name.trim(), state.queue.toItems(), state.specialistId)
            val editing = state.editingTemplateId
            val result = if (editing != null) gateway.updateTemplate(deviceToken, editing, request) else gateway.saveTemplate(deviceToken, request)
            when (result) {
                is NetworkResult.Success -> _uiState.value = _uiState.value.copy(
                    isLoading = false, templates = _uiState.value.templates.filterNot { it.id == result.data.id } + result.data,
                    editingTemplateId = result.data.id, queueName = result.data.name,
                    savedMessage = if (editing != null) "Набор «${result.data.name}» обновлён" else "Сохранено: «${result.data.name}» теперь в ваших наборах"
                )
                else -> _uiState.value = _uiState.value.copy(isLoading = false, errorMessage = errorMessage(result))
            }
        }
    }

    private fun List<BuiltItem>.toItems() = map { LessonPlanItemInput(it.game.id, it.count, it.level.takeIf { _ -> it.game.generated }) }

    private var devicePolling: Job? = null

    /** Keeps the list of free child tablets fresh and picks one automatically. */
    // While one screen slides over another both are watching: the last one to leave stops the polling.
    private var deviceWatchers = 0

    fun watchChildDevices() {
        deviceWatchers++
        if (devicePolling?.isActive == true) return
        devicePolling = viewModelScope.launch {
            while (isActive) { refreshChildDevices(); delay(4_000) }
        }
    }
    fun stopWatchingChildDevices() {
        deviceWatchers = (deviceWatchers - 1).coerceAtLeast(0)
        if (deviceWatchers == 0) { devicePolling?.cancel(); devicePolling = null }
    }

    private suspend fun refreshChildDevices() {
        when (val result = gateway.availableChildDevices(deviceToken)) {
            is NetworkResult.Success -> {
                val current = _uiState.value.childDeviceId?.takeIf { id -> result.data.any { it.id == id } }
                _uiState.value = _uiState.value.copy(childDevices = result.data, childDeviceId = current ?: result.data.firstOrNull()?.id, devicesLoaded = true)
            }
            else -> _uiState.value = _uiState.value.copy(devicesLoaded = true)
        }
    }

    fun loadAvailableChildDevices() {
        if (_uiState.value.isLoading) return
        _uiState.value = _uiState.value.copy(isLoading = true, errorMessage = null)
        viewModelScope.launch {
            when (val result = gateway.availableChildDevices(deviceToken)) {
                is NetworkResult.Success -> _uiState.value = _uiState.value.copy(childDevices = result.data, isLoading = false, devicesLoaded = true)
                else -> _uiState.value = _uiState.value.copy(isLoading = false, errorMessage = errorMessage(result))
            }
        }
    }

    fun createLesson() {
        val state = _uiState.value
        val specialistId = state.specialistId ?: return
        val childId = state.childId ?: return
        val deviceId = state.childDeviceId ?: return
        val request = if (state.tab == LessonTab.BUILD) {
            if (state.queue.isEmpty()) return
            CreateDeviceLessonRequest(specialistId, childId, deviceId, items = state.queue.toItems(), name = state.builtLessonName)
        } else CreateDeviceLessonRequest(specialistId, childId, deviceId, state.lessonTemplateId ?: return)
        if (state.isLoading) return
        _uiState.value = state.copy(isLoading = true, errorMessage = null, createdLesson = null)
        viewModelScope.launch {
            when (val result = gateway.createLesson(deviceToken, request)) {
                is NetworkResult.Success -> _uiState.value = _uiState.value.copy(isLoading = false, createdLesson = result.data)
                else -> _uiState.value = _uiState.value.copy(isLoading = false, errorMessage = errorMessage(result))
            }
        }
    }

    fun restoreCurrentLesson() {
        if (_uiState.value.isLoading) return
        _uiState.value = _uiState.value.copy(isLoading = true, errorMessage = null)
        viewModelScope.launch {
            when (val result = gateway.currentSpecialistLesson(deviceToken)) {
                is NetworkResult.Success -> {
                    if (result.data == null) sessions.clearActiveSession()
                    _uiState.value = _uiState.value.copy(isLoading = false, recoveredLesson = result.data)
                }
                else -> _uiState.value = _uiState.value.copy(isLoading = false, errorMessage = errorMessage(result))
            }
        }
    }

    private var played = false
    fun consumeCreatedLesson() { played = true; _uiState.value = _uiState.value.copy(createdLesson = null) }
    /** The lesson is over: its games are not offered again as a half-made one, and the child's flower shows what grew. */
    fun backFromLesson() {
        if (!played) return
        played = false
        clearQueue()
        _uiState.value = _uiState.value.copy(pane = HubPane.CHILD, lessonBack = HubPane.CHILD, lessonTemplateId = null, packForLesson = null, errorMessage = null, savedMessage = null)
    }
    fun retryCatalog() { _uiState.value = _uiState.value.copy(errorMessage = null); loadCatalog(force = true) }
    fun consumeRecoveredLesson() { _uiState.value = _uiState.value.copy(recoveredLesson = null) }

    private fun errorMessage(vararg results: NetworkResult<*>): String = results.firstOrNull { it !is NetworkResult.Success }.let(::errorMessage)
    private fun errorMessage(result: NetworkResult<*>?): String = when (result) {
        NetworkResult.NetworkError -> "Нет соединения с сервером. Повторите попытку."
        is NetworkResult.HttpError -> result.clientMessage ?: "Действие сейчас недоступно."
        else -> "Не удалось загрузить данные."
    }
}

data class ChildIdleState(val checking: Boolean = true, val errorMessage: String? = null, val assignment: ChildLessonAssignmentResponse? = null)

class ChildAssignmentViewModel(
    private val gateway: DeviceAuthGateway,
    private val deviceToken: String,
    private val sessions: SessionRepository
) : ViewModel() {
    private val _uiState = MutableStateFlow(ChildIdleState())
    val uiState = _uiState.asStateFlow()
    private var pollingJob: Job? = null

    fun pollAssignments() {
        if (pollingJob != null) return
        pollingJob = viewModelScope.launch {
            while (isActive) {
                when (val result = gateway.currentChildAssignment(deviceToken)) {
                    is NetworkResult.Success -> {
                        if (result.data == null) {
                            sessions.clearActiveSession()
                            _uiState.value = ChildIdleState(checking = false)
                        } else _uiState.value = ChildIdleState(checking = false, assignment = result.data)
                    }
                    NetworkResult.NetworkError -> _uiState.value = _uiState.value.copy(checking = false, errorMessage = "Нет соединения. Проверяем снова…")
                    is NetworkResult.HttpError -> _uiState.value = _uiState.value.copy(checking = false, errorMessage = result.clientMessage ?: "Не удалось проверить занятие")
                }
                delay(2_500)
            }
        }
    }

    fun consumeAssignment() { _uiState.value = _uiState.value.copy(assignment = null) }
    fun stopPolling() { pollingJob?.cancel(); pollingJob = null }
    override fun onCleared() { pollingJob?.cancel(); super.onCleared() }
}

class ManagedLessonLaunchViewModelFactory(private val gateway: DeviceAuthGateway, private val deviceToken: String, private val sessions: SessionRepository, private val lastSpecialists: LastSpecialistStorage) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST") override fun <T : ViewModel> create(modelClass: Class<T>): T = ManagedLessonLaunchViewModel(gateway, deviceToken, sessions, lastSpecialists) as T
}
class ChildAssignmentViewModelFactory(private val gateway: DeviceAuthGateway, private val deviceToken: String, private val sessions: SessionRepository) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST") override fun <T : ViewModel> create(modelClass: Class<T>): T = ChildAssignmentViewModel(gateway, deviceToken, sessions) as T
}
