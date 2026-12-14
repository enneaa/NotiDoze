package com.notidoze.app.data

/**
 * 决策原因码：贯穿 RuleEngine → NotificationEntity.reason → 历史详情展示。
 * 分层模型：L0 物理与总闸 → L1 全局会话 → L2 选择性规则 → L3 兜底。
 */
object Reasons {
    // L0
    const val MASTER_OFF = "master_off"
    const val PAUSED = "paused"
    const val SELF_APP = "self_app"
    const val SYSTEM = "system"                 // 常驻 / 不可清除 / 免拦截分类
    const val CANCEL_FAILED = "cancel_failed"   // 撤下通知失败，实际已放行

    // L1 全局会话
    const val CALENDAR = "calendar"
    const val FOCUS = "focus"

    // L2 选择性规则
    const val EXCLUDED = "excluded"
    const val DND_LINK = "dnd_link"
    const val RINGER_LINK = "ringer_link"
    const val SCREEN_LINK = "screen_link"
    const val HIGH_PRIORITY = "high_priority"
    const val RULE_PASS = "rule_pass"
    const val RULE_MUTE = "rule_mute"
    const val RULE_NAP = "rule_nap"             // 统一规则命中（打盹）
    const val RULE_APP = "rule_app"             // 应用默认行为命中
    const val DISCARD = "discard"               // 主动消除（规则或手动清空）
    const val KEYWORD_RULE = "keyword_rule"     // 关键字规则命中（动作随规则）
    const val KEYWORD_RULE_MUTE = "keyword_rule_mute"
    const val KEYWORD_RULE_NAP = "keyword_rule_nap"

    // L3 兜底
    const val OUT_OF_WINDOW = "out_of_window"   // 不在打盹时段
    const val NAP_BURST = "nap_burst"
    const val NAP_GRID = "nap_grid"
}
