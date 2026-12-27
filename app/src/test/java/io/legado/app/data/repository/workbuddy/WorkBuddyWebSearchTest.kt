package io.legado.app.data.repository.workbuddy

import com.google.gson.JsonParser
import io.legado.app.domain.model.WorkBuddyCredentials
import io.legado.app.domain.model.WorkBuddyException
import io.legado.app.domain.model.WorkBuddyFailureKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class WorkBuddyWebSearchTest {

    @Test
    fun parsesHitsAndDropsEntriesWithoutUrl() {
        val root = JsonParser.parseString(
            """{
              "code":0,
              "msg":"",
              "results":[
                {"title":" Title ","url":"https://a.example","snippet":" first snippet "},
                {"title":null,"url":"https://b.example","snippet":null},
                {"title":"no url","url":"  ","snippet":"x"}
              ],
              "total_results":3,
              "response_time_ms":616,
              "provider":"1"
            }""".trimIndent()
        ).asJsonObject

        val hits = parseWorkBuddyWebSearch(root)

        assertEquals(2, hits.size)
        assertEquals("Title", hits[0].title)
        assertEquals("https://a.example", hits[0].url)
        assertEquals("first snippet", hits[0].snippet)
        assertEquals("https://b.example", hits[1].title)
        assertEquals("", hits[1].snippet)
    }

    @Test
    fun quotaExhaustedCarriesBusinessCode() {
        val root = JsonParser.parseString(
            """{"code":15001,"msg":"quota_web_search"}"""
        ).asJsonObject
        try {
            parseWorkBuddyWebSearch(root)
            fail("Expected WorkBuddyException")
        } catch (error: WorkBuddyException) {
            assertEquals(WorkBuddyFailureKind.PERMANENT, error.kind)
            assertEquals(15001, error.providerCode)
            assertTrue(error.message.orEmpty().contains("额度"))
        }
    }

    @Test
    fun missingResultsIsEmptyNotFailure() {
        val root = JsonParser.parseString("""{"code":0,"msg":""}""").asJsonObject
        assertTrue(parseWorkBuddyWebSearch(root).isEmpty())
    }

    @Test
    fun searchBaseFollowsAccountRealm() {
        assertEquals(
            "https://www.workbuddy.cn",
            WorkBuddyCredentials("token", domain = "copilot.tencent.com").webSearchBaseUrl(),
        )
        assertEquals(
            "https://www.workbuddy.ai",
            WorkBuddyCredentials("token", domain = "www.workbuddy.ai").webSearchBaseUrl(),
        )
    }
}
