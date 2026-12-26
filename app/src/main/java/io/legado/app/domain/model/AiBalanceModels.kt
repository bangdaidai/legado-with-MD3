package io.legado.app.domain.model

data class AiBalanceInfo(
    val name: String,
    val remaining: Double? = null,
    val total: Double? = null,
    val used: Double? = null,
    val unit: String? = null,
    val isValid: Boolean? = null,
    val invalidMessage: String? = null,
)

data class AiBalanceResult(
    val providerName: String,
    val items: List<AiBalanceInfo>,
)
