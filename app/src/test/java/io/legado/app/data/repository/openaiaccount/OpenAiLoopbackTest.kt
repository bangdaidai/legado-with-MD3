package io.legado.app.data.repository.openaiaccount

import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenAiLoopbackTest {
    @Test
    fun buildsChatGptAndCodexAuthorizeUrlsWithPkce() {
        val attempt = OpenAiAuthorization.create()
        val chatGptUrl = attempt.chatGptUrl(
            hostId = "urn:uuid:host",
            redirect = "http://127.0.0.1:8080/auth/callback",
            clientId = null,
            email = "reader@example.com",
            planConsent = true,
        )
        assertEquals("auth.openai.com", chatGptUrl.host)
        assertEquals("S256", chatGptUrl.queryParameter("code_challenge_method"))
        assertTrue(chatGptUrl.queryParameter("code_challenge")!!.isNotBlank())
        assertEquals("consent", chatGptUrl.queryParameter("prompt"))
        assertTrue(chatGptUrl.queryParameter("scope")!!.contains("chatgpt.tokens.use.direct"))

        val codexUrl = attempt.codexUrl("http://localhost:1455/auth/callback", null)
        assertEquals(CODEX_CLIENT_ID, codexUrl.queryParameter("client_id"))
        assertEquals("true", codexUrl.queryParameter("codex_cli_simplified_flow"))
    }

    @Test
    fun callbackValidatesStateAndRejectsDuplicates() {
        val state = "state-123"
        val valid = "http://127.0.0.1:8080/auth/callback?state=$state&code=abc&client_id=app_1".toHttpUrl()
        val parsed = readOpenAiCallback(valid, state) as OpenAiCallback.Code
        assertEquals("abc", parsed.value)
        assertEquals("app_1", parsed.clientId)

        val wrongState = "http://127.0.0.1:8080/auth/callback?state=other&code=abc".toHttpUrl()
        assertNull(readOpenAiCallback(wrongState, state))

        val duplicate = "http://127.0.0.1:8080/auth/callback?state=$state&code=1&code=2".toHttpUrl()
        assertNull(readOpenAiCallback(duplicate, state))

        val denied = "http://127.0.0.1:8080/auth/callback?state=$state&error=access_denied".toHttpUrl()
        assertEquals(true, (readOpenAiCallback(denied, state) as OpenAiCallback.Rejected).denied)
    }
}
