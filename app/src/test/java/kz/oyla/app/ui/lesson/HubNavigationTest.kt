package kz.oyla.app.ui.lesson

import kz.oyla.app.data.remote.dto.ChildLastLesson
import kz.oyla.app.data.remote.dto.DeviceCatalogChild
import kz.oyla.app.data.remote.dto.DeviceGame
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HubNavigationTest {
    private fun child(id: String, name: String) = DeviceCatalogChild(id = id, firstName = name, status = "ACTIVE")
    private val state = ManagedLessonLaunchState(children = listOf(child("a", "Амир"), child("b", "Алихан"), child("c", "Дана")))

    @Test
    fun `the tablet opens on the start screen and has nowhere to go back from it`() {
        assertEquals(HubPane.START, state.shownPane)
        assertNull(state.backPane)
    }

    @Test
    fun `the cabinet and the builder without a child fall back to the children list`() {
        assertEquals(HubPane.HOME, state.copy(pane = HubPane.CHILD).shownPane)
        assertEquals(HubPane.HOME, state.copy(pane = HubPane.BUILD).shownPane)
        assertEquals(HubPane.PACKS, state.copy(pane = HubPane.PACKS).shownPane)
    }

    @Test
    fun `back leads to the screen the lesson was started from`() {
        assertEquals(HubPane.WHO, state.copy(childId = "a", pane = HubPane.BUILD, lessonBack = HubPane.WHO).backPane)
        assertEquals("the list of games and the packs return to the lesson", HubPane.BUILD, state.copy(childId = "a", pane = HubPane.GAMES, lessonBack = HubPane.WHO).backPane)
        assertEquals(HubPane.BUILD, state.copy(childId = "a", pane = HubPane.PACKS, games = listOf(DeviceGame("g", "Пары", "MEMORY", "SYSTEM"))).backPane)
        assertEquals("a pack was chosen first", HubPane.PACKS, state.copy(pane = HubPane.WHO, packForLesson = "p").backPane)
        assertEquals(HubPane.CHILD, state.copy(childId = "a", pane = HubPane.BUILD).backPane)
        assertEquals(HubPane.START, state.copy(pane = HubPane.PACKS, lessonBack = HubPane.START).backPane)
        assertEquals(HubPane.START, state.copy(pane = HubPane.WHO).backPane)
    }

    @Test
    fun `those who played last are offered first, the rest by name`() {
        val lesson = ChildLastLesson(childId = "c", startedAt = "2026-12-20T10:00:00Z", exerciseCount = 5, status = "COMPLETED")
        assertEquals(listOf("c", "b", "a"), state.copy(lastLessons = mapOf("c" to lesson)).recentChildren.map { it.id })
    }

    @Test
    fun `search finds any part of the name, in any order, also typed without Kazakh letters`() {
        val list = listOf(child("a", "Әйгерім").copy(lastName = "Қасымова"), child("b", "Алёна"), child("c", "Данияр"))
        assertEquals(listOf("a"), list.named("айгерим").map { it.id })
        assertEquals(listOf("a"), list.named(" касым Әйг ").map { it.id })
        assertEquals(listOf("b"), list.named("алена").map { it.id })
        assertEquals(listOf("a", "b", "c"), list.named("  ").map { it.id })
        assertEquals(emptyList<String>(), list.named("дана").map { it.id })
    }

    @Test
    fun `the first twelve children get twelve different friends`() {
        val friends = List(13) { ChildFriend.of(child("same", "Амир").copy(friendNumber = it)) }
        assertEquals(12, friends.take(12).toSet().size)
        assertEquals(friends[0], friends[12])
    }

    @Test
    fun `on an older server friends go by the id and spread over the whole family`() {
        val random = java.util.Random(7)
        val used = List(600) { ChildFriend.of(child(java.util.UUID(random.nextLong(), random.nextLong()).toString(), "")) }.groupingBy { it }.eachCount()
        assertEquals(ChildFriend.entries.size, used.size)
        assertEquals(true, used.values.all { it in 25..80 })
    }
}
