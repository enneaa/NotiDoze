package com.notidoze.app.util

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.view.View
import android.widget.RemoteViews
import com.notidoze.app.NotiDozeApp
import com.notidoze.app.R
import com.notidoze.app.data.SESSION_FOCUS
import com.notidoze.app.data.SESSION_PAUSE
import com.notidoze.app.widget.NotiDozeWidgetProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 桌面小部件刷新：打盹中条数 + 模式/下次叫醒时间（500ms 防抖合并高频刷新）。
 * 暂停或专注会话生效时，模式行替代「下次叫醒」，避免给出误导性时间。
 */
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

        val container = (context.applicationContext as NotiDozeApp).container
        val dao = container.database.digestDao()
        val settings = container.settings.current()
        val now = System.currentTimeMillis()
        val count = dao.pendingCount()
        val next = dao.nextReleaseAt()

        val modeText = when {
            settings.sessionMode == SESSION_PAUSE && settings.sessionUntil > now ->
                context.getString(
                    R.string.widget_mode_paused_fmt,
                    TimeFmt.clock(context, settings.sessionUntil),
                )
            settings.sessionMode == SESSION_FOCUS && settings.sessionUntil > now ->
                context.getString(
                    R.string.widget_mode_focus_fmt,
                    TimeFmt.clock(context, settings.sessionUntil),
                )
            else -> null
        }
        val nextText = modeText ?: when {
            count == 0 -> context.getString(R.string.no_napping)
            next != null -> context.getString(
                R.string.next_wake_fmt,
                TimeFmt.clock(context, next),
            )
            else -> context.getString(R.string.no_napping)
        }

        val views = RemoteViews(context.packageName, R.layout.widget_notidoze)
        views.setTextViewText(R.id.widget_napping, context.getString(R.string.widget_napping_fmt, count))
        views.setTextViewText(R.id.widget_next, nextText)
        // 0 条时「全部叫醒」没有意义：隐藏按钮，避免点击后毫无反应
        views.setViewVisibility(
            R.id.widget_button,
            if (count == 0) View.GONE else View.VISIBLE,
        )
        views.setOnClickPendingIntent(
            R.id.widget_button,
            NotiDozeWidgetProvider.wakeAllPendingIntent(context),
        )
        // 文字区域点击直接打开 App
        context.packageManager.getLaunchIntentForPackage(context.packageName)?.let { launch ->
            views.setOnClickPendingIntent(
                R.id.widget_root,
                PendingIntent.getActivity(
                    context, 0, launch,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                ),
            )
        }
        mgr.updateAppWidget(ids, views)
    }
}
