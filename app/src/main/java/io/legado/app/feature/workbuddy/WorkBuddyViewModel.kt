package io.legado.app.feature.workbuddy

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.legado.app.data.repository.workbuddy.workBuddyAccountLabels
import io.legado.app.domain.gateway.AiProfileGateway
import io.legado.app.R
import io.legado.app.domain.gateway.WorkBuddyGateway
import io.legado.app.domain.model.AiAvailableModel
import io.legado.app.domain.model.AiProtocol
import io.legado.app.domain.model.AiProviderDraft
import io.legado.app.domain.model.WorkBuddyCheckInStatus
import io.legado.app.domain.model.capabilities
import io.legado.app.help.ai.WorkBuddyScheduledTasks
import splitties.init.appCtx
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** WorkBuddy 账号、积分与模型目录状态所有者。 */
class WorkBuddyViewModel(
    private val gateway: WorkBuddyGateway,
    private val aiProfileGateway: AiProfileGateway,
    creditChange: Flow<WorkBuddyScheduledTasks.CreditChange?>? = null,
) : ViewModel() {

    private val _uiState = MutableStateFlow(WorkBuddyUiState())
    val uiState = _uiState.asStateFlow()

    private val _effects = MutableSharedFlow<WorkBuddyEffect>(extraBufferCapacity = 16)
    val effects = _effects.asSharedFlow()

    init {
        onIntent(WorkBuddyIntent.Refresh)
        viewModelScope.launch {
            creditChange?.collect { change ->
                if (change != null && change.accountId == gateway.selectedAccountId()) {
                    refreshCredits(change.accountId)
                }
            }
        }
    }

    fun onIntent(intent: WorkBuddyIntent) = viewModelScope.launch {
        when (intent) {
            WorkBuddyIntent.Refresh -> refresh()
            WorkBuddyIntent.SignIn -> signIn(null)
            is WorkBuddyIntent.Reauthorize -> signIn(intent.accountId)
            is WorkBuddyIntent.SignOut -> runBusy {
                gateway.signOut(intent.accountId)
                refresh()
            }
            is WorkBuddyIntent.SelectAccount -> runBusy {
                gateway.selectAccount(intent.accountId)
                refresh()
            }
            is WorkBuddyIntent.RefreshCredits -> refreshCredits(intent.accountId)
            is WorkBuddyIntent.ClaimCredits -> runBusy {
                val result = gateway.claimDailyCredits(intent.accountId)
                val awarded = result.awardedCredits
                refreshCredits(intent.accountId)
                if (result.checkIn.status == WorkBuddyCheckInStatus.CLAIMED && awarded != null) {
                    _effects.emit(
                        WorkBuddyEffect.ShowSuccess(R.string.workbuddy_claim_success, awarded.toString())
                    )
                }
            }
            WorkBuddyIntent.RefreshModels -> runBusy { syncProvider() }
        }
    }

    private suspend fun signIn(expectedAccountId: String?) {
        _uiState.update { it.copy(signingIn = true) }
        try {
            gateway.signIn(expectedAccountId) { url ->
                _effects.tryEmit(WorkBuddyEffect.OpenBrowser(url))
            }
            // 对齐 NG：登录成功与模型拉取分开提示，拉模型失败不掩盖已保存的账号。
            _effects.emit(WorkBuddyEffect.ShowSuccess(R.string.workbuddy_sign_in_ok))
            refresh()
            runCatching { syncProvider() }.onFailure { error ->
                _effects.emit(
                    WorkBuddyEffect.ShowError(
                        error.message ?: appCtx.getString(R.string.workbuddy_operation_failed)
                    )
                )
            }
        } catch (error: Exception) {
            _effects.emit(WorkBuddyEffect.ShowError(error.message ?: appCtx.getString(R.string.workbuddy_operation_failed)))
        } finally {
            _uiState.update { it.copy(signingIn = false) }
        }
    }

    private suspend fun refresh() {
        val accounts = gateway.accounts()
        val labels = workBuddyAccountLabels(accounts, "WorkBuddy")
        val selectedId = gateway.selectedAccountId()
        _uiState.update {
            it.copy(
                accounts = accounts.map { account ->
                    WorkBuddyAccountUi(
                        id = account.id,
                        label = labels[account.id] ?: "WorkBuddy",
                        selected = account.id == selectedId,
                        needsReauthorization = account.reauthorizationRequired,
                    )
                }.toImmutableList(),
            )
        }
        selectedId?.let { refreshCredits(it) }
    }

    private suspend fun refreshCredits(accountId: String? = null) {
        val target = accountId ?: gateway.selectedAccountId() ?: return
        runCatching {
            val credits = gateway.queryCredits(target)
            val checkIn = runCatching { gateway.queryCheckInStatus(target) }.getOrNull()
            _uiState.update {
                it.copy(credits = credits, creditsError = null, checkIn = checkIn)
            }
        }.onFailure { error ->
            _uiState.update {
                it.copy(credits = null, creditsError = error.message, checkIn = null)
            }
        }
    }

    /** 登录或刷新模型后把 WorkBuddy 注册为本仓库 AI 服务商并导入动态模型目录。 */
    private suspend fun syncProvider() {
        aiProfileGateway.saveProvider(
            AiProviderDraft(
                providerId = WORK_BUDDY_PROVIDER_ID,
                providerName = "WorkBuddy",
                protocol = AiProtocol.WORKBUDDY_CHAT,
                baseUrl = "https://copilot.tencent.com",
                modelsUrl = "https://copilot.tencent.com/console/enterprises/personal/models",
                apiKey = "",
            )
        )
        val models = gateway.listModels().map {
            AiAvailableModel(
                id = it.id,
                name = it.name,
                contextWindow = it.contextWindow ?: 0,
                maxOutputTokens = it.maxOutputTokens ?: 0,
                capabilities = it.capabilities(),
            )
        }
        val saved = aiProfileGateway.importProviderModels(WORK_BUDDY_PROVIDER_ID, models)
        _uiState.update { it.copy(modelCount = saved.size) }
    }

    private suspend fun runBusy(block: suspend () -> Unit) {
        _uiState.update { it.copy(busy = true) }
        try {
            block()
        } catch (error: Exception) {
            _effects.emit(WorkBuddyEffect.ShowError(error.message ?: appCtx.getString(R.string.workbuddy_operation_failed)))
        } finally {
            _uiState.update { it.copy(busy = false) }
        }
    }

    private companion object {
        const val WORK_BUDDY_PROVIDER_ID = "workbuddy"
    }
}
