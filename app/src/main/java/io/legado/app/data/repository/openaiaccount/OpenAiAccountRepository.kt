package io.legado.app.data.repository.openaiaccount

import android.content.Context
import io.legado.app.domain.gateway.OpenAiAccountGateway
import io.legado.app.domain.model.OpenAiAccount
import io.legado.app.domain.model.OpenAiAccountKind
import io.legado.app.domain.model.OpenAiSubscriptionModel
import io.legado.app.domain.model.OpenAiSubscriptionUsage
import splitties.init.appCtx

/** ChatGPT / Codex 订阅账号能力装配；令牌留在加密文件，仅选中 clientId 单独保存。 */
internal class OpenAiAccountRepository(
    private val sessions: OpenAiAccountSessions = OpenAiAccountSessions(appCtx),
    private val onAccountsChanged: () -> Unit = {},
) : OpenAiAccountGateway {

    private val prefs = appCtx.getSharedPreferences("openai_accounts", Context.MODE_PRIVATE)

    override fun accounts(kind: OpenAiAccountKind): List<OpenAiAccount> = sessions.accounts(kind)

    override fun selectedClientId(kind: OpenAiAccountKind): String? =
        prefs.getString(key(kind), null)
            ?.takeIf { id -> sessions.accounts(kind).any { it.clientId == id } }
            ?: sessions.accounts(kind).firstOrNull()?.clientId

    override suspend fun signIn(kind: OpenAiAccountKind, openBrowser: (String) -> Unit): OpenAiAccount {
        val account = sessions.signIn(kind, openBrowser)
        if (selectedClientId(kind) == null) selectAccount(kind, account.clientId)
        onAccountsChanged()
        return account
    }

    override suspend fun signOut(clientId: String) {
        sessions.signOut(clientId)
        for (kind in OpenAiAccountKind.entries) {
            if (selectedClientId(kind) == clientId) {
                selectAccount(kind, sessions.accounts(kind).firstOrNull()?.clientId)
            }
        }
        onAccountsChanged()
    }

    override fun selectAccount(kind: OpenAiAccountKind, clientId: String?) {
        val valid = clientId?.takeIf { id -> sessions.accounts(kind).any { it.clientId == id } }
        prefs.edit().putString(key(kind), valid).apply()
        onAccountsChanged()
    }

    override suspend fun accessToken(kind: OpenAiAccountKind, clientId: String?): String =
        sessions.accessToken(kind, clientId ?: selectedClientId(kind))

    override suspend fun refreshToken(kind: OpenAiAccountKind, clientId: String?, currentToken: String): String =
        sessions.refreshToken(kind, clientId ?: selectedClientId(kind), currentToken)

    override suspend fun listModels(kind: OpenAiAccountKind): List<OpenAiSubscriptionModel> =
        sessions.listModels(kind, selectedClientId(kind))

    override suspend fun queryUsage(kind: OpenAiAccountKind): OpenAiSubscriptionUsage =
        sessions.queryUsage(kind, selectedClientId(kind))

    private fun key(kind: OpenAiAccountKind) = "selected_${kind.name.lowercase()}"
}
