package com.notidoze.app.domain.session

import com.notidoze.app.domain.model.Session
import com.notidoze.app.domain.model.SessionMode

/** 会话状态机的输入事件 */
sealed interface SessionEvent {

    data class StartPause(val until: Long) : SessionEvent

    data class StartFocus(val until: Long) : SessionEvent

    /** 延长当前会话（专注延长需要重锚已入队项） */
    data class Extend(val until: Long) : SessionEvent

    data object End : SessionEvent

    data class SetMaster(val enabled: Boolean) : SessionEvent

    /** 定期校验：会话到期后归一化为空闲 */
    data class Checkpoint(val now: Long) : SessionEvent
}

/** 状态机输出的副作用，由 application 层执行（队列重锚、闹钟重排、展示刷新） */
sealed interface SessionEffect {

    data class PersistSession(val session: Session) : SessionEffect

    data class PersistMaster(val enabled: Boolean) : SessionEffect

    /** 暂停 / 关闭总闸：清空队列（叫醒全部打盹项）——不变量 */
    data object ReleaseAllQueued : SessionEffect

    data class ReanchorQueue(val fromUntil: Long, val toUntil: Long) : SessionEffect

    data object RescheduleAlarm : SessionEffect

    data object RefreshDisplay : SessionEffect
}

data class SessionTransition(
    val session: Session,
    val effects: List<SessionEffect>,
)

/**
 * 会话状态机：Idle / Napping（空闲）/ Focusing / Paused + until。
 *
 * - 开始暂停或专注时如总闸关闭，自动开启总闸
 * - 暂停 = 立即叫醒全部打盹项，因此「暂停中队列必为空」是不变量
 * - 专注延长时把仍按旧截止时间排队的通知重锚到新截止时间
 */
object SessionStateMachine {

    fun transition(
        current: Session,
        masterEnabled: Boolean,
        event: SessionEvent,
    ): SessionTransition = when (event) {
        is SessionEvent.StartPause ->
            start(current, masterEnabled, SessionMode.PAUSED, event.until)

        is SessionEvent.StartFocus ->
            start(current, masterEnabled, SessionMode.FOCUSING, event.until)

        is SessionEvent.Extend -> {
            val mode = if (current.mode == SessionMode.PAUSED) SessionMode.PAUSED else SessionMode.FOCUSING
            start(current, masterEnabled, mode, event.until)
        }

        SessionEvent.End -> SessionTransition(
            Session.Idle,
            listOf(
                SessionEffect.PersistSession(Session.Idle),
                SessionEffect.RescheduleAlarm,
                SessionEffect.RefreshDisplay,
            ),
        )

        is SessionEvent.SetMaster -> {
            val effects = mutableListOf<SessionEffect>()
            effects += SessionEffect.PersistMaster(event.enabled)
            if (!event.enabled) {
                // 关闭总闸 = 全部放行，队列必须清空，避免「已关闭却还在攒通知」
                effects += SessionEffect.ReleaseAllQueued
                effects += SessionEffect.RescheduleAlarm
            }
            effects += SessionEffect.RefreshDisplay
            SessionTransition(current, effects)
        }

        is SessionEvent.Checkpoint -> {
            if (current.mode != SessionMode.IDLE &&
                current.until > 0 &&
                current.until <= event.now
            ) {
                SessionTransition(
                    Session.Idle,
                    listOf(
                        SessionEffect.PersistSession(Session.Idle),
                        SessionEffect.RescheduleAlarm,
                        SessionEffect.RefreshDisplay,
                    ),
                )
            } else {
                SessionTransition(current, emptyList())
            }
        }
    }

    private fun start(
        current: Session,
        masterEnabled: Boolean,
        mode: SessionMode,
        until: Long,
    ): SessionTransition {
        val next = Session(mode, until)
        val effects = mutableListOf<SessionEffect>()
        if (!masterEnabled) effects += SessionEffect.PersistMaster(true)
        effects += SessionEffect.PersistSession(next)
        if (mode == SessionMode.PAUSED) {
            effects += SessionEffect.ReleaseAllQueued
        } else if (current.mode == SessionMode.FOCUSING &&
            current.until > 0 &&
            current.until < until
        ) {
            // 专注延长：已按旧截止时间入队的通知重锚到新截止时间
            effects += SessionEffect.ReanchorQueue(current.until, until)
        }
        effects += SessionEffect.RescheduleAlarm
        effects += SessionEffect.RefreshDisplay
        return SessionTransition(next, effects)
    }
}
