package com.notidoze.app.ui

import android.app.AlarmManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings as SysSettings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Error
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.notidoze.app.R
import com.notidoze.app.data.ACTION_MUTE
import com.notidoze.app.data.ACTION_NAP
import com.notidoze.app.data.ACTION_PASS
import com.notidoze.app.release.ReleaseManager
import com.notidoze.app.util.DecisionLog
import com.notidoze.app.util.TimeFmt
import kotlinx.coroutines.delay

/**
 * 诊断对话框：监听与权限状态、闹钟链路自检、最近判定日志。
 * 用于回答「为什么没打盹 / 为什么没叫醒」，并支持一键复制给开发者。
 */
@Composable
fun DiagDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    // 1s 刷新一次，观察闹钟自检结果
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000)
            tick++
        }
    }

    val listenerGranted = remember(tick) { isListenerEnabled(context) }
    val postGranted = remember(tick) {
        Build.VERSION.SDK_INT < 33 ||
            context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
    }
    val canExact = remember(tick) {
        val am = context.getSystemService(AlarmManager::class.java)
        Build.VERSION.SDK_INT < 31 || am?.canScheduleExactAlarms() == true
    }
    val batteryOk = remember(tick) {
        val pm = context.getSystemService(PowerManager::class.java)
        pm?.isIgnoringBatteryOptimizations(context.packageName) == true
    }
    val logs = remember(tick) { DecisionLog.snapshot() }

    // 自检：点击后 3 秒内没有触发即判定异常，有触发则给出耗时结论
    var selfTestAt by remember { mutableLongStateOf(0L) }
    var selfTestSecs by remember { mutableStateOf<Double?>(null) }
    LaunchedEffect(tick, selfTestAt) {
        if (selfTestAt == 0L) return@LaunchedEffect
        val triggeredAt = ReleaseManager.lastAlarmTriggerAt
        when {
            triggeredAt > selfTestAt -> selfTestSecs = (triggeredAt - selfTestAt) / 1000.0
            System.currentTimeMillis() - selfTestAt > 3000 ->
                selfTestSecs = -1.0
        }
    }

    var copiedAt by remember { mutableLongStateOf(0L) }
    LaunchedEffect(copiedAt) {
        if (copiedAt > 0) {
            delay(2000)
            copiedAt = 0
        }
    }

    val permRows = listOf(
        stringResource(R.string.diag_listener) to listenerGranted,
        stringResource(R.string.diag_post) to postGranted,
        stringResource(R.string.diag_exact_alarm) to canExact,
        stringResource(R.string.diag_battery) to batteryOk,
    )

    val lastSet = ReleaseManager.lastAlarmSetAt
    val lastTarget = ReleaseManager.lastAlarmTargetAt
    val lastTrigger = ReleaseManager.lastAlarmTriggerAt
    val alarmLine = if (lastSet == 0L) {
        stringResource(R.string.diag_alarm_never)
    } else {
        stringResource(
            R.string.diag_alarm_set_fmt,
            TimeFmt.dateTime(context, lastSet),
            TimeFmt.dateTime(context, lastTarget),
        )
    }
    val triggerLine = if (lastTrigger == 0L) {
        stringResource(R.string.diag_trigger_never)
    } else {
        stringResource(R.string.diag_trigger_fmt, TimeFmt.dateTime(context, lastTrigger))
    }

    // 日志行：原因中文化、最多两行、可点击复制
    val actionLabels = mapOf(
        ACTION_PASS to stringResource(R.string.log_action_pass),
        ACTION_MUTE to stringResource(R.string.log_action_mute),
        ACTION_NAP to stringResource(R.string.log_action_nap),
    )
    val logLines = logs.take(10).map { e ->
        var line = TimeFmt.dateTime(context, e.at) + " " + e.appName
        line = context.getString(R.string.dot_fmt, line, actionLabels[e.action] ?: "-")
        context.getString(R.string.dot_fmt, line, reasonLabel(e.reason) ?: "-")
    }

    val diagText = buildString {
        appendLine(stringResource(R.string.diag_title))
        permRows.forEach { (label, ok) ->
            appendLine("$label: ${if (ok) "OK" else "MISSING"}")
        }
        appendLine(alarmLine)
        appendLine(triggerLine)
        appendLine(stringResource(R.string.diag_log_section))
        if (logLines.isEmpty()) appendLine(stringResource(R.string.diag_empty))
        logLines.forEach { appendLine(it) }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.diag_title)) },
        text = {
            Column(
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(stringResource(R.string.diag_perm_section), style = MaterialTheme.typography.titleSmall)
                permRows.forEach { (label, ok) -> DiagRow(label = label, ok = ok) }

                HorizontalDivider()

                Text(stringResource(R.string.diag_alarm_section), style = MaterialTheme.typography.titleSmall)
                Text(alarmLine, style = MaterialTheme.typography.bodySmall)
                Text(triggerLine, style = MaterialTheme.typography.bodySmall)
                OutlinedButton(onClick = {
                    selfTestSecs = null
                    selfTestAt = System.currentTimeMillis()
                    ReleaseManager.selfTestAlarm(context)
                }) {
                    Text(stringResource(R.string.diag_selftest))
                }
                Text(
                    when {
                        selfTestSecs == null && selfTestAt > 0 -> stringResource(R.string.diag_selftest_wait)
                        selfTestSecs != null && selfTestSecs!! >= 0 ->
                            stringResource(
                                R.string.diag_selftest_ok_fmt,
                                stringResource(
                                    R.string.secs_fmt,
                                    String.format(java.util.Locale.getDefault(), "%.1f", selfTestSecs),
                                ),
                            )
                        selfTestSecs != null -> stringResource(R.string.diag_selftest_fail)
                        else -> stringResource(R.string.diag_selftest_hint)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = when {
                        selfTestSecs != null && selfTestSecs!! >= 0 -> MaterialTheme.colorScheme.primary
                        selfTestSecs != null -> MaterialTheme.colorScheme.error
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
                OutlinedButton(onClick = {
                    clipboard.setText(AnnotatedString(diagText))
                    copiedAt = System.currentTimeMillis()
                }) {
                    Icon(
                        Icons.Filled.ContentCopy,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        stringResource(R.string.diag_copy),
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }
                if (copiedAt > 0) {
                    Text(
                        stringResource(R.string.diag_copied),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }

                HorizontalDivider()

                Text(stringResource(R.string.diag_log_section), style = MaterialTheme.typography.titleSmall)
                if (logs.isEmpty()) {
                    Text(
                        stringResource(R.string.diag_empty),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    LazyColumn(Modifier.heightIn(max = 220.dp)) {
                        items(logLines.size) { i ->
                            val line = logLines[i]
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .clickable {
                                        clipboard.setText(AnnotatedString(line))
                                        copiedAt = System.currentTimeMillis()
                                    }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    line,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontFamily = FontFamily.Monospace,
                                    maxLines = 2,
                                    modifier = Modifier.weight(1f),
                                )
                                Icon(
                                    Icons.Filled.ContentCopy,
                                    contentDescription = stringResource(R.string.diag_copy),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier
                                        .padding(start = 8.dp)
                                        .size(16.dp),
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) }
        },
    )
}

@Composable
private fun DiagRow(label: String, ok: Boolean) {
    val state = stringResource(if (ok) R.string.perm_state_on else R.string.perm_state_off)
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .semantics(mergeDescendants = true) { stateDescription = state },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                if (ok) Icons.Filled.CheckCircle else Icons.Filled.Error,
                contentDescription = null,
                tint = if (ok) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.error,
                modifier = Modifier.size(18.dp),
            )
            Text(
                label,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(start = 8.dp),
            )
        }
        Text(
            state,
            style = MaterialTheme.typography.labelSmall,
            color = if (ok) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun isListenerEnabled(context: Context): Boolean {
    val flat = SysSettings.Secure.getString(
        context.contentResolver,
        "enabled_notification_listeners",
    ) ?: return false
    return flat.split(":").any {
        it.contains(context.packageName)
    }
}
