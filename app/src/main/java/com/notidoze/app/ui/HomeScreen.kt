package com.notidoze.app.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.notidoze.app.NotiDozeApp
import com.notidoze.app.R
import com.notidoze.app.data.AppSettings
import com.notidoze.app.data.SESSION_FOCUS
import com.notidoze.app.data.SESSION_NONE
import com.notidoze.app.data.SESSION_PAUSE
import com.notidoze.app.domain.model.AppSummary
import com.notidoze.app.domain.model.NotificationRecord
import com.notidoze.app.release.ReleaseManager
import com.notidoze.app.util.AppUtils
import com.notidoze.app.util.TimeFmt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** 三种模式：打盹 / 专注 / 暂停 */
private const val MODE_NAP = 0
private const val MODE_FOCUS = 1
private const val MODE_PAUSE = 2

/**
 * 首页信息层级：权限清单（仅缺失项）→ 模式卡 → 打盹中 → 消息 → 规则 → 高级设置。
 * 权限齐全时模式卡即为首屏第一块。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onOpenApp: (AppSummary) -> Unit,
    onOpenAll: () -> Unit,
    onOpenRules: () -> Unit,
    onMessage: (message: String, actionLabel: String?, onAction: (suspend () -> Unit)?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val container = (context.applicationContext as NotiDozeApp).container
    val scope = rememberCoroutineScope()
    val notifications = container.notifications

    val settings by container.settings.settings.collectAsState(initial = AppSettings())
    val pending by notifications.observePending().collectAsState(initial = emptyList())
    val apps by notifications.observeAppSummaries().collectAsState(initial = emptyList())

    // 老用户内置规则整理的一次性结果提示
    val builtinNotice by container.builtinMigrationNotice.collectAsState()
    LaunchedEffect(builtinNotice) {
        if (builtinNotice > 0) {
            onMessage(
                context.getString(R.string.builtin_migration_notice_fmt, builtinNotice),
                null,
                null,
            )
            container.consumeBuiltinMigrationNotice()
        }
    }

    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(5000)
            now = System.currentTimeMillis()
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    var resumeTick by remember { mutableIntStateOf(0) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) resumeTick++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val permissions = remember(resumeTick) { container.permissions.snapshot() }
    val listenerGranted = permissions.listener
    val postGranted = permissions.notificationPost
    val exactGranted = permissions.exactAlarm
    val batteryGranted = permissions.batteryUnrestricted
    // 厂商自启动：识别不出机型时不显示，用户点「不再提示」后长期隐藏
    val vendorName = AppUtils.vendorNameRes()?.let { stringResource(it) }
    val showVendorHint = vendorName != null && !batteryGranted && !settings.batteryHintDismissed
    val notifPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { resumeTick++ }

    val activeMode = when {
        settings.sessionMode == SESSION_PAUSE && settings.sessionUntil > now -> MODE_PAUSE
        settings.sessionMode == SESSION_FOCUS && settings.sessionUntil > now -> MODE_FOCUS
        else -> MODE_NAP
    }
    var durationMin by rememberSaveable { mutableIntStateOf(60) }

    val fmtClock: (Long) -> String = remember(context) { { ts -> TimeFmt.clock(context, ts) } }

    fun safeStart(intent: android.content.Intent?) {
        try {
            intent?.let { context.startActivity(it) }
        } catch (_: Exception) {
        }
    }

    /** 统一模式入口：暂停前弹确认，生效后通过 Snackbar 回报（含结束暂停/已自动开启总闸） */
    fun applyMode(mode: Int, until: Long) {
        scope.launch {
            val masterWasOff = !container.settings.current().masterEnabled
            val realUntil = if (mode == MODE_NAP) 0L else until
            ReleaseManager.applySession(context, mode, realUntil)
            when {
                masterWasOff -> onMessage(
                    context.getString(R.string.snackbar_master_auto_on),
                    null,
                    null,
                )
                mode == MODE_PAUSE -> onMessage(
                    context.getString(
                        R.string.snackbar_paused_fmt,
                        TimeFmt.clock(context, realUntil),
                    ),
                    context.getString(R.string.snackbar_end_pause),
                ) { ReleaseManager.applySession(context, SESSION_NONE, 0L) }
            }
        }
    }

    /** 清除（丢弃）后可撤销：把记录按原叫醒时间放回打盹队列 */
    fun clearWithUndo(items: List<NotificationRecord>) {
        if (items.isEmpty()) return
        scope.launch {
            ReleaseManager.dismissNow(context, items.map { it.id })
            onMessage(
                context.getString(R.string.cleared_count_fmt, items.size),
                context.getString(R.string.undo),
            ) {
                items.forEach { notifications.snooze(listOf(it.id), it.releaseAt) }
                ReleaseManager.reschedule(context)
            }
        }
    }

    var detail by remember { mutableStateOf<NotificationRecord?>(null) }
    var clearConfirm by remember { mutableStateOf(false) }
    var inboxMenu by remember { mutableStateOf(false) }
    var pauseConfirmUntil by remember { mutableStateOf<Long?>(null) }

    pauseConfirmUntil?.let { until ->
        AlertDialog(
            onDismissRequest = { pauseConfirmUntil = null },
            title = { Text(stringResource(R.string.pause_confirm_title)) },
            text = {
                Text(
                    stringResource(R.string.pause_confirm_text_fmt, pending.size),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    pauseConfirmUntil = null
                    applyMode(MODE_PAUSE, until)
                }) { Text(stringResource(R.string.pause_and_wake)) }
            },
            dismissButton = {
                TextButton(onClick = { pauseConfirmUntil = null }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }

    if (clearConfirm) {
        AlertDialog(
            onDismissRequest = { clearConfirm = false },
            title = { Text(stringResource(R.string.clear_napping)) },
            text = { Text(stringResource(R.string.clear_napping_confirm)) },
            confirmButton = {
                TextButton(onClick = {
                    clearConfirm = false
                    // 走统一的丢弃链路：同时重排闹钟、刷新小部件与占位通知
                    clearWithUndo(pending)
                }) {
                    Text(
                        stringResource(R.string.clear_napping),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { clearConfirm = false }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }

    detail?.let { n ->
        AlertDialog(
            onDismissRequest = { detail = null },
            title = { Text(stringResource(R.string.nap_detail_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        stringResource(R.string.nap_detail_meta_fmt, n.appName, fmtClock(n.postedAt)),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (n.title.isNotBlank()) {
                        Text(n.title, style = MaterialTheme.typography.titleMedium)
                    }
                    if (n.text.isNotBlank()) {
                        Text(n.text, style = MaterialTheme.typography.bodyMedium)
                    }
                    Text(
                        stringResource(R.string.nap_detail_plan_fmt, fmtClock(n.releaseAt)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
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
                TextButton(onClick = {
                    val id = n.id
                    detail = null
                    scope.launch { ReleaseManager.releaseNow(context, listOf(id)) }
                }) { Text(stringResource(R.string.wake_now)) }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = {
                        val item = n
                        detail = null
                        AppUtils.openNotification(context, item.key, item.packageName)
                    }) { Text(stringResource(R.string.open)) }
                    TextButton(onClick = {
                        detail = null
                        clearWithUndo(listOf(n))
                    }) { Text(stringResource(R.string.discard)) }
                }
            },
        )
    }

    // ── 权限清单数据：必需项（监听/通知/精确闹钟）与可选项（后台运行与自启动） ──
    val requiredPerms = buildList {
        if (!listenerGranted) {
            add(
                PermItem(
                    title = stringResource(R.string.perm_listener),
                    desc = stringResource(R.string.listener_not_granted_title),
                ) { safeStart(AppUtils.notificationListenerSettings()) }
            )
        }
        if (!postGranted) {
            add(
                PermItem(
                    title = stringResource(R.string.perm_post),
                    desc = stringResource(R.string.post_not_granted_title),
                ) {
                    if (Build.VERSION.SDK_INT >= 33) {
                        notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }
            )
        }
        if (!exactGranted) {
            add(
                PermItem(
                    title = stringResource(R.string.perm_alarm),
                    desc = stringResource(R.string.perm_alarm_delayed),
                ) { safeStart(AppUtils.exactAlarmSettings(context)) }
            )
        }
    }
    val optionalPerms = buildList {
        if (!batteryGranted || showVendorHint) {
            val desc = if (showVendorHint) {
                stringResource(
                    R.string.perm_autostart_desc_fmt,
                    vendorName!!,
                    stringResource(R.string.app_name),
                )
            } else {
                stringResource(R.string.vendor_battery_desc)
            }
            add(
                PermItem(
                    title = stringResource(R.string.perm_background),
                    desc = desc,
                    status = if (batteryGranted) null else stringResource(R.string.perm_state_off),
                    dismissLabel = if (showVendorHint) stringResource(R.string.dismiss_hint) else null,
                    onDismiss = if (showVendorHint) {
                        { scope.launch { container.settings.setBatteryHintDismissed(true) } }
                    } else null,
                ) {
                    // 厂商管理页优先，识别不出机型时 AppUtils 内部回退到通用电池优化设置
                    safeStart(AppUtils.vendorBatteryIntent(context))
                }
            )
        }
    }
    // 「已完成 N/5」按底层五项能力计数（后台项拆成电池 + 厂商两项）
    val doneCount = listOf(
        listenerGranted,
        postGranted,
        exactGranted,
        batteryGranted,
        !showVendorHint,
    ).count { it }

    // 默认收起：首屏保持一行摘要，点开再看逐项入口（旋转保留展开状态）
    var permsExpanded by rememberSaveable { mutableStateOf(false) }

    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(Ui.SectionGap),
    ) {
        if (requiredPerms.isNotEmpty() || optionalPerms.isNotEmpty()) {
            PermissionChecklist(
                required = requiredPerms,
                optional = optionalPerms,
                done = doneCount,
                total = 5,
                expanded = permsExpanded,
                onToggle = { permsExpanded = !permsExpanded },
            )
        }

        // ── 模式卡（权限齐全时即首屏第一块） ──
        ModeCard(
            settings = settings,
            activeMode = activeMode,
            durationMin = durationMin,
            fmtClock = fmtClock,
            onDurationChange = { durationMin = it },
            onMasterChange = { on ->
                scope.launch { ReleaseManager.setMaster(context, on) }
            },
            onModeClick = { value ->
                if (value == activeMode) return@ModeCard
                val until = System.currentTimeMillis() + durationMin * 60_000L
                when (value) {
                    MODE_PAUSE -> if (pending.isNotEmpty()) {
                        pauseConfirmUntil = until
                    } else {
                        applyMode(MODE_PAUSE, until)
                    }
                    MODE_FOCUS -> applyMode(MODE_FOCUS, until)
                    else -> applyMode(MODE_NAP, 0L)
                }
            },
            onEndSession = { scope.launch { ReleaseManager.applySession(context, SESSION_NONE, 0L) } },
            onResume = { m ->
                durationMin = m
                applyMode(
                    if (activeMode == MODE_FOCUS) MODE_FOCUS else MODE_PAUSE,
                    System.currentTimeMillis() + m * 60_000L,
                )
            },
            onInterval = { m -> scope.launch { container.settings.setDefaultInterval(m) } },
        )

        // ── 打盹中的消息 ──
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.inbox_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                if (pending.isNotEmpty()) {
                    val next = pending.minOf { it.releaseAt }
                    Text(
                        stringResource(R.string.inbox_summary_fmt, pending.size, fmtClock(next)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (pending.isNotEmpty()) {
                TextButton(onClick = { clearConfirm = true }) {
                    Text(
                        stringResource(R.string.clear_napping),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                Box {
                    IconButton(onClick = { inboxMenu = true }) {
                        Icon(
                            Icons.Filled.MoreVert,
                            contentDescription = stringResource(R.string.more_actions),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    DropdownMenu(
                        expanded = inboxMenu,
                        onDismissRequest = { inboxMenu = false },
                    ) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.quick_wake_all)) },
                            onClick = {
                                inboxMenu = false
                                scope.launch {
                                    ReleaseManager.releaseNow(context, pending.map { it.id })
                                }
                            },
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    stringResource(R.string.clear_napping),
                                    color = MaterialTheme.colorScheme.error,
                                )
                            },
                            onClick = {
                                inboxMenu = false
                                clearConfirm = true
                            },
                        )
                    }
                }
            }
        }

        if (pending.isEmpty()) {
            EmptyState(
                icon = Icons.Filled.Notifications,
                title = stringResource(R.string.inbox_empty_title),
                description = stringResource(R.string.inbox_empty_desc),
            )
        } else {
            pending.forEach { item ->
                key(item.id) {
                    NappingRow(
                        item = item,
                        onOpen = { detail = item },
                        onRelease = {
                            scope.launch { ReleaseManager.releaseNow(context, listOf(item.id)) }
                        },
                        onDiscard = { clearWithUndo(listOf(item)) },
                    )
                }
            }
        }
        }

        // ── 消息 ──
        MessagesStrip(
            apps = apps,
            onOpenAll = onOpenAll,
            onOpenApp = onOpenApp,
        )

        // ── 规则（摘要入口，完整列表在规则页） ──
        RulesEntry(onOpen = onOpenRules)

        AdvancedSection()

        Spacer(Modifier.height(8.dp))
    }
}

/** 一项缺失的权限：标题 + 说明 + 处理入口（可选的「不再提示」） */
private data class PermItem(
    val title: String,
    val desc: String?,
    val status: String? = null,
    val dismissLabel: String? = null,
    val onDismiss: (() -> Unit)? = null,
    val onClick: () -> Unit,
)

/**
 * 叫醒可靠性清单：必需项用 errorContainer 强调，可选项用中性容器 +「可选」标签；
 * 可收起为一行摘要（旋转保留展开状态）。
 */
@Composable
private fun PermissionChecklist(
    required: List<PermItem>,
    optional: List<PermItem>,
    done: Int,
    total: Int,
    expanded: Boolean,
    onToggle: () -> Unit,
) {
    Column(
        Modifier.animateContentSize(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (required.isNotEmpty()) {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                ),
            ) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ChecklistHeader(
                        title = stringResource(R.string.perm_checklist_title),
                        progress = stringResource(R.string.perm_progress_fmt, done, total),
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        expanded = expanded,
                        onToggle = onToggle,
                    )
                    if (!expanded) {
                        Text(
                            stringResource(R.string.perm_summary_fmt, required.size),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                    }
                    AnimatedVisibility(visible = expanded) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                stringResource(R.string.perm_checklist_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                            required.forEach { item ->
                                PermissionItem(
                                    item = item,
                                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                                    secondaryColor = MaterialTheme.colorScheme.onErrorContainer,
                                )
                            }
                        }
                    }
                }
            }
        }
        // 收起时可选卡不占位（仅保留必需项摘要），避免首屏超过两行
        if (optional.isNotEmpty() && (expanded || required.isEmpty())) {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                ),
            ) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ChecklistHeader(
                        title = stringResource(R.string.perm_optional_label),
                        progress = stringResource(R.string.perm_optional_note),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        expanded = expanded,
                        onToggle = onToggle,
                    )
                    AnimatedVisibility(visible = expanded) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            optional.forEach { item ->
                                PermissionItem(
                                    item = item,
                                    contentColor = MaterialTheme.colorScheme.onSurface,
                                    secondaryColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChecklistHeader(
    title: String,
    progress: String,
    color: Color,
    expanded: Boolean,
    onToggle: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onToggle)
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        Text(
            progress,
            style = MaterialTheme.typography.bodySmall,
            color = color,
            maxLines = 1,
            textAlign = TextAlign.End,
            modifier = Modifier
                .weight(1f)
                .padding(start = 8.dp),
        )
        Icon(
            if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
            contentDescription = stringResource(
                if (expanded) R.string.perm_collapse else R.string.perm_expand
            ),
            tint = color,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun PermissionItem(
    item: PermItem,
    contentColor: Color,
    secondaryColor: Color,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    item.title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = contentColor,
                )
                item.status?.let {
                    Text(it, style = MaterialTheme.typography.labelSmall, color = secondaryColor)
                }
            }
            Button(onClick = item.onClick) {
                Text(stringResource(R.string.grant_action), maxLines = 1)
            }
        }
        item.desc?.let { desc ->
            Text(desc, style = MaterialTheme.typography.bodySmall, color = secondaryColor)
        }
        val dismiss = item.onDismiss
        if (item.dismissLabel != null && dismiss != null) {
            TextButton(
                onClick = dismiss,
                modifier = Modifier.align(Alignment.End),
            ) {
                Text(item.dismissLabel, style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

/** 模式卡：总闸 + 三模式分段 + 间隔/时长参数 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ModeCard(
    settings: AppSettings,
    activeMode: Int,
    durationMin: Int,
    fmtClock: (Long) -> String,
    onDurationChange: (Int) -> Unit,
    onMasterChange: (Boolean) -> Unit,
    onModeClick: (Int) -> Unit,
    onEndSession: () -> Unit,
    onResume: (Int) -> Unit,
    onInterval: (Int) -> Unit,
) {
    Card(shape = Ui.CardShape) {
        Column(
            Modifier.padding(start = Ui.CardPadding, end = Ui.CardPadding, top = 12.dp, bottom = Ui.CardPadding),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.master_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                Switch(checked = settings.masterEnabled, onCheckedChange = onMasterChange)
            }

            val modeOptions = listOf(
                MODE_NAP to R.string.mode_nap,
                MODE_FOCUS to R.string.mode_focus,
                MODE_PAUSE to R.string.mode_pause,
            )
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                modeOptions.forEachIndexed { i, (value, label) ->
                    SegmentedButton(
                        selected = activeMode == value,
                        shape = SegmentedButtonDefaults.itemShape(i, modeOptions.size),
                        onClick = { onModeClick(value) },
                        // 去掉默认对勾图标，保证三段等宽、文案居中
                        icon = {},
                        colors = SegmentedButtonDefaults.colors(
                            activeContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            activeContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        ),
                        label = {
                            Text(
                                stringResource(label),
                                maxLines = 1,
                                softWrap = false,
                                style = MaterialTheme.typography.labelMedium,
                            )
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            if (!settings.masterEnabled) {
                Text(
                    stringResource(R.string.master_off_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            when (activeMode) {
                MODE_NAP -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        stringResource(R.string.nap_interval_label),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    ChoiceChipRow(
                        options = listOf(15, 30, 60, 120),
                        selected = settings.defaultIntervalMin,
                        label = { v ->
                            if (v >= 120) stringResource(R.string.hours_fmt, v / 60)
                            else stringResource(R.string.minutes_fmt, v)
                        },
                        onSelect = onInterval,
                    )
                }
                else -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            stringResource(
                                if (activeMode == MODE_FOCUS) R.string.focus_duration_label
                                else R.string.pause_duration_label
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            stringResource(R.string.mode_until_fmt, fmtClock(settings.sessionUntil)),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        TextButton(onClick = onEndSession) {
                            Text(stringResource(R.string.mode_end))
                        }
                    }
                    ChoiceChipRow(
                        options = listOf(30, 60, 90, 120),
                        selected = durationMin,
                        label = { v ->
                            if (v >= 120) stringResource(R.string.hours_fmt, v / 60)
                            else stringResource(R.string.minutes_fmt, v)
                        },
                        onSelect = onResume,
                    )
                }
            }
        }
    }
}

/** 消息区：横向滚动的应用图标，角标为消息数 */
@Composable
private fun MessagesStrip(
    apps: List<AppSummary>,
    onOpenAll: () -> Unit,
    onOpenApp: (AppSummary) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            stringResource(R.string.messages_title),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )
        if (apps.isEmpty()) {
            EmptyState(
                icon = Icons.Filled.Notifications,
                title = stringResource(R.string.messages_empty),
                description = stringResource(R.string.messages_empty_desc),
            )
        } else {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                item(key = "__all__") {
                    AllChip(
                        total = apps.sumOf { it.total },
                        napping = apps.sumOf { it.napping },
                        onClick = onOpenAll,
                    )
                }
                items(apps, key = { it.packageName }) { app ->
                    AppChip(app = app, onClick = { onOpenApp(app) })
                }
            }
        }
    }
}

@Composable
private fun AllChip(total: Int, napping: Int, onClick: () -> Unit) {
    Column(
        Modifier
            .width(62.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box {
            Box(
                Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.List,
                    contentDescription = null,
                    modifier = Modifier.size(24.dp),
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
            if (total > 0) CountBadge(count = total, highlight = napping > 0)
        }
        Text(
            stringResource(R.string.range_all),
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun AppChip(app: AppSummary, onClick: () -> Unit) {
    Column(
        Modifier
            .width(62.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box {
            AppIcon(app.packageName, 48.dp, 12)
            if (app.total > 0) CountBadge(count = app.total, highlight = app.napping > 0)
        }
        Text(
            app.appName,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun BoxScope.CountBadge(count: Int, highlight: Boolean) {
    Box(
        Modifier
            .align(Alignment.TopEnd)
            .offset(x = 4.dp, y = (-4).dp)
            .clip(CircleShape)
            .background(
                if (highlight) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.surfaceContainerHighest
            )
            .padding(horizontal = 5.dp, vertical = 1.dp),
    ) {
        Text(
            if (count > 99) stringResource(R.string.count_overflow) else count.toString(),
            style = MaterialTheme.typography.labelSmall,
            color = if (highlight) MaterialTheme.colorScheme.onPrimary
            else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** 高级设置：默认折叠，避免首屏过长 */
@Composable
private fun AdvancedSection() {
    var open by rememberSaveable { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(12.dp))
                .clickable { open = !open }
                .padding(horizontal = 4.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(R.string.advanced_settings),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            Icon(
                if (open) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        AnimatedVisibility(open) {
            SettingsSection()
        }
    }
}

/** 一条打盹中的通知：右滑叫醒，左滑丢弃，点按查看详情 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NappingRow(
    item: NotificationRecord,
    onOpen: () -> Unit,
    onRelease: () -> Unit,
    onDiscard: () -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val context = LocalContext.current
    val wakeLabel = stringResource(R.string.wake_now)
    val discardLabel = stringResource(R.string.discard)
    val dismissState = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            when (value) {
                SwipeToDismissBoxValue.StartToEnd -> {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onRelease()
                }
                SwipeToDismissBoxValue.EndToStart -> {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onDiscard()
                }
                else -> {}
            }
            true
        },
    )
    val releaseColor = MaterialTheme.colorScheme.primary
    val discardColor = MaterialTheme.colorScheme.errorContainer

    SwipeToDismissBox(
        state = dismissState,
        backgroundContent = {
            when (dismissState.dismissDirection) {
                SwipeToDismissBoxValue.StartToEnd -> SwipeHint(
                    color = releaseColor,
                    icon = Icons.Filled.Check,
                    label = wakeLabel,
                    alignment = Alignment.CenterStart,
                )
                SwipeToDismissBoxValue.EndToStart -> SwipeHint(
                    color = discardColor,
                    icon = Icons.Filled.Delete,
                    label = discardLabel,
                    alignment = Alignment.CenterEnd,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                )
                else -> {}
            }
        },
    ) {
        Card(
            onClick = onOpen,
            modifier = Modifier.semantics {
                // TalkBack 用户可通过操作菜单完成与滑动等价的动作
                customActions = listOf(
                    CustomAccessibilityAction(wakeLabel) {
                        onRelease()
                        true
                    },
                    CustomAccessibilityAction(discardLabel) {
                        onDiscard()
                        true
                    },
                )
            },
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
                        Text(
                            stringResource(R.string.app_tag_fmt, item.appName),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(start = 2.dp),
                        )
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
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        TimeFmt.clock(context, item.releaseAt),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        stringResource(R.string.inbox_wake_at),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun SwipeHint(
    color: Color,
    icon: ImageVector,
    label: String,
    alignment: Alignment,
    contentColor: Color = MaterialTheme.colorScheme.onPrimary,
) {
    Box(
        Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(12.dp))
            .background(color)
            .padding(horizontal = 20.dp),
        contentAlignment = alignment,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(icon, contentDescription = null, tint = contentColor, modifier = Modifier.size(18.dp))
            Text(label, style = MaterialTheme.typography.labelMedium, color = contentColor)
        }
    }
}
