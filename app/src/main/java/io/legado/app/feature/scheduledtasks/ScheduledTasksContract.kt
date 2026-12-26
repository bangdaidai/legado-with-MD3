package io.legado.app.feature.scheduledtasks

import androidx.annotation.StringRes
import androidx.compose.runtime.Stable
import io.legado.app.help.tasks.BackgroundVendor
import io.legado.app.help.tasks.TaskOutcome
import io.legado.app.help.tasks.TaskTrigger
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

@Stable
data class TaskRunUi(
    val atMillis: Long,
    val trigger: TaskTrigger?,
    val outcome: TaskOutcome,
    val retryNumber: Int,
)

@Stable
data class ScheduledTaskUiItem(
    val id: String,
    val title: String,
    @StringRes val actionRes: Int,
    @StringRes val setupHintRes: Int?,
    val available: Boolean,
    val enabled: Boolean,
    val minuteOfDay: Int,
    val catchUp: Boolean,
    val retryEnabled: Boolean,
    val retryIntervalMinutes: Int,
    val maxRetries: Int,
    val running: Boolean,
    val completedToday: Boolean,
    val retryPending: Boolean,
    val history: ImmutableList<TaskRunUi> = persistentListOf(),
)

@Stable
data class ScheduledTasksUiState(
    val items: ImmutableList<ScheduledTaskUiItem> = persistentListOf(),
    val jobRegistered: Boolean? = null,
    val expandedId: String? = null,
    val backgroundExempt: Boolean? = null,
    val backgroundRestricted: Boolean? = null,
    val vendor: BackgroundVendor = BackgroundVendor.OTHER,
    val showBackgroundGuide: Boolean = false,
)

sealed interface ScheduledTasksIntent {
    data object Refresh : ScheduledTasksIntent
    data class Expand(val id: String?) : ScheduledTasksIntent
    data class SetEnabled(val id: String, val enabled: Boolean) : ScheduledTasksIntent
    data class SetTime(val id: String, val minuteOfDay: Int) : ScheduledTasksIntent
    data class SetCatchUp(val id: String, val enabled: Boolean) : ScheduledTasksIntent
    data class SetRetryEnabled(val id: String, val enabled: Boolean) : ScheduledTasksIntent
    data class SetRetryInterval(val id: String, val minutes: Int) : ScheduledTasksIntent
    data class SetMaxRetries(val id: String, val count: Int) : ScheduledTasksIntent
    data class RunNow(val id: String) : ScheduledTasksIntent
    data object RunAll : ScheduledTasksIntent
    data object DismissBackgroundGuide : ScheduledTasksIntent
    data object OpenBackgroundSettings : ScheduledTasksIntent
}

sealed interface ScheduledTasksEffect {
    data object ExecutionFailed : ScheduledTasksEffect
    data class OpenSettings(val canRequestBattery: Boolean) : ScheduledTasksEffect
}
