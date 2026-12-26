package io.legado.app.help.tasks

import androidx.annotation.StringRes
import kotlinx.coroutines.flow.StateFlow
import java.time.ZonedDateTime

data class ScheduledTaskDefinition(
    val id: String,
    val category: ScheduledTaskCategory,
    val title: String,
    @StringRes val actionRes: Int,
    val available: Boolean,
    val execute: suspend () -> TaskResult,
    @StringRes val setupHintRes: Int? = null,
    val defaultMinuteOfDay: Int = 8 * 60,
    val scopeLabel: String? = null,
) {
    init { require(defaultMinuteOfDay in 0..1439) }

    val displayTitle: String get() = scopeLabel?.let { "$title · $it" } ?: title
}

fun interface ScheduledTaskSource {
    fun tasks(): List<ScheduledTaskDefinition>
}

data class ScheduledTaskRow(
    val definition: ScheduledTaskDefinition,
    val saved: TaskSavedState,
    val running: Boolean = false,
) {
    val runsToday: List<TaskRunRecord> get() = DailyTaskPolicy.todayRuns(saved.runs, ZonedDateTime.now())
    val completedToday: Boolean get() = runsToday.any { it.outcome.completed }
    val canRunManually: Boolean get() = DailyTaskPolicy.canRunManually(definition.available, running)
    val nextRetryAt: Long? get() = if (definition.available && !running)
        DailyTaskPolicy.nextRetryAt(saved.config, saved.runs, ZonedDateTime.now())
    else null
}

/** UI 侧消费的统一只读状态。 */
interface ScheduledTaskCoordinator {
    val rows: StateFlow<List<ScheduledTaskRow>>
    val error: StateFlow<Boolean>
    val jobRegistered: StateFlow<Boolean?>
    fun refresh()
    fun configure(id: String, change: (DailyTaskConfig) -> DailyTaskConfig)
    fun runNow(id: String)
    fun runAll()
    fun onForeground()
    fun onBackground()
    fun setRetryJobActive(active: Boolean)
    suspend fun runDue(trigger: TaskTrigger)
}
