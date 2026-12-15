# NotiDoze 规则收敛 — 全功能回归验证报告

- 验证日期：2026-12-15
- 基线：`origin/main` `4670ea7e4f93a0345101c1a8e9d9cba2b114f734`（分支 `qa/rules-convergence`，干净工作区 apply）
- 被测 patch：`notidoze-rules-convergence.patch`
- 校验：sha256 `2f4f042b32dd8923827da29bc989d51a9eccc75b0dc70f898c878f1f1a188427` **与开发给定一致**；大小 **611,337 B**（与声明一致）；`git apply --check` 通过 → apply 成功，**85 文件，8667 insertions / 1909 deletions**
- 工具链：**JDK 17.0.21.1**（按要求对齐 README/CI，dev 的 JDK 21 不影响：`sourceCompatibility/targetCompatibility = 17`、`jvmTarget = 17`）+ Gradle Wrapper 8.11.1 + SDK 35 / Build-Tools 35.0.0；`./gradlew --version` 正常（Launcher JVM 17.0.21.1）
- README 第 11 行为「JDK 17」，`.github/workflows` 使用 `actions/setup-java` `java-version: "17"`，与本轮 JDK 17 验证一致

## 一、构建 / 单测 / Lint

| 项目 | 命令 | 结果 |
|---|---|---|
| 编译 | `./gradlew :app:assembleDebug :app:testDebugUnitTest --rerun-tasks` | **BUILD SUCCESSFUL**（4m34s，47 tasks，0 Kotlin 告警） |
| 单测 | 同上（全量重跑） | **77 / 77 通过，0 失败 0 错误 0 跳过**（与预期 77 一致） |
| APK | `app/build/outputs/apk/debug/app-debug.apk` | 17,237,198 B（≈17.24 MB） |
| Lint | `./gradlew :app:lintDebug` | FAILED（因 error 中断）：**3 errors / 144 warnings**；3 个 error 全部是**历史项** `MissingPermission`，位于未改动的 `release/AndroidWakeUpPresenter.kt:102/115/136`；**本轮无新增 error**，UI/规则相关仅历史 `InlinedApi`（RulesScreen:1120 CATEGORY_NAVIGATION）等告警 |

用例分布：BuiltinRulesTest 9 + BurstWindowTest 6 + CsvExporterTest 5 + DecisionEngineTest 27 + GridTest 6 + KeywordMatcherTest 10 + MigrationTest 3 + RuleDaoTest 2 + SessionStateMachineTest 9 = **77**。

## 二、A. 规则收敛专项（逐条）

| # | 要求 | 结论 | 证据 |
|---|---|---|---|
| A1 | Room v14 + `MIGRATION_13_14`；11/12/13→14 保留历史与规则；无 destructive fallback | **通过** | [AppDatabase.kt](file:///workspace/NotiDoze-52t9nd47/app/src/main/java/com/notidoze/app/data/AppDatabase.kt#L8-L49)：`version = 14`，`MIGRATION_13_14` 增加 `source/seedKey/seedVersion`（默认 0/NULL/NULL）；[AppContainer.kt](file:///workspace/NotiDoze-52t9nd47/app/src/main/java/com/notidoze/app/AppContainer.kt#L39-L50) 注册三段迁移且**无** `fallbackToDestructiveMigration`；[MigrationTest.kt](file:///workspace/NotiDoze-52t9nd47/app/src/test/java/com/notidoze/app/MigrationTest.kt#L42-L112) 覆盖 11→14（保留 key/title/text/reason/status + 新列默认值）、12→14（originSilent/releaseAt 原样）、13→14（老规则 source=0、seed 列为 NULL、packages/action 保留），3 例全绿 |
| A2 | 新装 seed 3 条（勿扰联动启用 / 打盹时段停用并显示设置时段 / 防轰炸启用）；不生成空条件「排除应用」；旧 bypassPackages 非空才按包生成 | **通过** | [BuiltinRules.kt](file:///workspace/NotiDoze-52t9nd47/app/src/main/java/com/notidoze/app/rules/BuiltinRules.kt#L68-L146)：DND `enabled=true`+PASS；SCHEDULE `enabled=false`+PASS+窗口取 `settings.scheduleStartMin/EndMin`（CUSTOM/INVERSE 随 `scheduleInverse`）；BURST `enabled=true`+NAP+窗口/阈值取设置；`legacyBypassPackages()` 过滤空串后逐个生成 `bypass:<pkg>`，空包列表不生成任何行；规则行对 schedule 显示「设置时段」（[RulesScreen.kt](file:///workspace/NotiDoze-52t9nd47/app/src/main/java/com/notidoze/app/ui/RulesScreen.kt#L530-L534)）；[BuiltinRulesTest.kt](file:///workspace/NotiDoze-52t9nd47/app/src/test/java/com/notidoze/app/BuiltinRulesTest.kt#L33-L73) 断言 3 条与「空→0 条、非空→2 条」 |
| A3 | `builtin_seed_version` 0/1/2 语义；不再「已有任意规则就跳过」；seed 幂等无重复；模板不入库不参与求值 | **通过** | [SettingsRepository.kt](file:///workspace/NotiDoze-52t9nd47/app/src/main/java/com/notidoze/app/data/SettingsRepository.kt#L58-L62)、[L90-L91](file:///workspace/NotiDoze-52t9nd47/app/src/main/java/com/notidoze/app/data/SettingsRepository.kt#L90-L91)：新键 `builtin_seed_version`，旧布尔 `builtin_seeded_v1` 仅用作「老用户→1」映射；[AppContainer.kt](file:///workspace/NotiDoze-52t9nd47/app/src/main/java/com/notidoze/app/AppContainer.kt#L131-L158)：`2→直接返回`、`1→指纹整理`、`else→seed`，以 `mergeSeeds` 按 `seedKey` 去重（不再看「是否已有规则」）；[BuiltinRules.kt](file:///workspace/NotiDoze-52t9nd47/app/src/main/java/com/notidoze/app/rules/BuiltinRules.kt#L86-L89)；模板仅在编辑器候选中出现（[RulesScreen.kt](file:///workspace/NotiDoze-52t9nd47/app/src/main/java/com/notidoze/app/ui/RulesScreen.kt#L1008-L1041)），不写库；`mergeSeeds` 幂等由 BuiltinRulesTest 断言 |
| A4 | 老用户指纹整理：未改的 dnd/schedule/burst/bypass 标内置；4 条被移除且未启用的旧内置移出并提示；改过/启用过的保留为「我的」；无用户规则被删 | **通过** | [BuiltinRules.kt](file:///workspace/NotiDoze-52t9nd47/app/src/main/java/com/notidoze/app/rules/BuiltinRules.kt#L156-L217)：只处理 `!appDefault && source=USER && seedVersion=null` 的行；指纹忽略 id/createdAt/enabled（旧内置即使被关掉也能认出）；RINGER/SCREEN/HIGH_PRIORITY/CALENDAR 未启用→`deleteIds`，启用→保留为「我的」；DND/SCHEDULE/BURST/BYPASS→标 `source=BUILTIN, seedVersion=1`；提示经 [AppContainer](file:///workspace/NotiDoze-52t9nd47/app/src/main/java/com/notidoze/app/AppContainer.kt#L117-L122) → [HomeScreen](file:///workspace/NotiDoze-52t9nd47/app/src/main/java/com/notidoze/app/ui/HomeScreen.kt#L137-L148) Snackbar `builtin_migration_notice_fmt`；BuiltinRulesTest 断言「标记 3 / 移出 4 / 改过保留 / 启用保留」 |
| A5 | 规则页：单列表 1..N、内置/我的徽标、条件摘要、动作点、已停用标签、三态筛选、启用 X/共 Y；内置不可删、可启停/编辑/恢复默认；自定义可排序/删除；应用默认小节；兜底 footer；首页改摘要入口 | **通过** | [RulesScreen.kt](file:///workspace/NotiDoze-52t9nd47/app/src/main/java/com/notidoze/app/ui/RulesScreen.kt)：`RulesEntry` 摘要卡（L121-163，`rules_entry_summary_fmt`）；规则页头部 `rules_summary_fmt`「启用 X / 共 Y · 从上到下匹配」+ 三态 `ChoiceChip`（L306-321）；列表按 `RuleListState.filter` 保留真实下标编号 1..N（[RuleListState.kt](file:///workspace/NotiDoze-52t9nd47/app/src/main/java/com/notidoze/app/rules/RuleListState.kt#L9-L24)）；`SourceBadge` 内置/我的（L674-692）、`DisabledTag`（L694-706）、状态点+动作（L595-607）、条件摘要（L608-617）、元数据 12sp（L618-627）；内置 ⋮ 仅「恢复默认」（L638-643），自定义才有置顶/上移/下移/删除（L644-661）；编辑面板删除按钮对内置隐藏（L1358）；`onRestore` 以 `defaultDraft` 保留 id/createdAt 复原（L367-378）；`AppDefaultsSection`（L424-483）；兜底 footer 可点改间隔（L388-415）；首页 `RulesEntry(onOpen=...)`（[HomeScreen.kt](file:///workspace/NotiDoze-52t9nd47/app/src/main/java/com/notidoze/app/ui/HomeScreen.kt#L568)） |
| A6 | 引擎：source 不参与排序、应用默认后置、兜底末位、首条命中不变；内置 reason 映射 DND_LINK/SCHEDULE/BURST/BYPASS；详情「内置：xxx / 我的：第 N 条」 | **通过** | [Daos.kt](file:///workspace/NotiDoze-52t9nd47/app/src/main/java/com/notidoze/app/data/Daos.kt#L164-L185)：`all()/allFlow()` 仅按 `createdAt, id`，SQL 不含 source；[RoomRuleRepository.decisionRules](file:///workspace/NotiDoze-52t9nd47/app/src/main/java/com/notidoze/app/data/RoomRuleRepository.kt#L27-L34) = `all() + appDefaults()`（应用默认整体后置）；[DecisionEngine.kt](file:///workspace/NotiDoze-52t9nd47/app/src/main/java/com/notidoze/app/domain/decision/DecisionEngine.kt#L61-L94)：先非默认规则 `firstOrNull`、再默认规则、最后 L3 网格兜底；命中后按 [Rule.builtinReason()](file:///workspace/NotiDoze-52t9nd47/app/src/main/java/com/notidoze/app/domain/model/Rule.kt#L78-L88) 归一 reason；详情渲染 [Common.kt](file:///workspace/NotiDoze-52t9nd47/app/src/main/java/com/notidoze/app/ui/Common.kt#L154-L195) + [HistoryScreen.kt](file:///workspace/NotiDoze-52t9nd47/app/src/main/java/com/notidoze/app/ui/HistoryScreen.kt#L762-L777)（内置显示「内置：勿扰联动」，用户显示「我的：第 N 条」）；DecisionEngineTest 的 4 个 builtin 用例 + 1 个「用户同条件仍用动作 reason」用例全绿 |

## 三、B. 全功能回归矩阵

> 「已验证」= 本轮实跑通过；「静态核对」= 代码路径逐行确认（本轮未改动的文件与上一轮已验收版本逐字节一致）；「需真机」= 依赖系统/厂商行为。

| 功能域 | 代码路径 | 测试覆盖 | 结论 |
|---|---|---|---|
| 通知监听 / 入库 / 撤回 | `listener/NotiDozeListener.kt`（onNotificationPosted/Removed、cancelAndVerify、markWithdrawn），文件本轮未改 | 无单测 | 静态核对通过；需真机 |
| L0–L3 决策 | `domain/decision/DecisionEngine.kt`（本轮仅加内置 reason 归一） | DecisionEngineTest 27 例（总闸/暂停/自身/常驻/免拦截分类/专注优先/首条命中/静音/清除/应用默认/停用跳过/关键词/时段内外/防轰炸锚点与阈值/系统条件/日历/4 类内置 reason/用户同条件/网格兜底） | 已验证 |
| 四种动作（打盹/放行/静音/清除） | `ActionRegistry` + engine（未改） | DecisionEngineTest 相关 5 例 | 已验证 |
| 应用默认行为 | engine 后置过滤；`appDefaultFor/deleteAppDefault`；消息页创建入口（MessagesScreen 未改逻辑）；规则页只读小节 | DecisionEngineTest `app default rule applies only after user rules`；RuleDaoTest 2 例（不进列表 / 默认小节可见 / byId） | 已验证（DAO+引擎）/ 静态核对（UI） |
| 防轰炸锚点 | `domain/decision/BurstWindow.kt`（未改）+ builtin burst 规则 | BurstWindowTest 6 例 + DecisionEngineTest 3 例（锚点复用/阈值以下回落） | 已验证 |
| 时段语义 | `EntityMappers.buildConditions`（未改）+ ConditionRegistry.Window | DecisionEngineTest 3 例（NAP 时段内/外、PASS 时段外） | 已验证 |
| 专注 / 暂停会话 | `SessionStateMachine`（未改）、ReleaseManager 队列语义（未改） | SessionStateMachineTest 9 例 + engine focus/pause 3 例 | 已验证（纯逻辑）/ 需真机（闹钟释放） |
| 叫醒逐条 / 摘要 | `release/AndroidWakeUpPresenter.kt`（未改）：两种模式均 `setOnlyAlertOnce(true)`（L112/L134），摘要固定 id | 无单测 | 静态核对通过；需真机 |
| 替身通知 / 渠道 | `PlaceholderNotifier`、`NotificationChannels`（未改） | 无单测 | 静态核对；需真机 |
| 闹钟重排与系统事件 | `AndroidAlarmScheduler`、`ReleaseManager`、Manifest 4 个 receiver（未改） | 无单测 | 静态核对；需真机（精确闹钟降级、开机/时区/时间跳变） |
| 历史筛选/搜索/批量/CSV | `HistoryScreen`（本轮仅改命中规则详情一行）、`CsvExporter`（未改） | CsvExporterTest 5 例 | 已验证（CSV）/ 静态核对（筛选搜索批量）；需真机 UI |
| 权限与诊断 | `AndroidPermissionGateway`、`DiagScreen`（未改）；本轮 `Design.kt` 为 `SettingRow` **恢复了 `stateDescription`（必需/可选 · 已开启/未开启）** | 无单测 | 静态核对；需真机 |
| 小部件 / 磁贴 | `widget/NotiDozeWidgetProvider`、`tile/NotiDozeTileService`（未改） | 无单测 | 静态核对；需真机 |
| 深浅色 / 文案 | `notidozeTheme`（未改）；字符串 458/458 键集一致 | 键集脚本校验 | 已验证（键集）/ 需真机（视觉） |

## 四、C. 卫生与回退

- **patch 卫生**：85 个 `diff --git` 全部为源码/资源/构建脚本；`*.patch` 0、`.attachments` 0、`build/`、`.gradle/`、`*.apk`、`.kotlin` 均为 0。
- **规模**：85 文件 / 8667 insertions / 1909 deletions，与「新增 3 个类 + 3 个测试 + 实体/端口/UI 改造」量级吻合。
- **文案**：`values/strings.xml` 与 `values-en/strings.xml` 均 **458** 键，差集为空、无重复；`R.string.*` / `@string/*` 共 340 个引用，**悬空 0**；本轮新增 26 键全部有引用，删除 7 个旧键（含 `rules_subtitle_fmt`、`rule_order_hint`、`detail_matched_rule_fmt` 等）无残留引用。Lint 的 `UnusedResources` 均为历史键（`rules_hint`、`section_builtin_rules`、`builtin_*_summary_fmt` 等），非本轮新增。
- **上一版无回退**：与上一轮已验收提交 `cf4400c` 全仓逐文件比对，仅 20 个源码 + 2 个 strings + 3 个测试文件不同，其余 70+ 文件（domain 其它文件、application 用例、platform、release、listener、widget、tile、application/port 之外、manifest、gradle、CI、README）逐字节一致。
- **上一版 18 项功能 / 10 项 UI 抽查**：首页两处 `EmptyState`（HomeScreen:539/901）、`SwitchCard` 的 `weight(1f)+end padding`（Common:64-65）、`SettingRow` leading 状态图标与「可选」、`ChoiceChip` 选中 `primaryContainer`、Ui token、诊断/版本 footer 合并均保留；唯一设计性变化是「全局兜底」由**规则卡内 footer** 改为**规则页底部可点击行**（本轮 A5 明确要求，属预期变更，非遗漏）。

## 五、失败项

| 级别 | 问题 | 复现 / 位置 | 期望 vs 实际 |
|---|---|---|---|
| P2 | **规则页系统返回键失效**：`RulesView` 未注册 `BackHandler`，`MainScreen` 仅用状态切换整页（[MainScreen.kt](file:///workspace/NotiDoze-52t9nd47/app/src/main/java/com/notidoze/app/ui/MainScreen.kt#L37-L49)），规则页内按系统返回/手势返回会直接退出应用（HistoryView、AppMessagesView 均有 `BackHandler`，见 HistoryScreen:144 / MessagesScreen:209） | 首页 → 规则卡进入规则页 → 按系统返回 | 期望返回首页；实际退出 MainActivity |

除上述交互缺陷外，A 专项 6 项、B 全功能矩阵、文案键集、迁移、seed、引擎、UI 规格**全部无失败项**。

## 六、风险与观察项（不阻塞）

1. **指纹整理可能误标用户自建规则**（A4 设计取舍）：用户手工建的「PASS + 自定义时段」会被识别为内置 `schedule`，「单应用 PASS 无时段」会被识别为内置 `bypass`。若同一老用户既有旧内置又有同形自建规则，会得到两条同 `seedKey` 的内置行（同标题），且「恢复默认」会把自建那条也重置。建议后续在指纹中附加「createdAt 早于首帧 seed 时间」或「seedVersion 来源」加以区分。
2. **老用户的启用状态被保留**：旧版 seed 的勿扰联动默认 `enabled=false`，整理后仍是「内置·已停用」；只有新装用户才得到「内置·已启用」。与 A2/A4 语义一致，但升级用户与新装用户体验不同，需在发布说明中提示。
3. **旧布尔 `builtin_seeded_v1` 只做「老用户识别」**：若某设备的 DataStore 曾丢失该键（清数据但保留数据库等极端场景），会被当作 v0 新装再 seed 3 条，出现「旧的内置（我的）+ 新的内置」重复。概率极低，建议后续用「rules 表是否存在任意规则」做二次兜底。
4. **历史遗留未使用文案/代码**：`rules_hint`、`section_builtin_rules`、`builtin_schedule_summary_fmt`、`builtin_burst_summary_fmt` 等仍无引用（lint 已列）；`BuiltinRules.TEMPLATE_BYPASS_APPS` 常量未被使用；`SettingsRepository.setScheduleEnabled/setScheduleWindow` 及 `dndLinked/ringerLinked/screenLinked/calendarLinked/highPriorityBypass/scheduleEnabled` 等已标 `@Deprecated` 且无读取方。均无运行影响。
5. **Lint 未纳入 CI**：3 个 `MissingPermission` 为历史项（未改动文件），CI 只跑单测与 assemble，故不会阻断；建议后续单独修复（`AndroidWakeUpPresenter` 发送前已做 `areNotificationsEnabled` 与 `SecurityException` 兜底，属误报性质）。
6. **`openRules` 未使用 `rememberSaveable`**：规则页在屏幕旋转/进程重建后回到首页（与既有 `openAll` 行为一致），如需保留需统一改造。
7. **模板与「恢复默认」口径**：模板只预填编辑器、不写 `seedKey`，因此模板生成的规则是「我的」；内置编辑后仍保留 `seedKey`，改动作后 reason 仍按 seedKey 归一（例如把内置勿扰改成静音后 history 仍显示 `dnd_link`），若产品希望按动作显示可再评估。

## 七、需真机 / 截图验证清单

1. **升级路径**：安装旧版（3.4.3，Room 11）→ 覆盖安装本版 → 首次启动应看到「已整理 N 条旧内置规则」Snackbar、4 条旧联动消失、勿扰/时段/防轰炸/排除应用带「内置」徽标；历史消息（含 reason、originSilent、命中规则）完整。
2. **12→13→14 与 13→14 真实升级**（非 Robolectric）：确认无 `IllegalStateException: Migration didn't properly handle`。
3. **新装 seed**：清数据后首次启动规则页应为 3 条（勿扰启用、打盹时段停用且显示 09:00–18:00、防轰炸启用）+ 兜底 footer；旧版设置过「排除应用」的设备应额外生成对应内置。
4. **规则页交互**：筛选三态与 1..N 编号、内置 ⋮ 只有「恢复默认」、自定义可排序/删除、删除后编号与动画、编辑内置后「恢复默认」回到出厂值、系统返回键（预期：返回首页；当前会退出，见失败项）。
5. **应用默认行为**：消息页给某应用设默认打盹/放行 → 规则页「应用默认行为」小节出现该行，且用户规则优先；删除默认后回落兜底。
6. **内置命中详情**：制造勿扰/时段/防轰炸/排除应用命中 → 历史与首页详情分别显示「内置：勿扰联动 / 打盹时段 / 防轰炸 / 排除应用「xxx」」，用户规则显示「我的：第 N 条」。
7. **核心链路**：通知监听授权、精确闹钟降级、电池白名单、开机/时区变化重排、叫醒逐条与摘要（重复叫醒不二次响铃）、替身通知计数、历史筛选/搜索/批量/CSV、小部件与磁贴、深浅色与 200% 字号、TalkBack（规则行读屏含来源与序号）。
8. **JDK/构建一致性**：CI（JDK 17 + `NOTIDOZE_ALIYUN_MIRROR=false`）实跑一次，确认非镜像环境可构建（本轮本地走阿里云镜像）。

## 八、清理确认

- 共享盘 patch `/trae/shared/.../notidoze-iter1/notidoze-rules-convergence.patch` 已删除（删除前复核 sha256 + 大小），删除后 `ls` 确认目录仅剩 `notidoze-architecture-refactor.patch`、`notidoze-first-iteration.patch`。
- 工作区保留 `qa/rules-convergence` 分支（基于 `4670ea7` + 已应用 patch），非 detached HEAD；**未修改任何产品代码**，仅新增本报告。
