package io.legado.app.ui.config.ai

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.legado.app.R
import io.legado.app.domain.model.AiCapability
import io.legado.app.domain.model.AiImageModels
import io.legado.app.domain.model.AiProtocol
import io.legado.app.domain.model.AiReasoningLevel
import io.legado.app.ui.theme.ComposeEngine
import io.legado.app.ui.theme.LegadoTheme
import io.legado.app.ui.theme.adaptiveContentPadding
import io.legado.app.ui.widget.components.AdaptiveSwitch
import io.legado.app.ui.widget.components.AppFloatingActionButton
import io.legado.app.ui.widget.components.AppScaffold
import io.legado.app.ui.widget.components.AppTextField
import io.legado.app.ui.widget.components.LocalCouiSettingsGroup
import io.legado.app.ui.widget.components.LocalMochiSettingsGroup
import io.legado.app.ui.widget.components.SplicedColumnDivider
import io.legado.app.ui.widget.components.SplicedColumnGroup
import io.legado.app.ui.widget.components.alert.AppAlertDialog
import io.legado.app.ui.widget.components.card.SettingCard
import io.legado.app.ui.widget.components.settingItem.ClickableSettingItem
import io.legado.app.ui.widget.components.settingItem.DropdownListSettingItem
import io.legado.app.ui.widget.components.settingItem.InputSettingItem
import io.legado.app.ui.widget.components.settingItem.SwitchSettingItem
import io.legado.app.ui.widget.components.settingItem.TinyClickableSettingItem
import io.legado.app.ui.widget.components.settingItem.TinyDropdownSettingItem
import io.legado.app.ui.widget.components.settingItem.TinySwitchSettingItem
import io.legado.app.ui.widget.components.text.AppText
import io.legado.app.ui.widget.components.topbar.GlassMediumFlexibleTopAppBar
import io.legado.app.ui.widget.components.topbar.GlassTopAppBarDefaults
import io.legado.app.ui.widget.components.topbar.TopBarNavigationButton
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import org.koin.androidx.compose.koinViewModel
import org.koin.core.parameter.parametersOf

@Composable
fun AiProviderEditRouteScreen(
    providerId: String?,
    onBackClick: () -> Unit,
    viewModel: AiProviderEditViewModel = koinViewModel(
        key = providerId.orEmpty(),
        parameters = { parametersOf(providerId) }
    )
) {
    AiProviderEditScreen(
        state = viewModel.uiState.collectAsStateWithLifecycle().value,
        effects = viewModel.effects,
        onIntent = viewModel::onIntent,
        onBackClick = onBackClick
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiProviderEditScreen(
    state: AiProviderEditUiState,
    effects: Flow<AiProviderEditEffect>,
    onIntent: (AiProviderEditIntent) -> Unit,
    onBackClick: () -> Unit
) {
    val scrollBehavior = GlassTopAppBarDefaults.defaultScrollBehavior()
    val snackbarHostState = remember { SnackbarHostState() }
    val imageProvider = state.protocol in AiProtocol.imageProtocols
    val visiblePresets = state.providerPresets.filter { if (imageProvider) it.protocol in AiProtocol.imageProtocols else it.protocol == state.protocol }
    val providerPresetEntries = arrayOf(stringResource(R.string.ai_custom_provider)) +
            visiblePresets
                .map { it.name }
                .toTypedArray()
    val providerPresetValues = arrayOf("") +
            visiblePresets
                .map { it.id }
                .toTypedArray()
    var showApiKeyDialog by remember { mutableStateOf(false) }
    var apiKeyDraft by remember { mutableStateOf("") }
    var apiKeyVisible by remember { mutableStateOf(false) }
    var showDeleteProviderDialog by remember { mutableStateOf(false) }
    var showDeleteModelDialog by remember { mutableStateOf<String?>(null) }
    var showHeadersDialog by remember { mutableStateOf(false) }
    var headerRows by remember { mutableStateOf<List<AiProviderHeaderUi>>(emptyList()) }
    val scope = rememberCoroutineScope()
    val localNetworkDeniedMessage = stringResource(R.string.ai_local_network_permission_denied)
    // Android 17+ 访问局域网内的 AI 服务需要本地网络权限；待重试的动作由 ViewModel 持有，
    // 授权后回发 intent，这样配置变更/重建也不会丢失重试。
    val localNetworkPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            onIntent(AiProviderEditIntent.RetryAfterLocalNetworkPermission)
        } else {
            scope.launch { snackbarHostState.showSnackbar(localNetworkDeniedMessage) }
        }
    }

    LaunchedEffect(Unit) {
        effects.collectLatest { effect ->
            when (effect) {
                is AiProviderEditEffect.ShowMessage -> snackbarHostState.showSnackbar(effect.message)
                AiProviderEditEffect.NavigateBack -> onBackClick()
                AiProviderEditEffect.NavigateBackAfterDelete -> onBackClick()
                AiProviderEditEffect.RequestLocalNetworkPermission ->
                    localNetworkPermissionLauncher.launch(Manifest.permission.ACCESS_LOCAL_NETWORK)
            }
        }
    }

    AppScaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            GlassMediumFlexibleTopAppBar(
                title = stringResource(R.string.ai_provider_edit),
                scrollBehavior = scrollBehavior,
                navigationIcon = {
                    TopBarNavigationButton(onClick = onBackClick)
                }
            )
        },
        floatingActionButton = {
            AppFloatingActionButton(
                onClick = { onIntent(AiProviderEditIntent.SaveProvider) },
                icon = Icons.Default.Save,
                tooltipText = stringResource(R.string.ai_save_provider)
            )
        }
    ) { paddingValues ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = adaptiveContentPadding(
                top = paddingValues.calculateTopPadding(),
                bottom = 120.dp
            )
        ) {
            item {
                SplicedColumnGroup(title = stringResource(R.string.ai_provider)) {
                    DropdownListSettingItem(stringResource(R.string.ai_service_type), if (imageProvider) "image" else "text",
                        arrayOf(stringResource(R.string.ai_service_text), stringResource(R.string.ai_service_image)), arrayOf("text", "image")) {
                        onIntent(AiProviderEditIntent.UpdateProtocol(if (it == "image") AiProtocol.OPENAI_IMAGES else AiProtocol.OPENAI_CHAT_COMPLETIONS))
                    }
                    InputSettingItem(
                        title = stringResource(R.string.ai_provider_name),
                        value = state.providerName,
                        onConfirm = { onIntent(AiProviderEditIntent.UpdateProviderName(it)) }
                    )
                    DropdownListSettingItem(
                        title = stringResource(R.string.ai_protocol),
                        selectedValue = state.protocol,
                        displayEntries = if (imageProvider) arrayOf("OpenAI Images", "Gemini Interactions", "Gemini generateContent", "Doubao Seedream", "DashScope Qwen Images", "xAI Images (JSON)", "SiliconFlow Images")
                            else arrayOf("OpenAI Chat Completions", "OpenAI Responses", "Anthropic Messages"),
                        entryValues = if (imageProvider) arrayOf(AiProtocol.OPENAI_IMAGES, AiProtocol.GEMINI_IMAGES, AiProtocol.GEMINI_IMAGES_LEGACY,
                            AiProtocol.SEEDREAM_IMAGES, AiProtocol.DASHSCOPE_IMAGES, AiProtocol.XAI_IMAGES, AiProtocol.SILICONFLOW_IMAGES) else arrayOf(
                            AiProtocol.OPENAI_CHAT_COMPLETIONS,
                            AiProtocol.OPENAI_RESPONSES,
                            AiProtocol.ANTHROPIC_MESSAGES
                        ),
                        onValueChange = { onIntent(AiProviderEditIntent.UpdateProtocol(it)) }
                    )
                    DropdownListSettingItem(
                        title = stringResource(R.string.ai_provider_preset),
                        selectedValue = state.selectedProviderPresetId,
                        displayEntries = providerPresetEntries,
                        entryValues = providerPresetValues,
                        onValueChange = { onIntent(AiProviderEditIntent.ApplyProviderPreset(it)) }
                    )
                    InputSettingItem(
                        title = stringResource(R.string.ai_base_url),
                        value = state.baseUrl,
                        onConfirm = { onIntent(AiProviderEditIntent.UpdateBaseUrl(it)) }
                    )
                    if (imageProvider) AppText(stringResource(R.string.ai_image_provider_hint))
                    ClickableSettingItem(
                        title = stringResource(R.string.ai_api_key),
                        description = stringResource(R.string.ai_api_key_summary),
                        onClick = {
                            apiKeyDraft = state.apiKey
                            showApiKeyDialog = true
                        }
                    )
                    ClickableSettingItem(
                        title = if (state.isTesting) "${stringResource(R.string.ai_test_connection)}..." else stringResource(R.string.ai_test_connection),
                        onClick = {
                            if (!state.isTesting && !state.isSaving && !state.isFetchingModels) {
                                onIntent(AiProviderEditIntent.TestConnection)
                            }
                        }
                    )
                    SwitchSettingItem(
                        title = stringResource(R.string.ai_provider_web_search),
                        description = stringResource(R.string.ai_provider_web_search_desc),
                        checked = state.webSearchEnabled,
                        enabled = !state.isSaving,
                        onCheckedChange = {
                            onIntent(AiProviderEditIntent.SetWebSearchEnabled(it))
                        }
                    )
                }
            }

            item {
                SplicedColumnGroup(title = stringResource(R.string.ai_provider_models)) {
                    state.providerModels.forEach { model ->
                        AiModelSettingItem(
                            title = model.modelName,
                            modelId = model.modelId,
                            contextWindow = model.contextWindow,
                            maxOutputTokens = model.maxOutputTokens,
                            capabilities = AiImageModels.capabilities(model.modelId, model.capabilities),
                            enabled = model.enabled,
                            onEnabledChange = { enabled ->
                                onIntent(AiProviderEditIntent.ToggleModel(model.modelProfileId, enabled))
                            },
                            onClick = { onIntent(AiProviderEditIntent.EditModel(model.modelProfileId)) }
                        )
                    }
                    ClickableSettingItem(
                        title = stringResource(R.string.ai_add_model_manually),
                        onClick = { onIntent(AiProviderEditIntent.AddModel) }
                    )
                    ClickableSettingItem(
                        title = stringResource(R.string.ai_fetch_and_save_models),
                        description = stringResource(R.string.ai_fetch_models),
                        onClick = { onIntent(AiProviderEditIntent.SyncModels) }
                    )
                }
            }

            item {
                SplicedColumnGroup(title = stringResource(R.string.ai_advanced)) {
                    InputSettingItem(
                        title = stringResource(R.string.ai_models_url),
                        value = state.modelsUrl,
                        description = stringResource(R.string.ai_models_url_summary),
                        onConfirm = { onIntent(AiProviderEditIntent.UpdateModelsUrl(it)) }
                    )
                    ClickableSettingItem(
                        title = stringResource(R.string.ai_custom_headers),
                        description = if (state.customHeaders.none { it.name.isNotBlank() }) {
                            stringResource(R.string.ai_custom_headers_summary)
                        } else {
                            stringResource(
                                R.string.ai_custom_headers_count,
                                state.customHeaders.count { it.name.isNotBlank() }
                            )
                        },
                        onClick = {
                            headerRows = state.customHeaders
                            showHeadersDialog = true
                        }
                    )
                }
            }

            if (state.providerId != null) {
                item {
                    ClickableSettingItem(
                        title = stringResource(R.string.ai_delete_provider),
                        onClick = { showDeleteProviderDialog = true }
                    )
                }
            }
        }
    }

    AppAlertDialog(
        show = showApiKeyDialog,
        onDismissRequest = { showApiKeyDialog = false },
        title = stringResource(R.string.ai_api_key),
        content = {
            Column {
                AppTextField(
                    value = apiKeyDraft,
                    onValueChange = { apiKeyDraft = it },
                    modifier = Modifier.fillMaxWidth(),
                    backgroundColor = LegadoTheme.colorScheme.surface,
                    label = stringResource(R.string.ai_api_key),
                    visualTransformation = if (apiKeyVisible) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    trailingIcon = {
                        val image = if (apiKeyVisible) Icons.Filled.Visibility else Icons.Filled.VisibilityOff
                        val description = if (apiKeyVisible) {
                            stringResource(R.string.hide_password)
                        } else {
                            stringResource(R.string.show_password)
                        }
                        IconButton(onClick = { apiKeyVisible = !apiKeyVisible }) {
                            Icon(imageVector = image, contentDescription = description)
                        }
                    }
                )
                Spacer(modifier = Modifier.height(8.dp))
            }
        },
        confirmText = stringResource(R.string.ok),
        onConfirm = {
            onIntent(AiProviderEditIntent.UpdateApiKey(apiKeyDraft))
            showApiKeyDialog = false
        },
        dismissText = stringResource(R.string.cancel),
        onDismiss = { showApiKeyDialog = false }
    )

    AiProviderModelDialog(state.editingModel, onIntent) { showDeleteModelDialog = it }

    AppAlertDialog(
        show = showDeleteProviderDialog,
        onDismissRequest = { showDeleteProviderDialog = false },
        title = stringResource(R.string.ai_delete_provider),
        text = stringResource(R.string.ai_delete_provider_confirm),
        confirmText = stringResource(R.string.delete),
        onConfirm = {
            onIntent(AiProviderEditIntent.DeleteProvider)
            showDeleteProviderDialog = false
        },
        dismissText = stringResource(R.string.cancel),
        onDismiss = { showDeleteProviderDialog = false }
    )

    AppAlertDialog(
        show = showDeleteModelDialog != null,
        onDismissRequest = { showDeleteModelDialog = null },
        title = stringResource(R.string.ai_delete_model),
        text = stringResource(R.string.ai_delete_model_confirm),
        confirmText = stringResource(R.string.delete),
        onConfirm = {
            showDeleteModelDialog?.let { onIntent(AiProviderEditIntent.DeleteModel(it)) }
            showDeleteModelDialog = null
        },
        dismissText = stringResource(R.string.cancel),
        onDismiss = { showDeleteModelDialog = null }
    )

    AppAlertDialog(
        show = showHeadersDialog,
        onDismissRequest = { showHeadersDialog = false },
        title = stringResource(R.string.ai_custom_headers),
        content = {
            HeaderRowsEditor(
                rows = headerRows,
                onRowsChange = { headerRows = it }
            )
        },
        confirmText = stringResource(R.string.ok),
        onConfirm = {
            onIntent(AiProviderEditIntent.UpdateCustomHeaders(headerRows.toImmutableList()))
            showHeadersDialog = false
        },
        dismissText = stringResource(R.string.cancel),
        onDismiss = { showHeadersDialog = false }
    )
}

@Composable
private fun HeaderRowsEditor(
    rows: List<AiProviderHeaderUi>,
    onRowsChange: (List<AiProviderHeaderUi>) -> Unit
) {
    Column {
        rows.forEachIndexed { index, row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AppTextField(
                    value = row.name,
                    onValueChange = { value ->
                        onRowsChange(rows.toMutableList().also { it[index] = row.copy(name = value) })
                    },
                    modifier = Modifier.weight(1f),
                    backgroundColor = LegadoTheme.colorScheme.surface,
                    label = stringResource(R.string.ai_header_name),
                    singleLine = true
                )
                AppTextField(
                    value = row.value,
                    onValueChange = { value ->
                        onRowsChange(rows.toMutableList().also { it[index] = row.copy(value = value) })
                    },
                    modifier = Modifier.weight(1f),
                    backgroundColor = LegadoTheme.colorScheme.surface,
                    label = stringResource(R.string.ai_header_value),
                    singleLine = true
                )
                IconButton(onClick = { onRowsChange(rows.filterIndexed { i, _ -> i != index }) }) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = stringResource(R.string.ai_delete_header)
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
        }
        TextButton(
            onClick = { onRowsChange(rows + AiProviderHeaderUi()) },
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(imageVector = Icons.Default.Add, contentDescription = null)
            Spacer(modifier = Modifier.width(8.dp))
            AppText(text = stringResource(R.string.ai_add_header))
        }
    }
}

@Composable
internal fun AiProviderModelDialog(
    editor: AiProviderModelEditorUi?,
    onIntent: (AiProviderEditIntent) -> Unit,
    onDeleteModel: (String) -> Unit,
) {
    AppAlertDialog(
        data = editor,
        onDismissRequest = { onIntent(AiProviderEditIntent.DismissModelEditor) },
        title = stringResource(R.string.ai_model_edit),
        content = { model ->
            AiProviderModelFields(model, onIntent, onDeleteModel)
        },
        confirmText = stringResource(R.string.ai_save_model),
        onConfirm = { onIntent(AiProviderEditIntent.SaveEditingModel) },
        dismissText = stringResource(R.string.cancel),
        onDismiss = { onIntent(AiProviderEditIntent.DismissModelEditor) }
    )
}

@Composable
internal fun AiProviderModelFields(
    model: AiProviderModelEditorUi,
    onIntent: (AiProviderEditIntent) -> Unit,
    onDeleteModel: (String) -> Unit,
) {
    Column {
        AppText(
            text = model.modelName.ifBlank { model.modelId },
            style = LegadoTheme.typography.titleMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(modifier = Modifier.height(2.dp))
        AppText(
            text = model.modelId,
            style = LegadoTheme.typography.bodySmall,
            color = LegadoTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(modifier = Modifier.height(8.dp))
        AppTextField(
            value = model.modelName,
            onValueChange = { onIntent(AiProviderEditIntent.UpdateEditingModelName(it)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            backgroundColor = LegadoTheme.colorScheme.surface,
            label = stringResource(R.string.ai_model_name)
        )
        Spacer(modifier = Modifier.height(8.dp))
        AppTextField(
            value = model.modelId,
            onValueChange = { onIntent(AiProviderEditIntent.UpdateEditingModelId(it)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            backgroundColor = LegadoTheme.colorScheme.surface,
            label = stringResource(R.string.ai_model_id)
        )
        Spacer(modifier = Modifier.height(8.dp))
        TinySwitchSettingItem(
            title = stringResource(R.string.ai_model_cap_tools),
            checked = model.tools,
        ) {
            onIntent(AiProviderEditIntent.UpdateEditingTools(it))
        }
        TinySwitchSettingItem(
            title = stringResource(R.string.ai_model_cap_reasoning),
            checked = model.reasoning,
        ) {
            onIntent(AiProviderEditIntent.UpdateEditingReasoning(it))
        }
        TinySwitchSettingItem(
            title = stringResource(R.string.ai_model_cap_streaming),
            checked = model.streaming,
        ) {
            onIntent(AiProviderEditIntent.UpdateEditingStreaming(it))
        }
        TinySwitchSettingItem(
            title = stringResource(R.string.ai_capability_vision),
            checked = model.vision,
        ) {
            onIntent(AiProviderEditIntent.UpdateEditingVision(it))
        }
        TinySwitchSettingItem(
            title = stringResource(R.string.ai_capability_image_generation),
            checked = model.imageGeneration,
        ) {
            onIntent(AiProviderEditIntent.UpdateEditingImageGeneration(it))
        }
        TinySwitchSettingItem(
            title = stringResource(R.string.ai_capability_image_editing),
            checked = model.imageEditing,
        ) {
            onIntent(AiProviderEditIntent.UpdateEditingImageEditing(it))
        }
        if (!model.imageGeneration && !model.imageEditing) {
            Spacer(modifier = Modifier.height(4.dp))
            AppTextField(
                value = model.contextWindow,
                onValueChange = { onIntent(AiProviderEditIntent.UpdateEditingContextWindow(it)) },
                modifier = Modifier.fillMaxWidth(),
                backgroundColor = LegadoTheme.colorScheme.surface,
                label = stringResource(R.string.ai_context_window),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
            )
            Spacer(modifier = Modifier.height(8.dp))
            AppTextField(
                value = model.maxOutputTokens,
                onValueChange = { onIntent(AiProviderEditIntent.UpdateEditingMaxOutputTokens(it)) },
                modifier = Modifier.fillMaxWidth(),
                backgroundColor = LegadoTheme.colorScheme.surface,
                label = stringResource(R.string.ai_max_output_tokens),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
            )
            Spacer(modifier = Modifier.height(8.dp))
            AppTextField(
                value = model.temperature,
                onValueChange = { onIntent(AiProviderEditIntent.UpdateEditingTemperature(it)) },
                modifier = Modifier.fillMaxWidth(),
                backgroundColor = LegadoTheme.colorScheme.surface,
                label = stringResource(R.string.ai_temperature),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
            )
            Spacer(modifier = Modifier.height(4.dp))
            TinyDropdownSettingItem(
                title = stringResource(R.string.ai_thinking_strength),
                selectedValue = model.reasoningLevel.effort,
                displayEntries = arrayOf(
                    stringResource(R.string.ai_reasoning_level_low),
                    stringResource(R.string.ai_reasoning_level_medium),
                    stringResource(R.string.ai_reasoning_level_high),
                    stringResource(R.string.ai_reasoning_level_xhigh),
                    stringResource(R.string.ai_reasoning_level_max)
                ),
                entryValues = AiReasoningLevel.modelConfigEntries
                    .map { it.effort }
                    .toTypedArray(),
                onValueChange = {
                    onIntent(AiProviderEditIntent.UpdateEditingReasoningLevel(AiReasoningLevel.fromEffort(it)))
                }
            )
        }
        if (model.modelProfileId != null) {
            Spacer(modifier = Modifier.height(8.dp))
            TinyClickableSettingItem(
                title = stringResource(R.string.ai_delete_model),
                onClick = {
                    onDeleteModel(model.modelProfileId)
                }
            )
        }
    }
}

/**
 * 参考 NG 模型列表的卡片行：模型名称、ID、能力/规格标签，右侧开关控制启用。
 * 点击整行进入模型编辑弹窗。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AiModelSettingItem(
    title: String,
    modelId: String,
    contextWindow: Int,
    maxOutputTokens: Int,
    capabilities: Set<String>,
    enabled: Boolean,
    onEnabledChange: (Boolean) -> Unit,
    onClick: () -> Unit,
) {
    val composeEngine = LegadoTheme.composeEngine
    SplicedColumnDivider()
    val grouped = (composeEngine == ComposeEngine.Mochi && LocalMochiSettingsGroup.current) ||
        (composeEngine == ComposeEngine.Coui && LocalCouiSettingsGroup.current != null)
    val tags = ArrayList<String>(8)
    if (AiCapability.TOOLS in capabilities) tags += stringResource(R.string.ai_model_cap_tools)
    if (AiCapability.REASONING in capabilities) tags += stringResource(R.string.ai_model_cap_reasoning)
    if (AiCapability.VISION in capabilities) tags += stringResource(R.string.ai_model_cap_vision)
    if (AiCapability.STREAMING in capabilities) tags += stringResource(R.string.ai_model_cap_streaming)
    if (AiCapability.IMAGE_GENERATION in capabilities) tags += stringResource(R.string.ai_model_cap_image_generation)
    if (AiCapability.IMAGE_EDITING in capabilities) tags += stringResource(R.string.ai_model_cap_image_editing)
    if (contextWindow > 0) {
        tags += stringResource(R.string.ai_model_tag_context, formatTokenLimit(contextWindow))
    }
    if (maxOutputTokens > 0) {
        tags += stringResource(R.string.ai_model_tag_output, formatTokenLimit(maxOutputTokens))
    }
    SettingCard(
        modifier = Modifier.fillMaxWidth(),
        onClick = onClick,
        cornerRadius = 4.dp,
        colors = CardDefaults.cardColors(
            containerColor = if (grouped) androidx.compose.ui.graphics.Color.Transparent
            else LegadoTheme.colorScheme.surfaceContainerLow,
            contentColor = LegadoTheme.colorScheme.onSurface,
        ),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                AppText(
                    text = title,
                    style = LegadoTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(2.dp))
                AppText(
                    text = modelId,
                    style = LegadoTheme.typography.bodySmall,
                    color = LegadoTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (tags.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        tags.forEach { tag -> AiModelCapabilityTag(tag) }
                    }
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            Box(
                modifier = Modifier.heightIn(min = 48.dp),
                contentAlignment = Alignment.Center,
            ) {
                AdaptiveSwitch(
                    checked = enabled,
                    onCheckedChange = onEnabledChange,
                    modifier = Modifier.clearAndSetSemantics { },
                    includeStateSemantics = false,
                )
            }
        }
    }
}

@Composable
private fun AiModelCapabilityTag(text: String) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(LegadoTheme.colorScheme.secondaryContainer)
            .padding(horizontal = 6.dp, vertical = 2.dp),
    ) {
        AppText(
            text = text,
            style = LegadoTheme.typography.labelSmall,
            color = LegadoTheme.colorScheme.onSecondaryContainer,
            maxLines = 1,
        )
    }
}
