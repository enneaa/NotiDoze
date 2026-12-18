package com.notidoze.app.domain.model

/** 全局会话的四个状态：空闲 / 打盹中 / 专注中 / 已暂停 */
enum class SessionMode(val code: Int) {
    IDLE(0),
    PAUSED(1),
    FOCUSING(2),
    ;

    companion object {
        fun fromCode(code: Int): SessionMode = entries.firstOrNull { it.code == code } ?: IDLE
    }
}

/**
 * 会话快照：模式 + 截止时间。
 * 持久化仍按 sessionMode/sessionUntil 两个字段保存，避免迁移。
 */
data class Session(val mode: SessionMode, val until: Long) {

    fun isActive(now: Long): Boolean = mode != SessionMode.IDLE && until > now

    val isPaused: Boolean get() = mode == SessionMode.PAUSED

    val isFocusing: Boolean get() = mode == SessionMode.FOCUSING

    companion object {
        val Idle = Session(SessionMode.IDLE, 0L)

        fun of(modeCode: Int, until: Long): Session = Session(SessionMode.fromCode(modeCode), until)
    }
}
