# NotiDoze 全量业务逻辑重构（Phase 0 + P1–P5）· 全量回归报告

- 验证日期：2026-12-14
- 验证对象：`notidoze-architecture-refactor.patch`
- 开发提供值：1,019,891 B，sha256 `ba97f29709ebf33a032ece460f9471019970113deab25721131c036b623c2f6b`
- 实测值：**1,019,891 B，sha256 完全一致**
- 基线：`origin/main` = `4670ea7`；工作区分支 `qa/arch-refactor`（补丁已应用、未提交）
- 原则：不修改产品代码，仅应用补丁、构建、测试、lint 与静态核对

## 1. 结论摘要

**代码层面全量通过：补丁可干净应用，构建成功，58/58 单测全绿，结构分层与本次声明的行为语义全部落地，上一版 18 项功能需求与 10 项 UI 改造无回退。**

唯一红色项仍是历史遗留的 lint `MissingPermission`（3 个），位置随重构从 `ReleaseManager` 迁移到 `AndroidWakeUpPresenter`，**不属于新增架构/UI 错误**，且当前 CI 不跑 lint。

| 维度 | 结果 | 判定 |
|---|---|---|
| 补丁 sha256 / 大小 | 1,019,891 B / `ba97f297…c2f6b` | **已验证** |
| 干净基线 `git apply --check` / 应用 | 无冲突，应用成功 | **已验证** |
| `./gradlew --version` | Gradle 8.11.1，JVM 17.0.21.1，无 Wrapper 报错 | **已验证** |
| `:app:assembleDebug` | 成功，APK **17,177,738 B** | **已验证** |
| `:app:testDebugUnitTest --rerun-tasks` | **58/58 通过**（0 失败 / 0 错误 / 0 跳过） | **已验证** |
| `:app:lintDebug` | **失败**：3 errors / 148 warnings；错误为历史 `MissingPermission` | **已验证** |
| 第 3 条结构核对（12 项） | 12/12 落地 | **编译层面通过** |
| 第 4 条行为不变量（9 项） | 9/9 落地，关键项有单测覆盖 | **编译层面通过** |
| 上一版 18 项功能需求 | 无回退 | 编译层面通过 |
| 上一版 10 项 UI 改造 | 无回退 | 编译层面通过 |
| 中英文案 | **435/435**，键集一致，0 悬空引用 | **已验证** |

## 2. 补丁校验与环境

```text
$ sha256sum notidoze-architecture-refactor.patch
ba97f29709ebf33a032ece460f9471019970113deab25721131c036b623c2f6b
$ stat -c %s notidoze-architecture-refactor.patch
1019891
$ git apply --check <patch>
（无输出，退出码 0）
$ git apply --whitespace=nowarn <patch>
（成功；80 文件，+17275 / -1597）
$ ./gradlew --version
Gradle 8.11.1
Launcher JVM: 17.0.21.1 (Eclipse Adoptium 17.0.21.1+2)
```

- 本沙箱 `/tmp/toolchain` 再次重置，验证前重装 JDK 17.0.21.1、Android SDK Platform 35 / Build-Tools 35.0.0（构建过程中 AGP 自动补装 Build-Tools 34.0.0 供 aapt2 使用）。
- 基线 `4670ea7` 的 Room 版本是 **11**；本补丁一次性提升到 **13**，即 `11→12→13` 两步迁移，覆盖仍停留在 v11 或 v12 的用户。
- 补丁自带 `gradlew`（755）与 `gradle/wrapper/gradle-wrapper.jar`（43,583 B，644），`.gitignore` 增加 `!gradle/wrapper/gradle-wrapper.jar`，交付完整性正确。

## 3. 构建与单测

```text
$ ./gradlew :app:assembleDebug :app:testDebugUnitTest --rerun-tasks --no-daemon
BUILD SUCCESSFUL in 3m 19s
45 actionable tasks: 45 executed
```

APK：`app/build/outputs/apk/debug/app-debug.apk`，**17,177,738 B**（2026-12-14 13:37）。

| 测试类 | 用例 | 失败 | 错误 | 跳过 |
|---|---|---|---|---|
| `BurstWindowTest` | 6 | 0 | 0 | 0 |
| `CsvExporterTest` | 5 | 0 | 0 | 0 |
| `DecisionEngineTest` | 22 | 0 | 0 | 0 |
| `GridTest` | 6 | 0 | 0 | 0 |
| `KeywordMatcherTest` | 10 | 0 | 0 | 0 |
| `SessionStateMachineTest` | 9 | 0 | 0 | 0 |
| **合计** | **58** | **0** | **0** | **0** |

与开发预期 **58** 完全一致。新增 31 条（`DecisionEngineTest` 22、`SessionStateMachineTest` 9）直接覆盖分层决策、时段取反、防轰炸锚点、专注延长重锚、暂停清队列等本次核心语义。

合并清单复核：无 `android.permission.INTERNET`；`QUERY_ALL_PACKAGES` 只出现在注释；`allowBackup="false"`；`<queries>` 仅 MAIN/LAUNCHER。

## 4. lintDebug

```text
Lint found 3 errors, 148 warnings. First failure:
AndroidWakeUpPresenter.kt:102 MissingPermission  nm.notify(n.id.toInt(), builder.build())
AndroidWakeUpPresenter.kt:113 MissingPermission  nm.notify(SUMMARY_NOTIFY_ID, summary.build())
AndroidWakeUpPresenter.kt:134 MissingPermission  nm.notify(SUMMARY_NOTIFY_ID, builder.build())
```

- 3 个 error 是上一版 `ReleaseManager.kt:354/365/388` 同一问题的代码迁移结果：`present()` 整体包在 `try/catch SecurityException` 中，但 lint 不跨函数识别；**不是新增的架构或 UI 错误**。
- 148 个 warning 分类：`UnusedResources` 124、`PluralsCandidate` 18、`InlinedApi` 1（`RulesScreen.kt:771` 的历史项）、`ObsoleteSdkInt` 1、`DataExtractionRules` 1、`BatteryLife` 1，另有 `ComposableNaming` / `MutableCollectionMutableState` 各 1（均为历史 UI 代码）。
- **domain/、application/、platform/ 新增文件没有产生任何 lint 警告**；warning 数量比上一版少 1（442→435 收敛文案的连带结果）。
- 现有 CI 只跑 test + assemble，lint 为红但不阻断流水线。

## 5. 结构核对（第 3 条）

判定口径：**已验证**＝实际执行构建/脚本；**编译层面通过**＝代码与资源核对且编译成功；**需真机**＝系统行为相关。

| # | 要求 | 证据 | 判定 |
|---|---|---|---|
| 1 | domain/application/data/platform/ui 分层存在 | `app/src/main/java/com/notidoze/app/{domain,application,data,platform,ui}` 实体目录；`domain/` 下 decision/model/session，`application/` 下 port | 通过（编译层面） |
| 2 | `RuleEngine` 仅门面 | `rules/RuleEngine.kt:12-19` 全类只有 `decide()` 转发 `DecisionPort`，无判定分支 | 通过 |
| 3 | `DecisionEngine` 纯函数、不依赖 Android 系统服务 | `domain/decision/DecisionEngine.kt:22-109`；`grep '^import android' domain/ application/` 均为空；系统状态改由 `SystemState`/`DecisionInput` 传入 | 通过（编译层面，单测 22 条证明可脱离 Android 运行） |
| 4 | Condition/Action 注册表 | `ConditionRegistry.kt:29-79`（Apps/Categories/Keyword/SystemState/Burst/Window）；`ActionRegistry.kt:32-65`（Pass/Mute/Discard/Nap，支持外部 register） | 通过 |
| 5 | UI 无 `digestDao()` / `ruleDao()` 直连 | `grep digestDao\|ruleDao\|AppDatabase` 在 `ui/ widget/ tile/` 下 0 命中；UI 依赖 `NotificationRepository`/`RuleRepository` | **已验证**（脚本 grep） |
| 6 | 权限快照单一来源 | `application/port/Ports.kt:166-179 PermissionSnapshot`；实现 `platform/AndroidPermissionGateway`；Home/Settings/Diag/Rules 均 `container.permissions.snapshot()`（Home:151、Settings:84、Diag:78、Rules:563/846） | 通过 |
| 7 | `ReleaseManager` 门面 + 队列/发布/闹钟/渠道端口 | `release/ReleaseManager.kt:20-67` 仅转发；实现分别在 `WakeUpCoordinator`（队列/发布）、`SessionCoordinator`（会话）、`AndroidAlarmScheduler`（闹钟）、`NotificationChannels`（渠道）、`AndroidWakeUpPresenter`（送达） | 通过 |
| 8 | `SessionStateMachine` 输出 effects | `domain/session/SessionStateMachine.kt:24-39` 定义 `SessionEffect`（PersistSession/PersistMaster/ReleaseAllQueued/ReanchorQueue/RescheduleAlarm/RefreshDisplay），副作用由 `SessionCoordinator.kt:51-78` 执行 | 通过 |
| 9 | NotificationRecord / QueueItem / DeliveryRecord / ReleaseBatch 分离 | `domain/model/Records.kt:51-137` 四个独立类型，`ReleaseBatch.deliveries` 派生送达记录 | 通过 |
| 10 | Room 13 + Migration(12,13)，无 destructive fallback | `AppDatabase.kt:8-35` version 13、`MIGRATION_11_12`（originSilent）、`MIGRATION_12_13`（matchedRuleId）；`AppContainer.kt:44-50` `addMigrations(11_12, 12_13)`；全仓无 `fallbackToDestructiveMigration` | 通过（迁移执行需真机） |
| 11 | matchedRuleId/reason 落库 | `Entities.kt:65-68`（reason、matchedRuleId，默认 0）；`EntityMappers.kt:31-32,51-52`；`Daos.kt` record/update 分支同步写入 | 通过 |
| 12 | 历史详情可见 | `HistoryScreen.kt:755-765`（原因行 + `detail_matched_rule_fmt`）；`MessagesScreen.kt:329-342` 同样展示 | 通过（展示效果需真机） |

## 6. 行为不变量与本次语义变化（第 4 条）

| 语义 | 证据 | 覆盖 |
|---|---|---|
| NAP/静音/丢弃的自定义时段＝时段内生效；放行＝时段外生效 | `EntityMappers.kt:144-153`：`passAction` 时 `invert = !(WINDOW_INVERSE)`，其余动作相反；`ConditionRegistry.kt:67-71` 按 `invert` 取反 | 单测 `nap rule with custom window applies inside/outside`、`pass rule with custom window applies outside` |
| 暂停即释放队列，且暂停中新通知不入队 | `SessionStateMachine.kt:121-122` 暂停输出 `ReleaseAllQueued`；`SessionCoordinator.kt:63-67` 取出 `pendingIds()` 立即 `releaseNow`；`DecisionEngine.kt:39` 会话暂停直接 PASS（不落 NAPPING） | 单测 `start pause releases queue…`、`active pause passes everything` |
| 专注延长重锚已入队项 | `SessionStateMachine.kt:123-128` 仅当原为 FOCUSING 且新 until 更晚时输出 `ReanchorQueue`；`Daos.kt` `reanchorQueue` 只改 `status=0 AND releaseAt=旧值` | 单测 `extending focus reanchors…`、`extending from idle does not reanchor` |
| 撤回记录在历史「全部」可见 | `Daos.kt` `recentFlow`：`status IN (0,1,2,3)`；`HistoryScreen.kt:473` 有「全部」tab 走 `observeRecent` | 代码核对（展示需真机） |
| 摘要固定 id + `setOnlyAlertOnce` | `AndroidWakeUpPresenter.kt:126-134`：`SUMMARY_NOTIFY_ID`(Int.MAX_VALUE-1) + `setOnlyAlertOnce(true)` + `contentIntent` | 代码核对 |
| 静音动作直接终态 | `HandleIncomingNotification.kt:50-53,88-93`：入库 `status=RELEASED`、`releasedAt=now`，随后 `releaseNow` 走 `notidoze_mute` 渠道；`markReleased` 因 `status=0` 条件不重复写入 | 单测 `mute rule releases immediately on mute action` |
| `wakeOverdue` 单飞 | `WakeUpCoordinator.kt:34-35,55-70` `AtomicBoolean.compareAndSet` + `Mutex`，与 `onTrigger` 共用同一把锁 | 代码核对 |
| `markReleased` 幂等 | `Daos.kt`：`UPDATE … SET status=2 … WHERE id IN (:ids) AND status=0` | 代码核对 |
| 同一通知只叫醒一次 | `due()` 只取 `status=0`；`releaseLocked` 在同一 Mutex 内 `present` 后立即 `markReleased`；并发 `wakeOverdue`/`onTrigger` 串行 | 代码核对（并发需真机/仪器测试） |

## 7. 上一版 18 项功能需求复核（无回退）

| # | 需求 | 复核位置 | 结果 |
|---|---|---|---|
| 1-3 | 无 INTERNET / QUERY_ALL_PACKAGES；allowBackup=false；queries MAIN/LAUNCHER | 合并清单 | 通过 |
| 4 | Room 升级 + Migration、无 destructive fallback | `AppDatabase.kt`（本次 11→13） | 通过 |
| 5 | 叫醒渠道 v2 + 旧渠道删除 | `NotificationChannels.kt:11-17,71-77` | 通过 |
| 6 | originSilent 采集与三路路由 | `NotiDozeListener.kt:95,105-115`；`NotificationSnapshotFactory.kt:32`；`AndroidWakeUpPresenter.kt:68-73` | 通过 |
| 7 | 摘要 contentIntent | `AndroidWakeUpPresenter.kt:112,133` | 通过 |
| 8 | 防轰炸锚点复用 + 2×窗口钳制 | `BurstWindow.kt:14-22`；`ActionRegistry.kt:82-93`；单测 6 条 | 通过 |
| 9 | applySession 暂停即叫醒、首页/磁贴统一 | `ReleaseManager.kt:48-55`；`HomeScreen.kt:184`；`NotiDozeTileService.kt:53-55` | 通过 |
| 10 | 历史 tab/搜索/批量/CSV/隐私 | `HistoryScreen.kt:116-176,226-250,342,377,393-404` | 通过 |
| 11 | Tile API 29 守卫 | `NotiDozeTileService.kt:76` | 通过 |
| 12 | RankingMap importance | `NotiDozeListener.kt:89-91,118-131` | 通过 |
| 13 | 规则缓存失效 | `RoomRuleRepository.kt:27-33,39-62` | 通过 |
| 14 | seed 事务幂等 | `AppContainer.kt:122-196`（`saveAll` 事务 + `builtinSeeded` + 已有规则短路） | 通过 |
| 15 | purge 排除打盹中 | `Daos.kt` `purgeOlderThan … status IN (1,2)` | 通过 |
| 16 | 重连退避 | `NotiDozeListener.kt:54-67`（1/2/4/8/16 s，上限 5 次） | 通过 |
| 17 | 启动 onTrigger | MainActivity:42、Listener:50、闹钟/开机 ReleaseManager:81/102、Widget:28、Tile:35 | 通过 |
| 18 | 静音状态语义 | 同第 6 节「静音动作直接终态」 | 通过 |

## 8. 上一版 10 项 UI 改造复核（无回退）

| # | 项 | 证据 | 结果 |
|---|---|---|---|
| 1 | 首页顺序、默认收起、必需/可选、N/5 | `HomeScreen.kt:409`（权限清单）→`420`（模式卡）→`453-513`（打盹中）→消息→规则→`995`（高级）；`permsExpanded` `rememberSaveable` 默认 false；`doneCount` 保留 | 通过 |
| 2 | 暂停确认、Snackbar、总闸自动开启、去重 | `HomeScreen.kt:180-200,222-243`；`undo` 回调结束暂停 | 通过 |
| 3 | 清空 error + 二次确认、撤销原 releaseAt、MoreVert、TalkBack | `HomeScreen.kt:203-215`（撤销按 `it.releaseAt` 回队 + reschedule）、`470-512`（MoreVert 菜单）、`1096`（customActions） | 通过 |
| 4 | 历史无 Checkbox / 长按多选 / BottomAppBar / 假 MoreVert 已删 / 行点击详情 / 切 tab 清选择 | `HistoryScreen.kt:0` 处无 `MoreVert`；`627` `combinedClickable`；`369` BottomAppBar；`481-483` 切 tab `exitSelection()` | 通过 |
| 5 | stickyHeader 分组、今天 HH:mm、搜索清除、两类空态、导出条数 | `HistoryScreen.kt:172,520-521,662-663,444-453,492-513,233` | 通过 |
| 6 | 规则动作纵向 Radio、类型多选 Chip、日历权限阻断、防轰炸两行、padding、空条件确认 | `RulesScreen.kt:710-717,741-968,564,807,988-989,547,995-997` | 通过 |
| 7 | 序号徽标、MoreVert 排序、长按、顺序提示、重排动画、TalkBack、Switch≥48dp | `RulesScreen.kt:320,329,379-392,218,401-402` | 通过 |
| 8 | 设置权限分级、日历说明、电池入口统一、诊断显式行 | `SettingsScreen.kt:116-155,148,281-287`；Home:384 同一 `vendorBatteryIntent` | 通过 |
| 9 | 小部件模式行 / 0 条隐藏 / 根可点 / 深浅色 / 磁贴 label | `WidgetUpdater.kt:65-109`；`values-night/colors.xml`、`widget_button_bg*.xml` 齐全；`NotiDozeTileService.kt:71-84` | 通过 |
| 10 | 诊断 reasonLabel / 复制 / 自检 / DiagRow / 48dp / 12-24h / dot | `Common.kt:90-112`（22 个原因码全覆盖）、`DiagScreen.kt:140,203,242,282` | 通过 |

## 9. 中英文案

- 中文 435 / 英文 435 个 `<string>`，`comm -3` 无差异，**键集完全一致**。
- Kotlin `R.string.*` 310 个 + XML `@string/*` 引用，**全部能在中文资源中找到，无悬空引用**。
- 本补丁相对基线：新增 66 键，移除 74 个未落地的 AI/导航旧文案（`ai_*`、`nav_analytics`、`tab_analytics` 等），净 442→435。移除项在源码中无引用，属清理，不构成回退。
- 新增键中 3 个暂未被引用：`diag_copy_failed`、`perm_autostart`、`perm_vendor_unknown`（上一版已存在的未使用文案，非本次新增）。

## 10. 失败项、风险与真机重点

### 失败项

| ID | 项 | 说明 |
|---|---|---|
| F1 | `:app:lintDebug` | 3 个 `MissingPermission` error，位于 `AndroidWakeUpPresenter.kt:102/113/134`。与上一版 `ReleaseManager.kt:354/365/388` 是同一历史问题随文件拆分迁移，**不是本次新增的架构/UI 错误**；CI 不跑 lint，不阻断流水线。 |

除 F1 外，本次重构未发现功能/结构层面的失败项。

### 风险 / 观察

| ID | 级别 | 描述 | 位置 |
|---|---|---|---|
| R1 | 中 | 无 Compose UI/仪器测试，所有交互、视觉与系统回调只能静态核对 | 全局 |
| R2 | 中 | `application/` 仍直接依赖 `data.SettingsRepository` 具体类（通知/规则/日历/闹钟已端口化，设置未端口化），分层方向未 100% 收敛 | `WakeUpCoordinator`、`SessionCoordinator`、`HandleIncomingNotification` |
| R3 | 中 | `11→12→13` 迁移只有编译期保证，无 Room 迁移测试；从 v11 之前旧库直接升级仍会崩（历史遗留） | `AppDatabase.kt` |
| R4 | 低 | 补丁把两份历史 `notidoze-first-iteration.patch`、`notidoze-ui-iteration.patch`（共 509,533 B）带进仓库根目录，提交前应删除，避免污染仓库 | 仓库根 |
| R5 | 低 | 3 个未引用新增文案；`UnusedResources` 124 条历史遗留 | `values/strings.xml` |
| R6 | 低 | 历史详情显示「命中规则 #<DB id>」而非规则列表序号，用户按“第 N 条规则”对不上 | `HistoryScreen.kt:764` |
| R7 | 低 | 逐条模式的分组摘要用固定 id 但未 `setOnlyAlertOnce`，多批叫醒时摘要可能重复提醒（与重构前一致） | `AndroidWakeUpPresenter.kt:104-113` |
| R8 | 低 | 规则若只设「全天」而无其他条件，会匹配全部通知；依赖保存前「空条件确认」兜底 | `DecisionEngine.kt`、`RulesScreen.kt:995` |
| R9 | 低 | lint 错误位置随文件拆分迁移，后续修 `@SuppressLint`/权限检查时需同步更新基线 | `AndroidWakeUpPresenter.kt` |

### 仍需真机验证（重点）

1. **权限绑定**：通知使用权授予/撤销、监听断开后 1/2/4/8/16 s 重连；关闭通知权限时不循环触发。
2. **精确闹钟降级**：Android 12+ `canScheduleExactAlarms()` 为 false 时走 `setAndAllowWhileIdle`，验证到点偏差与自检闹钟。
3. **OEM 限制**：小米/华为/OPPO 等自启动、后台限制、电池白名单跳转（首页与设置同一入口）。
4. **数据库升级**：安装 v11（3.4.3）→ 覆盖本版，验证 11→12→13 连续迁移、历史/规则保留、`originSilent`/`matchedRuleId` 默认 0；再从 v12 升级一次。
5. **小部件/磁贴**：冷启动 `onUpdate`/`onStartListening` 触发 `onTrigger`；0 条隐藏按钮；深色/浅色；API 26–28 无 subtitle、API 29+ 副标题。
6. **TalkBack**：规则行「第 N 条规则 · 条件 · 动作」播报、诊断行 stateDescription、首页打盹行「叫醒/丢弃」自定义动作。
7. **会话语义**：暂停立即叫醒全部队列、暂停中新通知直接放行不入队、总闸自动开启提示、专注延长后已入队项重锚到新截止时间、会话到期归一化。
8. **叫醒与静音**：静音动作直接终态并走 `notidoze_mute`；`originSilent` 无声还原；摘要固定 id 只响一次。
9. **历史**：撤回记录在「全部」可见、4 个 tab、搜索、批量叫醒/删除、CSV Excel 中文与转义、隐私弹窗。
10. **防轰炸**：连发阈值、锚点复用、2×窗口钳制、DB `burst=1`。
11. **恢复链路**：重启、覆盖安装、改时间/时区；强杀后从桌面/小部件/磁贴冷启动补偿。

## 11. 清理

验证结束已删除共享盘上的本轮补丁（删除前复核 sha256 与大小一致），目录仅保留非本轮对象：

```text
删除前：ba97f29709ebf33a032ece460f9471019970113deab25721131c036b623c2f6b  1019891 bytes
删除后：notidoze-architecture-refactor.patch 已不存在
```

同目录的 `notidoze-first-iteration.patch` 不属于本轮验证对象，未删除。

---

**证据索引**

- 单测结果：`app/build/test-results/testDebugUnitTest/TEST-*.xml`（6 个类，58 条）
- APK：`app/build/outputs/apk/debug/app-debug.apk`（17,177,738 B）
- lint 报告：`app/build/reports/lint-results-debug.txt`
- 合并清单：`app/build/intermediates/merged_manifest/debug/processDebugMainManifest/AndroidManifest.xml`
- 历史报告：`QA-第一版迭代回归验证.md`、`QA-第一版迭代复验报告.md`、`QA-UI迭代专项回归报告.md`
