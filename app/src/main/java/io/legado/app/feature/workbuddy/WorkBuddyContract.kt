package io.legado.app.feature.workbuddy

import androidx.compose.runtime.Stable
import io.legado.app.domain.model.WorkBuddyCheckIn
import io.legado.app.domain.model.WorkBuddyCheckInStatus
import io.legado.app.domain.model.WorkBuddyCredits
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
data class WorkBuddyUiState(
    val accounts: ImmutableList<WorkBuddyAccountUi> = persistentListOf(),
    val credits: WorkBuddyCredits? = null,
    val creditsError: String? = null,
    val checkIn: WorkBuddyCheckIn? = null,
    val modelCount: Int = 0,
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
}

sealed interface WorkBuddyEffect {
    data class OpenBrowser(val url: String) : WorkBuddyEffect
    data class ShowError(val message: String) : WorkBuddyEffect
    data class ShowSuccess(@androidx.annotation.StringRes val messageRes: Int, val arg: String? = null) : WorkBuddyEffect
}
