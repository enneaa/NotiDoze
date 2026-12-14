package com.notidoze.app

import com.notidoze.app.domain.decision.BurstWindow
import org.junit.Assert.assertEquals
import org.junit.Test

class BurstWindowTest {

    private val now = 1_000_000L
    private val minute = 60_000L

    @Test
    fun `no anchor opens a fresh window at now plus window`() {
        assertEquals(now + 5 * minute, BurstWindow.releaseAt(now, 5, null))
    }

    @Test
    fun `valid anchor is reused instead of extending the window`() {
        val anchor = now + 3 * minute
        assertEquals(anchor, BurstWindow.releaseAt(now, 5, anchor))
    }

    @Test
    fun `expired anchor opens a new window`() {
        assertEquals(now + 5 * minute, BurstWindow.releaseAt(now, 5, now - minute))
    }

    @Test
    fun `anchor equal to now is treated as expired`() {
        assertEquals(now + 5 * minute, BurstWindow.releaseAt(now, 5, now))
    }

    @Test
    fun `result is clamped to now plus two windows`() {
        // 锚点离得过远（例如历史残留）时不能无限延后，钳制在 now + 2×window
        assertEquals(now + 10 * minute, BurstWindow.releaseAt(now, 5, now + 60 * minute))
    }

    @Test
    fun `non positive window falls back to one minute`() {
        assertEquals(now + minute, BurstWindow.releaseAt(now, 0, null))
        assertEquals(now + minute, BurstWindow.releaseAt(now, -3, null))
    }
}
