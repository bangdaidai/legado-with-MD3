package io.legado.app.feature.workbuddy

import androidx.compose.runtime.Stable
import io.legado.app.domain.model.WorkBuddyCheckIn
import io.legado.app.domain.model.WorkBuddyCheckInStatus
import io.legado.app.domain.model.WorkBuddyCredits
import io.legado.app.ui.config.ai.AiProviderModelEditorUi
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

@Stable
data class WorkBuddyAccountUi(
    val id: String,
    val label: String,
    val selected: Boolean,
    val needsReauthorization: Boolean,
)

@Stable
data class WorkBuddyModelUi(
    val modelProfileId: String,
    val modelName: String,
    val modelId: String,
    val contextWindow: Int,
    val maxOutputTokens: Int,
    val capabilities: Set<String>,
    val enabled: Boolean,
)

@Stable
data class WorkBuddyUiState(
    val accounts: ImmutableList<WorkBuddyAccountUi> = persistentListOf(),
    val credits: WorkBuddyCredits? = null,
    val creditsError: String? = null,
    val checkIn: WorkBuddyCheckIn? = null,
    val models: ImmutableList<WorkBuddyModelUi> = persistentListOf(),
    val editingModel: AiProviderModelEditorUi? = null,
    val signingIn: Boolean = false,
    val busy: Boolean = false,
    val statusMessage: String? = null,
) {
    val canClaim: Boolean
        get() = checkIn?.status == WorkBuddyCheckInStatus.AVAILABLE && !busy && !signingIn
}

sealed interface WorkBuddyIntent {
    data object Refresh : WorkBuddyIntent
    data object SignIn : WorkBuddyIntent
    data class Reauthorize(val accountId: String) : WorkBuddyIntent
    data class SignOut(val accountId: String) : WorkBuddyIntent
    data class SelectAccount(val accountId: String) : WorkBuddyIntent
    data class RefreshCredits(val accountId: String) : WorkBuddyIntent
    data class ClaimCredits(val accountId: String) : WorkBuddyIntent
    data object RefreshModels : WorkBuddyIntent
    data class ToggleModel(val modelProfileId: String, val enabled: Boolean) : WorkBuddyIntent
}

sealed interface WorkBuddyEffect {
    data class OpenBrowser(val url: String) : WorkBuddyEffect
    data class ShowError(val message: String) : WorkBuddyEffect
    data class ShowSuccess(@androidx.annotation.StringRes val messageRes: Int, val arg: String? = null) : WorkBuddyEffect
}
