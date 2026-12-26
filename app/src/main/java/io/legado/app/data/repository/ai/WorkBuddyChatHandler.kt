package io.legado.app.data.repository.ai

import io.legado.app.data.repository.workbuddy.WORK_BUDDY_CHAT_PATH
import io.legado.app.domain.gateway.AiStreamEvent
import io.legado.app.domain.gateway.WorkBuddyGateway
import io.legado.app.domain.model.AiAvailableModel
import io.legado.app.domain.model.AiCallTrace
import io.legado.app.domain.model.AiGenerateRequest
import io.legado.app.domain.model.AiGenerateResponse
import io.legado.app.domain.model.AiHttpException
import io.legado.app.domain.model.AiProtocol
import io.legado.app.domain.model.AiProviderConfig
import io.legado.app.domain.model.NoOpTrace
import io.legado.app.help.http.StrResponse
import io.legado.app.help.http.addHeaders
import io.legado.app.help.http.newCallResponse
import io.legado.app.help.http.newCallStrResponse
import io.legado.app.help.http.postJson
import io.legado.app.utils.GSON
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** WorkBuddy 订阅账号的 OpenAI 兼容对话协议；令牌由 [WorkBuddyGateway] 动态提供与刷新。 */
class WorkBuddyChatHandler(
    private val workBuddyGateway: WorkBuddyGateway,
) : AiProtocolHandler {

    override val protocols = setOf(AiProtocol.WORKBUDDY_CHAT)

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
            workBuddyGateway.listModels().map {
                AiAvailableModel(
                    id = it.id,
                    name = it.name,
                    contextWindow = it.contextWindow ?: 0,
                    maxOutputTokens = it.maxOutputTokens ?: 0,
                )
            }
        }
    }

    private suspend fun generateInternal(
        request: AiGenerateRequest,
        trace: AiCallTrace,
    ): AiGenerateResponse {
        val provider = request.model.provider
        require(request.model.modelId.isNotBlank()) { "WorkBuddy 模型未选择" }
        val body = chatBody(request, stream = false)
        val credentials = workBuddyGateway.credentials()
        trace.mark("已发送请求")
        suspend fun send(token: String): Pair<StrResponse, AiGenerateResponse?> {
            val response = request.httpClient().newCallStrResponse {
                url(chatUrl(provider))
                postJson(GSON.toJson(body))
                addHeaders(
                    provider.aiRequestHeaders(
                        sessionId = request.sessionId,
                        protocolHeaders = credentials.headers + ("Authorization" to "Bearer $token") +
                            ("Content-Type" to "application/json"),
                    )
                )
            }
            if (response.code() == 401) return response to null
            if (!response.isSuccessful()) {
                val exception = AiHttpException(response.code(), response.message(), response.body)
                response.raw.close()
                throw exception
            }
            val json = GSON.fromJson(response.body, OpenAiChatResponse::class.java)
            val choice = json?.choices?.firstOrNull()
            val text = choice?.message?.content
            val reasoning = choice?.message?.reasoningContent?.takeIf { it.isNotBlank() }
            if (text.isNullOrBlank() && reasoning == null) {
                response.raw.close()
                throw Exception("WorkBuddy 返回空内容：${response.body?.take(300) ?: "<no body>"}")
            }
            return response to AiGenerateResponse(
                text = text.orEmpty(),
                reasoning = reasoning,
                rawBody = response.body,
                finishReason = choice?.finish_reason,
            )
        }
        var result = send(credentials.accessToken)
        if (result.second == null) {
            result.first.raw.close()
            val refreshed = workBuddyGateway.refreshCredentials(null, credentials.accessToken)
            result = send(refreshed.accessToken)
        }
        result.first.raw.close()
        val answer = result.second ?: throw AiHttpException(401, "WorkBuddy 授权已过期")
        if (answer.text.isBlank()) {
            throw Exception("WorkBuddy 仅返回思考内容，请调整思考档位或换用其他模型")
        }
        return answer
    }

    private suspend fun streamInternal(
        request: AiGenerateRequest,
        emitEvent: suspend (AiStreamEvent) -> Unit,
        trace: AiCallTrace,
    ) {
        val provider = request.model.provider
        require(request.model.modelId.isNotBlank()) { "WorkBuddy 模型未选择" }
        val body = chatBody(request, stream = true)
        val credentials = workBuddyGateway.credentials()
        trace.mark("已发送请求")
        suspend fun connect(token: String): okhttp3.Response =
            request.httpClient().newCallResponse {
                url(chatUrl(provider))
                postJson(GSON.toJson(body))
                addHeaders(
                    provider.aiRequestHeaders(
                        sessionId = request.sessionId,
                        protocolHeaders = credentials.headers + ("Authorization" to "Bearer $token") +
                            ("Content-Type" to "application/json"),
                    )
                )
            }.also { response ->
                if (!response.isSuccessful && response.code != 401) {
                    val errorBody = runCatching { response.body.string() }.getOrNull()
                    val code = response.code
                    response.close()
                    throw AiHttpException(code, "WorkBuddy 流式请求失败", errorBody)
                }
            }
        var response = connect(credentials.accessToken)
        if (response.code == 401) {
            response.close()
            val refreshed = workBuddyGateway.refreshCredentials(null, credentials.accessToken)
            response = connect(refreshed.accessToken)
        }
        if (response.code == 401) {
            response.close()
            throw AiHttpException(401, "WorkBuddy 授权已过期")
        }
        trace.mark("已建立连接")
        var firstContent = true
        try {
            response.readSseData { data ->
                val root = data.toJsonObject() ?: return@readSseData
                root.extractApiErrorMessage()?.let { throw Exception(it) }
                runCatching {
                    val chunk = GSON.fromJson(data, OpenAiChatStreamChunk::class.java)
                    val delta = chunk?.choices?.firstOrNull()?.delta ?: return@runCatching
                    val reasoning = delta.reasoning_content ?: delta.reasoning
                    if (!reasoning.isNullOrEmpty()) emitEvent(AiStreamEvent.Reasoning(reasoning))
                    val content = delta.content
                    if (!content.isNullOrEmpty()) {
                        if (firstContent) {
                            firstContent = false
                            trace.markFirstToken()
                        }
                        emitEvent(AiStreamEvent.Content(content))
                    }
                    delta.tool_calls?.forEach { toolCall ->
                        emitEvent(
                            AiStreamEvent.ToolCallDelta(
                                id = toolCall.id,
                                index = toolCall.index,
                                name = toolCall.function?.name,
                                argumentsDelta = toolCall.function?.arguments,
                                rawType = toolCall.type ?: "tool_call",
                            )
                        )
                    }
                }.getOrElse { throw Exception("Invalid WorkBuddy stream chunk", it) }
            }
        } finally {
            response.close()
        }
    }

    private fun chatBody(request: AiGenerateRequest, stream: Boolean): MutableMap<String, Any?> {
        val params = request.params
        return mutableMapOf<String, Any?>(
            "model" to request.model.modelId,
            "messages" to request.messages.toOpenAiChatMessages(),
        ).apply {
            if (stream) this["stream"] = true
            request.tools.takeIf { it.isNotEmpty() }?.let { this["tools"] = it.toOpenAiChatTools() }
            params.temperature?.let { this["temperature"] = it }
            params.maxOutputTokens?.let { this["max_tokens"] = it }
            params.topP?.let { this["top_p"] = it }
            if (hasReasoningCapability(request.model.capabilities)) {
                params.reasoningLevel.effortFor(request.model.provider)?.let {
                    this["reasoning_effort"] = it
                }
            }
            applyThinkingSwitch(request.model.provider, params.reasoningLevel)
            applyGenericReasoningOff(request.model.provider, request.model.modelId, params.reasoningLevel)
        }
    }

    private fun chatUrl(provider: AiProviderConfig): String {
        val base = provider.baseUrl.trimEnd('/')
        require(base.isNotBlank()) { "WorkBuddy baseUrl 未配置" }
        val path = normalizeEndpointPath(provider.chatPath.orEmpty(), WORK_BUDDY_CHAT_PATH)
        return if (path.startsWith("http://", ignoreCase = true) || path.startsWith("https://", ignoreCase = true)) {
            path
        } else base + path
    }
}
