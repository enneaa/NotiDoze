package com.notidoze.app.listener

import android.app.NotificationManager
import android.content.ComponentName
import android.service.notification.NotificationListenerService
import android.service.notification.NotificationListenerService.RankingMap
import android.service.notification.StatusBarNotification
import com.notidoze.app.NotiDozeApp
import com.notidoze.app.application.port.NotificationCanceller
import com.notidoze.app.release.ReleaseManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * 通知监听服务（平台适配层）：
 * 只负责采集通知快照、提供撤下能力与断线重连；
 * 决策、落库、动作执行统一交给 HandleIncomingNotification 用例。
 */
class NotiDozeListener : NotificationListenerService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** 串行化通知处理，避免防轰炸计数竞态 */
    private val handleMutex = Mutex()

    /** 由本服务主动撤下的 key（部分 ROM 不返回 REASON_LISTENER_CANCEL，用它兜底） */
    private val selfCancelled = java.util.concurrent.ConcurrentHashMap<String, Long>()

    /** 监听被系统断开后的重连退避（1s / 2s / 4s / 8s / 16s） */
    private var reconnectAttempt = 0
    private var reconnectJob: Job? = null

    private val canceller = object : NotificationCanceller {
        override suspend fun cancelAndVerify(key: String): Boolean =
            this@NotiDozeListener.cancelAndVerify(key)
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        reconnectAttempt = 0
        reconnectJob?.cancel()
        reconnectJob = null
        scope.launch { ReleaseManager.onTrigger(this@NotiDozeListener) }
    }

    /** 监听被系统断开时主动请求重连，避免整段时间的通知漏拦截 */
    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        if (reconnectJob?.isActive == true) return
        reconnectJob = scope.launch {
            while (reconnectAttempt < MAX_RECONNECT_ATTEMPTS) {
                val attempt = reconnectAttempt++
                delay(1_000L shl attempt.coerceAtMost(4))
                try {
                    requestRebind(ComponentName(this@NotiDozeListener, NotiDozeListener::class.java))
                } catch (_: Exception) {
                }
            }
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        onPosted(sbn, null)
    }

    /** 系统实际回调的是带 RankingMap 的重载，用它读取 importance 最准确 */
    override fun onNotificationPosted(sbn: StatusBarNotification, rankingMap: RankingMap) {
        onPosted(sbn, rankingMap)
    }

    private fun onPosted(sbn: StatusBarNotification, rankingMap: RankingMap?) {
        if (sbn.packageName == packageName) return
        // 逾期补偿独立执行：不阻塞本条通知的拦截，避免通知在栏里停留
        scope.launch { ReleaseManager.wakeOverdue(this@NotiDozeListener) }
        scope.launch {
            handleMutex.withLock { handle(sbn, rankingMap) }
        }
    }

    private suspend fun handle(sbn: StatusBarNotification, rankingMap: RankingMap?) {
        val container = (applicationContext as NotiDozeApp).container
        // 高优先级判定改用 RankingMap 的 importance（Notification.priority 已废弃）
        val highImportance =
            rankingImportance(sbn, rankingMap) >= NotificationManager.IMPORTANCE_HIGH
        val snapshot = container.snapshots.from(
            sbn = sbn,
            highImportance = highImportance,
            channelSilent = isOriginChannelSilent(sbn),
        )
        container.incoming.handle(
            snapshot = snapshot,
            contentIntent = sbn.notification.contentIntent,
            canceller = canceller,
        )
    }

    /** 原通知渠道是否静音（importance <= LOW）；读取失败按「有声」处理，避免误吞提示音 */
    private fun isOriginChannelSilent(sbn: StatusBarNotification): Boolean {
        val channelId = sbn.notification.channelId ?: return false
        return try {
            // NotificationListenerService 只提供按包名取全部渠道，等价于定位指定 channelId
            val channel = getNotificationChannels(sbn.packageName, sbn.user)
                ?.firstOrNull { it.id == channelId }
            channel != null && channel.importance <= NotificationManager.IMPORTANCE_LOW
        } catch (_: Exception) {
            false
        }
    }

    /** 从 RankingMap 读取重要性（取代已废弃的 Notification.priority）；读取不到按默认处理 */
    private fun rankingImportance(sbn: StatusBarNotification, map: RankingMap?): Int {
        val rankingMap = map ?: try {
            currentRanking
        } catch (_: Exception) {
            null
        } ?: return NotificationManager.IMPORTANCE_DEFAULT
        val ranking = NotificationListenerService.Ranking()
        return try {
            if (rankingMap.getRanking(sbn.key, ranking)) ranking.importance
            else NotificationManager.IMPORTANCE_DEFAULT
        } catch (_: Exception) {
            NotificationManager.IMPORTANCE_DEFAULT
        }
    }

    /**
     * 撤下通知并校验结果。
     * 部分 ROM 的 cancelNotification 会静默失败（分组摘要、被应用立即重发等），
     * 这里在首次失败后短暂等待再试一次，仍失败则返回 false。
     */
    private suspend fun cancelAndVerify(key: String): Boolean {
        markSelfCancelled(key)
        try {
            cancelNotification(key)
        } catch (_: Exception) {
        }
        if (!isStillActive(key)) return true
        delay(150)
        try {
            cancelNotification(key)
        } catch (_: Exception) {
        }
        return !isStillActive(key)
    }

    private fun markSelfCancelled(key: String) {
        val now = android.os.SystemClock.elapsedRealtime()
        if (selfCancelled.size > 200) {
            selfCancelled.entries.removeAll { now - it.value > 30_000L }
        }
        selfCancelled[key] = now
    }

    /** 通知是否仍存在于通知栏；无法查询时按“已撤下”处理 */
    private fun isStillActive(key: String): Boolean {
        val active = try {
            activeNotifications
        } catch (_: Exception) {
            null
        } ?: return false
        return active.any { it.key == key }
    }

    override fun onNotificationRemoved(
        sbn: StatusBarNotification,
        rankingMap: RankingMap,
        reason: Int,
    ) {
        super.onNotificationRemoved(sbn, rankingMap, reason)
        // 自己撤下的（打盹/静音动作）不算被移除
        if (reason == REASON_LISTENER_CANCEL) return
        val at = selfCancelled.remove(sbn.key)
        if (at != null && android.os.SystemClock.elapsedRealtime() - at < 30_000L) return
        scope.launch {
            val container = (applicationContext as NotiDozeApp).container
            if (container.settings.current().wakeOnOriginalRemove) {
                // 原应用撤回仍叫醒：保持打盹状态不动
                return@launch
            }
            container.notifications.markWithdrawn(sbn.key)
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private companion object {
        const val MAX_RECONNECT_ATTEMPTS = 5
    }
}
