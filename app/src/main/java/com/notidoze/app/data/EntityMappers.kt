package com.notidoze.app.data

import com.notidoze.app.domain.model.ActionSpec
import com.notidoze.app.domain.model.AppSummary
import com.notidoze.app.domain.model.Condition
import com.notidoze.app.domain.model.KeywordScope
import com.notidoze.app.domain.model.NotificationRecord
import com.notidoze.app.domain.model.RecordStatus
import com.notidoze.app.domain.model.Rule
import com.notidoze.app.domain.model.RuleDraft
import com.notidoze.app.domain.model.SystemKind

// ── 通知记录 ──

fun NotificationEntity.toRecord(): NotificationRecord = NotificationRecord(
    id = id,
    key = key,
    packageName = packageName,
    appName = appName,
    title = title,
    text = text,
    bigText = bigText,
    category = category,
    postedAt = postedAt,
    releaseAt = releaseAt,
    releasedAt = releasedAt,
    status = RecordStatus.fromCode(status),
    muted = muted,
    originSilent = originSilent,
    burst = burst,
    reason = reason,
    matchedRuleId = matchedRuleId,
)

fun NotificationRecord.toEntity(): NotificationEntity = NotificationEntity(
    id = id,
    key = key,
    packageName = packageName,
    appName = appName,
    title = title,
    text = text,
    bigText = bigText,
    category = category,
    postedAt = postedAt,
    releaseAt = releaseAt,
    releasedAt = releasedAt,
    status = status.code,
    muted = muted,
    originSilent = originSilent,
    burst = burst,
    reason = reason,
    matchedRuleId = matchedRuleId,
)

fun AppSummaryRow.toSummary(): AppSummary = AppSummary(
    packageName = packageName,
    appName = appName,
    total = total,
    lastAt = lastAt,
    napping = napping,
)

// ── 规则：存储形态 ↔ 编辑形态 ↔ 决策形态 ──

fun RuleEntity.toDraft(): RuleDraft = RuleDraft(
    id = id,
    enabled = enabled,
    packages = packages,
    keyword = keyword,
    regexEnabled = regexEnabled,
    matchScope = matchScope,
    categories = categories,
    systemCondition = systemCondition,
    burstWindowMin = burstWindowMin,
    burstCount = burstCount,
    appDefault = appDefault,
    action = action,
    intervalMinutes = intervalMinutes,
    windowMode = windowMode,
    windowStartMin = windowStartMin,
    windowEndMin = windowEndMin,
    createdAt = createdAt,
    source = source,
    seedKey = seedKey,
    seedVersion = seedVersion,
)

fun RuleDraft.toEntity(): RuleEntity = RuleEntity(
    id = id,
    enabled = enabled,
    packages = packages,
    keyword = keyword,
    regexEnabled = regexEnabled,
    matchScope = matchScope,
    categories = categories,
    systemCondition = systemCondition,
    burstWindowMin = burstWindowMin,
    burstCount = burstCount,
    appDefault = appDefault,
    action = action,
    intervalMinutes = intervalMinutes,
    windowMode = windowMode,
    windowStartMin = windowStartMin,
    windowEndMin = windowEndMin,
    createdAt = createdAt,
    source = source,
    seedKey = seedKey,
    seedVersion = seedVersion,
)

fun RuleEntity.toRule(): Rule = Rule(
    id = id,
    enabled = enabled,
    appDefault = appDefault,
    conditions = buildConditions(),
    action = when (action) {
        ACTION_PASS -> ActionSpec.Pass
        ACTION_MUTE -> ActionSpec.Mute
        ACTION_DISCARD -> ActionSpec.Discard
        else -> ActionSpec.Nap(intervalMinutes)
    },
    order = createdAt,
    source = source,
    seedKey = seedKey,
)

private fun RuleEntity.buildConditions(): List<Condition> = buildList {
    if (packages.isNotBlank()) {
        val pkgs = packages.split(',', '，', '\n').map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        if (pkgs.isNotEmpty()) add(Condition.Apps(pkgs))
    }
    if (categories.isNotBlank()) {
        val cats = categories.split(',', '，').map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        if (cats.isNotEmpty()) add(Condition.Categories(cats))
    }
    when (systemCondition) {
        SYSCOND_DND -> add(Condition.SystemState(SystemKind.DND))
        SYSCOND_RINGER -> add(Condition.SystemState(SystemKind.RINGER))
        SYSCOND_SCREEN_ON -> add(Condition.SystemState(SystemKind.SCREEN_ON))
        SYSCOND_CALENDAR -> add(Condition.SystemState(SystemKind.CALENDAR))
        SYSCOND_HIGH_PRIORITY -> add(Condition.SystemState(SystemKind.HIGH_PRIORITY))
        SYSCOND_BURST -> add(Condition.Burst(burstWindowMin, burstCount))
    }
    if (keyword.isNotBlank()) {
        val scope = when (matchScope) {
            1 -> KeywordScope.TITLE
            2 -> KeywordScope.TEXT
            else -> KeywordScope.TITLE_AND_TEXT
        }
        add(Condition.Keyword(keyword, regexEnabled, scope))
    }
    if (windowMode != WINDOW_ALL_DAY) {
        val start = windowStartMin
        val end = windowEndMin
        if (start != null && end != null) {
            // 放行动作默认「时段外生效」（作息），打盹类动作默认「时段内生效」；
            // WINDOW_INVERSE 取反——这正是 NAP + 自定义时段曾被兜底覆盖的根因。
            val passAction = action == ACTION_PASS
            val invert = if (windowMode == WINDOW_INVERSE) !passAction else passAction
            add(Condition.Window(start, end, invert))
        }
    }
}
