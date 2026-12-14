package com.notidoze.app

import com.notidoze.app.domain.model.Session
import com.notidoze.app.domain.model.SessionMode
import com.notidoze.app.domain.session.SessionEffect
import com.notidoze.app.domain.session.SessionEvent
import com.notidoze.app.domain.session.SessionStateMachine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 会话状态机单测：暂停清队列、专注延长重锚、总闸联动、到期归一化 */
class SessionStateMachineTest {

    private val now = 1_700_000_000_000L
    private val minute = 60_000L

    @Test
    fun `start pause releases queue and is idempotent with master on`() {
        val t = SessionStateMachine.transition(
            current = Session.Idle,
            masterEnabled = true,
            event = SessionEvent.StartPause(now + 60 * minute),
        )
        assertEquals(SessionMode.PAUSED, t.session.mode)
        assertEquals(now + 60 * minute, t.session.until)
        assertTrue(t.effects.contains(SessionEffect.ReleaseAllQueued))
        assertTrue(t.effects.contains(SessionEffect.PersistSession(t.session)))
        assertTrue(t.effects.none { it is SessionEffect.PersistMaster })
    }

    @Test
    fun `start pause auto enables master when off`() {
        val t = SessionStateMachine.transition(
            current = Session.Idle,
            masterEnabled = false,
            event = SessionEvent.StartPause(now + 60 * minute),
        )
        assertTrue(t.effects.contains(SessionEffect.PersistMaster(true)))
        // 总闸先开启，再按暂停清空队列
        assertTrue(
            t.effects.indexOf(SessionEffect.PersistMaster(true)) <
                t.effects.indexOf(SessionEffect.ReleaseAllQueued)
        )
    }

    @Test
    fun `start focus does not release queue`() {
        val t = SessionStateMachine.transition(
            current = Session.Idle,
            masterEnabled = true,
            event = SessionEvent.StartFocus(now + 30 * minute),
        )
        assertEquals(SessionMode.FOCUSING, t.session.mode)
        assertTrue(t.effects.none { it == SessionEffect.ReleaseAllQueued })
    }

    @Test
    fun `extending focus reanchors queued items from old until`() {
        val current = Session(SessionMode.FOCUSING, now + 30 * minute)
        val t = SessionStateMachine.transition(
            current = current,
            masterEnabled = true,
            event = SessionEvent.Extend(now + 90 * minute),
        )
        assertEquals(now + 90 * minute, t.session.until)
        assertTrue(
            t.effects.contains(
                SessionEffect.ReanchorQueue(now + 30 * minute, now + 90 * minute)
            )
        )
    }

    @Test
    fun `extending from idle does not reanchor`() {
        val t = SessionStateMachine.transition(
            current = Session.Idle,
            masterEnabled = true,
            event = SessionEvent.Extend(now + 90 * minute),
        )
        assertEquals(SessionMode.FOCUSING, t.session.mode)
        assertTrue(t.effects.none { it is SessionEffect.ReanchorQueue })
    }

    @Test
    fun `end returns to idle and reschedules`() {
        val t = SessionStateMachine.transition(
            current = Session(SessionMode.PAUSED, now + minute),
            masterEnabled = true,
            event = SessionEvent.End,
        )
        assertEquals(SessionMode.IDLE, t.session.mode)
        assertEquals(Session.Idle, t.session)
        assertTrue(t.effects.contains(SessionEffect.PersistSession(Session.Idle)))
        assertTrue(t.effects.contains(SessionEffect.RescheduleAlarm))
    }

    @Test
    fun `turning master off releases the queue`() {
        val t = SessionStateMachine.transition(
            current = Session.Idle,
            masterEnabled = true,
            event = SessionEvent.SetMaster(false),
        )
        assertTrue(t.effects.contains(SessionEffect.PersistMaster(false)))
        assertTrue(t.effects.contains(SessionEffect.ReleaseAllQueued))
    }

    @Test
    fun `checkpoint normalizes expired session only`() {
        val expired = SessionStateMachine.transition(
            current = Session(SessionMode.FOCUSING, now - 1),
            masterEnabled = true,
            event = SessionEvent.Checkpoint(now),
        )
        assertEquals(Session.Idle, expired.session)
        assertTrue(expired.effects.contains(SessionEffect.PersistSession(Session.Idle)))

        val active = SessionStateMachine.transition(
            current = Session(SessionMode.FOCUSING, now + minute),
            masterEnabled = true,
            event = SessionEvent.Checkpoint(now),
        )
        assertEquals(SessionMode.FOCUSING, active.session.mode)
        assertTrue(active.effects.isEmpty())
    }

    @Test
    fun `idle checkpoint has no effects`() {
        val t = SessionStateMachine.transition(
            current = Session.Idle,
            masterEnabled = true,
            event = SessionEvent.Checkpoint(now),
        )
        assertTrue(t.effects.isEmpty())
    }
}
