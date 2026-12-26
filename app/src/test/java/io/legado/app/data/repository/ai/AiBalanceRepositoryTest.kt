package io.legado.app.data.repository.ai

import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AiBalanceRepositoryTest {
    @Test
    fun parsesSimpleAndSubtractingJsonPaths() {
        val json = JsonParser.parseString(
            """{"data":{"total_credits":12.5,"total_usage":4.25,"balance_infos":[{"value":7}]}}"""
        )
        assertEquals(12.5, json.balanceAmountByPath("data.total_credits"))
        assertEquals(8.25, json.balanceAmountByPath("data.total_credits - data.total_usage")!!, 0.0001)
        assertEquals(7.0, json.balanceAmountByPath("data.balance_infos[0].value"))
        assertNull(json.balanceAmountByPath("data.missing"))
    }

    @Test
    fun rejectsPartialSubtraction() {
        val json = JsonParser.parseString("""{"a":10}""")
        assertNull(json.balanceAmountByPath("a - b"))
    }
}
