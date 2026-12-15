package com.notidoze.app

import com.notidoze.app.domain.decision.DecisionEngine
import com.notidoze.app.domain.model.ActionSpec
import com.notidoze.app.domain.model.ActionType
import com.notidoze.app.domain.model.AppSettings
import com.notidoze.app.domain.model.Condition
import com.notidoze.app.domain.model.DecisionInput
import com.notidoze.app.domain.model.KeywordScope
import com.notidoze.app.domain.model.NotificationSnapshot
import com.notidoze.app.domain.model.RULE_SOURCE_BUILTIN
import com.notidoze.app.domain.model.Reason
import com.notidoze.app.domain.model.Rule
import com.notidoze.app.domain.model.SEED_KEY_BURST
import com.notidoze.app.domain.model.SEED_KEY_BYPASS_PREFIX
import com.notidoze.app.domain.model.SEED_KEY_DND
import com.notidoze.app.domain.model.SEED_KEY_SCHEDULE
import com.notidoze.app.domain.model.Session
import com.notidoze.app.domain.model.SessionMode
import com.notidoze.app.domain.model.SystemKind
import com.notidoze.app.domain.model.SystemState
import com.notidoze.app.util.Grid
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 决策引擎纯函数单测：覆盖 L0–L3、NAP+时段、防轰炸、静音、应用默认、reason/matchedRuleId */
class DecisionEngineTest {

    private val now = 1_700_000_000_000L
    private val minute = 60_000L

    private fun snapshot(
        pkg: String = "com.example.app",
        category: String? = "msg",
        title: String = "hello",
        text: String = "world",
        bigText: String? = null,
        high: Boolean = false,
        ongoing: Boolean = false,
        clearable: Boolean = true,
    ) = NotificationSnapshot(
        key = "$pkg|1",
        packageName = pkg,
        appName = "Example",
        title = title,
        text = text,
        bigText = bigText,
        category = category,
        postedAt = now,
        highImportance = high,
        ongoing = ongoing,
        clearable = clearable,
    )

    private fun input(
        snapshot: NotificationSnapshot = snapshot(),
        settings: AppSettings = AppSettings(),
        session: Session = Session.Idle,
        rules: List<Rule> = emptyList(),
        state: SystemState = SystemState(),
    ) = DecisionInput(
        snapshot = snapshot,
        settings = settings,
        session = session,
        rules = rules,
        state = state,
        now = now,
        selfPackage = "com.notidoze.app",
    )

    private fun rule(
        id: Long = 1,
        action: ActionSpec = ActionSpec.Nap(),
        conditions: List<Condition> = emptyList(),
        appDefault: Boolean = false,
        enabled: Boolean = true,
        source: Int = 0,
        seedKey: String? = null,
    ) = Rule(
        id = id,
        enabled = enabled,
        appDefault = appDefault,
        conditions = conditions,
        action = action,
        order = id,
        source = source,
        seedKey = seedKey,
    )

    // ── L0 ──

    @Test
    fun `master off passes everything`() {
        val d = DecisionEngine.decide(input(settings = AppSettings(masterEnabled = false)))
        assertEquals(ActionType.PASS, d.action)
        assertEquals(Reason.MASTER_OFF, d.reason)
    }

    @Test
    fun `active pause passes everything`() {
        val d = DecisionEngine.decide(
            input(session = Session(SessionMode.PAUSED, now + minute))
        )
        assertEquals(ActionType.PASS, d.action)
        assertEquals(Reason.PAUSED, d.reason)
    }

    @Test
    fun `expired pause no longer passes`() {
        val d = DecisionEngine.decide(
            input(session = Session(SessionMode.PAUSED, now - 1))
        )
        assertEquals(ActionType.NAP, d.action)
    }

    @Test
    fun `self notification passes`() {
        val d = DecisionEngine.decide(input(snapshot = snapshot(pkg = "com.notidoze.app")))
        assertEquals(Reason.SELF_APP, d.reason)
    }

    @Test
    fun `ongoing notification passes`() {
        val d = DecisionEngine.decide(input(snapshot = snapshot(ongoing = true)))
        assertEquals(Reason.SYSTEM, d.reason)
    }

    @Test
    fun `bypass category passes`() {
        val d = DecisionEngine.decide(input(snapshot = snapshot(category = "call")))
        assertEquals(ActionType.PASS, d.action)
        assertEquals(Reason.SYSTEM, d.reason)
    }

    // ── L1 ──

    @Test
    fun `focus naps until session end and beats selective rules`() {
        val d = DecisionEngine.decide(
            input(
                session = Session(SessionMode.FOCUSING, now + 30 * minute),
                rules = listOf(rule(id = 7, action = ActionSpec.Pass)),
            )
        )
        assertEquals(ActionType.NAP, d.action)
        assertEquals(now + 30 * minute, d.releaseAt)
        assertEquals(Reason.FOCUS, d.reason)
        assertEquals(0L, d.matchedRuleId)
    }

    // ── L2 ──

    @Test
    fun `first matching rule wins with reason and matchedRuleId`() {
        val rules = listOf(
            rule(id = 11, action = ActionSpec.Pass, conditions = listOf(Condition.Apps(setOf("other.app")))),
            rule(id = 12, action = ActionSpec.Pass, conditions = listOf(Condition.Apps(setOf("com.example.app")))),
            rule(id = 13, action = ActionSpec.Mute),
        )
        val d = DecisionEngine.decide(input(rules = rules))
        assertEquals(ActionType.PASS, d.action)
        assertEquals(Reason.RULE_PASS, d.reason)
        assertEquals(12L, d.matchedRuleId)
    }

    @Test
    fun `mute rule releases immediately on mute action`() {
        val d = DecisionEngine.decide(
            input(rules = listOf(rule(id = 21, action = ActionSpec.Mute)))
        )
        assertEquals(ActionType.MUTE, d.action)
        assertEquals(now, d.releaseAt)
        assertEquals(Reason.RULE_MUTE, d.reason)
        assertEquals(21L, d.matchedRuleId)
    }

    @Test
    fun `discard rule records discard reason`() {
        val d = DecisionEngine.decide(
            input(rules = listOf(rule(id = 22, action = ActionSpec.Discard)))
        )
        assertEquals(ActionType.DISCARD, d.action)
        assertEquals(Reason.DISCARD, d.reason)
    }

    @Test
    fun `app default rule applies only after user rules`() {
        val rules = listOf(
            rule(id = 31, action = ActionSpec.Pass, conditions = listOf(Condition.Apps(setOf("other.app")))),
            rule(
                id = 32,
                action = ActionSpec.Mute,
                conditions = listOf(Condition.Apps(setOf("com.example.app"))),
                appDefault = true,
            ),
        )
        val d = DecisionEngine.decide(input(rules = rules))
        assertEquals(ActionType.MUTE, d.action)
        assertEquals(Reason.RULE_APP, d.reason)
        assertEquals(32L, d.matchedRuleId)
    }

    @Test
    fun `disabled rule is ignored`() {
        val d = DecisionEngine.decide(
            input(rules = listOf(rule(id = 41, action = ActionSpec.Pass, enabled = false)))
        )
        assertEquals(ActionType.NAP, d.action)
        assertEquals(Reason.NAP_GRID, d.reason)
    }

    @Test
    fun `keyword condition matches title text`() {
        val hit = DecisionEngine.decide(
            input(
                rules = listOf(
                    rule(
                        id = 51,
                        action = ActionSpec.Pass,
                        conditions = listOf(
                            Condition.Keyword("hello", false, KeywordScope.TITLE_AND_TEXT)
                        ),
                    )
                )
            )
        )
        assertEquals(Reason.RULE_PASS, hit.reason)
        val miss = DecisionEngine.decide(
            input(
                rules = listOf(
                    rule(
                        id = 52,
                        action = ActionSpec.Pass,
                        conditions = listOf(
                            Condition.Keyword("absent", false, KeywordScope.TITLE_AND_TEXT)
                        ),
                    )
                )
            )
        )
        assertEquals(Reason.NAP_GRID, miss.reason)
    }

    // ── NAP + 自定义时段（回归：不再被 L3 兜底覆盖） ──

    @Test
    fun `nap rule with custom window applies inside the window`() {
        val start = 0
        val end = 24 * 60 - 1
        val d = DecisionEngine.decide(
            input(
                rules = listOf(
                    rule(
                        id = 61,
                        action = ActionSpec.Nap(intervalMinutes = 15),
                        conditions = listOf(Condition.Window(start, end, invert = false)),
                    )
                )
            )
        )
        assertEquals(ActionType.NAP, d.action)
        assertEquals(Reason.RULE_NAP, d.reason)
        assertEquals(61L, d.matchedRuleId)
        assertEquals(15, d.intervalMinutes)
        assertEquals(Grid.nextGridPoint(now, 15L), d.releaseAt)
    }

    @Test
    fun `nap rule with custom window is skipped outside the window`() {
        // 窗口：00:00-00:01，当前时间必然不在窗口内 → 回落到 L3 网格兜底
        val d = DecisionEngine.decide(
            input(
                rules = listOf(
                    rule(
                        id = 62,
                        action = ActionSpec.Nap(intervalMinutes = 15),
                        conditions = listOf(Condition.Window(0, 1, invert = false)),
                    )
                )
            )
        )
        assertEquals(Reason.NAP_GRID, d.reason)
        assertEquals(0L, d.matchedRuleId)
    }

    @Test
    fun `pass rule with custom window applies outside the window`() {
        // 作息规则：时段外放行
        val d = DecisionEngine.decide(
            input(
                rules = listOf(
                    rule(
                        id = 63,
                        action = ActionSpec.Pass,
                        conditions = listOf(Condition.Window(0, 1, invert = true)),
                    )
                )
            )
        )
        assertEquals(ActionType.PASS, d.action)
        assertEquals(63L, d.matchedRuleId)
    }

    // ── 防轰炸 ──

    @Test
    fun `burst condition naps to the shared anchor window`() {
        val rules = listOf(
            rule(
                id = 71,
                action = ActionSpec.Nap(intervalMinutes = 30),
                conditions = listOf(Condition.Burst(windowMinutes = 5, count = 3)),
            )
        )
        val state = SystemState(burstCounts = mapOf(5 to 3))
        val d = DecisionEngine.decide(input(rules = rules, state = state))
        assertEquals(ActionType.NAP, d.action)
        assertTrue(d.burst)
        assertEquals(Reason.NAP_BURST, d.reason)
        assertEquals(now + 5 * minute, d.releaseAt)
        assertEquals(71L, d.matchedRuleId)
    }

    @Test
    fun `burst condition falls back below threshold`() {
        val rules = listOf(
            rule(
                id = 72,
                action = ActionSpec.Nap(),
                conditions = listOf(Condition.Burst(windowMinutes = 5, count = 3)),
            )
        )
        val d = DecisionEngine.decide(
            input(rules = rules, state = SystemState(burstCounts = mapOf(5 to 2)))
        )
        assertEquals(Reason.NAP_GRID, d.reason)
    }

    @Test
    fun `burst reuses existing anchor when still valid`() {
        val rules = listOf(
            rule(
                id = 73,
                action = ActionSpec.Nap(),
                conditions = listOf(Condition.Burst(windowMinutes = 5, count = 3)),
            )
        )
        val anchor = now + 3 * minute
        val d = DecisionEngine.decide(
            input(
                rules = rules,
                state = SystemState(burstCounts = mapOf(5 to 9), burstAnchorReleaseAt = anchor),
            )
        )
        assertEquals(anchor, d.releaseAt)
        assertTrue(d.burst)
    }

    // ── 系统状态条件 ──

    @Test
    fun `system state conditions read sampled state`() {
        val dndRule = rule(
            id = 81,
            action = ActionSpec.Pass,
            conditions = listOf(Condition.SystemState(SystemKind.DND)),
        )
        assertFalse(
            DecisionEngine.decide(input(rules = listOf(dndRule), state = SystemState(dndActive = false)))
                .reason == Reason.RULE_PASS
        )
        assertEquals(
            Reason.RULE_PASS,
            DecisionEngine.decide(input(rules = listOf(dndRule), state = SystemState(dndActive = true))).reason,
        )
    }

    @Test
    fun `calendar rule naps until busy schedule ends`() {
        val busyUntil = now + 40 * minute
        val d = DecisionEngine.decide(
            input(
                rules = listOf(
                    rule(
                        id = 91,
                        action = ActionSpec.Nap(),
                        conditions = listOf(Condition.SystemState(SystemKind.CALENDAR)),
                    )
                ),
                state = SystemState(calendarBusyUntil = busyUntil),
            )
        )
        assertEquals(ActionType.NAP, d.action)
        assertEquals(busyUntil, d.releaseAt)
        assertEquals(91L, d.matchedRuleId)
    }

    // ── 内置规则原因码（按 seedKey 归一） ──

    @Test
    fun `builtin dnd rule maps to dnd_link reason`() {
        val d = DecisionEngine.decide(
            input(
                rules = listOf(
                    rule(
                        id = 101,
                        action = ActionSpec.Pass,
                        conditions = listOf(Condition.SystemState(SystemKind.DND)),
                        source = RULE_SOURCE_BUILTIN,
                        seedKey = SEED_KEY_DND,
                    )
                ),
                state = SystemState(dndActive = true),
            )
        )
        assertEquals(Reason.DND_LINK, d.reason)
        assertEquals(101L, d.matchedRuleId)
    }

    @Test
    fun `builtin schedule rule maps to schedule reason`() {
        val d = DecisionEngine.decide(
            input(
                rules = listOf(
                    rule(
                        id = 102,
                        action = ActionSpec.Pass,
                        conditions = listOf(Condition.Window(0, 1, invert = true)),
                        source = RULE_SOURCE_BUILTIN,
                        seedKey = SEED_KEY_SCHEDULE,
                    )
                )
            )
        )
        assertEquals(Reason.SCHEDULE, d.reason)
        assertEquals(102L, d.matchedRuleId)
    }

    @Test
    fun `builtin burst rule keeps burst flag and burst reason`() {
        val d = DecisionEngine.decide(
            input(
                rules = listOf(
                    rule(
                        id = 103,
                        action = ActionSpec.Nap(),
                        conditions = listOf(Condition.Burst(windowMinutes = 5, count = 3)),
                        source = RULE_SOURCE_BUILTIN,
                        seedKey = SEED_KEY_BURST,
                    )
                ),
                state = SystemState(burstCounts = mapOf(5 to 3)),
            )
        )
        assertEquals(Reason.BURST, d.reason)
        assertTrue(d.burst)
        assertEquals(103L, d.matchedRuleId)
    }

    @Test
    fun `builtin bypass rule maps to bypass reason`() {
        val d = DecisionEngine.decide(
            input(
                rules = listOf(
                    rule(
                        id = 104,
                        action = ActionSpec.Pass,
                        conditions = listOf(Condition.Apps(setOf("com.example.app"))),
                        source = RULE_SOURCE_BUILTIN,
                        seedKey = SEED_KEY_BYPASS_PREFIX + "com.example.app",
                    )
                )
            )
        )
        assertEquals(Reason.BYPASS, d.reason)
        assertEquals(104L, d.matchedRuleId)
    }

    @Test
    fun `user rule with same condition keeps action reason`() {
        val d = DecisionEngine.decide(
            input(
                rules = listOf(
                    rule(
                        id = 105,
                        action = ActionSpec.Pass,
                        conditions = listOf(Condition.SystemState(SystemKind.DND)),
                    )
                ),
                state = SystemState(dndActive = true),
            )
        )
        assertEquals(Reason.RULE_PASS, d.reason)
    }

    // ── L3 ──

    @Test
    fun `fallback naps to the next grid point`() {
        val d = DecisionEngine.decide(input(settings = AppSettings(defaultIntervalMin = 30)))
        assertEquals(ActionType.NAP, d.action)
        assertEquals(Grid.nextGridPoint(now, 30L), d.releaseAt)
        assertEquals(30, d.intervalMinutes)
        assertEquals(Reason.NAP_GRID, d.reason)
        assertEquals(0L, d.matchedRuleId)
    }
}
