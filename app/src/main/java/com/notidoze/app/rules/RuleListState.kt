package com.notidoze.app.rules

import com.notidoze.app.domain.model.RuleDraft

/**
 * 规则列表的纯逻辑：筛选与计数放在这里，UI 与单测共用同一口径。
 * 序号始终按完整列表计算，筛选只影响可见性，不影响匹配顺序。
 */
object RuleListState {

    enum class Filter { ALL, ENABLED, DISABLED }

    fun enabledCount(rules: List<RuleDraft>): Int = rules.count { it.enabled }

    /** 保留原始下标，供 UI 显示 1..N 的真实顺序 */
    fun filter(rules: List<RuleDraft>, filter: Filter): List<IndexedValue<RuleDraft>> =
        rules.withIndex().filter { (_, rule) ->
            when (filter) {
                Filter.ALL -> true
                Filter.ENABLED -> rule.enabled
                Filter.DISABLED -> !rule.enabled
            }
        }
}
