package com.notidoze.app.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.notidoze.app.NotiDozeApp
import com.notidoze.app.R
import com.notidoze.app.release.ReleaseManager
import com.notidoze.app.util.WidgetUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * 桌面小部件：
 * 展示「打盹中 N 条 · 下次叫醒 HH:mm」，并提供「全部叫醒」一键按钮。
 */
class NotiDozeWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val result = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                // 冷启动补偿：进程可能刚被拉起，先叫醒逾期项并重排闹钟（onTrigger 内会刷新小部件）
                ReleaseManager.onTrigger(context)
            } finally {
                result.finish()
            }
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action != ACTION_WAKE_ALL) return
        val result = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val container = (context.applicationContext as NotiDozeApp).container
                val ids = container.notifications.observePending().first().map { it.id }
                ReleaseManager.releaseNow(context, ids)
                WidgetUpdater.update(context)
            } finally {
                result.finish()
            }
        }
    }

    companion object {
        const val ACTION_WAKE_ALL = "com.notidoze.app.action.WIDGET_WAKE_ALL"

        /** 小部件按钮的 PendingIntent（供布局/测试复用） */
        fun wakeAllPendingIntent(context: Context): android.app.PendingIntent =
            android.app.PendingIntent.getBroadcast(
                context, 0,
                Intent(context, NotiDozeWidgetProvider::class.java).setAction(ACTION_WAKE_ALL),
                android.app.PendingIntent.FLAG_UPDATE_CURRENT or
                    android.app.PendingIntent.FLAG_IMMUTABLE,
            )
    }
}
