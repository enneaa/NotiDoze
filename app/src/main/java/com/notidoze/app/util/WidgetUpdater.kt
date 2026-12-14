package com.notidoze.app.util

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.widget.RemoteViews
import com.notidoze.app.NotiDozeApp
import com.notidoze.app.R
import com.notidoze.app.widget.NotiDozeWidgetProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 桌面小部件刷新：打盹中条数 + 下次叫醒时间（500ms 防抖合并高频刷新） */
object WidgetUpdater {

    private val scope = CoroutineScope(Dispatchers.IO)
    private val lock = Any()
    private var lastAt = 0L
    private var pending: Job? = null

    suspend fun update(context: Context) {
        val appCtx = context.applicationContext
        synchronized(lock) {
            val now = System.currentTimeMillis()
            if (now - lastAt < 500) {
                // 高频调用：丢掉本次，安排一次尾部合并刷新（保证最终一致）
                if (pending?.isActive != true) {
                    pending = scope.launch {
                        delay(800)
                        synchronized(lock) { lastAt = System.currentTimeMillis() }
                        reallyUpdate(appCtx)
                    }
                }
                return
            }
            lastAt = now
        }
        reallyUpdate(appCtx)
    }

    private suspend fun reallyUpdate(context: Context) = withContext(Dispatchers.IO) {
        val mgr = AppWidgetManager.getInstance(context) ?: return@withContext
        val ids = mgr.getAppWidgetIds(
            ComponentName(context, NotiDozeWidgetProvider::class.java)
        )
        if (ids.isEmpty()) return@withContext

        val dao = (context.applicationContext as NotiDozeApp).container.database.digestDao()
        val count = dao.pendingCount()
        val next = dao.nextReleaseAt()
        val nextText = if (count == 0) {
            context.getString(R.string.no_napping)
        } else {
            next?.let {
                context.getString(
                    R.string.next_wake_fmt,
                    SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(it)),
                )
            } ?: context.getString(R.string.no_napping)
        }

        val views = RemoteViews(context.packageName, R.layout.widget_notidoze)
        views.setTextViewText(R.id.widget_napping, context.getString(R.string.widget_napping_fmt, count))
        views.setTextViewText(R.id.widget_next, nextText)
        views.setOnClickPendingIntent(
            R.id.widget_button,
            NotiDozeWidgetProvider.wakeAllPendingIntent(context),
        )
        mgr.updateAppWidget(ids, views)
    }
}
