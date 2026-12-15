package com.notidoze.app.domain.decision

import com.notidoze.app.domain.model.AppSettings
import com.notidoze.app.domain.model.Condition
import com.notidoze.app.domain.model.KeywordScope
import com.notidoze.app.domain.model.NotificationSnapshot
import com.notidoze.app.domain.model.SystemKind
import com.notidoze.app.domain.model.SystemState
import com.notidoze.app.util.Grid
import com.notidoze.app.util.KeywordMatcher
import kotlin.reflect.KClass

/** 条件求值上下文：全部来自 [com.notidoze.app.domain.model.DecisionInput] 的一次性采样 */
data class EvaluationContext(
    val snapshot: NotificationSnapshot,
    val settings: AppSettings,
    val state: SystemState,
    val now: Long,
)

fun interface ConditionEvaluator {
    fun matches(condition: Condition, ctx: EvaluationContext): Boolean
}

/**
 * 条件注册表：内置条件在此注册，新增条件只需实现 [Condition] 子类型并注册评估器。
 * 未注册的条件一律视为不命中，避免拼错字段导致误放行。
 */
object ConditionRegistry {

    private val evaluators = LinkedHashMap<KClass<out Condition>, ConditionEvaluator>()

    init {
        register(Condition.Apps::class) { c, ctx ->
            ctx.snapshot.packageName in (c as Condition.Apps).packages
        }
        register(Condition.Categories::class) { c, ctx ->
            val category = ctx.snapshot.category
            category != null && category in (c as Condition.Categories).categories
        }
        register(Condition.Keyword::class) { c, ctx ->
            val keyword = c as Condition.Keyword
            KeywordMatcher.hit(
                keyword.pattern,
                keyword.regex,
                keyword.scope.scopeCode(),
                ctx.snapshot.title,
                ctx.snapshot.text,
                ctx.snapshot.bigText,
            )
        }
        register(Condition.SystemState::class) { c, ctx ->
            when ((c as Condition.SystemState).kind) {
                SystemKind.DND -> ctx.state.dndActive
                SystemKind.RINGER -> ctx.state.ringerSilent
                SystemKind.SCREEN_ON -> ctx.state.screenOn
                SystemKind.CALENDAR -> ctx.state.calendarBusyUntil != null
                SystemKind.HIGH_PRIORITY -> ctx.snapshot.highImportance
            }
        }
        register(Condition.Burst::class) { c, ctx ->
            val burst = c as Condition.Burst
            val window = (burst.windowMinutes ?: ctx.settings.burstWindowMin).coerceAtLeast(1)
            val threshold = (burst.count ?: ctx.settings.burstMaxCount).coerceAtLeast(1)
            (ctx.state.burstCounts[window] ?: 0) >= threshold
        }
        register(Condition.Window::class) { c, ctx ->
            val window = c as Condition.Window
            val inside = Grid.inWindow(ctx.now, window.startMin, window.endMin)
            if (window.invert) !inside else inside
        }
    }

    fun register(type: KClass<out Condition>, evaluator: ConditionEvaluator) {
        evaluators[type] = evaluator
    }

    fun matches(condition: Condition, ctx: EvaluationContext): Boolean =
        evaluators[condition::class]?.matches(condition, ctx) ?: false

    private fun KeywordScope.scopeCode(): Int = when (this) {
        KeywordScope.TITLE_AND_TEXT -> 0
        KeywordScope.TITLE -> 1
        KeywordScope.TEXT -> 2
    }
}
