package com.notidoze.app.release

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.notidoze.app.NotiDozeApp
import com.notidoze.app.R
import com.notidoze.app.data.NotificationEntity
import com.notidoze.app.data.STATUS_RELEASED
import com.notidoze.app.util.AppUtils
import com.notidoze.app.util.WidgetUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * 叫醒与调度：
 * - 闹钟到点 → 叫醒所有 releaseAt <= now 的打盹中通知 → 按剩余队列重排下一次闹钟
 * - 开机 / 监听服务重连 → 叫醒逾期通知并恢复闹钟
 * - 手动：立即叫醒（releaseNow）/ 再打盹一会儿（snooze）
 */
object ReleaseManager {

    const val CHANNEL_RELEASE = "notidoze_release"
    const val CHANNEL_MUTE = "notidoze_mute"
    const val GROUP_KEY = "com.notidoze.app.WOKEN"
    const val ACTION_RELEASE = "com.notidoze.app.action.WAKE_UP"
    const val ACTION_SELFTEST = "com.notidoze.app.action.SELFTEST"
    const val ACTION_SNOOZE10 = "com.notidoze.app.action.SNOOZE_10"
    const val ACTION_DISMISS = "com.notidoze.app.action.DISMISS"
    const val EXTRA_NOTIFY_ID = "notify_id"

    private const val ALARM_REQUEST_CODE = 1001
    private const val SELFTEST_REQUEST_CODE = 9901
    private const val SUMMARY_NOTIFY_ID = Int.MAX_VALUE - 1

    /**
     * 串行化「读队列 → 代发 → 标记状态」，
     * 避免闹钟触发、监听重连与新通知兜底补偿并发执行时同一条通知被叫醒两次。
     */
    private val releaseMutex = Mutex()

    // ── 诊断数据（进程内存）：闹钟链路是否正常工作的观测面 ──
    @Volatile var lastAlarmSetAt: Long = 0L
    @Volatile var lastAlarmTargetAt: Long = 0L
    @Volatile var lastAlarmTriggerAt: Long = 0L

    /** 设置一次 2 秒后的自检闹钟（requestCode 独立，不影响真实叫醒闹钟） */
    fun selfTestAlarm(context: Context) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val pi = PendingIntent.getBroadcast(
            context, SELFTEST_REQUEST_CODE,
            Intent(context, ReleaseAlarmReceiver::class.java).setAction(ACTION_SELFTEST),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        am.setExactAndAllowWhileIdle(
            AlarmManager.ELAPSED_REALTIME_WAKEUP,
            SystemClock.elapsedRealtime() + 2_000L,
            pi,
        )
    }

    fun ensureChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL_RELEASE) == null) {
            val ch = NotificationChannel(
                CHANNEL_RELEASE,
                context.getString(R.string.channel_release),
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = context.getString(R.string.channel_release_desc)
                setSound(null, null)
                enableVibration(false)
            }
            nm.createNotificationChannel(ch)
        }
        if (nm.getNotificationChannel(CHANNEL_MUTE) == null) {
            val ch = NotificationChannel(
                CHANNEL_MUTE,
                context.getString(R.string.channel_mute),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = context.getString(R.string.channel_mute_desc)
                setSound(null, null)
                enableVibration(false)
            }
            nm.createNotificationChannel(ch)
        }
        if (nm.getNotificationChannel(PlaceholderNotifier.CHANNEL_PLACEHOLDER) == null) {
            val ch = NotificationChannel(
                PlaceholderNotifier.CHANNEL_PLACEHOLDER,
                context.getString(R.string.channel_placeholder),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = context.getString(R.string.channel_placeholder_desc)
                setSound(null, null)
                enableVibration(false)
            }
            nm.createNotificationChannel(ch)
        }
    }

    /**
     * 新通知到达时的轻量补偿：只叫醒逾期项（闹钟被延迟/吞掉时的兜底通道）。
     * 不做清理与全量维护，避免拖慢本条通知的拦截。
     */
    suspend fun wakeOverdue(context: Context) = withContext(Dispatchers.IO) {
        releaseMutex.withLock {
            val container = (context.applicationContext as NotiDozeApp).container
            val dao = container.database.digestDao()
            val now = System.currentTimeMillis()
            val dueList = dao.due(now)
            if (dueList.isEmpty()) return@withContext
            release(context, dueList, now)
            scheduleNext(context)
            WidgetUpdater.update(context)
            PlaceholderNotifier.update(context)
        }
    }

    /** 叫醒所有到期通知，并按保留天数清理历史、重新调度 */
    suspend fun onTrigger(context: Context) = withContext(Dispatchers.IO) {
        releaseMutex.withLock {
            val container = (context.applicationContext as NotiDozeApp).container
            val dao = container.database.digestDao()
            val now = System.currentTimeMillis()
            val dueList = dao.due(now)
            if (dueList.isNotEmpty()) release(context, dueList, now)
            val keepDays = container.settings.current().keepHistoryDays
            if (keepDays > 0) {
                dao.purgeOlderThan(now - keepDays * 24L * 60 * 60 * 1000)
            }
            scheduleNext(context)
            WidgetUpdater.update(context)
            PlaceholderNotifier.update(context)
        }
    }

    /** 立即叫醒指定通知（手动触发，无视网格） */
    suspend fun releaseNow(context: Context, ids: List<Long>) = withContext(Dispatchers.IO) {
        releaseMutex.withLock {
            if (ids.isEmpty()) return@withContext
            val container = (context.applicationContext as NotiDozeApp).container
            val dao = container.database.digestDao()
            val items = dao.byIds(ids)
            if (items.isNotEmpty()) release(context, items, System.currentTimeMillis())
            scheduleNext(context)
            WidgetUpdater.update(context)
            PlaceholderNotifier.update(context)
        }
    }

    /** 丢弃：撤掉代发的通知并标记为已撤回（叫醒通知上的「忽略」/历史详情） */
    suspend fun dismissNow(context: Context, ids: List<Long>) = withContext(Dispatchers.IO) {
        releaseMutex.withLock {
            if (ids.isEmpty()) return@withContext
            val container = (context.applicationContext as NotiDozeApp).container
            val dao = container.database.digestDao()
            val items = dao.byIds(ids)
            items.forEach { n ->
                try {
                    NotificationManagerCompat.from(context).cancel(n.id.toInt())
                } catch (_: Exception) {
                }
            }
            dao.markCancelledByIds(ids)
            cancelGroupSummary(context)
            scheduleNext(context)
            WidgetUpdater.update(context)
            PlaceholderNotifier.update(context)
        }
    }

    /** 再打盹一会儿：重新入队；已叫醒的先撤掉我们代发的那条 */
    suspend fun snooze(context: Context, ids: List<Long>, releaseAt: Long) =
        withContext(Dispatchers.IO) {
            releaseMutex.withLock {
                if (ids.isEmpty()) return@withContext
                val container = (context.applicationContext as NotiDozeApp).container
                val dao = container.database.digestDao()
                val items = dao.byIds(ids)
                items.filter { it.status == STATUS_RELEASED }.forEach { n ->
                    try {
                        NotificationManagerCompat.from(context).cancel(n.id.toInt())
                    } catch (_: Exception) {
                    }
                }
                dao.snooze(ids, releaseAt)
                cancelGroupSummary(context)
                scheduleNext(context)
                WidgetUpdater.update(context)
                PlaceholderNotifier.update(context)
            }
        }

    /** 用户通过快捷按钮/历史操作逐条处理通知后，撤掉可能残留的分组摘要 */
    private fun cancelGroupSummary(context: Context) {
        try {
            NotificationManagerCompat.from(context).cancel(SUMMARY_NOTIFY_ID)
        } catch (_: Exception) {
        }
    }

    private suspend fun release(context: Context, items: List<NotificationEntity>, now: Long) {
        val container = (context.applicationContext as NotiDozeApp).container
        val nm = NotificationManagerCompat.from(context)
        if (!nm.areNotificationsEnabled()) {
            // 通知权限被关闭：无法重新送达，标记已叫醒以免队列空转（闹钟反复触发）
            container.database.digestDao().markReleased(items.map { it.id }, now)
            container.intentCache.removeKeys(items.map { it.key })
            return
        }
        ensureChannels(context)
        val settings = container.settings.current()
        try {
            if (settings.releaseStyle == 1) {
                postDigestSummary(context, nm, items)
            } else {
                postIndividually(context, nm, items)
            }
        } catch (_: SecurityException) {
            // 发送被系统拒绝（权限被运行时撤销等）：同样标记已叫醒，
            // 否则队尾会一直停在过期状态，闹钟被反复设为“立即触发”形成死循环
            container.database.digestDao().markReleased(items.map { it.id }, now)
            container.intentCache.removeKeys(items.map { it.key })
            return
        }
        container.database.digestDao().markReleased(items.map { it.id }, now)
        container.intentCache.removeKeys(items.map { it.key })
    }

    /** 逐条还原：尽量恢复原图标、原时间与点击跳转 */
    private fun postIndividually(
        context: Context,
        nm: NotificationManagerCompat,
        items: List<NotificationEntity>,
    ) {
        val container = (context.applicationContext as NotiDozeApp).container
        items.forEach { n ->
            val contentIntent = container.intentCache.get(n.key)
                ?: sourceAppIntent(context, n.packageName)
                ?: defaultOpenIntent(context)
            val builder = NotificationCompat.Builder(
                context,
                if (n.muted) CHANNEL_MUTE else CHANNEL_RELEASE,
            )
                .setSmallIcon(R.drawable.ic_stat)
                .setContentTitle(n.title.ifBlank { n.appName })
                .setContentText(n.text)
                .setSubText(n.appName)
                .setWhen(n.postedAt)
                .setShowWhen(true)
                .setAutoCancel(true)
                .setGroup(GROUP_KEY)
                .setContentIntent(contentIntent)
            if (!n.bigText.isNullOrBlank()) {
                builder.setStyle(NotificationCompat.BigTextStyle().bigText(n.bigText))
            }
            // 快捷按钮：再打盹 10 分钟 / 忽略（静音重发不加快捷按钮）
            if (!n.muted) {
                builder.addAction(
                    0,
                    context.getString(R.string.action_snooze10),
                    actionPendingIntent(context, n.id, ACTION_SNOOZE10),
                )
                builder.addAction(
                    0,
                    context.getString(R.string.action_dismiss),
                    actionPendingIntent(context, n.id, ACTION_DISMISS),
                )
            }
            AppUtils.appIconBitmap(context, n.packageName)?.let { builder.setLargeIcon(it) }
            nm.notify(n.id.toInt(), builder.build())
        }
        if (items.size > 1) {
            val summary = NotificationCompat.Builder(context, CHANNEL_RELEASE)
                .setSmallIcon(R.drawable.ic_stat)
                .setContentTitle(context.getString(R.string.group_summary_title, items.size))
                .setGroup(GROUP_KEY)
                .setGroupSummary(true)
                .setAutoCancel(true)
            nm.notify(SUMMARY_NOTIFY_ID, summary.build())
        }
    }

    /** 合并摘要：一条 InboxStyle 通知列出全部 */
    private fun postDigestSummary(
        context: Context,
        nm: NotificationManagerCompat,
        items: List<NotificationEntity>,
    ) {
        val style = NotificationCompat.InboxStyle()
        items.take(8).forEach { n ->
            style.addLine("${n.appName}: ${n.title.ifBlank { n.text }}")
        }
        if (items.size > 8) {
            style.setSummaryText(context.getString(R.string.summary_more, items.size - 8))
        }
        val builder = NotificationCompat.Builder(context, CHANNEL_RELEASE)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle(context.getString(R.string.summary_title, items.size))
            .setStyle(style)
            .setAutoCancel(true)
            .setContentIntent(defaultOpenIntent(context))
        nm.notify(SUMMARY_NOTIFY_ID, builder.build())
    }

    /** 点击跳转源应用（进程重启后 PendingIntent 缓存失效时的回退） */
    private fun sourceAppIntent(context: Context, pkg: String): PendingIntent? {
        val intent = AppUtils.launchIntent(context, pkg) ?: return null
        return PendingIntent.getActivity(
            context, pkg.hashCode(), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    /** 快捷按钮的广播 PendingIntent（动作不同 → filterEquals 不同 → 互不覆盖） */
    private fun actionPendingIntent(context: Context, id: Long, action: String): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            (id * 2 + if (action == ACTION_DISMISS) 1L else 0L).toInt(),
            Intent(context, NotificationActionReceiver::class.java)
                .setAction(action)
                .putExtra(EXTRA_NOTIFY_ID, id),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    private fun defaultOpenIntent(context: Context): PendingIntent {
        val intent = context.packageManager.getLaunchIntentForPackage(context.packageName)
            ?: Intent()
        return PendingIntent.getActivity(
            context, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    /** 按剩余队列里最早的 releaseAt 排下一次闹钟；队列为空则取消 */
    suspend fun scheduleNext(context: Context) = withContext(Dispatchers.IO) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return@withContext
        val pi = alarmIntent(context)
        val next = (context.applicationContext as NotiDozeApp)
            .container.database.digestDao().nextReleaseAt()
        if (next == null) {
            am.cancel(pi)
            return@withContext
        }
        val triggerAt = SystemClock.elapsedRealtime() +
            (next - System.currentTimeMillis()).coerceAtLeast(0L)
        val canExact = Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()
        if (canExact) {
            am.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAt, pi)
        } else {
            am.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAt, pi)
        }
        lastAlarmSetAt = System.currentTimeMillis()
        lastAlarmTargetAt = next
    }

    private fun alarmIntent(context: Context): PendingIntent =
        PendingIntent.getBroadcast(
            context, ALARM_REQUEST_CODE,
            Intent(context, ReleaseAlarmReceiver::class.java).setAction(ACTION_RELEASE),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
}

class ReleaseAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        ReleaseManager.lastAlarmTriggerAt = System.currentTimeMillis()
        when (intent.action) {
            ReleaseManager.ACTION_SELFTEST -> return  // 自检：只记录触发时间
            ReleaseManager.ACTION_RELEASE -> Unit
            else -> return
        }
        val result = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                ReleaseManager.onTrigger(context)
            } finally {
                result.finish()
            }
        }
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            // 开机与覆盖安装都会清掉已排的闹钟，统一在这里恢复
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED -> Unit
            else -> return
        }
        val result = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                ReleaseManager.onTrigger(context)
            } finally {
                result.finish()
            }
        }
    }
}
