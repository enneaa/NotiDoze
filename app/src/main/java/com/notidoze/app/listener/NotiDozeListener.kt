package com.notidoze.app.listener

import android.app.Notification
import android.app.NotificationManager
import android.content.ComponentName
import android.service.notification.NotificationListenerService
import android.service.notification.NotificationListenerService.RankingMap
import android.service.notification.StatusBarNotification
import com.notidoze.app.NotiDozeApp
import com.notidoze.app.data.ACTION_DISCARD
import com.notidoze.app.data.ACTION_MUTE
import com.notidoze.app.data.ACTION_NAP
import com.notidoze.app.data.ACTION_PASS
import com.notidoze.app.data.NotificationEntity
import com.notidoze.app.data.Reasons
import com.notidoze.app.data.STATUS_CANCELLED
import com.notidoze.app.data.STATUS_NAPPING
import com.notidoze.app.data.STATUS_PASSED
import com.notidoze.app.data.STATUS_RELEASED
import com.notidoze.app.release.PlaceholderNotifier
import com.notidoze.app.release.ReleaseManager
import com.notidoze.app.util.AppUtils
import com.notidoze.app.util.DecisionLog
import com.notidoze.app.util.WidgetUpdater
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
 * 核心监听服务（全量记录）：
 * 收到通知 → 先撤下（最小化可见时间）→ 全量入库 → 按规则决定：打盹 / 静音 / 清除 / 放行。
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
        val now = System.currentTimeMillis()
        val settings = container.settings.current()
        val originSilent = isOriginChannelSilent(sbn)
        // 高优先级判定改用 RankingMap 的 importance（Notification.priority 已废弃）
        val highImportance =
            rankingImportance(sbn, rankingMap) >= NotificationManager.IMPORTANCE_HIGH
        val decision = container.ruleEngine.evaluate(sbn, settings, now, highImportance)
        val action = decision.action

        val extras = sbn.notification.extras
        // 先缓存跳转意图，保证叫醒时还能直达原会话
        if (action == ACTION_NAP || action == ACTION_MUTE) {
            container.intentCache.put(sbn.key, sbn.notification.contentIntent)
        }

        val entity = NotificationEntity(
            key = sbn.key,
            packageName = sbn.packageName,
            appName = AppUtils.appLabel(this, sbn.packageName),
            title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: "",
            text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString() ?: "",
            bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString(),
            category = sbn.notification.category,
            postedAt = now,
            releaseAt = decision.releaseAt,
            status = when (action) {
                ACTION_NAP -> STATUS_NAPPING
                ACTION_DISCARD -> STATUS_CANCELLED
                // 静音 = 已叫醒（静音重发），不要先记「已放行」再被覆盖
                ACTION_MUTE -> STATUS_RELEASED
                else -> STATUS_PASSED
            },
            muted = action == ACTION_MUTE,
            burst = decision.burst,
            originSilent = originSilent,
            reason = decision.reason,
        )
        DecisionLog.log(sbn.packageName, entity.appName, action, decision.reason)
        // 先落库再撤下：保证即使进程意外结束也不会丢失这条消息
        val id = container.database.digestDao().record(entity)

        if (action == ACTION_PASS) return

        // 撤下原通知并校验；失败说明通知其实仍在栏里，记录改判为已放行
        if (!cancelAndVerify(sbn)) {
            container.database.digestDao().update(
                entity.copy(id = id, status = STATUS_PASSED, reason = Reasons.CANCEL_FAILED)
            )
            DecisionLog.log(sbn.packageName, entity.appName, ACTION_PASS, Reasons.CANCEL_FAILED)
            return
        }

        when (action) {
            ACTION_NAP -> {
                ReleaseManager.scheduleNext(this)
                WidgetUpdater.update(this)
                PlaceholderNotifier.update(this)
            }

            ACTION_MUTE -> {
                // 静音 = 撤下原通知，立即用无声渠道重发
                ReleaseManager.releaseNow(this, listOf(id))
            }
        }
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
    private suspend fun cancelAndVerify(sbn: StatusBarNotification): Boolean {
        markSelfCancelled(sbn.key)
        try {
            cancelNotification(sbn.key)
        } catch (_: Exception) {
        }
        if (!isStillActive(sbn.key)) return true
        delay(150)
        try {
            cancelNotification(sbn.key)
        } catch (_: Exception) {
        }
        return !isStillActive(sbn.key)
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
            container.database.digestDao().markCancelled(sbn.key)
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
