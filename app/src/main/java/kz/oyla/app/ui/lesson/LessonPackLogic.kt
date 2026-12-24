package kz.oyla.app.ui.lesson

import kotlin.math.abs
import kz.oyla.app.data.remote.dto.ChildSkill
import kz.oyla.app.data.remote.dto.DeviceGame
import kz.oyla.app.data.remote.dto.DeviceLessonTemplate
import kz.oyla.app.ui.theme.Oyla

/** How many games the app offers by itself: about as long as a child stays with it. */
internal const val OfferedGames = 6
internal const val MinutesPerGame = 3

/** Shelves of the game list: for the child's goals, the four colours of the flower, everything. */
enum class GamesTab { GOALS, BODY, SPEECH, MIND, SOCIAL, ALL }

internal val SkillGroup.tab get() = when (this) { SkillGroup.BODY -> GamesTab.BODY; SkillGroup.SPEECH -> GamesTab.SPEECH; SkillGroup.MIND -> GamesTab.MIND; SkillGroup.SOCIAL -> GamesTab.SOCIAL }
internal val GamesTab.group get() = SkillGroup.entries.firstOrNull { it.tab == this }

/** A goal of the child or, without goals, a section of the map; [skillIds] tell which games train it. */
internal data class Training(val id: String, val title: String, val group: SkillGroup, val skillIds: Set<String>) {
    fun has(game: DeviceGame) = game.skillIds.any(skillIds::contains)
}

internal data class GameShelf(val title: String, val group: SkillGroup?, val games: List<DeviceGame>)

/** What the lesson trains: the child's goals; a child without them sees the sections the chosen games belong to. */
internal fun ManagedLessonLaunchState.training(): List<Training> {
    val domains = skillDomains
    if (goals.isNotEmpty()) return goals.map { Training(it.id, it.title, SkillGroup.of(Oyla.domainNumber(domains[it.id].orEmpty())), setOf(it.id)) }
    return queue.mapNotNull { mainDomain(it.game, domains) }.distinct().sortedBy(Oyla::domainNumber).map { code ->
        Training(code, Oyla.domainShort(code), SkillGroup.of(Oyla.domainNumber(code)), domains.filterValues { it == code }.keys)
    }
}

/** The section most of the game's skills belong to; [among] narrows the choice. */
internal fun mainDomain(game: DeviceGame, domains: Map<String, String>, among: Set<Int>? = null): String? =
    game.skillIds.mapNotNull(domains::get).filter { among == null || Oyla.domainNumber(it) in among }
        .groupingBy { it }.eachCount().entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { Oyla.domainNumber(it.key) }).firstOrNull()?.key

private val ByTitle = compareByDescending<DeviceGame> { it.generated }.thenBy { it.title }

internal fun ManagedLessonLaunchState.shelves(tab: GamesTab): List<GameShelf> {
    val domains = skillDomains
    if (tab == GamesTab.GOALS) return goals.map { goal ->
        GameShelf(goal.title, SkillGroup.of(Oyla.domainNumber(domains[goal.id].orEmpty())), games.filter { goal.id in it.skillIds }.sortedWith(ByTitle))
    }.filter { it.games.isNotEmpty() }
    val among = tab.group?.domains
    val byDomain = games.groupBy { mainDomain(it, domains, among) }
    val named = byDomain.filterKeys { it != null }.entries.sortedBy { Oyla.domainNumber(it.key!!) }
        .map { (code, list) -> GameShelf(Oyla.domainShort(code!!), SkillGroup.of(Oyla.domainNumber(code)), list.sortedWith(ByTitle)) }
    val rest = byDomain[null].orEmpty().takeIf { tab == GamesTab.ALL && it.isNotEmpty() }?.let { GameShelf(if (named.isEmpty()) "Все игры" else "Другие игры", null, it.sortedWith(ByTitle)) }
    return named + listOfNotNull(rest)
}

/** Tabs that have something in them. */
internal fun ManagedLessonLaunchState.tabs(): List<GamesTab> = GamesTab.entries.filter { it == GamesTab.ALL || shelves(it).isNotEmpty() }

/** The level that fits the child now: by the weakest goal the game trains, else by its marked skills on average. Null when nothing is known. */
internal fun ManagedLessonLaunchState.fitLevel(game: DeviceGame): Int? {
    if (!game.generated) return null
    val skills = profile?.allSkills().orEmpty().filter { it.id in game.skillIds }
    val score = skills.filter { it.isGoal }.minOfOrNull { it.score ?: 0 }
        ?: skills.mapNotNull { it.score }.takeIf { it.isNotEmpty() }?.average()?.toInt() ?: return null
    return when { score <= 1 -> 1; score <= 3 -> 2; else -> 3 }
}

internal fun ManagedLessonLaunchState.item(game: DeviceGame) = BuiltItem(game, level = if (game.generated) fitLevel(game) ?: game.level ?: 1 else game.level)

/** The games of a pack with repeats in a row folded together; null when the tablet does not know them all. */
internal fun ManagedLessonLaunchState.packItems(pack: DeviceLessonTemplate): List<BuiltItem>? {
    if (pack.exercises.isEmpty()) return null
    val byId = games.associateBy { it.id }
    val items = mutableListOf<BuiltItem>()
    pack.exercises.forEach { exercise ->
        val game = exercise.exerciseId?.let(byId::get) ?: return null
        val level = exercise.level ?: game.level
        val last = items.lastOrNull()
        if (last != null && last.game.id == game.id && last.level == level) items[items.lastIndex] = last.copy(count = last.count + 1) else items += BuiltItem(game, 1, level)
    }
    return items
}

/** Games of a past lesson that are still in the library. */
internal fun ManagedLessonLaunchState.lessonItems(lesson: kz.oyla.app.data.remote.dto.ChildLesson): List<BuiltItem> =
    lesson.items.mapNotNull { item -> games.firstOrNull { it.id == item.exerciseId }?.let { BuiltItem(it, item.count, item.level ?: it.level) } }

internal fun packName(lessonName: String?) = lessonName?.removeSuffix(" — изменённое")?.takeUnless { it == "Своё занятие" }

/**
 * The games a lesson opens with, so that the adult only corrects them: the server's plan for the goals, else what the child
 * played last time, else a ready pack of Oyla about [OfferedGames] games long.
 */
internal fun ManagedLessonLaunchState.offer(): OfferedLesson? {
    goalPlan?.let { plan -> goalItems.takeIf { it.isNotEmpty() }?.let { return OfferedLesson(it, plan.name, "подобрано под цели", keepsName = true) } }
    childLessons.orEmpty().sortedByDescending { it.startedAt }.forEach { lesson ->
        val items = lessonItems(lesson)
        if (items.isNotEmpty()) return OfferedLesson(items, packName(lesson.name) ?: "Своё занятие", "повтор занятия ${dayOf(lesson.startedAt)}")
    }
    val last = childId?.let(lastLessons::get)
    templates.firstOrNull { it.id == last?.lessonTemplateId }?.let { pack -> packItems(pack)?.let { return OfferedLesson(it, pack.name, "повтор занятия ${dayOf(last!!.startedAt)}") } }
    return templates.filter { it.ownership == "SYSTEM" }.mapNotNull { pack -> packItems(pack)?.let { pack to it } }
        .minWithOrNull(compareBy({ (_, items) -> abs(items.sumOf { it.count } - OfferedGames) }, { (_, items) -> -items.distinctBy { it.game.activityType }.size }, { (pack, _) -> pack.name }))
        ?.let { (pack, items) -> OfferedLesson(items, pack.name, "готовый набор «${pack.name}»") }
}

/** Games of one section: those for the goals first, then for half-learned skills, different kinds before repeats. */
internal fun ManagedLessonLaunchState.offerFor(domain: String): OfferedLesson? {
    val skills = profile?.categories.orEmpty().firstOrNull { it.code == domain }?.skills.orEmpty().associateBy { it.id }
    fun worth(skill: ChildSkill) = when { skill.isGoal -> 4; (skill.score ?: 0) in 1..3 -> 2; (skill.score ?: 0) == 0 -> 1; else -> 0 }
    val ranked = games.filter { g -> g.skillIds.any(skills::containsKey) }
        .sortedWith(compareByDescending<DeviceGame> { g -> g.skillIds.mapNotNull(skills::get).maxOf(::worth) }.then(ByTitle))
    val first = ranked.distinctBy { it.activityType }
    val chosen = (first + (ranked - first.toSet())).take(OfferedGames)
    if (chosen.isEmpty()) return null
    val name = Oyla.domainShort(domain)
    return OfferedLesson(chosen.map(::item), name, "игры раздела «$name»")
}

/** «6 игр, около 18 минут». */
internal fun lessonSize(games: Int): String {
    val minutes = games * MinutesPerGame
    return "$games ${gamesWord(games)}, около $minutes ${if (minutes % 10 == 1 && minutes % 100 != 11) "минуты" else "минут"}"
}

internal fun goalsWord(n: Int) = when { n % 10 == 1 && n % 100 != 11 -> "цель"; n % 10 in 2..4 && n % 100 !in 12..14 -> "цели"; else -> "целей" }
internal fun timesWord(n: Int) = if (n % 10 in 2..4 && n % 100 !in 12..14) "раза" else "раз"
