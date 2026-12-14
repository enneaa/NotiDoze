package com.notidoze.app.release

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.notidoze.app.NotiDozeApp
import com.notidoze.app.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 替身通知：打盹期间在状态栏保留一条低重要性占位提示，
 * 避免用户以为通知丢失；无打盹内容且未暂停时自动消失。
 */
object PlaceholderNotifier {

    const val CHANNEL_PLACEHOLDER = "notidoze_placeholder"
    const val PLACEHOLDER_ID = Int.MAX_VALUE - 2

    suspend fun update(context: Context) = withContext(Dispatchers.IO) {
        val container = (context.applicationContext as NotiDozeApp).container
        val settings = container.settings.current()
        val dao = container.database.digestDao()
        val count = dao.pendingCount()
        val paused = settings.sessionMode == com.notidoze.app.data.SESSION_PAUSE &&
            settings.sessionUntil > System.currentTimeMillis()

        if (!settings.placeholderEnabled || (!paused && count == 0)) {
            NotificationManagerCompat.from(context).cancel(PLACEHOLDER_ID)
            return@withContext
        }

        val next = dao.nextReleaseAt()
        val title = if (paused) {
            context.getString(R.string.placeholder_paused)
        } else {
            context.getString(R.string.placeholder_stored_fmt, count)
        }
        val text = when {
            paused -> context.getString(R.string.placeholder_paused_desc)
            next == null -> context.getString(R.string.placeholder_tap_view)
            else -> context.getString(
                R.string.next_wake_fmt,
                SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(next)),
            )
        }
        val openApp = PendingIntent.getActivity(
            context, 0,
            context.packageManager.getLaunchIntentForPackage(context.packageName) ?: Intent(),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val builder = NotificationCompat.Builder(context, CHANNEL_PLACEHOLDER)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setShowWhen(false)
            .setContentIntent(openApp)
        try {
            NotificationManagerCompat.from(context).notify(PLACEHOLDER_ID, builder.build())
        } catch (_: SecurityException) {
        }
    }

    fun cancel(context: Context) {
        try {
            NotificationManagerCompat.from(context).cancel(PLACEHOLDER_ID)
        } catch (_: Exception) {
        }
    }
}
