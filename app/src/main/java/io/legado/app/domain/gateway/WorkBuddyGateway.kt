package io.legado.app.domain.gateway

import io.legado.app.domain.model.WorkBuddyAccount
import io.legado.app.domain.model.WorkBuddyCheckIn
import io.legado.app.domain.model.WorkBuddyCheckInResult
import io.legado.app.domain.model.WorkBuddyCredentials
import io.legado.app.domain.model.WorkBuddyCredits
import io.legado.app.domain.model.WorkBuddyModel
import io.legado.app.domain.model.WorkBuddyWebSearchHit

/** WorkBuddy 账号、授权、模型目录与签到能力的唯一业务入口。 */
interface WorkBuddyGateway {
    fun accounts(): List<WorkBuddyAccount>

    fun selectedAccountId(): String?

    /** 通过浏览器完成 CLI OAuth 授权，按服务端 UID + 企业范围合并账号。 */
    suspend fun signIn(
        expectedAccountId: String? = null,
        openBrowser: (String) -> Unit,
    ): WorkBuddyAccount

    suspend fun signOut(accountId: String)

    fun selectAccount(accountId: String?, refresh: Boolean = false)

    suspend fun queryCredits(accountId: String?): WorkBuddyCredits

    suspend fun queryCheckInStatus(accountId: String?): WorkBuddyCheckIn

    /** 内部先查当天签到状态，可领取时才提交领取请求，避免重复 POST。 */
    suspend fun claimDailyCredits(accountId: String?): WorkBuddyCheckInResult

    suspend fun listModels(): List<WorkBuddyModel>

    /**
     * 使用账号的 WorkBuddy 搜索额度执行一次网页检索。
     * 缺省选当前选中的账号；未登录或额度耗尽时抛出 [io.legado.app.domain.model.WorkBuddyException]。
     */
    suspend fun webSearch(
        query: String,
        maxResults: Int,
        accountId: String? = null,
    ): List<WorkBuddyWebSearchHit>

    /** 供 AI 聊天协议处理器获取动态凭据；过期时自动刷新，401 时可用 [refreshCredentials] 强制刷新。 */
    suspend fun credentials(accountId: String? = null): WorkBuddyCredentials

    suspend fun refreshCredentials(accountId: String? = null, currentToken: String): WorkBuddyCredentials
}
