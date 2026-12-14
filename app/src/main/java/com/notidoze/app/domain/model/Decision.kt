package com.notidoze.app.domain.model

/**
 * 一次决策的全部输入：由 application 层一次性采样后传入，
 * [DecisionEngine] 只做纯计算，不读库、不碰系统服务。
 */
data class DecisionInput(
    val snapshot: NotificationSnapshot,
    val settings: AppSettings,
    val session: Session,
    val rules: List<Rule>,
    val state: SystemState,
    val now: Long,
    val selfPackage: String,
)

/** 一次性采样的系统状态 */
data class SystemState(
    val dndActive: Boolean = false,
    val ringerSilent: Boolean = false,
    val screenOn: Boolean = false,
    /** 当前忙碌日程的结束时刻；无忙碌日程或无权限为 null */
    val calendarBusyUntil: Long? = null,
    /** 统计窗口（分钟）→ 该应用窗口内通知条数 */
    val burstCounts: Map<Int, Int> = emptyMap(),
    /** 同应用仍在打盹且由防轰炸触发的最早/最新叫醒锚点 */
    val burstAnchorReleaseAt: Long? = null,
)

/** 决策结果 */
data class Decision(
    val action: ActionType,
    /** 打盹时的计划叫醒时间；非打盹为 0 */
    val releaseAt: Long = 0,
    /** 实际使用的间隔（分钟），非打盹为 0 */
    val intervalMinutes: Int = 0,
    /** 防轰炸强制打盹 */
    val burst: Boolean = false,
    val reason: Reason,
    /** 命中的规则 id；0 表示未命中规则 */
    val matchedRuleId: Long = 0,
)
