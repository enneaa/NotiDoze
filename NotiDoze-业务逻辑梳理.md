# NotiDoze 业务逻辑地图（第一版迭代基线）

> 目标：用一套可复用的领域语言描述 NotiDoze 的通知拦截业务，作为后续重构依据。  
> 基线：`origin/main` 4670ea7 + 第一版迭代 patch；UI 只做表现层投影，不改变本文语义。  
> 结论先行：当前系统本质是**单用户、单会话、单队列、网格批次**的通知拦截器；核心链路稳定，主要阻力集中在 **Rule 四合一、Reason 与实现脱节、Session 不是显式状态机** 三点。

---

## 1. 领域对象与关系

| 对象 | 职责 | 关键状态 | 生命周期 |
|---|---|---|---|
| **NotificationRecord**（通知记录） | 捕获通知内容、决策结果与投递结果；同时充当历史与队列项 | `NAPPING / PASSED / RELEASED / CANCELLED`；正交标记 `muted / originSilent / burst`；`reason` 为字符串码 | 通知到达即入库；NAP 进入队列；到点/手动叫醒后 `RELEASED`；原应用撤回、用户丢弃或规则清除后 `CANCELLED`。`PASSED`、`CANCELLED` 为终态；`RELEASED` 可被"再打盹"拉回 `NAPPING` |
| **Rule**（规则） | 条件 + 动作 + 时段 + 打盹间隔 + 排序，一条规则一次决策 | `enabled`；`createdAt` 兼作排序键；`appDefault` 标记角色 | 首次启动 seed 内置规则；用户增删改、启停、置顶/上移/下移；进程内缓存 2s，保存后主动失效 |
| **AppDefault**（应用默认行为） | 某应用的兜底动作，优先级低于所有普通规则 | 以 `Rule(appDefault=1, packages=pkg)` 表示 | 消息页右上角设置；同一应用理论上一条，但数据库无唯一约束 |
| **Session**（模式会话） | 全局覆盖：暂停=全部放行，专注=全部打盹 | `mode ∈ {NONE, PAUSE, FOCUS}` + `until`；过期靠时间比较 | 首页/磁贴调用 `applySession` 写入；没有显式"结束"事件，过期后仍保留原值，UI 与引擎自行判断 `until > now` |
| **Queue**（打盹队列） | 待叫醒集合 | 隐式投影：`status = NAPPING AND releaseAt > 0` | 无独立实体；按 `releaseAt` 排序；每次变更后重排下一次闹钟 |
| **ReleaseBatch**（叫醒批次） | 一次 `release()` 中所有到期项 | 隐式：`due(now)` 的结果集；摘要通知 ID 固定 | 由闹钟、开机、重连、新通知补偿触发；无批次 ID、无投递结果记录 |
| **History**（历史） | 记录查询、搜索、导出、保留期清理 | 同一张表的终态投影 | 按状态查询；清理仅删除超过保留期的 `PASSED / RELEASED` |
| **Diagnostics**（诊断） | 判定日志与闹钟链路观测 | 进程内 50 条环形缓冲 + 3 个时间戳 | 进程死亡即清空；不持久化 |
| **PermissionState**（权限状态） | 监听、通知发送、精确闹钟、电池白名单、日历 | 每次 UI 读取系统状态 | 不是领域对象，无持久化、无统一网关；引擎不因权限缺失而停止 |
| **Settings**（全局设置） | 总闸、默认间隔、叫醒方式、主题、保留天数、旧版配置 | DataStore 单条记录 | 即时读写；部分字段（防轰炸/作息/排除应用/关键字/联动）只在 seed 时读一次，之后成为遗留双源 |

**关系**

```text
App 1 ── N NotificationRecord N ── 1 Rule（仅隐含，未存 matchedRuleId）
Rule(内置/自定义/应用默认) ── Decision ──> NotificationRecord ──> Queue ──> ReleaseBatch
Session ── 全局覆盖 ──> RuleEngine
NotificationRecord ── 投影 ──> History / 小部件 / 占位通知
PermissionState ── 约束 ──> 监听与叫醒（UI 层检查，非领域强制）
```

---

## 2. 核心流程

### 2.1 主链路

```text
NLS.onNotificationPosted
  → 捕获：originSilent（原渠道 importance ≤ LOW）、highImportance（RankingMap）
  → RuleEngine.evaluate：L0 → L1 → L2 → L3
  → Decision(action, releaseAt, interval, burst, reason)
  → record()：同 key 且仍 NAPPING 则原地更新，否则新增一行
  → 执行：
      PASS    ：不撤下，直接返回（系统原样送达）
      NAP     ：撤下并校验；失败改判 PASSED(cancel_failed)；成功则入队 + 重排闹钟 + 刷新占位/小部件
      MUTE    ：撤下后用静音渠道立即重发，状态直接 RELEASED
      DISCARD ：撤下，状态 CANCELLED，reason=discard
  → 队列：status=NAPPING 的记录按 releaseAt 排序
  → 闹钟：目标 = MIN(releaseAt)，到点叫醒 due(now)
  → 叫醒：逐条还原或合并摘要 → markReleased(releasedAt) → 重排下一次
  → 历史：查询/导出；保留期清理只作用于已放行/已叫醒
```

### 2.2 通知状态流转

| 起点 | 事件 | 终点 | 副作用 / 备注 |
|---|---|---|---|
| 新通知 | 规则 PASS | `PASSED` | 不撤下；终态 |
| 新通知 | 规则 NAP | `NAPPING` | 撤下成功才保留；失败改判 `PASSED` |
| 新通知 | 规则 MUTE | `RELEASED` | 先按已叫醒记录，再撤下并静音重发 |
| 新通知 | 规则 DISCARD | `CANCELLED` | `reason=discard`，无后续提醒 |
| `NAPPING` | 同 key 新通知且仍命中 NAP | `NAPPING` | 内容、`releaseAt`、`reason` 原地刷新 |
| `NAPPING` | 同 key 新通知改判 PASS | `PASSED` | 覆盖原记录；原通知已被撤下，依赖应用重新 post |
| `NAPPING` | 到点 / 手动叫醒 | `RELEASED` | 记录 `releasedAt`；`burst` 保留 |
| `NAPPING` | 原应用撤回（且未开启"撤回后仍叫醒"） | `CANCELLED` | 状态 3，无 reason |
| `NAPPING` | 用户丢弃 / 清空队列 | `CANCELLED` | `reason=discard` |
| `RELEASED` | 再打盹 / 重新打盹 | `NAPPING` | 先撤下代发通知，再重排 `releaseAt` |

> 同 key 仅在 `NAPPING` 时合并；一旦进入终态，再收到同 key 更新会**新增一行**，同一通知在历史中可重复出现。

### 2.3 会话模式

```text
NONE --暂停(until)--> PAUSE      // 写会话；立即叫醒全部队列
NONE --专注(until)--> FOCUS      // 写会话；不叫醒
PAUSE --恢复/过期--> NONE
FOCUS --结束/过期--> NONE
PAUSE/FOCUS --切换到另一模式--> 直接覆盖（无退出事件）
```

- 过期不是事件，只是 `until <= now` 后引擎按 `NONE` 解释。
- `applySession` 在会话非 `NONE` 且总闸关闭时**自动开启总闸**。
- 专注不会重排已入队项的 `releaseAt`；延长/缩短专注时间后，旧队列仍按旧时间叫醒。

### 2.4 规则优先级

```text
L0 物理与总闸：总闸关闭 > 暂停 > 本应用 > 常驻/不可清除 > 免拦截 category
L1 专注会话：命中则直接 NAP 到 sessionUntil
L2 有序规则：内置规则与自定义规则同表，按 createdAt,id 首条命中
   └ 未命中 → 应用默认行为（appDefault=1）
L3 兜底：网格打盹
```

> 代码注释仍把"日历联动"写在 L1，实际它是 L2 的一条普通 NAP 规则；日历条件、防轰炸条件都在 L2。

---

## 3. 业务规则与不变量

### 3.1 必须始终成立的约束

| # | 约束 | 当前实现 |
|---|---|---|
| 1 | 决策顺序固定：L0 → L1 → L2 → L3，前层返回即终止 | 已保证 |
| 2 | 一条通知只产生一个最终动作；动作到状态映射唯一 | 已保证 |
| 3 | PASS 不撤下原通知；NAP/MUTE/DISCARD 必须撤下并校验，失败改判 PASSED | 已保证 |
| 4 | 只有 NAP 进入队列；MUTE 不入队；静音重发不带操作按钮 | 已保证 |
| 5 | 队列 = 所有 `NAPPING` 记录；任何队列变更后必须重排闹钟 | 已保证 |
| 6 | 有队列才有闹钟，闹钟目标 = 最早 `releaseAt`；队列空则取消 | 已保证 |
| 7 | 一次叫醒批次内每条记录最多被投递一次（互斥锁 + 状态标记） | 已保证 |
| 8 | 总闸关闭后不再产生新的 NAPPING；首页关闭总闸会清空队列 | 仅 UI 层保证，领域层未强制 |
| 9 | 暂停期间不保留打盹项：进入暂停即叫醒全部队列 | 服务层保证；直接写会话可绕过 |
| 10 | 专注期间所有可拦截通知打盹到会话结束；已有队列应随会话调整 | 前半已保证；**后半未实现** |
| 11 | 规则条件按 AND 组合；列表按固定顺序首条命中；应用默认最后 | 已保证；应用默认查询无序，存在不确定性 |
| 12 | 防轰炸共享锚点，最晚不超过 `now + 2×window` | 已保证（纯函数单测） |
| 13 | 叫醒渠道：规则静音→静音渠道；原渠道静音→静默还原；否则系统默认；摘要任一条有声则有声 | 已保证 |
| 14 | 历史保留只清理终态 `PASSED / RELEASED`，不清理 `NAPPING` | 已保证；`CANCELLED` 永久保留 |
| 15 | 同 key 更新只在 NAPPING 时合并，终态后新增记录 | 已保证 |
| 16 | 通知发送权限被关闭时，叫醒标记为已叫醒，避免闹钟空转 | 已保证，但内容丢失不可区分 |
| 17 | 时间/时区/开机/覆盖安装后必须重排闹钟 | 已保证（BootReceiver + onTrigger） |
| 18 | 权限不是领域门禁：引擎照常决策，缺权限由 UI 引导 | 现状如此，属设计缺口 |

### 3.2 内置业务策略

- **总闸**：最高优先级；关闭即全部放行。
- **暂停**：L0 放行 + 进入时清空队列，语义是"这段时间通知不拦截"。
- **专注**：L1 全部打盹到会话结束，压制自定义规则；免拦截 category 仍在 L0 放行。
- **防轰炸**：同应用窗口内条数 ≥ 阈值后，后续通知压到同一锚点；锚点取最近一条仍在打盹的 burst 记录。
- **静音**：撤下原通知后立即无声重发；不进入队列，不提供操作按钮。
- **叫醒方式**：全局二选一（逐条 / 合并摘要）；摘要最多 8 行。
- **历史保留**：默认 14 天；`0` 表示不自动清理；只在闹钟/启动/改时间时清理。
- **原应用撤回**：默认取消打盹记录；开启"撤回后仍叫醒"则保持 NAPPING。

---

## 4. 现状中的语义冲突、重复与特例

### 4.1 模型层

1. **Rule 四合一**：一条 `RuleEntity` 同时承载"条件集合、动作、打盹排期参数、应用默认角色"。`systemCondition` 又把环境状态（勿扰/铃声/亮屏）、通知属性（高优先级）、外部数据（日历）、历史聚合（刷屏）塞进同一个枚举，无法表达 AND/OR 组合。
2. **应用默认是角色而非条件**：靠 `appDefault=1` + `packages` 单包名表达，无唯一约束，`appDefaults()` 无排序，命中哪条不确定。
3. **createdAt 双重语义**：既是创建时间又是优先级；置顶/上移通过交换 `createdAt` 实现，时间戳不再是事实。
4. **内置规则不可识别**：seed 后与用户规则完全同构，没有 source/version；仅当规则表为空时 seed，用户删掉内置规则后不会恢复，未来也无法升级内置规则。
5. **旧设置与规则双源**：`burstEnabled / schedule* / bypassPackages / keyword* / dndLinked / ringerLinked / screenLinked / calendarLinked / highPriorityBypass` 只在 seed 时读取，之后 UI 编辑的是规则表；两套配置可长期分叉。
6. **时段语义反转且对 NAP 无效**：`WINDOW_CUSTOM` 实际表示"时段外生效"，`WINDOW_INVERSE` 表示"时段内生效"；更重要的是时段只决定规则是否命中，未命中最终仍走 L3 网格打盹，所以"NAP + 自定义时段"并没有"时段外放行"的效果。
7. **Reason 与实现脱节**：`CALENDAR / DND_LINK / RINGER_LINK / SCREEN_LINK / HIGH_PRIORITY / EXCLUDED / OUT_OF_WINDOW / KEYWORD_RULE*` 等码在 UI 有文案，但引擎只产出 `rule_pass / rule_mute / rule_nap / rule_app / discard / nap_burst / nap_grid` 等通用码；日历打盹也显示"命中规则，按间隔打盹"。

### 4.2 状态层

8. **CANCELLED 三义**：原应用撤回、用户丢弃、规则清除共用状态 3；UI 靠 `reason == "discard"` 这个魔法字符串区分，未持久化真正原因。
9. **MUTE 的状态时序**：监听器先把记录写成 `RELEASED`，再撤下、再重发；若撤下失败又改成 `PASSED`，但 `muted=true` 保留，出现"已放行 + 静音"的矛盾组合。
10. **同 key 终态重复**：通知更新发生在叫醒后，会新增一行；历史里同一条通知可出现多次，且没有 `groupId` 关联。
11. **已撤回记录在历史中不可见**：历史"全部"用 `recentFlow`（仅 0/1/2），没有"已撤回"tab；清理也不删状态 3，导致**在历史页看不见、却永久增长**。应用内列表 `appMessagesFlow` 与首页应用角标却统计全部状态，跨页面数字对不上。
12. **专注队列不随会话调整**：延长专注不会把已入队项推到新结束时间，缩短也不会提前；会出现"会话中叫醒"的语义冲突。
13. **总闸自动开启是隐藏副作用**：`applySession` 在总闸关闭时静默置为 true；首页/磁贴/未来入口都可能触发，用户不知道状态被改。
14. **暂停清队列不是领域不变量**：`applySession` 负责清空，直接调用 `settings.setSession(PAUSE)` 则不会；引擎仍按 L0 放行，但旧队列会按原闹钟叫醒。

### 4.3 执行与投递

15. **防轰炸阈值差一**：计数发生在入库前，`threshold=5` 实际是"已有 5 条，第 6 条触发"；UI 写"5 分钟内超过 5 条"勉强一致，但编辑器标签"触发阈值 5 条"容易被理解为第 5 条触发。计数还包含已放行/已清除记录。
16. **摘要可能二次提醒**：逐条模式在批次 >1 时会额外发一条分组摘要，摘要按"任一条有声"选择有声渠道，可能在一批通知之外再响一次；摘要与逐条通知的渠道策略不统一。
17. **叫醒批次无身份**：`release()` 按 `due(now)` 一次性处理，没有 batchId、没有逐条投递结果；`System.currentTimeMillis()` 的微小差异会让同一逻辑窗口被拆成不同 `releaseAt`。
18. **权限失败即丢弃**：通知发送权限关闭时仍标记 `RELEASED`，领域上无法区分"已送达"与"已丢弃"；用户不会收到补偿提示。
19. **诊断不可追溯**：DecisionLog 仅内存 50 条，重启丢失；没有 matchedRuleId、没有条件快照，无法复盘"为什么这条被拦"。
20. **特例集中**：自身应用、常驻/不可清除、通话/闹钟/日程/提醒/导航 category 直接放行；`wakeOnOriginalRemove=true` 时原应用撤回不改变 NAPPING；`snooze` 可把 `RELEASED` 拉回队列；占位通知只在 NAPPING 或暂停时存在。

---

## 5. 扩展场景与当前阻碍

| 扩展场景 | 当前阻碍 | 需要的模型变化 |
|---|---|---|
| 新增条件（Wi-Fi、地点、前台应用、通知重要性、免打扰级别） | `systemCondition` 单枚举 + 硬编码 `when` + 新增列/迁移 + 编辑页手工加 chip；不能与现有条件 AND/OR | `Condition` 类型化列表 + 条件求值器注册表；条件参数用 JSON/子表 |
| 新增动作（回复、转发、延后到指定时刻、静默到某个时间点） | `ACTION_*` 整数散落在引擎、监听、叫醒、UI；动作除 interval 外无参数 | `ActionSpec`（type + params）；执行器注册表；动作与状态映射集中 |
| 新叫醒策略（按应用摘要、只亮屏时叫醒、最大延迟、分规则策略） | `Decision` 只有 `releaseAt/interval`；`releaseStyle` 是全局 int；批次无模型 | `ReleasePlan / WakePolicy`；每批次策略；投递结果模型 |
| 统计与分析 | 记录是可变的当前状态投影，转换历史丢失；cancelled 不可见；无聚合表；14 天保留限制 | 不可变 `DecisionEvent` + 每日聚合投影；统一保留策略 |
| 多设备同步 | 自增主键、`createdAt` 兼优先级、无 `updatedAt/version/tombstone`、设置本地 DataStore | 稳定 UUID、显式版本、软删除与事件日志、同步边界 |
| 应用级专注 / 多会话 | 全局单会话；`Session` 无 scope | `Session(scope=Global|AppSet|RuleSet)` + 会话状态机 |
| 工作日/节假日时段 | 只有"当日分钟数"，无星期/日期 | `TimeWindow(daysOfWeek, dateRange, start, end)` |
| 内置规则升级/灰度 | 内置规则无来源与版本；seed 只在空表执行 | `RuleSource` + 内置规则版本与迁移策略 |
| 自动化/外部控制（快捷方式、Tasker） | 无稳定命令契约，入口散落在 Activity/Tile/Receiver | 统一 `SessionCommand` / `RuleCommand` 用例层 |
| 回放与测试 | 引擎直接依赖 `Context`、`StatusBarNotification`、DAO | 纯函数 `evaluate(ContextSnapshot)` + 可注入 Clock/Repository |

---

## 6. 一版更通用的概念模型

### 6.1 术语表

| 术语 | 定义 |
|---|---|
| **Capture（捕获）** | 从 NotificationListenerService 收到并标准化的一条通知快照 |
| **Rule（规则）** | 一组条件 + 一个动作 + 显式优先级 + 来源 |
| **Condition（条件）** | 可独立求值的谓词，多个条件默认 AND |
| **Action（动作）** | 对通知的最终处置：放行/打盹/静音/清除 |
| **Decision（决策）** | 一次求值的不可变结果，含动作、原因、命中规则、叫醒计划 |
| **Session（会话）** | 有作用域、有起止的全局覆盖状态，显式状态机 |
| **QueueItem（队列项）** | 待叫醒的通知及其计划时间、批次键、决策原因 |
| **ReleaseBatch（叫醒批次）** | 同一批次键下同时到期的队列项集合 |
| **Delivery（投递）** | 一次实际发通知的结果：送达/被系统抑制/失败 |
| **Bypass（放行）** | 不拦截，保持系统原样 |
| **Grid（网格）** | 以本地零点为基准的固定间隔叫醒点 |
| **Burst（刷屏）** | 同应用在窗口内超过阈值的频率条件 |
| **Retention（保留）** | 终态记录的清理策略 |

### 6.2 统一条件与动作

```kotlin
sealed interface Condition {
  data class AppIn(val packages: Set<String>) : Condition
  data class CategoryIn(val categories: Set<String>) : Condition
  data class Keyword(val expr: String, val scope: MatchScope, val regex: Boolean) : Condition
  data class SystemState(val kind: SystemKind, val params: Map<String, String>) : Condition
  data class TimeWindow(
    val days: Set<DayOfWeek>, val startMin: Int, val endMin: Int, val mode: WindowMode
  ) : Condition
  data class Frequency(val windowMin: Int, val threshold: Int) : Condition
}

data class Rule(
  val id: RuleId,
  val name: String,
  val enabled: Boolean,
  val priority: Int,                 // 显式，独立于创建时间
  val conditions: List<Condition>,   // 默认 AND；未来可加 ConditionGroup 支持 OR
  val action: ActionSpec,
  val source: RuleSource,            // BuiltIn(key, version) / User
)
```

```kotlin
sealed interface ActionSpec {
  data object Pass : ActionSpec
  data class Nap(val policy: NapPolicy) : ActionSpec       // interval / until / anchor / maxDelay
  data object Silent : ActionSpec
  data object Discard : ActionSpec
}
```

**窗口语义显式化**：`WindowMode = Inside | Outside`，并明确"时段只作为条件"；"时段外放行"应写成 `TimeWindow(..., Outside) + Pass`，而不是依赖兜底。

### 6.3 决策结果

```kotlin
data class Decision(
  val action: ActionSpec,
  val reason: Reason,                 // 类型化原因，含数据
  val matchedRuleId: RuleId?,         // 可追溯
  val evaluatedAt: Long,
  val plan: ReleasePlan?              // 仅 Nap 有
)

data class ReleasePlan(
  val at: Long,
  val batchKey: String,               // 同一窗口/同一会话共享
  val policy: WakePolicy,
)
```

`Reason` 建议用 sealed class（`MasterOff / Paused / SelfApp / System / BypassCategory / RuleHit(id) / AppDefault(pkg) / FallbackGrid / Burst(window, count) / Calendar(until)`），展示层直接映射文案，不再存裸字符串。

### 6.4 会话状态机

```text
Idle --Pause(until)--> Paused --Resume/Expire--> Idle
Idle --Focus(until)--> Focus  --Extend(until)--> Focus（重锚队列）
                       Focus  --End/Expire-----> Idle
Paused/Focus --Start(other)--> 新状态（显式退出旧状态）
```

- 唯一活动会话，状态与 `until` 一起持久化。
- `Pause` 进入：flush 队列；`Focus` 进入/延长：把队列中 `releaseAt` 重锚到新 `until`；`Expire`：由时钟/闹钟事件驱动一次状态迁移。
- 总闸不再被会话隐式修改；若业务要求"暂停自动开总闸"，作为显式命令结果返回给 UI。

### 6.5 队列与调度策略

```kotlin
data class QueueItem(
  val id: QueueItemId,
  val notificationId: NotificationId,
  val scheduledAt: Long,
  val batchKey: String,
  val reason: Reason,
)

interface SchedulePolicy {
  suspend fun nextBatch(now: Long): ReleaseBatch?
}

data class ReleaseBatch(val key: String, val dueAt: Long, val items: List<QueueItem>)
data class DeliveryReport(val batchKey: String, val delivered: Int, val suppressed: Int, val failed: Int)
```

不变量：`QueueItem` 与 `NotificationRecord` 一一对应且状态为 NAPPING；闹钟是队列投影；`deliver(batch)` 幂等；每批次必须产出 `DeliveryReport`，区分"送达/被抑制/失败"。

### 6.6 决策管线（Policy Pipeline）

```text
GatePolicy（总闸/自身/常驻/免拦截 category）
  → SessionPolicy（Pause 放行 / Focus 打盹到 until）
  → OrderedRulePolicy（显式 priority，首条命中）
  → AppDefaultPolicy（按包名兜底）
  → FallbackPolicy（网格打盹）
```

每一层输入 `Capture + ContextSnapshot + Session`，输出 `Decision?`；命中即终止。内置联动不再以"数据库普通规则"的身份存在，而是管线的内置策略或带 `BuiltIn` 来源的规则。

### 6.7 仓储边界

| 边界 | 职责 | 不应承担 |
|---|---|---|
| **NotificationRepository** | 捕获入库、状态更新、按状态/应用查询 | 规则判断、叫醒投递 |
| **RuleRepository** | 规则 CRUD、排序、来源与版本 | 运行时条件求值 |
| **SessionRepository** | 会话状态读取、命令（Pause/Focus/Resume/Expire） | UI 展示逻辑 |
| **QueueRepository** | 入队、到期查询、批次标记、出队 | 通知内容渲染 |
| **SettingsRepository** | 纯偏好（默认间隔、主题、保留天数） | 业务规则（应为 Rule） |
| **PermissionGateway** | 统一读取监听/通知/精确闹钟/电池/日历状态 | 业务决策 |
| **ReleaseGateway** | 发通知、撤通知、选渠道、摘要 | 状态机与持久化 |
| **Clock / AlarmScheduler** | 当前时间、网格计算、闹钟设置 | 业务判断 |
| **DiagnosticsRepository** | 不可变 `DecisionEvent`、投递结果、查询 | 业务规则 |

UI 只依赖用例层（`EvaluateCapture`、`ApplySession`、`WakeBatch`、`ExportHistory`），不再直接读 DAO 或系统权限。

### 6.8 建议的迁移顺序

1. **先补可观测性**：`Decision` 加 `matchedRuleId` 与类型化 `Reason`；新增不可变 `DecisionEvent`（可先内存 + 可选落库），解决"为什么"。
2. **再修会话一致性**：抽 `SessionService`，把 Pause flush、Focus 重锚、过期迁移变成命令；移除 UI 直接写 DataStore 的路径。
3. **规则模型拆壳**：新增 `priority`、`source`、`appDefault` 唯一约束；保留旧列做兼容映射；窗口语义改为显式 `Inside/Outside`。
4. **统一动作/条件**：先把 `ActionSpec` 与 `Condition` 落到领域层（内部仍可映射旧枚举），再逐步迁移 UI 与 DAO。
5. **队列与批次**：引入 `batchKey`、`DeliveryReport`，让摘要/逐条、渠道选择、失败补偿成为策略而不是分支。
6. **最后做统计与多设备**：基于 `DecisionEvent` 做聚合；规则/设置加 UUID、版本、软删除后再谈同步。

---

## 附：关键代码入口

- 规则决策：[RuleEngine.kt](file:///workspace/NotiDoze-sn9xwtx6/app/src/main/java/com/notidoze/app/rules/RuleEngine.kt)
- 通知捕获与状态映射：[NotiDozeListener.kt](file:///workspace/NotiDoze-sn9xwtx6/app/src/main/java/com/notidoze/app/listener/NotiDozeListener.kt)
- 叫醒/会话/调度：[ReleaseManager.kt](file:///workspace/NotiDoze-sn9xwtx6/app/src/main/java/com/notidoze/app/release/ReleaseManager.kt)
- 领域实体与状态常量：[Entities.kt](file:///workspace/NotiDoze-sn9xwtx6/app/src/main/java/com/notidoze/app/data/Entities.kt)
- 历史/队列查询：[Daos.kt](file:///workspace/NotiDoze-sn9xwtx6/app/src/main/java/com/notidoze/app/data/Daos.kt)
- 内置规则 seed 与旧配置迁移：[AppContainer.kt](file:///workspace/NotiDoze-sn9xwtx6/app/src/main/java/com/notidoze/app/AppContainer.kt)
