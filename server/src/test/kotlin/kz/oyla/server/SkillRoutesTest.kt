package kz.oyla.server

import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.put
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
import kz.oyla.server.model.ActivityType
import kz.oyla.server.model.SkillLevel
import kz.oyla.server.model.SystemSkillCatalog
import kz.oyla.server.model.dto.AuthResponse
import kz.oyla.server.model.dto.ChildDto
import kz.oyla.server.model.dto.ChildLessonDto
import kz.oyla.server.model.dto.ChildSkillProfileDto
import kz.oyla.server.model.dto.ChildSkillsSavedDto
import kz.oyla.server.model.dto.ContentExerciseDto
import kz.oyla.server.model.dto.ExerciseSkillsDto
import kz.oyla.server.model.dto.SkillAssessmentDto
import kz.oyla.server.model.dto.SkillAssessmentSummaryDto
import kz.oyla.server.model.dto.SkillCategoryDto
import kz.oyla.server.model.dto.SkillGoalDto
import kz.oyla.server.repository.InMemorySaasRepository
import kz.oyla.server.repository.InMemorySessionRepository
import kz.oyla.server.service.SaasConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SkillRoutesTest {
    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }
    private val clock = MutableClock(Instant.parse("2026-12-04T09:00:00Z"))
    private fun skill(code: String) = SystemSkillCatalog.skills.single { it.code == code }.id.toString()
    private fun domainOf(code: String) = SystemSkillCatalog.skills.single { it.code == code }.domain

    @Test fun `catalog lists the 14 ABLLS domains of the CRM map in order with their skills`() = withServer {
        val owner = register("skills-catalog@example.com")
        val catalog = json.decodeFromString<List<SkillCategoryDto>>(client.get("/api/v1/skills") { bearer(owner.accessToken) }.bodyAsText())
        assertEquals((1..14).map { "ABLLS_%02d".format(it) }, catalog.map { it.code })
        assertEquals("Самообслуживание", catalog.first().name)
        assertTrue(catalog.all { it.skills.isNotEmpty() })
        assertEquals(1451, catalog.sumOf { it.skills.size })
        assertTrue(catalog.all { category -> category.skills.all { it.category == category.code && it.maxScore == 4 } })
        assertEquals(HttpStatusCode.Unauthorized, client.get("/api/v1/skills").status)
    }

    @Test fun `assessments build the skill map and show progress against the previous one`() = withServer {
        val owner = register("skills-map@example.com")
        val child = createChild(owner.accessToken, "Амир")

        val empty = profile(owner.accessToken, child.id)
        assertNull(empty.lastAssessment)
        assertTrue(empty.categories.all { it.acquired == 0 && it.skills.all { s -> s.score == null } })
        assertFalse(empty.crmLinked)

        // 1272 «Определяет лишний предмет», 1284 «Сохраняет внимание 5 минут», 1279 «Решает задания на классификацию»: domain 13.
        assess(owner.accessToken, child.id, "2026-10-01", "734" to 4, "1272" to 2, "1284" to 4)
        // A partial re-assessment: 1284 keeps its October score.
        assess(owner.accessToken, child.id, "2026-11-20", "1272" to 4, "1279" to 1)

        val map = profile(owner.accessToken, child.id)
        val academic = map.categories.single { it.code == domainOf("1272") }
        assertEquals(3, academic.scored)
        assertEquals(2, academic.acquired)
        assertEquals(1, academic.prompted)
        assertEquals(1, academic.acquiredDelta)
        val lishnee = academic.skills.single { it.code == "1272" }
        assertEquals(4, lishnee.score)
        assertEquals(2, lishnee.previousScore)
        assertEquals(SkillLevel.ACQUIRED, lishnee.level)
        assertEquals(SkillLevel.PROMPTED, lishnee.previousLevel)
        assertEquals("2026-11-20", lishnee.assessedOn)
        assertEquals(kz.oyla.server.model.SkillAssessmentSource.OYLA, lishnee.source)
        val attention = academic.skills.single { it.code == "1284" }
        assertEquals(4, attention.score)
        assertEquals("2026-10-01", attention.assessedOn)
        assertEquals(1, map.categories.single { it.code == domainOf("734") }.acquired)
        assertEquals("2026-11-20", map.lastAssessment?.assessedOn)
        assertEquals("2026-10-01", map.previousAssessment?.assessedOn)

        val history = json.decodeFromString<List<SkillAssessmentSummaryDto>>(client.get("/api/v1/children/${child.id}/skill-assessments") { bearer(owner.accessToken) }.bodyAsText())
        assertEquals(listOf("2026-11-20", "2026-10-01"), history.map { it.assessedOn })
        assertEquals(HttpStatusCode.NoContent, client.delete("/api/v1/children/${child.id}/skill-assessments/${history.first().id}") { bearer(owner.accessToken) }.status)
        assertEquals(2, profile(owner.accessToken, child.id).categories.single { it.code == domainOf("1272") }.skills.single { it.code == "1272" }.score)
    }

    @Test fun `assessment input is validated`() = withServer {
        val owner = register("skills-validate@example.com")
        val child = createChild(owner.accessToken, "Алия")
        assertEquals(HttpStatusCode.BadRequest, postAssessment(owner.accessToken, child.id, """{"scores":[]}""").status)
        assertEquals(HttpStatusCode.BadRequest, postAssessment(owner.accessToken, child.id, """{"scores":[{"skillId":"${java.util.UUID.randomUUID()}","level":"ACQUIRED"}]}""").status)
        assertEquals(HttpStatusCode.BadRequest, postAssessment(owner.accessToken, child.id, """{"scores":[{"skillId":"${skill("1284")}","level":"ACQUIRED"},{"skillId":"${skill("1284")}","level":"PROMPTED"}]}""").status)
        assertEquals(HttpStatusCode.BadRequest, postAssessment(owner.accessToken, child.id, """{"assessedOn":"2027-01-01","scores":[{"skillId":"${skill("1284")}","level":"ACQUIRED"}]}""").status)
        assertEquals(HttpStatusCode.BadRequest, postAssessment(owner.accessToken, child.id, """{"scores":[{"skillId":"${skill("1284")}","score":5}]}""").status)
        assertEquals(HttpStatusCode.BadRequest, postAssessment(owner.accessToken, child.id, """{"scores":[{"skillId":"${skill("1284")}"}]}""").status)
        assertEquals(HttpStatusCode.Created, postAssessment(owner.accessToken, child.id, """{"scores":[{"skillId":"${skill("1284")}","level":"ACQUIRED"}]}""").status)
        assertEquals(4, profile(owner.accessToken, child.id).categories.flatMap { it.skills }.single { it.code == "1284" }.score)
        val created = json.decodeFromString<List<SkillAssessmentSummaryDto>>(client.get("/api/v1/children/${child.id}/skill-assessments") { bearer(owner.accessToken) }.bodyAsText())
        assertEquals("2026-12-04", created.single().assessedOn)
    }

    @Test fun `skill map is private to the centre`() = withServer {
        val a = register("skills-tenant-a@example.com")
        val b = register("skills-tenant-b@example.com")
        val child = createChild(a.accessToken, "Тимур")
        assertEquals(HttpStatusCode.NotFound, client.get("/api/v1/children/${child.id}/skills") { bearer(b.accessToken) }.status)
        assertEquals(HttpStatusCode.NotFound, postAssessment(b.accessToken, child.id, """{"scores":[{"skillId":"${skill("1284")}","level":"ACQUIRED"}]}""").status)
        assertEquals(HttpStatusCode.NotFound, client.put("/api/v1/children/${child.id}/skill-goals") { bearer(b.accessToken); jsonBody("""{"skillIds":[]}""") }.status)
    }

    @Test fun `goals are replaced as a set and are met by an assessment`() = withServer {
        val owner = register("skills-goals@example.com")
        val child = createChild(owner.accessToken, "Мира")
        setGoals(owner.accessToken, child.id, "1285", "1279", "765")
        val goals = setGoals(owner.accessToken, child.id, "1279", "765", "232")
        assertEquals(listOf("1279", "765", "232"), goals.map { it.code })

        // Only a full score (4 of 4) meets a goal.
        assess(owner.accessToken, child.id, null, "1279" to 4, "765" to 3)
        val map = profile(owner.accessToken, child.id)
        assertEquals(listOf("765", "232"), map.goals.map { it.code })
        val skills = map.categories.flatMap { it.skills }
        assertTrue(skills.single { it.code == "232" }.isGoal)
        assertFalse(skills.single { it.code == "1279" }.isGoal)

        val tooMany = SystemSkillCatalog.skills.take(11).joinToString(",") { "\"${it.id}\"" }
        assertEquals(HttpStatusCode.BadRequest, client.put("/api/v1/children/${child.id}/skill-goals") { bearer(owner.accessToken); jsonBody("""{"skillIds":[$tooMany]}""") }.status)
    }

    @Test fun `system exercises come tagged and centre copies keep and change their skills`() = withServer {
        val owner = register("skills-exercises@example.com")
        val exercises = json.decodeFromString<List<ContentExerciseDto>>(client.get("/api/v1/exercises") { bearer(owner.accessToken) }.bodyAsText())
        val oddOne = exercises.first { it.activityType == ActivityType.ODD_ONE }
        val links = json.decodeFromString<List<ExerciseSkillsDto>>(client.get("/api/v1/skills/exercise-links") { bearer(owner.accessToken) }.bodyAsText())
        assertEquals(listOf("737", "880", "1272", "1373").map(::skill), links.single { it.exerciseId == oddOne.id }.skillIds)

        val systemEdit = client.put("/api/v1/exercises/${oddOne.id}/skills") { bearer(owner.accessToken); jsonBody("""{"skillIds":["${skill("1284")}"]}""") }
        assertEquals(HttpStatusCode.Conflict, systemEdit.status)

        val copy = json.decodeFromString<ContentExerciseDto>(client.post("/api/v1/exercises/${oddOne.id}/duplicate") { bearer(owner.accessToken) }.bodyAsText())
        assertEquals(listOf("737", "880", "1272", "1373").map(::skill), exerciseSkills(owner.accessToken, copy.id).skillIds)
        val updated = client.put("/api/v1/exercises/${copy.id}/skills") { bearer(owner.accessToken); jsonBody("""{"skillIds":["${skill("1285")}","${skill("737")}"]}""") }
        assertEquals(HttpStatusCode.OK, updated.status)
        assertEquals(listOf(skill("737"), skill("1285")), exerciseSkills(owner.accessToken, copy.id).skillIds)

        val other = register("skills-exercises-other@example.com")
        assertEquals(HttpStatusCode.NotFound, client.get("/api/v1/exercises/${copy.id}/skills") { bearer(other.accessToken) }.status)
    }

    @Test fun `specialist tablet gets a lesson plan built from the child's goals`() = withServer {
        val owner = register("plan@example.com"); val token = owner.accessToken
        val child = createChild(token, "Амир")
        assess(token, child.id, null, "1272" to 2)
        // 1272 «Определяет лишний предмет», 1404 «Работает с лабиринтами», 306 «Использует игрушки по назначению».
        setGoals(token, child.id, "1272", "1404", "306")
        val tablet = activateDevice(token, "Кабинет 1 — специалист", "SPECIALIST", "plan-specialist")

        val plan = goalPlan(tablet, child.id)
        assertEquals(listOf("1272", "1404", "306"), plan.goals.map { it.code })
        assertEquals("Под цели: 1272, 1404, 306", plan.name)
        assertEquals(SkillLevel.PROMPTED, plan.goals[0].level)
        assertEquals(2, plan.goals[0].score)
        assertTrue("no exercise trains 306 yet", plan.goals[2].exerciseIds.isEmpty())
        assertTrue(plan.items.isNotEmpty() && plan.items.sumOf { it.count } <= 12)
        assertEquals(plan.items.size, plan.items.map { it.exerciseId }.toSet().size)
        val links = plan.items.associate { it.exerciseId to exerciseSkills(token, it.exerciseId).skillIds }
        assertTrue(links.values.any { skill("1272") in it }); assertTrue(links.values.any { skill("1404") in it })
        // A generated game for a goal scored 2 of 4 runs at the middle level, twice.
        val oddOne = plan.items.first { skill("1272") in links.getValue(it.exerciseId) && it.level != null }
        assertEquals(2, oddOne.level); assertEquals(2, oddOne.count)

        // The plan is exactly what a lesson built by hand sends.
        val specialistId = json.decodeFromString<kz.oyla.server.model.dto.SpecialistDto>(client.post("/api/v1/specialists") { bearer(token); jsonBody("""{"firstName":"Айгерим"}""") }.bodyAsText()).id
        val childTablet = activateDevice(token, "Кабинет 1 — детский", "CHILD", "plan-child")
        val created = client.post("/api/v1/device-lessons") { bearer(tablet.deviceToken); jsonBody(json.encodeToString(kz.oyla.server.model.dto.CreateDeviceLessonRequest.serializer(),
            kz.oyla.server.model.dto.CreateDeviceLessonRequest(specialistId, child.id, childTablet.deviceId, items = plan.items, name = plan.name))) }
        assertEquals(HttpStatusCode.Created, created.status)

        assertEquals(HttpStatusCode.Forbidden, client.get("/api/v1/device-data/children/${child.id}/goal-plan") { bearer(childTablet.deviceToken) }.status)
        val other = register("plan-other@example.com"); val stranger = createChild(other.accessToken, "Чужой")
        assertEquals(HttpStatusCode.NotFound, client.get("/api/v1/device-data/children/${stranger.id}/goal-plan") { bearer(tablet.deviceToken) }.status)
        val noGoals = createChild(token, "Без целей")
        assertTrue(goalPlan(tablet, noGoals.id).let { it.goals.isEmpty() && it.items.isEmpty() })
    }

    @Test fun `the specialist sets marks and goals by hand on the tablet and every save is kept`() = withServer {
        val token = register("by-hand@example.com").accessToken
        val child = createChild(token, "Амир")
        val specialistId = createSpecialist(token)
        val tablet = activateDevice(token, "Кабинет", "SPECIALIST", "by-hand-specialist")
        setGoals(token, child.id, "765")

        val saved = json.decodeFromString<ChildSkillsSavedDto>(saveSkills(tablet, child.id,
            """{"specialistId":"$specialistId","marks":[${mark("1272", 2)},${mark("1279", 0)}],"addGoals":["${skill("1272")}"]}""").also { assertEquals(HttpStatusCode.OK, it.status) }.bodyAsText())
        assertEquals(kz.oyla.server.model.dto.CrmPushStatus.NOT_LINKED, saved.crm)
        val skills = saved.profile.categories.flatMap { it.skills }.associateBy { it.code }
        assertEquals(2, skills.getValue("1272").score); assertTrue(skills.getValue("1272").isGoal)
        assertEquals(0, skills.getValue("1279").score); assertNull(skills.getValue("1284").score)
        assertTrue("a goal set on the web stays", skills.getValue("765").isGoal)
        assertEquals("Айгерим", saved.profile.lastAssessment?.specialistName)
        assertEquals("2026-12-04", saved.profile.lastAssessment?.assessedOn)

        // The second save of the same day wins, the first stays in the history; a full score meets the goal.
        clock.now = clock.now.plusSeconds(60)
        saveSkills(tablet, child.id, """{"specialistId":"$specialistId","marks":[${mark("1272", 4)}],"removeGoals":["${skill("765")}"]}""")
        val after = profile(token, child.id)
        assertEquals(4, after.categories.flatMap { it.skills }.single { it.code == "1272" }.score)
        assertEquals(0, after.categories.flatMap { it.skills }.single { it.code == "1279" }.score)
        assertTrue(after.goals.isEmpty())
        assertEquals(2, json.decodeFromString<List<SkillAssessmentSummaryDto>>(client.get("/api/v1/children/${child.id}/skill-assessments") { bearer(token) }.bodyAsText()).size)
    }

    @Test fun `marks by hand are validated and stay inside the centre`() = withServer {
        val token = register("by-hand-check@example.com").accessToken
        val child = createChild(token, "Амир")
        val specialistId = createSpecialist(token)
        val tablet = activateDevice(token, "Кабинет", "SPECIALIST", "check-specialist")
        val childTablet = activateDevice(token, "Детский", "CHILD", "check-child")
        val other = register("by-hand-other@example.com").accessToken
        val stranger = createChild(other, "Чужой"); val foreignSpecialist = createSpecialist(other)
        val good = """{"specialistId":"$specialistId","marks":[${mark("1272", 2)}]}"""

        assertEquals(HttpStatusCode.BadRequest, saveSkills(tablet, child.id, """{"specialistId":"$specialistId"}""").status)
        assertEquals(HttpStatusCode.BadRequest, saveSkills(tablet, child.id, """{"specialistId":"$specialistId","marks":[${mark("1272", 5)}]}""").status)
        assertEquals(HttpStatusCode.BadRequest, saveSkills(tablet, child.id, """{"specialistId":"$specialistId","marks":[${mark("1272", 1)},${mark("1272", 2)}]}""").status)
        val eleven = SystemSkillCatalog.skills.take(11).joinToString(",") { "\"${it.id}\"" }
        // Nothing of a refused save is kept, its marks included.
        assertEquals(HttpStatusCode.BadRequest, saveSkills(tablet, child.id, """{"specialistId":"$specialistId","marks":[${mark("1272", 2)}],"addGoals":[$eleven]}""").status)
        assertNull(profile(token, child.id).lastAssessment); assertTrue(profile(token, child.id).goals.isEmpty())
        assertEquals(HttpStatusCode.NotFound, saveSkills(tablet, child.id, good.replace(specialistId, foreignSpecialist)).status)
        assertEquals(HttpStatusCode.NotFound, saveSkills(tablet, stranger.id, good).status)
        assertEquals(HttpStatusCode.Forbidden, saveSkills(childTablet, child.id, good).status)
        assertEquals(HttpStatusCode.NotFound, client.get("/api/v1/device-data/children/${stranger.id}/lessons") { bearer(tablet.deviceToken) }.status)
        assertEquals(HttpStatusCode.Forbidden, client.get("/api/v1/device-data/children/${child.id}/lessons") { bearer(childTablet.deviceToken) }.status)
        assertEquals(HttpStatusCode.OK, saveSkills(tablet, child.id, good).status)
    }

    @Test fun `a spoken word finished by the specialist is done, not skipped, and gives no marks`() = withServer {
        val token = register("say-word@example.com").accessToken
        val child = createChild(token, "Амир")
        val specialistId = createSpecialist(token)
        val tablet = activateDevice(token, "Кабинет", "SPECIALIST", "say-specialist")
        val childTablet = activateDevice(token, "Детский", "CHILD", "say-child")
        val catalog = json.decodeFromString<List<kz.oyla.server.model.dto.DeviceGameDto>>(client.get("/api/v1/device-data/game-catalog") { bearer(tablet.deviceToken) }.bodyAsText())
        val say = catalog.first { it.activityType == "SAY_WORD" }
        // No whiteboard capability is asked for: these tablets never reported one.
        val lesson = json.decodeFromString<kz.oyla.server.model.dto.DeviceLessonResponse>(client.post("/api/v1/device-lessons") { bearer(tablet.deviceToken)
            jsonBody("""{"specialistId":"$specialistId","childId":"${child.id}","childDeviceId":"${childTablet.deviceId}","name":"Слово","items":[{"exerciseId":"${say.id}","count":1,"level":1}]}""") }
            .also { assertEquals(it.bodyAsText(), HttpStatusCode.Created, it.status) }.bodyAsText())
        val base = "/api/v1/sessions/${lesson.sessionId}/exercise"
        val state = json.decodeFromString<kz.oyla.server.model.dto.ExerciseStateResponse>(client.get("$base/state") { bearer(lesson.sessionToken) }.bodyAsText())
        assertEquals("Придумай слово из двух слогов", state.exercise?.instructionText)
        client.post("$base/show") { bearer(lesson.sessionToken); jsonBody("""{"exerciseId":"${state.exercise?.id}"}""") }
        client.post("$base/start") { bearer(lesson.sessionToken); jsonBody("""{"sessionExerciseId":"${state.sessionExerciseId}"}""") }
        client.post("$base/complete-whiteboard") { bearer(lesson.sessionToken); jsonBody("""{"sessionExerciseId":"${state.sessionExerciseId}"}""") }.also { assertEquals(it.bodyAsText(), HttpStatusCode.OK, it.status) }
        val summary = json.decodeFromString<kz.oyla.server.model.dto.LessonMarksSummaryDto>(client.get("/api/v1/sessions/${lesson.sessionId}/skill-summary") { bearer(lesson.sessionToken) }.bodyAsText())
        assertEquals(listOf("SOLVED"), summary.exercises.map { it.result }); assertEquals(1, summary.exercisesDone); assertTrue(summary.skills.isEmpty())
        client.post("/api/v1/sessions/${lesson.sessionId}/complete") { bearer(lesson.sessionToken) }
        val past = json.decodeFromString<List<ChildLessonDto>>(client.get("/api/v1/device-data/children/${child.id}/lessons") { bearer(tablet.deviceToken) }.bodyAsText()).single()
        assertEquals(listOf("PLAYED"), past.games.map { it.result })
    }

    @Test fun `past lessons tell how each game went, what grew and how to run it again`() = withServer {
        val token = register("history@example.com").accessToken
        val child = createChild(token, "Амир")
        val specialistId = createSpecialist(token)
        val tablet = activateDevice(token, "Кабинет", "SPECIALIST", "history-specialist")
        val childTablet = activateDevice(token, "Детский", "CHILD", "history-child")
        suspend fun lessons() = json.decodeFromString<List<ChildLessonDto>>(
            client.get("/api/v1/device-data/children/${child.id}/lessons") { bearer(tablet.deviceToken) }.also { assertEquals(HttpStatusCode.OK, it.status) }.bodyAsText())
        assertTrue(lessons().isEmpty())
        assess(token, child.id, "2026-12-01", "1272" to 1)

        val catalog = json.decodeFromString<List<kz.oyla.server.model.dto.DeviceGameDto>>(client.get("/api/v1/device-data/game-catalog") { bearer(tablet.deviceToken) }.bodyAsText())
        val odd = catalog.first { it.activityType == "ODD_ONE" && it.generated }
        val memory = catalog.first { it.activityType == "MEMORY" && it.generated }
        val lesson = json.decodeFromString<kz.oyla.server.model.dto.DeviceLessonResponse>(client.post("/api/v1/device-lessons") { bearer(tablet.deviceToken)
            jsonBody("""{"specialistId":"$specialistId","childId":"${child.id}","childDeviceId":"${childTablet.deviceId}","name":"Лишнее",
                "items":[{"exerciseId":"${odd.id}","count":2,"level":1},{"exerciseId":"${memory.id}","count":1,"level":2}]}""") }.bodyAsText())
        assertTrue("a lesson nobody played yet is not history", lessons().isEmpty())

        val base = "/api/v1/sessions/${lesson.sessionId}/exercise"
        val childToken = json.decodeFromString<kz.oyla.server.model.dto.ChildLessonAssignmentResponse>(
            client.get("/api/v1/device-lessons/current-assignment") { bearer(childTablet.deviceToken) }.bodyAsText()).sessionToken
        val state = json.decodeFromString<kz.oyla.server.model.dto.ExerciseStateResponse>(client.get("$base/state") { bearer(lesson.sessionToken) }.bodyAsText())
        val exercise = checkNotNull(state.exercise)
        client.post("$base/show") { bearer(lesson.sessionToken); jsonBody("""{"exerciseId":"${exercise.id}"}""") }
        client.post("$base/start") { bearer(lesson.sessionToken); jsonBody("""{"sessionExerciseId":"${state.sessionExerciseId}"}""") }
        client.post("$base/help") { bearer(lesson.sessionToken); jsonBody("""{"sessionExerciseId":"${state.sessionExerciseId}","helpLevel":"PROMPT"}""") }.also { assertEquals(it.bodyAsText(), HttpStatusCode.OK, it.status) }
        clock.now = clock.now.plusSeconds(90)
        for (option in exercise.options) {
            val answer = client.post("$base/answer") { bearer(childToken)
                jsonBody("""{"sessionExerciseId":"${state.sessionExerciseId}","selectedOptionId":"${option.id}","clientEventId":"${java.util.UUID.randomUUID()}"}""") }
            assertEquals(HttpStatusCode.OK, answer.status)
            if (json.decodeFromString<kz.oyla.server.model.dto.AnswerExerciseResponse>(answer.bodyAsText()).isCorrect) break
        }
        assertEquals(HttpStatusCode.NoContent, client.post("/api/v1/sessions/${lesson.sessionId}/complete") { bearer(lesson.sessionToken) }.status)
        assertEquals(HttpStatusCode.OK, client.post("/api/v1/sessions/${lesson.sessionId}/skill-marks") { bearer(lesson.sessionToken)
            jsonBody("""{"marks":[${mark("1272", 3)},${mark("1284", 0)}]}""") }.status)

        val past = lessons().single()
        assertEquals("Лишнее", past.name); assertEquals("Айгерим", past.specialistName)
        assertEquals(listOf("SOLVED", "NOT_REACHED", "NOT_REACHED"), past.games.map { it.result })
        assertEquals(kz.oyla.server.model.HelpLevel.PROMPT, past.games.first().helpLevel)
        assertEquals(90_000, past.durationMs)
        assertEquals(listOf(Triple("1272", 1, 3)), past.grown.map { Triple(it.code, it.from, it.to) })
        assertEquals(listOf(Triple(odd.id, 2, 1), Triple(memory.id, 1, 2)), past.items.map { Triple(it.exerciseId, it.count, it.level) })

        // Marks set later do not rewrite what that lesson gave.
        clock.now = clock.now.plusSeconds(60)
        saveSkills(tablet, child.id, """{"specialistId":"$specialistId","marks":[${mark("1272", 4)}]}""")
        assertEquals(listOf(1 to 3), lessons().single().grown.map { it.from to it.to })
    }

    private fun mark(code: String, score: Int) = """{"skillId":"${skill(code)}","score":$score}"""
    private suspend fun ApplicationTestBuilder.createSpecialist(token: String): String =
        json.decodeFromString<kz.oyla.server.model.dto.SpecialistDto>(client.post("/api/v1/specialists") { bearer(token); jsonBody("""{"firstName":"Айгерим"}""") }.bodyAsText()).id
    private suspend fun ApplicationTestBuilder.saveSkills(tablet: kz.oyla.server.model.dto.ActivateDeviceResponse, childId: String, body: String): HttpResponse =
        client.post("/api/v1/device-data/children/$childId/skills") { bearer(tablet.deviceToken); jsonBody(body) }

    private suspend fun ApplicationTestBuilder.activateDevice(token: String, name: String, role: String, uid: String): kz.oyla.server.model.dto.ActivateDeviceResponse {
        val code = json.decodeFromString<kz.oyla.server.model.dto.CreateActivationCodeResponse>(client.post("/api/v1/devices/activation-codes") { bearer(token); jsonBody("""{"deviceName":"$name","deviceRole":"$role"}""") }.bodyAsText())
        return json.decodeFromString(client.post("/api/v1/device-auth/activate") { jsonBody("""{"activationCode":"${code.activationCode}","deviceUid":"$uid"}""") }.bodyAsText())
    }
    private suspend fun ApplicationTestBuilder.goalPlan(tablet: kz.oyla.server.model.dto.ActivateDeviceResponse, childId: String): kz.oyla.server.model.dto.GoalPlanDto {
        val response = client.get("/api/v1/device-data/children/$childId/goal-plan") { bearer(tablet.deviceToken) }
        assertEquals(HttpStatusCode.OK, response.status)
        return json.decodeFromString(response.bodyAsText())
    }

    private fun withServer(block: suspend ApplicationTestBuilder.() -> Unit) = testApplication {
        application {
            module(
                sessionRepository = InMemorySessionRepository(),
                clock = clock,
                saasRepository = InMemorySaasRepository(),
                saasConfig = SaasConfig("test-jwt-secret-that-is-long-enough", "test", "test", Duration.ofDays(365), Duration.ofDays(400), Duration.ofMinutes(10), Duration.ofSeconds(90), 10, allowPublicRegistration = true)
            )
        }
        block()
    }

    private suspend fun ApplicationTestBuilder.register(email: String): AuthResponse {
        val response = client.post("/api/v1/auth/register-center") { jsonBody("""{"centerName":"Центр","firstName":"Алия","email":"$email","password":"Password123"}""") }
        assertEquals(HttpStatusCode.Created, response.status)
        return json.decodeFromString(response.bodyAsText())
    }
    private suspend fun ApplicationTestBuilder.createChild(token: String, firstName: String): ChildDto {
        val response = client.post("/api/v1/children") { bearer(token); jsonBody("""{"firstName":"$firstName"}""") }
        assertEquals(HttpStatusCode.Created, response.status)
        return json.decodeFromString(response.bodyAsText())
    }
    private suspend fun ApplicationTestBuilder.profile(token: String, childId: String): ChildSkillProfileDto {
        val response = client.get("/api/v1/children/$childId/skills") { bearer(token) }
        assertEquals(HttpStatusCode.OK, response.status)
        return json.decodeFromString(response.bodyAsText())
    }
    private suspend fun ApplicationTestBuilder.postAssessment(token: String, childId: String, body: String): HttpResponse =
        client.post("/api/v1/children/$childId/skill-assessments") { bearer(token); jsonBody(body) }
    private suspend fun ApplicationTestBuilder.assess(token: String, childId: String, date: String?, vararg scores: Pair<String, Int>): SkillAssessmentDto {
        val items = scores.joinToString(",") { (code, score) -> """{"skillId":"${skill(code)}","score":$score}""" }
        val response = postAssessment(token, childId, """{${date?.let { "\"assessedOn\":\"$it\"," } ?: ""}"scores":[$items]}""")
        assertEquals(HttpStatusCode.Created, response.status)
        return json.decodeFromString(response.bodyAsText())
    }
    private suspend fun ApplicationTestBuilder.setGoals(token: String, childId: String, vararg codes: String): List<SkillGoalDto> {
        val response = client.put("/api/v1/children/$childId/skill-goals") { bearer(token); jsonBody("""{"skillIds":[${codes.joinToString(",") { "\"${skill(it)}\"" }}]}""") }
        assertEquals(HttpStatusCode.OK, response.status)
        return json.decodeFromString(response.bodyAsText())
    }
    private suspend fun ApplicationTestBuilder.exerciseSkills(token: String, exerciseId: String): ExerciseSkillsDto =
        json.decodeFromString(client.get("/api/v1/exercises/$exerciseId/skills") { bearer(token) }.bodyAsText())
    private fun io.ktor.client.request.HttpRequestBuilder.bearer(token: String) { header(HttpHeaders.Authorization, "Bearer $token") }
    private fun io.ktor.client.request.HttpRequestBuilder.jsonBody(body: String) { contentType(ContentType.Application.Json); setBody(body) }

    private class MutableClock(var now: Instant) : Clock() {
        override fun instant(): Instant = now
        override fun withZone(zone: ZoneId): Clock = Fixed(now, zone)
        override fun getZone(): ZoneId = ZoneId.of("UTC")
        private class Fixed(private val now: Instant, private val zone: ZoneId) : Clock() {
            override fun instant(): Instant = now
            override fun withZone(zone: ZoneId): Clock = Fixed(now, zone)
            override fun getZone(): ZoneId = zone
        }
    }
}
