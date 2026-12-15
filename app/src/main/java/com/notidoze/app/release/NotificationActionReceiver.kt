package com.notidoze.app.release

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.notidoze.app.platform.NotificationActions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * 叫醒通知上的快捷按钮：再打盹 10 分钟 / 忽略。
 * 按通知 id 执行对应动作并刷新调度、小部件与占位通知。
 */
class NotificationActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getLongExtra(NotificationActions.EXTRA_NOTIFY_ID, -1L)
        if (id <= 0) return
        val result = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                when (intent.action) {
                    NotificationActions.SNOOZE10 -> ReleaseManager.snooze(
                        context, listOf(id),
                        System.currentTimeMillis() + 10 * 60_000L,
                    )
                    NotificationActions.DISMISS -> ReleaseManager.dismissNow(context, listOf(id))
                }
            } finally {
                result.finish()
            }
        }
    }
}
