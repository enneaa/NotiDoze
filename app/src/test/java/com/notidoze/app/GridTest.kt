package com.notidoze.app

import com.notidoze.app.util.Grid
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class GridTest {

    private fun at(hour: Int, minute: Int): Long = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, hour)
        set(Calendar.MINUTE, minute)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    @Test
    fun `next grid point rounds up to next interval`() {
        assertEquals(at(10, 30), Grid.nextGridPoint(at(10, 5), 30))
    }

    @Test
    fun `next grid point is strictly after now`() {
        assertEquals(at(11, 0), Grid.nextGridPoint(at(10, 30), 30))
    }

    @Test
    fun `window within same day`() {
        assertTrue(Grid.inWindow(at(9, 0), 9 * 60, 18 * 60))
        assertTrue(Grid.inWindow(at(18, 0), 9 * 60, 18 * 60))
        assertFalse(Grid.inWindow(at(19, 0), 9 * 60, 18 * 60))
    }

    @Test
    fun `window crossing midnight`() {
        assertTrue(Grid.inWindow(at(23, 0), 22 * 60, 7 * 60))
        assertTrue(Grid.inWindow(at(6, 0), 22 * 60, 7 * 60))
        assertFalse(Grid.inWindow(at(12, 0), 22 * 60, 7 * 60))
    }

    @Test
    fun `at time of day returns today if not passed`() {
        val now = at(9, 0)
        assertEquals(at(22, 0), Grid.atTimeOfDay(now, 22, 0))
    }

    @Test
    fun `at time of day returns tomorrow if passed`() {
        val now = at(9, 0)
        val tomorrow8 = Grid.atTimeOfDay(now, 8, 0)
        assertTrue(tomorrow8 > now)
    }
}
