package com.notidoze.app.rules

import android.service.notification.StatusBarNotification
import com.notidoze.app.data.ACTION_DISCARD
import com.notidoze.app.data.ACTION_MUTE
import com.notidoze.app.data.ACTION_NAP
import com.notidoze.app.data.ACTION_PASS
import com.notidoze.app.data.AppSettings
import com.notidoze.app.data.DigestDao
import com.notidoze.app.data.Reasons
import com.notidoze.app.data.RuleDao
import com.notidoze.app.data.RuleEntity
import com.notidoze.app.data.SESSION_FOCUS
import com.notidoze.app.data.SESSION_PAUSE
import com.notidoze.app.data.SYSCOND_BURST
import com.notidoze.app.data.SYSCOND_CALENDAR
import com.notidoze.app.data.SYSCOND_DND
import com.notidoze.app.data.SYSCOND_HIGH_PRIORITY
import com.notidoze.app.data.SYSCOND_RINGER
import com.notidoze.app.data.SYSCOND_SCREEN_ON
import com.notidoze.app.data.WINDOW_ALL_DAY
import com.notidoze.app.data.WINDOW_CUSTOM
import com.notidoze.app.data.WINDOW_INVERSE
import com.notidoze.app.util.CalendarChecker
import com.notidoze.app.util.Grid
import com.notidoze.app.util.KeywordMatcher

/**
 * 规则引擎：分层决策模型。
 *
 * L0 物理与总闸：总闸 / 会话暂停 / 自身应用 / 常驻通知 / 免拦截分类
 * L1 全局会话：日历联动 / 专注会话（强意图，压制一切选择性规则）
 * L2 选择性：内置联动（勿扰/铃声/屏幕/高优先级）→ 自定义规则（按顺序首条命中）
 *    → 应用默认行为（消息页右上角设置）
 * L3 全局兜底：打盹时段 / 防轰炸 / 网格打盹
 */
class RuleEngine(
    private val context: android.content.Context,
    private val ruleDao: RuleDao,
    private val digestDao: DigestDao,
) {

    data class Decision(
        /** 使用的最终动作：ACTION_NAP / ACTION_PASS / ACTION_MUTE */
        val action: Int,
        /** 打盹时的计划叫醒时间 */
        val releaseAt: Long,
        /** 实际使用的间隔（分钟） */
        val intervalMinutes: Int,
        /** 防轰炸强制打盹 */
        val burst: Boolean = false,
        /** 决策原因码（Reasons） */
        val reason: String? = null,
    )

    /** 每条通知的判定上下文（一次构建，分层传递） */
    private data class Ctx(
        val sbn: StatusBarNotification,
        val settings: AppSettings,
        val now: Long,
        val interval: Int,
        val title: String,
        val text: String,
        val bigText: String?,
        /** 由 RankingMap 读取的高重要性判定（替代已废弃的 Notification.priority） */
        val highImportance: Boolean,
    )

    // ── 进程内规则缓存（2s TTL）：每条通知不再重复查库 ──

    @Volatile private var rulesCache: List<RuleEntity> = emptyList()
    @Volatile private var appDefaultsCache: List<RuleEntity> = emptyList()
    @Volatile private var rulesCacheAt = 0L

    /** 规则保存 / 删除后立即失效缓存，避免 2s 内仍按旧规则判定 */
    fun invalidateCache() {
        rulesCacheAt = 0L
    }

    private suspend fun getRules(now: Long): List<RuleEntity> {
        if (now - rulesCacheAt > CACHE_TTL_MS) {
            rulesCache = ruleDao.all()
            appDefaultsCache = ruleDao.appDefaults()
            rulesCacheAt = now
        }
        return rulesCache
    }

    suspend fun evaluate(
        sbn: StatusBarNotification,
        settings: AppSettings,
        now: Long,
        highImportance: Boolean = false,
    ): Decision {
        val extras = sbn.notification.extras
        val ctx = Ctx(
            sbn = sbn,
            settings = settings,
            now = now,
            interval = settings.defaultIntervalMin,
            title = extras.getCharSequence(android.app.Notification.EXTRA_TITLE)?.toString() ?: "",
            text = extras.getCharSequence(android.app.Notification.EXTRA_TEXT)?.toString() ?: "",
            bigText = extras.getCharSequence(android.app.Notification.EXTRA_BIG_TEXT)?.toString(),
            highImportance = highImportance,
        )

        evaluateL0(ctx)?.let { return it }
        evaluateL1(ctx)?.let { return it }
        evaluateL2(ctx)?.let { return it }
        return evaluateL3(ctx)
    }

    // ── L0 物理与总闸 ──

    private fun evaluateL0(ctx: Ctx): Decision? {
        val pass = { reason: String? -> Decision(ACTION_PASS, 0, 0, reason = reason) }
        if (!ctx.settings.masterEnabled) return pass(Reasons.MASTER_OFF)
        if (ctx.settings.sessionMode == SESSION_PAUSE && ctx.settings.sessionUntil > ctx.now) {
            return pass(Reasons.PAUSED)
        }
        if (ctx.sbn.packageName == context.packageName) return pass(Reasons.SELF_APP)
        if (ctx.sbn.isOngoing || !ctx.sbn.isClearable) return pass(Reasons.SYSTEM)
        val category = ctx.sbn.notification.category
        if (category != null && category in BYPASS_CATEGORIES) return pass(Reasons.SYSTEM)
        return null
    }

    // ── L1 全局会话：强意图，压制一切选择性规则 ──

    private fun evaluateL1(ctx: Ctx): Decision? {
        val s = ctx.settings
        if (s.sessionMode == SESSION_FOCUS && s.sessionUntil > ctx.now) {
            return Decision(ACTION_NAP, s.sessionUntil, ctx.interval, reason = Reasons.FOCUS)
        }
        return null
    }

    // ── L2 内置联动 + 自定义规则 + 应用默认行为 ──

    private suspend fun evaluateL2(ctx: Ctx): Decision? {
        // 规则（内置与自定义完全同构）：顺序匹配，首条命中生效
        var hit: RuleEntity? = null
        for (rule in getRules(ctx.now)) {
            if (rule.enabled && ruleMatches(rule, ctx)) {
                hit = rule
                break
            }
        }
        if (hit != null) return applyRule(hit, ctx, fromAppDefault = false)

        // 应用默认行为：优先级低于自定义规则
        val appDefault = appDefaultsCache.firstOrNull {
            it.enabled && it.packages.split(',', '，', '\n').map { p -> p.trim() }
                .any { p -> p == ctx.sbn.packageName }
        }
        if (appDefault != null) return applyRule(appDefault, ctx, fromAppDefault = true)

        return null
    }

    private suspend fun applyRule(
        rule: RuleEntity,
        ctx: Ctx,
        fromAppDefault: Boolean,
    ): Decision {
        val reason = when {
            fromAppDefault -> Reasons.RULE_APP
            rule.action == ACTION_PASS -> Reasons.RULE_PASS
            rule.action == ACTION_MUTE -> Reasons.RULE_MUTE
            else -> Reasons.RULE_NAP
        }
        return when (rule.action) {
            ACTION_PASS -> Decision(ACTION_PASS, 0, 0, reason = reason)
            ACTION_MUTE -> Decision(ACTION_MUTE, ctx.now, 0, reason = reason)
            ACTION_DISCARD -> Decision(ACTION_DISCARD, 0, 0, reason = Reasons.DISCARD)
            else -> {
                val interval = rule.intervalMinutes?.takeIf { it > 0 } ?: ctx.interval
                // 日历规则：打盹到忙碌日程结束
                if (rule.systemCondition == SYSCOND_CALENDAR) {
                    val until = CalendarChecker.busyUntil(context, ctx.now)
                        ?: Grid.nextGridPoint(ctx.now, interval.toLong())
                    return Decision(ACTION_NAP, until, interval, reason = reason)
                }
                // 刷屏规则：复用同应用仍有效的锚点，否则以 now + window 开新窗口，并钳制在 2×window
                if (rule.systemCondition == SYSCOND_BURST) {
                    val window = (rule.burstWindowMin ?: ctx.settings.burstWindowMin).coerceAtLeast(1)
                    val anchor = digestDao.burstAnchor(ctx.sbn.packageName)?.releaseAt
                    return Decision(
                        ACTION_NAP,
                        BurstWindow.releaseAt(ctx.now, window, anchor),
                        interval,
                        burst = true,
                        reason = Reasons.NAP_BURST,
                    )
                }
                Decision(
                    ACTION_NAP,
                    Grid.nextGridPoint(ctx.now, interval.toLong()),
                    interval,
                    reason = reason,
                )
            }
        }
    }

    /** 规则条件匹配：应用 × 通知类型 × 系统状态 × 关键词 × 时段；任一条件不满足即不命中 */
    private suspend fun ruleMatches(rule: RuleEntity, ctx: Ctx): Boolean {
        // 应用范围：空 = 全部应用
        if (rule.packages.isNotBlank()) {
            val pkgs = rule.packages.split(',', '，', '\n').map { it.trim() }.filter { it.isNotEmpty() }
            if (ctx.sbn.packageName !in pkgs) return false
        }
        // 通知类型：空 = 不限
        if (rule.categories.isNotBlank()) {
            val cats = rule.categories.split(',', '，').map { it.trim() }.filter { it.isNotEmpty() }
            val current = ctx.sbn.notification.category
            if (current == null || current !in cats) return false
        }
        // 系统状态条件
        when (rule.systemCondition) {
            SYSCOND_DND -> if (!isDndActive()) return false
            SYSCOND_RINGER -> if (!isRingerActive()) return false
            SYSCOND_SCREEN_ON -> if (!isScreenOn()) return false
            SYSCOND_CALENDAR -> if (CalendarChecker.busyUntil(context, ctx.now) == null) return false
            SYSCOND_HIGH_PRIORITY -> if (!ctx.highImportance) return false
            SYSCOND_BURST -> {
                val window = (rule.burstWindowMin ?: ctx.settings.burstWindowMin).coerceAtLeast(1)
                val threshold = (rule.burstCount ?: ctx.settings.burstMaxCount).coerceAtLeast(1)
                val recent = digestDao.countByPackageSince(
                    ctx.sbn.packageName,
                    ctx.now - window * 60_000L,
                )
                if (recent < threshold) return false
            }
        }
        // 关键词：空 = 不限
        if (rule.keyword.isNotBlank() && !KeywordMatcher.hit(
                rule.keyword, rule.regexEnabled, rule.matchScope, ctx.title, ctx.text, ctx.bigText
            )
        ) return false
        // 时段：不在生效时段内 → 该规则不适用（继续匹配后续规则）
        if (rule.windowMode != WINDOW_ALL_DAY) {
            val start = rule.windowStartMin
            val end = rule.windowEndMin
            if (start == null || end == null) return true
            val inside = Grid.inWindow(ctx.now, start, end)
            val applies = if (rule.windowMode == WINDOW_INVERSE) inside else !inside
            if (!applies) return false
        }
        return true
    }

    // ── L3 兜底：网格打盹（时段/防轰炸已内置为普通规则） ──

    private fun evaluateL3(ctx: Ctx): Decision {
        return Decision(
            ACTION_NAP,
            Grid.nextGridPoint(ctx.now, ctx.interval.toLong()),
            ctx.interval,
            reason = Reasons.NAP_GRID,
        )
    }

    private fun isDndActive(): Boolean =
        (context.getSystemService(android.app.NotificationManager::class.java))
            .currentInterruptionFilter.let {
                it != android.app.NotificationManager.INTERRUPTION_FILTER_ALL &&
                    it != android.app.NotificationManager.INTERRUPTION_FILTER_UNKNOWN
            }

    private fun isRingerActive(): Boolean =
        context.getSystemService(android.media.AudioManager::class.java)
            .ringerMode != android.media.AudioManager.RINGER_MODE_NORMAL

    private fun isScreenOn(): Boolean =
        (context.getSystemService(android.os.PowerManager::class.java)).isInteractive

    companion object {
        private const val CACHE_TTL_MS = 2_000L

        private val BYPASS_CATEGORIES = setOf(
            android.app.Notification.CATEGORY_CALL,
            android.app.Notification.CATEGORY_ALARM,
            android.app.Notification.CATEGORY_EVENT,
            android.app.Notification.CATEGORY_REMINDER,
            android.app.Notification.CATEGORY_NAVIGATION,
        )
    }
}
