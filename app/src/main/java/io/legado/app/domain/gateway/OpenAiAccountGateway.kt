package io.legado.app.domain.gateway

import io.legado.app.domain.model.OpenAiAccount
import io.legado.app.domain.model.OpenAiAccountKind
import io.legado.app.domain.model.OpenAiSubscriptionModel
import io.legado.app.domain.model.OpenAiSubscriptionUsage

/** 官方 Sign in with ChatGPT 与 Codex 订阅账号的授权、模型和用量入口。 */
interface OpenAiAccountGateway {
    fun accounts(kind: OpenAiAccountKind): List<OpenAiAccount>

    fun selectedClientId(kind: OpenAiAccountKind): String?

    suspend fun signIn(kind: OpenAiAccountKind, openBrowser: (String) -> Unit): OpenAiAccount

    suspend fun signOut(clientId: String)

    fun selectAccount(kind: OpenAiAccountKind, clientId: String?)

    suspend fun accessToken(kind: OpenAiAccountKind, clientId: String? = null): String

    suspend fun refreshToken(kind: OpenAiAccountKind, clientId: String?, currentToken: String): String

    suspend fun listModels(kind: OpenAiAccountKind): List<OpenAiSubscriptionModel>

    suspend fun queryUsage(kind: OpenAiAccountKind): OpenAiSubscriptionUsage
}
