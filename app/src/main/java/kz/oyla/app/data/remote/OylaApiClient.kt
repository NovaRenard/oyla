package kz.oyla.app.data.remote

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json
import kz.oyla.app.data.remote.dto.ConnectSessionRequest
import kz.oyla.app.data.remote.dto.ConnectSessionResponse
import kz.oyla.app.data.remote.dto.CreateSessionRequest
import kz.oyla.app.data.remote.dto.CreateSessionResponse
import kz.oyla.app.data.remote.dto.ErrorResponse
import kz.oyla.app.data.remote.dto.SessionStateResponse
import kz.oyla.app.data.remote.dto.ExerciseDto
import kz.oyla.app.data.remote.dto.ExerciseStateResponse
import kz.oyla.app.data.remote.dto.SpecialistExerciseDto
import kz.oyla.app.data.remote.dto.ShowExerciseRequest
import kz.oyla.app.data.remote.dto.ShowExerciseResponse
import kz.oyla.app.data.remote.dto.StartExerciseRequest
import kz.oyla.app.data.remote.dto.StartExerciseResponse
import kz.oyla.app.data.remote.dto.AnswerExerciseRequest
import kz.oyla.app.data.remote.dto.AnswerExerciseResponse
import kz.oyla.app.data.remote.dto.NextExerciseRequest
import kz.oyla.app.data.remote.dto.SessionSummaryResponse
import kz.oyla.app.data.remote.dto.CompleteWhiteboardExerciseRequest
import kz.oyla.app.data.remote.dto.PlanItemDto
import kz.oyla.app.data.remote.dto.InsertPlanItemsRequest
import kz.oyla.app.data.remote.dto.RepeatExerciseRequest
import kz.oyla.app.data.remote.dto.GotoExerciseRequest
import kz.oyla.app.data.remote.dto.LessonPlanItemInput

interface OylaApi {
    suspend fun createSession(request: CreateSessionRequest): NetworkResult<CreateSessionResponse>
    suspend fun connectSession(request: ConnectSessionRequest): NetworkResult<ConnectSessionResponse>
    suspend fun getSessionState(sessionId: String, token: String): NetworkResult<SessionStateResponse>
    suspend fun cancelSession(sessionId: String, token: String): NetworkResult<Unit>
    suspend fun completeSession(sessionId: String, token: String): NetworkResult<Unit> = NetworkResult.HttpError(501)
    suspend fun getExercise(exerciseId: String): NetworkResult<ExerciseDto> = NetworkResult.HttpError(501)
    suspend fun getExerciseState(sessionId: String, token: String): NetworkResult<ExerciseStateResponse> = NetworkResult.HttpError(501)
    suspend fun getSpecialistExercise(sessionId: String, token: String): NetworkResult<SpecialistExerciseDto> = NetworkResult.HttpError(501)
    suspend fun showExercise(sessionId: String, token: String, request: ShowExerciseRequest): NetworkResult<ShowExerciseResponse> = NetworkResult.HttpError(501)
    suspend fun startExercise(sessionId: String, token: String, request: StartExerciseRequest): NetworkResult<StartExerciseResponse> = NetworkResult.HttpError(501)
    suspend fun answerExercise(sessionId: String, token: String, request: AnswerExerciseRequest): NetworkResult<AnswerExerciseResponse> = NetworkResult.HttpError(501)
    suspend fun nextExercise(sessionId: String, token: String, request: NextExerciseRequest): NetworkResult<ExerciseStateResponse> = NetworkResult.HttpError(501)
    suspend fun getSummary(sessionId: String, token: String): NetworkResult<SessionSummaryResponse> = NetworkResult.HttpError(501)
    suspend fun completeWhiteboardExercise(sessionId: String, token: String, request: CompleteWhiteboardExerciseRequest): NetworkResult<ExerciseStateResponse> = NetworkResult.HttpError(501)
    /** 404 on servers without the flexible plan: the panel then keeps the plain progress bar. */
    suspend fun getPlan(sessionId: String, token: String): NetworkResult<List<PlanItemDto>> = NetworkResult.HttpError(501)
    suspend fun insertExercises(sessionId: String, token: String, request: InsertPlanItemsRequest): NetworkResult<ExerciseStateResponse> = NetworkResult.HttpError(501)
    suspend fun repeatExercise(sessionId: String, token: String, request: RepeatExerciseRequest): NetworkResult<ExerciseStateResponse> = NetworkResult.HttpError(501)
    suspend fun gotoExercise(sessionId: String, token: String, request: GotoExerciseRequest): NetworkResult<ExerciseStateResponse> = NetworkResult.HttpError(501)
    suspend fun setHelp(sessionId: String, token: String, request: kz.oyla.app.data.remote.dto.SetHelpRequest): NetworkResult<kz.oyla.app.data.remote.dto.HelpStateResponse> = NetworkResult.HttpError(501)
    suspend fun prompt(sessionId: String, token: String, request: kz.oyla.app.data.remote.dto.PromptRequest): NetworkResult<kz.oyla.app.data.remote.dto.PromptEventDto> = NetworkResult.HttpError(501)
    suspend fun setComfort(sessionId: String, token: String, request: kz.oyla.app.data.remote.dto.ComfortDto): NetworkResult<kz.oyla.app.data.remote.dto.ComfortDto> = NetworkResult.HttpError(501)
    suspend fun skillSummary(sessionId: String, token: String): NetworkResult<kz.oyla.app.data.remote.dto.LessonMarksSummary> = NetworkResult.HttpError(501)
    suspend fun saveSkillMarks(sessionId: String, token: String, request: kz.oyla.app.data.remote.dto.SaveLessonMarksRequest): NetworkResult<kz.oyla.app.data.remote.dto.LessonMarksResult> = NetworkResult.HttpError(501)
}

class OylaApiClient(
    private val baseUrl: String,
    private val client: HttpClient = defaultHttpClient()
) : OylaApi {
    override suspend fun createSession(request: CreateSessionRequest): NetworkResult<CreateSessionResponse> =
        requestJson<CreateSessionResponse, CreateSessionRequest>("/api/v1/sessions", request)

    override suspend fun connectSession(request: ConnectSessionRequest): NetworkResult<ConnectSessionResponse> =
        requestJson<ConnectSessionResponse, ConnectSessionRequest>("/api/v1/sessions/connect", request)

    override suspend fun getSessionState(sessionId: String, token: String): NetworkResult<SessionStateResponse> =
        request {
            client.get("${baseUrl.trimEnd('/')}/api/v1/sessions/$sessionId") {
                header(HttpHeaders.Authorization, "Bearer $token")
            }
        }

    override suspend fun cancelSession(sessionId: String, token: String): NetworkResult<Unit> = try {
        val response = client.post("${baseUrl.trimEnd('/')}/api/v1/sessions/$sessionId/cancel") {
            header(HttpHeaders.Authorization, "Bearer $token")
        }
        if (response.status == HttpStatusCode.NoContent) NetworkResult.Success(Unit) else response.toError()
    } catch (_: Exception) {
        NetworkResult.NetworkError
    }

    override suspend fun completeSession(sessionId: String, token: String): NetworkResult<Unit> = postNoContent(
        "/api/v1/sessions/$sessionId/complete", token
    )

    override suspend fun getExercise(exerciseId: String): NetworkResult<ExerciseDto> = request {
        client.get("${baseUrl.trimEnd('/')}/api/v1/exercises/$exerciseId")
    }

    override suspend fun getExerciseState(sessionId: String, token: String): NetworkResult<ExerciseStateResponse> = request {
        client.get("${baseUrl.trimEnd('/')}/api/v1/sessions/$sessionId/exercise/state") {
            header(HttpHeaders.Authorization, "Bearer $token")
        }
    }

    override suspend fun getSpecialistExercise(sessionId: String, token: String): NetworkResult<SpecialistExerciseDto> = request {
        client.get("${baseUrl.trimEnd('/')}/api/v1/sessions/$sessionId/exercise/specialist") {
            header(HttpHeaders.Authorization, "Bearer $token")
        }
    }

    override suspend fun showExercise(sessionId: String, token: String, request: ShowExerciseRequest) = requestJsonAuth<ShowExerciseResponse, ShowExerciseRequest>(
        "/api/v1/sessions/$sessionId/exercise/show", token, request
    )

    override suspend fun startExercise(sessionId: String, token: String, request: StartExerciseRequest) = requestJsonAuth<StartExerciseResponse, StartExerciseRequest>(
        "/api/v1/sessions/$sessionId/exercise/start", token, request
    )

    override suspend fun answerExercise(sessionId: String, token: String, request: AnswerExerciseRequest) = requestJsonAuth<AnswerExerciseResponse, AnswerExerciseRequest>(
        "/api/v1/sessions/$sessionId/exercise/answer", token, request
    )

    override suspend fun nextExercise(sessionId: String, token: String, request: NextExerciseRequest) = requestJsonAuth<ExerciseStateResponse, NextExerciseRequest>(
        "/api/v1/sessions/$sessionId/exercise/next", token, request
    )

    override suspend fun getSummary(sessionId: String, token: String): NetworkResult<SessionSummaryResponse> = request {
        client.get("${baseUrl.trimEnd('/')}/api/v1/sessions/$sessionId/summary") {
            header(HttpHeaders.Authorization, "Bearer $token")
        }
    }

    override suspend fun completeWhiteboardExercise(sessionId: String, token: String, request: CompleteWhiteboardExerciseRequest) = requestJsonAuth<ExerciseStateResponse, CompleteWhiteboardExerciseRequest>(
        "/api/v1/sessions/$sessionId/exercise/complete-whiteboard", token, request
    )

    override suspend fun getPlan(sessionId: String, token: String): NetworkResult<List<PlanItemDto>> = request {
        client.get("${baseUrl.trimEnd('/')}/api/v1/sessions/$sessionId/exercise/plan") {
            header(HttpHeaders.Authorization, "Bearer $token")
        }
    }

    override suspend fun insertExercises(sessionId: String, token: String, request: InsertPlanItemsRequest) = requestJsonAuth<ExerciseStateResponse, InsertPlanItemsRequest>(
        "/api/v1/sessions/$sessionId/exercise/insert", token, request
    )

    override suspend fun repeatExercise(sessionId: String, token: String, request: RepeatExerciseRequest) = requestJsonAuth<ExerciseStateResponse, RepeatExerciseRequest>(
        "/api/v1/sessions/$sessionId/exercise/repeat", token, request
    )

    override suspend fun gotoExercise(sessionId: String, token: String, request: GotoExerciseRequest) = requestJsonAuth<ExerciseStateResponse, GotoExerciseRequest>(
        "/api/v1/sessions/$sessionId/exercise/goto", token, request
    )

    override suspend fun setHelp(sessionId: String, token: String, request: kz.oyla.app.data.remote.dto.SetHelpRequest) =
        requestJsonAuth<kz.oyla.app.data.remote.dto.HelpStateResponse, kz.oyla.app.data.remote.dto.SetHelpRequest>("/api/v1/sessions/$sessionId/exercise/help", token, request)

    override suspend fun setComfort(sessionId: String, token: String, request: kz.oyla.app.data.remote.dto.ComfortDto) =
        requestJsonAuth<kz.oyla.app.data.remote.dto.ComfortDto, kz.oyla.app.data.remote.dto.ComfortDto>("/api/v1/sessions/$sessionId/comfort", token, request)
    override suspend fun prompt(sessionId: String, token: String, request: kz.oyla.app.data.remote.dto.PromptRequest) =
        requestJsonAuth<kz.oyla.app.data.remote.dto.PromptEventDto, kz.oyla.app.data.remote.dto.PromptRequest>("/api/v1/sessions/$sessionId/exercise/prompt", token, request)

    override suspend fun skillSummary(sessionId: String, token: String): NetworkResult<kz.oyla.app.data.remote.dto.LessonMarksSummary> = request {
        client.get("${baseUrl.trimEnd('/')}/api/v1/sessions/$sessionId/skill-summary") { header(HttpHeaders.Authorization, "Bearer $token") }
    }

    override suspend fun saveSkillMarks(sessionId: String, token: String, request: kz.oyla.app.data.remote.dto.SaveLessonMarksRequest) =
        requestJsonAuth<kz.oyla.app.data.remote.dto.LessonMarksResult, kz.oyla.app.data.remote.dto.SaveLessonMarksRequest>("/api/v1/sessions/$sessionId/skill-marks", token, request)

    private suspend fun postNoContent(path: String, token: String): NetworkResult<Unit> = try {
        val response = client.post("${baseUrl.trimEnd('/')}$path") { header(HttpHeaders.Authorization, "Bearer $token") }
        if (response.status == HttpStatusCode.NoContent) NetworkResult.Success(Unit) else response.toError()
    } catch (_: Exception) { NetworkResult.NetworkError }

    private suspend inline fun <reified T, reified B> requestJson(path: String, body: B): NetworkResult<T> =
        request {
            client.post("${baseUrl.trimEnd('/')}$path") {
                contentType(ContentType.Application.Json)
                setBody(body)
            }
        }

    private suspend inline fun <reified T, reified B> requestJsonAuth(path: String, token: String, body: B): NetworkResult<T> =
        request {
            client.post("${baseUrl.trimEnd('/')}$path") {
                header(HttpHeaders.Authorization, "Bearer $token")
                contentType(ContentType.Application.Json)
                setBody(body)
            }
        }

    private suspend inline fun <reified T> request(
        block: suspend () -> io.ktor.client.statement.HttpResponse
    ): NetworkResult<T> = try {
        val response = block()
        if (response.status.value in 200..299) {
            NetworkResult.Success(response.body())
        } else {
            response.toError()
        }
    } catch (_: Exception) {
        NetworkResult.NetworkError
    }

    private suspend fun io.ktor.client.statement.HttpResponse.toError(): NetworkResult.HttpError {
        val error = runCatching { body<ErrorResponse>() }.getOrNull()
        return NetworkResult.HttpError(status.value, error?.code, error?.message)
    }

    companion object {
        private fun defaultHttpClient() = HttpClient(OkHttp) {
            install(ContentNegotiation) {
                json(Json { ignoreUnknownKeys = true; explicitNulls = false })
            }
        }
    }
}
