package io.legado.app.domain.gateway

import io.legado.app.domain.model.AiBalanceResult

/** 查询各服务商账户余额；不持久化 apiKey 或余额快照。 */
interface AiBalanceGateway {
    suspend fun query(
        providerName: String,
        baseUrl: String,
        apiKey: String,
        customBalanceUrl: String? = null,
        customBalanceJsonPath: String? = null,
    ): AiBalanceResult
}
