# NotiDoze 架构梳理与重构方案

> 基线：当前工作区（第一版迭代 + UI/UX 迭代），单 `:app` 模块，6440 行业务代码，Room v12，27 个 JVM 单测。
> 目标：在不改变现有行为的前提下，把「决策不可测、执行不可拆、UI 直连数据库」三处结构性债务收敛，并给出可注册的扩展点。

## 0. 结论摘要

1. **最大的债是决策层不纯**：`RuleEngine` 同时读 `DigestDao`、`NotificationManager`、`AudioManager`、`PowerManager`、`CalendarChecker`，导致规则只能靠真机验证，现有单测只覆盖了 Grid/KeywordMatcher/BurstWindow 三个叶子工具。
2. **第二处是执行层过载**：`ReleaseManager` 502 行，同时承担渠道管理、队列读取、通知发布、状态落库、闹钟调度、会话切换、外部展示刷新与诊断埋点，靠一个 `Mutex` 兜并发。
3. **第三处是边界缺失**：UI 直接调 `DigestDao`/`RuleDao`，规则摘要与动作文案（`ruleConditionText`/`ruleActionText`）写在 Compose 里，权限快照在首页/设置/诊断三处重复实现。
4. 重构顺序应是 **纯函数化决策 → 仓储化数据 → 拆分执行层 → 注册式扩展 → 平台能力与测试基建**；每一步都可用现有 27 个测试 + 编译作为护栏，且保留门面类保证调用点不变。
5. 不要现在做的事：多模块拆分、Hilt、规则表达式 DSL、数据库重设计、WorkManager 兜底。当前规模下手写 `AppContainer` + 包级分层足够。

---

## 1. 现状结构盘点

### 1.1 模块职责与规模

| 包 | 核心类型 | 行数 | 职责 | 主要依赖 |
| --- | --- | --- | --- | --- |
| `listener/` | `NotiDozeListener` | 258 | 通知进入、撤下校验、实体落库、动作分派、断线重连 | `rules`、`release`、`data`、`util` |
| `rules/` | `RuleEngine`、`BurstWindow` | 312 | L0–L3 分层决策 | `data`（Dao/规则实体）、`util`、Android 系统服务 |
| `release/` | `ReleaseManager`、`PlaceholderNotifier`、`PendingIntentCache`、`NotificationActionReceiver` | 650 | 渠道、叫醒、丢弃、再打盹、闹钟、会话、占位通知 | `data`、`util`、`NotiDozeApp.container` |
| `data/` | `AppDatabase`、`DigestDao`、`RuleDao`、`SettingsRepository`、`Entities`、`Reasons` | 555 | Room 表 / 状态与动作常量 / DataStore 偏好 | 仅 Room、DataStore |
| `ui/` | `MainScreen`、`HomeScreen`(1199)、`RulesScreen`(1031)、`HistoryScreen`(831)、`MessagesScreen`、`SettingsScreen`、`DiagScreen`、`Common` | ~4000 | 全部界面，同时直接读写 Dao 与设置 | `data`、`release`、`util` |
| `widget/` `tile/` | `NotiDozeWidgetProvider`、`NotiDozeTileService` | 148 | 冷启动补偿、状态渲染 | `release`、`data` |
| `util/` | `AppUtils`、`WidgetUpdater`、`TimeFmt`、`DecisionLog`、`Grid`、`KeywordMatcher`、`CalendarChecker`、`CsvExporter` | ~500 | 平台查询与格式化 | Android 平台 |

### 1.2 依赖方向（现状）

```
ui ──┬──> data(Dao/Settings) ──> Room/DataStore
     ├──> release ──> data
     ├──> util
listener ──> rules ──> data + Android系统服务
     └────> release ──> data + NotiDozeApp.container
widget/tile ──> release / data
release ──> NotiDozeApp.container（全局定位，非注入）
```

问题：`release` 与 `listener` 双向调用；`rules` 越层取数；所有层通过 `applicationContext as NotiDozeApp` 反查容器（隐式服务定位）。

### 1.3 业务逻辑散落 / 重复 / 耦合清单

| 编号 | 位置 | 问题 |
| --- | --- | --- |
| C1 | `ReleaseManager` | 渠道创建+发布+落库+调度+会话+展示刷新耦合在一个 object；`releaseMutex` 粗粒度串行全部路径 |
| C2 | `RuleEngine` | 直接调用 `digestDao.countByPackageSince`、`NotificationManager.currentInterruptionFilter`、`AudioManager.ringerMode`、`PowerManager.isInteractive`、`CalendarChecker` → 纯输入不可构造，无法单测 |
| C3 | `NotiDozeListener` + `RuleEngine` | 通知 extras（title/text/bigText）在两处各自解析；`NotificationSnapshot` 概念缺失 |
| C4 | `HomeScreen` / `SettingsScreen` / `DiagScreen` | 权限快照（监听/通知/精确闹钟/电池/日历）三套重复实现，语义易漂移 |
| C5 | `ui` 全部界面 | 直接使用 `DigestDao`/`RuleDao` Flow 与写操作，测试需真实 Room、无法替换 |
| C6 | `RulesScreen` | `ruleConditionText`/`ruleActionText` 是领域展示逻辑却在 Compose 中，规则摘要无法在历史/诊断复用 |
| C7 | `RuleEntity` | 用户规则与应用默认行为（`appDefault=1`）共用一张表与同一类型，隐含「每包唯一」约束靠代码保证 |
| C8 | 常量层 `Entities.kt` | 状态/动作/条件均为裸 `Int` + `const val`，`when` 分支散落在 listener、ReleaseManager、RulesScreen |
| C9 | `PlaceholderNotifier` / `WidgetUpdater` | 被 listener、ReleaseManager、widget 多处直调，"展示层副作用"无统一入口 |
| C10 | `AppContainer.seedBuiltinRulesIfNeeded` | 内置规则以普通规则行写入（`enabled/createdAt` 控制），与配置规则的差异只靠注释表达 |

---

## 2. 核心链路走读

### 2.1 主链路（输入 / 输出 / 状态）

| # | 步骤 | 输入 | 输出 / 状态变化 | 异常路径 |
| --- | --- | --- | --- | --- |
| 1 | `onNotificationPosted` | `StatusBarNotification` + 可选 `RankingMap` | 触发 `wakeOverdue`（异步）；`handleMutex` 串行处理 | `RankingMap` 取不到 → importance=默认 |
| 2 | 采集上下文 | sbn、settings、now | `originSilent`（原渠道 importance≤LOW）、`highImportance`、正文三段 | `getNotificationChannels` 抛错 → 视为有声 |
| 3 | 决策 | 上述 + 规则列表 | `Decision(action, releaseAt, interval, burst, reason)` | 规则缓存 10s（进程内） |
| 4 | 建实体 + 落库 | sbn + decision | `NotificationEntity`；NAP→0 / PASS→1 / MUTE→2 / DISCARD→3，`record()` 对同 key 打盹项原地更新 | 进程被杀 → 已入库未撤下 |
| 5 | 撤下原通知 | sbn.key | `cancelAndVerify`：撤下 + `activeNotifications` 校验，失败重试 1 次（150ms） | 仍失败 → 改判 PASSED + `CANCEL_FAILED` |
| 6 | 动作执行 | id / decision | NAP：`scheduleNext`+Widget+Placeholder；MUTE：`releaseNow` 静默重发；DISCARD：仅记录 | 并发进入 `releaseMutex` |
| 7 | 调度 | `nextReleaseAt()` | `setExactAndAllowWhileIdle`；无精确权限降级 `setAndAllowWhileIdle` | 队列空 → cancel |
| 8 | 叫醒 | `onTrigger` | `due(now)` → `release()` → `purgeOlderThan` → `scheduleNext` → 刷新展示 | 通知权限关闭 / `SecurityException` → 直接 `markReleased` 防闹钟死循环 |
| 9 | 通知还原 | 队列项 + `PendingIntentCache` | 渠道选择：muted→静音渠道，originSilent→静默引擎，否则有声；逐条带 打开/再打盹/忽略；摘要模式 InboxStyle | 内容意图缓存失效 → 打开源应用/自身 |
| 10 | 历史 | Dao Flow | `recentFlow/passedFlow/releasedFlow` + 搜索/分组/多选/CSV | 导出走 SAF，取消不落盘 |

### 2.2 异常与并发风险

| 编号 | 风险 | 说明 | 建议 |
| --- | --- | --- | --- |
| R1 | 每一步通知都 `wakeOverdue` | 与当前条 `handle` 并发；`releaseMutex` 只护叫醒，不护「读队列+排闹钟」 | 用单一 `NapQueue` 串行化，或把 `wakeOverdue` 改为节流任务 |
| R2 | 先落库后撤下的窗口 | 撤下前进程被杀 → 记录为打盹中但原通知仍在栏里，后续会再叫醒一次 | 增加 `cancelling` 中间态或撤下成功后再 update 时间戳；低概率，可后置 |
| R3 | 通知权限被撤 | 叫醒失败仍 `markReleased`，历史显示「已叫醒」但用户没看到 | 新增 `STATUS_FAILED`（需迁移），后置 |
| R4 | `wakeOnOriginalRemove` 语义 | 为 true 时 `onNotificationRemoved` 直接 return（保持打盹），命名与行为相反 | 重命名/文档化；纯语义修正 |
| R5 | 会话切换竞态 | 在途通知可能按旧 session 决策 | 可接受；如需要，决策时二次校验 session 版本号 |
| R6 | 规则缓存 | 10s TTL + 主动失效，仅进程内；保存后立即生效 | 保持现状，重构时把缓存移到 `RuleRepository` |
| R7 | 撤销清除 | `snooze(ids, 原 releaseAt)`，若已过期会立刻重新叫醒 | 符合预期，需在撤销后重排闹钟（已做 `reschedule`） |
| R8 | 摘要/占位通知 ID | `SUMMARY_NOTIFY_ID = MAX-1` 与占位通知 ID 需保证不冲突 | 集中到 `NotificationIds` 常量对象 |
| R9 | 重连次数上限 | 5 次退避后不再重试，长时间失效 | 下次 `onListenerConnected` 重置；可后置为周期重试 |
| R10 | 时区/时间跳变 | `TIME_SET`/`TIMEZONE_CHANGED` 已统一 `onTrigger` | 保持；窗口计算依赖系统时区，需真机验证 |

---

## 3. 目标架构

### 3.1 分层与依赖规则（包级，不拆 Gradle 模块）

```
ui ──> application ──> domain <── data / platform (实现端口)
```

- `domain`：纯 Kotlin，无 Android 依赖、无 IO。模型 + 决策函数 + 状态机 + 端口接口。
- `application`：用例编排（读取仓储、调用决策、执行副作用、刷新展示），可挂协程但无 Android API。
- `data`：Room/DataStore 实现仓储端口，实体 ↔ 领域模型映射，迁移。
- `platform`：`NotificationListenerService`、AlarmManager、通知渠道、权限、日历、屏幕/铃声采样、widget/tile 适配。
- `ui`：Compose 只依赖 `application` 的用例与 `StateFlow`，不出现 Dao/系统服务查询。

### 3.2 领域模型（建议形态）

```kotlin
// domain/model
data class NotificationSnapshot(
    val key: String, val pkg: String, val appLabel: String,
    val title: String, val text: String, val bigText: String?,
    val category: String?, val postedAt: Long,
    val channelSilent: Boolean, val importance: Int,
    val ongoing: Boolean, val clearable: Boolean,
)

sealed interface Condition {
    data class Apps(val pkgs: Set<String>) : Condition
    data class Categories(val cats: Set<String>) : Condition
    data class Keyword(val pattern: String, val scope: Scope, val regex: Boolean) : Condition
    data class SystemState(val kind: Kind) : Condition       // DND/RINGER/SCREEN/CALENDAR/HIGH
    data class Burst(val windowMin: Int, val count: Int) : Condition
    data class Window(val startMin: Int, val endMin: Int, val inverse: Boolean) : Condition
}

sealed interface ActionSpec {
    data object Pass : ActionSpec
    data object Mute : ActionSpec
    data object Discard : ActionSpec
    data class Nap(val intervalMinutes: Int?, val burst: Boolean = false) : ActionSpec
}

data class Rule(
    val id: Long, val enabled: Boolean, val builtin: Boolean,
    val conditions: List<Condition>, val action: ActionSpec,
    val priority: Long,
)

data class Decision(
    val action: ActionType, val releaseAt: Long?, val reason: Reason,
    val burst: Boolean = false,
)

enum class SessionMode { NONE, PAUSE, FOCUS }
data class Session(val mode: SessionMode, val until: Long)
```

- 领域模型与 Room 实体解耦：`RuleEntity`/`NotificationEntity` 保留为存储结构，用 mapper 转换；避免领域层出现 `@Entity`。
- 条件用**列表**而非固定字段，天然支持「多条件与」与后续注册新条件，替代 `RuleEntity` 的 8 个可空列。

### 3.3 决策引擎纯函数化

```kotlin
// domain/decision
data class DecisionInput(
    val n: NotificationSnapshot,
    val settings: Settings,
    val session: Session,
    val rules: List<Rule>,          // 已排序：内置 → 用户 → 应用默认
    val state: SystemState,         // 一次性采样：dnd/ringer/screenOn/calendarBusyUntil/burstCount
    val now: Long,
)

object DecisionEngine {
    fun decide(input: DecisionInput): Decision   // 纯函数，无 suspend、无 IO
}
```

`SystemState` 由 `platform/SystemStateSampler` 采样一次传入：
`dndActive`、`ringerSilent`、`screenOn`、`calendarBusyUntil`、`burstCount`（按需对本包一次查询）。
这样：L0–L3 全部分支可用 JUnit 穷举；`listener` 只做「采样 → 决策 → 执行」。

### 3.4 用例边界（application）

| 用例 | 输入 | 副作用（通过端口） |
| --- | --- | --- |
| `HandleIncomingNotification` | snapshot + state | 落库、撤下、执行动作、排闹钟、刷新展示 |
| `WakeDueNotifications` | now | 取到期项、发布叫醒、标记状态、清理历史、重排闹钟、刷新展示 |
| `ReleaseNow` / `Dismiss` / `Snooze` / `Restore` | ids | 发布/撤销/改期/恢复 + 重排 + 刷新 |
| `ApplySession` | mode, until | 自动开总闸、写会话、暂停时立即释放、刷新展示 |
| `ExportHistory` / `ClearHistory` | 过滤条件 | 查询、写 CSV（SAF 由 ui 注入 OutputStream） |

### 3.5 扩展点（不改核心即可扩展）

| 扩展 | 机制 | 新增内容 | 需改核心？ |
| --- | --- | --- | --- |
| 新条件 | `Condition` 子类型 + `ConditionEvaluator` 注册表 + 编辑器元数据（标题/图标/参数 schema） | 1 个文件 + 注册 | 否 |
| 新动作 | `ActionSpec` 子类型 + `ActionExecutor` 注册表（执行 + 渠道策略 + 按钮文案） | 1 个文件 + 注册 | 否 |
| 新叫醒策略 | `WakeUpStrategy` 接口（逐条 / 摘要 / 未来分组/静默） | 实现类 | 否 |
| 新统计 | 领域事件 `DecisionMade` / `Released` / `Dismissed` → 订阅者 | 订阅者 | 否 |
| 新内置规则 | `BuiltinRuleProvider.provide(): List<Rule>`，seed 时写入 `builtin=true` | Provider | 否 |

内置规则与配置规则共用 `Rule` 模型，差异只在 `builtin` 标记与编辑权限；匹配顺序：内置（固定优先级段）→ 用户规则（`priority`）→ 应用默认 → 兜底。种子写入保持事务 + 幂等。

### 3.6 会话状态机

```
IDLE ──startFocus──> FOCUS ──expire/stop──> IDLE
IDLE ──startPause──> PAUSED ──expire/stop──> IDLE
FOCUS ──startPause──> PAUSED      PAUSED ──startFocus──> FOCUS
transition(session, event, now): Pair<Session, List<Effect>>
Effect: MasterEnable, ReleaseAll, RefreshPlaceholder, RefreshWidget, Notify(message)
```

会话与总闸的「自动开启」规则收敛在状态机，UI、磁贴、widget 都只调 `ApplySession`。

### 3.7 队列与调度抽象

```kotlin
interface NapQueueRepository {
    fun observePending(): Flow<List<QueueItem>>
    suspend fun nextDueAt(): Long?
    suspend fun due(now: Long): List<QueueItem>
    suspend fun enqueue(item: QueueItem)
    suspend fun markReleased(ids: List<Long>, at: Long)
    suspend fun markCancelled(ids: List<Long>)
    suspend fun restore(items: List<Pair<Long, Long>>)   // id → 原 releaseAt
}

interface AlarmScheduler {
    suspend fun scheduleNext(at: Long?, exact: Boolean)
    suspend fun cancel()
    val diagnostics: AlarmDiagnostics   // lastSetAt/lastTargetAt/lastTriggerAt
}
```

`releaseMutex` 收敛为 `NapQueueRepository` 内部的单写者，或 application 层单协程队列。

### 3.8 仓储与平台能力端口

```kotlin
interface NotificationRepository { suspend fun record(n); suspend fun update(n); fun observe...; suspend fun byIds...; suspend fun purge(before) }
interface RuleRepository { fun observe(): Flow<List<Rule>>; suspend fun snapshot(): List<Rule>; suspend fun upsert(rule); suspend fun delete(id); suspend fun appDefaults() }
interface SettingsStore { val flow: Flow<Settings>; suspend fun current(): Settings; suspend fun update(block) }

interface NotificationGateway { fun areEnabled(): Boolean; suspend fun cancel(key: String); fun channelSilentOf(pkg, channelId, user): Boolean
    fun publishWakeUp(items: List<QueueItem>, channel: WakeChannel, style: WakeStyle) }
interface PermissionGateway { fun snapshot(): PermissionState; fun listenerIntent(); fun exactAlarmIntent(); fun batteryIntent(); fun appDetailsIntent() }
interface SystemStateSampler { suspend fun sample(snapshot: NotificationSnapshot): SystemState }
```

`PermissionState(listener, post, exact, battery, calendar, vendor)` 成为首页/设置/诊断的**唯一来源**，同时提供 `missingRequired` / `missingOptional` 与入口 Intent。

### 3.9 测试策略

| 层 | 手段 | 目标 |
| --- | --- | --- |
| domain | JUnit 纯函数 | 条件矩阵、优先级首条命中、防轰炸锚点、会话转换、时段跨午夜 |
| application | Fake 仓储 + runTest | 用例编排：落库→撤下→失败改判、叫醒→标记→重排、撤销恢复 |
| data | Robolectric + in-memory Room；`exportSchema=true` 后加 MigrationTestHelper | 11→12 迁移、`record()` upsert 语义、purge 只删 1/2 |
| platform | Robolectric（ShadowAlarmManager/NotificationManager） | 渠道创建与静音选择、精确闹钟降级、widget RemoteViews 文本 |
| ui | 现有编译 + 手工真机清单 | 不做截图测试，避免过度投入 |

---

## 4. 分阶段重构路线（小步、可回滚、行为不变）

| 阶段 | 范围 | 验收标准 | 风险 | 回滚 |
| --- | --- | --- | --- | --- |
| **P1 决策纯函数化**（收益最高、风险最低） | 新增 `NotificationSnapshot`、`SystemState`、`DecisionInput`、`DecisionEngine`；`RuleEngine` 改为薄适配（采样→调用）；`listener` 只做采样 | 决策分支单测 ≥ 25 条；现有 27 测试仍绿；无 UI/通知行为变化 | 低（纯搬移 + 输入透传） | 删除新引擎，恢复 `RuleEngine` 实现 |
| **P2 仓储与用例边界** | `NotificationRepository`/`RuleRepository`/`SettingsStore` + Room/DataStore 实现；UI 与 listener 改依赖接口 | `grep` 无 `ui` 直接引用 Dao；构建与单测通过；增删改查语义不变 | 中（改动面广但机械） | 保留旧 Dao 直调分支逐屏切换 |
| **P3 执行层拆分** | `NapQueue` + `AlarmScheduler` + `WakeUpPresenter` + `SessionService`；`ReleaseManager` 保留为门面委托 | 逐条/摘要/静音渠道/撤销/再打盹行为一致；`onTrigger` 与 `wakeOverdue` 不再互相加锁 | 中（并发路径必须逐条核对） | 门面内部切回旧实现 |
| **P4 会话状态机 + 注册式扩展** | `SessionStateMachine`；`Condition`/`Action` 注册表；内置规则改 `builtin` 标记 | 新增一个示例条件/动作仅新增文件即可生效；首页/磁贴/widget 会话行为一致 | 中 | 条件/动作回退为 `when` 分支 |
| **P5 平台能力与测试基建** | `PermissionGateway`、`SystemStateSampler` 落位；`exportSchema=true` + 迁移测试；Robolectric 覆盖渠道/闹钟 | 权限三处 UI 共用同一快照；迁移测试与 Robolectric 测试入 CI | 低-中 | 逐步替换，接口保留默认实现 |
| **P6 可选后置** | 统计事件、`STATUS_FAILED`、持续重连、多模块拆分 | 按需立项目标 | — | — |

每阶段的护券：`./gradlew :app:assembleDebug :app:testDebugUnitTest` 全绿 + 手工真机清单（通知拦截、改时间、重启、叫醒渠道）。

---

## 5. 必须改 vs 可以后置

### 必须改（不做会持续放大成本）

1. **决策纯函数化**：规则逻辑当前无法单测，任何阈值/条件变更都只能靠真机回归。
2. **`ReleaseManager` 拆分**：502 行 6 类职责 + 粗粒度互斥，新增叫醒策略或状态时必踩并发。
3. **仓储接口化**：UI 直连 Dao 使界面无法脱离数据库测试，也让「消息/历史」两套查询逻辑继续分叉。
4. **权限快照单一来源**：三处重复的快照已经出现文案与判定口径差异（日历/电池/厂商）。
5. **规则展示逻辑外移**：`ruleConditionText`/`ruleActionText` 应属于 domain 的 `RulePresenter`，供历史/诊断/通知摘要复用。

### 可以后置（当前不值得）

- **多 Gradle 模块 / Hilt**：单模块 + `AppContainer` 已足够，收益低于迁移成本。
- **数据库重设计**：现有两张表 + 状态位可支撑到「统计/失败态」需求出现时再迁移。
- **规则表达式 DSL / 可视化优先级图**：注册式条件已覆盖扩展需求。
- **WorkManager 兜底闹钟**：需先有真机 ROM 数据证明 AlarmManager 频繁丢失。
- **失败态 `STATUS_FAILED`**：属语义修正，可与下次迁移合并。
- **Compose 导航框架**：当前 4 个页面，手写状态切换更简单。
- **截图/UI 自动化测试**：投入产出比低，保留真机清单即可。

---

## 6. 一页纸目标结构（落地后）

```
com.notidoze.app
├── domain/            (纯 Kotlin)
│   ├── model/         NotificationSnapshot, Rule, Condition, ActionSpec, Decision, Session, Settings
│   ├── decision/      DecisionEngine, SystemState, Reason
│   ├── session/       SessionStateMachine, Effect
│   ├── rule/          RulePresenter（摘要/动作文案）, BuiltinRuleProvider
│   └── port/          NotificationRepository, RuleRepository, SettingsStore,
│                      NapQueueRepository, AlarmScheduler, NotificationGateway,
│                      PermissionGateway, SystemStateSampler, Clock
├── application/       HandleIncomingNotification, WakeDueNotifications, ReleaseNow,
│                      Dismiss, Snooze, Restore, ApplySession, ExportHistory, ClearHistory
├── data/              Room 实体 + Mapper + 仓储实现 + DataStore 实现 + 迁移
├── platform/          ListenerService, AlarmReceiver, BootReceiver, 渠道, 权限,
│                      Calendar/DND/Ringer/Screen 采样, widget/tile 适配
└── ui/                Compose：只依赖 application 用例与 UiState
```

> 迁移期间保留 `RuleEngine`、`ReleaseManager`、`AppContainer` 作为门面，外部调用点零改动；每阶段完成后即可独立提交与回滚。
