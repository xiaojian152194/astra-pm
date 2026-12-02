package com.astra.pm.shared.net

import com.astra.pm.shared.model.ApiEnvelope
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json

/** 会话状态：token 与当前工作区，供拦截器读取。 */
class Session {
    var token: String? = null
    var workspaceId: Long? = null

    val isLoggedIn: Boolean get() = !token.isNullOrBlank()
}

class ApiException(val status: Int, override val message: String) : Exception(message)

/**
 * 后端客户端。约定：
 * - 所有响应包一层 { code, message, data }，这里统一拆包；
 * - 每个请求带 Authorization 与 X-Workspace-Id；
 * - 路径都相对 /api，baseUrl 只填到 /api 为止（如 http://117.73.22.90:8080/api）。
 */
class ApiClient private constructor(
    baseUrl: String,
    private val session: Session,
    private val http: HttpClient,
) {
    /** 对外只暴露这个构造：HttpClient 是实现细节，避免把 Ktor 类型带进调用方 classpath */
    constructor(baseUrl: String, session: Session) : this(baseUrl, session, defaultHttpClient())

    private val root = baseUrl.trimEnd('/')

    private fun url(path: String): String = root + (if (path.startsWith("/")) path else "/$path")

    private fun io.ktor.client.request.HttpRequestBuilder.auth() {
        session.token?.let { header(HttpHeaders.Authorization, "Bearer $it") }
        session.workspaceId?.let { header("X-Workspace-Id", it.toString()) }
    }

    private suspend inline fun <reified T> unwrap(response: HttpResponse): T {
        if (!response.status.isSuccess()) {
            throw ApiException(response.status.value, "请求失败（HTTP ${response.status.value}）")
        }
        val envelope = response.body<ApiEnvelope<T>>()
        if (envelope.code != 0) throw ApiException(envelope.code, envelope.message)
        return envelope.data ?: throw ApiException(-1, "响应缺少 data")
    }

    suspend fun login(email: String, password: String): com.astra.pm.shared.model.AuthRes =
        unwrap(
            http.post(url("/auth/login")) {
                contentType(ContentType.Application.Json)
                setBody(mapOf("email" to email, "password" to password))
            },
        )

    suspend fun me(): com.astra.pm.shared.model.MeRes =
        unwrap(http.get(url("/auth/me")) { auth() })

    suspend fun overview(): com.astra.pm.shared.model.DashboardOverview =
        unwrap(http.get(url("/dashboard/overview")) { auth() })

    suspend fun projects(): com.astra.pm.shared.model.PageResponse<com.astra.pm.shared.model.ProjectDto> =
        unwrap(http.get(url("/projects?page=0&size=50")) { auth() })

    suspend fun myTasks(): com.astra.pm.shared.model.PageResponse<com.astra.pm.shared.model.TaskDto> =
        unwrap(http.get(url("/tasks?mine=true&page=0&size=50")) { auth() })

    suspend fun board(projectId: Long): com.astra.pm.shared.model.BoardRes =
        unwrap(http.get(url("/projects/$projectId/board")) { auth() })

    suspend fun task(taskId: Long): com.astra.pm.shared.model.TaskDetail =
        unwrap(http.get(url("/tasks/$taskId")) { auth() })

    suspend fun moveTask(taskId: Long, status: String, boardRank: Int = 0): com.astra.pm.shared.model.TaskDto =
        unwrap(
            http.patch(url("/tasks/$taskId/move")) {
                auth()
                contentType(ContentType.Application.Json)
                setBody(mapOf("status" to status, "boardRank" to boardRank))
            },
        )

    suspend fun addComment(taskId: Long, content: String): com.astra.pm.shared.model.CommentDto =
        unwrap(
            http.post(url("/tasks/$taskId/comments")) {
                auth()
                contentType(ContentType.Application.Json)
                setBody(mapOf("content" to content))
            },
        )

    suspend fun createTask(projectId: Long, title: String, priority: String, status: String): com.astra.pm.shared.model.TaskDto =
        unwrap(
            http.post(url("/projects/$projectId/tasks")) {
                auth()
                contentType(ContentType.Application.Json)
                setBody(mapOf("title" to title, "priority" to priority, "status" to status))
            },
        )
}

val sharedJson: Json = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
    encodeDefaults = true
}

fun defaultHttpClient(): HttpClient = HttpClient {
    install(ContentNegotiation) { json(sharedJson) }
    install(HttpTimeout) {
        requestTimeoutMillis = 30_000
        connectTimeoutMillis = 15_000
        socketTimeoutMillis = 60_000
    }
    expectSuccess = false
}
