package com.notidoze.app.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomAppBar
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.notidoze.app.NotiDozeApp
import com.notidoze.app.R
import com.notidoze.app.domain.model.NotificationRecord
import com.notidoze.app.domain.model.Reason
import com.notidoze.app.domain.model.RecordStatus
import com.notidoze.app.release.ReleaseManager
import com.notidoze.app.util.AppUtils
import com.notidoze.app.util.CsvExporter
import com.notidoze.app.util.TimeFmt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private const val HISTORY_TAB_ALL = 0
private const val HISTORY_TAB_NAPPING = 1
private const val HISTORY_TAB_PASSED = 2
private const val HISTORY_TAB_RELEASED = 3

/**
 * 历史页：状态 tab + 搜索 + 按天分组列表 + 长按进入多选批量操作 + CSV 导出。
 * 数据复用 recentFlow / passedFlow / releasedFlow / deleteByStatus。
 *
 * 多选交互：普通态行内不再有 Checkbox，长按任意一行进入多选并选中该行；
 * 多选态下顶栏变为上下文栏（关闭 / 已选 N 项 / 全选），底栏提供叫醒与删除。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun HistoryView(onBack: () -> Unit) {
    val context = LocalContext.current
    val container = (context.applicationContext as NotiDozeApp).container
    val notifications = container.notifications
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current

    var tab by rememberSaveable { mutableIntStateOf(HISTORY_TAB_ALL) }
    var query by rememberSaveable { mutableStateOf("") }
    var selectionMode by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var detail by remember { mutableStateOf<NotificationRecord?>(null) }
    var clearConfirm by remember { mutableStateOf(false) }
    var exportConfirm by remember { mutableStateOf(false) }
    var pendingExport by remember { mutableStateOf<List<NotificationRecord>>(emptyList()) }

    fun exitSelection() {
        selectionMode = false
        selected = emptySet()
    }

    fun toggleSelection(id: Long) {
        val next = if (id in selected) selected - id else selected + id
        selected = next
        selectionMode = next.isNotEmpty()
    }

    // 清除搜索与筛选：同时退出多选，回到「全部」tab
    fun clearFilters() {
        query = ""
        tab = HISTORY_TAB_ALL
        exitSelection()
    }

    // 系统返回：多选态先退出多选，再退出页面
    BackHandler {
        if (selectionMode) exitSelection() else onBack()
    }

    val sourceFlow: Flow<List<NotificationRecord>> = remember(tab) {
        when (tab) {
            HISTORY_TAB_NAPPING -> notifications.observePending()
            HISTORY_TAB_PASSED -> notifications.observePassed()
            HISTORY_TAB_RELEASED -> notifications.observeReleased()
            else -> notifications.observeRecent()
        }
    }
    val source by sourceFlow.collectAsState(initial = emptyList())
    val filtered = remember(source, query) {
        val q = query.trim()
        if (q.isEmpty()) source else source.filter {
            it.appName.contains(q, true) ||
                it.title.contains(q, true) ||
                it.text.contains(q, true)
        }
    }
    // 按到达时间倒序，保证分组内与分组间都是最新在前
    val messages = remember(filtered) {
        filtered.sortedWith(
            compareByDescending<NotificationRecord> { it.postedAt }.thenByDescending { it.id }
        )
    }
    val todayStart = remember { dayStartOf(System.currentTimeMillis()) }
    val dayGroups = remember(messages) { messages.groupBy { dayStartOf(it.postedAt) } }
    val selectedItems = messages.filter { it.id in selected }
    val canWake = selectedItems.any { it.status == RecordStatus.NAPPING }
    val canDelete = selectedItems.any { it.status != RecordStatus.NAPPING }
    val allSelected = messages.isNotEmpty() && messages.all { it.id in selected }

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
                        notifications.deleteByStatus(RecordStatus.PASSED)
                        notifications.deleteByStatus(RecordStatus.RELEASED)
                        exitSelection()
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
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        stringResource(R.string.export_confirm_fmt, pendingExport.size),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        stringResource(R.string.export_privacy_text),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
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
            if (selectionMode) {
                TopAppBar(
                    navigationIcon = {
                        IconButton(onClick = { exitSelection() }) {
                            Icon(
                                Icons.Filled.Close,
                                contentDescription = stringResource(R.string.close),
                            )
                        }
                    },
                    title = {
                        Text(
                            stringResource(R.string.selected_count_fmt, selectedItems.size),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                    },
                    actions = {
                        TextButton(onClick = {
                            if (allSelected) exitSelection()
                            else selected = messages.map { it.id }.toSet()
                        }) {
                            Text(
                                stringResource(
                                    if (allSelected) R.string.deselect_all
                                    else R.string.select_all
                                )
                            )
                        }
                    },
                )
            } else {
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
                        val actionsEnabled = messages.isNotEmpty()
                        val actionsAlpha = if (actionsEnabled) 1f else 0.38f
                        IconButton(
                            onClick = {
                                if (actionsEnabled) {
                                    pendingExport = messages
                                    exportConfirm = true
                                }
                            },
                            enabled = actionsEnabled,
                            modifier = Modifier.alpha(actionsAlpha),
                        ) {
                            Icon(
                                Icons.Filled.FileDownload,
                                contentDescription = stringResource(R.string.export_csv),
                            )
                        }
                        IconButton(
                            onClick = { if (actionsEnabled) clearConfirm = true },
                            enabled = actionsEnabled,
                            modifier = Modifier.alpha(actionsAlpha),
                        ) {
                            Icon(
                                Icons.Filled.DeleteSweep,
                                contentDescription = stringResource(R.string.clear_all),
                            )
                        }
                    },
                )
            }
        },
        bottomBar = {
            if (selectionMode) {
                BottomAppBar {
                    TextButton(
                        onClick = {
                            val ids = selectedItems
                                .filter { it.status == RecordStatus.NAPPING }
                                .map { it.id }
                            exitSelection()
                            if (ids.isNotEmpty()) {
                                scope.launch { ReleaseManager.releaseNow(context, ids) }
                            }
                        },
                        enabled = canWake,
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            Icons.Filled.NotificationsActive,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.wake_btn))
                    }
                    TextButton(
                        onClick = {
                            // 打盹中的记录走 dismissNow（保持“删除即丢弃”语义），其余直接删库
                            val napping = selectedItems
                                .filter { it.status == RecordStatus.NAPPING }
                                .map { it.id }
                            val history = selectedItems
                                .filter { it.status != RecordStatus.NAPPING }
                                .map { it.id }
                            exitSelection()
                            if (napping.isNotEmpty() || history.isNotEmpty()) {
                                scope.launch {
                                    if (napping.isNotEmpty()) {
                                        ReleaseManager.dismissNow(context, napping)
                                    }
                                    if (history.isNotEmpty()) {
                                        notifications.deleteByIds(history)
                                    }
                                }
                            }
                        },
                        enabled = canDelete,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.textButtonColors(
                            contentColor = MaterialTheme.colorScheme.error,
                        ),
                    ) {
                        Icon(
                            Icons.Filled.Delete,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.delete))
                    }
                }
            }
        },
    ) { pad ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(pad),
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = {
                    query = it
                    if (selectionMode) exitSelection()
                },
                placeholder = { Text(stringResource(R.string.search_hint)) },
                singleLine = true,
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) {
                            Icon(
                                Icons.Filled.Close,
                                contentDescription = stringResource(R.string.clear_search),
                            )
                        }
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(
                    onSearch = {
                        focusManager.clearFocus()
                        if (selectionMode) exitSelection()
                    },
                ),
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
                                exitSelection()
                            },
                            label = { Text(stringResource(label)) },
                        )
                    }
                }
            }

            when {
                // 该 tab 本身没有记录
                source.isEmpty() -> Box(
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

                // 有记录，但当前搜索条件没有命中
                messages.isEmpty() -> NoMatchState(onClear = { clearFilters() })

                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                ) {
                    dayGroups.forEach { (day, dayItems) ->
                        stickyHeader(key = "history-day-$day") {
                            DayHeader(TimeFmt.dayLabel(context, day))
                        }
                        items(dayItems, key = { it.id }) { n ->
                            HistoryRow(
                                item = n,
                                checked = n.id in selected,
                                isToday = day == todayStart,
                                onClick = {
                                    if (selectionMode) toggleSelection(n.id) else detail = n
                                },
                                onLongClick = { toggleSelection(n.id) },
                                modifier = Modifier.padding(bottom = 8.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

/** 分组用：把时间戳对齐到当天 00:00 */
private fun dayStartOf(ts: Long): Long = Calendar.getInstance().run {
    timeInMillis = ts
    set(Calendar.HOUR_OF_DAY, 0)
    set(Calendar.MINUTE, 0)
    set(Calendar.SECOND, 0)
    set(Calendar.MILLISECOND, 0)
    timeInMillis
}

/** 按天分组的 sticky 标题 */
@Composable
private fun DayHeader(label: String) {
    Text(
        label,
        style = MaterialTheme.typography.bodySmall,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .fillMaxWidth()
            // 与 Scaffold 容器同色，滚动时挡住下方内容
            .background(MaterialTheme.colorScheme.background)
            .padding(start = 4.dp, top = 8.dp, bottom = 4.dp),
    )
}

/** 有记录但搜索 / 筛选无结果时的空态 */
@Composable
private fun NoMatchState(onClear: () -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            Icons.Filled.SearchOff,
            contentDescription = null,
            modifier = Modifier.size(40.dp),
            tint = MaterialTheme.colorScheme.outlineVariant,
        )
        Spacer(Modifier.height(12.dp))
        Text(
            stringResource(R.string.no_match_title),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            stringResource(R.string.no_match_desc),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(16.dp))
        FilledTonalButton(onClick = onClear) {
            Text(stringResource(R.string.clear_filters))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HistoryRow(
    item: NotificationRecord,
    checked: Boolean,
    isToday: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val longPressLabel = stringResource(R.string.row_long_press_select)
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (checked) MaterialTheme.colorScheme.surfaceContainerHigh
            else MaterialTheme.colorScheme.surfaceContainerLow,
        ),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .combinedClickable(
                    onLongClickLabel = longPressLabel,
                    onLongClick = onLongClick,
                    onClick = onClick,
                )
                .semantics { this.selected = checked }
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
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
                if (isToday) TimeFmt.clock(context, item.postedAt)
                else TimeFmt.dateTime(context, item.postedAt),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun HistoryStatusBadge(item: NotificationRecord) {
    val (label, color, textColor) = when {
        item.status == RecordStatus.NAPPING -> Triple(
            R.string.status_napping,
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.onPrimaryContainer,
        )
        item.status == RecordStatus.RELEASED -> Triple(
            R.string.status_released,
            MaterialTheme.colorScheme.secondaryContainer,
            MaterialTheme.colorScheme.onSecondaryContainer,
        )
        item.status == RecordStatus.PASSED -> Triple(
            R.string.status_passed,
            MaterialTheme.colorScheme.surfaceContainerHighest,
            MaterialTheme.colorScheme.onSurfaceVariant,
        )
        else -> Triple(
            if (item.reason == Reason.DISCARD.code) R.string.status_discarded
            else R.string.status_cancelled,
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
            style = MaterialTheme.typography.labelSmall,
            color = textColor,
        )
    }
}

@Composable
private fun HistoryDetailDialog(
    item: NotificationRecord,
    onDismiss: () -> Unit,
    onWake: () -> Unit,
    onDiscard: () -> Unit,
    onSnooze: () -> Unit,
) {
    val context = LocalContext.current
    val napping = item.status == RecordStatus.NAPPING
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.detail_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    "${item.appName} · ${TimeFmt.dateTime(context, item.postedAt)}",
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
                        stringResource(
                            R.string.planned_wake_fmt,
                            TimeFmt.dateTime(context, item.releaseAt),
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else if (item.releasedAt > 0) {
                    Text(
                        stringResource(
                            R.string.released_at_fmt,
                            TimeFmt.dateTime(context, item.releasedAt),
                        ),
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
                val matched = rememberMatchedRuleInfo(item.matchedRuleId)
                if (matched.builtinTitle != null) {
                    Text(
                        stringResource(R.string.detail_matched_builtin_fmt, matched.builtinTitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else if (matched.ordinal > 0) {
                    Text(
                        stringResource(R.string.detail_matched_user_fmt, matched.ordinal),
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
                if (item.status == RecordStatus.RELEASED) {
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
    items: List<NotificationRecord>,
): List<List<String>> {
    val header = context.getString(R.string.csv_header).split(",")
        .map { it.trim() }
        .filter { it.isNotEmpty() }
    val statusFmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
    fun ts(value: Long): String = if (value > 0) statusFmt.format(Date(value)) else ""
    fun statusLabel(status: RecordStatus): String = context.getString(
        when (status) {
            RecordStatus.NAPPING -> R.string.status_napping
            RecordStatus.PASSED -> R.string.status_passed
            RecordStatus.RELEASED -> R.string.status_released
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
