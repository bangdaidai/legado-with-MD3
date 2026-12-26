package io.legado.app.help.tasks

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.net.ConnectivityManager
import android.os.PersistableBundle
import android.os.SystemClock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.koin.core.context.GlobalContext
import java.time.ZonedDateTime
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 一个持久化系统任务驱动所有注册项；无开启且可用任务时取消，不保活进程。
 * 不使用精确闹钟权限、常驻服务或额外后台权限。
 */
class ScheduledTasks(
    context: Context,
    private val source: ScheduledTaskSource,
    private val store: ScheduledTaskStore = ScheduledTaskStore(context),
) : ScheduledTaskCoordinator {

    private val appCtx = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()
    private val manualRequested = AtomicBoolean(false)
    private val retryJobActive = AtomicBoolean(false)
    private val running = mutableSetOf<String>()

    @Volatile private var foreground = false
    private var foregroundRetry: Job? = null
    private var foregroundRetryAt: Long? = null
    private var lastForeground = -60_000L

    private val _rows = MutableStateFlow<List<ScheduledTaskRow>>(emptyList())
    override val rows = _rows.asStateFlow()
    private val _error = MutableStateFlow(false)
    override val error = _error.asStateFlow()
    private val _jobRegistered = MutableStateFlow<Boolean?>(null)
    override val jobRegistered = _jobRegistered.asStateFlow()

    private fun definitions(): List<ScheduledTaskDefinition> =
        source.tasks().distinctBy { it.id }

    private fun snapshot(): List<ScheduledTaskRow> {
        val all = store.all()
        return definitions().map { task ->
            ScheduledTaskRow(
                task,
                all[task.id] ?: TaskSavedState.initial(task.defaultMinuteOfDay),
                task.id in running,
            )
        }
    }

    private fun publish(): List<ScheduledTaskRow> = snapshot().also { _rows.value = it }

    private fun reconcile(rows: List<ScheduledTaskRow>) {
        val scheduler = appCtx.getSystemService(Context.JOB_SCHEDULER_SERVICE) as JobScheduler
        store.disableAbsent(rows.mapTo(mutableSetOf()) { it.definition.id })
        val active = rows.any { it.saved.config.enabled && it.definition.available }
        if (!active) {
            scheduler.cancel(JOB_ID)
            _jobRegistered.value = false
        } else {
            val registered = scheduler.allPendingJobs.any { it.id == JOB_ID }
            _jobRegistered.value = registered
            if (!registered) {
                val info = JobInfo.Builder(JOB_ID, ComponentName(appCtx, ScheduledTaskJobService::class.java))
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setPersisted(true)
                    .setPeriodic(INTERVAL)
                    .build()
                check(scheduler.schedule(info) == JobScheduler.RESULT_SUCCESS)
                _jobRegistered.value = true
            }
        }
        reconcileRetry(scheduler, rows.mapNotNull { it.nextRetryAt }.minOrNull())
    }

    /** 只注册最早的一次重试；不把周期任务改成每分钟轮询，不替换正在执行的系统 Job。 */
    private fun reconcileRetry(scheduler: JobScheduler, at: Long?) {
        if (!retryJobActive.get()) {
            val pending = scheduler.allPendingJobs.firstOrNull { it.id == RETRY_JOB_ID }
            if (at == null) {
                if (pending != null) scheduler.cancel(RETRY_JOB_ID)
            } else if (pending?.extras?.getLong(RETRY_AT_KEY, -1L) != at) {
                val info = JobInfo.Builder(RETRY_JOB_ID, ComponentName(appCtx, ScheduledTaskJobService::class.java))
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setPersisted(true)
                    .setMinimumLatency((at - System.currentTimeMillis()).coerceAtLeast(0L))
                    .setExtras(PersistableBundle().apply { putLong(RETRY_AT_KEY, at) })
                    .build()
                check(scheduler.schedule(info) == JobScheduler.RESULT_SUCCESS)
            }
        }
        val foregroundAt = at.takeIf { foreground }
        if (foregroundRetryAt == foregroundAt && foregroundRetry?.isActive == true) return
        foregroundRetry?.cancel()
        foregroundRetry = null
        foregroundRetryAt = foregroundAt
        if (foregroundAt != null) {
            // 已到期但没有网络时退避，避免前台循环空转。
            val wait = (foregroundAt - System.currentTimeMillis()).let { if (it <= 0) 30_000L else it }
            foregroundRetry = scope.launch {
                delay(wait)
                mutex.withLock {
                    foregroundRetry = null
                    foregroundRetryAt = null
                }
                if (foreground) launchAction { runDue(TaskTrigger.FOREGROUND) }
            }
        }
    }

    override fun setRetryJobActive(active: Boolean) {
        retryJobActive.set(active)
        if (!active) refresh()
    }

    private fun launchAction(block: suspend () -> Unit) {
        scope.launch {
            try {
                block()
                _error.value = false
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _error.value = true
            }
        }
    }

    override fun refresh() = launchAction { mutex.withLock { reconcile(publish()) } }

    @Synchronized
    override fun onForeground() {
        val now = SystemClock.elapsedRealtime()
        val wasForeground = foreground
        foreground = true
        if (wasForeground && now - lastForeground < 60_000L) return
        lastForeground = now
        launchAction { runDue(TaskTrigger.FOREGROUND) }
    }

    override fun onBackground() {
        foreground = false
        refresh()
    }

    override fun configure(id: String, change: (DailyTaskConfig) -> DailyTaskConfig) = launchAction {
        mutex.withLock {
            val row = snapshot().firstOrNull { it.definition.id == id } ?: return@withLock
            val updated = DailyTaskPolicy.applyConfiguration(
                row.saved.config, change(row.saved.config), ZonedDateTime.now(),
            )
            if (updated.enabled && !row.definition.available) return@withLock
            store.update(id) { it.copy(config = updated) }
            reconcile(publish())
        }
        runDue(TaskTrigger.CONFIGURATION)
    }

    /** 合并执行中的重复点击；只约束并发，不把历史成功当作拒绝手动执行的条件。 */
    private fun launchManual(block: suspend () -> Unit) {
        if (!manualRequested.compareAndSet(false, true)) return
        launchAction {
            try {
                mutex.withLock { block(); reconcile(publish()) }
            } finally {
                manualRequested.set(false)
            }
        }
    }

    override fun runNow(id: String) = launchManual { execute(id, TaskTrigger.MANUAL) }

    override fun runAll() = launchManual {
        snapshot().filter { it.saved.config.enabled && it.canRunManually }
            .forEach { execute(it.definition.id, TaskTrigger.MANUAL) }
    }

    override suspend fun runDue(trigger: TaskTrigger) {
        require(trigger.automatic)
        mutex.withLock {
            if (store.all().values.none { it.config.enabled }) {
                reconcile(emptyList())
                return@withLock
            }
            val rows = publish()
            reconcile(rows)
            val network = appCtx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            @Suppress("DEPRECATION")
            if (network.activeNetworkInfo?.isConnected != true) return@withLock
            rows.forEach {
                val now = ZonedDateTime.now()
                if (it.definition.available && DailyTaskPolicy.isDue(it.saved.config, it.saved.runs, now)) {
                    execute(it.definition.id, trigger)
                }
            }
            reconcile(publish())
        }
    }

    private suspend fun execute(id: String, trigger: TaskTrigger) {
        val automatic = trigger.automatic
        val row = snapshot().firstOrNull { it.definition.id == id } ?: return
        val def = row.definition
        if (!row.canRunManually) return
        val now = ZonedDateTime.now()
        if (automatic && !DailyTaskPolicy.isDue(row.saved.config, row.saved.runs, now)) return
        // 先写入中断占位，进程被杀也有尝试次数上限；重复调用由业务服务端状态保护。
        val retryNumber = if (automatic) DailyTaskPolicy.retryNumber(row.saved.runs, now) else 0
        val pending = TaskRunRecord(
            now.toInstant().toEpochMilli(),
            now.toLocalDate().toString(),
            automatic,
            TaskOutcome.RETRYABLE_FAILURE,
            trigger,
            retryNumber,
        )
        store.update(id) { it.copy(config = row.saved.config, runs = (listOf(pending) + it.runs).take(60)) }
        running.add(id)
        try {
            publish()
            val result = try {
                def.execute()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                TaskResult(TaskOutcome.FAILURE)
            }
            store.update(id) {
                it.copy(
                    runs = listOf(
                        pending.copy(outcome = result.outcome, finishedAtMillis = System.currentTimeMillis()),
                    ) + it.runs.drop(1),
                )
            }
        } finally {
            running.remove(id)
            publish()
        }
    }

    companion object {
        private const val JOB_ID = 0x4e4754
        internal const val RETRY_JOB_ID = 0x4e4755
        private const val RETRY_AT_KEY = "retryAt"
        private const val INTERVAL = 30 * 60 * 1000L
    }
}

/** Android 自行在可用网络及后台配额允许时唤醒；不申请精确闹钟权限。 */
class ScheduledTaskJobService : JobService() {
    private val work = mutableMapOf<Int, Job>()

    override fun onStartJob(params: JobParameters): Boolean {
        val coordinator = runCatching { GlobalContext.get().get<ScheduledTaskCoordinator>() }.getOrNull()
            ?: return false
        val retry = params.jobId == ScheduledTasks.RETRY_JOB_ID
        if (retry) coordinator.setRetryJobActive(true)
        work[params.jobId] = CoroutineScope(Dispatchers.Main.immediate).launch {
            var reschedule = false
            try {
                kotlinx.coroutines.withContext(Dispatchers.IO) { coordinator.runDue(TaskTrigger.SYSTEM) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                reschedule = true
            }
            work.remove(params.jobId)
            jobFinished(params, reschedule)
            if (retry) coordinator.setRetryJobActive(false)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        work.remove(params.jobId)?.cancel()
        val coordinator = runCatching { GlobalContext.get().get<ScheduledTaskCoordinator>() }.getOrNull()
        if (params.jobId == ScheduledTasks.RETRY_JOB_ID) coordinator?.setRetryJobActive(false)
        else coordinator?.refresh()
        return true
    }
}
