package com.notidoze.app.util

import java.util.Calendar
import kotlin.math.floor

/**
 * 网格对齐：叫醒点 = 本地零点 + N × 间隔。
 * 打盹中的通知统一在下一个网格点叫醒，节奏可预期（如 30 分钟间隔 → 每小时 :00 / :30）。
 */
object Grid {

    /** 返回严格晚于 [now] 的下一个网格点 */
    fun nextGridPoint(now: Long, intervalMinutes: Long): Long {
        require(intervalMinutes > 0) { "interval must be positive" }
        val cal = Calendar.getInstance().apply {
            timeInMillis = now
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val midnight = cal.timeInMillis
        val intervalMs = intervalMinutes * 60_000L
        val offset = now - midnight
        val k = floor(offset.toDouble() / intervalMs).toLong() + 1L
        return midnight + k * intervalMs
    }

    /** 是否处于生效时段内（支持跨午夜：start > end 表示 22:00-次日 07:00 之类） */
    fun inWindow(now: Long, startMin: Int, endMin: Int): Boolean {
        val cal = Calendar.getInstance().apply { timeInMillis = now }
        val m = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        return if (startMin <= endMin) m in startMin..endMin
        else m >= startMin || m <= endMin
    }

    /** 今天（或明天，若已过）的 [hour]:[minute] 时刻，保证严格晚于 [now] */
    fun atTimeOfDay(now: Long, hour: Int, minute: Int): Long {
        val cal = Calendar.getInstance().apply {
            timeInMillis = now
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (cal.timeInMillis <= now) cal.add(Calendar.DAY_OF_YEAR, 1)
        return cal.timeInMillis
    }
}
