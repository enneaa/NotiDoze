package com.notidoze.app.application

import com.notidoze.app.application.port.AlarmScheduler
import com.notidoze.app.application.port.DisplayPort
import com.notidoze.app.application.port.IntentMemorizer
import com.notidoze.app.application.port.NotificationRepository
import com.notidoze.app.application.port.WakeUpPresenter
import com.notidoze.app.data.SettingsRepository
import com.notidoze.app.domain.model.NotificationRecord
import com.notidoze.app.domain.model.ReleaseBatch
import com.notidoze.app.domain.model.RecordStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 叫醒与队列编排：串行化「读队列 → 送达 → 标记状态 → 重排闹钟」。
 *
 * - [wakeOverdue] 用单飞标记合并并发调用，避免每条新通知都叠加一次队列读
 * - [markReleased] 幂等（仅打盹中 → 已叫醒），重复触发不会二次送达
 * - 闹钟、送达、外部展示都由端口注入，本身不碰 Android API
 */
class WakeUpCoordinator(
    private val notifications: NotificationRepository,
    private val settings: SettingsRepository,
    private val presenter: WakeUpPresenter,
    private val alarms: AlarmScheduler,
    private val display: DisplayPort,
    private val intents: IntentMemorizer,
) {

    private val mutex = Mutex()
    private val overdueRunning = AtomicBoolean(false)

    /** 闹钟到点 / 冷启动补偿：叫醒到期项 + 清理历史 + 重排闹钟 */
    suspend fun onTrigger(now: Long = System.currentTimeMillis()) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val due = notifications.due(now)
            if (due.isNotEmpty()) releaseLocked(due, now)
            val keepDays = settings.current().keepHistoryDays
            if (keepDays > 0) {
                notifications.purgeOlderThan(now - keepDays * 24L * 60 * 60 * 1000)
            }
            scheduleLocked()
            display.refresh()
        }
    }

    /**
     * 新通知到达时的轻量补偿：只叫醒逾期项（闹钟被延迟/吞掉时的兜底通道）。
     * 并发调用合并为一次，避免拖慢本条通知的拦截。
     */
    suspend fun wakeOverdue(now: Long = System.currentTimeMillis()) {
        if (!overdueRunning.compareAndSet(false, true)) return
        try {
            withContext(Dispatchers.IO) {
                mutex.withLock {
                    val due = notifications.due(now)
                    if (due.isEmpty()) return@withLock
                    releaseLocked(due, now)
                    scheduleLocked()
                    display.refresh()
                }
            }
        } finally {
            overdueRunning.set(false)
        }
    }

    /** 新通知入队后：只需重排闹钟并刷新外部展示 */
    suspend fun onEnqueued() = withContext(Dispatchers.IO) {
        mutex.withLock {
            scheduleLocked()
            display.refresh()
        }
    }

    /** 立即叫醒指定通知（手动触发，无视网格） */
    suspend fun releaseNow(ids: List<Long>) = withContext(Dispatchers.IO) {
        if (ids.isEmpty()) return@withContext
        mutex.withLock {
            val items = notifications.byIds(ids)
            if (items.isNotEmpty()) releaseLocked(items, System.currentTimeMillis())
            scheduleLocked()
            display.refresh()
        }
    }

    /** 丢弃：撤掉代发的通知并标记为已清除（叫醒通知上的「忽略」/ 清空队列） */
    suspend fun dismiss(ids: List<Long>) = withContext(Dispatchers.IO) {
        if (ids.isEmpty()) return@withContext
        mutex.withLock {
            notifications.byIds(ids).forEach { presenter.cancelDelivered(it.id) }
            notifications.markDiscarded(ids)
            presenter.cancelSummary()
            scheduleLocked()
            display.refresh()
        }
    }

    /** 再打盹一会儿：重新入队；已叫醒的先撤掉我们代发的那条 */
    suspend fun snooze(ids: List<Long>, releaseAt: Long) = withContext(Dispatchers.IO) {
        if (ids.isEmpty()) return@withContext
        mutex.withLock {
            notifications.byIds(ids)
                .filter { it.status == RecordStatus.RELEASED }
                .forEach { presenter.cancelDelivered(it.id) }
            notifications.snooze(ids, releaseAt)
            presenter.cancelSummary()
            scheduleLocked()
            display.refresh()
        }
    }

    /** 队列被就地改动（如撤销清除）后只需重排闹钟并刷新外部展示 */
    suspend fun reschedule() = withContext(Dispatchers.IO) {
        mutex.withLock {
            scheduleLocked()
            display.refresh()
        }
    }

    /** 按剩余队列里最早的 releaseAt 排下一次闹钟；队列为空则取消 */
    suspend fun scheduleNext() = withContext(Dispatchers.IO) {
        mutex.withLock { scheduleLocked() }
    }

    private suspend fun releaseLocked(items: List<NotificationRecord>, now: Long) {
        presenter.present(ReleaseBatch(items.map { it.toQueueItem() }, now))
        // 通知权限被关闭或发送被拒时同样标记已叫醒，避免闹钟反复「立即触发」空转
        notifications.markReleased(items.map { it.id }, now)
        intents.forget(items.map { it.key })
    }

    private suspend fun scheduleLocked() {
        alarms.scheduleAt(notifications.nextReleaseAt())
    }
}
