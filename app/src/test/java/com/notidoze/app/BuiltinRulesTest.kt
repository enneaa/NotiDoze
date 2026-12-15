package com.notidoze.app

import com.notidoze.app.data.ACTION_NAP
import com.notidoze.app.data.ACTION_PASS
import com.notidoze.app.data.SYSCOND_BURST
import com.notidoze.app.data.SYSCOND_CALENDAR
import com.notidoze.app.data.SYSCOND_DND
import com.notidoze.app.data.SYSCOND_HIGH_PRIORITY
import com.notidoze.app.data.SYSCOND_RINGER
import com.notidoze.app.data.SYSCOND_SCREEN_ON
import com.notidoze.app.data.WINDOW_CUSTOM
import com.notidoze.app.domain.model.AppSettings
import com.notidoze.app.domain.model.RULE_SOURCE_BUILTIN
import com.notidoze.app.domain.model.RuleDraft
import com.notidoze.app.domain.model.SEED_KEY_BURST
import com.notidoze.app.domain.model.SEED_KEY_BYPASS_PREFIX
import com.notidoze.app.domain.model.SEED_KEY_DND
import com.notidoze.app.domain.model.SEED_KEY_SCHEDULE
import com.notidoze.app.rules.BuiltinRules
import com.notidoze.app.rules.RuleListState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 规则收敛的纯逻辑单测：seed、模板、幂等、旧版整理、恢复默认、停用可见/计数 */
class BuiltinRulesTest {

    private val now = 1_700_000_000_000L

    // ── 新装 seed ──

    @Test
    fun `new install seeds exactly three builtins`() {
        val seeds = BuiltinRules.newInstallSeeds(AppSettings(), now)
        assertEquals(3, seeds.size)
        assertEquals(
            listOf(SEED_KEY_DND, SEED_KEY_SCHEDULE, SEED_KEY_BURST),
            seeds.map { it.seedKey },
        )
        assertTrue(seeds.all { it.source == RULE_SOURCE_BUILTIN })

        val dnd = seeds.first { it.seedKey == SEED_KEY_DND }
        assertTrue(dnd.enabled)
        assertEquals(SYSCOND_DND, dnd.systemCondition)
        assertEquals(ACTION_PASS, dnd.action)

        // 打盹时段默认停用（规则行显示「设置时段」）
        val schedule = seeds.first { it.seedKey == SEED_KEY_SCHEDULE }
        assertFalse(schedule.enabled)
        assertEquals(ACTION_PASS, schedule.action)
        assertEquals(WINDOW_CUSTOM, schedule.windowMode)

        val burst = seeds.first { it.seedKey == SEED_KEY_BURST }
        assertTrue(burst.enabled)
        assertEquals(SYSCOND_BURST, burst.systemCondition)
        assertEquals(ACTION_NAP, burst.action)
    }

    @Test
    fun `legacy bypass packages seed builtin pass rules only when non empty`() {
        val plain = BuiltinRules.newInstallSeeds(AppSettings(), now)
        assertTrue(plain.none { it.seedKey?.startsWith(SEED_KEY_BYPASS_PREFIX) == true })

        val seeds = BuiltinRules.newInstallSeeds(
            AppSettings(bypassPackages = "com.a，com.b"),
            now,
        )
        assertEquals(5, seeds.size)
        val bypass = seeds.filter { it.seedKey?.startsWith(SEED_KEY_BYPASS_PREFIX) == true }
        assertEquals(listOf("com.a", "com.b"), bypass.map { it.packages })
        assertTrue(bypass.all { it.action == ACTION_PASS && it.source == RULE_SOURCE_BUILTIN })
    }

    @Test
    fun `removed builtins are templates only and never seeded`() {
        val seededKeys = BuiltinRules.newInstallSeeds(AppSettings(), now)
            .mapNotNull { it.seedKey }
            .toSet()
        val removed = setOf(
            BuiltinRules.LEGACY_KEY_RINGER,
            BuiltinRules.LEGACY_KEY_SCREEN,
            BuiltinRules.LEGACY_KEY_HIGH_PRIORITY,
            BuiltinRules.LEGACY_KEY_CALENDAR,
        )
        assertTrue(seededKeys.intersect(removed).isEmpty())
        // 模板集合仍包含这 4 项，只是编辑器候选，不入库、不参与求值
        assertTrue(BuiltinRules.templates.map { it.key }.containsAll(removed))
    }

    @Test
    fun `merge seeds is idempotent by seed key`() {
        val seeds = BuiltinRules.newInstallSeeds(AppSettings(), now)
        assertEquals(seeds.size, BuiltinRules.mergeSeeds(emptyList(), seeds).size)
        assertTrue(BuiltinRules.mergeSeeds(seeds, seeds).isEmpty())
    }

    // ── 老用户整理 ──

    @Test
    fun `unmodified legacy builtins are marked and disabled deleted ones are removed`() {
        val base = now
        val head = base - 60_000
        val legacy = listOf(
            RuleDraft(
                id = 1, enabled = false, systemCondition = SYSCOND_DND,
                action = ACTION_PASS, createdAt = head + 1,
            ),
            RuleDraft(
                id = 2, enabled = false, systemCondition = SYSCOND_RINGER,
                action = ACTION_PASS, createdAt = head + 2,
            ),
            RuleDraft(
                id = 3, enabled = false, systemCondition = SYSCOND_SCREEN_ON,
                action = ACTION_PASS, createdAt = head + 3,
            ),
            RuleDraft(
                id = 4, enabled = false, systemCondition = SYSCOND_HIGH_PRIORITY,
                action = ACTION_PASS, createdAt = head + 4,
            ),
            RuleDraft(
                id = 5, enabled = false, systemCondition = SYSCOND_CALENDAR,
                action = ACTION_NAP, createdAt = head + 5,
            ),
            RuleDraft(
                id = 6,
                enabled = false,
                action = ACTION_PASS,
                windowMode = WINDOW_CUSTOM,
                windowStartMin = 540,
                windowEndMin = 1080,
                createdAt = base + 3_000_000,
            ),
            RuleDraft(
                id = 7,
                enabled = true,
                systemCondition = SYSCOND_BURST,
                burstWindowMin = 5,
                burstCount = 5,
                action = ACTION_NAP,
                createdAt = base + 3_000_001,
            ),
        )

        val plan = BuiltinRules.planLegacyReconcile(legacy)
        assertEquals(3, plan.markedBuiltin)
        assertEquals(4, plan.removedFromList)
        assertEquals(setOf(2L, 3L, 4L, 5L), plan.deleteIds.toSet())
        assertEquals(
            setOf(SEED_KEY_DND, SEED_KEY_SCHEDULE, SEED_KEY_BURST),
            plan.updates.map { it.seedKey }.toSet(),
        )
        assertTrue(
            plan.updates.all {
                it.source == RULE_SOURCE_BUILTIN &&
                    it.seedVersion == BuiltinRules.SEED_VERSION_LEGACY
            },
        )
    }

    @Test
    fun `same shaped rule outside the seed time cluster stays user`() {
        val base = now
        val head = base - 60_000
        val rules = listOf(
            // 两条时间槽可互相印证，构成 seed 时间簇
            RuleDraft(
                id = 1, enabled = false, systemCondition = SYSCOND_DND,
                action = ACTION_PASS, createdAt = head + 1,
            ),
            RuleDraft(
                id = 2, enabled = true, systemCondition = SYSCOND_BURST,
                burstWindowMin = 5, burstCount = 5,
                action = ACTION_NAP, createdAt = base + 3_000_001,
            ),
            // 同形但 createdAt 远离 seed 簇：用户自建，保留 USER
            RuleDraft(
                id = 3, enabled = false, systemCondition = SYSCOND_DND,
                action = ACTION_PASS, createdAt = base + 30L * 24 * 60 * 60 * 1000,
            ),
        )
        val plan = BuiltinRules.planLegacyReconcile(rules)
        assertEquals(setOf(1L, 2L), plan.updates.map { it.id }.toSet())
        assertTrue(plan.updates.none { it.id == 3L })
    }

    @Test
    fun `single matching row without corroborating cluster stays user`() {
        // 只有一条同形规则时无法确认 seed 时间簇，保守保留为「我的」
        val rule = RuleDraft(
            id = 1,
            enabled = false,
            systemCondition = SYSCOND_DND,
            action = ACTION_PASS,
            createdAt = now - 60_000 + 1,
        )
        val plan = BuiltinRules.planLegacyReconcile(listOf(rule))
        assertTrue(plan.updates.isEmpty())
        assertTrue(plan.deleteIds.isEmpty())
    }

    @Test
    fun `lost datastore flag with existing rules is treated as legacy`() {
        assertEquals(
            BuiltinRules.SEED_VERSION_LEGACY,
            BuiltinRules.effectiveSeedVersion(BuiltinRules.SEED_VERSION_NONE, hasRules = true),
        )
        assertEquals(
            BuiltinRules.SEED_VERSION_NONE,
            BuiltinRules.effectiveSeedVersion(BuiltinRules.SEED_VERSION_NONE, hasRules = false),
        )
        assertEquals(
            BuiltinRules.SEED_VERSION_CURRENT,
            BuiltinRules.effectiveSeedVersion(BuiltinRules.SEED_VERSION_CURRENT, hasRules = true),
        )
    }

    @Test
    fun `modified legacy builtin stays a user rule`() {
        val base = now
        val head = base - 60_000
        // 用户改过勿扰规则（加了关键词）→ 字段指纹不再匹配，保留为「我的」
        val modified = RuleDraft(
            id = 1,
            enabled = false,
            systemCondition = SYSCOND_DND,
            keyword = "bank",
            action = ACTION_PASS,
            createdAt = head + 1,
        )
        // 两条正常旧内置用于印证 seed 时间簇
        val schedule = RuleDraft(
            id = 2, enabled = false, action = ACTION_PASS,
            windowMode = WINDOW_CUSTOM, windowStartMin = 540, windowEndMin = 1080,
            createdAt = base + 3_000_000,
        )
        val burst = RuleDraft(
            id = 3, enabled = true, systemCondition = SYSCOND_BURST,
            burstWindowMin = 5, burstCount = 5,
            action = ACTION_NAP, createdAt = base + 3_000_001,
        )
        val plan = BuiltinRules.planLegacyReconcile(listOf(modified, schedule, burst))
        assertTrue(plan.updates.none { it.id == 1L })
        assertEquals(
            setOf(SEED_KEY_SCHEDULE, SEED_KEY_BURST),
            plan.updates.map { it.seedKey }.toSet(),
        )
        assertTrue(plan.deleteIds.isEmpty())
    }

    @Test
    fun `enabled removed builtin is kept instead of deleted`() {
        val base = now
        val head = base - 60_000
        val dnd = RuleDraft(
            id = 1, enabled = false, systemCondition = SYSCOND_DND,
            action = ACTION_PASS, createdAt = head + 1,
        )
        val enabledRinger = RuleDraft(
            id = 2,
            enabled = true,
            systemCondition = SYSCOND_RINGER,
            action = ACTION_PASS,
            createdAt = head + 2,
        )
        val plan = BuiltinRules.planLegacyReconcile(listOf(dnd, enabledRinger))
        assertTrue(plan.deleteIds.isEmpty())
        assertEquals(setOf(SEED_KEY_DND), plan.updates.map { it.seedKey }.toSet())
        assertTrue(plan.updates.none { it.id == 2L })
    }

    @Test
    fun `restore default keeps id and createdAt`() {
        val restored = BuiltinRules.defaultDraft(
            seedKey = SEED_KEY_DND,
            settings = AppSettings(),
            id = 9,
            createdAt = 123,
        )
        assertTrue(restored != null)
        assertEquals(9L, restored!!.id)
        assertEquals(123L, restored.createdAt)
        assertTrue(restored.enabled)
        assertEquals(RULE_SOURCE_BUILTIN, restored.source)
        assertEquals(BuiltinRules.SEED_VERSION_CURRENT, restored.seedVersion)
    }

    // ── 停用可见 / 计数 ──

    @Test
    fun `list state counts enabled and keeps disabled visible`() {
        val rules = listOf(
            RuleDraft(id = 1, enabled = true),
            RuleDraft(id = 2, enabled = false, source = RULE_SOURCE_BUILTIN, seedKey = SEED_KEY_DND),
            RuleDraft(id = 3, enabled = true),
        )
        assertEquals(2, RuleListState.enabledCount(rules))
        assertEquals(3, RuleListState.filter(rules, RuleListState.Filter.ALL).size)
        assertEquals(
            listOf(1, 3),
            RuleListState.filter(rules, RuleListState.Filter.ENABLED).map { it.index + 1 },
        )
        // 筛选后仍保留真实序号：停用的第 2 条不会被重新编号
        val disabled = RuleListState.filter(rules, RuleListState.Filter.DISABLED)
        assertEquals(1, disabled.size)
        assertEquals(1, disabled.first().index)
    }
}
