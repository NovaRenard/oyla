package kz.oyla.server.routes

import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.auth.authenticate
import io.ktor.server.auth.principal
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import java.util.UUID
import kz.oyla.server.config.WebUserPrincipal
import kz.oyla.server.model.dto.CreateSkillAssessmentRequest
import kz.oyla.server.model.dto.ReplaceExerciseSkillsRequest
import kz.oyla.server.model.dto.ReplaceSkillGoalsRequest
import kz.oyla.server.service.ApiException
import kz.oyla.server.service.SaasService
import kz.oyla.server.service.SkillService

fun Route.skillRoutes(saas: SaasService, skills: SkillService) {
    authenticate("web-jwt") {
        get("/api/v1/skills") { call.skillContext(saas); call.respond(skills.catalog()) }
        get("/api/v1/skills/exercise-links") { call.respond(skills.exerciseLinks(call.skillContext(saas))) }

        get("/api/v1/exercises/{id}/skills") { call.respond(skills.exerciseSkills(call.skillContext(saas), call.skillUuid("id"))) }
        put("/api/v1/exercises/{id}/skills") {
            val context = call.skillContext(saas)
            call.respond(skills.replaceExerciseSkills(context, call.skillUuid("id"), call.receive<ReplaceExerciseSkillsRequest>().skillIds))
        }

        get("/api/v1/children/{childId}/skills") { call.respond(skills.profile(call.skillContext(saas), call.skillUuid("childId"))) }
        post("/api/v1/children/{childId}/skills/sync-crm") { call.respond(skills.syncFromCrm(call.skillContext(saas), call.skillUuid("childId"))) }
        get("/api/v1/children/{childId}/skill-assessments") { call.respond(skills.assessments(call.skillContext(saas), call.skillUuid("childId"))) }
        post("/api/v1/children/{childId}/skill-assessments") {
            val context = call.skillContext(saas)
            call.respond(HttpStatusCode.Created, skills.createAssessment(context, call.skillUuid("childId"), call.receive<CreateSkillAssessmentRequest>()))
        }
        get("/api/v1/children/{childId}/skill-assessments/{assessmentId}") {
            call.respond(skills.assessment(call.skillContext(saas), call.skillUuid("childId"), call.skillUuid("assessmentId")))
        }
        delete("/api/v1/children/{childId}/skill-assessments/{assessmentId}") {
            skills.deleteAssessment(call.skillContext(saas), call.skillUuid("childId"), call.skillUuid("assessmentId"))
            call.respond(HttpStatusCode.NoContent)
        }
        put("/api/v1/children/{childId}/skill-goals") {
            val context = call.skillContext(saas)
            call.respond(skills.replaceGoals(context, call.skillUuid("childId"), call.receive<ReplaceSkillGoalsRequest>().skillIds))
        }
    }
}

private suspend fun ApplicationCall.skillContext(saas: SaasService) =
    principal<WebUserPrincipal>()?.let { saas.requireCenterContext(it.userId, it.activeCenterId) } ?: throw ApiException.unauthorized()
private fun ApplicationCall.skillUuid(name: String): UUID =
    parameters[name]?.let { runCatching { UUID.fromString(it) }.getOrNull() } ?: throw ApiException.validation("Некорректный идентификатор")
