package com.notidoze.app.application

import com.notidoze.app.application.port.DecisionPort
import com.notidoze.app.application.port.RuleRepository
import com.notidoze.app.application.port.SystemStateSampler
import com.notidoze.app.domain.decision.DecisionEngine
import com.notidoze.app.domain.model.AppSettings
import com.notidoze.app.domain.model.Condition
import com.notidoze.app.domain.model.Decision
import com.notidoze.app.domain.model.DecisionInput
import com.notidoze.app.domain.model.NotificationSnapshot

/**
 * 决策用例：从仓储取规则、一次性采样系统状态，然后交给纯函数 [DecisionEngine]。
 * 这里只做「取数 + 采样」，不含任何判定分支。
 */
class DecisionService(
    private val rules: RuleRepository,
    private val sampler: SystemStateSampler,
    private val selfPackage: String,
) : DecisionPort {

    override suspend fun decide(
        snapshot: NotificationSnapshot,
        settings: AppSettings,
        now: Long,
    ): Decision {
        val rules = rules.decisionRules()
        val burstWindows = rules.asSequence()
            .filter { it.enabled }
            .flatMap { rule -> rule.conditions.asSequence() }
            .filterIsInstance<Condition.Burst>()
            .map { (it.windowMinutes ?: settings.burstWindowMin).coerceAtLeast(1) }
            .toSet()
        val state = sampler.sample(
            snapshot = snapshot,
            now = now,
            burstWindows = burstWindows,
            includeBurstAnchor = burstWindows.isNotEmpty(),
        )
        return DecisionEngine.decide(
            DecisionInput(
                snapshot = snapshot,
                settings = settings,
                session = settings.session,
                rules = rules,
                state = state,
                now = now,
                selfPackage = selfPackage,
            )
        )
    }
}
