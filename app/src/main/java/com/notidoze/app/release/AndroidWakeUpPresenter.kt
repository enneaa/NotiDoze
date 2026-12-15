package com.notidoze.app.release

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.notidoze.app.R
import com.notidoze.app.application.port.SettingsPort
import com.notidoze.app.application.port.WakeUpPresenter
import com.notidoze.app.domain.model.ReleaseBatch
import com.notidoze.app.platform.NotificationActions
import com.notidoze.app.util.AppUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 叫醒送达端口实现：把一批队列项还原成通知。
 * - 逐条模式：尽量恢复原图标、原时间与点击跳转，并附 打开 / 再打盹 / 忽略 按钮
 * - 摘要模式：一条 InboxStyle 通知列出全部（只提醒一次，避免复用 id 二次响铃）
 */
class AndroidWakeUpPresenter(
    context: Context,
    private val intents: PendingIntentCache,
    private val settings: SettingsPort,
) : WakeUpPresenter {

    private val context = context.applicationContext

    override suspend fun present(batch: ReleaseBatch): Boolean = withContext(Dispatchers.IO) {
        if (batch.items.isEmpty()) return@withContext true
        val nm = NotificationManagerCompat.from(context)
        if (!nm.areNotificationsEnabled()) {
            // 通知权限被关闭：无法重新送达，交由调用方标记已叫醒
            return@withContext false
        }
        NotificationChannels.ensure(context)
        val style = settings.current().releaseStyle
        try {
            if (style == 1) postDigestSummary(nm, batch) else postIndividually(nm, batch)
        } catch (_: SecurityException) {
            // 发送被系统拒绝（权限被运行时撤销等）
            return@withContext false
        }
        true
    }

    override fun cancelDelivered(id: Long) {
        try {
            NotificationManagerCompat.from(context).cancel(id.toInt())
        } catch (_: Exception) {
        }
    }

    override fun cancelSummary() {
        try {
            NotificationManagerCompat.from(context).cancel(SUMMARY_NOTIFY_ID)
        } catch (_: Exception) {
        }
    }

    /** 逐条还原：尽量恢复原图标、原时间与点击跳转 */
    private fun postIndividually(nm: NotificationManagerCompat, batch: ReleaseBatch) {
        batch.items.forEach { n ->
            val contentIntent = (intents.get(n.key) as? PendingIntent)
                ?: sourceAppIntent(n.packageName)
                ?: defaultOpenIntent()
            // 规则静音 → 静音渠道；原渠道静音 → 静默还原渠道；否则有声默认渠道
            val channelId = when {
                n.muted -> NotificationChannels.MUTE
                n.originSilent -> NotificationChannels.RELEASE_SILENT
                else -> NotificationChannels.RELEASE
            }
            val builder = NotificationCompat.Builder(context, channelId)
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
            // 快捷按钮：打开 / 再打盹 10 分钟 / 忽略（静音重发不加快捷按钮）
            if (!n.muted) {
                builder.addAction(0, context.getString(R.string.open), contentIntent)
                builder.addAction(
                    0,
                    context.getString(R.string.action_snooze10),
                    actionPendingIntent(n.id, NotificationActions.SNOOZE10),
                )
                builder.addAction(
                    0,
                    context.getString(R.string.action_dismiss),
                    actionPendingIntent(n.id, NotificationActions.DISMISS),
                )
            }
            AppUtils.appIconBitmap(context, n.packageName)?.let { builder.setLargeIcon(it) }
            nm.notify(n.id.toInt(), builder.build())
        }
        if (batch.size > 1) {
            val summary = NotificationCompat.Builder(context, summaryChannel(batch))
                .setSmallIcon(R.drawable.ic_stat)
                .setContentTitle(context.getString(R.string.group_summary_title, batch.size))
                .setGroup(GROUP_KEY)
                .setGroupSummary(true)
                .setAutoCancel(true)
                // 分组摘要只是容器：复用固定 id，重复叫醒不二次响铃
                .setOnlyAlertOnce(true)
                // 分组摘要也要可点击，否则逐条模式点摘要没有任何响应
                .setContentIntent(defaultOpenIntent())
            nm.notify(SUMMARY_NOTIFY_ID, summary.build())
        }
    }

    /** 合并摘要：一条 InboxStyle 通知列出全部 */
    private fun postDigestSummary(nm: NotificationManagerCompat, batch: ReleaseBatch) {
        val style = NotificationCompat.InboxStyle()
        batch.items.take(8).forEach { n ->
            style.addLine("${n.appName}: ${n.title.ifBlank { n.text }}")
        }
        if (batch.size > 8) {
            style.setSummaryText(context.getString(R.string.summary_more, batch.size - 8))
        }
        val builder = NotificationCompat.Builder(context, summaryChannel(batch))
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle(context.getString(R.string.summary_title, batch.size))
            .setStyle(style)
            .setAutoCancel(true)
            // 摘要复用固定通知 id：只提醒一次，避免多批叫醒叠加二次响铃
            .setOnlyAlertOnce(true)
            .setContentIntent(defaultOpenIntent())
        nm.notify(SUMMARY_NOTIFY_ID, builder.build())
    }

    /** 摘要渠道：只要有一条会被有声叫醒就用有声渠道，全部静音才走静默渠道 */
    private fun summaryChannel(batch: ReleaseBatch): String =
        if (batch.hasAudible) NotificationChannels.RELEASE else NotificationChannels.RELEASE_SILENT

    /** 点击跳转源应用（进程重启后 PendingIntent 缓存失效时的回退） */
    private fun sourceAppIntent(pkg: String): PendingIntent? {
        val intent = AppUtils.launchIntent(context, pkg) ?: return null
        return PendingIntent.getActivity(
            context, pkg.hashCode(), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    /** 快捷按钮的广播 PendingIntent（动作不同 → filterEquals 不同 → 互不覆盖） */
    private fun actionPendingIntent(id: Long, action: String): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            (id * 2 + if (action == NotificationActions.DISMISS) 1L else 0L).toInt(),
            Intent(context, NotificationActionReceiver::class.java)
                .setAction(action)
                .putExtra(NotificationActions.EXTRA_NOTIFY_ID, id),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    private fun defaultOpenIntent(): PendingIntent {
        val intent = context.packageManager.getLaunchIntentForPackage(context.packageName)
            ?: Intent()
        return PendingIntent.getActivity(
            context, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    companion object {
        const val GROUP_KEY = "com.notidoze.app.WOKEN"
        const val SUMMARY_NOTIFY_ID = Int.MAX_VALUE - 1
    }
}
