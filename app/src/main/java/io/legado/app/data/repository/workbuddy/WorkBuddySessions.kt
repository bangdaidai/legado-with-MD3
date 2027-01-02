package io.legado.app.data.repository.workbuddy

import com.google.gson.JsonObject
import io.legado.app.domain.model.WorkBuddyAccount
import io.legado.app.domain.model.WorkBuddyCheckIn
import io.legado.app.domain.model.WorkBuddyCheckInResult
import io.legado.app.domain.model.WorkBuddyCheckInStatus
import io.legado.app.domain.model.WorkBuddyCredentials
import io.legado.app.domain.model.WorkBuddyCredits
import io.legado.app.domain.model.WorkBuddyException
import io.legado.app.domain.model.WorkBuddyFailureKind
import io.legado.app.domain.model.WorkBuddyModel
import io.legado.app.domain.model.WorkBuddyWebSearchHit
import io.legado.app.help.http.NetworkLog
import io.legado.app.help.http.NetworkLogInterceptor
import io.legado.app.help.http.await
import io.legado.app.help.http.hasUserInfo
import io.legado.app.utils.GSON
import kotlinx.coroutines.Dispatchers.IO
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.RequestBody
import okhttp3.Response
import okio.BufferedSink
import java.io.IOException
import java.util.UUID
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

internal const val WORK_BUDDY_API = "https://copilot.tencent.com"
internal const val WORK_BUDDY_CHAT_PATH = "/v2/chat/completions"
internal const val WORK_BUDDY_MODELS_PATH = "/console/enterprises/personal/models"
internal const val WORK_BUDDY_SEARCH_PATH = "/agenttool/v1/search"
internal const val WORK_BUDDY_CREDITS_URL = "https://www.codebuddy.cn/v2/billing/meter/get-user-resource"
internal const val WORK_BUDDY_CHECK_IN_STATUS_PATH = "/v2/billing/meter/checkin-activity-status"
internal const val WORK_BUDDY_CHECK_IN_PATH = "/v2/billing/meter/daily-checkin"

private const val AUTH_TIMEOUT_SECONDS = 20
private const val LOGIN_TIMEOUT_SECONDS = 300L
private const val LOGIN_PENDING_CODE = 11217
private const val INVALID_REFRESH_CODE = 12153

/** WorkBuddy OAuth 登录、令牌刷新、模型目录与个人账号签到。 */
internal class WorkBuddySessions(
    private val storage: WorkBuddyAccountStorage,
    private val clientForTimeout: (Int) -> OkHttpClient = ::workBuddyTimeoutClient,
) {
    private val accountLock = Mutex()
    private val checkInLock = Mutex()
    private val authClient by lazy { workBuddyClient(clientForTimeout(AUTH_TIMEOUT_SECONDS)) }

    fun accounts(): List<WorkBuddyAccount> = storage.read()

    fun account(id: String?): WorkBuddyAccount? =
        id?.let { storage.read().firstOrNull { account -> account.id == it } }

    /** 浏览器授权登录；重新授权已有服务端身份时保留原账号 ID 与任务绑定。 */
    suspend fun signIn(
        expectedAccountId: String? = null,
        openBrowser: (String) -> Unit,
    ): WorkBuddyAccount {
        val stateReply = authClient.readJson(
            workBuddyRequest("/v2/plugin/auth/state?platform=CLI")
                .post(jsonBody(JsonObject()))
                .build(),
        ).workBuddyData()
        val state = stateReply.headerValue("state") ?: throw invalidResponse()
        val authUrl = stateReply.stringOrNull("authUrl")?.toHttpUrlOrNull()
            ?.takeIf { it.isHttps && it.port == 443 && !it.hasUserInfo() && isWorkBuddyHost(it.host) }
            ?: throw invalidResponse()
        val ttl = stateReply.longOrNull("expiresIn")?.takeIf { it > 0 }
            ?.coerceAtMost(LOGIN_TIMEOUT_SECONDS) ?: LOGIN_TIMEOUT_SECONDS
        val deadline = TimeSource.Monotonic.markNow() + ttl.seconds
        openBrowser(authUrl.toString())
        val tokenRequest = workBuddyStateRequest("/v2/plugin/auth/token", state).build()
        while (!deadline.hasPassedNow()) {
            val reply = authClient.readJson(tokenRequest)
            if (workBuddyJsonCode(reply) == LOGIN_PENDING_CODE) {
                delay(2_500)
                continue
            }
            val tokens = reply.workBuddyData()
            val accessToken = tokens.headerValue("accessToken") ?: throw invalidResponse()
            val refreshToken = tokens.headerValue("refreshToken") ?: throw invalidResponse()
            val profile = authClient.readJson(
                workBuddyStateRequest("/v2/plugin/login/account", state)
                    .header("Authorization", "Bearer $accessToken")
                    .build(),
            ).workBuddyData()
            val nowSeconds = nowSeconds()
            val account = WorkBuddyAccount(
                id = UUID.randomUUID().toString(),
                nickname = profile.stringOrNull("nickname"),
                uid = profile.headerValue("uid"),
                enterpriseId = profile.headerValue("enterpriseId"),
                domain = tokens.workBuddyDomain(),
                accessToken = accessToken,
                refreshToken = refreshToken,
                expiresAt = tokens.expiration(nowSeconds),
            )
            return accountLock.withLock {
                withContext(IO) {
                    val (accounts, updated) = mergeWorkBuddyAccount(
                        storage.read(), account, expectedAccountId,
                    ) ?: throw WorkBuddyException("WorkBuddy 重新授权账号与预期不一致")
                    storage.write(accounts)
                    updated
                }
            }
        }
        throw WorkBuddyException("WorkBuddy 登录超时，请重试", WorkBuddyFailureKind.RETRYABLE)
    }

    suspend fun signOut(id: String?) {
        checkInLock.withLock {
            accountLock.withLock {
                if (account(id) != null) withContext(IO) {
                    storage.write(storage.read().filterNot { it.id == id })
                }
            }
        }
    }

    suspend fun <T> withAccount(
        id: String?,
        retryUnauthorized: Boolean = true,
        request: suspend (WorkBuddyCredentials) -> T,
    ): T {
        val current = accountLock.withLock {
            val account = requireAccount(id)
            if (account.expiresAt?.let { it <= nowSeconds() + 60 } == true) refresh(account) else account
        }.credentials()
        currentCoroutineContext().ensureActive()
        return try {
            request(current)
        } catch (error: WorkBuddyException) {
            if (!retryUnauthorized || error.status != 401) throw error
            val refreshed = accountLock.withLock {
                val latest = requireAccount(id)
                if (latest.accessToken != current.accessToken) latest else refresh(latest)
            }.credentials()
            currentCoroutineContext().ensureActive()
            request(refreshed)
        }
    }

    suspend fun credentials(id: String?): WorkBuddyCredentials =
        withAccount(id) { it }

    suspend fun refreshCredentials(id: String?, currentToken: String): WorkBuddyCredentials =
        accountLock.withLock {
            val latest = requireAccount(id)
            if (latest.accessToken != currentToken) latest.credentials() else refresh(latest).credentials()
        }

    suspend fun listModels(id: String?): List<WorkBuddyModel> =
        withAccount(id) { credentials ->
            val reply = authClient.readJson(
                workBuddyRequest(WORK_BUDDY_MODELS_PATH).workBuddyAuthorization(credentials).build(),
            )
            parseWorkBuddyModels(reply.workBuddyData())
        }

    /**
     * agenttool 网页搜索：与 WorkBuddy CLI WebSearchTool 同一接口，消耗账号搜索日配额。
     * 不复用 chat 的流式客户端；authClient 的 20s 总超时与官方 CLI 对齐。
     * 不做自动重试，避免一次失败扣两次配额；401 由 [withAccount] 刷新令牌后重发一次。
     */
    suspend fun webSearch(id: String?, query: String, maxResults: Int): List<WorkBuddyWebSearchHit> =
        withAccount(id) { credentials ->
            val keyword = query.trim()
            require(keyword.isNotBlank()) { "搜索关键词不能为空" }
            val payload = JsonObject().apply {
                addProperty("query", keyword)
                addProperty("type", "text2text")
                addProperty("max_results", maxResults.coerceIn(1, 20))
            }
            val request = workBuddyJsonRequest(credentials.webSearchBaseUrl() + WORK_BUDDY_SEARCH_PATH)
                .workBuddyAuthorization(credentials)
                .post(jsonBody(payload))
                .build()
            parseWorkBuddyWebSearch(authClient.readJson(request))
        }

    suspend fun queryCredits(id: String?): WorkBuddyCredits =
        withAccount(id, retryUnauthorized = false) { credentials ->
            requirePersonalCredits(credentials)
            val request = workBuddyJsonRequest(WORK_BUDDY_CREDITS_URL)
                .workBuddyAuthorization(credentials)
                .post(jsonBody(workBuddyCreditsPayload(nowSeconds())))
                .build()
            parseWorkBuddyCredits(authClient.readJson(request).workBuddyData())
        }

    suspend fun queryCheckInStatus(id: String?): WorkBuddyCheckIn =
        withAccount(id, retryUnauthorized = false) { credentials ->
            val request = workBuddyRequest(WORK_BUDDY_CHECK_IN_STATUS_PATH)
                .workBuddyAuthorization(credentials)
                .post(jsonBody(JsonObject()))
                .build()
            parseWorkBuddyCheckIn(authClient.readJson(request).workBuddyData())
        }

    /** 必须先查服务端当天状态，可领取时才提交领取，超时也不直接重放 POST。 */
    suspend fun claimDailyCredits(id: String?): WorkBuddyCheckInResult = checkInLock.withLock {
        withAccount(id, retryUnauthorized = false) { credentials ->
            val checkIn = checkInStatus(credentials)
            if (checkIn.status != WorkBuddyCheckInStatus.AVAILABLE) {
                return@withAccount WorkBuddyCheckInResult(checkIn)
            }
            val request = workBuddyRequest(WORK_BUDDY_CHECK_IN_PATH)
                .workBuddyAuthorization(credentials)
                .post(dailyCheckInBody)
                .build()
            val data = authClient.readJson(request).workBuddyData()
            val awarded = data.longOrNull("credit")?.takeIf { it > 0 } ?: throw invalidResponse()
            WorkBuddyCheckInResult(checkIn.copy(status = WorkBuddyCheckInStatus.CLAIMED), awarded)
        }
    }

    private suspend fun checkInStatus(credentials: WorkBuddyCredentials): WorkBuddyCheckIn {
        requirePersonalCredits(credentials)
        val request = workBuddyRequest(WORK_BUDDY_CHECK_IN_STATUS_PATH)
            .workBuddyAuthorization(credentials)
            .post(jsonBody(JsonObject()))
            .build()
        return parseWorkBuddyCheckIn(authClient.readJson(request).workBuddyData())
    }

    private fun requireAccount(id: String?): WorkBuddyAccount {
        val account = account(id) ?: throw WorkBuddyException(
            "WorkBuddy 尚未登录", WorkBuddyFailureKind.AUTH_REQUIRED,
        )
        if (account.reauthorizationRequired) throw WorkBuddyException(
            "WorkBuddy 登录已过期，请重新授权", WorkBuddyFailureKind.AUTH_REQUIRED,
        )
        return account
    }

    private fun replaceAccount(account: WorkBuddyAccount) {
        storage.write(storage.read().map { if (it.id == account.id) account else it })
    }

    private suspend fun refresh(account: WorkBuddyAccount): WorkBuddyAccount {
        currentCoroutineContext().ensureActive()
        // 服务端可能在调用方取消前已轮换令牌，因此刷新必须跑完并落盘。
        return withContext(IO + NonCancellable) {
            val request = workBuddyRequest("/v2/plugin/auth/token/refresh").apply {
                header("X-Refresh-Token", account.refreshToken)
                account.enterpriseId?.let { header("X-Enterprise-Id", it) }
                post(jsonBody(JsonObject()))
            }.build()
            val tokens = try {
                authClient.readJson(request).workBuddyData()
            } catch (error: WorkBuddyException) {
                if (error.status != 401 && error.providerCode != INVALID_REFRESH_CODE) throw error
                replaceAccount(account.copy(reauthorizationRequired = true))
                throw WorkBuddyException("WorkBuddy 登录已过期，请重新授权", WorkBuddyFailureKind.AUTH_REQUIRED)
            }
            account.copy(
                accessToken = tokens.headerValue("accessToken") ?: throw invalidResponse(),
                refreshToken = tokens.headerValue("refreshToken") ?: account.refreshToken,
                domain = tokens.workBuddyDomain() ?: account.domain,
                expiresAt = tokens.expiration(nowSeconds()),
            ).also(::replaceAccount)
        }
    }

    private suspend fun OkHttpClient.readJson(request: Request): JsonObject =
        newCall(request).await().use { response ->
            if (!response.isSuccessful) {
                val code = response.code
                val body = runCatching { response.body.string().take(600) }.getOrNull()
                throw WorkBuddyException(
                    "WorkBuddy 请求失败 (HTTP $code${body?.let { ": $it" }.orEmpty()})",
                    kind = if (code == 401 || code == 403) WorkBuddyFailureKind.AUTH_REQUIRED
                    else if (code == 408 || code == 429 || code >= 500) WorkBuddyFailureKind.RETRYABLE
                    else WorkBuddyFailureKind.PERMANENT,
                    status = code,
                )
            }
            runCatching {
                com.google.gson.JsonParser.parseString(response.body.string()).asJsonObject
            }.getOrNull() ?: throw invalidResponse()
        }
}

private fun WorkBuddyAccount.credentials(): WorkBuddyCredentials =
    WorkBuddyCredentials(accessToken, uid, enterpriseId, domain)

private fun requirePersonalCredits(credentials: WorkBuddyCredentials) {
    if (credentials.enterpriseId != null) {
        throw WorkBuddyException("仅个人账号支持查询积分与签到", WorkBuddyFailureKind.PERMANENT)
    }
}

private fun invalidResponse() = WorkBuddyException("WorkBuddy 响应格式异常", WorkBuddyFailureKind.RETRYABLE)

private fun nowSeconds(): Long = System.currentTimeMillis() / 1000L

/**
 * WorkBuddy 登录与账号请求专用客户端：平台默认 TLS 信任，不挂全局缓存/Cookie/Cronet 拦截器，
 * 与 NG 的 aiHttpClient 一致；重定向与重试由 [workBuddyClient] 关闭。
 */
private val workBuddyBaseClient: OkHttpClient by lazy {
    OkHttpClient.Builder()
        .addInterceptor { chain ->
            val request = chain.request().newBuilder()
                .tag(NetworkLog.SourceLabel::class.java, NetworkLog.sourceLabel("WorkBuddy"))
                .tag(NetworkLog.GenerationTrace::class.java, NetworkLog.GenerationTrace())
                .build()
            chain.proceed(request)
        }
        .addInterceptor(NetworkLogInterceptor.aiRequests)
        .build()
}

private fun workBuddyTimeoutClient(timeoutSeconds: Int): OkHttpClient {
    val timeout = timeoutSeconds.toLong().coerceIn(5L, 600L)
    return workBuddyBaseClient.newBuilder()
        .connectTimeout(timeout, java.util.concurrent.TimeUnit.SECONDS)
        .writeTimeout(timeout, java.util.concurrent.TimeUnit.SECONDS)
        .readTimeout(timeout, java.util.concurrent.TimeUnit.SECONDS)
        .callTimeout(timeout, java.util.concurrent.TimeUnit.SECONDS)
        .build()
}

internal fun workBuddyClient(client: OkHttpClient): OkHttpClient = client.newBuilder()
    .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false).build()

/**
 * 对话/流式请求专用客户端：从干净的基础客户端派生，不继承全局 okHttpClient 的桌面 UA、
 * Keep-Alive 拦截器与缓存；流式默认不设读写超时，仅在给定 timeoutMillis 时限制整次调用。
 */
internal fun workBuddyChatClient(timeoutMillis: Long? = null): OkHttpClient {
    val builder = workBuddyBaseClient.newBuilder()
        .followRedirects(false)
        .followSslRedirects(false)
        .retryOnConnectionFailure(false)
        .connectTimeout(60, java.util.concurrent.TimeUnit.SECONDS)
        .writeTimeout(0, java.util.concurrent.TimeUnit.MILLISECONDS)
        .readTimeout(0, java.util.concurrent.TimeUnit.MILLISECONDS)
        .callTimeout(0, java.util.concurrent.TimeUnit.MILLISECONDS)
    if (timeoutMillis != null) {
        require(timeoutMillis in 1000L..600_000L)
        builder
            .callTimeout(timeoutMillis, java.util.concurrent.TimeUnit.MILLISECONDS)
            .readTimeout(timeoutMillis, java.util.concurrent.TimeUnit.MILLISECONDS)
    }
    return builder.build()
}

internal const val WORK_BUDDY_USER_AGENT = "Legado/Android"

internal fun workBuddyJsonRequest(url: String): Request.Builder = Request.Builder().url(url)
    .header("User-Agent", WORK_BUDDY_USER_AGENT)
    .header("Accept", "application/json")

internal fun workBuddyRequest(path: String): Request.Builder = workBuddyJsonRequest(WORK_BUDDY_API + path)

private fun workBuddyStateRequest(path: String, state: String): Request.Builder =
    workBuddyRequest(path).url(
        (WORK_BUDDY_API + path).toHttpUrl().newBuilder().addQueryParameter("state", state).build(),
    )

internal fun Request.Builder.workBuddyAuthorization(credentials: WorkBuddyCredentials): Request.Builder = apply {
    credentials.headers.forEach { (name, value) -> header(name, value) }
}

internal fun jsonBody(json: JsonObject): RequestBody =
    GSON.toJson(json).toRequestBody("application/json; charset=utf-8".toMediaType())

private val dailyCheckInBody = object : RequestBody() {
    private val payload = jsonBody(JsonObject())
    override fun contentType() = payload.contentType()
    override fun contentLength() = payload.contentLength()
    override fun writeTo(sink: BufferedSink) = payload.writeTo(sink)
    override fun isOneShot() = true
}
