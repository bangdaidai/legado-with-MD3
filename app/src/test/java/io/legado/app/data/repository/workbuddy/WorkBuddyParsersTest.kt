package io.legado.app.data.repository.workbuddy

import com.google.gson.JsonParser
import io.legado.app.domain.model.WorkBuddyCheckInStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkBuddyParsersTest {

    @Test
    fun parsesCliOfferedChatModelsAndSkipsDisabledOrNonChat() {
        val json = JsonParser.parseString(
            """{
              "code":0,
              "data":{
                "agents":[{"name":"cli","models":["hy4-flash","img-1","nes-completion"]}],
                "models":[
                  {"id":"hy4-flash","name":"Hy4 Flash","vendor":"Tencent","maxInputTokens":128000,
                   "maxOutputTokens":8192,"supportsReasoning":"true","credits":"x0.50 credits"},
                  {"id":"img-1","name":"Image","tags":["text-to-image"],"maxOutputTokens":4096},
                  {"id":"nes-completion","name":"Completion","maxOutputTokens":4096}
                ]
              }
            }""".trimIndent()
        ).asJsonObject.workBuddyData()
        val models = parseWorkBuddyModels(json)
        assertEquals(1, models.size)
        assertEquals("hy4-flash", models.single().id)
        assertTrue(models.single().supportsReasoning)
        assertEquals("0.50", models.single().creditMultiplier)
        assertEquals(8192, models.single().maxOutputTokens)
    }

    @Test
    fun parsesCreditsAndCheckInStatus() {
        val credits = parseWorkBuddyCredits(
            JsonParser.parseString(
                """{"Response":{"Data":{"TotalCount":1,"Accounts":[
                    {"CycleCapacitySize":1000,"CycleCapacityRemain":750,"CycleCapacityUsed":200}
                ]}}}"""
            ).asJsonObject
        )
        assertEquals(750L, credits.remaining)
        assertEquals(1000L, credits.total)

        val claimed = parseWorkBuddyCheckIn(
            JsonParser.parseString("""{"active":true,"today_checked_in":true,"daily_credit":100}""").asJsonObject
        )
        assertEquals(WorkBuddyCheckInStatus.CLAIMED, claimed.status)
        assertEquals(100L, claimed.dailyCredits)

        val available = parseWorkBuddyCheckIn(
            JsonParser.parseString("""{"active":true,"today_checked_in":false,"today_credit":100}""").asJsonObject
        )
        assertEquals(WorkBuddyCheckInStatus.AVAILABLE, available.status)

        val inactive = parseWorkBuddyCheckIn(
            JsonParser.parseString("""{"active":false}""").asJsonObject
        )
        assertEquals(WorkBuddyCheckInStatus.UNAVAILABLE, inactive.status)
    }

    @Test
    fun rejectsUntrustedAuthHosts() {
        assertTrue(isWorkBuddyHost("copilot.tencent.com"))
        assertTrue(isWorkBuddyHost("workbuddy.cn"))
        assertFalse(isWorkBuddyHost("evil.example.com"))
    }
}
