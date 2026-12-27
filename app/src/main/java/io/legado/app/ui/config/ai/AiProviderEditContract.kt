package io.legado.app.ui.config.ai

import androidx.compose.runtime.Stable
import io.legado.app.domain.model.AiCapability
import io.legado.app.domain.model.AiModelDraft
import io.legado.app.domain.model.AiProtocol
import io.legado.app.domain.model.AiReasoningLevel
import io.legado.app.domain.model.TranslationConstants
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

@Stable
data class AiProviderEditUiState(
    val providerPresets: ImmutableList<AiProviderPresetUi> = persistentListOf(),
    val fetchedModels: ImmutableList<AiFetchedModelUi> = persistentListOf(),
    val selectedProviderPresetId: String = "",
    val providerId: String? = null,
    val providerName: String = "OpenAI Compatible",
    val protocol: String = AiProtocol.OPENAI_CHAT_COMPLETIONS,
    val baseUrl: String = "",
    val modelsUrl: String = "",
    val apiKey: String = "",
    val customHeaders: ImmutableList<AiProviderHeaderUi> = persistentListOf(),
    val providerModels: ImmutableList<AiProviderModelUi> = persistentListOf(),
    val editingModel: AiProviderModelEditorUi? = null,
    val isTesting: Boolean = false,
    val isSaving: Boolean = false,
    val isFetchingModels: Boolean = false,
    val initialized: Boolean = false,
    /**
     * 供应商内置联网开关，对所有供应商可见（模型/供应商日新月异，能力不写死）。
     * 保存时写入 WebSearchSettings；实际生效范围由运行时的能力检测决定，
     * 不支持的供应商上开启是无害的空操作。
     */
    val webSearchEnabled: Boolean = false
)

@Stable
data class AiProviderPresetUi(
    val id: String,
    val name: String,
    val protocol: String,
    val baseUrl: String,
    val modelsUrl: String,
    val modelName: String,
    val modelId: String
)

@Stable
data class AiProviderHeaderUi(
    val name: String = "",
    val value: String = ""
)

@Stable
data class AiFetchedModelUi(
    val id: String,
    val name: String,
    val contextWindow: Int = 0,
    val maxOutputTokens: Int = 0
)

@Stable
data class AiProviderModelUi(
    val modelProfileId: String,
    val providerId: String,
    val modelName: String,
    val modelId: String,
    val contextWindow: Int = 0,
    val maxOutputTokens: Int = 0,
    val temperature: Float = 0.3f,
    val reasoningLevel: AiReasoningLevel = AiReasoningLevel.MEDIUM,
    val capabilities: String = "",
    val enabled: Boolean = true
)

@Stable
data class AiProviderModelEditorUi(
    val modelProfileId: String? = null,
    val modelName: String = "",
    val modelId: String = "",
    val contextWindow: String = "",
    val maxOutputTokens: String = "",
    val temperature: String = "0.3",
    val reasoningLevel: AiReasoningLevel = AiReasoningLevel.MEDIUM,
    val capabilities: String = "",
    val tools: Boolean = false,
    val reasoning: Boolean = false,
    val streaming: Boolean = false,
    val vision: Boolean = false,
    val imageGeneration: Boolean = false,
    val imageEditing: Boolean = false,
)

/** 把编辑弹窗里的能力勾选转换为持久化能力集合（覆盖推断默认值）。 */
internal fun AiProviderModelEditorUi.toModelCapabilities(): Set<String> = buildSet {
    if (tools) add(AiCapability.TOOLS)
    if (reasoning) add(AiCapability.REASONING)
    if (streaming) add(AiCapability.STREAMING)
    if (vision) add(AiCapability.VISION)
    if (imageGeneration) add(AiCapability.IMAGE_GENERATION)
    if (imageEditing) add(AiCapability.IMAGE_EDITING)
}

internal fun AiProviderModelEditorUi.toDraft(providerId: String): AiModelDraft = AiModelDraft(
    modelProfileId = modelProfileId,
    providerId = providerId,
    modelName = modelName.trim(),
    modelId = modelId.trim(),
    contextWindow = contextWindow.toIntOrNull() ?: 0,
    maxOutputTokens = maxOutputTokens.toIntOrNull() ?: 0,
    temperature = temperature.toFloatOrNull() ?: TranslationConstants.DEFAULT_TEMPERATURE,
    reasoningLevel = reasoningLevel,
    capabilities = toModelCapabilities()
)

sealed interface AiProviderEditIntent {
    data class ApplyProviderPreset(val id: String) : AiProviderEditIntent
    data class UpdateProviderName(val value: String) : AiProviderEditIntent
    data class UpdateProtocol(val value: String) : AiProviderEditIntent
    data class UpdateBaseUrl(val value: String) : AiProviderEditIntent
    data class UpdateModelsUrl(val value: String) : AiProviderEditIntent
    data class UpdateApiKey(val value: String) : AiProviderEditIntent
    data class SetWebSearchEnabled(val enabled: Boolean) : AiProviderEditIntent
    data class UpdateCustomHeaders(val headers: ImmutableList<AiProviderHeaderUi>) : AiProviderEditIntent
    data object AddModel : AiProviderEditIntent
    data class EditModel(val modelProfileId: String) : AiProviderEditIntent
    data object DismissModelEditor : AiProviderEditIntent
    data class UpdateEditingModelName(val value: String) : AiProviderEditIntent
    data class UpdateEditingModelId(val value: String) : AiProviderEditIntent
    data class UpdateEditingContextWindow(val value: String) : AiProviderEditIntent
    data class UpdateEditingMaxOutputTokens(val value: String) : AiProviderEditIntent
    data class UpdateEditingTemperature(val value: String) : AiProviderEditIntent
    data class UpdateEditingReasoningLevel(val value: AiReasoningLevel) : AiProviderEditIntent
    data class UpdateEditingTools(val value: Boolean) : AiProviderEditIntent
    data class UpdateEditingReasoning(val value: Boolean) : AiProviderEditIntent
    data class UpdateEditingStreaming(val value: Boolean) : AiProviderEditIntent
    data class UpdateEditingVision(val value: Boolean) : AiProviderEditIntent
    data class UpdateEditingImageGeneration(val value: Boolean) : AiProviderEditIntent
    data class UpdateEditingImageEditing(val value: Boolean) : AiProviderEditIntent
    data object SaveEditingModel : AiProviderEditIntent
    data class ToggleModel(val modelProfileId: String, val enabled: Boolean) : AiProviderEditIntent
    data object TestConnection : AiProviderEditIntent
    data object SaveProvider : AiProviderEditIntent
    data object SyncModels : AiProviderEditIntent
    data object DeleteProvider : AiProviderEditIntent
    data class DeleteModel(val modelProfileId: String) : AiProviderEditIntent

    /** 本地网络权限授予后由界面触发，重跑因缺权限被打断的动作，避免再次进入申请分支。 */
    data object RetryAfterLocalNetworkPermission : AiProviderEditIntent
}

sealed interface AiProviderEditEffect {
    data class ShowMessage(val message: String) : AiProviderEditEffect
    data object NavigateBack : AiProviderEditEffect
    data object NavigateBackAfterDelete : AiProviderEditEffect

    /**
     * 供应商地址在局域网内，但系统尚未授予本地网络权限（Android 17+）。
     * 宿主申请权限，授权后回发 [AiProviderEditIntent.RetryAfterLocalNetworkPermission]；这不是失败，不提示。
     */
    data object RequestLocalNetworkPermission : AiProviderEditEffect
}
