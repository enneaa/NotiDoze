package com.notidoze.app.platform

import android.Manifest
import android.app.AlarmManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.notidoze.app.application.port.PermissionGateway
import com.notidoze.app.application.port.PermissionSnapshot
import com.notidoze.app.util.CalendarChecker

/** 权限快照单一来源：首页 / 设置 / 诊断 / 规则编辑器共用 */
class AndroidPermissionGateway(context: Context) : PermissionGateway {

    private val context = context.applicationContext

    override fun snapshot(): PermissionSnapshot = PermissionSnapshot(
        listener = Settings.Secure.getString(
            context.contentResolver,
            "enabled_notification_listeners",
        )?.contains(context.packageName) == true,
        notificationPost = Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED,
        exactAlarm = Build.VERSION.SDK_INT < 31 ||
            context.getSystemService(AlarmManager::class.java)?.canScheduleExactAlarms() != false,
        batteryUnrestricted = context.getSystemService(PowerManager::class.java)
            ?.isIgnoringBatteryOptimizations(context.packageName) == true,
        calendar = CalendarChecker.hasPermission(context),
    )
}
