package io.legado.app.data.repository.workbuddy

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import io.legado.app.domain.model.WorkBuddyCheckIn
import io.legado.app.domain.model.WorkBuddyCheckInStatus
import io.legado.app.domain.model.WorkBuddyCredentials
import io.legado.app.domain.model.WorkBuddyCredits
import io.legado.app.domain.model.WorkBuddyException
import io.legado.app.domain.model.WorkBuddyFailureKind
import io.legado.app.domain.model.WorkBuddyModel
import io.legado.app.domain.model.WorkBuddyWebSearchHit
import io.legado.app.help.http.hasUserInfo
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val nonChatTags = setOf("text-to-image", "image-to-image", "text-to-video", "image-to-video")
private val nonChatPrefixes = listOf("nes-", "completion-", "codewise-")
private val creditMultiplierPattern = Regex("""x([0-9]+(?:\.[0-9]+)?)(?:\s+credits)?""")
private val creditsZone = ZoneId.of("Asia/Shanghai")
private val creditDateFormat = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss", Locale.ROOT)

fun workBuddyJsonCode(root: JsonObject): Int? =
    root.longOrNull("code")?.takeIf { it in Int.MIN_VALUE.toLong()..Int.MAX_VALUE.toLong() }?.toInt()

fun JsonObject.workBuddyData(): JsonObject {
    val code = workBuddyJsonCode(this) ?: throw invalidResponse()
    if (code != 0) {
        throw WorkBuddyException(
            "WorkBuddy 请求被拒绝 (#$code)",
            kind = WorkBuddyFailureKind.PERMANENT,
            providerCode = code,
        )
    }
    return objectOrNull("data") ?: throw invalidResponse()
}

private fun invalidResponse(message: String = "WorkBuddy 响应格式异常") =
    WorkBuddyException(message, WorkBuddyFailureKind.RETRYABLE)

internal fun JsonObject.objectOrNull(key: String): JsonObject? =
    get(key)?.takeIf { it.isJsonObject }?.asJsonObject

internal fun JsonObject.arrayOrNull(key: String): JsonArray? =
    get(key)?.takeIf { it.isJsonArray }?.asJsonArray

internal fun JsonObject.stringOrNull(key: String): String? =
    get(key)?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }
        ?.asString?.trim()?.takeIf { it.isNotEmpty() }

internal fun JsonObject.longOrNull(key: String): Long? =
    get(key)?.takeIf { it.isJsonPrimitive }?.asString?.toLongOrNull()

internal fun JsonObject.headerValue(key: String): String? =
    stringOrNull(key)?.takeIf { value -> value.all { it in '!'..'~' } }

internal fun JsonObject.expiration(nowSeconds: Long): Long? =
    longOrNull("expiresIn")?.takeIf { it in 1..315_360_000 }?.let { nowSeconds + it }

internal fun JsonObject.workBuddyDomain(): String? = headerValue("domain")?.let { value ->
    val url = runCatching {
        (if ("://" in value) value else "https://$value").toHttpUrlOrNull()
    }.getOrNull()
    url?.host?.takeIf { url.isHttps && url.port == 443 && !url.hasUserInfo() && isWorkBuddyHost(it) }
}

internal fun isWorkBuddyHost(host: String) =
    host == "copilot.tencent.com" || host == "codebuddy.cn" || host.endsWith(".codebuddy.cn") ||
        host == "workbuddy.cn" || host.endsWith(".workbuddy.cn") ||
        host == "workbuddy.ai" || host.endsWith(".workbuddy.ai")

/** WorkBuddy 搜索配额耗尽（日配额，账号级）业务码。 */
internal const val WORK_BUDDY_SEARCH_QUOTA_CODE = 15001

/** agenttool 搜索按账号所在域分流；缺省走 CN。 */
internal fun WorkBuddyCredentials.webSearchBaseUrl(): String =
    if (domain?.lowercase()?.let { it == "workbuddy.ai" || it.endsWith(".workbuddy.ai") } == true) {
        "https://www.workbuddy.ai"
    } else {
        "https://www.workbuddy.cn"
    }

/**
 * 解析 agenttool 搜索信封：成功时顶层 `results`，失败时 `code != 0`。
 * 15001 是账号级日配额耗尽，按永久失败上抛并带上业务码，方便调用方提示换天或换服务。
 */
internal fun parseWorkBuddyWebSearch(root: JsonObject): List<WorkBuddyWebSearchHit> {
    val code = workBuddyJsonCode(root)
    if (code != null && code != 0) {
        val detail = root.stringOrNull("msg")
        val message = when {
            code == WORK_BUDDY_SEARCH_QUOTA_CODE ->
                "WorkBuddy 搜索额度已用完，可明天再试或改用其他搜索服务"
            detail != null -> "WorkBuddy 搜索被拒绝 (#$code)：$detail"
            else -> "WorkBuddy 搜索被拒绝 (#$code)"
        }
        throw WorkBuddyException(message, WorkBuddyFailureKind.PERMANENT, providerCode = code)
    }
    val results = root.arrayOrNull("results") ?: return emptyList()
    return results.filterIsInstance<JsonObject>().mapNotNull { item ->
        val url = item.stringOrNull("url") ?: return@mapNotNull null
        WorkBuddyWebSearchHit(
            title = item.stringOrNull("title") ?: url,
            url = url,
            snippet = item.stringOrNull("snippet").orEmpty(),
        )
    }
}

/** 只接受 cli agent 提供的、可用于对话的在线模型。 */
internal fun parseWorkBuddyModels(data: JsonObject): List<WorkBuddyModel> {
    val agent = data.arrayOrNull("agents")?.filterIsInstance<JsonObject>()
        ?.firstOrNull { it.stringOrNull("name") == "cli" } ?: throw invalidResponse()
    val offeredIds = agent.arrayOrNull("models")?.mapNotNull {
        it.takeIf { entry -> entry.isJsonPrimitive && entry.asJsonPrimitive.isString }?.asString
    }?.distinct() ?: throw invalidResponse()
    val details = data.arrayOrNull("models")?.filterIsInstance<JsonObject>()
        ?.associateBy { it.stringOrNull("id") } ?: throw invalidResponse()
    val models = offeredIds.mapNotNull { id ->
        val item = details[id] ?: return@mapNotNull null
        val disabled = item.get("disabled")?.takeIf { it.isJsonPrimitive }?.asBoolean == true
        val output = item.longOrNull("maxOutputTokens")?.takeIf { it in 1..Int.MAX_VALUE }?.toInt()
        val context = item.longOrNull("maxInputTokens")?.takeIf { it in 1..Int.MAX_VALUE }?.toInt()
        val tags = item.arrayOrNull("tags")?.mapNotNull {
            it.takeIf { tag -> tag.isJsonPrimitive && tag.asJsonPrimitive.isString }?.asString
        }.orEmpty()
        if (disabled || nonChatPrefixes.any { id.startsWith(it, ignoreCase = true) } ||
            (output != null && output <= 256) || tags.any { it in nonChatTags }
        ) return@mapNotNull null
        val reasoning = item.stringOrNull("supportsReasoning")?.lowercase()?.toBooleanStrictOrNull() == true
        WorkBuddyModel(
            id = id,
            name = item.stringOrNull("name") ?: id,
            vendor = item.stringOrNull("vendor"),
            contextWindow = context,
            maxOutputTokens = output,
            supportsReasoning = reasoning,
            creditMultiplier = item.stringOrNull("credits")?.let(::parseCreditMultiplier),
        )
    }
    if (models.isEmpty()) {
        throw WorkBuddyException("WorkBuddy 无可用对话模型", WorkBuddyFailureKind.PERMANENT)
    }
    return models
}

private fun parseCreditMultiplier(credits: String): String? {
    val amount = creditMultiplierPattern.matchEntire(credits)?.groupValues?.get(1) ?: return null
    val multiplier = amount.toBigDecimal().stripTrailingZeros()
    return multiplier.setScale(maxOf(2, multiplier.scale())).toPlainString()
}

internal fun workBuddyCreditsPayload(nowSeconds: Long): JsonObject {
    val now = LocalDateTime.ofInstant(Instant.ofEpochSecond(nowSeconds), creditsZone)
    return JsonObject().apply {
        addProperty("PageNumber", 1)
        addProperty("PageSize", 100)
        addProperty("ProductCode", "p_tcaca")
        add("Status", JsonArray().apply {
            add(0)
            add(3)
        })
        addProperty("PackageEndTimeRangeBegin", now.format(creditDateFormat))
        addProperty("PackageEndTimeRangeEnd", now.plusYears(101).format(creditDateFormat))
    }
}

internal fun parseWorkBuddyCredits(data: JsonObject): WorkBuddyCredits {
    val response = data.objectOrNull("Response") ?: throw invalidResponse()
    if (response.objectOrNull("Error") != null) throw invalidResponse("WorkBuddy 积分服务返回错误")
    val payload = response.objectOrNull("Data") ?: throw invalidResponse()
    val accounts = payload.arrayOrNull("Accounts") ?: throw invalidResponse()
    if (accounts.size() >= 100 || (payload.longOrNull("TotalCount") ?: 0L) > accounts.size()) {
        throw invalidResponse("WorkBuddy 积分分页超出上限，拒绝按部分结果计算余额")
    }
    var remaining = 0L
    var total = 0L
    accounts.forEach { item ->
        val pack = item.takeIf { it.isJsonObject }?.asJsonObject ?: throw invalidResponse()
        val cycleSize = pack.longOrNull("CycleCapacitySize")?.takeIf { it > 0 }
        val size = cycleSize ?: pack.longOrNull("CapacitySize")?.takeIf { it >= 0 }
            ?: throw invalidResponse()
        val available = if (cycleSize != null) {
            val cycleRemaining = pack.longOrNull("CycleCapacityRemain")
            val cycleUsed = pack.longOrNull("CycleCapacityUsed")?.takeIf { it >= 0 }
            val afterUse = cycleUsed?.let { size - it.coerceAtMost(size) }
            listOfNotNull(cycleRemaining, afterUse).minOrNull()
        } else {
            pack.longOrNull("CapacityRemain")
        } ?: throw invalidResponse()
        val balance = available.coerceIn(0L, size)
        if (Long.MAX_VALUE - total < size) throw invalidResponse()
        remaining += balance
        total += size
    }
    return WorkBuddyCredits(remaining, total)
}

internal fun parseWorkBuddyCheckIn(data: JsonObject): WorkBuddyCheckIn {
    val active = data.get("active")?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isBoolean }?.asBoolean
        ?: throw invalidResponse()
    val status = if (!active) WorkBuddyCheckInStatus.UNAVAILABLE
    else when (data.get("today_checked_in")?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isBoolean }?.asBoolean) {
        true -> WorkBuddyCheckInStatus.CLAIMED
        false -> if (data.longOrNull("today_credit")?.let { it <= 0 } == true) {
            WorkBuddyCheckInStatus.UNAVAILABLE
        } else WorkBuddyCheckInStatus.AVAILABLE
        null -> throw invalidResponse()
    }
    return WorkBuddyCheckIn(
        status = status,
        dailyCredits = data.longOrNull("daily_credit")?.takeIf { it > 0 },
    )
}
