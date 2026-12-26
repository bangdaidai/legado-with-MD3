package io.legado.app.data.repository.ai

import androidx.annotation.Keep
import io.legado.app.domain.gateway.AiStreamEvent
import io.legado.app.domain.model.AiAvailableModel
import io.legado.app.domain.model.AiCallTrace
import io.legado.app.domain.model.AiGenerateRequest
import io.legado.app.domain.model.AiGenerateResponse
import io.legado.app.domain.model.AiGenerationParams
import io.legado.app.domain.model.AiHttpException
import io.legado.app.domain.model.AiMessage
import io.legado.app.domain.model.AiMessageRole
import io.legado.app.domain.model.AiNativeWebSearchSupport
import io.legado.app.domain.model.AiProtocol
import io.legado.app.domain.model.AiProviderConfig
import io.legado.app.domain.model.AiReasoningLevel
import io.legado.app.domain.model.AiToolDefinition
import io.legado.app.domain.model.nativeWebSearchSupport
import io.legado.app.help.MimoEndpoints
import io.legado.app.help.http.addHeaders
import io.legado.app.help.http.newCallResponse
import io.legado.app.help.http.newCallStrResponse
import io.legado.app.help.http.okHttpClient
import io.legado.app.help.http.postJson
import io.legado.app.utils.GSON
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class OpenAiChatHandler : AiProtocolHandler {

    override val protocols = setOf(AiProtocol.OPENAI_CHAT_COMPLETIONS)

    override suspend fun generate(
        request: AiGenerateRequest,
        trace: AiCallTrace
    ): Result<AiGenerateResponse> =
        withContext(Dispatchers.IO) {
            runCatching { generateInternal(request, trace) }
        }

    override suspend fun stream(
        request: AiGenerateRequest,
        emitEvent: suspend (AiStreamEvent) -> Unit,
        trace: AiCallTrace
    ) {
        streamInternal(request, emitEvent, trace)
    }

    override suspend fun fetchModels(
        provider: AiProviderConfig,
        trace: AiCallTrace
    ): Result<List<AiAvailableModel>> =
        withContext(Dispatchers.IO) {
            runCatching { fetchModelsInternal(provider, trace) }
        }

    private suspend fun generateInternal(request: AiGenerateRequest, trace: AiCallTrace): AiGenerateResponse {
        val provider = request.model.provider
        require(provider.baseUrl.isNotBlank() && provider.apiKey.isNotBlank() && request.model.modelId.isNotBlank()) {
            "OpenAI-compatible configuration incomplete: baseUrl, apiKey, and model are required"
        }
        val keyRotator = KeyRotator(provider.apiKey)
        val params = request.params
        val body = mutableMapOf<String, Any?>(
            "model" to request.model.modelId,
            "messages" to request.messages.toOpenAiChatMessages()
        )
        request.tools.takeIf { it.isNotEmpty() }?.let { body["tools"] = it.toOpenAiChatTools() }
        params.temperature?.let { body["temperature"] = it }
        params.maxOutputTokens?.let { body["max_tokens"] = it }
        params.topP?.let { body["top_p"] = it }
        if (hasReasoningCapability(request.model.capabilities)) {
            params.reasoningLevel.effortFor(provider)?.let {
                body["reasoning_effort"] = it
            }
        }
        body.applyThinkingSwitch(provider, params.reasoningLevel)
        body.applyZhipuThinking(provider, request.model.modelId, params.reasoningLevel)
        body.applyGenericReasoningOff(provider, request.model.modelId, params.reasoningLevel)
        body.applySenseNovaThinking(provider, request.model.modelId, params.reasoningLevel)
        body.applyProviderWebSearch(provider, params)

        // 返回 null 代表「只有思考内容」，交给外层降级重试；其余失败照旧抛出
        var reasoningPreview: String? = null
        suspend fun send(): AiGenerateResponse? =
            retryWithBackoff(maxAttempts = 3, keyRotator = keyRotator) {
                trace.mark("已发送请求")
                val activeKey = keyRotator.currentKey
                val effectiveBaseUrl = resolveOpenAiCompatibleBaseUrl(provider.baseUrl, activeKey)
                val chatUrl = resolveEndpointUrl(effectiveBaseUrl, provider.chatPath, "/chat/completions", activeKey)
                val response = request.httpClient().newCallStrResponse {
                    url(chatUrl)
                    postJson(GSON.toJson(body))
                    addHeaders(
                        provider.aiRequestHeaders(
                            sessionId = request.sessionId,
                            protocolHeaders = mapOf(
                                "Authorization" to "Bearer $activeKey",
                                "Content-Type" to "application/json"
                            )
                        )
                    )
                }
                trace.mark("已收到响应")
                if (!response.isSuccessful()) {
                    throw AiHttpException(response.code(), response.message(), response.body)
                }
                val json = GSON.fromJson(response.body, OpenAiChatResponse::class.java)
                val message = json?.choices?.firstOrNull()?.message
                val text = message?.content
                val reasoning = message?.reasoningContent?.takeIf { it.isNotBlank() }
                if (text.isNullOrBlank()) {
                    if (reasoning != null) {
                        // 排障关键：把模型实际吐出的思考片段带给日志，一眼看出模型在干嘛
                        reasoningPreview = reasoning.take(300)
                        null
                    } else {
                        throw Exception("Empty AI response: ${response.body?.take(300) ?: "<no body>"}")
                    }
                } else {
                    AiGenerateResponse(
                        text = text,
                        reasoning = reasoning,
                        rawBody = response.body,
                        finishReason = json?.choices?.firstOrNull()?.finish_reason,
                    )
                }
            }

        send()?.let { return it }
        // 思考把 max_tokens 花光了：显式关掉思考、抬高输出上限再试一次，比直接失败划算
        body.applyThinkingSwitch(provider, AiReasoningLevel.OFF)
        body.applyZhipuThinking(provider, request.model.modelId, AiReasoningLevel.OFF)
        // 先清掉正常路径可能留下的强度值，再按 OFF 下发各供应商的关闭写法
        // （SenseNova 的 reasoning_effort="none" 本身就是关闭思考，必须留在请求里）
        body.remove("reasoning_effort")
        body.applyGenericReasoningOff(provider, request.model.modelId, AiReasoningLevel.OFF)
        body.applySenseNovaThinking(provider, request.model.modelId, AiReasoningLevel.OFF)
        body["max_tokens"] = maxOf(params.maxOutputTokens ?: 0, REASONING_FALLBACK_MAX_TOKENS)
        return send()
            ?: throw Exception(
                "AI response contains only reasoning content; disable thinking for this model" +
                    (reasoningPreview?.let { "；思考内容片段：$it" } ?: "")
            )
    }

    private suspend fun streamInternal(
        request: AiGenerateRequest,
        emitEvent: suspend (AiStreamEvent) -> Unit,
        trace: AiCallTrace
    ) {
        val provider = request.model.provider
        require(provider.baseUrl.isNotBlank() && provider.apiKey.isNotBlank() && request.model.modelId.isNotBlank()) {
            "OpenAI-compatible configuration incomplete: baseUrl, apiKey, and model are required"
        }
        val keyRotator = KeyRotator(provider.apiKey)
        val params = request.params
        val body = mutableMapOf<String, Any?>(
            "model" to request.model.modelId,
            "messages" to request.messages.toOpenAiChatMessages(),
            "stream" to true
        )
        request.tools.takeIf { it.isNotEmpty() }?.let { body["tools"] = it.toOpenAiChatTools() }
        params.temperature?.let { body["temperature"] = it }
        params.maxOutputTokens?.let { body["max_tokens"] = it }
        params.topP?.let { body["top_p"] = it }
        if (hasReasoningCapability(request.model.capabilities)) {
            params.reasoningLevel.effortFor(provider)?.let {
                body["reasoning_effort"] = it
            }
        }
        body.applyThinkingSwitch(provider, params.reasoningLevel)
        body.applyZhipuThinking(provider, request.model.modelId, params.reasoningLevel)
        body.applyGenericReasoningOff(provider, request.model.modelId, params.reasoningLevel)
        body.applySenseNovaThinking(provider, request.model.modelId, params.reasoningLevel)
        body.applyProviderWebSearch(provider, params)

        // For streaming, we retry before establishing the SSE connection.
        // Once streaming starts, errors are not retried (partial output would be confusing).
        trace.mark("已发送请求")
        val response = retryWithBackoff(maxAttempts = 3, keyRotator = keyRotator) {
            val activeKey = keyRotator.currentKey
            val effectiveBaseUrl = resolveOpenAiCompatibleBaseUrl(provider.baseUrl, activeKey)
            val chatUrl = resolveEndpointUrl(effectiveBaseUrl, provider.chatPath, "/chat/completions", activeKey)
            request.httpClient().newCallResponse {
                url(chatUrl)
                postJson(GSON.toJson(body))
                addHeaders(
                    provider.aiRequestHeaders(
                        sessionId = request.sessionId,
                        protocolHeaders = mapOf(
                            "Authorization" to "Bearer $activeKey",
                            "Content-Type" to "application/json"
                        )
                    )
                )
            }.also {
                if (!it.isSuccessful) {
                    val errorBody = runCatching { it.body.string() }.getOrNull()
                    it.close()
                    throw AiHttpException(it.code, it.message, errorBody)
                }
            }
        }
        trace.mark("已建立连接")
        var firstContent = true
        try {
            response.readSseData { data ->
                val root = data.toJsonObject()
                root?.extractApiErrorMessage()?.let { throw Exception(it) }
                runCatching {
                    val chunk = GSON.fromJson(data, OpenAiChatStreamChunk::class.java)
                    val delta = chunk?.choices?.firstOrNull()?.delta
                    val reasoning = delta?.reasoning_content ?: delta?.reasoning
                    if (!reasoning.isNullOrEmpty()) {
                        emitEvent(AiStreamEvent.Reasoning(reasoning))
                    }
                    val content = delta?.content
                    if (!content.isNullOrEmpty()) {
                        if (firstContent) {
                            firstContent = false
                            trace.markFirstToken()
                        }
                        emitEvent(AiStreamEvent.Content(content))
                    }
                    delta?.tool_calls?.forEach { toolCall ->
                        emitEvent(
                            AiStreamEvent.ToolCallDelta(
                                id = toolCall.id,
                                index = toolCall.index,
                                name = toolCall.function?.name,
                                argumentsDelta = toolCall.function?.arguments,
                                rawType = toolCall.type ?: "tool_call"
                            )
                        )
                    }
                }.getOrElse {
                    throw Exception("Invalid OpenAI chat stream chunk", it)
                }
            }
        } finally {
            response.close()
        }
    }

    private suspend fun fetchModelsInternal(
        provider: AiProviderConfig,
        trace: AiCallTrace
    ): List<AiAvailableModel> {
        require(provider.baseUrl.isNotBlank() && provider.apiKey.isNotBlank()) {
            "AI provider configuration incomplete: baseUrl and apiKey are required"
        }
        val keyRotator = KeyRotator(provider.apiKey)
        return retryWithBackoff(maxAttempts = 2, keyRotator = keyRotator) {
            val activeKey = keyRotator.currentKey
            val effectiveBaseUrl = resolveOpenAiCompatibleBaseUrl(provider.baseUrl, activeKey)
            val modelsUrl = provider.modelsPath?.let {
                resolveEndpointUrl(effectiveBaseUrl, it, "/models", activeKey)
            } ?: provider.modelsUrl?.let { resolveOpenAiCompatibleModelsUrl(it, activeKey) }
                ?: (effectiveBaseUrl + "/models")
            val response = okHttpClient.newCallStrResponse {
                url(modelsUrl)
                addHeaders(
                    provider.aiRequestHeaders(
                        sessionId = null,
                        protocolHeaders = mapOf(
                            "Authorization" to "Bearer $activeKey",
                            "Content-Type" to "application/json"
                        )
                    )
                )
            }
            if (!response.isSuccessful()) {
                throw AiHttpException(response.code(), response.httpErrorMessage())
            }
            parseModelsResponse(response.body)
        }
    }
}

/** 思考吃光输出预算后重试用的下限，太小的话关了思考照样被截断 */
private const val REASONING_FALLBACK_MAX_TOKENS = 8_192

/**
 * 「关闭思考」在 OpenAI 兼容协议里没有统一字段，[AiReasoningLevel.OFF] 之前实际发不出去：
 * `reasoningLevel.effortFor()` 只认 LOW..MAX，OFF 一律返回 null，于是思考保持服务端默认(开)。
 * 结果是思考型模型把 max_tokens 花在推理上、`content` 为空，调用方只能报
 * 「AI response contains only reasoning content」。
 *
 * 这里补上大多数网关认的 `enable_thinking`（通义/百炼、硅基流动、vLLM、ollama 等）。
 * OpenAI 与 DeepSeek 官方不认这个字段、且其推理模型本就不能关思考，所以不下发，免得 400。
 * GLM 走 [applyZhipuThinking] 的 `thinking.type`。
 */
internal fun MutableMap<String, Any?>.applyThinkingSwitch(
    provider: AiProviderConfig,
    reasoningLevel: AiReasoningLevel
) {
    if (reasoningLevel != AiReasoningLevel.OFF) return
    val identity = "${provider.id} ${provider.name} ${provider.baseUrl}".lowercase()
    val rejectsUnknownFields = "api.openai.com" in identity || "api.deepseek.com" in identity
    if (!rejectsUnknownFields) {
        this["enable_thinking"] = false
    }
}

internal fun normalizeEndpointPath(path: String, fallback: String): String {
    val trimmed = path.trim()
    if (trimmed.isEmpty()) return fallback
    if (trimmed.startsWith("http://", ignoreCase = true) ||
        trimmed.startsWith("https://", ignoreCase = true)
    ) {
        return trimmed
    }
    return if (trimmed.startsWith("/")) trimmed else "/$trimmed"
}

/**
 * Joins [baseUrl] and [endpointPath], passing through absolute `http://`/`https://` endpoint URLs
 * without mangling them into `/https://...` and preserving query parameters across MiMo rewrites.
 */
internal fun resolveEndpointUrl(
    baseUrl: String,
    endpointPath: String,
    fallbackPath: String,
    apiKey: String,
): String {
    val normalized = normalizeEndpointPath(endpointPath, fallbackPath)
    if (normalized.startsWith("http://", ignoreCase = true) ||
        normalized.startsWith("https://", ignoreCase = true)
    ) {
        val cleaned = if ('?' in normalized) normalized else normalized.trimEnd('/')
        return MimoEndpoints.rewriteOfficialUrlIfMismatched(cleaned, apiKey)
    }
    return baseUrl + normalized
}

/**
 * Normalizes trailing slashes / accidental `/chat/completions` suffix and automatically routes
 * official MiMo endpoints by key prefix (`tp-`/`ttp-` -> Token Plan, `sk-` -> pay-as-you-go).
 */
internal fun resolveOpenAiCompatibleBaseUrl(baseUrl: String, apiKey: String): String {
    val normalized = MimoEndpoints.normalizeBaseUrl(baseUrl, "/chat/completions")
    return MimoEndpoints.rewriteOfficialUrlIfMismatched(
        url = normalized,
        apiKey = apiKey,
        defaultPathIfMissing = "/v1",
    )
}

internal fun resolveOpenAiCompatibleModelsUrl(modelsUrl: String, apiKey: String): String {
    val trimmed = modelsUrl.trim()
    val normalized = if ('?' in trimmed) trimmed else trimmed.trimEnd('/')
    return MimoEndpoints.rewriteOfficialUrlIfMismatched(
        url = normalized,
        apiKey = apiKey,
        defaultPathIfMissing = "/v1/models",
    )
}

/**
 * GLM models on Zhipu's Chat Completions API enable thinking by default.
 * Send the documented object form even when the model was added manually and
 * therefore has no reasoning capability metadata.
 */
internal fun MutableMap<String, Any?>.applyZhipuThinking(
    provider: AiProviderConfig,
    modelId: String,
    reasoningLevel: AiReasoningLevel
) {
    val identity = "${provider.id} ${provider.name} ${provider.baseUrl}".lowercase()
    val isZhipuProvider = "zhipu" in identity || "bigmodel" in identity
    val isGlmModel = modelId.lowercase().startsWith("glm-")
    if (!isZhipuProvider && !isGlmModel) return
    // GLM-5.3 系列官方标注为强制思考，thinking.type=disabled 会被拒绝；想关只能不发这个参数。
    if (reasoningLevel == AiReasoningLevel.OFF && isAlwaysThinkingGlm(modelId)) return
    this["thinking"] = mapOf(
        "type" to if (reasoningLevel == AiReasoningLevel.OFF) "disabled" else "enabled"
    )
}

/**
 * SenseNova（商汤日日新，OpenAI 兼容网关 token.sensenova.cn）。平台全部模型共用一套
 * 思考参数（官方文档「思考模式」）：`reasoning_effort` 取 low/medium/high/max（默认
 * high），设 "none" 直接关闭思考。`thinking` 字符串开关与它二选一使用——实测把
 * thinking、reasoning_effort、enable_thinking 三种关思考写法一起下发会触发网关
 * 400 invalid arguments。因此这里只发 reasoning_effort 一个字段（开思考靠字段缺省
 * 即 enabled），并撤掉 applyThinkingSwitch 留下的 enable_thinking，思考控制完全
 * 交给它。思考内容经 reasoning_content / reasoning 字段返回，调用方已兼容。
 * 供应商身份命中后对该供应商的全部模型生效；模型名匹配仅兜底名称未写明的场景。
 * 不含 xhigh 档，XHIGH 收敛为 high。
 */
internal fun MutableMap<String, Any?>.applySenseNovaThinking(
    provider: AiProviderConfig,
    modelId: String,
    reasoningLevel: AiReasoningLevel
) {
    if (reasoningLevel == AiReasoningLevel.AUTO) return
    val identity = "${provider.id} ${provider.name} ${provider.baseUrl}".lowercase()
    val isSenseNovaProvider = "sensenova" in identity || "sensecore" in identity
    val normalizedModelId = modelId.lowercase()
    val isSenseNovaModel = "sensechat" in normalizedModelId || "sensenova" in normalizedModelId
    if (!isSenseNovaProvider && !isSenseNovaModel) return
    this.remove("enable_thinking")
    this["reasoning_effort"] = when (reasoningLevel) {
        AiReasoningLevel.OFF -> "none"
        AiReasoningLevel.XHIGH -> "high"
        else -> reasoningLevel.effort
    }
}

/**
 * 未识别网关的通用关思考路径：`reasoning_effort` 是 OpenAI 标准参数名，兼容生态
 * 覆盖面最广（vLLM、SiliconFlow 及多数中转认 "none"），与 [applyThinkingSwitch] 的
 * `enable_thinking=false` 互补——认哪个都关得掉。
 * 排除两类：OpenAI/DeepSeek 官方（不支持关思考，未知取值直接 400）与强制思考的
 * GLM-5.3（发了也没用）；智谱/商汤等已按家适配的供应商不重复发，避免同字段两种
 * 写法打架。强度档位不在这里下发，仍走能力标记 + effortFor 白名单。
 */
internal fun MutableMap<String, Any?>.applyGenericReasoningOff(
    provider: AiProviderConfig,
    modelId: String,
    reasoningLevel: AiReasoningLevel
) {
    if (reasoningLevel != AiReasoningLevel.OFF) return
    val identity = "${provider.id} ${provider.name} ${provider.baseUrl}".lowercase()
    if ("api.openai.com" in identity || "api.deepseek.com" in identity) return
    if (isAlwaysThinkingGlm(modelId)) return
    val normalizedModelId = modelId.lowercase()
    val hasDedicatedBranch = "zhipu" in identity || "bigmodel" in identity ||
        "sensenova" in identity || "sensecore" in identity ||
        "glm-" in normalizedModelId || normalizedModelId.startsWith("glm") ||
        "sensechat" in normalizedModelId || "sensenova" in normalizedModelId
    if (hasDedicatedBranch) return
    this["reasoning_effort"] = "none"
}

/**
 * Chat Completions 协议下的供应商自带联网搜索。字段都不是 OpenAI 标准，只在识别出对应供应商
 * 且调用方显式请求联网时下发，其余供应商保持原样（乱发未知字段会被 400）。
 *
 * - 通义千问 / 阿里百炼：顶层 `enable_search`
 * - 智谱 GLM：追加 `web_search` 内置工具（与业务 function tools 共存）
 *
 * 供应商识别统一走 [nativeWebSearchSupport]，这里只负责按结果下发对应字段。
 *
 * 注意：开启后书名、作者名等提示词内容会被送去做网络检索。
 */
internal fun MutableMap<String, Any?>.applyProviderWebSearch(
    provider: AiProviderConfig,
    params: AiGenerationParams
) {
    if (!params.webSearch) return
    when (provider.nativeWebSearchSupport()) {
        AiNativeWebSearchSupport.QWEN_ENABLE_SEARCH -> {
            this["enable_search"] = true
        }

        AiNativeWebSearchSupport.ZHIPU_WEB_SEARCH_TOOL -> {
            // 对话补全 API 参考的 WebSearchObject schema 定义 enable/search_result 为 boolean；
            // 联网搜索指南 Python 示例里的字符串 "True" 是文档笔误（Java SDK 同节用的是布尔），
            // 按字符串发送时网关会丢弃该内置工具，模型侧表现为没有联网能力
            appendServerTool(
                mapOf(
                    "type" to "web_search",
                    "web_search" to mapOf(
                        "enable" to true,
                        "search_engine" to "search_std",
                        "search_result" to true
                    )
                )
            )
        }

        else -> Unit
    }
}

/** 把供应商内置工具追加到已有 `tools` 后面，不覆盖业务 function tools。 */
internal fun MutableMap<String, Any?>.appendServerTool(tool: Map<String, Any?>) {
    @Suppress("UNCHECKED_CAST")
    val existing = this["tools"] as? List<Map<String, Any?>> ?: emptyList()
    this["tools"] = existing + tool
}

/**
 * GLM-5.3 / GLM-5.3-Flash 强制思考，无法通过 thinking.type 关闭（z.ai 文档），
 * 对这些模型发 disabled 只会换回一个错误响应。
 */
internal fun isAlwaysThinkingGlm(modelId: String): Boolean =
    modelId.lowercase().startsWith("glm-5.3")

// ---- Message & tool format converters ----

internal fun List<AiMessage>.toOpenAiChatMessages(): List<Map<String, Any?>> {
    return mapNotNull { message ->
        when {
            message.role == AiMessageRole.TOOL -> mapOf(
                "role" to "tool",
                "tool_call_id" to message.toolCallId,
                "content" to message.content
            )
            message.toolCalls.isNotEmpty() -> {
                buildMap {
                    put("role", "assistant")
                    put("content", message.content.takeIf { it.isNotBlank() })
                    put(
                        "tool_calls",
                        message.toolCalls.map {
                            mapOf(
                                "id" to it.id,
                                "type" to "function",
                                "function" to mapOf(
                                    "name" to it.name,
                                    "arguments" to it.arguments
                                )
                            )
                        }
                    )
                }
            }
            else -> mapOf("role" to message.role, "content" to message.content)
        }
    }
}

internal fun List<AiToolDefinition>.toOpenAiChatTools(): List<Map<String, Any?>> {
    return map {
        mapOf(
            "type" to "function",
            "function" to mapOf(
                "name" to it.name,
                "description" to it.description,
                "parameters" to it.inputSchema
            )
        )
    }
}

// ---- Data classes ----

@Keep
internal data class OpenAiChatResponse(
    val choices: List<OpenAiChatChoice>?
)

@Keep
internal data class OpenAiChatChoice(
    val message: OpenAiChatMessage?,
    /** "stop"=正常结束；"length"=输出因 max_tokens 耗尽被硬截断，调用方必须按截断处理 */
    val finish_reason: String?
)

@Keep
internal data class OpenAiChatMessage(
    val content: String?,
    val reasoning_content: String?,
    val reasoning: String?
) {
    val reasoningContent: String?
        get() = reasoning_content ?: reasoning
}

@Keep
internal data class OpenAiChatStreamChunk(
    val choices: List<OpenAiChatStreamChoice>?
)

@Keep
internal data class OpenAiChatStreamChoice(
    val delta: OpenAiChatStreamDelta?
)

@Keep
internal data class OpenAiChatStreamDelta(
    val content: String?,
    val reasoning_content: String?,
    val reasoning: String?,
    val tool_calls: List<OpenAiChatToolCall>?
)

@Keep
internal data class OpenAiChatToolCall(
    val index: Int?,
    val id: String?,
    val type: String?,
    val function: OpenAiChatToolCallFunction?
)

@Keep
internal data class OpenAiChatToolCallFunction(
    val name: String?,
    val arguments: String?
)
