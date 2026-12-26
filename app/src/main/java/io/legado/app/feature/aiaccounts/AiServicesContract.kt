package io.legado.app.feature.aiaccounts

import androidx.compose.runtime.Stable
import io.legado.app.domain.model.AiBalanceResult
import io.legado.app.domain.model.OpenAiAccountKind
import io.legado.app.domain.model.OpenAiSubscriptionUsage
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

@Stable
data class OpenAiAccountUi(
    val clientId: String,
    val label: String,
    val selected: Boolean,
    val needsReauthorization: Boolean,
    val kind: OpenAiAccountKind,
)

@Stable
data class AiServicesUiState(
    val accounts: ImmutableList<OpenAiAccountUi> = persistentListOf(),
    val usage: OpenAiSubscriptionUsage? = null,
    val usageError: String? = null,
    val agnesBaseUrl: String = "",
    val balances: ImmutableList<AiBalanceResult> = persistentListOf(),
    val balanceLoading: Boolean = false,
    val busy: Boolean = false,
)

sealed interface AiServicesIntent {
    data object Refresh : AiServicesIntent
    data class SignIn(val kind: OpenAiAccountKind) : AiServicesIntent
    data class SignOut(val clientId: String) : AiServicesIntent
    data class SelectAccount(val kind: OpenAiAccountKind, val clientId: String) : AiServicesIntent
    data object RefreshUsage : AiServicesIntent
    data object QueryBalances : AiServicesIntent
    data class SetAgnesRoute(val baseUrl: String) : AiServicesIntent
}

sealed interface AiServicesEffect {
    data class OpenBrowser(val url: String) : AiServicesEffect
    data class ShowMessage(val message: String) : AiServicesEffect
}
