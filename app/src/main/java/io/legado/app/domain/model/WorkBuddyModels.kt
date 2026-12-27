package io.legado.app.domain.model

/**
 * WorkBuddy 账号与积分相关的纯领域模型。
 * 令牌只允许存在平台侧加密存储中，不进入领域模型或定时任务历史。
 */
data class WorkBuddyAccount(
    val id: String,
    val nickname: String? = null,
    val uid: String? = null,
    val enterpriseId: String? = null,
    val domain: String? = null,
    val accessToken: String,
    val refreshToken: String,
    val expiresAt: Long? = null,
    val reauthorizationRequired: Boolean = false,
) {
    val isPersonal: Boolean get() = enterpriseId == null

    override fun toString() = "WorkBuddyAccount(id=$id, nickname=$nickname, uid=$uid)"
}

data class WorkBuddyCredentials(
    val accessToken: String,
    val uid: String? = null,
    val enterpriseId: String? = null,
    val domain: String? = null,
) {
    val headers: Map<String, String> get() = buildMap {
        put("Authorization", "Bearer $accessToken")
        uid?.let { put("X-User-Id", it) }
        enterpriseId?.let { put("X-Enterprise-Id", it) }
        domain?.let { put("X-Domain", it) }
    }
}

data class WorkBuddyCredits(val remaining: Long, val total: Long)

enum class WorkBuddyCheckInStatus { UNAVAILABLE, AVAILABLE, CLAIMED }

data class WorkBuddyCheckIn(
    val status: WorkBuddyCheckInStatus,
    val dailyCredits: Long? = null,
)

data class WorkBuddyCheckInResult(
    val checkIn: WorkBuddyCheckIn,
    val awardedCredits: Long? = null,
)

data class WorkBuddyWebSearchHit(
    val title: String,
    val url: String,
    val snippet: String,
)

data class WorkBuddyModel(
    val id: String,
    val name: String,
    val vendor: String? = null,
    val contextWindow: Int? = null,
    val maxOutputTokens: Int? = null,
    val supportsReasoning: Boolean = false,
    val creditMultiplier: String? = null,
)

/** 与 NG 的 WorkBuddy 模型一致：对话模型支持工具与流式，接口声明支持推理时再开启推理。 */
fun WorkBuddyModel.capabilities(): Set<String> = buildSet {
    add(AiCapability.TOOLS)
    add(AiCapability.STREAMING)
    if (supportsReasoning) add(AiCapability.REASONING)
}

/** 调度器据此区分「当天停止自动执行」和「等待下一次重试」。 */
enum class WorkBuddyFailureKind { AUTH_REQUIRED, RETRYABLE, PERMANENT }

class WorkBuddyException(
    message: String,
    val kind: WorkBuddyFailureKind = WorkBuddyFailureKind.PERMANENT,
    val status: Int? = null,
    val providerCode: Int? = null,
) : Exception(message)
