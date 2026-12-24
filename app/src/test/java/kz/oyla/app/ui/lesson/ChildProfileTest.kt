package kz.oyla.app.ui.lesson

import java.time.LocalDate
import java.time.ZoneId
import kz.oyla.app.data.remote.dto.ChildLesson
import kz.oyla.app.data.remote.dto.ChildLessonGame
import kz.oyla.app.data.remote.dto.ChildSkill
import kz.oyla.app.data.remote.dto.ChildSkillCategory
import kz.oyla.app.data.remote.dto.ChildSkillProfile
import kz.oyla.app.data.remote.dto.DeviceCatalogChild
import kz.oyla.app.data.remote.dto.HelpLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChildProfileTest {
    private fun skill(id: String, score: Int? = null, goal: Boolean = false, sub: String = "Числа", tablet: String = "FULL") =
        ChildSkill(id = id, code = id, title = "Навык $id", subdomain = sub, score = score, isGoal = goal, tablet = tablet)
    private fun lesson(at: String, vararg games: ChildLessonGame, ms: Long = 0) = ChildLesson("l$at", startedAt = at, games = games.toList(), durationMs = ms)
    private fun game(result: String, help: HelpLevel = HelpLevel.SELF) = ChildLessonGame("Игра", "MEMORY", result, help)
    private val zone = ZoneId.of("Asia/Almaty")

    @Test
    fun `a tap on a seed sets the score and on the last filled one takes a step back`() {
        val s = skill("a", 2)
        val three = SkillDraft().tapSeed(s, 3)
        assertEquals(3, three.score(s)); assertEquals(1, three.count)
        assertEquals("back to what is saved: nothing to save", 0, three.tapSeed(s, 3).count)
        assertEquals(0, SkillDraft().tapSeed(s, 1).tapSeed(s, 1).score(s))
    }

    @Test
    fun `a skill nobody looked at can be marked as not yet`() {
        val s = skill("a")
        assertNull(SkillDraft().score(s))
        val zero = SkillDraft().tapSeed(s, 1).tapSeed(s, 1)
        assertEquals(0, zero.score(s)); assertTrue(zero.changes(s))
        assertEquals("не смотрели", scoreWord(s.score)); assertEquals("ещё нет", scoreWord(zero.score(s)))
    }

    @Test
    fun `goals are sent as differences and a skill changed twice counts once`() {
        val a = skill("a", 1, goal = true); val b = skill("b", 0)
        val draft = SkillDraft().toggleGoal(a).toggleGoal(b).tapSeed(b, 2)
        assertEquals(2, draft.count)
        val request = draft.request("s")
        assertEquals(listOf("b"), request.addGoals); assertEquals(listOf("a"), request.removeGoals)
        assertEquals(listOf("b" to 2), request.marks.map { it.skillId to it.score })
        assertFalse(draft.toggleGoal(a).changes(a))
    }

    @Test
    fun `a petal is coloured by points, not only by learned skills`() {
        val profile = ChildSkillProfile("c", listOf(ChildSkillCategory("ABLLS_08", name = "Речь", total = 2, skills = listOf(skill("a", 4), skill("b", 2)))))
        assertEquals(0.75f, petals(profile)[7]); assertEquals(0f, petals(profile)[0]); assertEquals(14, petals(profile).size)
        assertEquals(0.75f, groupShare(profile, SkillGroup.SPEECH)); assertEquals(0f, groupShare(profile, SkillGroup.BODY))
        assertEquals(14, SkillGroup.entries.flatMap { it.domains }.toSet().size)
    }

    @Test
    fun `a section opens where the goal is, then where something is half learned`() {
        val plain = "A" to listOf(skill("a", 4)); val half = "B" to listOf(skill("b", 2)); val goal = "C" to listOf(skill("c", 0, goal = true))
        assertEquals("C", startSubsection(listOf(plain, half, goal))); assertEquals("B", startSubsection(listOf(plain, half)))
        assertEquals("A", startSubsection(listOf(plain))); assertNull(startSubsection(emptyList()))
        val category = ChildSkillCategory("1", name = "Раздел", total = 2, skills = listOf(skill("a", sub = "X", tablet = "NONE"), skill("b", sub = "Y")))
        assertEquals(listOf("X", "Y"), subsections(category, false).map { it.first }); assertEquals(listOf("Y"), subsections(category, true).map { it.first })
    }

    @Test
    fun `past lessons are told in words`() {
        val l = lesson("2026-12-22T05:30:00Z", game("SOLVED"), game("SOLVED", HelpLevel.HAND), game("PLAYED"), game("SKIPPED"), game("NOT_REACHED"), ms = 18 * 60_000L)
        assertEquals("3 игры из 5, 18 мин", lessonHead(l)); assertEquals("3 игры из 5, 1 без помощи", lessonLine(l))
        val today = LocalDate.of(2026, 12, 24)
        assertEquals("22 декабря", dayOf(l.startedAt, today, zone)); assertEquals("вторник, 10:30", weekdayOf(l.startedAt, zone))
        assertEquals("Занимались 22 декабря", playedOn(l.startedAt, today, zone))
        // Almaty is ahead of UTC: a late UTC evening is already the next day.
        assertEquals("Занимались сегодня", playedOn("2026-12-23T20:00:00Z", today, zone)); assertEquals("Занимались вчера", playedOn("2026-12-23T05:00:00Z", today, zone))
        assertEquals("3 декабря 2025", dayOf("2025-12-03T05:00:00Z", today, zone))
        assertEquals("2 в декабре", lessonsInMonth(listOf(l, lesson("2026-12-01T05:00:00Z"), lesson("2026-11-30T05:00:00Z")), zone))
        assertNull(lessonsInMonth(emptyList(), zone))
        assertEquals(listOf("игра", "игры", "игр", "игр", "игра"), listOf(1, 3, 5, 12, 21).map(::gamesWord))
    }

    @Test
    fun `a section and the lessons lead back to the profile`() {
        val state = ManagedLessonLaunchState(children = listOf(DeviceCatalogChild(id = "a", firstName = "Амир", status = "ACTIVE")), childId = "a")
        assertEquals(HubPane.CHILD, state.copy(pane = HubPane.SECTION).backPane); assertEquals(HubPane.CHILD, state.copy(pane = HubPane.LESSONS).backPane)
        assertEquals(HubPane.SECTION, state.copy(pane = HubPane.BUILD, lessonBack = HubPane.SECTION).backPane)
        assertEquals(HubPane.HOME, state.copy(childId = null, pane = HubPane.SECTION).shownPane)
    }
}
