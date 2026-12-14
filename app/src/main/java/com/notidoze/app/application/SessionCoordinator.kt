package com.notidoze.app.application

import com.notidoze.app.application.port.DisplayPort
import com.notidoze.app.application.port.NotificationRepository
import com.notidoze.app.data.SettingsRepository
import com.notidoze.app.domain.model.Session
import com.notidoze.app.domain.model.SessionMode
import com.notidoze.app.domain.session.SessionEffect
import com.notidoze.app.domain.session.SessionEvent
import com.notidoze.app.domain.session.SessionStateMachine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * 会话用例：暂停 / 专注 / 延长 / 结束 / 总闸统一走 [SessionStateMachine]，
 * 状态机只输出 effects，实际副作用（清队列、重锚、重排闹钟、刷新展示）在这里执行。
 */
class SessionCoordinator(
    private val settings: SettingsRepository,
    private val notifications: NotificationRepository,
    private val wakeUp: WakeUpCoordinator,
    private val display: DisplayPort,
) {

    private val mutex = Mutex()

    suspend fun pause(until: Long) = apply(SessionEvent.StartPause(until))

    suspend fun focus(until: Long) = apply(SessionEvent.StartFocus(until))

    suspend fun extend(until: Long) = apply(SessionEvent.Extend(until))

    suspend fun end() = apply(SessionEvent.End)

    suspend fun setMaster(enabled: Boolean) = apply(SessionEvent.SetMaster(enabled))

    /** 会话到期归一化：由闹钟/冷启动补偿触发，避免过期会话一直显示为生效 */
    suspend fun checkpoint(now: Long = System.currentTimeMillis()) =
        apply(SessionEvent.Checkpoint(now))

    private suspend fun apply(event: SessionEvent) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val current = settings.current()
            val transition = SessionStateMachine.transition(
                current = Session.of(current.sessionMode, current.sessionUntil),
                masterEnabled = current.masterEnabled,
                event = event,
            )
            transition.effects.forEach { effect ->
                when (effect) {
                    is SessionEffect.PersistMaster ->
                        settings.setMasterEnabled(effect.enabled)

                    is SessionEffect.PersistSession ->
                        if (effect.session.mode == SessionMode.IDLE) {
                            settings.clearSession()
                        } else {
                            settings.setSession(effect.session.mode.code, effect.session.until)
                        }

                    SessionEffect.ReleaseAllQueued -> {
                        val ids = notifications.pendingIds()
                        if (ids.isNotEmpty()) wakeUp.releaseNow(ids)
                    }

                    is SessionEffect.ReanchorQueue -> {
                        notifications.reanchorQueue(effect.fromUntil, effect.toUntil)
                        wakeUp.reschedule()
                    }

                    SessionEffect.RescheduleAlarm -> wakeUp.reschedule()

                    SessionEffect.RefreshDisplay -> display.refresh()
                }
            }
        }
    }
}
