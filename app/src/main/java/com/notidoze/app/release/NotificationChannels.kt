package com.notidoze.app.release

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import com.notidoze.app.R

/** 通知渠道端口：叫醒（有声 / 静默）、静音、占位通知 */
object NotificationChannels {

    const val RELEASE = "notidoze_release_v2"
    /** 原通知渠道本身就是静音时，用这条低重要性渠道还原，避免把静音通知变成有声 */
    const val RELEASE_SILENT = "notidoze_release_silent_v2"
    const val MUTE = "notidoze_mute"

    /** 旧版叫醒渠道：用户可能自定义过，统一废弃（接受其自定义设置丢失） */
    private const val LEGACY_RELEASE = "notidoze_release"

    fun ensure(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(RELEASE) == null) {
            nm.createNotificationChannel(
                NotificationChannel(
                    RELEASE,
                    context.getString(R.string.channel_release),
                    NotificationManager.IMPORTANCE_DEFAULT,
                ).apply {
                    description = context.getString(R.string.channel_release_desc)
                }
            )
        }
        if (nm.getNotificationChannel(RELEASE_SILENT) == null) {
            nm.createNotificationChannel(
                NotificationChannel(
                    RELEASE_SILENT,
                    context.getString(R.string.channel_release_silent),
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    description = context.getString(R.string.channel_release_silent_desc)
                    setSound(null, null)
                    enableVibration(false)
                }
            )
        }
        if (nm.getNotificationChannel(MUTE) == null) {
            nm.createNotificationChannel(
                NotificationChannel(
                    MUTE,
                    context.getString(R.string.channel_mute),
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    description = context.getString(R.string.channel_mute_desc)
                    setSound(null, null)
                    enableVibration(false)
                }
            )
        }
        if (nm.getNotificationChannel(PlaceholderNotifier.CHANNEL_PLACEHOLDER) == null) {
            nm.createNotificationChannel(
                NotificationChannel(
                    PlaceholderNotifier.CHANNEL_PLACEHOLDER,
                    context.getString(R.string.channel_placeholder),
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    description = context.getString(R.string.channel_placeholder_desc)
                    setSound(null, null)
                    enableVibration(false)
                }
            )
        }
        // 删除旧渠道（用户设置无法迁移，按计划接受丢失）
        try {
            if (nm.getNotificationChannel(LEGACY_RELEASE) != null) {
                nm.deleteNotificationChannel(LEGACY_RELEASE)
            }
        } catch (_: Exception) {
        }
    }
}
