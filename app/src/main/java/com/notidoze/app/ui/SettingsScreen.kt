package com.notidoze.app.ui

import android.Manifest
import android.app.AlarmManager
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.notidoze.app.BuildConfig
import com.notidoze.app.NotiDozeApp
import com.notidoze.app.R
import com.notidoze.app.data.AppSettings
import com.notidoze.app.util.AppUtils
import kotlinx.coroutines.launch

/** 设置页：只保留与「打盹动作」无关的全局配置。规则与参数在首页。 */
@Composable
fun SettingsSection() {
    val context = LocalContext.current
    val container = (context.applicationContext as NotiDozeApp).container
    val scope = rememberCoroutineScope()
    val settings by container.settings.settings.collectAsState(initial = AppSettings())

    var resumeTick by remember { mutableIntStateOf(0) }
    val lifecycleOwner = LocalLifecycleOwner.current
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
            context.getSystemService(AlarmManager::class.java)?.canScheduleExactAlarms() != false
    }
    val batteryGranted = remember(resumeTick) {
        context.getSystemService(PowerManager::class.java)
            ?.isIgnoringBatteryOptimizations(context.packageName) == true
    }
    val calendarGranted = remember(resumeTick) {
        ContextCompat.checkSelfPermission(
            context, Manifest.permission.READ_CALENDAR
        ) == PackageManager.PERMISSION_GRANTED
    }
    val notifPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { resumeTick++ }
    val calendarPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { resumeTick++ }

    var diagOpen by remember { mutableStateOf(false) }
    if (diagOpen) {
        DiagDialog(onDismiss = { diagOpen = false })
    }

    fun safeStart(intent: Intent?) {
        try {
            intent?.let { context.startActivity(it) }
        } catch (_: Exception) {
        }
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
            // ── 权限 ──
            SectionHeader(stringResource(R.string.settings_section_perms))
            Card {
                Column {
                    PermissionRow(
                        title = stringResource(R.string.perm_listener),
                        granted = listenerGranted,
                        required = true,
                        onOpen = { safeStart(AppUtils.notificationListenerSettings()) },
                    )
                    if (Build.VERSION.SDK_INT >= 33) {
                        HorizontalDivider()
                        PermissionRow(
                            title = stringResource(R.string.perm_post),
                            granted = postGranted,
                            required = true,
                            onOpen = { notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
                        )
                    }
                    HorizontalDivider()
                    PermissionRow(
                        title = stringResource(R.string.perm_alarm),
                        granted = exactGranted,
                        required = true,
                        hint = if (exactGranted) null
                        else stringResource(R.string.perm_alarm_delayed),
                        onOpen = { safeStart(AppUtils.exactAlarmSettings(context)) },
                    )
                    HorizontalDivider()
                    PermissionRow(
                        title = stringResource(R.string.perm_background),
                        granted = batteryGranted,
                        required = false,
                        hint = stringResource(R.string.vendor_battery_desc),
                        onOpen = {
                            // 与首页同一入口：厂商管理页优先，内部回退通用电池优化设置
                            safeStart(AppUtils.vendorBatteryIntent(context))
                        },
                    )
                    HorizontalDivider()
                    PermissionRow(
                        title = stringResource(R.string.perm_calendar),
                        granted = calendarGranted,
                        required = false,
                        desc = stringResource(R.string.perm_calendar_desc),
                        onOpen = { calendarPermLauncher.launch(Manifest.permission.READ_CALENDAR) },
                    )
                }
            }

            // ── 通知表现 ──
            SectionHeader(stringResource(R.string.settings_section_display))
            Card {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SwitchCard(
                        title = stringResource(R.string.placeholder_switch),
                        desc = stringResource(R.string.placeholder_desc),
                        checked = settings.placeholderEnabled,
                        onCheckedChange = { v ->
                            scope.launch { container.settings.setPlaceholderEnabled(v) }
                        },
                        inset = false,
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            stringResource(R.string.release_style_title),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = settings.releaseStyle == 0,
                                onClick = { scope.launch { container.settings.setReleaseStyle(0) } },
                                label = { Text(stringResource(R.string.style_individual)) },
                            )
                            FilterChip(
                                selected = settings.releaseStyle == 1,
                                onClick = { scope.launch { container.settings.setReleaseStyle(1) } },
                                label = { Text(stringResource(R.string.style_digest)) },
                            )
                        }
                    }
                }
            }

            // ── 数据 ──
            SectionHeader(stringResource(R.string.settings_section_data))
            Card {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SwitchCard(
                        title = stringResource(R.string.wake_on_remove_title),
                        desc = stringResource(R.string.wake_on_remove_desc),
                        checked = settings.wakeOnOriginalRemove,
                        onCheckedChange = { v ->
                            scope.launch { container.settings.setWakeOnOriginalRemove(v) }
                        },
                        inset = false,
                    )
                    HorizontalDivider()
                    Text(
                        stringResource(R.string.history_keep_title),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        stringResource(R.string.history_keep_desc),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FilterChip(
                            selected = settings.keepHistoryDays == 0,
                            onClick = { scope.launch { container.settings.setKeepHistoryDays(0) } },
                            label = { Text(stringResource(R.string.keep_forever)) },
                        )
                        listOf(7, 14, 30).forEach { d ->
                            FilterChip(
                                selected = settings.keepHistoryDays == d,
                                onClick = { scope.launch { container.settings.setKeepHistoryDays(d) } },
                                label = { Text(stringResource(R.string.days_fmt, d)) },
                            )
                        }
                    }
                }
            }

            // ── 外观 ──
            SectionHeader(stringResource(R.string.settings_section_look))
            Card {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        stringResource(R.string.theme_title),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = settings.themeMode == 0,
                            onClick = { scope.launch { container.settings.setThemeMode(0) } },
                            label = { Text(stringResource(R.string.theme_follow_system)) },
                        )
                        FilterChip(
                            selected = settings.themeMode == 1,
                            onClick = { scope.launch { container.settings.setThemeMode(1) } },
                            label = { Text(stringResource(R.string.theme_light)) },
                        )
                        FilterChip(
                            selected = settings.themeMode == 2,
                            onClick = { scope.launch { container.settings.setThemeMode(2) } },
                            label = { Text(stringResource(R.string.theme_dark)) },
                        )
                    }
                    SwitchCard(
                        title = stringResource(R.string.dynamic_color_title),
                        desc = stringResource(R.string.dynamic_color_desc),
                        checked = settings.dynamicColor,
                        onCheckedChange = { v ->
                            scope.launch { container.settings.setDynamicColor(v) }
                        },
                        inset = false,
                    )
                }
            }

            // ── 诊断与关于 ──
            SectionHeader(stringResource(R.string.settings_section_about))
            Card {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { diagOpen = true }
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            stringResource(R.string.diag_title),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            stringResource(R.string.diag_entry_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Card {
                Column(Modifier.padding(16.dp)) {
                    Text(
                        stringResource(R.string.about_version_fmt, BuildConfig.VERSION_NAME),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        stringResource(R.string.about_gpl),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Spacer(Modifier.height(8.dp))
        }
}

/** 权限行：名称 + 必需/可选 + 状态 + 未开启时的入口 */
@Composable
private fun PermissionRow(
    title: String,
    granted: Boolean,
    required: Boolean,
    hint: String? = null,
    desc: String? = null,
    onOpen: () -> Unit,
) {
    val badge = stringResource(
        if (required) R.string.perm_required_label else R.string.perm_optional_label
    )
    val state = stringResource(if (granted) R.string.perm_state_on else R.string.perm_state_off)
    // 可选权限未开启用中性色，只有必需权限缺失才用 error
    val stateColor = when {
        granted -> MaterialTheme.colorScheme.primary
        required -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val stateDesc = stringResource(R.string.dot_fmt, badge, state)
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .semantics(mergeDescendants = true) { stateDescription = stateDesc },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.bodyLarge)
                if (!required) {
                    Text(
                        stringResource(R.string.perm_optional_label),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }
            }
            Text(
                state,
                style = MaterialTheme.typography.labelSmall,
                color = stateColor,
            )
            desc?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (!granted && hint != null) {
                Text(
                    hint,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (!granted) {
            TextButton(onClick = onOpen) {
                Text(
                    stringResource(R.string.grant_action),
                    color = if (required) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                )
            }
        }
    }
}
