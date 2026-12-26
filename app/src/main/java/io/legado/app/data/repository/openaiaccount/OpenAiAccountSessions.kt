package io.legado.app.data.repository.openaiaccount

import android.content.Context
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import io.legado.app.domain.model.OpenAiAccount
import io.legado.app.domain.model.OpenAiAccountException
import io.legado.app.domain.model.OpenAiAccountFailureKind
import io.legado.app.domain.model.OpenAiAccountKind
import io.legado.app.domain.model.OpenAiSubscriptionModel
import io.legado.app.domain.model.OpenAiSubscriptionUsage
import io.legado.app.domain.model.OpenAiTokens
import io.legado.app.domain.model.OpenAiUsageWindow
import io.legado.app.help.http.await
import io.legado.app.help.http.hasUserInfo
import io.legado.app.help.http.okHttpClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.UUID
import kotlin.math.roundToInt

/** 官方 Sign in with ChatGPT 与 Codex 订阅账号会话。 */
internal class OpenAiAccountSessions(context: Context) {
    private val chatGptStore = OpenAiAccountStore(context, "chatgpt-accounts.v1.enc", "legado.ai.chatgpt.accounts.v1")
    private val codexStore = OpenAiAccountStore(context, "codex-accounts.v1.enc", "legado.ai.codex.accounts.v1")
    private val client: OkHttpClient by lazy {
        okHttpClient.newBuilder()
            .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false).build()
    }
    private val loginLock = Mutex()
    private val sessionLock = Mutex()
    private var retryClientId: String? = null

    fun accounts(kind: OpenAiAccountKind): List<OpenAiAccount> = store(kind).accounts()

    fun account(kind: OpenAiAccountKind, clientId: String?): OpenAiAccount? =
        clientId?.let { id -> accounts(kind).firstOrNull { it.clientId == id } }

    private fun store(kind: OpenAiAccountKind): OpenAiAccountStore =
        if (kind == OpenAiAccountKind.CHATGPT) chatGptStore else codexStore

    suspend fun signIn(kind: OpenAiAccountKind, openBrowser: (String) -> Unit): OpenAiAccount =
        withContext(Dispatchers.IO) {
            loginLock.withLock {
                if (kind == OpenAiAccountKind.CODEX) signInCodex(openBrowser) else signInChatGpt(openBrowser)
            }
        }

    suspend fun signOut(clientId: String): Boolean = withContext(Dispatchers.IO) {
        val removed = sessionLock.withLock {
            val kind = accounts(OpenAiAccountKind.CHATGPT).firstOrNull { it.clientId == clientId }
                ?.let { OpenAiAccountKind.CHATGPT }
                ?: OpenAiAccountKind.CODEX
            val current = account(kind, clientId) ?: return@withLock null
            store(kind).save(current.copy(tokens = null, reauthorizationRequired = false))
            current.tokens to kind
        } ?: return@withContext true
        val (tokens, kind) = removed
        if (tokens == null) return@withContext true
        runCatching {
            val url = "$CHATGPT_ISSUER/oauth/revoke"
            val body = if (kind == OpenAiAccountKind.CODEX) {
                jsonBody(JsonObject().apply {
                    addProperty("token", tokens.refreshToken ?: tokens.accessToken)
                    addProperty("token_type_hint", if (tokens.refreshToken == null) "access_token" else "refresh_token")
                    if (tokens.refreshToken != null) addProperty("client_id", CODEX_CLIENT_ID)
                })
            } else {
                val discovery = getJson("$CHATGPT_ISSUER/.well-known/openid-configuration")
                val endpoint = discovery.stringOrNull("revocation_endpoint")?.toHttpUrl()
                    ?: return@runCatching false
                require(endpoint.isHttps && endpoint.host == "auth.openai.com" && endpoint.port == 443 &&
                    endpoint.hasUserInfo().not() && endpoint.query == null && endpoint.fragment == null)
                FormBody.Builder()
                    .add("client_id", clientId)
                    .add("token", tokens.refreshToken ?: tokens.accessToken)
                    .add("token_type_hint", if (tokens.refreshToken == null) "access_token" else "refresh_token")
                    .build()
            }
            client.newCall(Request.Builder().url(url).post(body).build()).await().use { it.isSuccessful }
        }.getOrDefault(false)
    }

    suspend fun accessToken(kind: OpenAiAccountKind, clientId: String?): String =
        withContext(Dispatchers.IO) {
            sessionLock.withLock {
                val account = account(kind, clientId) ?: throw OpenAiAccountException(
                    "请先登录 OpenAI 账号", OpenAiAccountFailureKind.REAUTHORIZE,
                )
                if (account.needsReauthorization) throw OpenAiAccountException(
                    "OpenAI 登录已过期，请重新授权", OpenAiAccountFailureKind.REAUTHORIZE,
                )
                val tokens = account.tokens ?: throw OpenAiAccountException(
                    "请先登录 OpenAI 账号", OpenAiAccountFailureKind.REAUTHORIZE,
                )
                if (kind == OpenAiAccountKind.CHATGPT && !tokens.allowsPlan) {
                    throw OpenAiAccountException("当前账号缺少 ChatGPT 订阅权限", OpenAiAccountFailureKind.PERMANENT)
                }
                val now = nowSeconds()
                if (tokens.accessToken.isNotBlank() && !tokens.needsRefresh(now)) return@withLock tokens.accessToken
                val refresh = tokens.refreshToken ?: throw OpenAiAccountException(
                    "OpenAI 登录已过期，请重新授权", OpenAiAccountFailureKind.REAUTHORIZE,
                )
                val refreshed = withContext(NonCancellable) {
                    refreshTokens(kind, account, refresh)
                }
                refreshed.accessToken
            }
        }

    suspend fun refreshToken(kind: OpenAiAccountKind, clientId: String?, currentToken: String): String =
        withContext(Dispatchers.IO) {
            sessionLock.withLock {
                val account = account(kind, clientId) ?: throw OpenAiAccountException(
                    "请先登录 OpenAI 账号", OpenAiAccountFailureKind.REAUTHORIZE,
                )
                val tokens = account.tokens ?: throw OpenAiAccountException(
                    "OpenAI 登录已过期，请重新授权", OpenAiAccountFailureKind.REAUTHORIZE,
                )
                if (tokens.accessToken != currentToken) return@withLock tokens.accessToken
                val refresh = tokens.refreshToken ?: throw OpenAiAccountException(
                    "OpenAI 登录已过期，请重新授权", OpenAiAccountFailureKind.REAUTHORIZE,
                )
                withContext(NonCancellable) { refreshTokens(kind, account, refresh).accessToken }
            }
        }

    suspend fun listModels(kind: OpenAiAccountKind, clientId: String?): List<OpenAiSubscriptionModel> {
        val token = accessToken(kind, clientId)
        val url = if (kind == OpenAiAccountKind.CODEX) {
            "$CODEX_API/models?client_version=0.171.0"
        } else "$CHATGPT_API/models"
        val json = if (kind == OpenAiAccountKind.CODEX) {
            getCodexJson(url, token)
        } else {
            readJson(Request.Builder().url(url).header("Authorization", "Bearer $token").build())
        }
        return parseChatGptModels(json)
    }

    suspend fun queryUsage(kind: OpenAiAccountKind, clientId: String?): OpenAiSubscriptionUsage {
        val token = accessToken(kind, clientId)
        val json = getCodexJson("https://chatgpt.com/backend-api/wham/usage", token)
        return parseCodexUsage(json)
    }

    private suspend fun signInChatGpt(openBrowser: (String) -> Unit): OpenAiAccount {
        val previous = account(OpenAiAccountKind.CHATGPT, retryClientId)
            ?: account(OpenAiAccountKind.CHATGPT, null)
        val requestedId = previous?.clientId ?: retryClientId
        val hostId = chatGptStore.hostId()
        val attempt = OpenAiAuthorization.create()
        val redirect: String
        val callback = OpenAiLoopback().use { listener ->
            redirect = listener.redirectUri
            val url = attempt.chatGptUrl(
                hostId, redirect, requestedId, previous?.email,
                planConsent = previous?.tokens?.allowsPlan == false,
            )
            withContext(Dispatchers.Main) { openBrowser(url.toString()) }
            listener.await(attempt.state)
        }
        retryClientId = null
        if (callback is OpenAiCallback.Rejected) throw OpenAiAccountException("ChatGPT 授权被拒绝")
        val code = callback as OpenAiCallback.Code
        val issued = code.clientId ?: requestedId
        if (issued.isNullOrBlank() || issued == CHATGPT_DYNAMIC_CLIENT ||
            (requestedId != null && issued != requestedId)
        ) throw OpenAiAccountException("ChatGPT 身份校验失败")
        return sessionLock.withLock {
            val response = requestTokens(
                "$CHATGPT_ISSUER/api/accounts/oauth/token",
                FormBody.Builder()
                    .add("grant_type", "authorization_code")
                    .add("client_id", issued)
                    .add("resource", CHATGPT_API)
                    .add("code", code.value)
                    .add("code_verifier", attempt.verifier)
                    .add("redirect_uri", redirect)
                    .build(),
            )
            if (response.error == "invalid_grant" && previous == null) retryClientId = issued
            val data = response.body ?: throw OpenAiAccountException("ChatGPT 登录失败")
            val idToken = data.stringOrNull("id_token") ?: throw OpenAiAccountException("ChatGPT 身份校验失败")
            val keys = getJson("$CHATGPT_ISSUER/.well-known/jwks.json")
            val identity = verifyOpenAiIdentity(idToken, keys, issued, attempt.nonce)
            val known = account(OpenAiAccountKind.CHATGPT, issued)
            if (known != null && known.subject != identity.subject) {
                throw OpenAiAccountException("ChatGPT 账号与预期不一致")
            }
            val tokens = readChatGptTokens(data)
            OpenAiAccount(
                clientId = issued,
                subject = identity.subject,
                email = identity.email ?: known?.email,
                tokens = tokens,
            ).also(chatGptStore::save)
        }
    }

    private suspend fun signInCodex(openBrowser: (String) -> Unit): OpenAiAccount {
        val previous = account(OpenAiAccountKind.CODEX, null)
        val attempt = OpenAiAuthorization.create()
        val response = try {
            OpenAiLoopback(port = 1455, redirectHost = "localhost").use { listener ->
                val url = attempt.codexUrl(listener.redirectUri, previous?.email)
                withContext(Dispatchers.Main) { openBrowser(url.toString()) }
                val callback = listener.await(attempt.state)
                if (callback is OpenAiCallback.Rejected) throw OpenAiAccountException("Codex 授权被拒绝")
                val code = callback as OpenAiCallback.Code
                if (code.clientId != null && code.clientId != CODEX_CLIENT_ID) {
                    throw OpenAiAccountException("Codex 身份校验失败")
                }
                requestTokens(
                    "$CHATGPT_ISSUER/oauth/token",
                    FormBody.Builder()
                        .add("grant_type", "authorization_code")
                        .add("client_id", CODEX_CLIENT_ID)
                        .add("redirect_uri", listener.redirectUri)
                        .add("code_verifier", attempt.verifier)
                        .add("code", code.value)
                        .build(),
                ).body ?: throw OpenAiAccountException("Codex 登录失败")
            }
        } catch (_: java.net.BindException) {
            OpenAiLoopback(port = 1457, redirectHost = "localhost").use { listener ->
                val url = attempt.codexUrl(listener.redirectUri, previous?.email)
                withContext(Dispatchers.Main) { openBrowser(url.toString()) }
                val callback = listener.await(attempt.state)
                if (callback is OpenAiCallback.Rejected) throw OpenAiAccountException("Codex 授权被拒绝")
                val code = callback as OpenAiCallback.Code
                if (code.clientId != null && code.clientId != CODEX_CLIENT_ID) {
                    throw OpenAiAccountException("Codex 身份校验失败")
                }
                requestTokens(
                    "$CHATGPT_ISSUER/oauth/token",
                    FormBody.Builder()
                        .add("grant_type", "authorization_code")
                        .add("client_id", CODEX_CLIENT_ID)
                        .add("redirect_uri", listener.redirectUri)
                        .add("code_verifier", attempt.verifier)
                        .add("code", code.value)
                        .build(),
                ).body ?: throw OpenAiAccountException("Codex 登录失败")
            }
        }
        val idToken = response.stringOrNull("id_token") ?: throw OpenAiAccountException("Codex 身份校验失败")
        val keys = getJson("$CHATGPT_ISSUER/.well-known/jwks.json")
        val identity = verifyOpenAiIdentity(idToken, keys, CODEX_CLIENT_ID, nonce = null)
        val tokens = readCodexTokens(response)
        val workspace = codexWorkspace(tokens.accessToken)
        return sessionLock.withLock {
            val existing = accounts(OpenAiAccountKind.CODEX).firstOrNull {
                it.subject == identity.subject && it.codexWorkspaceId == workspace
            }
            OpenAiAccount(
                clientId = existing?.clientId ?: UUID.randomUUID().toString(),
                subject = identity.subject,
                email = identity.email ?: existing?.email,
                tokens = tokens,
                codexWorkspaceId = workspace,
            ).also(codexStore::save)
        }
    }

    private suspend fun refreshTokens(
        kind: OpenAiAccountKind,
        account: OpenAiAccount,
        refresh: String,
    ): OpenAiTokens {
        val response = if (kind == OpenAiAccountKind.CODEX) {
            requestTokens(
                "$CHATGPT_ISSUER/oauth/token",
                jsonBody(JsonObject().apply {
                    addProperty("client_id", CODEX_CLIENT_ID)
                    addProperty("grant_type", "refresh_token")
                    addProperty("refresh_token", refresh)
                }),
            )
        } else {
            requestTokens(
                "$CHATGPT_ISSUER/api/accounts/oauth/token",
                FormBody.Builder()
                    .add("grant_type", "refresh_token")
                    .add("client_id", account.clientId)
                    .add("resource", CHATGPT_API)
                    .add("refresh_token", refresh)
                    .build(),
            )
        }
        val data = response.body ?: throw OpenAiAccountException(
            "OpenAI 令牌刷新失败", OpenAiAccountFailureKind.RETRYABLE,
        )
        val renewed = if (kind == OpenAiAccountKind.CODEX) {
            readCodexTokens(data, refresh)
        } else {
            readChatGptTokens(data, account.tokens?.scopes.orEmpty())
        }
        if (kind == OpenAiAccountKind.CODEX && codexWorkspace(renewed.accessToken) != account.codexWorkspaceId) {
            store(kind).save(account.copy(reauthorizationRequired = true))
            throw OpenAiAccountException("Codex 工作区已变更，请重新授权", OpenAiAccountFailureKind.REAUTHORIZE)
        }
        store(kind).save(account.copy(tokens = renewed, reauthorizationRequired = false))
        return renewed
    }

    private suspend fun requestTokens(url: String, body: okhttp3.RequestBody): TokenResponse =
        readJson(Request.Builder().url(url).post(body).build()).let { json ->
            val code = json.objectOrNull("error")?.stringOrNull("code")
                ?: json.stringOrNull("error")
            TokenResponse(json.takeIf { code == null }, code)
        }

    private suspend fun getJson(url: String): JsonObject =
        readJson(Request.Builder().url(url).get().build())

    private suspend fun readJson(request: Request): JsonObject {
        val response = client.newCall(request).await()
        return response.use {
            val body = runCatching { it.body.string() }.getOrNull()
            if (!it.isSuccessful) {
                val parsed = runCatching { body?.let { text -> JsonParser.parseString(text).asJsonObject } }.getOrNull()
                throw chatGptRequestError(it.code, parsed)
            }
            runCatching { JsonParser.parseString(requireNotNull(body)).asJsonObject }.getOrNull()
                ?: throw OpenAiAccountException("OpenAI 响应格式异常", OpenAiAccountFailureKind.RETRYABLE)
        }
    }

    private suspend fun getCodexJson(url: String, token: String): JsonObject {
        val endpoint = url.toHttpUrl()
        require(endpoint.isHttps && endpoint.host == "chatgpt.com" && endpoint.port == 443 &&
            endpoint.encodedPath in listOf("/backend-api/codex/models", "/backend-api/wham/usage"))
        val request = Request.Builder().url(endpoint)
            .header("Authorization", "Bearer $token")
            .header("ChatGPT-Account-Id", codexWorkspace(token))
            .get().build()
        return readJson(request)
    }

    private fun readChatGptTokens(data: JsonObject, previousScopes: Set<String> = emptySet()): OpenAiTokens {
        val access = data.stringOrNull("access_token")?.takeIf(String::isNotBlank)
            ?: throw OpenAiAccountException("ChatGPT 身份校验失败")
        val lifetime = runCatching { data.get("expires_in")?.asLong }.getOrNull()
        if (lifetime == null || lifetime !in 1..86400 ||
            !data.stringOrNull("token_type").equals("Bearer", ignoreCase = true)
        ) throw OpenAiAccountException("ChatGPT 身份校验失败")
        val scopes = data.stringOrNull("scope")?.split(' ')?.filter(String::isNotBlank)?.toSet()
            ?: previousScopes
        return OpenAiTokens(access, data.stringOrNull("refresh_token"), nowSeconds() + lifetime, scopes)
    }

    private fun readCodexTokens(data: JsonObject, previousRefresh: String? = null): OpenAiTokens {
        val token = data.stringOrNull("access_token")?.takeIf(String::isNotBlank)
            ?: throw OpenAiAccountException("Codex 身份校验失败")
        val now = nowSeconds()
        val expiresAt = runCatching { decodeJwtObject(token.split('.', limit = 4)[1]).get("exp")?.asLong }.getOrNull()
            ?: data.positiveInt("expires_in")?.let { now + it }
            ?: throw OpenAiAccountException("Codex 身份校验失败")
        require(expiresAt > now)
        return OpenAiTokens(token, data.stringOrNull("refresh_token") ?: previousRefresh, expiresAt)
    }

    private data class TokenResponse(val body: JsonObject?, val error: String? = null)

    private companion object {
        fun nowSeconds(): Long = System.currentTimeMillis() / 1000L

        fun codexWorkspace(token: String): String = codexWorkspaceOf(token)

        fun chatGptRequestError(status: Int?, payload: JsonObject?): OpenAiAccountException {
            val code = payload?.objectOrNull("error")?.stringOrNull("code")
                ?: payload?.stringOrNull("error")
            val kind = when {
                status == 401 || code == "subscription_sharing_invalid_user" -> OpenAiAccountFailureKind.REAUTHORIZE
                status == 408 || status == 429 || (status ?: 0) >= 500 ||
                    code == "subscription_sharing_usage_unavailable" ||
                    code == "subscription_sharing_user_unavailable" -> OpenAiAccountFailureKind.RETRYABLE
                else -> OpenAiAccountFailureKind.PERMANENT
            }
            return OpenAiAccountException(
                "OpenAI 请求失败${status?.let { " (HTTP $it)" }.orEmpty()}${code?.let { " #$it" }.orEmpty()}",
                kind, code, status,
            )
        }

        fun parseChatGptModels(json: JsonObject): List<OpenAiSubscriptionModel> =
            json.arrayOrNull("models")?.filterIsInstance<JsonObject>()?.mapNotNull { item ->
                if (item.stringOrNull("visibility") != "list") return@mapNotNull null
                val slug = item.stringOrNull("slug") ?: return@mapNotNull null
                val name = item.stringOrNull("display_name") ?: slug
                val efforts = item.arrayOrNull("supported_reasoning_levels")
                    ?.filterIsInstance<JsonObject>()?.mapNotNull { it.stringOrNull("effort") }
                    ?.distinct().orEmpty()
                OpenAiSubscriptionModel(
                    id = slug,
                    name = name,
                    contextWindow = item.positiveInt("max_context_window") ?: item.positiveInt("context_window"),
                    supportsReasoning = efforts.isNotEmpty(),
                    canDisableThinking = "none" in efforts,
                    effortLevels = efforts,
                )
            }?.distinctBy { it.id } ?: throw OpenAiAccountException("OpenAI 模型目录格式异常")

        fun parseCodexUsage(json: JsonObject): OpenAiSubscriptionUsage {
            val limits = json.objectOrNull("rate_limit")
            val windows = listOfNotNull(
                limits?.objectOrNull("primary_window"),
                limits?.objectOrNull("secondary_window"),
            ).mapNotNull { window ->
                val used = runCatching { window.get("used_percent")?.asDouble }.getOrNull()
                    ?.takeIf { it in 0.0..100.0 } ?: return@mapNotNull null
                OpenAiUsageWindow(
                    remainingPercent = (100 - used).roundToInt(),
                    durationSeconds = window.positiveInt("limit_window_seconds"),
                    resetsAt = runCatching { window.get("reset_at")?.asLong }.getOrNull()
                        ?.takeIf { it in 1..253402300799L },
                )
            }
            val credits = json.objectOrNull("credits")
            return OpenAiSubscriptionUsage(
                planDisplayName = when (json.stringOrNull("plan_type")?.lowercase()) {
                    "prolite" -> "ChatGPT Pro 100"
                    "pro" -> "ChatGPT Pro 200"
                    "promax" -> "ChatGPT Pro 500"
                    "plus" -> "ChatGPT Plus"
                    "go" -> "ChatGPT Go"
                    "free" -> "ChatGPT Free"
                    else -> json.stringOrNull("plan_type")
                },
                windows = windows,
                creditsBalance = credits?.get("balance")?.takeIf { it.isJsonPrimitive }?.asString
                    ?.takeIf { it.length <= 40 && it.toBigDecimalOrNull() != null },
                unlimitedCredits = credits?.get("unlimited")?.takeIf {
                    it.isJsonPrimitive && it.asJsonPrimitive.isBoolean
                }?.asBoolean == true,
            )
        }

        fun jsonBody(json: JsonObject): RequestBody =
            json.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
    }
}

internal fun codexWorkspaceOf(token: String): String = runCatching {
    decodeJwtObject(token.split('.', limit = 4)[1])
        .objectOrNull("https://api.openai.com/auth")
        ?.stringOrNull("chatgpt_account_id")
        ?.takeIf { Regex("[A-Za-z0-9_-]{1,128}").matches(it) }
}.getOrNull() ?: throw OpenAiAccountException("Codex 工作区身份缺失")
