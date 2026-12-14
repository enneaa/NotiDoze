package com.notidoze.app.release

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.notidoze.app.NotiDozeApp
import com.notidoze.app.data.SESSION_FOCUS
import com.notidoze.app.data.SESSION_PAUSE
import com.notidoze.app.platform.NotificationActions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * 叫醒与调度门面：保留既有调用点（UI / 磁贴 / 小部件 / 接收器），
 * 实际实现拆分到 [com.notidoze.app.application.WakeUpCoordinator]（队列与发布）、
 * [com.notidoze.app.application.SessionCoordinator]（会话）、
 * [AndroidAlarmScheduler]（闹钟）与 [NotificationChannels]（渠道）。
 */
object ReleaseManager {

    fun ensureChannels(context: Context) = NotificationChannels.ensure(context)

    suspend fun wakeOverdue(context: Context) =
        container(context).wakeUp.wakeOverdue()

    /** 叫醒所有到期通知，并按保留天数清理历史、重新调度 */
    suspend fun onTrigger(context: Context) {
        val container = container(context)
        // 过期会话先归一化，避免「专注已结束却仍显示生效」
        container.sessions.checkpoint()
        container.wakeUp.onTrigger()
    }

    /** 立即叫醒指定通知（手动触发，无视网格） */
    suspend fun releaseNow(context: Context, ids: List<Long>) =
        container(context).wakeUp.releaseNow(ids)

    /** 丢弃：撤掉代发的通知并标记为已撤回 */
    suspend fun dismissNow(context: Context, ids: List<Long>) =
        container(context).wakeUp.dismiss(ids)

    /** 再打盹一会儿：重新入队 */
    suspend fun snooze(context: Context, ids: List<Long>, releaseAt: Long) =
        container(context).wakeUp.snooze(ids, releaseAt)

    /** 统一会话入口：首页、磁贴都走这里（状态机内部自动开启总闸并清队列） */
    suspend fun applySession(context: Context, mode: Int, until: Long) {
        val sessions = container(context).sessions
        when (mode) {
            SESSION_PAUSE -> sessions.pause(until)
            SESSION_FOCUS -> sessions.focus(until)
            else -> sessions.end()
        }
    }

    /** 总闸：关闭时立即叫醒全部打盹项（状态机副作用） */
    suspend fun setMaster(context: Context, enabled: Boolean) =
        container(context).sessions.setMaster(enabled)

    suspend fun reschedule(context: Context) = container(context).wakeUp.reschedule()

    suspend fun scheduleNext(context: Context) = container(context).wakeUp.scheduleNext()

    private fun container(context: Context) =
        (context.applicationContext as NotiDozeApp).container
}

class ReleaseAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val container = (context.applicationContext as NotiDozeApp).container
        container.alarms.markTriggered()
        when (intent.action) {
            NotificationActions.SELFTEST -> return  // 自检：只记录触发时间
            NotificationActions.RELEASE -> Unit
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
            // 开机、覆盖安装、改时间/时区都会让已排的闹钟失效，统一在这里恢复
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED -> Unit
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
