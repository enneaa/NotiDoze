package com.notidoze.app.domain.decision

import com.notidoze.app.domain.model.ActionSpec
import com.notidoze.app.domain.model.ActionType
import com.notidoze.app.domain.model.AppSettings
import com.notidoze.app.domain.model.Decision
import com.notidoze.app.domain.model.Reason
import com.notidoze.app.domain.model.Rule
import com.notidoze.app.domain.model.SystemKind
import com.notidoze.app.domain.model.SystemState
import com.notidoze.app.util.Grid
import kotlin.reflect.KClass

/** 动作规划上下文：动作如何处理与「命中哪条规则/什么原因」有关 */
data class PlanningContext(
    val settings: AppSettings,
    val state: SystemState,
    val now: Long,
    val reason: Reason,
    val matchedRuleId: Long,
    val rule: Rule?,
)

fun interface ActionPlanner {
    fun plan(action: ActionSpec, ctx: PlanningContext): Decision
}

/**
 * 动作注册表：内置动作在此注册。
 * 新增动作 = 新增 [ActionSpec] 子类型 + 注册规划器（含叫醒时间与原因码策略）。
 */
object ActionRegistry {

    private val planners = LinkedHashMap<KClass<out ActionSpec>, ActionPlanner>()

    init {
        register(ActionSpec.Pass::class) { _, ctx ->
            Decision(ActionType.PASS, reason = ctx.reason, matchedRuleId = ctx.matchedRuleId)
        }
        register(ActionSpec.Mute::class) { _, ctx ->
            Decision(
                ActionType.MUTE,
                releaseAt = ctx.now,
                reason = ctx.reason,
                matchedRuleId = ctx.matchedRuleId,
            )
        }
        register(ActionSpec.Discard::class) { _, ctx ->
            Decision(ActionType.DISCARD, reason = ctx.reason, matchedRuleId = ctx.matchedRuleId)
        }
        register(ActionSpec.Nap::class) { action, ctx ->
            val interval = (action as ActionSpec.Nap).intervalMinutes
                ?.takeIf { it > 0 }
                ?: ctx.settings.defaultIntervalMin
            planNap(interval, ctx)
        }
    }

    fun register(type: KClass<out ActionSpec>, planner: ActionPlanner) {
        planners[type] = planner
    }

    fun plan(action: ActionSpec, ctx: PlanningContext): Decision =
        planners[action::class]?.plan(action, ctx)
            ?: Decision(ActionType.PASS, reason = ctx.reason, matchedRuleId = ctx.matchedRuleId)

    private fun planNap(interval: Int, ctx: PlanningContext): Decision {
        val rule = ctx.rule
        // 日历规则：打盹到忙碌日程结束
        if (rule?.conditionOf(SystemKind.CALENDAR) != null) {
            val until = ctx.state.calendarBusyUntil
                ?: Grid.nextGridPoint(ctx.now, interval.toLong())
            return Decision(
                ActionType.NAP,
                until,
                interval,
                reason = ctx.reason,
                matchedRuleId = ctx.matchedRuleId,
            )
        }
        // 防轰炸：复用同应用仍有效的锚点，形成同一叫醒窗口
        val burst = rule?.burstCondition()
        if (burst != null) {
            val window = (burst.windowMinutes ?: ctx.settings.burstWindowMin).coerceAtLeast(1)
            return Decision(
                ActionType.NAP,
                BurstWindow.releaseAt(ctx.now, window, ctx.state.burstAnchorReleaseAt),
                interval,
                burst = true,
                reason = Reason.NAP_BURST,
                matchedRuleId = ctx.matchedRuleId,
            )
        }
        return Decision(
            ActionType.NAP,
            Grid.nextGridPoint(ctx.now, interval.toLong()),
            interval,
            reason = ctx.reason,
            matchedRuleId = ctx.matchedRuleId,
        )
    }
}
