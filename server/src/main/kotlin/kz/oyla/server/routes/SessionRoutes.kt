package kz.oyla.server.routes

import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import kz.oyla.server.model.dto.ConnectSessionRequest
import kz.oyla.server.model.dto.CreateSessionRequest
import kz.oyla.server.model.dto.ShowExerciseRequest
import kz.oyla.server.model.dto.StartExerciseRequest
import kz.oyla.server.model.dto.AnswerExerciseRequest
import kz.oyla.server.model.dto.NextExerciseRequest
import kz.oyla.server.model.dto.CompleteWhiteboardExerciseRequest
import kz.oyla.server.service.SessionEventHub
import kz.oyla.server.service.ExerciseService
import kz.oyla.server.service.SessionService
import kz.oyla.server.service.LessonService
import kz.oyla.server.service.ContentService
import kz.oyla.server.service.ApiException
import kz.oyla.server.model.dto.InsertPlanItemsRequest
import kz.oyla.server.model.dto.RepeatExerciseRequest
import kz.oyla.server.model.dto.GotoExerciseRequest
import kz.oyla.server.model.dto.LessonPlanItemInput

fun Route.sessionRoutes(service: SessionService, exercises: ExerciseService, eventHub: SessionEventHub, lessons: LessonService? = null, content: ContentService? = null,
    marks: kz.oyla.server.service.LessonMarksService? = null) {
    route("/api/v1/sessions") {
        post {
            val result = service.create(call.receive<CreateSessionRequest>())
            exercises.ensureDefaultExercisePlan(java.util.UUID.fromString(result.sessionId))
            call.respond(HttpStatusCode.Created, result)
        }
        post("/connect") {
            val result = service.connect(call.receive<ConnectSessionRequest>())
            eventHub.publishChildConnected(java.util.UUID.fromString(result.sessionId))
            call.respond(result)
        }
        get("/{sessionId}") {
            val state = service.getState(
                sessionId = call.parameters["sessionId"].orEmpty(),
                token = call.bearerToken()
            )
            call.respond(state)
        }
        post("/{sessionId}/cancel") {
            val cancelled = service.cancel(
                sessionId = call.parameters["sessionId"].orEmpty(),
                token = call.bearerToken()
            )
            lessons?.recordCancellation(cancelled)
            eventHub.publishSessionCancelled(cancelled.id)
            call.respond(HttpStatusCode.NoContent)
        }
        post("/{sessionId}/complete") {
            val completed = service.complete(
                sessionId = call.parameters["sessionId"].orEmpty(), token = call.bearerToken()
            )
            lessons?.recordCompletion(completed)
            eventHub.publishSessionCompleted(completed.id)
            call.respond(HttpStatusCode.NoContent)
        }
        get("/{sessionId}/exercise/state") {
            val authorized = service.authorize(call.parameters["sessionId"].orEmpty(), call.bearerToken())
            call.respond(exercises.stateFor(authorized))
        }
        get("/{sessionId}/exercise/specialist") {
            val authorized = service.authorize(call.parameters["sessionId"].orEmpty(), call.bearerToken())
            call.respond(exercises.specialistExercise(authorized))
        }
        get("/{sessionId}/summary") {
            val authorized = service.authorize(call.parameters["sessionId"].orEmpty(), call.bearerToken())
            call.respond(exercises.summary(authorized))
        }
        get("/{sessionId}/skill-summary") {
            val authorized = service.authorize(call.parameters["sessionId"].orEmpty(), call.bearerToken())
            call.respond(checkNotNull(marks) { "Lesson marks are required" }.summary(authorized))
        }
        post("/{sessionId}/skill-marks") {
            val authorized = service.authorize(call.parameters["sessionId"].orEmpty(), call.bearerToken())
            call.respond(checkNotNull(marks) { "Lesson marks are required" }.save(authorized, call.receive<kz.oyla.server.model.dto.SaveLessonMarksRequest>()))
        }
        post("/{sessionId}/exercise/show") {
            val authorized = service.authorize(call.parameters["sessionId"].orEmpty(), call.bearerToken())
            val result = exercises.show(authorized, call.receive<ShowExerciseRequest>())
            eventHub.publishExerciseShown(authorized.session.id, exercises.stateFor(authorized))
            call.respond(result)
        }
        post("/{sessionId}/exercise/start") {
            val authorized = service.authorize(call.parameters["sessionId"].orEmpty(), call.bearerToken())
            val result = exercises.start(authorized, call.receive<StartExerciseRequest>())
            eventHub.publishExerciseStarted(authorized.session.id, exercises.stateFor(authorized))
            call.respond(result)
        }
        post("/{sessionId}/exercise/answer") {
            val authorized = service.authorize(call.parameters["sessionId"].orEmpty(), call.bearerToken())
            val result = exercises.answer(authorized, call.receive<AnswerExerciseRequest>())
            eventHub.publishAnswer(authorized.session.id, result)
            if (result.isCorrect) {
                val state = exercises.stateFor(authorized)
                if (state.planCompleted) eventHub.publishExercisePlanCompleted(authorized.session.id, state)
            }
            call.respond(result)
        }
        post("/{sessionId}/exercise/complete-whiteboard") {
            val authorized = service.authorize(call.parameters["sessionId"].orEmpty(), call.bearerToken())
            val state = exercises.completeWhiteboard(authorized, call.receive<CompleteWhiteboardExerciseRequest>().sessionExerciseId)
            eventHub.publishExerciseChanged(authorized.session.id, state)
            if (state.planCompleted) eventHub.publishExercisePlanCompleted(authorized.session.id, state)
            call.respond(state)
        }
        post("/{sessionId}/exercise/help") {
            val authorized = service.authorize(call.parameters["sessionId"].orEmpty(), call.bearerToken())
            call.respond(exercises.setHelp(authorized, call.receive<kz.oyla.server.model.dto.SetHelpRequest>()))
        }
        post("/{sessionId}/exercise/prompt") {
            val authorized = service.authorize(call.parameters["sessionId"].orEmpty(), call.bearerToken())
            val event = exercises.prompt(authorized, call.receive<kz.oyla.server.model.dto.PromptRequest>())
            eventHub.publishPrompt(authorized.session.id, event)
            call.respond(event)
        }
        post("/{sessionId}/comfort") {
            val authorized = service.authorize(call.parameters["sessionId"].orEmpty(), call.bearerToken())
            if (authorized.role != kz.oyla.server.model.DeviceRole.SPECIALIST) throw ApiException.forbidden()
            val request = call.receive<kz.oyla.server.model.dto.ComfortRequest>()
            val event = kz.oyla.server.model.dto.ComfortEvent(sessionId = authorized.session.id.toString(), calm = request.calm, voiceVolume = request.voiceVolume.coerceIn(0, 100))
            eventHub.publishComfort(authorized.session.id, event)
            call.respond(event)
        }
        get("/{sessionId}/exercise/plan") {
            val authorized = service.authorize(call.parameters["sessionId"].orEmpty(), call.bearerToken())
            call.respond(exercises.plan(authorized))
        }
        post("/{sessionId}/exercise/insert") {
            val authorized = service.authorize(call.parameters["sessionId"].orEmpty(), call.bearerToken())
            val request = call.receive<InsertPlanItemsRequest>()
            val centerId = authorized.session.centerId ?: throw ApiException.conflict("Это занятие нельзя менять по ходу")
            val snapshots = checkNotNull(content) { "Content service is required" }.snapshotItems(centerId, request.items)
            val result = exercises.insert(authorized, snapshots, request.jump)
            eventHub.publishExerciseChanged(authorized.session.id, result)
            call.respond(result)
        }
        post("/{sessionId}/exercise/repeat") {
            val authorized = service.authorize(call.parameters["sessionId"].orEmpty(), call.bearerToken())
            val request = call.receive<RepeatExerciseRequest>()
            val centerId = authorized.session.centerId ?: throw ApiException.conflict("Это занятие нельзя менять по ходу")
            val (sourceId, level) = exercises.currentSource(authorized, request.currentSessionExerciseId)
            val snapshots = checkNotNull(content) { "Content service is required" }.snapshotItems(centerId, listOf(LessonPlanItemInput(sourceId, 1, request.level ?: level)))
            val result = exercises.insert(authorized, snapshots, jump = true)
            eventHub.publishExerciseChanged(authorized.session.id, result)
            call.respond(result)
        }
        post("/{sessionId}/exercise/goto") {
            val authorized = service.authorize(call.parameters["sessionId"].orEmpty(), call.bearerToken())
            val result = exercises.goTo(authorized, call.receive<GotoExerciseRequest>().sessionExerciseId)
            eventHub.publishExerciseChanged(authorized.session.id, result)
            call.respond(result)
        }
        post("/{sessionId}/exercise/next") {
            val authorized = service.authorize(call.parameters["sessionId"].orEmpty(), call.bearerToken())
            val result = exercises.next(authorized, call.receive<NextExerciseRequest>())
            eventHub.publishExerciseChanged(authorized.session.id, result)
            call.respond(result)
        }
    }
    get("/api/v1/exercises/sound-r-rocket") { call.respond(exercises.getExercise("sound-r-rocket")) }
}

private fun io.ktor.server.application.ApplicationCall.bearerToken(): String? =
    request.headers[HttpHeaders.Authorization]
        ?.takeIf { it.startsWith("Bearer ", ignoreCase = true) }
        ?.substringAfter(' ')
        ?.trim()
