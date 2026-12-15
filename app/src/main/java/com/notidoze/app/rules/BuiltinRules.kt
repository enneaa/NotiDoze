package com.notidoze.app.rules

import com.notidoze.app.data.ACTION_NAP
import com.notidoze.app.data.ACTION_PASS
import com.notidoze.app.data.SYSCOND_BURST
import com.notidoze.app.data.SYSCOND_CALENDAR
import com.notidoze.app.data.SYSCOND_DND
import com.notidoze.app.data.SYSCOND_HIGH_PRIORITY
import com.notidoze.app.data.SYSCOND_NONE
import com.notidoze.app.data.SYSCOND_RINGER
import com.notidoze.app.data.SYSCOND_SCREEN_ON
import com.notidoze.app.data.WINDOW_ALL_DAY
import com.notidoze.app.data.WINDOW_CUSTOM
import com.notidoze.app.data.WINDOW_INVERSE
import com.notidoze.app.domain.model.AppSettings
import com.notidoze.app.domain.model.RULE_SOURCE_BUILTIN
import com.notidoze.app.domain.model.RULE_SOURCE_USER
import com.notidoze.app.domain.model.RuleDraft
import com.notidoze.app.domain.model.SEED_KEY_BURST
import com.notidoze.app.domain.model.SEED_KEY_BYPASS_PREFIX
import com.notidoze.app.domain.model.SEED_KEY_DND
import com.notidoze.app.domain.model.SEED_KEY_SCHEDULE

/**
 * 内置规则的唯一定义处：seed、旧版整理、模板与恢复默认都从这里取，
 * 保证「新装 seed」「老用户整理」「恢复默认」三处口径一致。
 *
 * 模板只存在于代码里，不入库、不参与求值；只有 seed/用户保存后才会成为规则行。
 */
object BuiltinRules {

    /** seed 代次：0=未 seed、1=旧版（5 联动 + 时段 + 防轰炸）、2=当前版（3 条内置） */
    const val SEED_VERSION_NONE = 0
    const val SEED_VERSION_LEGACY = 1
    const val SEED_VERSION_CURRENT = 2

    /** 旧版被移除的内置只在整理时用于识别，不再 seed */
    const val LEGACY_KEY_RINGER = "ringer"
    const val LEGACY_KEY_SCREEN = "screen"
    const val LEGACY_KEY_HIGH_PRIORITY = "high_priority"
    const val LEGACY_KEY_CALENDAR = "calendar"

    private val REMOVED_BUILTIN_KEYS = setOf(
        LEGACY_KEY_RINGER,
        LEGACY_KEY_SCREEN,
        LEGACY_KEY_HIGH_PRIORITY,
        LEGACY_KEY_CALENDAR,
    )

    /** 「新建规则」里的模板：系统条件 + 动作，选中后由编辑器继续微调 */
    data class RuleTemplate(val key: String, val systemCondition: Int, val action: Int)

    val templates: List<RuleTemplate> = listOf(
        RuleTemplate(SEED_KEY_DND, SYSCOND_DND, ACTION_PASS),
        RuleTemplate(LEGACY_KEY_RINGER, SYSCOND_RINGER, ACTION_PASS),
        RuleTemplate(LEGACY_KEY_SCREEN, SYSCOND_SCREEN_ON, ACTION_PASS),
        RuleTemplate(LEGACY_KEY_HIGH_PRIORITY, SYSCOND_HIGH_PRIORITY, ACTION_PASS),
        RuleTemplate(LEGACY_KEY_CALENDAR, SYSCOND_CALENDAR, ACTION_NAP),
    )

    /** 「指定应用放行」模板：先选应用，再落成一条 packages 放行规则 */
    const val TEMPLATE_BYPASS_APPS = "bypass_apps"

    /**
     * 新装 seed：3 条固定内置 + 旧「排除应用」非空时按包生成 bypass 内置。
     * 顺序（createdAt）即优先级：勿扰联动 → 排除应用 → 打盹时段 → 防轰炸。
     */
    fun newInstallSeeds(settings: AppSettings, now: Long): List<RuleDraft> {
        val base = now
        val head = base - 60_000
        val seeds = mutableListOf<RuleDraft>()
        defaultDraft(SEED_KEY_DND, settings, createdAt = head + 1)?.let(seeds::add)
        legacyBypassPackages(settings).forEachIndexed { i, pkg ->
            defaultDraft(
                SEED_KEY_BYPASS_PREFIX + pkg,
                settings,
                createdAt = head + 2 + i,
            )?.let(seeds::add)
        }
        defaultDraft(SEED_KEY_SCHEDULE, settings, createdAt = base + 3_000_000)?.let(seeds::add)
        defaultDraft(SEED_KEY_BURST, settings, createdAt = base + 3_000_001)?.let(seeds::add)
        return seeds
    }

    /** 幂等：已存在同 seedKey 的行不再重复写入（不再用「已有任意规则就跳过」） */
    fun mergeSeeds(existing: List<RuleDraft>, seeds: List<RuleDraft>): List<RuleDraft> {
        val existingKeys = existing.mapNotNull { it.seedKey }.toSet()
        return seeds.filter { it.seedKey == null || it.seedKey !in existingKeys }
    }

    /**
     * 内置规则的默认形态：seed、老用户恢复默认共用。
     * 打盹时段默认停用（显示「设置时段」），勿扰联动 / 防轰炸默认启用。
     */
    fun defaultDraft(
        seedKey: String,
        settings: AppSettings,
        id: Long = 0,
        createdAt: Long = 0,
    ): RuleDraft? = when {
        seedKey == SEED_KEY_DND -> RuleDraft(
            id = id,
            enabled = true,
            systemCondition = SYSCOND_DND,
            action = ACTION_PASS,
            source = RULE_SOURCE_BUILTIN,
            seedKey = seedKey,
            seedVersion = SEED_VERSION_CURRENT,
            createdAt = createdAt,
        )
        seedKey == SEED_KEY_SCHEDULE -> RuleDraft(
            id = id,
            enabled = false,
            action = ACTION_PASS,
            windowMode = if (settings.scheduleInverse) WINDOW_INVERSE else WINDOW_CUSTOM,
            windowStartMin = settings.scheduleStartMin,
            windowEndMin = settings.scheduleEndMin,
            source = RULE_SOURCE_BUILTIN,
            seedKey = seedKey,
            seedVersion = SEED_VERSION_CURRENT,
            createdAt = createdAt,
        )
        seedKey == SEED_KEY_BURST -> RuleDraft(
            id = id,
            enabled = true,
            systemCondition = SYSCOND_BURST,
            burstWindowMin = settings.burstWindowMin,
            burstCount = settings.burstMaxCount,
            action = ACTION_NAP,
            source = RULE_SOURCE_BUILTIN,
            seedKey = seedKey,
            seedVersion = SEED_VERSION_CURRENT,
            createdAt = createdAt,
        )
        seedKey.startsWith(SEED_KEY_BYPASS_PREFIX) -> RuleDraft(
            id = id,
            enabled = true,
            packages = seedKey.removePrefix(SEED_KEY_BYPASS_PREFIX),
            action = ACTION_PASS,
            source = RULE_SOURCE_BUILTIN,
            seedKey = seedKey,
            seedVersion = SEED_VERSION_CURRENT,
            createdAt = createdAt,
        )
        else -> null
    }

    /** 旧版整理计划：只标记未修改的旧内置，移除未修改且未启用的已删除内置 */
    data class LegacyReconcile(
        val updates: List<RuleDraft>,
        val deleteIds: List<Long>,
        val markedBuiltin: Int,
        val removedFromList: Int,
    )

    fun planLegacyReconcile(rules: List<RuleDraft>): LegacyReconcile {
        val updates = mutableListOf<RuleDraft>()
        val deleteIds = mutableListOf<Long>()
        var marked = 0
        var removed = 0
        rules.filter {
            !it.appDefault && it.source == RULE_SOURCE_USER && it.seedVersion == null
        }.forEach { rule ->
            val key = legacyBuiltinKey(rule) ?: return@forEach
            if (key in REMOVED_BUILTIN_KEYS) {
                // 启用过的保持原样（继续作为「我的」规则）；未启用的移出列表
                if (rule.enabled) return@forEach
                deleteIds += rule.id
                removed++
            } else {
                updates += rule.copy(
                    source = RULE_SOURCE_BUILTIN,
                    seedKey = key,
                    seedVersion = SEED_VERSION_LEGACY,
                )
                marked++
            }
        }
        return LegacyReconcile(
            updates = updates,
            deleteIds = deleteIds,
            markedBuiltin = marked,
            removedFromList = removed,
        )
    }

    /**
     * 字段指纹：只按规则自身字段识别旧版内置，不依赖旧偏好值。
     * 忽略 id / createdAt / enabled，便于识别用户只改过开关的旧内置。
     */
    fun legacyBuiltinKey(rule: RuleDraft): String? {
        if (rule.appDefault) return null
        if (rule.keyword.isNotBlank() || rule.categories.isNotBlank()) return null
        val packages = packageList(rule.packages)
        val noWindow = rule.windowMode == WINDOW_ALL_DAY
        val pass = rule.action == ACTION_PASS
        return when {
            packages.isEmpty() && noWindow && pass && rule.systemCondition == SYSCOND_DND ->
                SEED_KEY_DND
            packages.isEmpty() && noWindow && pass && rule.systemCondition == SYSCOND_RINGER ->
                LEGACY_KEY_RINGER
            packages.isEmpty() && noWindow && pass && rule.systemCondition == SYSCOND_SCREEN_ON ->
                LEGACY_KEY_SCREEN
            packages.isEmpty() && noWindow && pass && rule.systemCondition == SYSCOND_HIGH_PRIORITY ->
                LEGACY_KEY_HIGH_PRIORITY
            packages.isEmpty() && noWindow && rule.systemCondition == SYSCOND_CALENDAR &&
                rule.action == ACTION_NAP -> LEGACY_KEY_CALENDAR
            packages.isEmpty() && noWindow && rule.systemCondition == SYSCOND_BURST &&
                rule.action == ACTION_NAP -> SEED_KEY_BURST
            packages.isEmpty() && !noWindow && pass && rule.systemCondition == SYSCOND_NONE &&
                rule.windowStartMin != null && rule.windowEndMin != null -> SEED_KEY_SCHEDULE
            // 旧「排除应用」按包生成，每条只含一个应用；多应用放行视为用户规则
            packages.size == 1 && noWindow && pass && rule.systemCondition == SYSCOND_NONE ->
                SEED_KEY_BYPASS_PREFIX + packages.first()
            else -> null
        }
    }

    private fun legacyBypassPackages(settings: AppSettings): List<String> =
        packageList(settings.bypassPackages).distinct()

    private fun packageList(raw: String): List<String> =
        raw.split(',', '，', ';', '；', '\n')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
}
