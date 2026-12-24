package kz.oyla.app.ui.lesson

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kz.oyla.app.data.remote.dto.ChildLesson
import kz.oyla.app.data.remote.dto.ChildSkill
import kz.oyla.app.data.remote.dto.ChildSkillCategory
import kz.oyla.app.data.remote.dto.ChildSkillProfile
import kz.oyla.app.data.remote.dto.LessonMarkInput
import kz.oyla.app.data.remote.dto.SaveChildSkillsRequest
import kz.oyla.app.ui.theme.Oyla

/** As on the server: how many skills a child may learn at once. */
internal const val MaxGoals = 10

private val ScoreWords = listOf("ещё нет", "начинает", "с помощью", "почти освоено", "освоено")
internal fun scoreWord(score: Int?): String = score?.let { ScoreWords[it.coerceIn(0, 4)] } ?: "не смотрели"

/** Marks and goals changed in the profile and not yet saved. Only real differences from the saved profile stay in it. */
data class SkillDraft(val marks: Map<String, Int> = emptyMap(), val goals: Map<String, Boolean> = emptyMap()) {
    val count get() = (marks.keys + goals.keys).size
    fun score(skill: ChildSkill): Int? = marks[skill.id] ?: skill.score
    fun isGoal(skill: ChildSkill): Boolean = goals[skill.id] ?: skill.isGoal
    fun changes(skill: ChildSkill) = skill.id in marks || skill.id in goals

    /** A tap on seed [seed] (1…4) sets that score; on the last filled seed it takes one away, so 0 can be reached. */
    fun tapSeed(skill: ChildSkill, seed: Int): SkillDraft {
        val score = if (score(skill) == seed) seed - 1 else seed
        return copy(marks = if (score == skill.score) marks - skill.id else marks + (skill.id to score))
    }
    fun toggleGoal(skill: ChildSkill): SkillDraft {
        val goal = !isGoal(skill)
        return copy(goals = if (goal == skill.isGoal) goals - skill.id else goals + (skill.id to goal))
    }
    fun request(specialistId: String) = SaveChildSkillsRequest(specialistId, marks.map { LessonMarkInput(it.key, it.value) },
        goals.filterValues { it }.keys.toList(), goals.filterValues { !it }.keys.toList())
}

internal fun ChildSkillProfile.allSkills(): List<ChildSkill> = categories.flatMap { it.skills }
internal fun ChildSkillProfile.scored() = categories.sumOf { it.scored }

/** Share of the points the skills have, 0…1: how much of a petal is coloured. */
internal fun pointShare(skills: List<ChildSkill>): Float {
    val max = skills.sumOf { it.maxScore }
    return if (max == 0) 0f else skills.sumOf { it.score ?: 0 }.toFloat() / max
}

/** Petals 1…14 of the profile. */
internal fun petals(profile: ChildSkillProfile): List<Float> {
    val byNumber = profile.categories.associateBy { Oyla.domainNumber(it.code) }
    return (1..14).map { pointShare(byNumber[it]?.skills.orEmpty()) }
}

/** The four colours of the flower. */
internal enum class SkillGroup(val title: String, val domains: Set<Int>) {
    BODY("Тело", setOf(1, 2, 3)), SPEECH("Речь", setOf(4, 5, 8, 9)), MIND("Мышление", setOf(6, 7, 13, 14)), SOCIAL("Общение", setOf(10, 11, 12));

    companion object { fun of(domain: Int) = entries.firstOrNull { domain in it.domains } ?: MIND }
}

internal fun groupShare(profile: ChildSkillProfile, group: SkillGroup): Float =
    pointShare(profile.categories.filter { Oyla.domainNumber(it.code) in group.domains }.flatMap { it.skills })

/** Subsections of a domain in the map's order; with [tabletOnly] only skills the tablet can train. */
internal fun subsections(category: ChildSkillCategory, tabletOnly: Boolean): List<Pair<String, List<ChildSkill>>> =
    category.skills.filter { !tabletOnly || it.tablet != "NONE" }.groupBy { it.subdomain.ifBlank { category.name } }.toList()

/** Which subsection to open first: with a goal in it, else with something half-learned, else the first. */
internal fun startSubsection(list: List<Pair<String, List<ChildSkill>>>): String? =
    (list.firstOrNull { (_, s) -> s.any { it.isGoal } } ?: list.firstOrNull { (_, s) -> s.any { (it.score ?: 0) in 1..3 } } ?: list.firstOrNull())?.first

internal fun gamesWord(n: Int): String = when {
    n % 10 == 1 && n % 100 != 11 -> "игра"
    n % 10 in 2..4 && n % 100 !in 12..14 -> "игры"
    else -> "игр"
}

/** «6 игр из 6, 18 мин». */
internal fun lessonHead(lesson: ChildLesson): String {
    val done = lesson.games.count { it.done }
    val minutes = (lesson.durationMs + 30_000) / 60_000
    return "$done ${gamesWord(done)} из ${lesson.games.size}" + if (minutes > 0) ", $minutes мин" else ""
}

/** «6 игр из 6, 4 без помощи». */
internal fun lessonLine(lesson: ChildLesson): String {
    val done = lesson.games.count { it.done }
    val alone = lesson.games.count { it.result == "SOLVED" && it.helpLevel == kz.oyla.app.data.remote.dto.HelpLevel.SELF }
    return "$done ${gamesWord(done)} из ${lesson.games.size}" + if (alone > 0) ", $alone без помощи" else ""
}

private val Ru = Locale("ru")
private val InMonth = listOf("январе", "феврале", "марте", "апреле", "мае", "июне", "июле", "августе", "сентябре", "октябре", "ноябре", "декабре")

private fun at(iso: String, zone: ZoneId) = runCatching { Instant.parse(iso).atZone(zone) }.getOrNull()

/** «22 декабря»; another year is named too. */
internal fun dayOf(iso: String, today: LocalDate = LocalDate.now(), zone: ZoneId = ZoneId.systemDefault()): String {
    val date = at(iso, zone)?.toLocalDate() ?: return iso.take(10)
    return date.format(DateTimeFormatter.ofPattern(if (date.year == today.year) "d MMMM" else "d MMMM yyyy", Ru))
}

/** «Занимались сегодня», «вчера» or the date. */
internal fun playedOn(iso: String, today: LocalDate = LocalDate.now(), zone: ZoneId = ZoneId.systemDefault()): String = when (at(iso, zone)?.toLocalDate()) {
    today -> "Занимались сегодня"
    today.minusDays(1) -> "Занимались вчера"
    else -> "Занимались ${dayOf(iso, today, zone)}"
}

/** «вторник, 10:30». */
internal fun weekdayOf(iso: String, zone: ZoneId = ZoneId.systemDefault()): String = at(iso, zone)?.format(DateTimeFormatter.ofPattern("EEEE, HH:mm", Ru)).orEmpty()

/** «4 в декабре»: lessons of the month of the newest one. */
internal fun lessonsInMonth(lessons: List<ChildLesson>, zone: ZoneId = ZoneId.systemDefault()): String? {
    val dates = lessons.mapNotNull { at(it.startedAt, zone) }
    val last = dates.maxOrNull() ?: return null
    return "${dates.count { it.year == last.year && it.month == last.month }} в ${InMonth[last.monthValue - 1]}"
}
