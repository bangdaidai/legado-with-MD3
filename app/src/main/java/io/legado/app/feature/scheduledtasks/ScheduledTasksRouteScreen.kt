package io.legado.app.feature.scheduledtasks

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.legado.app.R
import io.legado.app.help.tasks.TaskOutcome
import io.legado.app.help.tasks.TaskTrigger
import io.legado.app.ui.theme.adaptiveContentPadding
import io.legado.app.ui.widget.components.AppScaffold
import io.legado.app.ui.widget.components.SplicedColumnGroup
import io.legado.app.ui.widget.components.alert.AppAlertDialog
import io.legado.app.ui.widget.components.dialog.TimePickerDialog
import io.legado.app.ui.widget.components.settingItem.ClickableSettingItem
import io.legado.app.ui.widget.components.settingItem.InputSettingItem
import io.legado.app.ui.widget.components.settingItem.SwitchSettingItem
import io.legado.app.ui.widget.components.topbar.GlassMediumFlexibleTopAppBar
import io.legado.app.ui.widget.components.topbar.GlassTopAppBarDefaults
import io.legado.app.ui.widget.components.topbar.TopBarNavigationButton
import kotlinx.coroutines.flow.collectLatest
import org.koin.androidx.compose.koinViewModel
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
fun ScheduledTasksRouteScreen(
    onBackClick: () -> Unit,
    viewModel: ScheduledTasksViewModel = koinViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(viewModel.effects) {
        viewModel.effects.collectLatest { effect ->
            when (effect) {
                ScheduledTasksEffect.ExecutionFailed ->
                    snackbarHostState.showSnackbar(context.getString(R.string.scheduled_task_execution_failed))
                is ScheduledTasksEffect.OpenSettings -> {
                    val background = ScheduledTaskBackgroundAccess(context)
                    val status = background.state().copy(
                        batteryExempt = if (effect.canRequestBattery) false else null,
                    )
                    background.openSettings(status)?.let { intent ->
                        runCatching { context.startActivity(intent) }.onFailure {
                            snackbarHostState.showSnackbar(it.message ?: "无法打开设置")
                        }
                    }
                }
            }
        }
    }
    ScheduledTasksScreen(
        state = state,
        onIntent = viewModel::onIntent,
        onBackClick = onBackClick,
        snackbarHost = { SnackbarHost(snackbarHostState) },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScheduledTasksScreen(
    state: ScheduledTasksUiState,
    onIntent: (ScheduledTasksIntent) -> Unit,
    onBackClick: () -> Unit,
    snackbarHost: @Composable () -> Unit = {},
) {
    val scrollBehavior = GlassTopAppBarDefaults.defaultScrollBehavior()
    var timePickerTaskId by remember { mutableStateOf<String?>(null) }
    val timeTarget = state.items.firstOrNull { it.id == timePickerTaskId }

    AppScaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        snackbarHost = snackbarHost,
        topBar = {
            GlassMediumFlexibleTopAppBar(
                title = stringResource(R.string.scheduled_tasks_title),
                scrollBehavior = scrollBehavior,
                navigationIcon = { TopBarNavigationButton(onClick = onBackClick) },
                actions = {
                    IconButton(
                        onClick = { onIntent(ScheduledTasksIntent.RunAll) },
                    ) {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = stringResource(R.string.scheduled_task_run_all),
                        )
                    }
                    IconButton(
                        onClick = { onIntent(ScheduledTasksIntent.OpenBackgroundSettings) },
                    ) {
                        Icon(
                            imageVector = Icons.Default.Settings,
                            contentDescription = stringResource(R.string.scheduled_task_background_settings),
                        )
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            contentPadding = adaptiveContentPadding(
                top = padding.calculateTopPadding(),
                bottom = 120.dp,
            ),
        ) {
            if (state.items.isEmpty()) {
                item {
                    Text(
                        text = stringResource(R.string.scheduled_tasks_empty),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 24.dp),
                    )
                }
            }
            state.items.forEach { task ->
                item(key = task.id) {
                    ScheduledTaskCard(
                        task = task,
                        expanded = state.expandedId == task.id,
                        onIntent = onIntent,
                        onPickTime = { timePickerTaskId = task.id },
                    )
                }
            }
        }
    }

    timeTarget?.let { target ->
        val current = "%02d:%02d".format(target.minuteOfDay / 60, target.minuteOfDay % 60)
        TimePickerDialog(
            title = stringResource(R.string.scheduled_task_time),
            currentValue = current,
            onDismissRequest = { timePickerTaskId = null },
            onConfirm = { value ->
                val parts = value.split(':')
                val minuteOfDay = parts.getOrNull(0)?.toIntOrNull()?.times(60)
                    ?.plus(parts.getOrNull(1)?.toIntOrNull() ?: 0)
                if (minuteOfDay != null) {
                    onIntent(ScheduledTasksIntent.SetTime(target.id, minuteOfDay))
                }
                timePickerTaskId = null
            },
        )
    }

    AppAlertDialog(
        show = state.showBackgroundGuide,
        onDismissRequest = { onIntent(ScheduledTasksIntent.DismissBackgroundGuide) },
        title = stringResource(R.string.scheduled_task_background_guide_title),
        content = {
            Text(stringResource(R.string.scheduled_task_background_guide_body))
        },
        confirmText = stringResource(R.string.scheduled_task_background_guide_confirm),
        onConfirm = { onIntent(ScheduledTasksIntent.OpenBackgroundSettings) },
        dismissText = stringResource(R.string.scheduled_task_background_guide_dismiss),
        onDismiss = { onIntent(ScheduledTasksIntent.DismissBackgroundGuide) },
    )
}

@Composable
private fun ScheduledTaskCard(
    task: ScheduledTaskUiItem,
    expanded: Boolean,
    onIntent: (ScheduledTasksIntent) -> Unit,
    onPickTime: () -> Unit,
) {
    val timeText = "%02d:%02d".format(task.minuteOfDay / 60, task.minuteOfDay % 60)
    SplicedColumnGroup(title = task.title) {
        SwitchSettingItem(
            title = stringResource(R.string.scheduled_task_enable),
            description = task.setupHintRes?.let { stringResource(it) }
                ?: stringResource(task.actionRes),
            checked = task.enabled,
            enabled = task.available,
            onCheckedChange = { onIntent(ScheduledTasksIntent.SetEnabled(task.id, it)) },
        )
        ClickableSettingItem(
            title = stringResource(R.string.scheduled_task_time),
            option = timeText,
            onClick = onPickTime,
        )
        ClickableSettingItem(
            title = stringResource(R.string.scheduled_task_run_now),
            description = statusText(task),
            onClick = { onIntent(ScheduledTasksIntent.RunNow(task.id)) },
        )
        ClickableSettingItem(
            title = stringResource(
                if (expanded) R.string.scheduled_task_collapse_settings
                else R.string.scheduled_task_expand_settings
            ),
            onClick = { onIntent(ScheduledTasksIntent.Expand(task.id)) },
        )
        if (expanded) {
            SwitchSettingItem(
                title = stringResource(R.string.scheduled_task_catch_up),
                description = stringResource(R.string.scheduled_task_catch_up_desc),
                checked = task.catchUp,
                onCheckedChange = { onIntent(ScheduledTasksIntent.SetCatchUp(task.id, it)) },
            )
            SwitchSettingItem(
                title = stringResource(R.string.scheduled_task_retry),
                description = stringResource(R.string.scheduled_task_retry_desc),
                checked = task.retryEnabled,
                onCheckedChange = { onIntent(ScheduledTasksIntent.SetRetryEnabled(task.id, it)) },
            )
            InputSettingItem(
                title = stringResource(R.string.scheduled_task_retry_interval),
                value = task.retryIntervalMinutes.toString(),
                onConfirm = { value ->
                    value.toIntOrNull()?.let {
                        onIntent(ScheduledTasksIntent.SetRetryInterval(task.id, it))
                    }
                },
            )
            InputSettingItem(
                title = stringResource(R.string.scheduled_task_max_retries),
                value = task.maxRetries.toString(),
                onConfirm = { value ->
                    value.toIntOrNull()?.let {
                        onIntent(ScheduledTasksIntent.SetMaxRetries(task.id, it))
                    }
                },
            )
            if (task.history.isNotEmpty()) {
                Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Text(stringResource(R.string.scheduled_task_history))
                    task.history.take(10).forEach { run ->
                        val time = Instant.ofEpochMilli(run.atMillis)
                            .atZone(ZoneId.systemDefault())
                            .format(DateTimeFormatter.ofPattern("MM-dd HH:mm"))
                        val trigger = stringResource(
                            when (run.trigger) {
                                TaskTrigger.MANUAL -> R.string.scheduled_task_trigger_manual
                                TaskTrigger.FOREGROUND -> R.string.scheduled_task_trigger_foreground
                                TaskTrigger.CONFIGURATION -> R.string.scheduled_task_trigger_configuration
                                TaskTrigger.SYSTEM, null -> R.string.scheduled_task_trigger_system
                            }
                        )
                        val outcome = stringResource(
                            when (run.outcome) {
                                TaskOutcome.SUCCESS -> R.string.scheduled_task_status_success
                                TaskOutcome.RETRYABLE_FAILURE -> R.string.scheduled_task_status_retryable
                                TaskOutcome.FAILURE -> R.string.scheduled_task_status_failure
                            }
                        )
                        Text("$time · $trigger · $outcome${if (run.retryNumber > 0) " #${run.retryNumber}" else ""}")
                    }
                }
            }
        }
    }
}

@Composable
private fun statusText(task: ScheduledTaskUiItem): String = when {
    task.running -> stringResource(R.string.scheduled_task_running)
    task.completedToday -> stringResource(R.string.scheduled_task_completed_today)
    task.retryPending -> stringResource(R.string.scheduled_task_retry_pending)
    !task.available -> stringResource(R.string.scheduled_task_unavailable)
    else -> stringResource(task.actionRes)
}
