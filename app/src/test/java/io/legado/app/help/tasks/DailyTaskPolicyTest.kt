package io.legado.app.help.tasks

import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

class DailyTaskPolicyTest {
    private val zone = ZoneId.of("Asia/Shanghai")

    private fun now(hour: Int, minute: Int = 0, day: Int = 24): ZonedDateTime =
        LocalDate.of(2026, 12, day).atTime(LocalTime.of(hour, minute)).atZone(zone)

    private val enabled = DailyTaskConfig(enabled = true, minuteOfDay = 8 * 60)

    private fun run(
        at: ZonedDateTime,
        outcome: TaskOutcome,
        automatic: Boolean = true,
        finishedAtMillis: Long? = null,
    ): TaskRunRecord = TaskRunRecord(
        atMillis = at.toInstant().toEpochMilli(),
        day = at.toLocalDate().toString(),
        automatic = automatic,
        outcome = outcome,
        finishedAtMillis = finishedAtMillis,
    )

    @Test
    fun enablingAfterScheduledTimeDoesNotRetroactivelyCatchUp() {
        val planned = DailyTaskPolicy.applyConfiguration(
            DailyTaskConfig(), enabled, now(9),
        )
        assertFalse(DailyTaskPolicy.isDue(planned, emptyList(), now(10)))
        assertFalse(DailyTaskPolicy.isDue(planned, emptyList(), now(7, 59, day = 25)))
        assertTrue(DailyTaskPolicy.isDue(planned, emptyList(), now(8, day = 25)))
    }

    @Test
    fun enablingBeforeScheduledTimeAllowsSameDayCatchUp() {
        val planned = DailyTaskPolicy.applyConfiguration(
            DailyTaskConfig(), enabled, now(7),
        )
        assertTrue(DailyTaskPolicy.isDue(planned, emptyList(), now(8)))
        assertTrue(DailyTaskPolicy.isDue(planned, emptyList(), now(12)))
    }

    @Test
    fun catchUpOffOnlyAllowsOneHourInitialWindow() {
        val config = enabled.copy(catchUp = false)
        assertTrue(DailyTaskPolicy.isDue(config, emptyList(), now(8, 30)))
        assertFalse(DailyTaskPolicy.isDue(config, emptyList(), now(9, 1)))
    }

    @Test
    fun successSuppressesAutomaticButManualIsIndependent() {
        val record = run(now(8), TaskOutcome.SUCCESS)
        assertFalse(DailyTaskPolicy.isDue(enabled, listOf(record), now(9)))
        assertFalse(DailyTaskPolicy.isDue(enabled, listOf(record), now(8, day = 25)))
        assertTrue(DailyTaskPolicy.canRunManually(available = true, running = false))
        assertFalse(DailyTaskPolicy.canRunManually(available = false, running = false))
        assertFalse(DailyTaskPolicy.canRunManually(available = true, running = true))
    }

    @Test
    fun retryIsBoundedSpacedAndDoesNotCrossMidnight() {
        val first = run(now(8), TaskOutcome.RETRYABLE_FAILURE)
        assertFalse(DailyTaskPolicy.isDue(enabled, listOf(first), now(8).plusSeconds(59)))
        assertEquals(
            now(8, 1).toInstant().toEpochMilli(),
            DailyTaskPolicy.nextRetryAt(enabled, listOf(first), now(8)),
        )
        assertTrue(DailyTaskPolicy.isDue(enabled, listOf(first), now(8, 1)))
        val exhausted = listOf(first) + (1..3).map { run(now(8, it), TaskOutcome.RETRYABLE_FAILURE) }
        assertNull(DailyTaskPolicy.nextRetryAt(enabled, exhausted, now(10)))
        assertNull(
            DailyTaskPolicy.nextRetryAt(
                enabled,
                listOf(run(now(23, 59), TaskOutcome.RETRYABLE_FAILURE)),
                now(23, 59),
            )
        )
    }

    @Test
    fun manualFailureDoesNotConsumeAutomaticRetryBudget() {
        val manual = run(now(8), TaskOutcome.RETRYABLE_FAILURE, automatic = false)
        assertNull(DailyTaskPolicy.nextRetryAt(enabled, listOf(manual), now(8)))
        assertTrue(DailyTaskPolicy.isDue(enabled, listOf(manual), now(8)))
    }

    @Test
    fun legacyOutcomesAndConfigsRetainMeaning() {
        val gson = Gson()
        val completed = gson.fromJson(
            """{"atMillis":1,"day":"2026-12-24","automatic":true,"outcome":"already_completed"}""",
            TaskRunRecord::class.java,
        )
        assertEquals(TaskOutcome.SUCCESS, completed.outcome)
        val config = gson.fromJson(
            """{"enabled":true,"minuteOfDay":480}""",
            DailyTaskConfig::class.java,
        )
        assertTrue(config.retryEnabled)
        assertTrue(DailyTaskPolicy.isDue(config, emptyList(), now(8)))
    }

    @Test
    fun deviceTimeZoneChangeRetainsLocalDateEligibility() {
        val planned = DailyTaskPolicy.applyConfiguration(
            DailyTaskConfig(), enabled, now(9),
        )
        val zoneWest = ZoneId.of("America/Los_Angeles")
        val localBefore = now(7, 59).withZoneSameLocal(zoneWest)
        val localDue = now(8, day = 25).withZoneSameLocal(zoneWest)
        assertFalse(DailyTaskPolicy.isDue(planned, emptyList(), localBefore))
        assertTrue(DailyTaskPolicy.isDue(planned, emptyList(), localDue))
    }
}
