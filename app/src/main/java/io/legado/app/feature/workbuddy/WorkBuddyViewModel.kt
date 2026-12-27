package io.legado.app.feature.workbuddy

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.legado.app.R
import io.legado.app.data.repository.workbuddy.workBuddyAccountLabels
import io.legado.app.domain.gateway.AiProfileGateway
import io.legado.app.domain.gateway.WorkBuddyGateway
import io.legado.app.domain.model.AiAvailableModel
import io.legado.app.domain.model.AiCapability
import io.legado.app.domain.model.AiGenerationParams
import io.legado.app.domain.model.AiImageModels
import io.legado.app.domain.model.AiModelRegistry
import io.legado.app.domain.model.AiProtocol
import io.legado.app.domain.model.AiProviderDraft
import io.legado.app.domain.model.AiReasoningLevel
import io.legado.app.domain.model.TranslationConstants
import io.legado.app.domain.model.WorkBuddyCheckInStatus
import io.legado.app.domain.model.capabilities
import io.legado.app.help.ai.WorkBuddyScheduledTasks
import io.legado.app.ui.config.ai.AiProviderEditIntent
import io.legado.app.ui.config.ai.AiProviderModelEditorUi
import io.legado.app.ui.config.ai.toDraft
import io.legado.app.utils.GSON
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import splitties.init.appCtx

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
        viewModelScope.launch {
            aiProfileGateway.observeModels().collect { models ->
                val workBuddyModels = models
                    .filter { it.providerId == WORK_BUDDY_PROVIDER_ID }
                    .sortedByDescending { it.enabled }
                    .map { model ->
                        WorkBuddyModelUi(
                            modelProfileId = model.id,
                            modelName = model.displayName,
                            modelId = model.modelId,
                            contextWindow = model.contextWindow,
                            maxOutputTokens = model.maxOutputTokens,
                            capabilities = parseCapabilities(model.capabilities),
                            enabled = model.enabled,
                        )
                    }
                    .toImmutableList()
                _uiState.update { it.copy(models = workBuddyModels) }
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
            is WorkBuddyIntent.ToggleModel -> runBusy {
                aiProfileGateway.setModelEnabled(intent.modelProfileId, intent.enabled)
            }
        }
    }

    /** 模型列表/编辑弹窗（与通用 AI 服务商共用同一套编辑字段）。 */
    fun onModelEditIntent(intent: AiProviderEditIntent) = viewModelScope.launch {
        when (intent) {
            is AiProviderEditIntent.EditModel -> editModel(intent.modelProfileId)
            AiProviderEditIntent.DismissModelEditor -> _uiState.update { it.copy(editingModel = null) }
            is AiProviderEditIntent.UpdateEditingModelName -> updateEditingModel { copy(modelName = intent.value) }
            is AiProviderEditIntent.UpdateEditingModelId -> updateEditingModel {
                val capabilities = AiImageModels.inferCapabilities(intent.value)
                    ?: AiModelRegistry.inferCapabilities(intent.value)
                copy(
                    modelId = intent.value,
                    tools = AiCapability.TOOLS in capabilities,
                    reasoning = AiCapability.REASONING in capabilities,
                    streaming = AiCapability.STREAMING in capabilities,
                    vision = AiCapability.VISION in capabilities,
                    imageGeneration = AiCapability.IMAGE_GENERATION in capabilities,
                    imageEditing = AiCapability.IMAGE_EDITING in capabilities,
                )
            }
            is AiProviderEditIntent.UpdateEditingContextWindow -> updateEditingModel { copy(contextWindow = intent.value) }
            is AiProviderEditIntent.UpdateEditingMaxOutputTokens -> updateEditingModel { copy(maxOutputTokens = intent.value) }
            is AiProviderEditIntent.UpdateEditingTemperature -> updateEditingModel { copy(temperature = intent.value) }
            is AiProviderEditIntent.UpdateEditingReasoningLevel -> updateEditingModel { copy(reasoningLevel = intent.value) }
            is AiProviderEditIntent.UpdateEditingTools -> updateEditingModel { copy(tools = intent.value) }
            is AiProviderEditIntent.UpdateEditingReasoning -> updateEditingModel { copy(reasoning = intent.value) }
            is AiProviderEditIntent.UpdateEditingStreaming -> updateEditingModel { copy(streaming = intent.value) }
            is AiProviderEditIntent.UpdateEditingVision -> updateEditingModel { copy(vision = intent.value) }
            is AiProviderEditIntent.UpdateEditingImageGeneration -> updateEditingModel { copy(imageGeneration = intent.value) }
            is AiProviderEditIntent.UpdateEditingImageEditing -> updateEditingModel { copy(imageEditing = intent.value) }
            AiProviderEditIntent.SaveEditingModel -> saveEditingModel()
            is AiProviderEditIntent.DeleteModel -> deleteModel(intent.modelProfileId)
            else -> Unit
        }
    }

    private suspend fun editModel(modelProfileId: String) {
        val model = aiProfileGateway.getModel(modelProfileId) ?: return
        val params = parseParams(model.defaultParamsJson)
        val capabilities = parseCapabilities(model.capabilities)
        _uiState.update {
            it.copy(
                editingModel = AiProviderModelEditorUi(
                    modelProfileId = model.id,
                    modelName = model.displayName,
                    modelId = model.modelId,
                    contextWindow = model.contextWindow.takeIf { value -> value > 0 }?.toString().orEmpty(),
                    maxOutputTokens = model.maxOutputTokens.takeIf { value -> value > 0 }?.toString().orEmpty(),
                    temperature = (params.temperature ?: TranslationConstants.DEFAULT_TEMPERATURE).toString(),
                    reasoningLevel = params.reasoningLevel.toModelConfigLevel(),
                    capabilities = model.capabilities,
                    tools = AiCapability.TOOLS in capabilities,
                    reasoning = AiCapability.REASONING in capabilities,
                    streaming = AiCapability.STREAMING in capabilities,
                    vision = AiCapability.VISION in capabilities,
                    imageGeneration = AiCapability.IMAGE_GENERATION in capabilities,
                    imageEditing = AiCapability.IMAGE_EDITING in capabilities,
                )
            )
        }
    }

    private fun updateEditingModel(update: AiProviderModelEditorUi.() -> AiProviderModelEditorUi) {
        _uiState.update { it.copy(editingModel = it.editingModel?.update()) }
    }

    private suspend fun saveEditingModel() {
        val editor = _uiState.value.editingModel ?: return
        runBusy {
            aiProfileGateway.saveModel(editor.toDraft(WORK_BUDDY_PROVIDER_ID))
            _uiState.update { it.copy(editingModel = null) }
            _effects.emit(WorkBuddyEffect.ShowSuccess(R.string.workbuddy_model_saved))
        }
    }

    private suspend fun deleteModel(modelProfileId: String) {
        runBusy {
            aiProfileGateway.deleteModel(modelProfileId)
            _uiState.update { it.copy(editingModel = null) }
            _effects.emit(WorkBuddyEffect.ShowSuccess(R.string.workbuddy_model_deleted))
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
        aiProfileGateway.importProviderModels(WORK_BUDDY_PROVIDER_ID, models)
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

    private fun parseParams(json: String?): AiGenerationParams {
        if (json.isNullOrBlank()) return AiGenerationParams()
        return runCatching {
            GSON.fromJson(json, AiGenerationParams::class.java)
        }.getOrDefault(AiGenerationParams())
    }

    private fun parseCapabilities(raw: String): Set<String> =
        raw.split(',').map { it.trim() }
            .filter { it.isNotEmpty() && it != AiImageModels.EXPLICIT_CAPABILITIES }
            .toSet()

    private fun AiReasoningLevel.toModelConfigLevel(): AiReasoningLevel {
        return takeIf { it != AiReasoningLevel.AUTO } ?: AiReasoningLevel.MEDIUM
    }

    private companion object {
        const val WORK_BUDDY_PROVIDER_ID = "workbuddy"
    }
}
