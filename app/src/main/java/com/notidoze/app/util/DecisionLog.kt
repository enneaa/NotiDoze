package com.notidoze.app.util

import com.notidoze.app.data.ACTION_MUTE
import com.notidoze.app.data.ACTION_NAP
import com.notidoze.app.data.ACTION_PASS

/**
 * 最近判定日志（进程内存环形缓冲，重启清零）。
 * 供诊断页展示：时间 | 应用 | 动作 | 原因码。
 */
object DecisionLog {

    data class Entry(
        val at: Long,
        val packageName: String,
        val appName: String,
        val action: Int,
        val reason: String?,
    )

    private const val CAP = 50
    private val buf = ArrayDeque<Entry>(CAP)

    fun log(packageName: String, appName: String, action: Int, reason: String?) {
        synchronized(buf) {
            if (buf.size >= CAP) buf.removeFirst()
            buf.addLast(
                Entry(System.currentTimeMillis(), packageName, appName, action, reason)
            )
        }
    }

    /** 最新的在前 */
    fun snapshot(): List<Entry> = synchronized(buf) { buf.toList().asReversed() }

    fun clear() = synchronized(buf) { buf.clear() }

    fun actionLabel(action: Int): String = when (action) {
        ACTION_PASS -> "放行"
        ACTION_MUTE -> "静音"
        ACTION_NAP -> "打盹"
        else -> "?"
    }
}
