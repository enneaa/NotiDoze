package com.notidoze.app.domain.decision

/**
 * 防轰炸的锚点计算（纯函数，便于单测）。
 *
 * 场景：同一应用在窗口内刷屏，后续通知应压到「同一个叫醒窗口末尾」，
 * 而不是各自 now + window 无限顺延。
 * - 已存在仍有效的锚点（releaseAt > now）→ 复用该 releaseAt
 * - 否则以 now + window 开一个新窗口
 * - 最终值钳制在 now + 2×window，避免锚点被拖得过远
 */
object BurstWindow {

    fun releaseAt(now: Long, windowMinutes: Int, anchorReleaseAt: Long?): Long {
        val windowMs = windowMinutes.coerceAtLeast(1) * 60_000L
        val base = if (anchorReleaseAt != null && anchorReleaseAt > now) {
            anchorReleaseAt
        } else {
            now + windowMs
        }
        return base.coerceAtMost(now + 2 * windowMs)
    }
}
