package io.legado.app.ui.ai

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.legado.app.ui.widget.components.modalBottomSheet.AppModalBottomSheet
import io.legado.app.ui.widget.components.modalBottomSheet.SheetAction
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

/** Shared shell for AI task results that need loading, error, and user confirmation content. */
@Composable
fun AiTaskResultSheet(
    show: Boolean,
    title: String,
    onDismissRequest: () -> Unit,
    startSheetAction: SheetAction? = null,
    endSheetAction: SheetAction? = null,
    startSheetActions: ImmutableList<SheetAction> = persistentListOf(),
    endSheetActions: ImmutableList<SheetAction> = persistentListOf(),
    content: @Composable ColumnScope.() -> Unit,
) {
    AppModalBottomSheet(
        show = show,
        onDismissRequest = onDismissRequest,
        title = title,
        startSheetAction = startSheetAction,
        endSheetAction = endSheetAction,
        startSheetActions = startSheetActions,
        endSheetActions = endSheetActions,
        content = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 560.dp)
                    .verticalScroll(rememberScrollState()),
                content = content,
            )
        },
    )
}
