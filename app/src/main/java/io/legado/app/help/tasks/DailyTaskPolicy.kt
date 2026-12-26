package io.legado.app.help.tasks

import com.google.gson.annotations.SerializedName
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

/** 业务分类；新增类别时同步补充本地化文案。 */
enum class ScheduledTaskCategory { AI_PROVIDER, TTS_ENGINE, BOOK_SOURCE }

/** 调度内部控制契约，不向公共界面或历史记录泄漏积分等业务字段。 */
enum class TaskOutcome {
    @SerializedName(value = "success", alternate = ["completed", "already_completed"]) SUCCESS,
    @SerializedName("retryable_failure") RETRYABLE_FAILURE,
    @SerializedName(value = "failure", alternate = ["unavailable", "requires_action"]) FAILURE;

    val completed: Boolean get() = this == SUCCESS
}

data class TaskResult(val outcome: TaskOutcome)

enum class TaskTrigger {
    @SerializedName("manual") MANUAL,
    @SerializedName("system") SYSTEM,
    @SerializedName("foreground") FOREGROUND,
    @SerializedName("configuration") CONFIGURATION;

    val automatic: Boolean get() = this != MANUAL
}

data class DailyTaskConfig(
    @SerializedName("enabled") val enabled: Boolean = false,
    @SerializedName("minuteOfDay") val minuteOfDay: Int = 8 * 60,
    @SerializedName("catchUp") val catchUp: Boolean = true,
    @SerializedName("firstEligibleAtMillis") val firstEligibleAtMillis: Long = 0L,
    /** 本地日历日期使首次执行资格跟随设备时区。 */
    @SerializedName("firstEligibleDate") val firstEligibleDate: String? = null,
    @SerializedName("retryEnabled") val retryEnabled: Boolean = true,
    @SerializedName("retryIntervalMinutes") val retryIntervalMinutes: Int = 1,
    @SerializedName("maxRetries") val maxRetries: Int = 3,
)

data class TaskRunRecord(
    @SerializedName("atMillis") val atMillis: Long,
    @SerializedName("day") val day: String,
    @SerializedName("automatic") val automatic: Boolean,
    @SerializedName("outcome") val outcome: TaskOutcome,
    @SerializedName("trigger") val trigger: TaskTrigger? = null,
    @SerializedName("retryNumber") val retryNumber: Int = 0,
    @SerializedName("finishedAtMillis") val finishedAtMillis: Long? = null,
)

data class TaskSavedState(
    @SerializedName("config") val config: DailyTaskConfig = DailyTaskConfig(),
    @SerializedName("runs") val runs: List<TaskRunRecord> = emptyList(),
) {
    companion object {
        fun initial(defaultMinuteOfDay: Int): TaskSavedState {
            require(defaultMinuteOfDay in 0..1439)
            return TaskSavedState(config = DailyTaskConfig(minuteOfDay = defaultMinuteOfDay))
        }
    }
}

/** 每日时间判定、补执行、跨日、结果去重与限次；不依赖 Android 框架。 */
object DailyTaskPolicy {
    const val MIN_RETRY_INTERVAL = 1
    const val MAX_RETRY_INTERVAL = 120
    const val MIN_RETRIES = 1
    const val MAX_RETRIES = 10
    private const val SCHEDULE_WINDOW_MINUTES = 60

    /** 手动执行不受当日成功、时间或自动开关限制；具体业务负责自身幂等。 */
    fun canRunManually(available: Boolean, running: Boolean): Boolean = available && !running

    /** 新启用或调整时间只从下一次未来计划时间开始，不追溯已过去的周期。 */
    fun applyConfiguration(
        previous: DailyTaskConfig,
        requested: DailyTaskConfig,
        now: ZonedDateTime,
    ): DailyTaskConfig {
        require(requested.minuteOfDay in 0..1439)
        require(requested.retryIntervalMinutes in MIN_RETRY_INTERVAL..MAX_RETRY_INTERVAL)
        require(requested.maxRetries in MIN_RETRIES..MAX_RETRIES)
        if (!requested.enabled) return requested.copy(firstEligibleAtMillis = 0L, firstEligibleDate = null)
        if (previous.enabled && previous.minuteOfDay == requested.minuteOfDay) {
            return requested.copy(
                firstEligibleAtMillis = previous.firstEligibleAtMillis,
                firstEligibleDate = previous.firstEligibleDate,
            )
        }
        val localTime = LocalTime.of(requested.minuteOfDay / 60, requested.minuteOfDay % 60)
        val today = now.toLocalDate().atTime(localTime).atZone(now.zone)
        val next = if (today.isBefore(now)) now.toLocalDate().plusDays(1).atTime(localTime).atZone(now.zone) else today
        return requested.copy(
            firstEligibleAtMillis = next.toInstant().toEpochMilli(),
            firstEligibleDate = next.toLocalDate().toString(),
        )
    }

    private fun firstEligibleDate(config: DailyTaskConfig): LocalDate? =
        config.firstEligibleDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            ?: config.firstEligibleAtMillis.takeIf { it > 0 }?.let {
                Instant.ofEpochMilli(it).atZone(ZoneId.of("Asia/Shanghai")).toLocalDate()
            }

    private fun eligible(config: DailyTaskConfig, now: ZonedDateTime): Boolean =
        config.enabled && config.minuteOfDay in 0..1439 &&
            firstEligibleDate(config)?.let { !now.toLocalDate().isBefore(it) } != false &&
            now.hour * 60 + now.minute >= config.minuteOfDay

    /** 历史日期保留原记录；当前日归属按真实时间戳与设备当前时区重算。 */
    fun todayRuns(runs: List<TaskRunRecord>, now: ZonedDateTime): List<TaskRunRecord> =
        runs.filter { Instant.ofEpochMilli(it.atMillis).atZone(now.zone).toLocalDate() == now.toLocalDate() }

    /** 单日自动尝试独立计数；手动成功停止计划，手动失败不消耗或重启自动重试。 */
    fun nextRetryAt(config: DailyTaskConfig, runs: List<TaskRunRecord>, now: ZonedDateTime): Long? {
        if (!eligible(config, now) || !config.retryEnabled ||
            config.retryIntervalMinutes !in MIN_RETRY_INTERVAL..MAX_RETRY_INTERVAL ||
            config.maxRetries !in MIN_RETRIES..MAX_RETRIES
        ) return null
        val today = todayRuns(runs, now)
        if (today.any { it.outcome.completed }) return null
        val auto = today.filter { it.automatic }
        val last = auto.maxByOrNull { it.atMillis } ?: return null
        if (last.outcome != TaskOutcome.RETRYABLE_FAILURE || auto.size > config.maxRetries) return null
        val next = (last.finishedAtMillis ?: last.atMillis) + config.retryIntervalMinutes * 60_000L
        val end = now.toLocalDate().plusDays(1).atStartOfDay(now.zone).toInstant().toEpochMilli()
        return next.takeIf { it < end }
    }

    fun retryNumber(runs: List<TaskRunRecord>, now: ZonedDateTime): Int =
        todayRuns(runs, now).count { it.automatic }

    /** 只补当天；关闭补执行时初次执行限一小时内，已开始的重试链仍可完成。 */
    fun isDue(config: DailyTaskConfig, runs: List<TaskRunRecord>, now: ZonedDateTime): Boolean {
        if (!eligible(config, now)) return false
        val today = todayRuns(runs, now)
        if (today.any { it.outcome.completed }) return false
        if (today.any { it.automatic }) {
            return nextRetryAt(config, runs, now)?.let { it <= now.toInstant().toEpochMilli() } == true
        }
        val elapsed = now.hour * 60 + now.minute - config.minuteOfDay
        return config.catchUp || elapsed < SCHEDULE_WINDOW_MINUTES
    }
}
