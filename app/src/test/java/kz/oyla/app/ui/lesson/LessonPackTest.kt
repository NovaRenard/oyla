package kz.oyla.app.ui.lesson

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
import kz.oyla.app.data.remote.dto.ChildSkill
import kz.oyla.app.data.remote.dto.ChildSkillCategory
import kz.oyla.app.data.remote.dto.ChildSkillProfile
import kz.oyla.app.data.remote.dto.DeviceCatalogChild
import kz.oyla.app.data.remote.dto.DeviceCatalogSpecialist
import kz.oyla.app.data.remote.dto.DeviceGame
import kz.oyla.app.data.remote.dto.DeviceHeartbeatRequest
import kz.oyla.app.data.remote.dto.DeviceLessonTemplate
import kz.oyla.app.data.remote.dto.DeviceTemplateExercise
import kz.oyla.app.data.remote.dto.GoalPlan
import kz.oyla.app.data.remote.dto.GoalPlanGoal
import kz.oyla.app.data.remote.dto.LessonPlanItemInput
import kz.oyla.app.data.session.SessionRepository
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LessonPackTest {
    @Before fun main() = Dispatchers.setMain(UnconfinedTestDispatcher())
    @After fun reset() = Dispatchers.resetMain()

    private fun game(id: String, type: String, vararg skills: String) = DeviceGame(id, id, type, "SYSTEM", generated = true, level = 1, skillIds = skills.toList())
    private val games = listOf(game("pairs", "MEMORY", "more"), game("odd", "ODD_ONE", "more"), game("word", "WORD_BUILD", "read"), game("clock", "CLOCK"))
    private fun skill(id: String, score: Int?, goal: Boolean = false) = ChildSkill(id = id, code = id, title = id, subdomain = "Раздел", score = score, isGoal = goal, tablet = "FULL")
    private val map = ChildSkillProfile("a", listOf(
        ChildSkillCategory("ABLLS_08", name = "Речь", total = 1, scored = 1, skills = listOf(skill("more", 0, goal = true))),
        ChildSkillCategory("ABLLS_13", name = "Чтение", total = 1, scored = 1, skills = listOf(skill("read", 4)))))
    private fun pack(id: String, vararg ids: String) = DeviceLessonTemplate(id, "Набор $id", ownership = "SYSTEM", exerciseCount = ids.size, exercises = ids.map { DeviceTemplateExercise(it, "MEMORY", it, 1) })

    private inner class Gateway(val plan: GoalPlan?, val profile: ChildSkillProfile? = map, val catalog: List<DeviceGame> = games) : DeviceAuthGateway {
        override suspend fun activate(request: ActivateDeviceRequest) = NetworkResult.NetworkError
        override suspend fun me(deviceToken: String) = NetworkResult.NetworkError
        override suspend fun heartbeat(deviceToken: String, request: DeviceHeartbeatRequest) = NetworkResult.NetworkError
        override suspend fun children(deviceToken: String) = NetworkResult.Success(listOf("a", "b").map { DeviceCatalogChild(id = it, firstName = it, status = "ACTIVE") })
        override suspend fun specialists(deviceToken: String) = NetworkResult.Success(listOf(DeviceCatalogSpecialist(id = "s", firstName = "Айгерим", status = "ACTIVE")))
        override suspend fun lessonTemplates(deviceToken: String) = NetworkResult.Success(listOf(pack("p", "pairs", "pairs", "word"), pack("strange", "unknown")))
        override suspend fun gameCatalog(deviceToken: String) = NetworkResult.Success(catalog)
        override suspend fun childSkills(deviceToken: String, childId: String) = profile?.let { NetworkResult.Success(it) } ?: NetworkResult.NetworkError
        override suspend fun goalPlan(deviceToken: String, childId: String) = plan?.let { NetworkResult.Success(it) } ?: NetworkResult.NetworkError
    }
    private object Storage : SessionStorage, LastSpecialistStorage {
        override suspend fun getOrCreateDeviceId() = "d"
        override suspend fun saveActiveSession(session: ActiveSession) = Unit
        override suspend fun getActiveSession(): ActiveSession? = null
        override suspend fun clearActiveSession() = Unit
        override suspend fun getLastSpecialistId(): String? = null
        override suspend fun saveLastSpecialistId(id: String) = Unit
    }
    private fun model(gateway: Gateway) = ManagedLessonLaunchViewModel(gateway, "t", SessionRepository(OylaApiClient("http://127.0.0.1:1"), Storage), Storage).apply { loadCatalog(force = true) }
    private val goals = GoalPlan("a", listOf(GoalPlanGoal("more", "1", "Больше", exerciseIds = listOf("pairs", "odd"))), listOf(LessonPlanItemInput("odd", 2, 1), LessonPlanItemInput("pairs")))
    private val ManagedLessonLaunchViewModel.ids get() = uiState.value.queue.map { it.game.id }

    @Test
    fun `a child is chosen and the games for the goals are already in the lesson`() {
        val model = model(Gateway(goals)); model.setPane(HubPane.WHO); model.pickForLesson("a")
        val state = model.uiState.value
        assertEquals(HubPane.BUILD, state.shownPane); assertEquals(listOf("odd", "pairs"), model.ids); assertEquals("Под цели", state.builtLessonName)
        assertEquals("подобрано под цели", state.untouchedOffer!!.note); assertEquals("3 игры, около 9 минут", lessonSize(state.queueTotal))
        model.back(); assertEquals(HubPane.WHO, model.uiState.value.pane)
    }

    @Test
    fun `without goals and past lessons a ready pack is offered, repeats folded`() {
        val model = model(Gateway(null)); model.pickForLesson("a")
        assertEquals(listOf("pairs" to 2, "word" to 1), model.uiState.value.queue.map { it.game.id to it.count })
        assertEquals("готовый набор «Набор p»", model.uiState.value.untouchedOffer!!.note)
    }

    @Test
    fun `a game is replaced in its place, moved and taken away`() {
        val model = model(Gateway(goals)); model.pickForLesson("a")
        model.openGame(0); model.chooseGames(swap = true)
        assertEquals(HubPane.GAMES, model.uiState.value.pane); assertEquals(0, model.uiState.value.swapGame)
        model.tapGame(games[2])
        assertEquals(listOf("word", "pairs"), model.ids); assertEquals(HubPane.BUILD, model.uiState.value.pane); assertNull(model.uiState.value.swapGame)
        model.openGame(0); model.moveOpenGame(1); assertEquals(listOf("pairs", "word"), model.ids); assertEquals(1, model.uiState.value.openGame)
        model.back(); assertNull(model.uiState.value.openGame); assertEquals("the first back only closes the game", HubPane.BUILD, model.uiState.value.pane)
        model.openGame(1); model.dropOpenGame(); assertEquals(listOf("pairs"), model.ids)
        model.chooseGames(); model.tapGame(games[3]); assertEquals(listOf("pairs", "clock"), model.ids); assertEquals(HubPane.GAMES, model.uiState.value.pane)
        model.tapGame(games[3]); assertEquals(listOf("pairs"), model.ids)
    }

    @Test
    fun `a pack from the first screen asks who plays, then fills the lesson`() {
        val model = model(Gateway(goals)); model.browsePacks(); model.takePack("p")
        assertEquals(HubPane.WHO, model.uiState.value.pane)
        model.back(); assertEquals(HubPane.PACKS, model.uiState.value.pane); assertNull(model.uiState.value.packForLesson)
        model.takePack("p"); model.pickForLesson("a")
        assertEquals("the pack, not the goals", listOf("pairs", "word"), model.ids); assertEquals(HubPane.BUILD, model.uiState.value.pane)
    }

    @Test
    fun `a pack with a game this tablet does not know is played whole`() {
        val model = model(Gateway(goals)); model.pickForLesson("a"); model.takePack("strange")
        assertEquals("strange", model.uiState.value.wholePack!!.id); assertTrue(model.ids.isEmpty())
        model.tapGame(games[0]); assertNull("a game added by hand starts an own lesson", model.uiState.value.wholePack)
    }

    @Test
    fun `an older server without single games still leads to the packs`() {
        val model = model(Gateway(null, catalog = emptyList())); model.pickForLesson("a")
        assertEquals(HubPane.PACKS, model.uiState.value.pane)
        model.takePack("p"); assertEquals("p", model.uiState.value.wholePack!!.id)
    }

    @Test
    fun `another child does not get the games of the previous one`() {
        val model = model(Gateway(goals)); model.pickForLesson("a"); model.changeCount(0, 1)
        model.pickForLesson("b")
        assertEquals("b", model.uiState.value.childId); assertEquals(2, model.uiState.value.queue.first().count)
    }

    @Test
    fun `shelves follow the goals and the flower, and the level follows the marks`() {
        val state = model(Gateway(goals)).apply { pickForLesson("a") }.uiState.value
        assertEquals(listOf("more"), state.shelves(GamesTab.GOALS).map { it.title })
        assertEquals(listOf(GamesTab.GOALS, GamesTab.SPEECH, GamesTab.MIND, GamesTab.ALL), state.tabs())
        assertEquals("no game is lost", games.map { it.id }.toSet(), state.shelves(GamesTab.ALL).flatMap { it.games }.map { it.id }.toSet())
        assertEquals(1, state.fitLevel(games[0])); assertEquals(3, state.fitLevel(games[2])); assertNull(state.fitLevel(games[3]))
        assertEquals(listOf("word"), state.offerFor("ABLLS_13")!!.items.map { it.game.id })
    }

    @Test
    fun `minutes and games are said in good Russian`() {
        assertEquals("1 игра, около 3 минут", lessonSize(1)); assertEquals("7 игр, около 21 минуты", lessonSize(7))
        assertEquals(listOf("раз", "раза", "раз", "раз"), listOf(1, 3, 5, 12).map(::timesWord))
    }
}
