package io.legado.app.help.ai

import io.legado.app.R
import io.legado.app.data.repository.workbuddy.workBuddyAccountLabels
import io.legado.app.domain.gateway.WorkBuddyGateway
import io.legado.app.domain.model.WorkBuddyCheckInStatus
import io.legado.app.domain.model.WorkBuddyException
import io.legado.app.domain.model.WorkBuddyFailureKind
import io.legado.app.help.tasks.ScheduledTaskCategory
import io.legado.app.help.tasks.ScheduledTaskDefinition
import io.legado.app.help.tasks.ScheduledTaskSource
import io.legado.app.help.tasks.TaskOutcome
import io.legado.app.help.tasks.TaskResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.IOException

/**
 * 复用现有个人账号签到接口和互斥锁，绝不持久化 token 或绕过授权。
 * 每个已登录个人账号注册独立任务，任务授权绑定注册时的账号而非当前选中账号。
 */
class WorkBuddyScheduledTasks(
    private val gatewayProvider: () -> WorkBuddyGateway,
) : ScheduledTaskSource {

    private val gateway get() = gatewayProvider()

    data class CreditChange(val accountId: String, val revision: Long)

    private val _creditChange = MutableStateFlow<CreditChange?>(null)
    val creditChange = _creditChange.asStateFlow()

    private fun invalidateCredits(accountId: String) {
        _creditChange.value = CreditChange(accountId, (_creditChange.value?.revision ?: 0L) + 1)
    }

    override fun tasks(): List<ScheduledTaskDefinition> {
        val accounts = gateway.accounts().filter { it.isPersonal }
        val labels = workBuddyAccountLabels(accounts, "WorkBuddy")
        return if (accounts.isEmpty()) listOf(definition(null, null)) else accounts.map {
            definition(it.id, labels[it.id])
        }
    }

    private fun definition(accountId: String?, label: String?): ScheduledTaskDefinition =
        ScheduledTaskDefinition(
            id = "workbuddy.daily." + (accountId ?: "unconfigured"),
            category = ScheduledTaskCategory.AI_PROVIDER,
            title = "WorkBuddy",
            actionRes = R.string.scheduled_task_claim_credits,
            available = accountId != null && gateway.accounts()
                .firstOrNull { it.id == accountId }?.reauthorizationRequired == false,
            execute = { claim(accountId) },
            setupHintRes = R.string.workbuddy_sign_in_required,
            defaultMinuteOfDay = 10,
            scopeLabel = label,
        )

    private suspend fun claim(id: String?): TaskResult {
        val account = id?.let { gateway.accounts().firstOrNull { entry -> entry.id == it } }
        if (id == null || account == null || !account.isPersonal || account.reauthorizationRequired) {
            return TaskResult(TaskOutcome.FAILURE)
        }
        return try {
            val result = gateway.claimDailyCredits(id)
            invalidateCredits(id)
            when (result.checkIn.status) {
                WorkBuddyCheckInStatus.CLAIMED -> TaskResult(TaskOutcome.SUCCESS)
                WorkBuddyCheckInStatus.UNAVAILABLE, WorkBuddyCheckInStatus.AVAILABLE ->
                    TaskResult(TaskOutcome.FAILURE)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: WorkBuddyException) {
            val outcome = when (error.kind) {
                WorkBuddyFailureKind.AUTH_REQUIRED -> TaskOutcome.FAILURE
                WorkBuddyFailureKind.RETRYABLE -> TaskOutcome.RETRYABLE_FAILURE
                WorkBuddyFailureKind.PERMANENT ->
                    if (error.status == 401 || error.status == 403) TaskOutcome.FAILURE
                    else TaskOutcome.RETRYABLE_FAILURE
            }
            TaskResult(outcome)
        } catch (_: IOException) {
            // 响应丢失不证明 POST 未发生，下一次任务先查服务端签到状态。
            TaskResult(TaskOutcome.RETRYABLE_FAILURE)
        }
    }
}
