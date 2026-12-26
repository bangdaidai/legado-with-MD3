package io.legado.app.feature.workbuddy

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.legado.app.R
import io.legado.app.ui.theme.LegadoTheme
import io.legado.app.ui.theme.adaptiveContentPadding
import io.legado.app.ui.widget.components.AppScaffold
import io.legado.app.ui.widget.components.SplicedColumnGroup
import io.legado.app.ui.widget.components.settingItem.ClickableSettingItem
import io.legado.app.ui.widget.components.topbar.GlassMediumFlexibleTopAppBar
import io.legado.app.ui.widget.components.topbar.GlassTopAppBarDefaults
import io.legado.app.ui.widget.components.topbar.TopBarNavigationButton
import kotlinx.coroutines.flow.collectLatest
import org.koin.androidx.compose.koinViewModel

@Composable
fun WorkBuddyRouteScreen(
    onBackClick: () -> Unit,
    viewModel: WorkBuddyViewModel = koinViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(viewModel.effects) {
        viewModel.effects.collectLatest { effect ->
            when (effect) {
                is WorkBuddyEffect.OpenBrowser -> runCatching {
                    context.startActivity(
                        Intent(Intent.ACTION_VIEW, effect.url.toUri())
                            .addCategory(Intent.CATEGORY_BROWSABLE)
                    )
                }.onFailure {
                    snackbarHostState.showSnackbar(context.getString(R.string.workbuddy_browser_open_failed))
                }
                is WorkBuddyEffect.ShowError -> snackbarHostState.showSnackbar(effect.message)
                is WorkBuddyEffect.ShowSuccess -> snackbarHostState.showSnackbar(
                    if (effect.arg != null) context.getString(effect.messageRes, effect.arg)
                    else context.getString(effect.messageRes)
                )
            }
        }
    }
    WorkBuddyScreen(
        state = state,
        onIntent = viewModel::onIntent,
        onBackClick = onBackClick,
        snackbarHost = { SnackbarHost(snackbarHostState) },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkBuddyScreen(
    state: WorkBuddyUiState,
    onIntent: (WorkBuddyIntent) -> Unit,
    onBackClick: () -> Unit,
    snackbarHost: @Composable () -> Unit = {},
) {
    val scrollBehavior = GlassTopAppBarDefaults.defaultScrollBehavior()
    AppScaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        snackbarHost = snackbarHost,
        topBar = {
            GlassMediumFlexibleTopAppBar(
                title = stringResource(R.string.workbuddy_title),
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
                SplicedColumnGroup(title = stringResource(R.string.workbuddy_accounts)) {
                    if (state.accounts.isEmpty()) {
                        ClickableSettingItem(
                            title = stringResource(R.string.workbuddy_no_account),
                            onClick = {
                                if (!state.signingIn && !state.busy) onIntent(WorkBuddyIntent.SignIn)
                            },
                        )
                    } else {
                        state.accounts.forEach { account ->
                            ClickableSettingItem(
                                title = account.label,
                                description = if (account.needsReauthorization) {
                                    stringResource(R.string.workbuddy_reauthorize)
                                } else null,
                                trailingContent = {
                                    if (account.selected) {
                                        Icon(
                                            imageVector = Icons.Default.Check,
                                            contentDescription = stringResource(R.string.workbuddy_current_account),
                                            tint = LegadoTheme.colorScheme.primary,
                                        )
                                    }
                                },
                                onClick = {
                                    if (account.needsReauthorization) {
                                        onIntent(WorkBuddyIntent.Reauthorize(account.id))
                                    } else if (!account.selected) {
                                        onIntent(WorkBuddyIntent.SelectAccount(account.id))
                                    } else {
                                        onIntent(WorkBuddyIntent.RefreshCredits(account.id))
                                    }
                                },
                            )
                        }
                    }
                    ClickableSettingItem(
                        title = stringResource(R.string.workbuddy_sign_in),
                        onClick = {
                            if (!state.signingIn && !state.busy) onIntent(WorkBuddyIntent.SignIn)
                        },
                    )
                }
            }
            item {
                val selected = state.accounts.firstOrNull { it.selected } ?: state.accounts.firstOrNull()
                SplicedColumnGroup(title = stringResource(R.string.workbuddy_credits_balance)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = state.credits?.remaining?.toString()
                                    ?: state.creditsError
                                    ?: stringResource(R.string.workbuddy_credits_refresh),
                                style = androidx.compose.material3.MaterialTheme.typography.titleLarge,
                            )
                            state.checkIn?.dailyCredits?.let { daily ->
                                Text(
                                    text = stringResource(R.string.workbuddy_daily_credits, daily.toString()),
                                    style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                                )
                            }
                        }
                        TextButton(
                            enabled = !state.busy && state.accounts.isNotEmpty(),
                            onClick = {
                                if (selected != null) {
                                    onIntent(
                                        if (state.canClaim) WorkBuddyIntent.ClaimCredits(selected.id)
                                        else WorkBuddyIntent.RefreshCredits(selected.id)
                                    )
                                }
                            },
                        ) {
                            Text(
                                stringResource(
                                    when {
                                        state.checkIn?.status == io.legado.app.domain.model.WorkBuddyCheckInStatus.CLAIMED ->
                                            R.string.workbuddy_credits_claimed_today
                                        state.checkIn?.status == io.legado.app.domain.model.WorkBuddyCheckInStatus.UNAVAILABLE ->
                                            R.string.workbuddy_credits_claim_unavailable
                                        state.canClaim -> R.string.workbuddy_credits_claim
                                        else -> R.string.workbuddy_credits_refresh
                                    }
                                )
                            )
                        }
                    }
                }
            }
            item {
                SplicedColumnGroup(title = stringResource(R.string.workbuddy_models_refresh)) {
                    ClickableSettingItem(
                        title = stringResource(R.string.workbuddy_model_count, state.modelCount),
                        description = stringResource(R.string.workbuddy_provider_ready),
                        onClick = {
                            if (!state.busy && state.accounts.any { !it.needsReauthorization }) {
                                onIntent(WorkBuddyIntent.RefreshModels)
                            }
                        },
                    )
                    selectedAccount(state)?.let { account ->
                        ClickableSettingItem(
                            title = stringResource(R.string.workbuddy_sign_out),
                            onClick = {
                                if (!state.busy) onIntent(WorkBuddyIntent.SignOut(account.id))
                            },
                        )
                    }
                }
            }
        }
    }
}

private fun selectedAccount(state: WorkBuddyUiState): WorkBuddyAccountUi? =
    state.accounts.firstOrNull { it.selected } ?: state.accounts.firstOrNull()
