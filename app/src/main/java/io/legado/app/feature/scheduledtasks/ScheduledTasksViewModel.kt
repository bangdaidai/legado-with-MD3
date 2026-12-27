package io.legado.app.feature.scheduledtasks

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.legado.app.help.tasks.DailyTaskPolicy
import io.legado.app.help.tasks.ScheduledTaskCoordinator
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** 定时任务统一状态所有者；界面不直接请求签到接口或操作 JobScheduler。 */
class ScheduledTasksViewModel(
    private val coordinator: ScheduledTaskCoordinator,
    private val backgroundAccess: ScheduledTaskBackgroundAccess,
) : ViewModel() {

    private val _uiState = MutableStateFlow(ScheduledTasksUiState())
    val uiState = _uiState.asStateFlow()

    private val _effects = MutableSharedFlow<ScheduledTasksEffect>(extraBufferCapacity = 16)
    val effects = _effects.asSharedFlow()

    init {
        coordinator.refresh()
        viewModelScope.launch {
            combine(coordinator.rows, coordinator.jobRegistered) { rows, registered ->
                rows to registered
            }.collect { (rows, registered) ->
                val background = backgroundAccess.state()
                _uiState.update { state ->
                    state.copy(
                        items = rows.map { row ->
                            ScheduledTaskUiItem(
                                id = row.definition.id,
                                title = row.definition.displayTitle,
                                actionRes = row.definition.actionRes,
                                setupHintRes = row.definition.setupHintRes,
                                available = row.definition.available,
                                enabled = row.saved.config.enabled,
                                minuteOfDay = row.saved.config.minuteOfDay,
                                catchUp = row.saved.config.catchUp,
                                retryEnabled = row.saved.config.retryEnabled,
                                retryIntervalMinutes = row.saved.config.retryIntervalMinutes,
                                maxRetries = row.saved.config.maxRetries,
                                running = row.running,
                                completedToday = row.completedToday,
                                retryPending = row.nextRetryAt != null,
                                history = row.runsToday.map {
                                    TaskRunUi(it.atMillis, it.trigger, it.outcome, it.retryNumber)
                                }.toImmutableList(),
                            )
                        }.toImmutableList(),
                        jobRegistered = registered,
                        backgroundExempt = background.batteryExempt,
                        backgroundRestricted = background.backgroundRestricted,
                        vendor = background.vendor,
                    )
                }
            }
        }
        viewModelScope.launch {
            coordinator.error.collect { failed ->
                if (failed) _effects.emit(ScheduledTasksEffect.ExecutionFailed)
            }
        }
    }

    fun onIntent(intent: ScheduledTasksIntent) = viewModelScope.launch {
        when (intent) {
            ScheduledTasksIntent.Refresh -> coordinator.refresh()
            is ScheduledTasksIntent.Expand -> _uiState.update {
                it.copy(expandedId = if (it.expandedId == intent.id) null else intent.id)
            }
            is ScheduledTasksIntent.SetEnabled -> coordinator.configure(intent.id) {
                it.copy(enabled = intent.enabled)
            }
            is ScheduledTasksIntent.SetTime -> coordinator.configure(intent.id) {
                it.copy(minuteOfDay = intent.minuteOfDay.coerceIn(0, 1439))
            }
            is ScheduledTasksIntent.SetCatchUp -> coordinator.configure(intent.id) {
                it.copy(catchUp = intent.enabled)
            }
            is ScheduledTasksIntent.SetRetryEnabled -> coordinator.configure(intent.id) {
                it.copy(retryEnabled = intent.enabled)
            }
            is ScheduledTasksIntent.SetRetryInterval -> coordinator.configure(intent.id) {
                it.copy(retryIntervalMinutes = intent.minutes.coerceIn(
                    DailyTaskPolicy.MIN_RETRY_INTERVAL, DailyTaskPolicy.MAX_RETRY_INTERVAL,
                ))
            }
            is ScheduledTasksIntent.SetMaxRetries -> coordinator.configure(intent.id) {
                it.copy(maxRetries = intent.count.coerceIn(1, 10))
            }
            is ScheduledTasksIntent.RunNow -> {
                coordinator.runNow(intent.id)
                showFirstGuideIfNeeded()
            }
            ScheduledTasksIntent.RunAll -> {
                coordinator.runAll()
                showFirstGuideIfNeeded()
            }
            ScheduledTasksIntent.DismissBackgroundGuide ->
                _uiState.update { it.copy(showBackgroundGuide = false) }
            ScheduledTasksIntent.OpenBackgroundSettings -> {
                val state = backgroundAccess.state()
                _effects.emit(ScheduledTasksEffect.OpenSettings(state.primaryIsBatteryRequest))
                _uiState.update { it.copy(showBackgroundGuide = false) }
            }
        }
    }

    private suspend fun showFirstGuideIfNeeded() {
        val state = _uiState.value
        if (state.showBackgroundGuide) return
        val shouldShow = state.backgroundRestricted == true ||
            state.vendor != io.legado.app.help.tasks.BackgroundVendor.OTHER
        if (shouldShow) _uiState.update { it.copy(showBackgroundGuide = true) }
    }
}
