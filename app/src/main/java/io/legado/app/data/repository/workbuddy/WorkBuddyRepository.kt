package io.legado.app.data.repository.workbuddy

import android.content.Context
import io.legado.app.domain.gateway.WorkBuddyGateway
import io.legado.app.domain.model.WorkBuddyAccount
import io.legado.app.domain.model.WorkBuddyCheckIn
import io.legado.app.domain.model.WorkBuddyCheckInResult
import io.legado.app.domain.model.WorkBuddyCredentials
import io.legado.app.domain.model.WorkBuddyCredits
import io.legado.app.domain.model.WorkBuddyModel
import io.legado.app.domain.model.WorkBuddyWebSearchHit
import splitties.init.appCtx

/** 平台侧 WorkBuddy 能力装配；凭据留在加密文件，当前选中账号 ID 单独保存。 */
internal class WorkBuddyRepository(
    private val sessions: WorkBuddySessions = WorkBuddySessions(EncryptedWorkBuddyAccountStorage(appCtx)),
    private val onAccountsChanged: () -> Unit = {},
) : WorkBuddyGateway {

    private val prefs = appCtx.getSharedPreferences("workbuddy_session", Context.MODE_PRIVATE)

    override fun accounts(): List<WorkBuddyAccount> = sessions.accounts()

    override fun selectedAccountId(): String? =
        prefs.getString(KEY_SELECTED_ACCOUNT, null)?.takeIf { id -> sessions.account(id) != null }

    override suspend fun signIn(
        expectedAccountId: String?,
        openBrowser: (String) -> Unit,
    ): WorkBuddyAccount {
        val account = sessions.signIn(expectedAccountId, openBrowser)
        if (selectedAccountId() == null) selectAccount(account.id)
        onAccountsChanged()
        return account
    }

    override suspend fun signOut(accountId: String) {
        val wasSelected = selectedAccountId() == accountId
        sessions.signOut(accountId)
        if (wasSelected) selectAccount(sessions.accounts().firstOrNull()?.id)
        onAccountsChanged()
    }

    override fun selectAccount(accountId: String?, refresh: Boolean) {
        val valid = accountId?.takeIf { sessions.account(it) != null }
        prefs.edit().putString(KEY_SELECTED_ACCOUNT, valid).apply()
        onAccountsChanged()
    }

    override suspend fun queryCredits(accountId: String?): WorkBuddyCredits =
        sessions.queryCredits(accountId ?: selectedAccountId())

    override suspend fun queryCheckInStatus(accountId: String?): WorkBuddyCheckIn =
        sessions.queryCheckInStatus(accountId ?: selectedAccountId())

    override suspend fun claimDailyCredits(accountId: String?): WorkBuddyCheckInResult =
        sessions.claimDailyCredits(accountId ?: selectedAccountId())

    override suspend fun listModels(): List<WorkBuddyModel> =
        sessions.listModels(selectedAccountId())

    override suspend fun webSearch(
        query: String,
        maxResults: Int,
        accountId: String?,
    ): List<WorkBuddyWebSearchHit> =
        sessions.webSearch(accountId ?: selectedAccountId(), query, maxResults)

    override suspend fun credentials(accountId: String?): WorkBuddyCredentials =
        sessions.credentials(accountId ?: selectedAccountId())

    override suspend fun refreshCredentials(accountId: String?, currentToken: String): WorkBuddyCredentials =
        sessions.refreshCredentials(accountId ?: selectedAccountId(), currentToken)

    private companion object {
        const val KEY_SELECTED_ACCOUNT = "selected_account_id"
    }
}
