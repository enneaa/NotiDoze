package com.notidoze.app.ui

import android.app.AlarmManager
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import android.os.PowerManager
import android.provider.Settings as SysSettings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.notidoze.app.NotiDozeApp
import com.notidoze.app.R
import com.notidoze.app.release.ReleaseManager
import com.notidoze.app.util.DecisionLog
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 诊断对话框：监听与权限状态、闹钟链路自检、最近判定日志。
 * 用于回答「为什么没打盹 / 为什么没叫醒」。
 */
@Composable
fun DiagDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current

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
            android.content.pm.PackageManager.PERMISSION_GRANTED
    }
    val canExact = remember(tick) {
        val am = context.getSystemService(AlarmManager::class.java)
        Build.VERSION.SDK_INT < 31 || am?.canScheduleExactAlarms() == true
    }
    val batteryOk = remember(tick) {
        val pm = context.getSystemService(PowerManager::class.java)
        pm?.isIgnoringBatteryOptimizations(context.packageName) == true
    }
    val tsFmt = remember { SimpleDateFormat("MM-dd HH:mm:ss", Locale.getDefault()) }
    val logs = remember(tick) { DecisionLog.snapshot() }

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
                DiagRow(stringResource(R.string.diag_listener), listenerGranted)
                DiagRow(stringResource(R.string.diag_post), postGranted)
                DiagRow(stringResource(R.string.diag_exact_alarm), canExact)
                DiagRow(stringResource(R.string.diag_battery), batteryOk)

                HorizontalDivider()

                Text(stringResource(R.string.diag_alarm_section), style = MaterialTheme.typography.titleSmall)
                val lastSet = ReleaseManager.lastAlarmSetAt
                val lastTarget = ReleaseManager.lastAlarmTargetAt
                val lastTrigger = ReleaseManager.lastAlarmTriggerAt
                Text(
                    if (lastSet == 0L) stringResource(R.string.diag_alarm_never) else
                        stringResource(
                            R.string.diag_alarm_set_fmt,
                            tsFmt.format(Date(lastSet)),
                            tsFmt.format(Date(lastTarget)),
                        ),
                    style = MaterialTheme.typography.bodySmall,
                )
                Text(
                    if (lastTrigger == 0L) stringResource(R.string.diag_trigger_never) else
                        stringResource(R.string.diag_trigger_fmt, tsFmt.format(Date(lastTrigger))),
                    style = MaterialTheme.typography.bodySmall,
                )
                OutlinedButton(onClick = { ReleaseManager.selfTestAlarm(context) }) {
                    Text(stringResource(R.string.diag_selftest))
                }
                Text(
                    stringResource(R.string.diag_selftest_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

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
                        items(logs.size) { i ->
                            val e = logs[i]
                            Text(
                                "${tsFmt.format(Date(e.at))} ${e.appName} · ${DecisionLog.actionLabel(e.action)} · ${e.reason ?: "-"}",
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = FontFamily.Monospace,
                                maxLines = 1,
                            )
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
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall)
        Text(
            if (ok) "✓" else "✗",
            style = MaterialTheme.typography.bodySmall,
            color = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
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
