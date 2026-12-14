package com.notidoze.app.ui

import android.Manifest
import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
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

    val permissions = remember(resumeTick) { container.permissions.snapshot() }
    val listenerGranted = permissions.listener
    val postGranted = permissions.notificationPost
    val exactGranted = permissions.exactAlarm
    val batteryGranted = permissions.batteryUnrestricted
    val calendarGranted = permissions.calendar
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
        verticalArrangement = Arrangement.spacedBy(Ui.SectionGap),
    ) {
        // ── 权限 ──
        SectionBlock(stringResource(R.string.settings_section_perms)) {
            Card(shape = Ui.CardShape) {
                Column {
                    SettingRow(
                        title = stringResource(R.string.perm_listener),
                        granted = listenerGranted,
                        onOpen = { safeStart(AppUtils.notificationListenerSettings()) },
                    )
                    if (Build.VERSION.SDK_INT >= 33) {
                        HorizontalDivider()
                        SettingRow(
                            title = stringResource(R.string.perm_post),
                            granted = postGranted,
                            onOpen = {
                                notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            },
                        )
                    }
                    HorizontalDivider()
                    SettingRow(
                        title = stringResource(R.string.perm_alarm),
                        granted = exactGranted,
                        description = if (exactGranted) null
                        else stringResource(R.string.perm_alarm_delayed),
                        onOpen = { safeStart(AppUtils.exactAlarmSettings(context)) },
                    )
                    HorizontalDivider()
                    SettingRow(
                        title = stringResource(R.string.perm_background),
                        optional = true,
                        granted = batteryGranted,
                        description = stringResource(R.string.vendor_battery_desc),
                        onOpen = {
                            // 与首页同一入口：厂商管理页优先，内部回退通用电池优化设置
                            safeStart(AppUtils.vendorBatteryIntent(context))
                        },
                    )
                    HorizontalDivider()
                    SettingRow(
                        title = stringResource(R.string.perm_calendar),
                        optional = true,
                        granted = calendarGranted,
                        description = stringResource(R.string.perm_calendar_desc),
                        onOpen = {
                            calendarPermLauncher.launch(Manifest.permission.READ_CALENDAR)
                        },
                    )
                }
            }
        }

        // ── 通知表现 ──
        SectionBlock(stringResource(R.string.settings_section_display)) {
            Card(shape = Ui.CardShape) {
                Column(
                    Modifier.padding(Ui.CardPadding),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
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
                        ChoiceChipRow(
                            options = listOf(0, 1),
                            selected = settings.releaseStyle,
                            label = { v ->
                                stringResource(
                                    if (v == 0) R.string.style_individual else R.string.style_digest
                                )
                            },
                            onSelect = { v ->
                                scope.launch { container.settings.setReleaseStyle(v) }
                            },
                        )
                    }
                }
            }
        }

        // ── 数据 ──
        SectionBlock(stringResource(R.string.settings_section_data)) {
            Card(shape = Ui.CardShape) {
                Column(
                    Modifier.padding(Ui.CardPadding),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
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
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    ChoiceChipRow(
                        options = listOf(0, 7, 14, 30),
                        selected = settings.keepHistoryDays,
                        label = { d ->
                            if (d == 0) stringResource(R.string.keep_forever)
                            else stringResource(R.string.days_fmt, d)
                        },
                        onSelect = { d ->
                            scope.launch { container.settings.setKeepHistoryDays(d) }
                        },
                    )
                }
            }
        }

        // ── 外观 ──
        SectionBlock(stringResource(R.string.settings_section_look)) {
            Card(shape = Ui.CardShape) {
                Column(
                    Modifier.padding(Ui.CardPadding),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        stringResource(R.string.theme_title),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    ChoiceChipRow(
                        options = listOf(0, 1, 2),
                        selected = settings.themeMode,
                        label = { mode ->
                            stringResource(
                                when (mode) {
                                    1 -> R.string.theme_light
                                    2 -> R.string.theme_dark
                                    else -> R.string.theme_follow_system
                                }
                            )
                        },
                        onSelect = { mode ->
                            scope.launch { container.settings.setThemeMode(mode) }
                        },
                    )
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
        }

        // ── 诊断与关于 ──
        SectionBlock(stringResource(R.string.settings_section_about)) {
            Card(shape = Ui.CardShape) {
                SettingRow(
                    title = stringResource(R.string.diag_title),
                    description = stringResource(R.string.diag_entry_desc),
                    onClick = { diagOpen = true },
                    trailing = {
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                )
            }
            // 版本与许可是纯信息，合并成一行 footer，不再单独占一张卡
            Text(
                stringResource(
                    R.string.about_footer_fmt,
                    BuildConfig.VERSION_NAME,
                    stringResource(R.string.about_gpl),
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 4.dp),
            )
        }

        Spacer(Modifier.height(8.dp))
    }
}
