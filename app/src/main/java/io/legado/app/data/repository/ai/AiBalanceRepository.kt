package io.legado.app.data.repository.ai

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import io.legado.app.domain.gateway.AiBalanceGateway
import io.legado.app.domain.model.AiBalanceInfo
import io.legado.app.domain.model.AiBalanceResult
import io.legado.app.help.http.await
import io.legado.app.help.http.hasUserInfo
import io.legado.app.help.http.okHttpClient
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request

/** 服务商余额查询：官方端点自动识别 + 自定义 JSONPath（支持减法表达式）。 */
class AiBalanceRepository : AiBalanceGateway {

    override suspend fun query(
        providerName: String,
        baseUrl: String,
        apiKey: String,
        customBalanceUrl: String?,
        customBalanceJsonPath: String?,
    ): AiBalanceResult {
        require(apiKey.isNotBlank()) { "API key 为空" }
        if (!customBalanceUrl.isNullOrBlank()) {
            val target = buildEndpoint(baseUrl, customBalanceUrl)
            val json = fetch(target, apiKey)
            val amount = json.balanceAmountByPath(customBalanceJsonPath.orEmpty())
                ?: error("自定义余额 JSONPath 未找到数值")
            return AiBalanceResult(
                providerName = "Custom",
                items = listOf(AiBalanceInfo(name = providerName, remaining = amount, isValid = amount > 0.0)),
            )
        }
        val detected = BalanceProvider.detect(baseUrl)
            ?: error("当前服务商暂不支持自动余额查询，可设置自定义余额地址与 JSONPath")
        val json = fetch(detected.endpoint, apiKey).asJsonObject
        val items = detected.parse(json)
        require(items.isNotEmpty()) { "余额响应为空" }
        return AiBalanceResult(detected.displayName, items)
    }

    private suspend fun fetch(url: String, apiKey: String): JsonElement {
        val request = Request.Builder().url(url)
            .header("Authorization", "Bearer $apiKey")
            .header("Accept", "application/json")
            .get().build()
        val response = okHttpClient.newCall(request).await()
        return response.use {
            val body = runCatching { it.body.string() }.getOrNull().orEmpty()
            if (it.code == 401 || it.code == 403) error("鉴权失败 (HTTP ${it.code})")
            if (!it.isSuccessful) error("HTTP ${it.code}: ${body.take(500)}")
            runCatching { JsonParser.parseString(body) }.getOrNull()
                ?: error("余额响应不是合法 JSON")
        }
    }

    private fun buildEndpoint(baseUrl: String, path: String): String {
        if (path.startsWith("http://", ignoreCase = true) || path.startsWith("https://", ignoreCase = true)) {
            return path
        }
        val base = baseUrl.trim().toHttpUrlOrNull() ?: error("无效的 Base URL")
        val target = (base.toString().trimEnd('/') + "/" + path.trimStart('/')).toHttpUrlOrNull()
            ?: error("无效的余额地址")
        require(base.sameOriginAs(target)) { "自定义余额地址必须与 Base URL 同源" }
        return target.toString()
    }

    private enum class BalanceProvider(val displayName: String, val endpoint: String) {
        DEEPSEEK("DeepSeek", "https://api.deepseek.com/user/balance") {
            override fun parse(json: JsonObject): List<AiBalanceInfo> {
                val available = json.boolOrNull("is_available") ?: true
                return json.arrayOrNull("balance_infos")?.mapNotNull { item ->
                    val obj = item.asObjectOrNull() ?: return@mapNotNull null
                    val currency = obj.stringOrNull("currency") ?: "CNY"
                    AiBalanceInfo(
                        name = currency,
                        remaining = obj.doubleOrNull("total_balance"),
                        unit = currency,
                        isValid = available,
                        invalidMessage = if (available) null else "余额不足",
                    )
                }.orEmpty()
            }
        },
        STEPFUN("StepFun", "https://api.stepfun.com/v1/accounts") {
            override fun parse(json: JsonObject) = listOf(
                AiBalanceInfo("StepFun", remaining = json.doubleOrNull("balance"), unit = "CNY", isValid = true),
            )
        },
        SILICON_FLOW_CN("SiliconFlow", "https://api.siliconflow.cn/v1/user/info") {
            override fun parse(json: JsonObject) = parseSiliconFlow(json, "SiliconFlow", "CNY")
        },
        SILICON_FLOW_EN("SiliconFlow (EN)", "https://api.siliconflow.com/v1/user/info") {
            override fun parse(json: JsonObject) = parseSiliconFlow(json, "SiliconFlow (EN)", "USD")
        },
        OPEN_ROUTER("OpenRouter", "https://openrouter.ai/api/v1/credits") {
            override fun parse(json: JsonObject): List<AiBalanceInfo> {
                val data = json.objectOrNull("data") ?: json
                val total = data.doubleOrNull("total_credits") ?: 0.0
                val used = data.doubleOrNull("total_usage") ?: 0.0
                val remaining = total - used
                return listOf(
                    AiBalanceInfo(
                        name = "OpenRouter",
                        remaining = remaining,
                        total = total,
                        used = used,
                        unit = "USD",
                        isValid = remaining > 0.0,
                        invalidMessage = if (remaining > 0.0) null else "额度已耗尽",
                    ),
                )
            }
        },
        MOONSHOT("Moonshot", "https://api.moonshot.cn/v1/users/me/balance") {
            override fun parse(json: JsonObject): List<AiBalanceInfo> {
                val available = (json.objectOrNull("data") ?: json).doubleOrNull("available_balance")
                return listOf(AiBalanceInfo("Moonshot", remaining = available, unit = "CNY", isValid = available?.let { it > 0.0 }))
            }
        },
        NOVITA("Novita AI", "https://api.novita.ai/v3/user/balance") {
            override fun parse(json: JsonObject): List<AiBalanceInfo> {
                val available = (json.doubleOrNull("availableBalance") ?: 0.0) / 10000.0
                return listOf(
                    AiBalanceInfo(
                        name = "Novita AI",
                        remaining = available,
                        unit = "USD",
                        isValid = available > 0.0,
                        invalidMessage = if (available > 0.0) null else "余额不足",
                    ),
                )
            }
        };

        abstract fun parse(json: JsonObject): List<AiBalanceInfo>

        companion object {
            fun detect(baseUrl: String): BalanceProvider? {
                val url = baseUrl.trim().toHttpUrlOrNull()?.takeUnless { it.hasUserInfo() } ?: return null
                return entries.firstOrNull { url.sameOriginAs(it.endpoint.toHttpUrl()) }
            }

            fun parseSiliconFlow(json: JsonObject, name: String, unit: String): List<AiBalanceInfo> {
                val data = json.objectOrNull("data") ?: return emptyList()
                return listOf(AiBalanceInfo(name, remaining = data.doubleOrNull("totalBalance"), unit = unit, isValid = true))
            }
        }
    }
}

private fun HttpUrl.sameOriginAs(other: HttpUrl): Boolean =
    scheme == other.scheme && host == other.host && port == other.port

private fun JsonObject.arrayOrNull(key: String): com.google.gson.JsonArray? =
    get(key)?.takeIf { it.isJsonArray }?.asJsonArray

private fun JsonObject.objectOrNull(key: String): JsonObject? =
    get(key)?.takeIf { it.isJsonObject }?.asJsonObject

private fun JsonObject.boolOrNull(key: String): Boolean? =
    get(key)?.takeIf { !it.isJsonNull && it.isJsonPrimitive }?.asBoolean

private fun JsonObject.stringOrNull(key: String): String? =
    get(key)?.takeIf { it.isJsonPrimitive }?.asString

private fun JsonObject.doubleOrNull(key: String): Double? = get(key)?.doubleOrNull()

private fun JsonElement.doubleOrNull(): Double? = runCatching {
    when {
        isJsonNull -> null
        isJsonPrimitive && asJsonPrimitive.isNumber -> asDouble
        isJsonPrimitive -> asString.toDoubleOrNull()
        else -> null
    }
}.getOrNull()

private fun JsonElement.asObjectOrNull(): JsonObject? =
    takeIf { it.isJsonObject }?.asJsonObject

private fun JsonElement.valueByPath(path: String): JsonElement? {
    if (path.isBlank()) return this
    return path.split('.').filter(String::isNotBlank)
        .fold(this as JsonElement?) { current, part -> current?.childByPathPart(part) }
}

private fun JsonElement.childByPathPart(part: String): JsonElement? {
    val name = part.substringBefore('[')
    var current = if (name.isBlank()) this else takeIf { it.isJsonObject }?.asJsonObject?.get(name)
    Regex("""\[(\d+)]""").findAll(part).forEach { match ->
        val index = match.groupValues[1].toIntOrNull() ?: return null
        val array = current?.takeIf { it.isJsonArray }?.asJsonArray ?: return null
        current = if (index in 0 until array.size()) array[index] else return null
    }
    return current
}

internal fun JsonElement.balanceAmountByPath(path: String): Double? {
    val parts = path.split(Regex("""\s+-\s+""")).map(String::trim).filter(String::isNotBlank)
    if (parts.size > 1) {
        val first = valueByPath(parts.first())?.doubleOrNull() ?: return null
        return parts.drop(1).fold(first) { acc, part ->
            acc - (valueByPath(part)?.doubleOrNull() ?: return null)
        }
    }
    return valueByPath(path)?.doubleOrNull()
}
