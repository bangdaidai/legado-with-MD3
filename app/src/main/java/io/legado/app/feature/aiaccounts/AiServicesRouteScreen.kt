package io.legado.app.feature.aiaccounts

import android.content.Intent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.legado.app.R
import io.legado.app.domain.model.AgnesRoutes
import io.legado.app.domain.model.OpenAiAccountKind
import io.legado.app.ui.theme.ComposeEngine
import io.legado.app.ui.theme.LegadoTheme
import io.legado.app.ui.theme.adaptiveContentPadding
import io.legado.app.ui.widget.components.AppScaffold
import io.legado.app.ui.widget.components.LocalCouiSettingsGroup
import io.legado.app.ui.widget.components.LocalMochiSettingsGroup
import io.legado.app.ui.widget.components.SplicedColumnGroup
import io.legado.app.ui.widget.components.card.SettingCard
import io.legado.app.ui.widget.components.settingItem.ClickableSettingItem
import io.legado.app.ui.widget.components.topbar.GlassMediumFlexibleTopAppBar
import io.legado.app.ui.widget.components.topbar.GlassTopAppBarDefaults
import io.legado.app.ui.widget.components.topbar.TopBarNavigationButton
import kotlinx.coroutines.flow.collectLatest
import org.koin.androidx.compose.koinViewModel

@Composable
fun AiServicesRouteScreen(
    onBackClick: () -> Unit,
    viewModel: AiServicesViewModel = koinViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(viewModel.effects) {
        viewModel.effects.collectLatest { effect ->
            when (effect) {
                is AiServicesEffect.OpenBrowser -> runCatching {
                    context.startActivity(Intent(Intent.ACTION_VIEW, effect.url.toUri()))
                }.onFailure {
                    snackbarHostState.showSnackbar(context.getString(R.string.ai_services_browser_failed))
                }
                is AiServicesEffect.ShowMessage -> snackbarHostState.showSnackbar(effect.message)
            }
        }
    }
    AiServicesScreen(
        state = state,
        onIntent = viewModel::onIntent,
        onBackClick = onBackClick,
        snackbarHost = { SnackbarHost(snackbarHostState) },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiServicesScreen(
    state: AiServicesUiState,
    onIntent: (AiServicesIntent) -> Unit,
    onBackClick: () -> Unit,
    snackbarHost: @Composable () -> Unit = {},
) {
    val scrollBehavior = GlassTopAppBarDefaults.defaultScrollBehavior()
    AppScaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        snackbarHost = snackbarHost,
        topBar = {
            GlassMediumFlexibleTopAppBar(
                title = stringResource(R.string.ai_services_title),
                scrollBehavior = scrollBehavior,
                navigationIcon = { TopBarNavigationButton(onClick = onBackClick) },
            )
        },
    ) { padding ->
        LazyColumn(
            contentPadding = adaptiveContentPadding(
                top = padding.calculateTopPadding(),
                bottom = 120.dp,
            ),
        ) {
            item {
                SplicedColumnGroup(title = stringResource(R.string.ai_services_openai_accounts)) {
                    ClickableSettingItem(
                        title = stringResource(R.string.ai_services_sign_in_chatgpt),
                        onClick = {
                            if (!state.busy) onIntent(AiServicesIntent.SignIn(OpenAiAccountKind.CHATGPT))
                        },
                    )
                    ClickableSettingItem(
                        title = stringResource(R.string.ai_services_sign_in_codex),
                        onClick = {
                            if (!state.busy) onIntent(AiServicesIntent.SignIn(OpenAiAccountKind.CODEX))
                        },
                    )
                    state.accounts.forEach { account ->
                        ClickableSettingItem(
                            title = "${if (account.kind == OpenAiAccountKind.CODEX) "Codex" else "ChatGPT"} · ${account.label}",
                            description = if (account.needsReauthorization) {
                                stringResource(R.string.ai_services_reauthorize)
                            } else if (account.selected) {
                                stringResource(R.string.ai_services_active_account)
                            } else null,
                            trailingContent = {
                                if (account.selected && !account.needsReauthorization) {
                                    Icon(
                                        imageVector = Icons.Default.Check,
                                        contentDescription = stringResource(R.string.ai_services_active_account),
                                        tint = LegadoTheme.colorScheme.primary,
                                    )
                                }
                            },
                            onClick = {
                                if (!state.busy) onIntent(AiServicesIntent.SelectAccount(account.kind, account.clientId))
                            },
                            onLongClick = {
                                if (!state.busy) onIntent(AiServicesIntent.SignOut(account.clientId))
                            },
                        )
                    }
                }
            }
            item {
                SplicedColumnGroup(title = stringResource(R.string.ai_services_codex_usage)) {
                    ClickableSettingItem(
                        title = state.usage?.planDisplayName
                            ?: state.usageError
                            ?: stringResource(R.string.ai_services_usage_unavailable),
                        description = state.usage?.windows?.joinToString(" · ") {
                            "${it.remainingPercent}%"
                        }?.takeIf { it.isNotEmpty() },
                        onClick = { onIntent(AiServicesIntent.RefreshUsage) },
                    )
                    state.usage?.creditsBalance?.let { balance ->
                        val engine = LegadoTheme.composeEngine
                        val grouped = (engine == ComposeEngine.Mochi && LocalMochiSettingsGroup.current) ||
                            (engine == ComposeEngine.Coui && LocalCouiSettingsGroup.current != null)
                        val cardContent: @Composable () -> Unit = {
                            Text(
                                text = stringResource(R.string.ai_services_credits_balance, balance),
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 16.dp),
                            )
                        }
                        if (engine == ComposeEngine.Miuix) {
                            cardContent()
                        } else {
                            SettingCard(
                                modifier = Modifier.fillMaxWidth(),
                                cornerRadius = 4.dp,
                                colors = CardDefaults.cardColors(
                                    containerColor = if (grouped) Color.Transparent
                                    else LegadoTheme.colorScheme.surfaceContainerLow,
                                    contentColor = LegadoTheme.colorScheme.onSurface,
                                ),
                            ) {
                                cardContent()
                            }
                        }
                    }
                }
            }
            item {
                SplicedColumnGroup(title = stringResource(R.string.ai_services_agnes_routes)) {
                    AgnesRoutes.routes.forEach { route ->
                        ClickableSettingItem(
                            title = route.label,
                            description = route.baseUrl,
                            trailingContent = {
                                if (state.agnesBaseUrl.trimEnd('/') == route.baseUrl.trimEnd('/')) {
                                    Icon(
                                        imageVector = Icons.Default.Check,
                                        contentDescription = stringResource(R.string.ai_services_active_route),
                                        tint = LegadoTheme.colorScheme.primary,
                                    )
                                }
                            },
                            onClick = { onIntent(AiServicesIntent.SetAgnesRoute(route.baseUrl)) },
                        )
                    }
                }
            }
            item {
                SplicedColumnGroup(title = stringResource(R.string.ai_services_balances)) {
                    ClickableSettingItem(
                        title = stringResource(R.string.ai_services_query_balances),
                        description = if (state.balanceLoading) stringResource(R.string.ai_services_querying) else null,
                        onClick = { onIntent(AiServicesIntent.QueryBalances) },
                    )
                    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                        state.balances.forEach { result ->
                            result.items.forEach { info ->
                                val text = listOfNotNull(
                                    "${result.providerName} · ${info.name}",
                                    info.remaining?.toString(),
                                    info.unit,
                                ).joinToString(" ")
                                Text(text)
                            }
                        }
                    }
                }
            }
        }
    }
}
