package io.legado.app.data.repository.ai

import com.google.gson.JsonObject
import io.legado.app.data.repository.openaiaccount.codexWorkspaceOf
import io.legado.app.domain.gateway.AiStreamEvent
import io.legado.app.domain.gateway.OpenAiAccountGateway
import io.legado.app.domain.model.AiAvailableModel
import io.legado.app.domain.model.AiCallTrace
import io.legado.app.domain.model.AiGenerateRequest
import io.legado.app.domain.model.AiGenerateResponse
import io.legado.app.domain.model.AiHttpException
import io.legado.app.domain.model.AiProtocol
import io.legado.app.domain.model.AiProviderConfig
import io.legado.app.domain.model.OpenAiAccountKind
import io.legado.app.help.http.addHeaders
import io.legado.app.help.http.newCallResponse
import io.legado.app.help.http.newCallStrResponse
import io.legado.app.help.http.postJson
import io.legado.app.utils.GSON
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** ChatGPT / Codex 订阅账号的 Responses API 协议处理器；令牌由 [OpenAiAccountGateway] 动态提供。 */
class OpenAiSubscriptionHandler(
    private val kind: OpenAiAccountKind,
    private val gateway: OpenAiAccountGateway,
) : AiProtocolHandler {

    override val protocols: Set<String> = setOf(
        if (kind == OpenAiAccountKind.CODEX) AiProtocol.CODEX_SUBSCRIPTION
        else AiProtocol.CHATGPT_SUBSCRIPTION,
    )

    override suspend fun generate(
        request: AiGenerateRequest,
        trace: AiCallTrace,
    ): Result<AiGenerateResponse> = withContext(Dispatchers.IO) {
        runCatching { generateInternal(request, trace) }
    }

    override suspend fun stream(
        request: AiGenerateRequest,
        emitEvent: suspend (AiStreamEvent) -> Unit,
        trace: AiCallTrace,
    ) = streamInternal(request, emitEvent, trace)

    override suspend fun fetchModels(
        provider: AiProviderConfig,
        trace: AiCallTrace,
    ): Result<List<AiAvailableModel>> = withContext(Dispatchers.IO) {
        runCatching {
            gateway.listModels(kind).map {
                AiAvailableModel(
                    id = it.id,
                    name = it.name,
                    contextWindow = it.contextWindow ?: 0,
                )
            }
        }
    }

    private suspend fun headers(forceRefresh: Boolean = false): Pair<String, Map<String, String>> {
        val token = if (forceRefresh) gateway.refreshToken(kind, null, gateway.accessToken(kind))
        else gateway.accessToken(kind)
        return token to buildMap {
            put("Authorization", "Bearer $token")
            if (kind == OpenAiAccountKind.CODEX) put("ChatGPT-Account-Id", codexWorkspaceOf(token))
            put("Content-Type", "application/json")
        }
    }

    private suspend fun generateInternal(
        request: AiGenerateRequest,
        trace: AiCallTrace,
    ): AiGenerateResponse {
        val provider = request.model.provider
        require(request.model.modelId.isNotBlank()) { "订阅模型未选择" }
        val body = subscriptionBody(request, stream = false)
        var (token, auth) = headers()
        trace.mark("已发送请求")
        suspend fun send(): String {
            val response = request.httpClient().newCallStrResponse {
                url(responseUrl(provider))
                postJson(GSON.toJson(body))
                addHeaders(provider.aiRequestHeaders(request.sessionId, auth))
            }
            if (!response.isSuccessful()) {
                val errorBody = response.body
                response.raw.close()
                throw AiHttpException(response.code(), response.message(), errorBody)
            }
            val text = response.body ?: ""
            response.raw.close()
            return text
        }
        var raw = try {
            send()
        } catch (error: AiHttpException) {
            if (error.statusCode != 401) throw error
            val refreshed = headers(forceRefresh = true)
            token = refreshed.first
            auth = refreshed.second
            send()
        }
        val root = runCatching { GSON.fromJson(raw, JsonObject::class.java) }.getOrNull()
            ?: throw Exception("OpenAI 订阅响应格式异常")
        val text = root.stringOrNull("output_text") ?: extractResponsesText(root)
        val reasoning = root.extractResponsesReasoning()
        if (text.isNullOrBlank() && reasoning.isNullOrBlank()) {
            throw Exception("OpenAI 订阅返回空内容：${raw.take(300)}")
        }
        return AiGenerateResponse(text = text.orEmpty(), reasoning = reasoning, rawBody = raw)
    }

    private suspend fun streamInternal(
        request: AiGenerateRequest,
        emitEvent: suspend (AiStreamEvent) -> Unit,
        trace: AiCallTrace,
    ) {
        val provider = request.model.provider
        require(request.model.modelId.isNotBlank()) { "订阅模型未选择" }
        val body = subscriptionBody(request, stream = true)
        var (_, auth) = headers()
        trace.mark("已发送请求")
        suspend fun connect(): okhttp3.Response =
            request.httpClient().newCallResponse {
                url(responseUrl(provider))
                postJson(GSON.toJson(body))
                addHeaders(provider.aiRequestHeaders(request.sessionId, auth))
            }.also { response ->
                if (!response.isSuccessful) {
                    val errorBody = runCatching { response.body.string() }.getOrNull()
                    val code = response.code
                    response.close()
                    throw AiHttpException(code, "OpenAI 订阅请求失败", errorBody)
                }
            }
        var response = try {
            connect()
        } catch (error: AiHttpException) {
            if (error.statusCode != 401) throw error
            auth = headers(forceRefresh = true).second
            connect()
        }
        trace.mark("已建立连接")
        var firstContent = true
        try {
            response.readSseData { data ->
                val root = data.toJsonObject() ?: throw Exception("Invalid OpenAI subscription stream chunk")
                root.extractApiErrorMessage()?.let { throw Exception(it) }
                when (root.stringOrNull("type")) {
                    "response.output_text.delta", "response.refusal.delta" -> {
                        root.stringOrNull("delta")?.takeIf { it.isNotEmpty() }?.let {
                            if (firstContent) {
                                firstContent = false
                                trace.markFirstToken()
                            }
                            emitEvent(AiStreamEvent.Content(it))
                        }
                    }
                    "response.reasoning_summary_text.delta", "response.reasoning_text.delta" -> {
                        root.stringOrNull("delta")?.takeIf { it.isNotEmpty() }?.let {
                            emitEvent(AiStreamEvent.Reasoning(it))
                        }
                    }
                    "response.output_item.added", "response.output_item.done" -> {
                        root.get("item")?.asJsonObjectOrNull()?.let { item ->
                            if (item.stringOrNull("type")?.contains("call") == true) {
                                emitEvent(
                                    AiStreamEvent.ToolCallDelta(
                                        id = item.stringOrNull("call_id") ?: item.stringOrNull("id"),
                                        index = root.stringOrNull("output_index")?.toIntOrNull(),
                                        name = item.stringOrNull("name"),
                                        argumentsDelta = item.stringOrNull("arguments"),
                                        rawType = item.stringOrNull("type").orEmpty(),
                                    )
                                )
                            }
                        }
                    }
                }
            }
        } finally {
            response.close()
        }
    }

    private fun subscriptionBody(request: AiGenerateRequest, stream: Boolean): MutableMap<String, Any?> {
        val params = request.params
        return mutableMapOf<String, Any?>(
            "model" to request.model.modelId,
            "input" to request.messages.toOpenAiResponsesInput(),
        ).apply {
            if (stream) this["stream"] = true
            request.tools.takeIf { it.isNotEmpty() }?.let { this["tools"] = it.toOpenAiResponsesTools() }
            applyResponsesWebSearch(params)
            params.temperature?.let { this["temperature"] = it }
            params.maxOutputTokens?.let { this["max_output_tokens"] = it }
            params.topP?.let { this["top_p"] = it }
            if (hasReasoningCapability(request.model.capabilities)) {
                this["reasoning"] = buildMap<String, Any> {
                    put("summary", "auto")
                    params.reasoningLevel.effortFor(request.model.provider)?.let { put("effort", it) }
                }
            }
        }
    }

    private fun responseUrl(provider: AiProviderConfig): String {
        val base = provider.baseUrl.trimEnd('/')
        val path = provider.responsesPath.ifBlank { "/responses" }
        return if (path.startsWith("http", ignoreCase = true)) path else base + normalizeEndpointPath(path, "/responses")
    }
}

private fun extractResponsesText(root: JsonObject): String? = buildString {
    root.arrayOrNull("output")?.filterIsInstance<JsonObject>()?.forEach { item ->
        if (item.stringOrNull("type") != "message") return@forEach
        item.arrayOrNull("content")?.filterIsInstance<JsonObject>()?.forEach { part ->
            if (part.stringOrNull("type") in setOf("output_text", "refusal")) {
                append(part.stringOrNull("text").orEmpty())
            }
        }
    }
}.takeIf { it.isNotEmpty() }

private fun JsonObject.extractResponsesReasoning(): String? = buildString {
    arrayOrNull("output")?.filterIsInstance<JsonObject>()?.forEach { item ->
        if (item.stringOrNull("type") != "reasoning") return@forEach
        item.arrayOrNull("summary")?.filterIsInstance<JsonObject>()?.forEach { part ->
            append(part.stringOrNull("text").orEmpty())
        }
    }
}.takeIf { it.isNotEmpty() }

private fun JsonObject.stringOrNull(key: String): String? =
    get(key)?.takeIf { it.isJsonPrimitive }?.asString

private fun JsonObject.arrayOrNull(key: String) =
    get(key)?.takeIf { it.isJsonArray }?.asJsonArray

private fun JsonObject.asJsonObjectOrNull(): JsonObject? =
    takeIf { it.isJsonObject }?.asJsonObject
