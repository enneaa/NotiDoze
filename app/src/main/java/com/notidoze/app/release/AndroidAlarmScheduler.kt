package com.notidoze.app.release

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import com.notidoze.app.application.port.AlarmScheduler
import com.notidoze.app.platform.NotificationActions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 闹钟端口实现：按剩余队列最早的叫醒时间排一次精确闹钟；
 * 无精确闹钟授权时降级为 setAndAllowWhileIdle（可能被系统延迟）。
 */
class AndroidAlarmScheduler(context: Context) : AlarmScheduler {

    private val context = context.applicationContext

    @Volatile private var setAt = 0L
    @Volatile private var targetAt = 0L
    @Volatile private var triggerAt = 0L

    override val lastSetAt: Long get() = setAt
    override val lastTargetAt: Long get() = targetAt
    override val lastTriggerAt: Long get() = triggerAt

    fun markTriggered() {
        triggerAt = System.currentTimeMillis()
    }

    override suspend fun scheduleAt(triggerAt: Long?) = withContext(Dispatchers.IO) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return@withContext
        val pi = alarmIntent()
        if (triggerAt == null) {
            am.cancel(pi)
            return@withContext
        }
        val now = System.currentTimeMillis()
        val atElapsed = SystemClock.elapsedRealtime() + (triggerAt - now).coerceAtLeast(0L)
        val canExact = Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()
        try {
            if (canExact) {
                am.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, atElapsed, pi)
            } else {
                am.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, atElapsed, pi)
            }
        } catch (_: SecurityException) {
            return@withContext
        }
        setAt = now
        targetAt = triggerAt
    }

    override fun selfTest() {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val pi = PendingIntent.getBroadcast(
            context, SELFTEST_REQUEST_CODE,
            Intent(context, ReleaseAlarmReceiver::class.java)
                .setAction(NotificationActions.SELFTEST),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val at = SystemClock.elapsedRealtime() + 2_000L
        try {
            // 没有精确闹钟授权时不能调用 setExact*，否则直接抛 SecurityException
            val canExact = Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()
            if (canExact) {
                am.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, at, pi)
            } else {
                am.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, at, pi)
            }
        } catch (_: SecurityException) {
        }
    }

    private fun alarmIntent(): PendingIntent = PendingIntent.getBroadcast(
        context, ALARM_REQUEST_CODE,
        Intent(context, ReleaseAlarmReceiver::class.java)
            .setAction(NotificationActions.RELEASE),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private companion object {
        const val ALARM_REQUEST_CODE = 1001
        const val SELFTEST_REQUEST_CODE = 9901
    }
}
