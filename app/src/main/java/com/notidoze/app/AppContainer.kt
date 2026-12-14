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
import com.notidoze.app.data.ACTION_NAP
import com.notidoze.app.data.ACTION_PASS
import com.notidoze.app.data.AppDatabase
import com.notidoze.app.data.RoomNotificationRepository
import com.notidoze.app.data.RoomRuleRepository
import com.notidoze.app.data.SYSCOND_BURST
import com.notidoze.app.data.SYSCOND_CALENDAR
import com.notidoze.app.data.SYSCOND_DND
import com.notidoze.app.data.SYSCOND_HIGH_PRIORITY
import com.notidoze.app.data.SYSCOND_RINGER
import com.notidoze.app.data.SYSCOND_SCREEN_ON
import com.notidoze.app.data.SettingsRepository
import com.notidoze.app.data.WINDOW_CUSTOM
import com.notidoze.app.data.WINDOW_INVERSE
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
import com.notidoze.app.rules.RuleEngine

/** 手动轻量 DI 容器：唯一组装点，UI/平台层只拿接口 */
class AppContainer(context: Context) {

    private val appContext = context.applicationContext

    val database: AppDatabase = Room.databaseBuilder(
        appContext,
        AppDatabase::class.java,
        "notidoze.db"
    )
        .addMigrations(AppDatabase.MIGRATION_11_12, AppDatabase.MIGRATION_12_13)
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

    /**
     * 一次性写入内置规则：与自定义规则完全同构，只是预置好条件与动作。
     * 顺序（createdAt）即优先级：联动/穿透在前，时段/防轰炸作为兜底在后。
     * 整个过程放在事务里并做幂等检查，避免中途失败留下半套规则。
     */
    suspend fun seedBuiltinRulesIfNeeded() {
        if (settings.current().builtinSeeded) return
        val s = settings.current()
        // 幂等：已有任何规则说明已经写过（或用户已自建），只补标记
        if (rules.drafts().isNotEmpty()) {
            settings.setBuiltinSeeded(true)
            return
        }
        val base = System.currentTimeMillis()
        val head = base - 60_000
        val drafts = mutableListOf(
            RuleDraft(
                enabled = s.dndLinked,
                systemCondition = SYSCOND_DND,
                action = ACTION_PASS,
                createdAt = head + 1,
            ),
            RuleDraft(
                enabled = s.ringerLinked,
                systemCondition = SYSCOND_RINGER,
                action = ACTION_PASS,
                createdAt = head + 2,
            ),
            RuleDraft(
                enabled = s.screenLinked,
                systemCondition = SYSCOND_SCREEN_ON,
                action = ACTION_PASS,
                createdAt = head + 3,
            ),
            RuleDraft(
                enabled = s.highPriorityBypass,
                systemCondition = SYSCOND_HIGH_PRIORITY,
                action = ACTION_PASS,
                createdAt = head + 4,
            ),
            RuleDraft(
                enabled = s.calendarLinked,
                systemCondition = SYSCOND_CALENDAR,
                action = ACTION_NAP,
                createdAt = head + 5,
            ),
        )
        // 旧版「排除应用」→ 每个应用一条放行规则
        s.bypassPackages.split(',', '，', ';', '；', '\n')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .forEachIndexed { i, pkg ->
                drafts += RuleDraft(
                    enabled = true,
                    packages = pkg,
                    action = ACTION_PASS,
                    createdAt = head + 6 + i,
                )
            }
        // 打盹时段：时段外放行（CUSTOM = 时段外生效）；反向则时段内放行
        drafts += RuleDraft(
            enabled = s.scheduleEnabled,
            action = ACTION_PASS,
            windowMode = if (s.scheduleInverse) WINDOW_INVERSE else WINDOW_CUSTOM,
            windowStartMin = s.scheduleStartMin,
            windowEndMin = s.scheduleEndMin,
            createdAt = base + 3_000_000,
        )
        // 防轰炸：同应用窗口内超过阈值 → 打盹到窗口末尾
        drafts += RuleDraft(
            enabled = s.burstEnabled,
            systemCondition = SYSCOND_BURST,
            burstWindowMin = s.burstWindowMin,
            burstCount = s.burstMaxCount,
            action = ACTION_NAP,
            createdAt = base + 3_000_001,
        )
        rules.saveAll(drafts)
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
