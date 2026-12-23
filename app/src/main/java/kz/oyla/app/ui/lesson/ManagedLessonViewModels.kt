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

/** The specialist's screens: «Дом Ойлы», who plays today, all children, one child's cabinet, the lesson builder and the packs. */
enum class HubPane { START, WHO, HOME, CHILD, BUILD, PACKS }

/** Quick filters of the children list on the specialist's home. */
enum class ChildFilter { ALL, GOALS, UNSCORED, IDLE }

/** Packs filter: all, saved by this specialist, saved for this child's name, the centre's, Oyla's. */
enum class PackFilter { ALL, MINE, CENTER, OYLA }

/** 0 for skills in progress, 1 for not yet started, 2 for learned: what the builder offers first. */
internal fun skillRank(score: Int?) = when { score == null || score == 0 -> 1; score >= 4 -> 2; else -> 0 }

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
    val devicesLoaded: Boolean = false,
    val errorMessage: String? = null,
    val createdLesson: DeviceLessonResponse? = null,
    val recoveredLesson: DeviceLessonResponse? = null,
    val pane: HubPane = HubPane.START,
    /** Where «Назад» leads from the builder and the packs: the screen the lesson was started from. */
    val lessonBack: HubPane = HubPane.CHILD,
    val childFilter: ChildFilter = ChildFilter.ALL,
    /** Skills the builder looks for games for; picked from the chosen domains. */
    val pickedSkills: Set<String> = emptySet(),
    /** Mini flowers by child id; empty on servers without the skill map. */
    val flowers: Map<String, kz.oyla.app.data.remote.dto.ChildFlower> = emptyMap(),
    /** Full skill maps by child id, loaded when a child is picked. */
    val profiles: Map<String, kz.oyla.app.data.remote.dto.ChildSkillProfile> = emptyMap(),
    val profileLoading: Boolean = false,
    /** The petal opened on the skills pane (domain code), and the domains the builder filters games by. */
    val openDomain: String? = null,
    val buildDomains: Set<String> = emptySet(),
    val tabletOnly: Boolean = false,
    val packFilter: PackFilter = PackFilter.ALL,
    /** The specialist's own pack being changed in the builder: saving updates it instead of making a new one. */
    val editingTemplateId: String? = null
) {
    /** The cabinet and the builder need a child; the packs can also be looked through without one. */
    val shownPane: HubPane get() = if (child == null && (pane == HubPane.CHILD || pane == HubPane.BUILD)) HubPane.HOME else pane
    val backPane: HubPane? get() = when (shownPane) {
        HubPane.START -> null
        HubPane.WHO, HubPane.HOME -> HubPane.START
        HubPane.CHILD -> HubPane.HOME
        HubPane.BUILD, HubPane.PACKS -> lessonBack
    }
    /** Those who played last come first, then the others by name. */
    val recentChildren: List<DeviceCatalogChild> get() = children
        .sortedWith(compareByDescending<DeviceCatalogChild> { lastLessons[it.id]?.startedAt.orEmpty() }.thenBy { "${it.firstName} ${it.lastName.orEmpty()}".lowercase() })
    val profile get() = childId?.let(profiles::get)
    val flower get() = childId?.let(flowers::get)
    /** Skill id → domain code, from the chosen child's map (the same map for every child). */
    val skillDomains: Map<String, String> get() = (profile ?: profiles.values.firstOrNull())?.categories
        ?.flatMap { c -> c.skills.map { it.id to c.code } }?.toMap().orEmpty()
    /**
     * Games for the picked skills, those training more of them first; without picked skills the games of
     * [buildDomains]; all games while nothing is chosen.
     */
    val visibleGames: List<DeviceGame> get() {
        if (pickedSkills.isNotEmpty()) return games.filter { g -> g.skillIds.any(pickedSkills::contains) }
            .sortedByDescending { g -> g.skillIds.count(pickedSkills::contains) }
        if (buildDomains.isEmpty()) return games
        val domains = skillDomains
        return games.filter { game -> game.skillIds.any { domains[it] in buildDomains } }
    }
    /** Skills of [buildDomains] the tablet can train, goals first: the builder's checklist. */
    val buildSkills: List<kz.oyla.app.data.remote.dto.ChildSkill> get() = profile?.categories.orEmpty()
        .filter { it.code in buildDomains }.flatMap { it.skills }.filter { it.tablet != "NONE" }
        .sortedWith(compareByDescending<kz.oyla.app.data.remote.dto.ChildSkill> { it.isGoal }.thenBy { skillRank(it.score) }.thenBy { it.code.toIntOrNull() ?: Int.MAX_VALUE })
    /** Domains the queue's games train, for the coverage strip. */
    val queueDomains: Set<String> get() { val d = skillDomains; return queue.flatMap { it.game.skillIds.mapNotNull(d::get) }.toSet() }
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
    val builtLessonName get() = queueName ?: queueBase?.let { "$it — изменённое" } ?: "Своё занятие"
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
                    catalogLoading = false
                )
                // After the state above is published, so a fast answer is not overwritten by it.
                _uiState.value.childId?.let { loadGoalPlan(it); loadProfile(it) }
            } else _uiState.value = _uiState.value.copy(catalogLoading = false, errorMessage = errorMessage(children, specialists, templates))
        }
    }

    fun selectSpecialist(id: String) {
        _uiState.value = _uiState.value.copy(specialistId = id, errorMessage = null)
        viewModelScope.launch { lastSpecialists.saveLastSpecialistId(id) }
    }
    fun selectChild(id: String) {
        val same = _uiState.value.childId == id
        _uiState.value = _uiState.value.copy(childId = id, childQuery = "", errorMessage = null, pane = HubPane.CHILD, lessonBack = HubPane.CHILD,
            openDomain = if (same) _uiState.value.openDomain else null,
            pickedSkills = if (same) _uiState.value.pickedSkills else emptySet(),
            buildDomains = if (same) _uiState.value.buildDomains else emptySet(),
            queue = if (same) _uiState.value.queue else emptyList(), queueBase = if (same) _uiState.value.queueBase else null,
            queueName = if (same) _uiState.value.queueName else null, editingTemplateId = if (same) _uiState.value.editingTemplateId else null)
        loadGoalPlan(id); loadProfile(id)
    }

    /** From «Кто сегодня играет?»: the child is chosen, next come the games. */
    fun pickForLesson(id: String) {
        selectChild(id)
        _uiState.value = _uiState.value.copy(pane = HubPane.PACKS, tab = LessonTab.READY, lessonBack = HubPane.WHO, savedMessage = null)
    }
    /** «Наборы игр» from the first screen: looking through them for nobody in particular. */
    fun browsePacks() {
        _uiState.value = _uiState.value.copy(childId = null, pane = HubPane.PACKS, tab = LessonTab.READY, lessonBack = HubPane.START, errorMessage = null, savedMessage = null)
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
        _uiState.value.childId?.let(::loadProfile)
    }

    fun setPane(pane: HubPane) {
        val leaving = pane == HubPane.START
        _uiState.value = _uiState.value.copy(pane = pane, errorMessage = null, savedMessage = null,
            childQuery = if (leaving) "" else _uiState.value.childQuery, childFilter = if (leaving) ChildFilter.ALL else _uiState.value.childFilter,
            tab = when (pane) { HubPane.BUILD -> LessonTab.BUILD; HubPane.PACKS -> LessonTab.READY; else -> _uiState.value.tab })
    }
    fun openDomain(code: String?) { _uiState.value = _uiState.value.copy(openDomain = code) }
    fun setTabletOnly(value: Boolean) { _uiState.value = _uiState.value.copy(tabletOnly = value) }
    fun setPackFilter(filter: PackFilter) { _uiState.value = _uiState.value.copy(packFilter = filter) }
    fun setChildFilter(filter: ChildFilter) { _uiState.value = _uiState.value.copy(childFilter = filter) }
    fun toggleBuildDomain(code: String) {
        val current = _uiState.value.buildDomains
        withDomains(if (code in current) current - code else current + code)
    }
    /** «День логики» and the like: the domains at once, and the builder opens. */
    fun applyPreset(domains: Set<String>) {
        withDomains(domains)
        _uiState.value = _uiState.value.copy(pane = HubPane.BUILD, tab = LessonTab.BUILD, errorMessage = null, savedMessage = null)
    }
    /** New domains keep the skills still in them and pick a few to start with: goals, then those half-learned. */
    private fun withDomains(domains: Set<String>) {
        val state = _uiState.value.copy(buildDomains = domains)
        val available = state.buildSkills
        val kept = state.pickedSkills.filter { id -> available.any { it.id == id } }.toSet()
        val added = domains - _uiState.value.buildDomains
        val fresh = available.filter { state.skillDomains[it.id] in added }.filter { it.isGoal || (it.score ?: 0) < 4 }.take(6).map { it.id }
        _uiState.value = state.copy(pickedSkills = kept + fresh)
    }
    /** Ticking a skill (in the profile or the builder) also brings its domain into the builder. */
    fun togglePickedSkill(id: String) {
        val state = _uiState.value
        val picked = if (id in state.pickedSkills) state.pickedSkills - id else state.pickedSkills + id
        val domain = state.skillDomains[id]
        _uiState.value = state.copy(pickedSkills = picked, buildDomains = if (domain != null && id !in state.pickedSkills) state.buildDomains + domain else state.buildDomains)
    }
    /** «Собрать занятие» from the profile: the open domain joins the builder with its weak skills ticked. */
    fun openGames(openDomain: String?) {
        val state = _uiState.value
        if (openDomain != null && openDomain !in state.buildDomains) withDomains(state.buildDomains + openDomain)
        _uiState.value = _uiState.value.copy(pane = HubPane.BUILD, tab = LessonTab.BUILD, errorMessage = null, savedMessage = null)
    }
    /** The level a game should start at for the picked skills it trains: by the weakest score. */
    fun suggestedLevel(game: DeviceGame): Int {
        val state = _uiState.value
        val scores = state.profile?.categories.orEmpty().flatMap { it.skills }.filter { it.id in game.skillIds && it.id in state.pickedSkills }.map { it.score ?: 0 }
        val min = scores.minOrNull() ?: return game.level ?: 1
        return when { min <= 1 -> 1; min <= 3 -> 2; else -> 3 }
    }
    /** From the skills pane: build a lesson for the open domain. */
    fun buildForDomain(code: String) = applyPreset(setOf(code))

    /** «Взять в занятие»: the pack is launched as it is. */
    fun takePack(id: String) {
        _uiState.value = _uiState.value.copy(lessonTemplateId = id, tab = LessonTab.READY, editingTemplateId = null, errorMessage = null, savedMessage = null)
    }

    /** «Изменить» (own pack: saving updates it) or «Копия» (any pack: saving makes a new one). */
    fun openPackInBuilder(id: String, edit: Boolean) {
        val state = _uiState.value
        val template = state.templates.firstOrNull { it.id == id } ?: return
        val byId = state.games.associateBy { it.id }
        val items = mutableListOf<BuiltItem>()
        template.exercises.forEach { exercise ->
            val game = exercise.exerciseId?.let(byId::get) ?: return@forEach
            val last = items.lastOrNull()
            if (last != null && last.game.id == game.id && last.level == (exercise.level ?: game.level)) items[items.lastIndex] = last.copy(count = last.count + 1)
            else items += BuiltItem(game, 1, exercise.level ?: game.level)
        }
        _uiState.value = state.copy(queue = items, queueBase = template.name, queueName = if (edit) template.name else null,
            editingTemplateId = if (edit && state.isMine(template)) template.id else null,
            tab = LessonTab.BUILD, pane = HubPane.BUILD, errorMessage = null, savedMessage = null)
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
        _uiState.value = state.copy(queue = items, queueBase = null, queueName = plan.name, tab = LessonTab.BUILD, errorMessage = null, savedMessage = null)
    }
    fun selectChildDevice(id: String) { _uiState.value = _uiState.value.copy(childDeviceId = id, errorMessage = null) }
    fun selectTemplate(id: String) { _uiState.value = _uiState.value.copy(lessonTemplateId = id, errorMessage = null) }
    fun setTab(tab: LessonTab) { _uiState.value = _uiState.value.copy(tab = tab, errorMessage = null, savedMessage = null) }
    fun setChildQuery(query: String) { _uiState.value = _uiState.value.copy(childQuery = query.take(40)) }

    fun addGame(game: DeviceGame) = editQueue { it + BuiltItem(game, level = if (game.generated) suggestedLevel(game) else game.level) }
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
    fun clearQueue() { _uiState.value = _uiState.value.copy(queue = emptyList(), queueBase = null, queueName = null, editingTemplateId = null) }

    private fun editQueue(update: (List<BuiltItem>) -> List<BuiltItem>) {
        _uiState.value = _uiState.value.copy(queue = update(_uiState.value.queue), errorMessage = null, savedMessage = null)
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

    fun consumeCreatedLesson() { _uiState.value = _uiState.value.copy(createdLesson = null) }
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
