package com.notidoze.app.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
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
import com.notidoze.app.data.AppSummary
import com.notidoze.app.data.NotificationEntity
import com.notidoze.app.data.SESSION_FOCUS
import com.notidoze.app.data.SESSION_NONE
import com.notidoze.app.data.SESSION_PAUSE
import com.notidoze.app.release.ReleaseManager
import com.notidoze.app.util.AppUtils
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 三种模式：打盹 / 专注 / 暂停 */
private const val MODE_NAP = 0
private const val MODE_FOCUS = 1
private const val MODE_PAUSE = 2

/**
 * 首页：模式切换 → 打盹中的消息 → 规则。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onOpenApp: (AppSummary) -> Unit,
    onOpenAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val container = (context.applicationContext as NotiDozeApp).container
    val scope = rememberCoroutineScope()
    val dao = container.database.digestDao()

    val settings by container.settings.settings.collectAsState(initial = AppSettings())
    val pending by dao.pendingFlow().collectAsState(initial = emptyList())
    val apps by dao.appSummariesFlow().collectAsState(initial = emptyList())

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
    val listenerGranted = remember(resumeTick) {
        Settings.Secure.getString(
            context.contentResolver, "enabled_notification_listeners"
        )?.contains(context.packageName) == true
    }
    val postGranted = remember(resumeTick) {
        Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(
            context, Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    }
    val exactGranted = remember(resumeTick) {
        Build.VERSION.SDK_INT < 31 ||
            context.getSystemService(android.app.AlarmManager::class.java)
                ?.canScheduleExactAlarms() != false
    }
    val batteryGranted = remember(resumeTick) {
        context.getSystemService(android.os.PowerManager::class.java)
            ?.isIgnoringBatteryOptimizations(context.packageName) == true
    }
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

    fun fmtClock(ts: Long): String =
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(ts))

    fun safeStart(intent: android.content.Intent?) {
        try {
            intent?.let { context.startActivity(it) }
        } catch (_: Exception) {
        }
    }

    var detail by remember { mutableStateOf<NotificationEntity?>(null) }
    var clearConfirm by remember { mutableStateOf(false) }
    if (clearConfirm) {
        AlertDialog(
            onDismissRequest = { clearConfirm = false },
            title = { Text(stringResource(R.string.clear_napping)) },
            text = { Text(stringResource(R.string.clear_napping_confirm)) },
            confirmButton = {
                TextButton(onClick = {
                    clearConfirm = false
                    // 走统一的丢弃链路：同时重排闹钟、刷新小部件与占位通知，
                    // 避免清空后仍残留“已暂存 N 条”的占位提示和空闹钟
                    scope.launch { ReleaseManager.dismissNow(context, pending.map { it.id }) }
                }) { Text(stringResource(R.string.clear_napping)) }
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
                        val id = n.id
                        detail = null
                        scope.launch { ReleaseManager.dismissNow(context, listOf(id)) }
                    }) { Text(stringResource(R.string.discard)) }
                }
            },
        )
    }

    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // ── 叫醒可靠性检查：按 监听 → 通知 → 精确闹钟 → 电池 → 厂商自启动 的顺序列出缺失项 ──
        val missingPerms = mutableListOf<PermItem>()
        if (!listenerGranted) {
            missingPerms += PermItem(
                title = stringResource(R.string.perm_listener),
                desc = stringResource(R.string.listener_not_granted_title),
            ) { safeStart(AppUtils.notificationListenerSettings()) }
        }
        if (!postGranted) {
            missingPerms += PermItem(
                title = stringResource(R.string.perm_post),
                desc = stringResource(R.string.post_not_granted_title),
            ) {
                if (Build.VERSION.SDK_INT >= 33) {
                    notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
        }
        if (!exactGranted) {
            missingPerms += PermItem(
                title = stringResource(R.string.perm_alarm),
                desc = stringResource(R.string.perm_alarm_delayed),
            ) { safeStart(AppUtils.exactAlarmSettings(context)) }
        }
        if (!batteryGranted) {
            missingPerms += PermItem(
                title = stringResource(R.string.perm_battery),
                desc = stringResource(R.string.vendor_battery_desc),
            ) { safeStart(AppUtils.batteryOptimizationIntent(context)) }
        }
        if (showVendorHint) {
            missingPerms += PermItem(
                title = stringResource(R.string.perm_autostart),
                desc = stringResource(
                    R.string.perm_autostart_desc_fmt,
                    vendorName!!,
                    stringResource(R.string.app_name),
                ),
                dismissLabel = stringResource(R.string.dismiss_hint),
                onDismiss = { scope.launch { container.settings.setBatteryHintDismissed(true) } },
            ) { safeStart(AppUtils.vendorBatteryIntent(context)) }
        }
        if (missingPerms.isNotEmpty()) {
            PermissionChecklist(missingPerms)
        }

        // ── 打盹中的消息 ──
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
                        stringResource(
                            R.string.inbox_summary_fmt,
                            pending.size,
                            fmtClock(next),
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (pending.isNotEmpty()) {
                TextButton(onClick = {
                    scope.launch { ReleaseManager.releaseNow(context, pending.map { it.id }) }
                }) { Text(stringResource(R.string.quick_wake_all)) }
                TextButton(onClick = { clearConfirm = true }) {
                    Text(stringResource(R.string.clear_napping))
                }
            }
        }

        if (pending.isEmpty()) {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                ),
            ) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 20.dp, horizontal = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        stringResource(R.string.inbox_empty_title),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        stringResource(R.string.inbox_empty_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            pending.forEach { item ->
                key(item.id) {
                    NappingRow(
                        item = item,
                        onOpen = { detail = item },
                        onRelease = {
                            scope.launch { ReleaseManager.releaseNow(context, listOf(item.id)) }
                        },
                        onDiscard = {
                            scope.launch { ReleaseManager.dismissNow(context, listOf(item.id)) }
                        },
                    )
                }
            }
        }

        // ── 消息 ──
        MessagesStrip(
            apps = apps,
            onOpenAll = onOpenAll,
            onOpenApp = onOpenApp,
        )

        // ── 模式 ──
            Card {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            stringResource(R.string.master_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f),
                        )
                        Switch(
                            checked = settings.masterEnabled,
                            onCheckedChange = { on ->
                                scope.launch {
                                    container.settings.setMasterEnabled(on)
                                    if (!on) ReleaseManager.releaseNow(context, pending.map { it.id })
                                }
                            },
                        )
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
                                onClick = {
                                    scope.launch {
                                        val until = System.currentTimeMillis() + durationMin * 60_000L
                                        when (value) {
                                            // 统一入口：先写会话，暂停时立即叫醒全部打盹中通知
                                            MODE_NAP -> ReleaseManager.applySession(
                                                context, SESSION_NONE, 0L,
                                            )
                                            MODE_FOCUS -> ReleaseManager.applySession(
                                                context, SESSION_FOCUS, until,
                                            )
                                            else -> ReleaseManager.applySession(
                                                context, SESSION_PAUSE, until,
                                            )
                                        }
                                    }
                                },
                                label = { Text(stringResource(label), maxLines = 1) },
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
                        MODE_NAP -> {
                            ModeChips(
                                label = stringResource(R.string.nap_interval_label),
                                values = listOf(15, 30, 60, 120),
                                selected = settings.defaultIntervalMin,
                                onSelect = { m ->
                                    scope.launch { container.settings.setDefaultInterval(m) }
                                },
                            )
                        }
                        else -> {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                                    TextButton(onClick = {
                                        scope.launch { container.settings.clearSession() }
                                    }) { Text(stringResource(R.string.mode_end)) }
                                }
                                ModeChips(
                                    label = "",
                                    values = listOf(30, 60, 90, 120),
                                    selected = durationMin,
                                    onSelect = { m ->
                                        durationMin = m
                                        scope.launch {
                                            ReleaseManager.applySession(
                                                context,
                                                if (activeMode == MODE_FOCUS) SESSION_FOCUS
                                                else SESSION_PAUSE,
                                                System.currentTimeMillis() + m * 60_000L,
                                            )
                                        }
                                    },
                                )
                            }
                        }
                    }
                }
            }

            // ── 规则 ──
        RulesSection()

        AdvancedSection()

        Spacer(Modifier.height(8.dp))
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
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                ),
            ) {
                Text(
                    stringResource(R.string.messages_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp),
                )
            }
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
            if (count > 99) "99+" else count.toString(),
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

/** 一项缺失的权限：标题 + 说明 + 处理入口（可选的「不再提示」） */
private data class PermItem(
    val title: String,
    val desc: String?,
    val dismissLabel: String? = null,
    val onDismiss: (() -> Unit)? = null,
    val onClick: () -> Unit,
)

/** 首页顶部的叫醒可靠性清单：只列缺失项，按影响链路从强到弱排序 */
@Composable
private fun PermissionChecklist(items: List<PermItem>) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer,
        ),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    stringResource(R.string.perm_checklist_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
                Text(
                    stringResource(R.string.perm_checklist_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
            items.forEach { item ->
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            item.title,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.weight(1f),
                        )
                        val dismiss = item.onDismiss
                        if (item.dismissLabel != null && dismiss != null) {
                            TextButton(onClick = dismiss) {
                                Text(
                                    item.dismissLabel,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                )
                            }
                        }
                        Button(onClick = item.onClick) {
                            Text(stringResource(R.string.grant_action))
                        }
                    }
                    item.desc?.let { desc ->
                        Text(
                            desc,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(end = 8.dp),
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ModeChips(
    label: String,
    values: List<Int>,
    selected: Int,
    onSelect: (Int) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (label.isNotBlank()) {
            Text(
                label,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            values.forEach { v ->
                FilterChip(
                    selected = selected == v,
                    onClick = { onSelect(v) },
                    label = { Text(stringResource(R.string.minutes_fmt, v)) },
                )
            }
        }
    }
}

/** 一条打盹中的通知：右滑叫醒，左滑丢弃，点按查看详情 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NappingRow(
    item: NotificationEntity,
    onOpen: () -> Unit,
    onRelease: () -> Unit,
    onDiscard: () -> Unit,
) {
    val haptics = LocalHapticFeedback.current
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
                    label = stringResource(R.string.wake_now),
                    alignment = Alignment.CenterStart,
                )
                SwipeToDismissBoxValue.EndToStart -> SwipeHint(
                    color = discardColor,
                    icon = Icons.Filled.Delete,
                    label = stringResource(R.string.discard),
                    alignment = Alignment.CenterEnd,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                )
                else -> {}
            }
        },
    ) {
        Card(
            onClick = onOpen,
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
                            " · ${item.appName}",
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
                        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(item.releaseAt)),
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


