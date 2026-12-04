package kz.oyla.server

import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import kz.oyla.server.model.DeviceRole
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import kotlinx.coroutines.withTimeout
import kz.oyla.server.model.dto.ActivateDeviceResponse
import kz.oyla.server.model.dto.AnswerExerciseResponse
import kz.oyla.server.model.dto.AnswerReceivedEvent
import kz.oyla.server.model.dto.ExerciseStateResponse
import kz.oyla.server.model.dto.AuthResponse
import kz.oyla.server.model.dto.ChildDto
import kz.oyla.server.model.dto.ChildLessonAssignmentResponse
import kz.oyla.server.model.dto.CreateActivationCodeResponse
import kz.oyla.server.model.dto.DeviceDto
import kz.oyla.server.model.dto.DeviceLessonResponse
import kz.oyla.server.model.dto.LessonDto
import kz.oyla.server.model.dto.SpecialistDto
import kz.oyla.server.repository.InMemorySaasRepository
import kz.oyla.server.repository.InMemorySessionRepository
import kz.oyla.server.service.SaasConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LessonRoutesTest {
    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }

    @Test fun `managed lesson is scoped to center and completion releases both tablets`() = withServer { sessions, _, _ ->
        val a = register("A", "lesson-a@example.com")
        val b = register("B", "lesson-b@example.com")
        val child = createChild(a.accessToken, "Алихан")
        val specialist = createSpecialist(a.accessToken, "Анна")
        val foreignChild = createChild(b.accessToken, "Чужой")
        val foreignSpecialist = createSpecialist(b.accessToken, "Бек")
        val specialistTablet = activate(createCode(a.accessToken, "Кабинет", DeviceRole.SPECIALIST).activationCode, "lesson-specialist")
        val childTablet = activate(createCode(a.accessToken, "Алихан", DeviceRole.CHILD).activationCode, "lesson-child")
        val otherChildTablet = activate(createCode(a.accessToken, "Другой", DeviceRole.CHILD).activationCode, "lesson-other-child")
        val foreignChildTablet = activate(createCode(b.accessToken, "Чужой планшет", DeviceRole.CHILD).activationCode, "lesson-foreign-child")

        val created = createLesson(specialistTablet.deviceToken, specialist.id, child.id, childTablet.deviceId)
        assertTrue(created.sessionToken.isNotBlank())
        assertTrue(sessions.getManagedLesson(a.activeCenter!!.id.toUuid(), created.sessionId.toUuid()) != null)

        val assignment = client.get("/api/v1/device-lessons/current-assignment") { bearer(childTablet.deviceToken) }
        assertEquals(HttpStatusCode.OK, assignment.status)
        assertEquals(created.sessionId, json.decodeFromString<ChildLessonAssignmentResponse>(assignment.bodyAsText()).sessionId)
        assertEquals(HttpStatusCode.NoContent, client.get("/api/v1/device-lessons/current-assignment") { bearer(otherChildTablet.deviceToken) }.status)

        val history = client.get("/api/v1/lessons") { bearer(a.accessToken) }
        assertEquals(HttpStatusCode.OK, history.status)
        assertEquals(created.sessionId, json.decodeFromString<List<LessonDto>>(history.bodyAsText()).single().id)
        assertFalse(history.bodyAsText().contains("sessionToken"))
        assertFalse(history.bodyAsText().contains("connectionCode"))
        assertEquals(HttpStatusCode.NotFound, client.get("/api/v1/lessons/${created.sessionId}") { bearer(b.accessToken) }.status)
        assertEquals(HttpStatusCode.NotFound, createLessonResponse(specialistTablet.deviceToken, specialist.id, foreignChild.id, childTablet.deviceId).status)
        assertEquals(HttpStatusCode.NotFound, createLessonResponse(specialistTablet.deviceToken, foreignSpecialist.id, child.id, childTablet.deviceId).status)
        assertEquals(HttpStatusCode.Conflict, createLessonResponse(specialistTablet.deviceToken, specialist.id, child.id, foreignChildTablet.deviceId).status)

        assertEquals(HttpStatusCode.Forbidden, createLessonResponse(childTablet.deviceToken, specialist.id, child.id, otherChildTablet.deviceId).status)
        assertEquals(HttpStatusCode.NoContent, client.post("/api/v1/sessions/${created.sessionId}/complete") { bearer(created.sessionToken) }.status)
        assertEquals(HttpStatusCode.NoContent, client.get("/api/v1/device-lessons/current-assignment") { bearer(childTablet.deviceToken) }.status)
        assertEquals(HttpStatusCode.NoContent, client.get("/api/v1/device-lessons/current") { bearer(specialistTablet.deviceToken) }.status)

        // Deleting the people and the child tablet keeps the lesson in the history, still named.
        assertEquals(HttpStatusCode.NoContent, client.delete("/api/v1/children/${child.id}") { bearer(a.accessToken) }.status)
        assertEquals(HttpStatusCode.NoContent, client.delete("/api/v1/specialists/${specialist.id}") { bearer(a.accessToken) }.status)
        assertEquals(HttpStatusCode.NoContent, client.post("/api/v1/devices/${childTablet.deviceId}/unlink") { bearer(a.accessToken) }.status)
        assertEquals(HttpStatusCode.NoContent, client.delete("/api/v1/devices/${childTablet.deviceId}") { bearer(a.accessToken) }.status)
        val kept = json.decodeFromString<List<LessonDto>>(client.get("/api/v1/lessons") { bearer(a.accessToken) }.bodyAsText()).single()
        assertEquals("Алихан", kept.childName)
        assertEquals("Анна", kept.specialistName)
        assertEquals(HttpStatusCode.OK, client.get("/api/v1/lessons/${created.sessionId}") { bearer(a.accessToken) }.status)
    }

    @Test fun `lesson creation rejects wrong role unavailable and busy child tablets`() = withServer { _, _, clock ->
        val owner = register("A", "lesson-reject@example.com")
        val child = createChild(owner.accessToken, "Алихан")
        val specialist = createSpecialist(owner.accessToken, "Анна")
        val specialistTablet = activate(createCode(owner.accessToken, "Кабинет", DeviceRole.SPECIALIST).activationCode, "reject-specialist")
        val childTablet = activate(createCode(owner.accessToken, "Алихан", DeviceRole.CHILD).activationCode, "reject-child")

        assertEquals(HttpStatusCode.Conflict, createLessonResponse(specialistTablet.deviceToken, specialist.id, child.id, specialistTablet.deviceId).status)
        val available = json.decodeFromString<List<DeviceDto>>(client.get("/api/v1/device-lessons/available-child-devices") { bearer(specialistTablet.deviceToken) }.bodyAsText())
        assertEquals(listOf(childTablet.deviceId), available.map { it.id })

        val created = createLesson(specialistTablet.deviceToken, specialist.id, child.id, childTablet.deviceId)
        assertEquals(HttpStatusCode.Conflict, createLessonResponse(specialistTablet.deviceToken, specialist.id, child.id, childTablet.deviceId).status)
        assertTrue(json.decodeFromString<List<DeviceDto>>(client.get("/api/v1/device-lessons/available-child-devices") { bearer(specialistTablet.deviceToken) }.bodyAsText()).isEmpty())

        assertEquals(HttpStatusCode.NoContent, client.post("/api/v1/sessions/${created.sessionId}/complete") { bearer(created.sessionToken) }.status)
        clock.advanceSeconds(91)
        assertTrue(json.decodeFromString<List<DeviceDto>>(client.get("/api/v1/device-lessons/available-child-devices") { bearer(specialistTablet.deviceToken) }.bodyAsText()).isEmpty())
    }

    @Test fun `games template lesson answers MEMORY over HTTP and broadcasts progress`() = withServer { _, _, _ ->
        val owner = register("Игры", "lesson-games@example.com")
        val child = createChild(owner.accessToken, "Алихан")
        val specialist = createSpecialist(owner.accessToken, "Анна")
        val specialistTablet = activate(createCode(owner.accessToken, "Кабинет", DeviceRole.SPECIALIST).activationCode, "games-specialist")
        val childTablet = activate(createCode(owner.accessToken, "Алихан", DeviceRole.CHILD).activationCode, "games-child")
        val response = client.post("/api/v1/device-lessons") { bearer(specialistTablet.deviceToken)
            jsonBody("""{"specialistId":"${specialist.id}","childId":"${child.id}","childDeviceId":"${childTablet.deviceId}","lessonTemplateId":"00000000-0000-0000-0000-000000000501"}""") }
        assertEquals(HttpStatusCode.Created, response.status)
        val lesson = json.decodeFromString<DeviceLessonResponse>(response.bodyAsText())
        assertEquals("Игры Ойлика", lesson.templateName); assertEquals(6, lesson.exerciseCount)
        val childToken = json.decodeFromString<ChildLessonAssignmentResponse>(client.get("/api/v1/device-lessons/current-assignment") { bearer(childTablet.deviceToken) }.bodyAsText()).sessionToken

        val state = json.decodeFromString<ExerciseStateResponse>(client.get("/api/v1/sessions/${lesson.sessionId}/exercise/state") { bearer(lesson.sessionToken) }.bodyAsText())
        val exercise = checkNotNull(state.exercise)
        assertEquals("MEMORY", exercise.activityType); assertEquals(4, exercise.options.size) // V14: «Найди пару» generates 4 pairs (level 2)
        assertEquals(true, exercise.gameConfig?.generate); assertEquals(2, exercise.gameConfig?.level)
        client.post("/api/v1/sessions/${lesson.sessionId}/exercise/show") { bearer(lesson.sessionToken); jsonBody("""{"exerciseId":"${exercise.id}"}""") }
        client.post("/api/v1/sessions/${lesson.sessionId}/exercise/start") { bearer(lesson.sessionToken); jsonBody("""{"sessionExerciseId":"${state.sessionExerciseId}"}""") }
        val fish = exercise.options.first().id

        var received = ""
        client.config { install(WebSockets) }.webSocket("/ws/sessions/${lesson.sessionId}?token=${lesson.sessionToken}") {
            withTimeout(2_000) { incoming.receive() } // STATE_SNAPSHOT
            val answer = client.post("/api/v1/sessions/${lesson.sessionId}/exercise/answer") { bearer(childToken)
                jsonBody("""{"sessionExerciseId":"${state.sessionExerciseId}","selectedOptionId":"$fish","secondaryValue":"$fish","clientEventId":"${java.util.UUID.randomUUID()}"}""") }
            assertEquals(HttpStatusCode.OK, answer.status)
            val body = json.decodeFromString<AnswerExerciseResponse>(answer.bodyAsText())
            assertTrue(body.isCorrect); assertEquals(fish, body.secondaryValue); assertEquals(1, body.progressDone); assertEquals(4, body.progressTotal)
            received = withTimeout(2_000) { (incoming.receive() as Frame.Text).readText() }
        }
        val event = json.decodeFromString<AnswerReceivedEvent>(received)
        assertEquals("ANSWER_RECEIVED", event.type); assertEquals(fish, event.secondaryValue); assertEquals(1, event.progressDone); assertEquals(4, event.progressTotal)

        val childState = json.decodeFromString<ExerciseStateResponse>(client.get("/api/v1/sessions/${lesson.sessionId}/exercise/state") { bearer(childToken) }.bodyAsText())
        assertEquals(listOf(fish), childState.solvedOptionIds); assertEquals(1, childState.progressDone); assertEquals(4, childState.progressTotal)
    }

    @Test fun `specialist builds a lesson of repeated games and reshapes it while it runs`() = withServer { _, _, _ ->
        val owner = register("Сборка", "lesson-built@example.com")
        val child = createChild(owner.accessToken, "Алихан")
        val specialist = createSpecialist(owner.accessToken, "Анна")
        val specialistTablet = activate(createCode(owner.accessToken, "Кабинет", DeviceRole.SPECIALIST).activationCode, "built-specialist")
        val childTablet = activate(createCode(owner.accessToken, "Алихан", DeviceRole.CHILD).activationCode, "built-child")

        val catalog = json.decodeFromString<List<kz.oyla.server.model.dto.DeviceGameDto>>(
            client.get("/api/v1/device-data/game-catalog") { bearer(specialistTablet.deviceToken) }.bodyAsText())
        val memory = catalog.first { it.activityType == "MEMORY" && it.generated }
        val choice = catalog.first { it.activityType == "SINGLE_CHOICE" }
        assertEquals(HttpStatusCode.Forbidden, client.get("/api/v1/device-data/game-catalog") { bearer(childTablet.deviceToken) }.status)

        val created = client.post("/api/v1/device-lessons") { bearer(specialistTablet.deviceToken)
            jsonBody("""{"specialistId":"${specialist.id}","childId":"${child.id}","childDeviceId":"${childTablet.deviceId}","name":"Пары и выбор",
                "items":[{"exerciseId":"${memory.id}","count":3,"level":1},{"exerciseId":"${choice.id}","count":1}]}""") }
        assertEquals(HttpStatusCode.Created, created.status)
        val lesson = json.decodeFromString<DeviceLessonResponse>(created.bodyAsText())
        assertEquals("Пары и выбор", lesson.templateName); assertEquals(4, lesson.exerciseCount)

        val base = "/api/v1/sessions/${lesson.sessionId}/exercise"
        suspend fun plan() = json.decodeFromString<List<kz.oyla.server.model.dto.PlanItemDto>>(client.get("$base/plan") { bearer(lesson.sessionToken) }.bodyAsText())
        val first = plan()
        assertEquals(listOf("MEMORY", "MEMORY", "MEMORY", "SINGLE_CHOICE"), first.map { it.activityType.name })
        assertTrue(first.take(3).all { it.level == 1 })
        // Every repeat is its own generated variant.
        val variants = (0..2).map { position ->
            client.get("/api/v1/sessions/${lesson.sessionId}/exercise/state") { bearer(lesson.sessionToken) }
            first[position].sessionExerciseId
        }
        assertEquals(3, variants.distinct().size)

        // Insert two «Выбор» after the current exercise without leaving it.
        val inserted = client.post("$base/insert") { bearer(lesson.sessionToken)
            jsonBody("""{"items":[{"exerciseId":"${choice.id}","count":2}],"jump":false}""") }
        assertEquals(HttpStatusCode.OK, inserted.status)
        val afterInsert = plan()
        assertEquals(6, afterInsert.size)
        assertEquals(listOf(1, 2, 3, 4, 5, 6), afterInsert.map { it.position })
        assertEquals(first[0].sessionExerciseId, afterInsert.single { it.isCurrent }.sessionExerciseId)
        assertEquals("SINGLE_CHOICE", afterInsert[1].activityType.name)

        // «Ещё раз» on the unfinished current exercise: it is closed as skipped, a fresh MEMORY follows at once.
        val repeated = json.decodeFromString<ExerciseStateResponse>(client.post("$base/repeat") { bearer(lesson.sessionToken)
            jsonBody("""{"currentSessionExerciseId":"${first[0].sessionExerciseId}"}""") }.bodyAsText())
        assertEquals(2, repeated.currentPosition); assertEquals(7, repeated.totalExercises)
        assertEquals("MEMORY", repeated.exercise?.activityType)
        val afterRepeat = plan()
        assertTrue(afterRepeat[0].skipped)
        assertEquals(1, afterRepeat[1].level)

        // Jump forward to the last exercise; done ones cannot be reopened.
        val gone = client.post("$base/goto") { bearer(lesson.sessionToken); jsonBody("""{"sessionExerciseId":"${afterRepeat.last().sessionExerciseId}"}""") }
        assertEquals(HttpStatusCode.OK, gone.status)
        assertEquals(7, json.decodeFromString<ExerciseStateResponse>(gone.bodyAsText()).currentPosition)
        assertEquals(HttpStatusCode.Conflict, client.post("$base/goto") { bearer(lesson.sessionToken); jsonBody("""{"sessionExerciseId":"${afterRepeat[0].sessionExerciseId}"}""") }.status)

        // The child may not reshape the lesson.
        val childToken = json.decodeFromString<ChildLessonAssignmentResponse>(client.get("/api/v1/device-lessons/current-assignment") { bearer(childTablet.deviceToken) }.bodyAsText()).sessionToken
        assertEquals(HttpStatusCode.Forbidden, client.post("$base/insert") { bearer(childToken); jsonBody("""{"items":[{"exerciseId":"${choice.id}"}]}""") }.status)

        // Save the built lesson for the centre and see it among the templates.
        val saved = client.post("/api/v1/device-data/lesson-templates") { bearer(specialistTablet.deviceToken)
            jsonBody("""{"name":"Пары ×3","items":[{"exerciseId":"${memory.id}","count":3}]}""") }
        assertEquals(HttpStatusCode.Created, saved.status)
        val templates = client.get("/api/v1/device-data/lesson-templates") { bearer(specialistTablet.deviceToken) }.bodyAsText()
        assertTrue(templates.contains("Пары ×3"))

        assertEquals(HttpStatusCode.NoContent, client.post("/api/v1/sessions/${lesson.sessionId}/complete") { bearer(lesson.sessionToken) }.status)
        val last = json.decodeFromString<List<kz.oyla.server.model.dto.ChildLastLessonDto>>(
            client.get("/api/v1/device-data/children-last-lessons") { bearer(specialistTablet.deviceToken) }.bodyAsText())
        assertEquals("Пары и выбор", last.single { it.childId == child.id }.lessonName)
    }

    private fun withServer(block: suspend ApplicationTestBuilder.(InMemorySessionRepository, InMemorySaasRepository, MutableClock) -> Unit) = testApplication {
        val sessions = InMemorySessionRepository()
        val tenants = InMemorySaasRepository()
        val clock = MutableClock(Instant.now())
        application {
            module(
                sessionRepository = sessions,
                clock = clock,
                saasRepository = tenants,
                saasConfig = SaasConfig("test-jwt-secret-that-is-long-enough", "test", "test", Duration.ofMinutes(15), Duration.ofDays(30), Duration.ofMinutes(10), Duration.ofSeconds(90), 10, allowPublicRegistration = true)
            )
        }
        block(sessions, tenants, clock)
    }

    private suspend fun ApplicationTestBuilder.register(name: String, email: String): AuthResponse = json.decodeFromString(
        client.post("/api/v1/auth/register-center") { jsonBody("""{"centerName":"$name","firstName":"Алия","email":"$email","password":"Password123"}""") }.bodyAsText()
    )
    private suspend fun ApplicationTestBuilder.createChild(token: String, firstName: String): ChildDto = json.decodeFromString(
        client.post("/api/v1/children") { bearer(token); jsonBody("""{"firstName":"$firstName"}""") }.bodyAsText()
    )
    private suspend fun ApplicationTestBuilder.createSpecialist(token: String, firstName: String): SpecialistDto = json.decodeFromString(
        client.post("/api/v1/specialists") { bearer(token); jsonBody("""{"firstName":"$firstName"}""") }.bodyAsText()
    )
    private suspend fun ApplicationTestBuilder.createCode(token: String, name: String, role: DeviceRole): CreateActivationCodeResponse = json.decodeFromString(
        client.post("/api/v1/devices/activation-codes") { bearer(token); jsonBody("""{"deviceName":"$name","deviceRole":"$role"}""") }.bodyAsText()
    )
    private suspend fun ApplicationTestBuilder.activate(code: String, uid: String): ActivateDeviceResponse = json.decodeFromString(
        client.post("/api/v1/device-auth/activate") { jsonBody("""{"activationCode":"$code","deviceUid":"$uid"}""") }.bodyAsText()
    )
    private suspend fun ApplicationTestBuilder.createLesson(token: String, specialistId: String, childId: String, childDeviceId: String): DeviceLessonResponse {
        val response = createLessonResponse(token, specialistId, childId, childDeviceId)
        assertEquals(HttpStatusCode.Created, response.status)
        return json.decodeFromString(response.bodyAsText())
    }
    private suspend fun ApplicationTestBuilder.createLessonResponse(token: String, specialistId: String, childId: String, childDeviceId: String): HttpResponse =
        client.post("/api/v1/device-lessons") { bearer(token); jsonBody("""{"specialistId":"$specialistId","childId":"$childId","childDeviceId":"$childDeviceId"}""") }
    private fun io.ktor.client.request.HttpRequestBuilder.bearer(token: String) { header(HttpHeaders.Authorization, "Bearer $token") }
    private fun io.ktor.client.request.HttpRequestBuilder.jsonBody(body: String) { contentType(ContentType.Application.Json); setBody(body) }
    private fun String.toUuid() = java.util.UUID.fromString(this)

    private class MutableClock(private var now: Instant) : Clock() {
        override fun instant(): Instant = now
        override fun withZone(zone: ZoneId): Clock = this
        override fun getZone(): ZoneId = ZoneId.of("UTC")
        fun advanceSeconds(seconds: Long) { now = now.plusSeconds(seconds) }
    }
}
