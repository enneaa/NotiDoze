package com.notidoze.app.domain.model

/**
 * 决策原因码：由 [DecisionEngine] 产出，经通知记录持久化后用于历史/详情可解释展示。
 * 分层模型：L0 物理与总闸 → L1 全局会话 → L2 选择性规则 → L3 兜底。
 */
enum class Reason(val code: String) {
    // L0 物理与总闸
    MASTER_OFF("master_off"),
    PAUSED("paused"),
    SELF_APP("self_app"),
    SYSTEM("system"),                     // 常驻 / 不可清除 / 免拦截分类
    CANCEL_FAILED("cancel_failed"),       // 撤下通知失败，实际已放行

    // L1 全局会话
    CALENDAR("calendar"),
    FOCUS("focus"),

    // L2 选择性规则
    /** 内置规则命中的稳定原因码（按 seedKey 映射） */
    DND_LINK("dnd_link"),
    SCHEDULE("schedule"),
    BURST("burst"),
    BYPASS("bypass"),
    EXCLUDED("excluded"),
    RINGER_LINK("ringer_link"),
    SCREEN_LINK("screen_link"),
    HIGH_PRIORITY("high_priority"),
    RULE_PASS("rule_pass"),
    RULE_MUTE("rule_mute"),
    RULE_NAP("rule_nap"),
    RULE_APP("rule_app"),                 // 应用默认行为命中
    DISCARD("discard"),                   // 主动消除（规则或手动清空）
    KEYWORD_RULE("keyword_rule"),
    KEYWORD_RULE_MUTE("keyword_rule_mute"),
    KEYWORD_RULE_NAP("keyword_rule_nap"),

    // L3 兜底
    OUT_OF_WINDOW("out_of_window"),
    NAP_BURST("nap_burst"),
    NAP_GRID("nap_grid"),
    ;

    companion object {
        private val byCode = entries.associateBy { it.code }

        fun fromCode(code: String?): Reason? = code?.let(byCode::get)
    }
}
