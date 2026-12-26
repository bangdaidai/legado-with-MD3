package io.legado.app.domain.model

/** ChatGPT / Codex 订阅账号与用量模型；令牌只存在于平台侧加密存储。 */
enum class OpenAiAccountKind { CHATGPT, CODEX }

data class OpenAiTokens(
    val accessToken: String,
    val refreshToken: String? = null,
    val expiresAt: Long,
    val scopes: Set<String> = emptySet(),
) {
    val allowsPlan: Boolean get() = CHATGPT_PLAN_SCOPE in scopes

    fun needsRefresh(nowSeconds: Long, bufferSeconds: Long = 60L): Boolean =
        expiresAt <= nowSeconds + if (refreshToken == null) 0 else bufferSeconds
}

data class OpenAiAccount(
    val clientId: String,
    val subject: String,
    val email: String? = null,
    val tokens: OpenAiTokens? = null,
    val reauthorizationRequired: Boolean = false,
    val codexWorkspaceId: String? = null,
) {
    val needsReauthorization: Boolean
        get() = reauthorizationRequired ||
            (tokens != null && tokens.refreshToken == null && tokens.expiresAt <= nowSeconds())

    fun afterAccessTokenRejected(accessToken: String): OpenAiAccount? {
        val current = tokens?.takeIf { it.accessToken == accessToken } ?: return null
        if (reauthorizationRequired) return this
        val refresh = current.refreshToken ?: return copy(reauthorizationRequired = true)
        if (current.expiresAt == 0L) return this
        return copy(tokens = OpenAiTokens(current.accessToken, refresh, 0L, current.scopes))
    }
}

data class OpenAiUsageWindow(
    val remainingPercent: Int,
    val durationSeconds: Int? = null,
    val resetsAt: Long? = null,
)

data class OpenAiSubscriptionUsage(
    val planDisplayName: String? = null,
    val windows: List<OpenAiUsageWindow> = emptyList(),
    val creditsBalance: String? = null,
    val unlimitedCredits: Boolean = false,
)

data class OpenAiSubscriptionModel(
    val id: String,
    val name: String,
    val contextWindow: Int? = null,
    val supportsReasoning: Boolean = false,
    val canDisableThinking: Boolean = false,
    val effortLevels: List<String> = emptyList(),
)

enum class OpenAiAccountFailureKind { REAUTHORIZE, RETRYABLE, PERMANENT }

class OpenAiAccountException(
    message: String,
    val kind: OpenAiAccountFailureKind = OpenAiAccountFailureKind.PERMANENT,
    val providerCode: String? = null,
    val status: Int? = null,
) : Exception(message)

const val CHATGPT_PLAN_SCOPE = "chatgpt.tokens.use.direct"

private fun nowSeconds(): Long = System.currentTimeMillis() / 1000L
