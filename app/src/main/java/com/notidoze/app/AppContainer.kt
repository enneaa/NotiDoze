package com.notidoze.app

import android.content.Context
import androidx.room.Room
import com.notidoze.app.application.DecisionService
import com.notidoze.app.application.HandleIncomingNotification
import com.notidoze.app.application.SessionCoordinator
import com.notidoze.app.application.WakeUpCoordinator
import com.notidoze.app.application.port.CalendarGateway
import com.notidoze.app.application.port.NotificationRepository
import com.notidoze.app.application.port.PermissionGateway
import com.notidoze.app.application.port.RuleRepository
import com.notidoze.app.data.ACTION_PASS
import com.notidoze.app.data.AppDatabase
import com.notidoze.app.data.RoomNotificationRepository
import com.notidoze.app.data.RoomRuleRepository
import com.notidoze.app.data.SettingsRepository
import com.notidoze.app.domain.model.RuleDraft
import com.notidoze.app.platform.AndroidCalendarGateway
import com.notidoze.app.platform.AndroidPermissionGateway
import com.notidoze.app.platform.AndroidSystemStateSampler
import com.notidoze.app.platform.NotificationSnapshotFactory
import com.notidoze.app.platform.PendingIntentMemorizer
import com.notidoze.app.release.AndroidAlarmScheduler
import com.notidoze.app.release.AndroidDisplayPort
import com.notidoze.app.release.AndroidWakeUpPresenter
import com.notidoze.app.release.PendingIntentCache
import com.notidoze.app.rules.BuiltinRules
import com.notidoze.app.rules.RuleEngine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** 手动轻量 DI 容器：唯一组装点，UI/平台层只拿接口 */
class AppContainer(context: Context) {

    private val appContext = context.applicationContext

    val database: AppDatabase = Room.databaseBuilder(
        appContext,
        AppDatabase::class.java,
        "notidoze.db"
    )
        .addMigrations(
            AppDatabase.MIGRATION_11_12,
            AppDatabase.MIGRATION_12_13,
            AppDatabase.MIGRATION_13_14,
        )
        .build()

    val settings = SettingsRepository(appContext)

    // ── 仓储（Room 适配）──
    val notifications: NotificationRepository =
        RoomNotificationRepository(database.digestDao())
    val rules: RuleRepository = RoomRuleRepository(database)

    // ── 平台能力 ──
    val permissions: PermissionGateway = AndroidPermissionGateway(appContext)
    val calendar: CalendarGateway = AndroidCalendarGateway(appContext)
    val snapshots = NotificationSnapshotFactory(appContext)

    /** 原通知的 PendingIntent 无法持久化，只能在进程内存里缓存，过期后回退为打开 App */
    val intentCache = PendingIntentCache()
    private val intents = PendingIntentMemorizer(intentCache)

    val alarms = AndroidAlarmScheduler(appContext)
    private val presenter = AndroidWakeUpPresenter(appContext, intentCache, settings)
    private val display = AndroidDisplayPort(appContext)

    // ── 用例 ──
    private val decisions = DecisionService(
        rules = rules,
        sampler = AndroidSystemStateSampler(appContext, notifications, calendar),
        selfPackage = appContext.packageName,
    )

    /** 规则引擎门面：保留既有入口，内部委托纯函数决策引擎 */
    val ruleEngine = RuleEngine(decisions)

    val wakeUp = WakeUpCoordinator(
        notifications = notifications,
        settings = settings,
        presenter = presenter,
        alarms = alarms,
        display = display,
        intents = intents,
    )

    val sessions = SessionCoordinator(
        settings = settings,
        notifications = notifications,
        wakeUp = wakeUp,
        display = display,
    )

    val incoming = HandleIncomingNotification(
        // 统一经规则引擎门面决策，保证门面不是死代码
        decisions = ruleEngine,
        settings = settings,
        notifications = notifications,
        wakeUp = wakeUp,
        intents = intents,
    )

    /** 启动兜底：按保留天数清理历史（不依赖闹钟触发，长期无通知也能清理） */
    suspend fun purgeHistoryIfDue() {
        val keepDays = settings.current().keepHistoryDays
        if (keepDays > 0) {
            notifications.purgeOlderThan(
                System.currentTimeMillis() - keepDays * 24L * 60 * 60 * 1000
            )
        }
    }

    /** 老用户整理的一次性结果提示（>0 表示移出了多少条旧内置） */
    private val _builtinMigrationNotice = MutableStateFlow(0)
    val builtinMigrationNotice: StateFlow<Int> = _builtinMigrationNotice.asStateFlow()

    fun consumeBuiltinMigrationNotice() {
        _builtinMigrationNotice.value = 0
    }

    /**
     * 内置规则收敛入口（幂等，按内置 seed 版本执行）：
     * - v0 新装（库为空）：seed 当前 3 条 + 旧「排除应用」按包生成的内置；
     * - v0 但库里已有规则（DataStore 标记丢失）：按 legacy 处理，只做指纹整理，绝不重复 seed；
     * - v1 老用户：按字段指纹 + seed 时间簇只标记未修改的旧内置，
     *   未修改且未启用的 4 条已删除内置移出列表；
     * - v2：已完成，直接返回。
     * 返回值用于一次性结果提示（0 表示无需提示）。
     */
    suspend fun seedBuiltinRulesIfNeeded(): Int {
        val s = settings.current()
        val existing = rules.drafts()
        return when (BuiltinRules.effectiveSeedVersion(s.builtinSeedVersion, existing.isNotEmpty())) {
            BuiltinRules.SEED_VERSION_CURRENT -> 0

            BuiltinRules.SEED_VERSION_LEGACY -> {
                val plan = BuiltinRules.planLegacyReconcile(existing)
                plan.updates.forEach { rules.save(it) }
                plan.deleteIds.forEach { rules.delete(it) }
                settings.setBuiltinSeedVersion(BuiltinRules.SEED_VERSION_CURRENT)
                if (plan.removedFromList > 0) {
                    _builtinMigrationNotice.value = plan.removedFromList
                }
                plan.removedFromList
            }

            else -> {
                // 不以「已有任意规则」作为跳过条件；同 seedKey 已存在时自动跳过，保证幂等
                val seeds = BuiltinRules.mergeSeeds(
                    existing = existing,
                    seeds = BuiltinRules.newInstallSeeds(s, System.currentTimeMillis()),
                )
                if (seeds.isNotEmpty()) rules.saveAll(seeds)
                settings.setBuiltinSeedVersion(BuiltinRules.SEED_VERSION_CURRENT)
                0
            }
        }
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
                rules.save(
                    RuleDraft(
                        keyword = kw,
                        regexEnabled = cur.keywordRegexEnabled,
                        matchScope = cur.keywordMatchScope,
                        action = ACTION_PASS,
                        createdAt = System.currentTimeMillis(),
                    )
                )
            }
        settings.setKeywordBypass("")
    }
}
