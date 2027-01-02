package io.legado.app.ui.widget.components.log

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.legado.app.R
import io.legado.app.help.http.NetworkLog
import io.legado.app.ui.theme.LegadoTheme
import io.legado.app.ui.widget.components.EmptyMessage
import io.legado.app.ui.widget.components.modalBottomSheet.AppModalBottomSheet
import io.legado.app.ui.widget.components.modalBottomSheet.SheetAction
import io.legado.app.ui.widget.components.text.AppText
import io.legado.app.utils.LogUtils
import io.legado.app.utils.share
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.delay
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NetworkLogSheet(
    show: Boolean,
    onDismissRequest: () -> Unit,
) {
    val context = LocalContext.current
    val exportTitle = stringResource(R.string.network_log_export)
    var logs by remember { mutableStateOf(emptyList<NetworkLog.Entry>()) }
    var showDetail by remember { mutableStateOf<NetworkLog.Entry?>(null) }

    LaunchedEffect(show) {
        if (show) {
            while (true) {
                logs = NetworkLog.logs
                delay(1000)
            }
        }
    }

    AppModalBottomSheet(
        show = show,
        onDismissRequest = onDismissRequest,
        title = stringResource(R.string.network_request_log),
        endSheetActions = persistentListOf(
            SheetAction(
                onClick = {
                    val text = logs.joinToString("\n\n") { it.detail }
                    if (text.isNotEmpty()) context.share(text, exportTitle)
                },
                icon = Icons.Default.Share,
                contentDescription = stringResource(R.string.export),
                enabled = logs.isNotEmpty(),
            ),
            SheetAction(
                onClick = {
                    NetworkLog.clear()
                    logs = emptyList()
                },
                icon = Icons.Default.DeleteSweep,
                contentDescription = stringResource(R.string.clear),
                enabled = logs.isNotEmpty(),
            ),
        ),
    ) {
        if (logs.isEmpty()) {
            EmptyMessage(modifier = Modifier.fillMaxWidth(), message = stringResource(R.string.no_logs))
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(bottom = 16.dp),
            ) {
                items(logs, key = { it.id }) { item ->
                    NetworkLogItem(item) { showDetail = item }
                }
            }
        }
    }

    LogDetailSheet(
        show = showDetail != null,
        title = stringResource(R.string.network_log_detail),
        content = showDetail?.detail.orEmpty(),
        onDismissRequest = { showDetail = null },
    )
}

@Composable
private fun NetworkLogItem(
    item: NetworkLog.Entry,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(16.dp)
    ) {
        AppText(
            text = buildString {
                append(LogUtils.logTimeFormat.format(Date(item.time)))
                append("  ").append(item.type).append(' ').append(item.method)
                item.statusCode?.let { append("  ").append(it) }
                item.tookMs?.let { append("  ").append(it).append("ms") }
            },
            style = LegadoTheme.typography.labelMedium,
            color = LegadoTheme.colorScheme.outline,
        )
        AppText(
            text = item.url,
            style = LegadoTheme.typography.bodyMedium,
            color = LegadoTheme.colorScheme.onSurface,
            maxLines = 2,
            modifier = Modifier.padding(top = 4.dp),
        )
        AppText(
            text = buildString {
                append(item.source)
                item.error?.lineSequence()?.firstOrNull()?.let { append("  ·  ").append(it) }
            },
            style = LegadoTheme.typography.labelSmall,
            color = if (item.error != null) LegadoTheme.colorScheme.error else LegadoTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            modifier = Modifier.padding(top = 2.dp),
        )
    }
}
