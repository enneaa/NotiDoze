package com.notidoze.app

import android.content.Context
import androidx.room.Room
import com.notidoze.app.data.AppDatabase
import com.notidoze.app.data.SettingsRepository
import com.notidoze.app.release.PendingIntentCache
import com.notidoze.app.rules.RuleEngine

/** 手动轻量 DI 容器 */
class AppContainer(context: Context) {

    val database: AppDatabase = Room.databaseBuilder(
        context.applicationContext,
        AppDatabase::class.java,
        "notidoze.db"
    )
        .fallbackToDestructiveMigration()
        .build()

    val settings = SettingsRepository(context.applicationContext)

    val ruleEngine = RuleEngine(
        context.applicationContext,
        database.ruleDao(),
        database.digestDao(),
    )

    /** 原通知的 PendingIntent 无法持久化，只能在进程内存里缓存，过期后回退为打开 App */
    val intentCache = PendingIntentCache()

    /** 启动兜底：按保留天数清理历史（不依赖闹钟触发，长期无通知也能清理） */
    suspend fun purgeHistoryIfDue() {
        val keepDays = settings.current().keepHistoryDays
        if (keepDays > 0) {
            database.digestDao().purgeOlderThan(
                System.currentTimeMillis() - keepDays * 24L * 60 * 60 * 1000
            )
        }
    }

    /**
     * 一次性写入内置规则：与自定义规则完全同构，只是预置好条件与动作。
     * 顺序（createdAt）即优先级：联动/穿透在前，时段/防轰炸作为兜底在后。
     */
    suspend fun seedBuiltinRulesIfNeeded() {
        val s = settings.current()
        if (s.builtinSeeded) return
        val dao = database.ruleDao()
        val base = System.currentTimeMillis()
        val head = base - 60_000

        dao.put(
            com.notidoze.app.data.RuleEntity(
                enabled = s.dndLinked,
                systemCondition = com.notidoze.app.data.SYSCOND_DND,
                action = com.notidoze.app.data.ACTION_PASS,
                createdAt = head + 1,
            )
        )
        dao.put(
            com.notidoze.app.data.RuleEntity(
                enabled = s.ringerLinked,
                systemCondition = com.notidoze.app.data.SYSCOND_RINGER,
                action = com.notidoze.app.data.ACTION_PASS,
                createdAt = head + 2,
            )
        )
        dao.put(
            com.notidoze.app.data.RuleEntity(
                enabled = s.screenLinked,
                systemCondition = com.notidoze.app.data.SYSCOND_SCREEN_ON,
                action = com.notidoze.app.data.ACTION_PASS,
                createdAt = head + 3,
            )
        )
        dao.put(
            com.notidoze.app.data.RuleEntity(
                enabled = s.highPriorityBypass,
                systemCondition = com.notidoze.app.data.SYSCOND_HIGH_PRIORITY,
                action = com.notidoze.app.data.ACTION_PASS,
                createdAt = head + 4,
            )
        )
        dao.put(
            com.notidoze.app.data.RuleEntity(
                enabled = s.calendarLinked,
                systemCondition = com.notidoze.app.data.SYSCOND_CALENDAR,
                action = com.notidoze.app.data.ACTION_NAP,
                createdAt = head + 5,
            )
        )
        // 旧版「排除应用」→ 每个应用一条放行规则
        s.bypassPackages.split(',', '，', ';', '；', '\n')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .forEachIndexed { i, pkg ->
                dao.put(
                    com.notidoze.app.data.RuleEntity(
                        enabled = true,
                        packages = pkg,
                        action = com.notidoze.app.data.ACTION_PASS,
                        createdAt = head + 6 + i,
                    )
                )
            }
        // 打盹时段：时段外放行（CUSTOM = 时段外生效）；反向则时段内放行
        dao.put(
            com.notidoze.app.data.RuleEntity(
                enabled = s.scheduleEnabled,
                action = com.notidoze.app.data.ACTION_PASS,
                windowMode = if (s.scheduleInverse) com.notidoze.app.data.WINDOW_INVERSE
                else com.notidoze.app.data.WINDOW_CUSTOM,
                windowStartMin = s.scheduleStartMin,
                windowEndMin = s.scheduleEndMin,
                createdAt = base + 3_000_000,
            )
        )
        // 防轰炸：同应用窗口内超过阈值 → 打盹到窗口末尾
        dao.put(
            com.notidoze.app.data.RuleEntity(
                enabled = s.burstEnabled,
                systemCondition = com.notidoze.app.data.SYSCOND_BURST,
                burstWindowMin = s.burstWindowMin,
                burstCount = s.burstMaxCount,
                action = com.notidoze.app.data.ACTION_NAP,
                createdAt = base + 3_000_001,
            )
        )
        settings.setBuiltinSeeded(true)
    }

    /** 一次性迁移：旧「全局关键字卡」配置 → 统一规则（放行），迁完清空旧字段 */
    suspend fun migrateLegacyKeywords() {
        val raw = settings.current().keywordBypass
        if (raw.isBlank()) return
        val cur = settings.current()
        raw.split(',', '，', ';', '；', '\n')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .forEach { kw ->
                database.ruleDao().put(
                    com.notidoze.app.data.RuleEntity(
                        keyword = kw,
                        regexEnabled = cur.keywordRegexEnabled,
                        matchScope = cur.keywordMatchScope,
                        action = com.notidoze.app.data.ACTION_PASS,
                        createdAt = System.currentTimeMillis(),
                    )
                )
            }
        settings.setKeywordBypass("")
    }
}
