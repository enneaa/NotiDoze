package com.notidoze.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.notidoze.app.NotiDozeApp
import com.notidoze.app.R
import com.notidoze.app.data.ACTION_DISCARD
import com.notidoze.app.data.ACTION_MUTE
import com.notidoze.app.data.ACTION_NAP
import com.notidoze.app.data.ACTION_PASS
import com.notidoze.app.domain.model.AppSummary
import com.notidoze.app.domain.model.NotificationRecord
import com.notidoze.app.domain.model.Reason
import com.notidoze.app.domain.model.RecordStatus
import com.notidoze.app.domain.model.RuleDraft
import com.notidoze.app.release.ReleaseManager
import com.notidoze.app.util.AppUtils
import com.notidoze.app.util.TimeFmt
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 消息页：按应用聚合的图标网格；点进应用看消息，右上角设置该应用的打盹行为。
 */
@Composable
fun MessagesScreen() {
    val context = LocalContext.current
    val container = (context.applicationContext as NotiDozeApp).container
    val notifications = container.notifications

    var selected by remember { mutableStateOf<AppSummary?>(null) }
    val current = selected
    if (current != null) {
        AppMessagesView(
            summary = current,
            onBack = { selected = null },
        )
    } else {
        val apps by notifications.observeAppSummaries().collectAsState(initial = emptyList())
        ScreenScaffold(
            title = stringResource(R.string.messages_title),
        ) { pad ->
            if (apps.isEmpty()) {
                Column(
                    Modifier
                        .fillMaxSize()
                        .padding(pad),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        Icons.Filled.Notifications,
                        contentDescription = null,
                        modifier = Modifier.size(40.dp),
                        tint = MaterialTheme.colorScheme.outlineVariant,
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        stringResource(R.string.messages_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 72.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(pad),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    items(apps, key = { it.packageName }) { app ->
                        AppCell(app = app, onClick = { selected = app })
                    }
                }
            }
        }
    }
}

@Composable
private fun AppCell(app: AppSummary, onClick: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box {
            AppIcon(app.packageName, 52.dp, 10)
            if (app.total > 0) {
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .clip(CircleShape)
                        .background(
                            if (app.napping > 0) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.secondaryContainer
                        )
                        .padding(horizontal = 6.dp, vertical = 1.dp),
                ) {
                    Text(
                        if (app.total > 99) stringResource(R.string.count_overflow)
                        else "${app.total}",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (app.napping > 0) MaterialTheme.colorScheme.onPrimary
                        else MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            app.appName,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 2,
            minLines = 2,
            textAlign = TextAlign.Center,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** 应用内消息列表 + 应用行为设置 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AppMessagesView(summary: AppSummary?, onBack: () -> Unit) {
    val context = LocalContext.current
    val container = (context.applicationContext as NotiDozeApp).container
    val scope = rememberCoroutineScope()
    val notifications = container.notifications

    val pkg = summary?.packageName
    val messages by remember(pkg) {
        if (pkg == null) notifications.observeAllMessages()
        else notifications.observeAppMessages(pkg)
    }.collectAsState(initial = emptyList())

    var behaviorOpen by remember { mutableStateOf(false) }
    var detail by remember { mutableStateOf<NotificationRecord?>(null) }
    BackHandler { onBack() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            summary?.appName ?: stringResource(R.string.messages_all_title),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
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
                    if (summary != null) {
                        IconButton(onClick = { behaviorOpen = true }) {
                            Icon(
                                Icons.Filled.Settings,
                                contentDescription = stringResource(
                                    R.string.app_behavior_title, summary.appName
                                ),
                            )
                        }
                    }
                },
            )
        },
    ) { pad ->
        if (messages.isEmpty()) {
            Box(
                Modifier
                    .fillMaxSize()
                    .padding(pad),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    stringResource(
                        if (summary == null) R.string.messages_empty
                        else R.string.app_message_empty
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(pad),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(messages, key = { it.id }) { n ->
                    MessageRow(
                        n = n,
                        onClick = {
                            AppUtils.openNotification(context, n.key, n.packageName)
                        },
                        onMore = { detail = n },
                    )
                }
            }
        }
    }

    if (behaviorOpen && summary != null) {
        AppBehaviorDialog(
            pkg = summary.packageName,
            appName = summary.appName,
            onDismiss = { behaviorOpen = false },
        )
    }

    detail?.let { n ->
        val napping = n.status == RecordStatus.NAPPING
        AlertDialog(
            onDismissRequest = { detail = null },
            title = { Text(stringResource(R.string.nap_detail_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        stringResource(
                            R.string.nap_detail_meta_fmt,
                            n.appName,
                            fmtTime(n.postedAt),
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (n.title.isNotBlank()) {
                        Text(n.title, style = MaterialTheme.typography.titleMedium)
                    }
                    if (n.text.isNotBlank()) {
                        Text(n.text, style = MaterialTheme.typography.bodyMedium)
                    }
                    if (napping) {
                        Text(
                            stringResource(R.string.nap_detail_plan_fmt, fmtTime(n.releaseAt)),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    reasonLabel(n.reason)?.let { r ->
                        Text(
                            stringResource(R.string.reason_line_fmt, r),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    val matched = rememberMatchedRuleInfo(n.matchedRuleId)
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
                    TextButton(onClick = {
                        detail = null
                        scope.launch { ReleaseManager.releaseNow(context, listOf(n.id)) }
                    }) { Text(stringResource(R.string.wake_now)) }
                } else {
                    TextButton(onClick = {
                        val item = n
                        detail = null
                        AppUtils.openNotification(context, item.key, item.packageName)
                    }) { Text(stringResource(R.string.open)) }
                }
            },
            dismissButton = {
                Row {
                    if (napping) {
                        TextButton(onClick = {
                            val item = n
                            detail = null
                            AppUtils.openNotification(context, item.key, item.packageName)
                        }) { Text(stringResource(R.string.open)) }
                    } else if (n.status == RecordStatus.RELEASED) {
                        TextButton(onClick = {
                            detail = null
                            scope.launch {
                                val interval = container.settings.current().defaultIntervalMin
                                ReleaseManager.snooze(
                                    context,
                                    listOf(n.id),
                                    System.currentTimeMillis() + interval * 60_000L,
                                )
                            }
                        }) { Text(stringResource(R.string.snooze_again)) }
                    }
                    if (napping) {
                        TextButton(onClick = {
                            detail = null
                            scope.launch { ReleaseManager.dismissNow(context, listOf(n.id)) }
                        }) { Text(stringResource(R.string.discard)) }
                    }
                }
            },
        )
    }
}

@Composable
private fun MessageRow(
    n: NotificationRecord,
    onClick: () -> Unit,
    onMore: () -> Unit,
) {
    val napping = n.status == RecordStatus.NAPPING
    val released = n.status == RecordStatus.RELEASED
    val cancelled = n.status == RecordStatus.WITHDRAWN
    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AppIcon(n.packageName, 30.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        n.title.ifBlank { n.appName },
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Spacer(Modifier.width(6.dp))
                    StatusBadge(
                        napping = napping,
                        released = released,
                        cancelled = cancelled,
                        discarded = n.reason == Reason.DISCARD.code,
                    )
                }
                if (n.text.isNotBlank()) {
                    Text(
                        n.text,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Text(
                fmtTime(if (released) n.releasedAt else n.postedAt),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            IconButton(onClick = onMore) {
                Icon(
                    Icons.Filled.MoreVert,
                    contentDescription = stringResource(R.string.more_actions),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun StatusBadge(
    napping: Boolean,
    released: Boolean,
    cancelled: Boolean,
    discarded: Boolean,
) {
    val (label, color, textColor) = when {
        napping -> Triple(
            R.string.tab_napping,
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.onPrimaryContainer,
        )
        released -> Triple(
            R.string.tab_released,
            MaterialTheme.colorScheme.secondaryContainer,
            MaterialTheme.colorScheme.onSecondaryContainer,
        )
        cancelled -> Triple(
            if (discarded) R.string.status_discarded else R.string.status_cancelled,
            MaterialTheme.colorScheme.surfaceContainerHighest,
            MaterialTheme.colorScheme.onSurfaceVariant,
        )
        else -> Triple(
            R.string.tab_passed,
            MaterialTheme.colorScheme.surfaceContainerHighest,
            MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    Box(
        Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(color)
            .padding(horizontal = 6.dp, vertical = 1.dp),
    ) {
        Text(
            stringResource(label),
            style = MaterialTheme.typography.labelSmall,
            color = textColor,
        )
    }
}

/** 应用默认行为：跟随全局 / 一直打盹 / 一直放行 / 静音 */
@Composable
private fun AppBehaviorDialog(pkg: String, appName: String, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val container = (context.applicationContext as NotiDozeApp).container
    val scope = rememberCoroutineScope()
    val rules = container.rules

    var selectedAction by remember { mutableIntStateOf(-1) } // -1 = 跟随全局
    var interval by remember { mutableStateOf<Int?>(null) }

    LaunchedEffect(pkg) {
        val rule = rules.appDefaultFor(pkg)
        selectedAction = rule?.action ?: -1
        interval = rule?.intervalMinutes
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.app_behavior_title, appName)) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(
                    -1 to R.string.behavior_follow,
                    ACTION_NAP to R.string.behavior_nap,
                    ACTION_PASS to R.string.behavior_pass,
                    ACTION_MUTE to R.string.behavior_mute,
                    ACTION_DISCARD to R.string.behavior_discard,
                ).forEach { (value, label) ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { selectedAction = value }
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = selectedAction == value,
                            onClick = { selectedAction = value },
                        )
                        Text(
                            stringResource(label),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
                if (selectedAction == ACTION_NAP) {
                    Text(
                        stringResource(R.string.rule_interval_label),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = interval == null,
                            onClick = { interval = null },
                            label = { Text(stringResource(R.string.rule_interval_global)) },
                        )
                        listOf(15, 30, 60).forEach { m ->
                            FilterChip(
                                selected = interval == m,
                                onClick = { interval = m },
                                label = { Text(stringResource(R.string.minutes_fmt, m)) },
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                scope.launch {
                    rules.deleteAppDefault(pkg)
                    if (selectedAction != -1) {
                        rules.save(
                            RuleDraft(
                                enabled = true,
                                packages = pkg,
                                action = selectedAction,
                                intervalMinutes = if (selectedAction == ACTION_NAP) interval else null,
                                appDefault = true,
                                createdAt = 0,
                            )
                        )
                    }
                }
                onDismiss()
            }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}

@Composable
private fun fmtTime(ts: Long): String = TimeFmt.clock(LocalContext.current, ts)
