package kz.oyla.app.data.remote

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kz.oyla.app.data.remote.dto.ActivateDeviceRequest
import kz.oyla.app.data.remote.dto.ActivateDeviceResponse
import kz.oyla.app.data.remote.dto.DeviceAuthMeResponse
import kz.oyla.app.data.remote.dto.DeviceHeartbeatRequest
import kz.oyla.app.data.remote.dto.DeviceCatalogChild
import kz.oyla.app.data.remote.dto.GoalPlan
import kz.oyla.app.data.remote.dto.DeviceCatalogSpecialist
import kz.oyla.app.data.remote.dto.AvailableChildDevice
import kz.oyla.app.data.remote.dto.ChildLessonAssignmentResponse
import kz.oyla.app.data.remote.dto.CreateDeviceLessonRequest
import kz.oyla.app.data.remote.dto.DeviceGame
import kz.oyla.app.data.remote.dto.ChildLastLesson
import kz.oyla.app.data.remote.dto.SaveDeviceTemplateRequest
import kz.oyla.app.data.remote.dto.DeviceLessonResponse
import kz.oyla.app.data.remote.dto.DeviceLessonTemplate
import kz.oyla.app.data.remote.dto.SaasErrorResponse

interface DeviceAuthGateway {
    suspend fun activate(request: ActivateDeviceRequest): NetworkResult<ActivateDeviceResponse>
    suspend fun me(deviceToken: String): NetworkResult<DeviceAuthMeResponse>
    suspend fun heartbeat(deviceToken: String, request: DeviceHeartbeatRequest): NetworkResult<DeviceAuthMeResponse>
    suspend fun children(deviceToken: String): NetworkResult<List<DeviceCatalogChild>> = NetworkResult.HttpError(501, "NOT_IMPLEMENTED", "Недоступно")
    suspend fun specialists(deviceToken: String): NetworkResult<List<DeviceCatalogSpecialist>> = NetworkResult.HttpError(501, "NOT_IMPLEMENTED", "Недоступно")
    suspend fun availableChildDevices(deviceToken: String): NetworkResult<List<AvailableChildDevice>> = NetworkResult.HttpError(501, "NOT_IMPLEMENTED", "Недоступно")
    suspend fun lessonTemplates(deviceToken: String): NetworkResult<List<DeviceLessonTemplate>> = NetworkResult.HttpError(501, "NOT_IMPLEMENTED", "Недоступно")
    suspend fun createLesson(deviceToken: String, request: CreateDeviceLessonRequest): NetworkResult<DeviceLessonResponse> = NetworkResult.HttpError(501, "NOT_IMPLEMENTED", "Недоступно")
    suspend fun currentChildAssignment(deviceToken: String): NetworkResult<ChildLessonAssignmentResponse?> = NetworkResult.HttpError(501, "NOT_IMPLEMENTED", "Недоступно")
    suspend fun currentSpecialistLesson(deviceToken: String): NetworkResult<DeviceLessonResponse?> = NetworkResult.HttpError(501, "NOT_IMPLEMENTED", "Недоступно")
    /** 404 on servers older than the lesson builder: the tablet then hides «Собрать своё». */
    suspend fun gameCatalog(deviceToken: String): NetworkResult<List<DeviceGame>> = NetworkResult.HttpError(501, "NOT_IMPLEMENTED", "Недоступно")
    suspend fun childrenLastLessons(deviceToken: String): NetworkResult<List<ChildLastLesson>> = NetworkResult.HttpError(501, "NOT_IMPLEMENTED", "Недоступно")
    suspend fun saveTemplate(deviceToken: String, request: SaveDeviceTemplateRequest): NetworkResult<DeviceLessonTemplate> = NetworkResult.HttpError(501, "NOT_IMPLEMENTED", "Недоступно")
    /** 404 on servers without the skill map: the tablet then shows no goals. */
    suspend fun goalPlan(deviceToken: String, childId: String): NetworkResult<GoalPlan> = NetworkResult.HttpError(501, "NOT_IMPLEMENTED", "Недоступно")
    /** The child's whole ABLLS map with scores; 404 on servers without it. */
    suspend fun childSkills(deviceToken: String, childId: String): NetworkResult<kz.oyla.app.data.remote.dto.ChildSkillProfile> = NetworkResult.HttpError(501, "NOT_IMPLEMENTED", "Недоступно")
    /** Marks and goals set by hand in the profile; 404 or 405 without an error code on servers that cannot save them yet. */
    suspend fun saveChildSkills(deviceToken: String, childId: String, request: kz.oyla.app.data.remote.dto.SaveChildSkillsRequest): NetworkResult<kz.oyla.app.data.remote.dto.ChildSkillsSaved> = NetworkResult.HttpError(501, "NOT_IMPLEMENTED", "Недоступно")
    suspend fun childLessons(deviceToken: String, childId: String): NetworkResult<List<kz.oyla.app.data.remote.dto.ChildLesson>> = NetworkResult.HttpError(501, "NOT_IMPLEMENTED", "Недоступно")
    suspend fun childrenFlowers(deviceToken: String): NetworkResult<List<kz.oyla.app.data.remote.dto.ChildFlower>> = NetworkResult.HttpError(501, "NOT_IMPLEMENTED", "Недоступно")
    suspend fun updateTemplate(deviceToken: String, templateId: String, request: SaveDeviceTemplateRequest): NetworkResult<DeviceLessonTemplate> = NetworkResult.HttpError(501, "NOT_IMPLEMENTED", "Недоступно")
    suspend fun deleteTemplate(deviceToken: String, templateId: String, specialistId: String): NetworkResult<Unit> = NetworkResult.HttpError(501, "NOT_IMPLEMENTED", "Недоступно")
}

/**
 * Dedicated device-only Ktor client. The DefaultRequest token interceptor is serialized so
 * a request never inherits a different tablet token. No Ktor logging plugin is installed.
 */
class DeviceAuthApiClient(
    private val baseUrl: String,
    httpClient: HttpClient? = null
) : DeviceAuthGateway {
    private val tokenMutex = Mutex()
    private var requestDeviceToken: String? = null
    private val client = httpClient ?: deviceHttpClient { requestDeviceToken }

    override suspend fun activate(request: ActivateDeviceRequest): NetworkResult<ActivateDeviceResponse> = requestJson(
        method = HttpMethod.Post,
        path = "/api/v1/device-auth/activate",
        body = request
    )

    override suspend fun me(deviceToken: String): NetworkResult<DeviceAuthMeResponse> = authenticated(deviceToken) {
        getWithRetry("/api/v1/device-auth/me")
    }

    override suspend fun heartbeat(deviceToken: String, request: DeviceHeartbeatRequest): NetworkResult<DeviceAuthMeResponse> = authenticated(deviceToken) {
        requestJson(HttpMethod.Post, "/api/v1/device-auth/heartbeat", request)
    }

    override suspend fun children(deviceToken: String): NetworkResult<List<DeviceCatalogChild>> = authenticated(deviceToken) {
        getWithRetry("/api/v1/device-data/children")
    }

    override suspend fun specialists(deviceToken: String): NetworkResult<List<DeviceCatalogSpecialist>> = authenticated(deviceToken) {
        getWithRetry("/api/v1/device-data/specialists")
    }

    override suspend fun availableChildDevices(deviceToken: String): NetworkResult<List<AvailableChildDevice>> = authenticated(deviceToken) {
        getWithRetry("/api/v1/device-lessons/available-child-devices")
    }

    override suspend fun lessonTemplates(deviceToken: String): NetworkResult<List<DeviceLessonTemplate>> = authenticated(deviceToken) {
        getWithRetry("/api/v1/device-data/lesson-templates")
    }

    override suspend fun createLesson(deviceToken: String, request: CreateDeviceLessonRequest): NetworkResult<DeviceLessonResponse> = authenticated(deviceToken) {
        requestJson(HttpMethod.Post, "/api/v1/device-lessons", request)
    }

    override suspend fun currentChildAssignment(deviceToken: String): NetworkResult<ChildLessonAssignmentResponse?> = authenticated(deviceToken) {
        getOptional("/api/v1/device-lessons/current-assignment")
    }

    override suspend fun currentSpecialistLesson(deviceToken: String): NetworkResult<DeviceLessonResponse?> = authenticated(deviceToken) {
        getOptional("/api/v1/device-lessons/current")
    }

    override suspend fun gameCatalog(deviceToken: String): NetworkResult<List<DeviceGame>> = authenticated(deviceToken) {
        getWithRetry("/api/v1/device-data/game-catalog")
    }

    override suspend fun childrenLastLessons(deviceToken: String): NetworkResult<List<ChildLastLesson>> = authenticated(deviceToken) {
        getWithRetry("/api/v1/device-data/children-last-lessons")
    }

    override suspend fun goalPlan(deviceToken: String, childId: String): NetworkResult<GoalPlan> = authenticated(deviceToken) {
        getWithRetry("/api/v1/device-data/children/$childId/goal-plan")
    }

    override suspend fun saveTemplate(deviceToken: String, request: SaveDeviceTemplateRequest): NetworkResult<DeviceLessonTemplate> = authenticated(deviceToken) {
        requestJson(HttpMethod.Post, "/api/v1/device-data/lesson-templates", request)
    }

    override suspend fun childSkills(deviceToken: String, childId: String): NetworkResult<kz.oyla.app.data.remote.dto.ChildSkillProfile> = authenticated(deviceToken) {
        getWithRetry("/api/v1/device-data/children/$childId/skills")
    }

    override suspend fun saveChildSkills(deviceToken: String, childId: String, request: kz.oyla.app.data.remote.dto.SaveChildSkillsRequest): NetworkResult<kz.oyla.app.data.remote.dto.ChildSkillsSaved> = authenticated(deviceToken) {
        requestJson(HttpMethod.Post, "/api/v1/device-data/children/$childId/skills", request)
    }

    override suspend fun childLessons(deviceToken: String, childId: String): NetworkResult<List<kz.oyla.app.data.remote.dto.ChildLesson>> = authenticated(deviceToken) {
        getWithRetry("/api/v1/device-data/children/$childId/lessons")
    }

    override suspend fun childrenFlowers(deviceToken: String): NetworkResult<List<kz.oyla.app.data.remote.dto.ChildFlower>> = authenticated(deviceToken) {
        getWithRetry("/api/v1/device-data/children-flowers")
    }

    override suspend fun updateTemplate(deviceToken: String, templateId: String, request: SaveDeviceTemplateRequest): NetworkResult<DeviceLessonTemplate> = authenticated(deviceToken) {
        requestJson(HttpMethod.Put, "/api/v1/device-data/lesson-templates/$templateId", request)
    }

    override suspend fun deleteTemplate(deviceToken: String, templateId: String, specialistId: String): NetworkResult<Unit> = authenticated(deviceToken) {
        try {
            val response = client.request("${baseUrl.trimEnd('/')}/api/v1/device-data/lesson-templates/$templateId?specialistId=$specialistId") { method = HttpMethod.Delete }
            if (response.status.value in 200..299) NetworkResult.Success(Unit) else {
                val error = runCatching { response.body<SaasErrorResponse>().error }.getOrNull()
                NetworkResult.HttpError(response.status.value, error?.code, error?.message)
            }
        } catch (_: Exception) { NetworkResult.NetworkError }
    }

    private suspend fun <T> authenticated(deviceToken: String, request: suspend () -> NetworkResult<T>): NetworkResult<T> =
        tokenMutex.withLock {
            requestDeviceToken = deviceToken
            try { request() } finally { requestDeviceToken = null }
        }

    private suspend inline fun <reified T, reified B> requestJson(method: HttpMethod, path: String, body: B): NetworkResult<T> = try {
        val response = client.request("${baseUrl.trimEnd('/')}$path") {
            this.method = method
            contentType(ContentType.Application.Json)
            setBody(body)
        }
        response.toResult()
    } catch (_: Exception) { NetworkResult.NetworkError }

    private suspend inline fun <reified T> getWithRetry(path: String): NetworkResult<T> {
        repeat(2) { attempt ->
            val result = try { client.get("${baseUrl.trimEnd('/')}$path").toResult<T>() } catch (_: Exception) { NetworkResult.NetworkError }
            if (result !is NetworkResult.NetworkError && (result !is NetworkResult.HttpError || result.statusCode < 500)) return result
            if (attempt == 1) return result
            kotlinx.coroutines.delay(500L * (attempt + 1))
        }
        return NetworkResult.NetworkError
    }

    private suspend inline fun <reified T> getOptional(path: String): NetworkResult<T?> = try {
        val response = client.get("${baseUrl.trimEnd('/')}$path")
        if (response.status == HttpStatusCode.NoContent) NetworkResult.Success(null) else response.toResult()
    } catch (_: Exception) { NetworkResult.NetworkError }

    private suspend inline fun <reified T> HttpResponse.toResult(): NetworkResult<T> = if (status.value in 200..299) {
        NetworkResult.Success(body())
    } else {
        val error = runCatching { body<SaasErrorResponse>().error }.getOrNull()
        NetworkResult.HttpError(status.value, error?.code, error?.message)
    }

    private companion object {
        fun deviceHttpClient(tokenProvider: () -> String?) = HttpClient(OkHttp) {
            expectSuccess = false
            install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true; explicitNulls = false }) }
            install(HttpTimeout) { connectTimeoutMillis = 10_000; requestTimeoutMillis = 20_000; socketTimeoutMillis = 20_000 }
            defaultRequest {
                tokenProvider()?.takeIf { it.isNotBlank() }?.let { header(HttpHeaders.Authorization, "Bearer $it") }
            }
        }
    }
}
