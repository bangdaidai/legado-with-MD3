package io.legado.app.ui.config.ai

import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.legado.app.R
import io.legado.app.domain.model.AiProtocol
import io.legado.app.ui.theme.adaptiveContentPadding
import io.legado.app.ui.widget.components.AppScaffold
import io.legado.app.ui.widget.components.SplicedColumnGroup
import io.legado.app.ui.widget.components.card.TextCard
import io.legado.app.ui.widget.components.modalBottomSheet.AppModalBottomSheet
import io.legado.app.ui.widget.components.settingItem.ClickableSettingItem
import io.legado.app.ui.widget.components.settingItem.SliderSettingItem
import io.legado.app.ui.widget.components.settingItem.SwitchSettingItem
import io.legado.app.ui.widget.components.topbar.GlassMediumFlexibleTopAppBar
import io.legado.app.ui.widget.components.topbar.GlassTopAppBarDefaults
import io.legado.app.ui.widget.components.topbar.TopBarNavigationButton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import org.koin.androidx.compose.koinViewModel

@Composable
fun AiConfigRouteScreen(
    onBackClick: () -> Unit,
    onNavigateToProviderEdit: (providerId: String?) -> Unit,
    onNavigateToModelEdit: (providerId: String?, modelProfileId: String?) -> Unit,
    onNavigateToTranslation: () -> Unit,
    onNavigateToAiSummary: () -> Unit,
    onNavigateToAiPrompt: () -> Unit,
    onNavigateToAiWebSearch: () -> Unit,
    onNavigateToAiLog: () -> Unit,
    onNavigateToWorkBuddy: () -> Unit,
    onNavigateToAiServices: () -> Unit,
    onNavigateToScheduledTasks: () -> Unit,
    viewModel: AiConfigViewModel = koinViewModel()
) {
    AiConfigScreen(
        state = viewModel.uiState.collectAsStateWithLifecycle().value,
        effects = viewModel.effects,
        onIntent = viewModel::onIntent,
        onBackClick = onBackClick,
        onNavigateToProviderEdit = onNavigateToProviderEdit,
        onNavigateToModelEdit = onNavigateToModelEdit,
        onNavigateToTranslation = onNavigateToTranslation,
        onNavigateToAiSummary = onNavigateToAiSummary,
        onNavigateToAiPrompt = onNavigateToAiPrompt,
        onNavigateToAiWebSearch = onNavigateToAiWebSearch,
        onNavigateToAiLog = onNavigateToAiLog,
        onNavigateToWorkBuddy = onNavigateToWorkBuddy,
        onNavigateToAiServices = onNavigateToAiServices,
        onNavigateToScheduledTasks = onNavigateToScheduledTasks
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiConfigScreen(
    state: AiConfigUiState,
    effects: Flow<AiConfigEffect>,
    onIntent: (AiConfigIntent) -> Unit,
    onBackClick: () -> Unit,
    onNavigateToProviderEdit: (providerId: String?) -> Unit,
    onNavigateToModelEdit: (providerId: String?, modelProfileId: String?) -> Unit,
    onNavigateToTranslation: () -> Unit,
    onNavigateToAiSummary: () -> Unit,
    onNavigateToAiPrompt: () -> Unit,
    onNavigateToAiWebSearch: () -> Unit,
    onNavigateToAiLog: () -> Unit,
    onNavigateToWorkBuddy: () -> Unit,
    onNavigateToAiServices: () -> Unit,
    onNavigateToScheduledTasks: () -> Unit
) {
    val scrollBehavior = GlassTopAppBarDefaults.defaultScrollBehavior()
    val snackbarHostState = remember { SnackbarHostState() }
    var showModelSheet by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        effects.collectLatest { effect ->
            when (effect) {
                is AiConfigEffect.ShowMessage -> snackbarHostState.showSnackbar(effect.message)
            }
        }
    }

    AppScaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            GlassMediumFlexibleTopAppBar(
                title = stringResource(R.string.ai_config),
                scrollBehavior = scrollBehavior,
                navigationIcon = {
                    TopBarNavigationButton(onClick = onBackClick)
                }
            )
        }
    ) { paddingValues ->
        LazyColumn(
            contentPadding = adaptiveContentPadding(
                top = paddingValues.calculateTopPadding(),
                bottom = 120.dp
            )
        ) {
            item {
                SplicedColumnGroup(title = stringResource(R.string.ai_provider_database)) {
                    // WorkBuddy 由账号页管理登录与授权，不走通用服务商编辑页
                    state.providers.filterNot { it.protocol == AiProtocol.WORKBUDDY_CHAT }
                        .forEach { provider ->
                            ClickableSettingItem(
                                title = provider.providerName,
                                description = provider.baseUrl,
                                option = "${provider.protocol} / ${provider.modelCount}",
                                onClick = { onNavigateToProviderEdit(provider.providerId) }
                            )
                        }
                    ClickableSettingItem(
                        title = stringResource(R.string.ai_new_provider),
                        onClick = { onNavigateToProviderEdit(null) }
                    )
                    ClickableSettingItem(
                        title = stringResource(R.string.workbuddy_title),
                        description = stringResource(R.string.workbuddy_accounts),
                        onClick = onNavigateToWorkBuddy
                    )
                    ClickableSettingItem(
                        title = stringResource(R.string.ai_services_title),
                        description = stringResource(R.string.ai_services_openai_accounts),
                        onClick = onNavigateToAiServices
                    )
                }
            }

            item {
                SplicedColumnGroup(title = stringResource(R.string.ai_model_database)) {
                    ClickableSettingItem(
                        title = stringResource(R.string.ai_current_model),
                        description = state.currentModelName.ifBlank { stringResource(R.string.ai_model_not_configured) },
                        onClick = {
                            if (state.models.isEmpty()) {
                                onNavigateToProviderEdit(null)
                            } else {
                                showModelSheet = true
                            }
                        }
                    )
                }
            }

            item {
                SplicedColumnGroup(title = stringResource(R.string.ai_tasks)) {
                    ClickableSettingItem(
                        title = stringResource(R.string.translation_config),
                        onClick = onNavigateToTranslation
                    )
                    ClickableSettingItem(
                        title = stringResource(R.string.ai_prompt_config),
                        description = stringResource(R.string.ai_prompt_config_desc),
                        onClick = onNavigateToAiPrompt
                    )
                    ClickableSettingItem(
                        title = stringResource(R.string.scheduled_tasks_title),
                        onClick = onNavigateToScheduledTasks
                    )
                }
            }

            item {
                SplicedColumnGroup(title = stringResource(R.string.ai_web_search)) {
                    ClickableSettingItem(
                        title = stringResource(R.string.ai_web_search),
                        description = stringResource(R.string.ai_web_search_desc),
                        onClick = onNavigateToAiWebSearch
                    )
                }
            }

            item {
                SplicedColumnGroup(title = stringResource(R.string.ai_log)) {
                    SwitchSettingItem(
                        title = stringResource(R.string.ai_log),
                        checked = state.aiLogEnabled,
                        onCheckedChange = { onIntent(AiConfigIntent.SetAiLogEnabled(it)) }
                    )
                    SliderSettingItem(
                        title = stringResource(R.string.ai_call_timeout),
                        value = state.aiCallTimeout.toFloat(),
                        defaultValue = 180f,
                        valueRange = 5f..600f,
                        valueLabel = { "${it.toInt()}s" },
                        onValueChange = { onIntent(AiConfigIntent.SetAiCallTimeout(it.toInt())) }
                    )
                    ClickableSettingItem(
                        title = stringResource(R.string.ai_view_log),
                        onClick = onNavigateToAiLog
                    )
                }
            }

            item {
                SplicedColumnGroup(title = stringResource(R.string.ai_skills)) {
                    ClickableSettingItem(
                        title = stringResource(R.string.ai_new_skill),
                        onClick = {}
                    )
                }
            }
        }
    }

    AppModalBottomSheet(
        show = showModelSheet,
        onDismissRequest = { showModelSheet = false },
        title = stringResource(R.string.ai_select_model)
    ) {
        LazyColumn {
            state.providers.forEach { provider ->
                item {
                    SplicedColumnGroup(title = provider.providerName) {
                        if (provider.models.isEmpty()) {
                            ClickableSettingItem(
                                title = stringResource(R.string.ai_no_models_imported),
                                description = stringResource(R.string.ai_fetch_and_save_models),
                                onClick = {
                                    showModelSheet = false
                                    onNavigateToProviderEdit(provider.providerId)
                                }
                            )
                        } else {
                            provider.models.forEach { model ->
                                ClickableSettingItem(
                                    title = model.modelName,
                                    description = model.modelId,
                                    trailingContent = if (model.isCurrent) {
                                        { TextCard(text = stringResource(R.string.ai_current)) }
                                    } else {
                                        null
                                    },
                                    onClick = {
                                        onIntent(AiConfigIntent.SetDefaultModel(model.modelProfileId))
                                        showModelSheet = false
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
