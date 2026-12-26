package io.legado.app.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AiProviderCatalogTest {
    @Test
    fun agnesHasTwoInternationalRoutes() {
        assertEquals(2, AgnesRoutes.routes.size)
        assertEquals(AgnesRoutes.PRIMARY, AgnesRoutes.routes.first().baseUrl)
        assertEquals(AgnesRoutes.BACKUP, AgnesRoutes.routes.last().baseUrl)
    }

    @Test
    fun builtInPresetsCoverAllUpstreamTextProviders() {
        val ids = AiProviderPresets.items.map { it.id }.toSet()
        listOf(
            "openai_chat", "openai_responses", "chatgpt_subscription", "codex_subscription",
            "workbuddy", "opencode_go", "gemini", "agnes", "anthropic", "deepseek",
            "siliconflow", "openrouter", "xiaomi_mimo", "sensenova", "aliyun_bailian",
            "volcengine", "moonshot", "zhipu",
        ).forEach { assertTrue("Missing preset $it", it in ids) }
    }

    @Test
    fun openCodeSessionRoutingUsesProviderIdentity() {
        assertTrue(
            AiProviderCatalog.requiresOpenCodeSession(
                AiProviderConfig("opencode_go", "OpenCode Go", AiProtocol.OPENAI_CHAT_COMPLETIONS,
                    "https://opencode.ai/zen/go/v1", ""),
            )
        )
        assertFalse(
            AiProviderCatalog.requiresOpenCodeSession(
                AiProviderConfig("openai", "OpenAI", AiProtocol.OPENAI_CHAT_COMPLETIONS,
                    "https://api.openai.com/v1", ""),
            )
        )
    }
}
