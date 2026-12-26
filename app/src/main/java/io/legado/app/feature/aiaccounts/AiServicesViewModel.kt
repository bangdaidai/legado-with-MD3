package io.legado.app.feature.aiaccounts

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.legado.app.R
import io.legado.app.domain.gateway.AiBalanceGateway
import io.legado.app.domain.gateway.AiProfileGateway
import io.legado.app.domain.gateway.OpenAiAccountGateway
import io.legado.app.domain.model.AiAvailableModel
import io.legado.app.domain.model.AiBalanceResult
import io.legado.app.domain.model.AiProtocol
import io.legado.app.domain.model.AiProviderCatalog
import io.legado.app.domain.model.AiProviderDraft
import io.legado.app.domain.model.OpenAiAccount
import io.legado.app.domain.model.OpenAiAccountKind
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import splitties.init.appCtx

/** ChatGPT / Codex 订阅、Agnes 线路与服务商余额的统一状态所有者。 */
class AiServicesViewModel(
    private val accountsGateway: OpenAiAccountGateway,
    private val aiProfileGateway: AiProfileGateway,
    private val balanceGateway: AiBalanceGateway,
) : ViewModel() {

    private val _uiState = MutableStateFlow(AiServicesUiState())
    val uiState = _uiState.asStateFlow()

    private val _effects = MutableSharedFlow<AiServicesEffect>(extraBufferCapacity = 16)
    val effects = _effects.asSharedFlow()

    init {
        onIntent(AiServicesIntent.Refresh)
    }

    fun onIntent(intent: AiServicesIntent) = viewModelScope.launch {
        when (intent) {
            AiServicesIntent.Refresh -> refresh()
            is AiServicesIntent.SignIn -> runBusy {
                accountsGateway.signIn(intent.kind) { url ->
                    _effects.tryEmit(AiServicesEffect.OpenBrowser(url))
                }
                syncSubscriptionProvider(intent.kind)
                refresh()
            }
            is AiServicesIntent.SignOut -> runBusy {
                accountsGateway.signOut(intent.clientId)
                refresh()
            }
            is AiServicesIntent.SelectAccount -> runBusy {
                accountsGateway.selectAccount(intent.kind, intent.clientId)
                syncSubscriptionProvider(intent.kind)
                refresh()
            }
            AiServicesIntent.RefreshUsage -> runBusy { refreshUsage() }
            AiServicesIntent.QueryBalances -> queryBalances()
            is AiServicesIntent.SetAgnesRoute -> runBusy {
                val existing = aiProfileGateway.getProvider(AiProviderCatalog.AGNES_PROVIDER_ID)
                aiProfileGateway.saveProvider(
                    AiProviderDraft(
                        providerId = AiProviderCatalog.AGNES_PROVIDER_ID,
                        providerName = "Agnes AI",
                        protocol = AiProtocol.OPENAI_RESPONSES,
                        baseUrl = intent.baseUrl,
                        modelsUrl = "${intent.baseUrl.trimEnd('/')}/models",
                        apiKey = existing?.apiKey.orEmpty(),
                        customHeaders = emptyMap(),
                    )
                )
                refresh()
            }
        }
    }

    private suspend fun refresh() {
        val items = buildList {
            for (kind in OpenAiAccountKind.entries) {
                val selected = accountsGateway.selectedClientId(kind)
                accountsGateway.accounts(kind).forEach { account ->
                    add(
                        OpenAiAccountUi(
                            clientId = account.clientId,
                            label = accountLabel(account),
                            selected = account.clientId == selected,
                            needsReauthorization = account.needsReauthorization,
                            kind = kind,
                        )
                    )
                }
            }
        }
        val agnes = aiProfileGateway.getProvider(AiProviderCatalog.AGNES_PROVIDER_ID)?.baseUrl
            ?: io.legado.app.domain.model.AgnesRoutes.PRIMARY
        _uiState.update { it.copy(accounts = items.toImmutableList(), agnesBaseUrl = agnes) }
        refreshUsage()
    }

    private suspend fun refreshUsage() {
        if (accountsGateway.accounts(OpenAiAccountKind.CODEX).isEmpty()) {
            _uiState.update { it.copy(usage = null, usageError = null) }
            return
        }
        runCatching { accountsGateway.queryUsage(OpenAiAccountKind.CODEX) }
            .onSuccess { _uiState.update { state -> state.copy(usage = it, usageError = null) } }
            .onFailure { _uiState.update { state -> state.copy(usage = null, usageError = it.message) } }
    }

    private suspend fun syncSubscriptionProvider(kind: OpenAiAccountKind) {
        val isCodex = kind == OpenAiAccountKind.CODEX
        val providerId = if (isCodex) AiProviderCatalog.CODEX_PROVIDER_ID else AiProviderCatalog.CHATGPT_PROVIDER_ID
        aiProfileGateway.saveProvider(
            AiProviderDraft(
                providerId = providerId,
                providerName = if (isCodex) "Codex" else "ChatGPT",
                protocol = if (isCodex) AiProtocol.CODEX_SUBSCRIPTION else AiProtocol.CHATGPT_SUBSCRIPTION,
                baseUrl = if (isCodex) "https://chatgpt.com/backend-api/codex" else "https://api.openai.com/v1",
                modelsUrl = if (isCodex) {
                    "https://chatgpt.com/backend-api/codex/models?client_version=0.171.0"
                } else "https://api.openai.com/v1/models",
                apiKey = "",
            )
        )
        val models = accountsGateway.listModels(kind).map {
            AiAvailableModel(id = it.id, name = it.name, contextWindow = it.contextWindow ?: 0)
        }
        aiProfileGateway.importProviderModels(providerId, models)
    }

    private suspend fun queryBalances() {
        _uiState.update { it.copy(balanceLoading = true) }
        val results = mutableListOf<AiBalanceResult>()
        // Gateway 暴露的是 Flow，这里取一次当前快照用于手动查询。
        aiProfileGateway.observeProviders().first().forEach { provider ->
            if (provider.apiKey.isBlank() || !provider.enabled) return@forEach
            runCatching {
                balanceGateway.query(
                    providerName = provider.name,
                    baseUrl = provider.baseUrl,
                    apiKey = provider.apiKey,
                )
            }.onSuccess { results += it }
        }
        _uiState.update { it.copy(balances = results.toImmutableList(), balanceLoading = false) }
        if (results.isEmpty()) {
            _effects.emit(AiServicesEffect.ShowMessage(appCtx.getString(R.string.ai_services_no_balances)))
        }
    }

    private suspend fun runBusy(block: suspend () -> Unit) {
        _uiState.update { it.copy(busy = true) }
        try {
            block()
        } catch (error: Exception) {
            _effects.emit(AiServicesEffect.ShowMessage(error.message ?: appCtx.getString(R.string.ai_services_operation_failed)))
        } finally {
            _uiState.update { it.copy(busy = false) }
        }
    }

    private fun accountLabel(account: OpenAiAccount): String {
        val name = account.email ?: account.clientId
        return when {
            name.matches(Regex("""\+?\d{7,}""")) -> name.take(3) + "****" + name.takeLast(4)
            '@' in name -> name.take(2) + "***@" + name.substringAfterLast('@')
            name.length > 16 -> name.take(8) + "…" + name.takeLast(4)
            else -> name
        }
    }
}
