package io.legado.app.data.repository.ai

import com.google.gson.JsonObject
import io.legado.app.domain.gateway.AiStreamEvent
import io.legado.app.domain.model.AiAvailableModel
import io.legado.app.domain.model.AiCallTrace
import io.legado.app.domain.model.AiGenerateRequest
import io.legado.app.domain.model.AiGenerateResponse
import io.legado.app.domain.model.AiHttpException
import io.legado.app.domain.model.AiMessage
import io.legado.app.domain.model.AiMessageRole
import io.legado.app.domain.model.AiProtocol
import io.legado.app.domain.model.AiProviderConfig
import io.legado.app.help.http.addHeaders
import io.legado.app.help.http.newCallResponse
import io.legado.app.help.http.newCallStrResponse
import io.legado.app.help.http.okHttpClient
import io.legado.app.help.http.postJson
import io.legado.app.utils.GSON
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Google Gemini 原生 generateContent / streamGenerateContent 文本协议。 */
class GeminiChatHandler : AiProtocolHandler {

    override val protocols = setOf(AiProtocol.GEMINI_CHAT)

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
        runCatching { fetchModelsInternal(provider) }
    }

    private suspend fun generateInternal(
        request: AiGenerateRequest,
        trace: AiCallTrace,
    ): AiGenerateResponse {
        val provider = request.model.provider
        require(provider.apiKey.isNotBlank() && request.model.modelId.isNotBlank()) {
            "Gemini 配置不完整：apiKey 与 model 必填"
        }
        val body = geminiBody(request, stream = false)
        trace.mark("已发送请求")
        val response = request.httpClient().newCallStrResponse {
            url(endpoint(provider, request.model.modelId, stream = false))
            postJson(GSON.toJson(body))
            addHeaders(geminiHeaders(provider))
        }
        if (!response.isSuccessful()) {
            val errorBody = response.body
            response.raw.close()
            throw AiHttpException(response.code(), response.message(), errorBody)
        }
        val raw = response.body.orEmpty()
        response.raw.close()
        val root = runCatching { GSON.fromJson(raw, JsonObject::class.java) }.getOrNull()
            ?: throw Exception("Gemini 响应格式异常")
        val candidate = root.arrayOrNull("candidates")?.firstOrNull { it.isJsonObject }?.asJsonObject
        val parts = candidate?.objectOrNull("content")?.arrayOrNull("parts")?.toList().orEmpty()
        val text = parts.mapNotNull { it.asObjectOrNull()?.field("text")?.asString }
            .filter { !it.isBlank() }
            .joinToString("")
        val reasoning = parts.mapNotNull { it.asObjectOrNull()?.field("thought")?.asBoolean?.takeIf { b -> b } }
            .let { thoughtFlags ->
                parts.filterIndexed { index, _ -> thoughtFlags.getOrNull(index) == true }
                    .mapNotNull { it.asObjectOrNull()?.field("text")?.asString }
                    .joinToString("").takeIf { it.isNotBlank() }
            }
        if (text.isBlank()) {
            val promptFeedback = root.objectOrNull("promptFeedback")?.field("blockReason")?.asString
            throw Exception("Gemini 返回空内容${promptFeedback?.let { "（$it）" }.orEmpty()}：${raw.take(300)}")
        }
        return AiGenerateResponse(text = text, reasoning = reasoning, rawBody = raw)
    }

    private suspend fun streamInternal(
        request: AiGenerateRequest,
        emitEvent: suspend (AiStreamEvent) -> Unit,
        trace: AiCallTrace,
    ) {
        val provider = request.model.provider
        require(provider.apiKey.isNotBlank() && request.model.modelId.isNotBlank()) {
            "Gemini 配置不完整：apiKey 与 model 必填"
        }
        val body = geminiBody(request, stream = true)
        trace.mark("已发送请求")
        val response = request.httpClient().newCallResponse {
            url(endpoint(provider, request.model.modelId, stream = true))
            postJson(GSON.toJson(body))
            addHeaders(geminiHeaders(provider) + ("Accept" to "text/event-stream"))
        }
        if (!response.isSuccessful) {
            val errorBody = runCatching { response.body.string() }.getOrNull()
            val code = response.code
            response.close()
            throw AiHttpException(code, "Gemini 流式请求失败", errorBody)
        }
        trace.mark("已建立连接")
        var firstContent = true
        try {
            response.readSseData { data ->
                val root = runCatching { GSON.fromJson(data, JsonObject::class.java) }.getOrNull()
                    ?: throw Exception("Invalid Gemini stream chunk")
                root.objectOrNull("error")?.let { error ->
                    throw Exception(error.field("message")?.asString ?: "Gemini 流式错误")
                }
                val candidate = root.arrayOrNull("candidates")?.firstOrNull { it.isJsonObject }?.asJsonObject
                val parts = candidate?.objectOrNull("content")?.arrayOrNull("parts")?.toList().orEmpty()
                parts.forEach { part ->
                    val obj = part.asObjectOrNull() ?: return@forEach
                    val text = obj.field("text")?.asString ?: return@forEach
                    if (obj.field("thought")?.asBoolean == true) {
                        emitEvent(AiStreamEvent.Reasoning(text))
                    } else {
                        if (firstContent) {
                            firstContent = false
                            trace.markFirstToken()
                        }
                        emitEvent(AiStreamEvent.Content(text))
                    }
                    obj.objectOrNull("functionCall")?.let { call ->
                        emitEvent(
                            AiStreamEvent.ToolCallDelta(
                                id = call.field("name")?.asString,
                                index = 0,
                                name = call.field("name")?.asString,
                                argumentsDelta = GSON.toJson(call),
                                rawType = "function_call",
                            )
                        )
                    }
                }
            }
        } finally {
            response.close()
        }
    }

    private suspend fun fetchModelsInternal(provider: AiProviderConfig): List<AiAvailableModel> {
        require(provider.apiKey.isNotBlank()) { "Gemini apiKey 未配置" }
        val base = provider.baseUrl.trimEnd('/')
        val url = provider.modelsUrl?.takeIf { it.isNotBlank() }?.let {
            if (it.startsWith("http", ignoreCase = true)) it else base + normalizeEndpointPath(it, "/models")
        } ?: "$base/models?pageSize=100"
        val response = okHttpClient.newCallStrResponse {
            url(url)
            addHeaders(geminiHeaders(provider))
        }
        if (!response.isSuccessful()) {
            val body = response.body
            response.raw.close()
            throw AiHttpException(response.code(), response.message(), body)
        }
        val raw = response.body.orEmpty()
        response.raw.close()
        val root = runCatching { GSON.fromJson(raw, JsonObject::class.java) }.getOrNull()
            ?: throw Exception("Gemini 模型目录格式异常")
        return root.arrayOrNull("models")?.filterIsInstance<JsonObject>()?.mapNotNull { model ->
            val name = model.field("name")?.asString?.removePrefix("models/") ?: return@mapNotNull null
            val methods = model.arrayOrNull("supportedGenerationMethods")?.mapNotNull {
                it.takeIf { e -> e.isJsonPrimitive }?.asString
            }.orEmpty()
            if ("generateContent" !in methods) return@mapNotNull null
            AiAvailableModel(
                id = name,
                name = model.field("displayName")?.asString ?: name,
                contextWindow = model.field("inputTokenLimit")?.asInt ?: 0,
                maxOutputTokens = model.field("outputTokenLimit")?.asInt ?: 0,
            )
        }.orEmpty().also { require(it.isNotEmpty()) { "Gemini 无可用对话模型" } }
    }

    private fun geminiHeaders(provider: AiProviderConfig): Map<String, String> = mapOf(
        "x-goog-api-key" to provider.apiKey,
        "Content-Type" to "application/json",
    )

    private fun endpoint(provider: AiProviderConfig, modelId: String, stream: Boolean): String {
        val base = provider.baseUrl.trimEnd('/')
        val action = if (stream) ":streamGenerateContent?alt=sse" else ":generateContent"
        return "$base/models/${modelId.removePrefix("models/")}$action"
    }

    private fun geminiBody(request: AiGenerateRequest, stream: Boolean): Map<String, Any?> {
        val systemParts = request.messages.filter { it.role == AiMessageRole.SYSTEM }
            .mapNotNull { it.content.takeIf(String::isNotBlank)?.let { mapOf("text" to it) } }
        val contents = request.messages.filter { it.role != AiMessageRole.SYSTEM }
            .map { message -> mapOf("role" to geminiRole(message.role), "parts" to listOf(mapOf("text" to message.content))) }
        val params = request.params
        val config = mutableMapOf<String, Any?>(
            "temperature" to params.temperature,
            "maxOutputTokens" to params.maxOutputTokens,
            "topP" to params.topP,
        ).apply {
            if (params.reasoningLevel == io.legado.app.domain.model.AiReasoningLevel.OFF) {
                this["thinkingConfig"] = mapOf("thinkingBudget" to 0)
            }
        }.filterValues { it != null }
        return buildMap {
            if (systemParts.isNotEmpty()) put("systemInstruction", mapOf("parts" to systemParts))
            put("contents", contents)
            if (config.isNotEmpty()) put("generationConfig", config)
            request.tools.takeIf { it.isNotEmpty() }?.let { tools ->
                put("tools", listOf(mapOf("functionDeclarations" to tools.map {
                    mapOf("name" to it.name, "description" to it.description, "parameters" to it.inputSchema)
                })))
            }
        }
    }

    private fun geminiRole(role: String): String =
        if (role == AiMessageRole.ASSISTANT) "model" else "user"
}

private fun JsonObject.field(key: String) = get(key)

private fun JsonObject.arrayOrNull(key: String) =
    get(key)?.takeIf { it.isJsonArray }?.asJsonArray

private fun JsonObject.objectOrNull(key: String): JsonObject? =
    get(key)?.takeIf { it.isJsonObject }?.asJsonObject

private fun com.google.gson.JsonElement.asObjectOrNull(): JsonObject? =
    takeIf { it.isJsonObject }?.asJsonObject
