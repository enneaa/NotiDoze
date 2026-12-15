package com.notidoze.app.domain.decision

import com.notidoze.app.domain.model.ActionSpec
import com.notidoze.app.domain.model.ActionType
import com.notidoze.app.domain.model.Decision
import com.notidoze.app.domain.model.DecisionInput
import com.notidoze.app.domain.model.Reason
import com.notidoze.app.domain.model.Rule
import com.notidoze.app.util.Grid

/**
 * 分层决策引擎（纯函数）。
 *
 * L0 物理与总闸：总闸 / 会话暂停 / 自身应用 / 常驻通知 / 免拦截分类
 * L1 全局会话：专注会话（强意图，压制一切选择性规则）
 * L2 选择性：自定义规则（含内置规则，按顺序首条命中）→ 应用默认行为
 * L3 全局兜底：网格打盹
 *
 * 所有外部状态（规则、会话、系统状态、刷屏计数）都由 [DecisionInput] 一次性传入，
 * 因此可以脱离 Android 在 JVM 上穷举验证。
 */
object DecisionEngine {

    /** Android 免拦截分类的字面值（避免 domain 依赖 android.app.Notification） */
    private val BYPASS_CATEGORIES = setOf("call", "alarm", "event", "reminder", "navigation")

    fun decide(input: DecisionInput): Decision {
        layer0(input)?.let { return it }
        layer1(input)?.let { return it }
        layer2(input)?.let { return it }
        return layer3(input)
    }

    // ── L0 物理与总闸 ──

    private fun layer0(input: DecisionInput): Decision? {
        val n = input.snapshot
        if (!input.settings.masterEnabled) return pass(Reason.MASTER_OFF)
        if (input.session.isPaused && input.session.until > input.now) return pass(Reason.PAUSED)
        if (n.packageName == input.selfPackage) return pass(Reason.SELF_APP)
        if (n.ongoing || !n.clearable) return pass(Reason.SYSTEM)
        val category = n.category
        if (category != null && category in BYPASS_CATEGORIES) return pass(Reason.SYSTEM)
        return null
    }

    // ── L1 全局会话：专注会话压制一切选择性规则 ──

    private fun layer1(input: DecisionInput): Decision? {
        if (!input.session.isFocusing || input.session.until <= input.now) return null
        return Decision(
            action = ActionType.NAP,
            releaseAt = input.session.until,
            intervalMinutes = input.settings.defaultIntervalMin,
            reason = Reason.FOCUS,
        )
    }

    // ── L2 选择性规则 ──

    private fun layer2(input: DecisionInput): Decision? {
        val ctx = EvaluationContext(input.snapshot, input.settings, input.state, input.now)
        // 自定义/内置规则：顺序匹配，首条命中生效
        val rule = input.rules.asSequence()
            .filter { !it.appDefault }
            .firstOrNull { it.enabled && it.matches(ctx) }
            ?: input.rules.asSequence()
                .filter { it.appDefault }
                .firstOrNull { it.enabled && it.matches(ctx) }
            ?: return null
        return plan(rule, input, ctx)
    }

    private fun plan(rule: Rule, input: DecisionInput, ctx: EvaluationContext): Decision {
        val reason = when {
            rule.appDefault -> Reason.RULE_APP
            rule.action is ActionSpec.Pass -> Reason.RULE_PASS
            rule.action is ActionSpec.Mute -> Reason.RULE_MUTE
            rule.action is ActionSpec.Discard -> Reason.DISCARD
            else -> Reason.RULE_NAP
        }
        val planning = PlanningContext(
            settings = input.settings,
            state = input.state,
            now = input.now,
            reason = reason,
            matchedRuleId = rule.id,
            rule = rule,
        )
        val decision = ActionRegistry.plan(rule.action, planning)
        // 内置规则命中：原因码按 seedKey 归一，便于详情展示「内置：勿扰联动」
        val builtinReason = rule.builtinReason()
        return if (builtinReason != null) decision.copy(reason = builtinReason) else decision
    }

    private fun Rule.matches(ctx: EvaluationContext): Boolean =
        conditions.all { ConditionRegistry.matches(it, ctx) }

    // ── L3 全局兜底：网格打盹 ──

    private fun layer3(input: DecisionInput): Decision {
        val interval = input.settings.defaultIntervalMin
        return Decision(
            action = ActionType.NAP,
            releaseAt = Grid.nextGridPoint(input.now, interval.toLong()),
            intervalMinutes = interval,
            reason = Reason.NAP_GRID,
        )
    }

    private fun pass(reason: Reason): Decision =
        Decision(action = ActionType.PASS, reason = reason)
}
