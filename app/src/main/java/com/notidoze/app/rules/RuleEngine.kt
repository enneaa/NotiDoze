package com.notidoze.app.rules

import com.notidoze.app.application.port.DecisionPort
import com.notidoze.app.domain.model.AppSettings
import com.notidoze.app.domain.model.Decision
import com.notidoze.app.domain.model.NotificationSnapshot

/**
 * 规则引擎门面：保留原有入口，内部委托 [DecisionPort] / 纯函数决策引擎。
 * 真正的判定逻辑在 domain.decision.DecisionEngine，这里只做转发。
 */
class RuleEngine(private val decisions: DecisionPort) : DecisionPort {

    override suspend fun decide(
        snapshot: NotificationSnapshot,
        settings: AppSettings,
        now: Long,
    ): Decision = decisions.decide(snapshot, settings, now)
}
