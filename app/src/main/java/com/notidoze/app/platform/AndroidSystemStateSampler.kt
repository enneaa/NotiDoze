package com.notidoze.app.platform

import android.app.NotificationManager
import android.content.Context
import android.media.AudioManager
import android.os.PowerManager
import com.notidoze.app.application.port.CalendarGateway
import com.notidoze.app.application.port.NotificationRepository
import com.notidoze.app.application.port.SystemStateSampler
import com.notidoze.app.domain.model.NotificationSnapshot
import com.notidoze.app.domain.model.SystemState

/**
 * 系统状态一次性采样：勿扰 / 铃声 / 屏幕 / 日历 / 刷屏计数。
 * 决策函数只消费采样结果，不再直接读系统服务。
 */
class AndroidSystemStateSampler(
    context: Context,
    private val notifications: NotificationRepository,
    private val calendar: CalendarGateway,
) : SystemStateSampler {

    private val context = context.applicationContext

    override suspend fun sample(
        snapshot: NotificationSnapshot,
        now: Long,
        burstWindows: Set<Int>,
        includeBurstAnchor: Boolean,
    ): SystemState {
        val burstCounts = burstWindows.associateWith { window ->
            notifications.countByPackageSince(
                snapshot.packageName,
                now - window.coerceAtLeast(1) * 60_000L,
            )
        }
        val nm = context.getSystemService(NotificationManager::class.java)
        val filter = nm.currentInterruptionFilter
        val dndActive = filter != NotificationManager.INTERRUPTION_FILTER_ALL &&
            filter != NotificationManager.INTERRUPTION_FILTER_UNKNOWN
        val ringerSilent = context.getSystemService(AudioManager::class.java)
            .ringerMode != AudioManager.RINGER_MODE_NORMAL
        val screenOn = context.getSystemService(PowerManager::class.java).isInteractive
        return SystemState(
            dndActive = dndActive,
            ringerSilent = ringerSilent,
            screenOn = screenOn,
            calendarBusyUntil = calendar.busyUntil(now),
            burstCounts = burstCounts,
            burstAnchorReleaseAt = if (includeBurstAnchor) {
                notifications.burstAnchorReleaseAt(snapshot.packageName)
            } else {
                null
            },
        )
    }
}
