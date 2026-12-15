package com.notidoze.app.domain.model

/** 规则来源：用户自建 / 内置（内置不可删除） */
const val RULE_SOURCE_USER = 0
const val RULE_SOURCE_BUILTIN = 1

/** 内置规则的稳定标识（seedKey），与展示标题解耦，可跨版本识别同一规则 */
const val SEED_KEY_DND = "dnd"
const val SEED_KEY_SCHEDULE = "schedule"
const val SEED_KEY_BURST = "burst"
const val SEED_KEY_BYPASS_PREFIX = "bypass:"

/** 关键词匹配范围 */
enum class KeywordScope { TITLE_AND_TEXT, TITLE, TEXT }

/** 系统状态条件 */
enum class SystemKind { DND, RINGER, SCREEN_ON, CALENDAR, HIGH_PRIORITY }

/**
 * 规则条件：类型化列表，天然支持「多条件与」。
 * 新增条件 = 新增子类型 + 在 ConditionRegistry 注册评估器，无需改动决策核心。
 */
sealed interface Condition {

    data class Apps(val packages: Set<String>) : Condition

    data class Categories(val categories: Set<String>) : Condition

    data class Keyword(
        val pattern: String,
        val regex: Boolean,
        val scope: KeywordScope,
    ) : Condition

    data class SystemState(val kind: SystemKind) : Condition

    /** 刷屏条件：窗口与阈值可为空，为空时跟随全局设置 */
    data class Burst(val windowMinutes: Int? = null, val count: Int? = null) : Condition

    /**
     * 生效时段。[invert] 表示「时段外生效」：
     * 放行动作默认时段外生效（作息），打盹类动作默认时段内生效。
     */
    data class Window(val startMin: Int, val endMin: Int, val invert: Boolean) : Condition
}

/** 规则动作 */
sealed interface ActionSpec {

    data object Pass : ActionSpec

    data object Mute : ActionSpec

    data object Discard : ActionSpec

    data class Nap(val intervalMinutes: Int? = null) : ActionSpec
}

/**
 * 决策用的规则形态：条件与动作均已类型化。
 * 由 data 层把 RuleEntity（扁平字段）映射成该形态。
 */
data class Rule(
    val id: Long,
    val enabled: Boolean,
    val appDefault: Boolean,
    val conditions: List<Condition>,
    val action: ActionSpec,
    val order: Long,
    val source: Int = RULE_SOURCE_USER,
    val seedKey: String? = null,
) {
    fun conditionOf(kind: SystemKind): Condition.SystemState? =
        conditions.firstOrNull { it is Condition.SystemState && it.kind == kind } as? Condition.SystemState

    fun burstCondition(): Condition.Burst? =
        conditions.firstOrNull { it is Condition.Burst } as? Condition.Burst

    /** 内置规则命中时的可解释原因码；自定义规则返回 null（沿用动作原因） */
    fun builtinReason(): Reason? {
        if (source != RULE_SOURCE_BUILTIN) return null
        return when {
            seedKey == SEED_KEY_DND -> Reason.DND_LINK
            seedKey == SEED_KEY_SCHEDULE -> Reason.SCHEDULE
            seedKey == SEED_KEY_BURST -> Reason.BURST
            seedKey?.startsWith(SEED_KEY_BYPASS_PREFIX) == true -> Reason.BYPASS
            else -> null
        }
    }
}

/**
 * 规则编辑 / 存储形态：与 [Rule] 保持同构的扁平字段，
 * 便于规则编辑器直接 copy，同时把「类型化转换」收敛在 data 层。
 */
data class RuleDraft(
    val id: Long = 0,
    val enabled: Boolean = true,
    val packages: String = "",
    val keyword: String = "",
    val regexEnabled: Boolean = false,
    val matchScope: Int = 0,
    val categories: String = "",
    val systemCondition: Int = 0,
    val burstWindowMin: Int? = null,
    val burstCount: Int? = null,
    val appDefault: Boolean = false,
    val action: Int = 1,
    val intervalMinutes: Int? = null,
    val windowMode: Int = 1,
    val windowStartMin: Int? = null,
    val windowEndMin: Int? = null,
    val createdAt: Long = 0,
    /** 规则来源：0=用户 1=内置（内置不可删除） */
    val source: Int = RULE_SOURCE_USER,
    /** 内置规则稳定标识；用户规则为 null */
    val seedKey: String? = null,
    /** 该行来自哪一代 seed（行级版本）；用户规则为 null */
    val seedVersion: Int? = null,
)
