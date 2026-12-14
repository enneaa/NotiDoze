package com.notidoze.app.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.notidoze.app.NotiDozeApp
import com.notidoze.app.R
import com.notidoze.app.data.NotificationEntity
import com.notidoze.app.data.STATUS_NAPPING
import com.notidoze.app.data.STATUS_PASSED
import com.notidoze.app.data.STATUS_RELEASED
import com.notidoze.app.release.ReleaseManager
import com.notidoze.app.util.AppUtils
import com.notidoze.app.util.CsvExporter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val HISTORY_TAB_ALL = 0
private const val HISTORY_TAB_NAPPING = 1
private const val HISTORY_TAB_PASSED = 2
private const val HISTORY_TAB_RELEASED = 3

/**
 * 历史页：状态 tab + 搜索 + 多选批量操作 + CSV 导出。
 * 数据复用 recentFlow / passedFlow / releasedFlow / deleteByStatus。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryView(onBack: () -> Unit) {
    val context = LocalContext.current
    val container = (context.applicationContext as NotiDozeApp).container
    val dao = container.database.digestDao()
    val scope = rememberCoroutineScope()

    var tab by rememberSaveable { mutableIntStateOf(HISTORY_TAB_ALL) }
    var query by rememberSaveable { mutableStateOf("") }
    var selected by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var detail by remember { mutableStateOf<NotificationEntity?>(null) }
    var clearConfirm by remember { mutableStateOf(false) }
    var exportConfirm by remember { mutableStateOf(false) }
    var pendingExport by remember { mutableStateOf<List<NotificationEntity>>(emptyList()) }
    BackHandler { onBack() }

    val sourceFlow: Flow<List<NotificationEntity>> = remember(tab) {
        when (tab) {
            HISTORY_TAB_NAPPING -> dao.pendingFlow()
            HISTORY_TAB_PASSED -> dao.passedFlow()
            HISTORY_TAB_RELEASED -> dao.releasedFlow()
            else -> dao.recentFlow()
        }
    }
    val source by sourceFlow.collectAsState(initial = emptyList())
    val messages = remember(source, query) {
        val q = query.trim()
        if (q.isEmpty()) source else source.filter {
            it.appName.contains(q, true) ||
                it.title.contains(q, true) ||
                it.text.contains(q, true)
        }
    }

    // SAF 导出：取消时不写文件，因此不会产生空文件
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        val rows = pendingExport
        pendingExport = emptyList()
        if (uri == null || rows.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val csv = CsvExporter.toCsv(buildCsvRows(context, rows))
                    context.contentResolver.openOutputStream(uri)?.use {
                        it.write(csv.toByteArray(Charsets.UTF_8))
                    } ?: error("openOutputStream returned null")
                }.isSuccess
            }
            Toast.makeText(
                context,
                if (ok) R.string.export_done else R.string.export_failed,
                Toast.LENGTH_SHORT,
            ).show()
        }
    }

    if (clearConfirm) {
        AlertDialog(
            onDismissRequest = { clearConfirm = false },
            title = { Text(stringResource(R.string.clear_confirm_title)) },
            text = { Text(stringResource(R.string.clear_confirm_text)) },
            confirmButton = {
                TextButton(onClick = {
                    clearConfirm = false
                    scope.launch {
                        // 只清已放行 / 已叫醒，打盹中的记录必须保留
                        dao.deleteByStatus(STATUS_PASSED)
                        dao.deleteByStatus(STATUS_RELEASED)
                        selected = emptySet()
                    }
                }) { Text(stringResource(R.string.clear_all)) }
            },
            dismissButton = {
                TextButton(onClick = { clearConfirm = false }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }

    if (exportConfirm) {
        AlertDialog(
            onDismissRequest = { exportConfirm = false },
            title = { Text(stringResource(R.string.export_privacy_title)) },
            text = { Text(stringResource(R.string.export_privacy_text)) },
            confirmButton = {
                TextButton(onClick = {
                    exportConfirm = false
                    exportLauncher.launch(exportFileName())
                }) { Text(stringResource(R.string.export_csv)) }
            },
            dismissButton = {
                TextButton(onClick = { exportConfirm = false }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }

    detail?.let { n ->
        HistoryDetailDialog(
            item = n,
            onDismiss = { detail = null },
            onWake = { scope.launch { ReleaseManager.releaseNow(context, listOf(n.id)) } },
            onDiscard = { scope.launch { ReleaseManager.dismissNow(context, listOf(n.id)) } },
            onSnooze = {
                scope.launch {
                    val interval = container.settings.current().defaultIntervalMin
                    ReleaseManager.snooze(
                        context,
                        listOf(n.id),
                        System.currentTimeMillis() + interval * 60_000L,
                    )
                }
            },
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            stringResource(R.string.history_title),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold,
                        )
                        if (messages.isNotEmpty()) {
                            Text(
                                stringResource(R.string.messages_app_count_fmt, messages.size),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.back),
                        )
                    }
                },
                actions = {
                    IconButton(onClick = {
                        if (messages.isNotEmpty()) {
                            pendingExport = messages
                            exportConfirm = true
                        }
                    }) {
                        Icon(
                            Icons.Filled.FileDownload,
                            contentDescription = stringResource(R.string.export_csv),
                        )
                    }
                    IconButton(onClick = { clearConfirm = true }) {
                        Icon(
                            Icons.Filled.DeleteSweep,
                            contentDescription = stringResource(R.string.clear_all),
                        )
                    }
                },
            )
        },
    ) { pad ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(pad),
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text(stringResource(R.string.search_hint)) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
            )
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    Modifier.padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf(
                        HISTORY_TAB_ALL to R.string.filter_all,
                        HISTORY_TAB_NAPPING to R.string.tab_napping,
                        HISTORY_TAB_PASSED to R.string.tab_passed,
                        HISTORY_TAB_RELEASED to R.string.tab_released,
                    ).forEach { (value, label) ->
                        FilterChip(
                            selected = tab == value,
                            onClick = {
                                tab = value
                                selected = emptySet()
                            },
                            label = { Text(stringResource(label)) },
                        )
                    }
                }
            }

            if (selected.isNotEmpty()) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        stringResource(R.string.selected_count_fmt, selected.size),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = 4.dp),
                    )
                    TextButton(onClick = {
                        selected = messages.map { it.id }.toSet()
                    }) { Text(stringResource(R.string.select_all)) }
                    TextButton(onClick = {
                        val ids = selected
                        selected = emptySet()
                        scope.launch {
                            val napping = messages
                                .filter { it.id in ids && it.status == STATUS_NAPPING }
                                .map { it.id }
                            if (napping.isNotEmpty()) {
                                ReleaseManager.releaseNow(context, napping)
                            }
                        }
                    }) { Text(stringResource(R.string.wake_btn)) }
                    TextButton(onClick = {
                        val ids = selected
                        selected = emptySet()
                        scope.launch {
                            val napping = messages
                                .filter { it.id in ids && it.status == STATUS_NAPPING }
                                .map { it.id }
                            val history = (ids - napping.toSet()).toList()
                            if (napping.isNotEmpty()) {
                                ReleaseManager.dismissNow(context, napping)
                            }
                            if (history.isNotEmpty()) {
                                dao.deleteByIds(history)
                            }
                        }
                    }) { Text(stringResource(R.string.delete)) }
                }
            }

            if (messages.isEmpty()) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        stringResource(
                            when (tab) {
                                HISTORY_TAB_NAPPING -> R.string.empty_napping
                                HISTORY_TAB_PASSED -> R.string.empty_passed
                                HISTORY_TAB_RELEASED -> R.string.empty_released
                                else -> R.string.empty_records
                            }
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(messages, key = { it.id }) { n ->
                        HistoryRow(
                            item = n,
                            checked = n.id in selected,
                            onToggle = {
                                selected = if (n.id in selected) selected - n.id
                                else selected + n.id
                            },
                            onClick = { detail = n },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HistoryRow(
    item: NotificationEntity,
    checked: Boolean,
    onToggle: () -> Unit,
    onClick: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Checkbox(checked = checked, onCheckedChange = { onToggle() })
            AppIcon(item.packageName, 30.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        item.title.ifBlank { item.appName },
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Spacer(Modifier.width(6.dp))
                    HistoryStatusBadge(item)
                }
                if (item.text.isNotBlank()) {
                    Text(
                        item.text,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Text(
                fmtTime(if (item.status == STATUS_RELEASED) item.releasedAt else item.postedAt),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Icon(
                Icons.Filled.MoreVert,
                contentDescription = stringResource(R.string.more_actions),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(end = 4.dp),
            )
        }
    }
}

@Composable
private fun HistoryStatusBadge(item: NotificationEntity) {
    val (label, color, textColor) = when {
        item.status == STATUS_NAPPING -> Triple(
            R.string.status_napping,
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.onPrimaryContainer,
        )
        item.status == STATUS_RELEASED -> Triple(
            R.string.status_released,
            MaterialTheme.colorScheme.secondaryContainer,
            MaterialTheme.colorScheme.onSecondaryContainer,
        )
        item.status == STATUS_PASSED -> Triple(
            R.string.status_passed,
            MaterialTheme.colorScheme.surfaceContainerHighest,
            MaterialTheme.colorScheme.onSurfaceVariant,
        )
        else -> Triple(
            if (item.reason == "discard") R.string.status_discarded else R.string.status_cancelled,
            MaterialTheme.colorScheme.surfaceContainerHighest,
            MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    Box(
        Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(color)
            .padding(horizontal = 5.dp, vertical = 1.dp),
    ) {
        Text(
            stringResource(label),
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
            color = textColor,
        )
    }
}

@Composable
private fun HistoryDetailDialog(
    item: NotificationEntity,
    onDismiss: () -> Unit,
    onWake: () -> Unit,
    onDiscard: () -> Unit,
    onSnooze: () -> Unit,
) {
    val context = LocalContext.current
    val napping = item.status == STATUS_NAPPING
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.detail_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    "${item.appName} · ${fmtDateTime(item.postedAt)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (item.title.isNotBlank()) {
                    Text(item.title, style = MaterialTheme.typography.titleMedium)
                }
                if (item.text.isNotBlank()) {
                    Text(item.text, style = MaterialTheme.typography.bodyMedium)
                }
                if (napping) {
                    Text(
                        stringResource(R.string.planned_wake_fmt, fmtDateTime(item.releaseAt)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else if (item.releasedAt > 0) {
                    Text(
                        stringResource(R.string.released_at_fmt, fmtDateTime(item.releasedAt)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                reasonLabel(item.reason)?.let { r ->
                    Text(
                        stringResource(R.string.reason_line_fmt, r),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            if (napping) {
                TextButton(onClick = { onDismiss(); onWake() }) {
                    Text(stringResource(R.string.wake_now))
                }
            } else {
                TextButton(onClick = {
                    onDismiss()
                    AppUtils.openNotification(context, item.key, item.packageName)
                }) { Text(stringResource(R.string.detail_open_app)) }
            }
        },
        dismissButton = {
            Row {
                if (item.status == STATUS_RELEASED) {
                    TextButton(onClick = { onDismiss(); onSnooze() }) {
                        Text(stringResource(R.string.resnooze))
                    }
                }
                if (napping) {
                    TextButton(onClick = { onDismiss(); onDiscard() }) {
                        Text(stringResource(R.string.discard))
                    }
                }
            }
        },
    )
}

/** CSV 行：字段与 csv_header 一致（状态/应用/包名/标题/内容/送达/计划叫醒/实际叫醒/静音） */
private fun buildCsvRows(
    context: android.content.Context,
    items: List<NotificationEntity>,
): List<List<String>> {
    val header = context.getString(R.string.csv_header).split(",")
        .map { it.trim() }
        .filter { it.isNotEmpty() }
    val statusFmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
    fun ts(value: Long): String = if (value > 0) statusFmt.format(Date(value)) else ""
    fun statusLabel(status: Int): String = context.getString(
        when (status) {
            STATUS_NAPPING -> R.string.status_napping
            STATUS_PASSED -> R.string.status_passed
            STATUS_RELEASED -> R.string.status_released
            else -> R.string.status_cancelled
        }
    )
    val rows = mutableListOf(header)
    items.forEach { n ->
        rows += CsvExporter.row(
            status = statusLabel(n.status),
            appName = n.appName,
            packageName = n.packageName,
            title = n.title,
            text = n.text,
            postedAt = ts(n.postedAt),
            releaseAt = ts(n.releaseAt),
            releasedAt = ts(n.releasedAt),
            silent = n.muted || n.originSilent,
        )
    }
    return rows
}

private fun exportFileName(): String {
    val fmt = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US)
    return "notidoze-${fmt.format(Date())}.csv"
}

private fun fmtTime(ts: Long): String =
    SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(ts))

private fun fmtDateTime(ts: Long): String =
    SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(ts))
