package io.legado.app.domain.model

/** 内置服务商目录参数：Agnes 双线路与 OpenCode Go 会话路由。 */
object AgnesRoutes {
    const val PRIMARY = "https://apihub.agnes-ai.com/v1"
    const val BACKUP = "https://apihub.agnes-ai.cn/v1"

    val routes = listOf(
        AgnesRoute("国际主线路", PRIMARY),
        AgnesRoute("国际备用线路", BACKUP),
    )
}

data class AgnesRoute(val label: String, val baseUrl: String)

object AiProviderCatalog {
    const val CHATGPT_PROVIDER_ID = "chatgpt_subscription"
    const val CODEX_PROVIDER_ID = "codex_subscription"
    const val AGNES_PROVIDER_ID = "agnes"

    fun requiresOpenCodeSession(provider: AiProviderConfig): Boolean =
        "opencode" in "${provider.id} ${provider.name} ${provider.baseUrl}".lowercase()
}
