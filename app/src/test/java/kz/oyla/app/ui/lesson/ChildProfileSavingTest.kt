package kz.oyla.app.ui.lesson

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kz.oyla.app.data.local.ActiveSession
import kz.oyla.app.data.local.LastSpecialistStorage
import kz.oyla.app.data.local.SessionStorage
import kz.oyla.app.data.remote.DeviceAuthGateway
import kz.oyla.app.data.remote.NetworkResult
import kz.oyla.app.data.remote.OylaApiClient
import kz.oyla.app.data.remote.dto.ActivateDeviceRequest
import kz.oyla.app.data.remote.dto.ChildLesson
import kz.oyla.app.data.remote.dto.ChildSkill
import kz.oyla.app.data.remote.dto.ChildSkillCategory
import kz.oyla.app.data.remote.dto.ChildSkillProfile
import kz.oyla.app.data.remote.dto.ChildSkillsSaved
import kz.oyla.app.data.remote.dto.DeviceCatalogChild
import kz.oyla.app.data.remote.dto.DeviceCatalogSpecialist
import kz.oyla.app.data.remote.dto.DeviceGame
import kz.oyla.app.data.remote.dto.DeviceHeartbeatRequest
import kz.oyla.app.data.remote.dto.LessonPlanItemInput
import kz.oyla.app.data.remote.dto.SaveChildSkillsRequest
import kz.oyla.app.data.session.SessionRepository
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ChildProfileSavingTest {
    @Before fun main() = Dispatchers.setMain(UnconfinedTestDispatcher())
    @After fun reset() = Dispatchers.resetMain()

    private fun skill(score: Int?) = ChildSkill(id = "k", code = "1", title = "Больше", subdomain = "Числа", score = score, tablet = "FULL")
    private fun profile(score: Int?) = ChildSkillProfile("a", listOf(ChildSkillCategory("ABLLS_08", name = "Речь", total = 1, scored = 1, skills = listOf(skill(score)))))

    private inner class Gateway(val answer: suspend () -> NetworkResult<ChildSkillsSaved>) : DeviceAuthGateway {
        val requests = mutableListOf<SaveChildSkillsRequest>()
        override suspend fun activate(request: ActivateDeviceRequest) = NetworkResult.NetworkError
        override suspend fun me(deviceToken: String) = NetworkResult.NetworkError
        override suspend fun heartbeat(deviceToken: String, request: DeviceHeartbeatRequest) = NetworkResult.NetworkError
        override suspend fun children(deviceToken: String) = NetworkResult.Success(listOf(DeviceCatalogChild(id = "a", firstName = "Амир", status = "ACTIVE")))
        override suspend fun specialists(deviceToken: String) = NetworkResult.Success(listOf(DeviceCatalogSpecialist(id = "s", firstName = "Айгерим", status = "ACTIVE")))
        override suspend fun lessonTemplates(deviceToken: String) = NetworkResult.Success(emptyList<kz.oyla.app.data.remote.dto.DeviceLessonTemplate>())
        override suspend fun gameCatalog(deviceToken: String) = NetworkResult.Success(listOf(DeviceGame("g", "Пары", "MEMORY", "SYSTEM", generated = true, level = 1)))
        override suspend fun childSkills(deviceToken: String, childId: String) = NetworkResult.Success(profile(1))
        override suspend fun childLessons(deviceToken: String, childId: String) = NetworkResult.Success(listOf(
            ChildLesson("l", "Под цели", startedAt = "2026-12-22T05:30:00Z", items = listOf(LessonPlanItemInput("g", 2, 3), LessonPlanItemInput("gone", 1)))))
        override suspend fun saveChildSkills(deviceToken: String, childId: String, request: SaveChildSkillsRequest): NetworkResult<ChildSkillsSaved> { requests += request; return answer() }
    }
    private object Storage : SessionStorage, LastSpecialistStorage {
        override suspend fun getOrCreateDeviceId() = "d"
        override suspend fun saveActiveSession(session: ActiveSession) = Unit
        override suspend fun getActiveSession(): ActiveSession? = null
        override suspend fun clearActiveSession() = Unit
        override suspend fun getLastSpecialistId(): String? = null
        override suspend fun saveLastSpecialistId(id: String) = Unit
    }
    private fun opened(gateway: Gateway) = ManagedLessonLaunchViewModel(gateway, "t", SessionRepository(OylaApiClient("http://127.0.0.1:1"), Storage), Storage).apply {
        loadCatalog(force = true); selectChild("a"); openSection("ABLLS_08")
    }

    @Test
    fun `saved marks replace the profile and the draft is gone`() {
        val gateway = Gateway { NetworkResult.Success(ChildSkillsSaved(profile(3), "NOT_LINKED")) }
        val model = opened(gateway)
        assertEquals("Числа", model.uiState.value.openSubsection)
        model.tapSeed(skill(1), 3); model.saveSkills()
        val state = model.uiState.value
        assertEquals("s", gateway.requests.single().specialistId)
        assertEquals(0, state.draft.count); assertEquals(3, state.profile!!.allSkills().single().score)
        assertEquals("Сохранено сегодня, Айгерим", state.skillsSaved); assertEquals(HubPane.SECTION, state.pane)
        model.saveSkills()
        assertEquals("nothing left to send", 1, gateway.requests.size)
    }

    @Test
    fun `without a connection or on an older server the marks stay on the screen`() {
        val answers = ArrayDeque<NetworkResult<ChildSkillsSaved>>(listOf(NetworkResult.NetworkError, NetworkResult.HttpError(405), NetworkResult.HttpError(404, "CHILD_NOT_FOUND", "Ребёнок не найден")))
        val model = opened(Gateway { answers.removeFirst() })
        model.tapSeed(skill(1), 3)
        val said = List(3) { model.saveSkills(thenLeave = true); model.uiState.value.errorMessage }
        assertTrue(said[0]!!.startsWith("Нет соединения")); assertTrue(said[1]!!.startsWith("Сервер ещё не умеет")); assertEquals("Ребёнок не найден", said[2])
        assertEquals(1, model.uiState.value.draft.count); assertEquals(HubPane.SECTION, model.uiState.value.pane)
    }

    @Test
    fun `leaving with unsaved marks asks first`() {
        val model = opened(Gateway { NetworkResult.Success(ChildSkillsSaved(profile(3), "FAILED", "CRM сейчас недоступна")) })
        model.tapSeed(skill(1), 3); model.back()
        assertTrue(model.uiState.value.askToSave); assertEquals(HubPane.SECTION, model.uiState.value.pane)
        model.stayInSection(); assertEquals(1, model.uiState.value.draft.count)
        model.back(); model.saveSkills(thenLeave = true)
        assertEquals(HubPane.CHILD, model.uiState.value.pane); assertTrue(model.uiState.value.skillsSaved!!.contains("В CRM не ушло"))
        model.openSection("ABLLS_08"); model.back(); assertEquals("nothing changed: no question", HubPane.CHILD, model.uiState.value.pane)
        model.openSection("ABLLS_08"); model.tapSeed(skill(3), 1); model.back(); model.leaveWithoutSaving()
        assertEquals(0, model.uiState.value.draft.count); assertEquals(3, model.uiState.value.profile!!.allSkills().single().score)
    }

    @Test
    fun `nothing changes or leaves while the marks are on their way`() {
        val gate = CompletableDeferred<Unit>()
        val gateway = Gateway { gate.await(); NetworkResult.Success(ChildSkillsSaved(profile(3), "NOT_LINKED")) }
        val model = opened(gateway)
        model.tapSeed(skill(1), 3); model.saveSkills()
        model.saveSkills(); model.tapSeed(skill(1), 4); model.back()
        assertEquals(1, gateway.requests.size); assertEquals(3, model.uiState.value.draft.marks["k"]); assertEquals(HubPane.SECTION, model.uiState.value.pane)
        gate.complete(Unit)
        assertEquals(0, model.uiState.value.draft.count)
    }

    @Test
    fun `a past lesson goes into the builder without the games that are gone`() {
        val model = opened(Gateway { NetworkResult.NetworkError })
        model.back(); model.openLessons(); model.repeatLesson(model.uiState.value.childLessons!!.single())
        val state = model.uiState.value
        assertEquals(listOf(Triple("g", 2, 3)), state.queue.map { Triple(it.game.id, it.count, it.level) })
        assertEquals("Под цели", state.builtLessonName); assertEquals(HubPane.BUILD, state.pane); assertEquals(HubPane.LESSONS, state.backPane)
        assertNull(state.errorMessage); assertEquals("повтор занятия ${dayOf("2026-12-22T05:30:00Z")}", state.untouchedOffer!!.note)
        // Nobody touched the repeated games: «Собрать занятие» offers anew. Games changed by hand stay.
        model.buildLesson(); assertTrue(model.uiState.value.untouchedOffer != null); assertEquals(HubPane.CHILD, model.uiState.value.backPane)
        model.repeatLesson(state.childLessons!!.single()); model.changeCount(0, 1); model.buildLesson()
        assertEquals(3, model.uiState.value.queue.single().count); assertNull(model.uiState.value.untouchedOffer)
        assertEquals("Под цели — изменённое", model.uiState.value.builtLessonName)
    }
}
