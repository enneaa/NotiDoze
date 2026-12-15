package com.notidoze.app.platform

import android.app.Notification
import android.content.Context
import android.service.notification.StatusBarNotification
import com.notidoze.app.domain.model.NotificationSnapshot
import com.notidoze.app.util.AppUtils

/**
 * 通知快照工厂：把 StatusBarNotification 的 extras / 分类 / 常驻标记
 * 一次性解析成 domain 模型，避免 listener 与决策引擎各自解析一遍。
 */
class NotificationSnapshotFactory(context: Context) {

    private val context = context.applicationContext

    fun from(
        sbn: StatusBarNotification,
        highImportance: Boolean,
        channelSilent: Boolean,
    ): NotificationSnapshot {
        val extras = sbn.notification.extras
        return NotificationSnapshot(
            key = sbn.key,
            packageName = sbn.packageName,
            appName = AppUtils.appLabel(context, sbn.packageName),
            title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: "",
            text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString() ?: "",
            bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString(),
            category = sbn.notification.category,
            postedAt = System.currentTimeMillis(),
            channelSilent = channelSilent,
            highImportance = highImportance,
            ongoing = sbn.isOngoing,
            clearable = sbn.isClearable,
        )
    }
}
