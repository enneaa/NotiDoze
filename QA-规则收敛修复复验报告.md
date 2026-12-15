# QA · 规则收敛修复复验报告

- 复验对象：`notidoze-rules-convergence.patch`，645,755 B，sha256 `3298d0afe67ad85d8ad87595a235eca4c7d73d33f1e5620640db41f380bcdc12`（校验一致）
- 基线：`origin/main` = `4670ea7`；工作分支 `qa/rules-fix`（基于 4670ea7，patch 已 apply，未提交；未改动任何产品代码）
- 环境：JDK 17.0.21.1（Temurin）、Gradle Wrapper 8.11.1、AGP 8.7.3、SDK 35 / Build-Tools 35.0.0
- 命令：`./gradlew :app:assembleDebug :app:testDebugUnitTest --rerun-tasks --console=plain`

## 一、构建与单测：通过

| 项目 | 结果 |
| --- | --- |
| `git apply --check` → `apply` | 干净套用，85 个文件（含新增 `gradlew`/`gradle/wrapper`、README、CI、架构方案文档） |
| `assembleDebug` | BUILD SUCCESSFUL，APK 17,183,634 B |
| `testDebugUnitTest --rerun-tasks` | **80 / 80 通过，0 失败 / 0 错误 / 0 跳过**（预期 80，一致） |

用例分布：BuiltinRules 12（较上轮 +3）、DecisionEngine 27、KeywordMatcher 10、SessionStateMachine 9、BurstWindow 6、Grid 6、CsvExporter 5、Migration 3、RuleDao 2。

## 二、四项修复逐条核对：全部通过

### 1. 规则页系统返回 / 手势返回首页 ✅

- [RulesScreen.kt](file:///workspace/NotiDoze-52t9nd47/app/src/main/java/com/notidoze/app/ui/RulesScreen.kt#L192) 在 `RulesView` 内注册 `BackHandler { onBack() }`，与历史页、消息页写法一致。
- 返回目标在 [MainScreen.kt](file:///workspace/NotiDoze-52t9nd47/app/src/main/java/com/notidoze/app/ui/MainScreen.kt#L47) 接好：`RulesView(onBack = { openRules = false })`。
- 上轮唯一失败项已修复。

### 2. `effectiveSeedVersion` 三态 ✅

- [BuiltinRules.kt](file:///workspace/NotiDoze-52t9nd47/app/src/main/java/com/notidoze/app/rules/BuiltinRules.kt#L79-L81)：`stored == 0 && hasRules → LEGACY(1)`，否则原样返回。
- [AppContainer.kt](file:///workspace/NotiDoze-52t9nd47/app/src/main/java/com/notidoze/app/AppContainer.kt#L136-L160) 按生效版本分派：
  - 版本 2 → 直接返回，不再 seed；
  - 版本 1 / 版本 0 且已有规则 → 只跑 `planLegacyReconcile`（指纹整理），**绝不进入 seed 分支**，随后落到版本 2；
  - 版本 0 且空库 → `newInstallSeeds` + `mergeSeeds`，写入 3 条内置后落到版本 2。
- 幂等：`mergeSeeds` 按 `seedKey` 去重，标记丢失也不会重复写 3 条。
- 单测覆盖：`lost datastore flag with existing rules is treated as legacy`、`merge seeds is idempotent by seed key`。

### 3. 旧版内置指纹：字段 + 时间簇 + 互证 ✅

- 字段指纹 [legacyBuiltinKey](file:///workspace/NotiDoze-52t9nd47/app/src/main/java/com/notidoze/app/rules/BuiltinRules.kt#L270-L305)：忽略 enabled，关键字/分类非空即判为用户规则，多应用放行判为用户规则。
- 时间簇 [seedClusterBase](file:///workspace/NotiDoze-52t9nd47/app/src/main/java/com/notidoze/app/rules/BuiltinRules.kt#L215-L249)：从固定槽位反推 seed 基准，**至少 2 条互相印证**才成立（`bestScore >= 2`）；不足则整批保留 USER。
- [inSeedCluster](file:///workspace/NotiDoze-52t9nd47/app/src/main/java/com/notidoze/app/rules/BuiltinRules.kt#L253-L268)：勿扰/铃声/屏幕/高优先级/日历走 `head+1..5`（±5s），时段 `base+3,000,000`、防轰炸 `base+3,000,001`，bypass 接受 `head+6..` 连续槽位（含 1,000 个槽位余量）。
- [planLegacyReconcile](file:///workspace/NotiDoze-52t9nd47/app/src/main/java/com/notidoze/app/rules/BuiltinRules.kt#L175-L212)：字段 + 时间簇双命中才标内置；4 条已删除内置「未启用→移出列表、启用过→保留为我的」；无用户规则被删。
- 单测覆盖 5 条：`same shaped rule outside the seed time cluster stays user`、`single matching row without corroborating cluster stays user`、`modified legacy builtin stays a user rule`、`unmodified legacy builtins are marked and disabled deleted ones are removed`、`enabled removed builtin is kept instead of deleted`。

### 4. 文案与废弃 setter / key 清理 ✅

- 中英各 **343 键**，键集完全一致，无重复；`%n$` 占位符逐键比对 0 处不一致；`R.string.*` / `@string/*` 引用 **0 个悬空键**。
- 5 个废弃 setter 已删且 0 引用：`setHighPriorityBypass`、`setDndLinked`、`setRingerLinked`、`setScreenLinked`、`setCalendarLinked`；对应 5 个 DataStore key（`high_priority_bypass`、`dnd_linked`、`ringer_linked`、`screen_linked`、`calendar_linked`）同步删除，代码与资源中无残留引用。
- 历史数据兼容：旧布尔 `builtin_seeded_v1` 保留为 `BUILTIN_SEEDED_LEGACY`，仅用于把老用户识别为版本 1，路径正确。

## 三、无回退抽查：通过

| 项 | 结论 | 依据 |
| --- | --- | --- |
| 规则页单列表 1..N + 筛选后序号稳定 | 通过（代码核对） | `position = index + 1`，`index` 取自全量列表 |
| 内置 / 我的 徽标 | 通过 | `SourceBadge(builtin)`，读屏也带来源 |
| 全部 / 已启用 / 已停用 筛选 + 已停用标签 | 通过 | ChoiceChip 三态；`rule_disabled_tag` |
| 应用默认行为小节 | 通过 | `AppDefaultsSection` 空态/列表两态 |
| 兜底 footer（可跳改间隔） | 通过 | `fallback_footer_fmt` + 48dp 触控 |
| 新装 3 条（勿扰启用 / 时段停用 / 防轰炸启用） | 通过（单测） | `new install seeds exactly three builtins` |
| 不再生成空条件「排除应用」；旧 bypass 非空才按包生成 | 通过（单测） | `legacy bypass packages seed builtin pass rules only when non empty` |
| 11/12/13 → 14 迁移 | 通过（单测，Robolectric） | MigrationTest 3 条，含历史/详情字段与规则行保留 |
| 返回路径（规则页 → 首页） | 通过（静态） | 见第二节第 1 项 |
| 引擎排序 / 首条命中 / 应用默认后置 / 兜底末位 | 通过（本轮未改动） | `DecisionEngine.kt` 相对基线零 diff，27 条单测全绿 |
| patch 卫生 | 通过 | 0 个 `*.patch` / `.attachments` / `build/` / `.apk` / `.class`；唯一二进制为 gradle-wrapper.jar（50,577 B，合法） |

## 四、失败项与残留风险

**失败项：无**（P0/P1 均为 0）。

残留风险（均不阻塞本轮验收）：

1. **R1 清理不彻底（低）**：`domain/model/AppSettings.kt` 仍保留 5 个联动字段 `highPriorityBypass / dndLinked / ringerLinked / screenLinked / calendarLinked` 与 `scheduleEnabled`，代码中 0 读取，属死字段；另有 9 个历史未使用的 setter（`setScheduleEnabled`、`setScheduleWindow`、`setBypassPackages`、`setBurstEnabled` 等，基线即未引用）与 3 个未用文案键（`burst_window`、`no`、`perm_autostart`）。不影响编译/运行，逐轮遗留的非本轮回归。
2. **R2 新装 bypass 时间槽与 legacy 槽位口径不一致（低）**：[newInstallSeeds](file:///workspace/NotiDoze-52t9nd47/app/src/main/java/com/notidoze/app/rules/BuiltinRules.kt#L88-L104) 把 bypass 放在 `head+2+i`，而 legacy 校验认 `head+6..`。当前无影响（新装行带 `seedVersion=CURRENT`，不参与指纹识别），但两处口径分裂，未来若复用指纹逻辑易踩坑。
3. **R3 标记丢失的老用户不再补种（已接受的设计取舍）**：版本 0 且库中已有规则一律按老用户整理，若其库中本无内置规则，则永远不会得到 3 条内置。避免重复 seed 的代价，需产品确认可接受。
4. **R4 指纹对「时段」规则只校验存在起止时间，不校验具体时分（低）**：用户改了时段但仍需落在 `base+3,000,000 ±5s` 且至少 2 条互证才会被误标，概率极低。
5. **R5 返回键与弹层优先级（需真机）**：`BackHandler` 在 `RulesView` 内常驻，编辑用 `ModalBottomSheet`（material3 1.3 独立窗口，通常自行消费返回）；删除确认/时间选择用 `Dialog`。若弹层打开时按返回直接回首页，会丢失未保存编辑，需真机确认。本轮未改动弹层结构。

## 五、当前环境无法验证（需真机 / 模拟器）

| # | 场景 | 期望 |
| --- | --- | --- |
| 1 | 规则页系统返回键 + 手势返回 | 回首页，不退出 App |
| 2 | 打开编辑底部弹窗后按返回 | 先关弹窗，再按返回才回首页 |
| 3 | 老用户升级（v1 → v2）后规则页 | 未改内置标「内置」、4 条已删内置消失并出现一次性提示、改过的仍为「我的」 |
| 4 | 全新安装 | 规则页恰好 3 条：勿扰联动（启用）、打盹时段（停用，显示「设置时段」）、防轰炸（启用） |
| 5 | 清 DataStore 但保留库（标记丢失） | 仍为原规则列表，不重复出现 3 条内置 |
| 6 | 内置规则启停 / 编辑 / 恢复默认 | 可启停与编辑；⋮ 中可恢复默认；内置无删除入口 |
| 7 | 通知链路 | 监听→入库→规则命中（详情显示「内置：xxx」/「我的：第 N 条」）→ 打盹/放行/静音/清除 |
| 8 | 叫醒 | 逐条还原与合并摘要均 `setOnlyAlertOnce`；原通知撤回策略 |
| 9 | 闹钟与系统事件 | 重启/时区/精确闹钟权限被拒时重排与降级 |
| 10 | 权限降级 | 通知使用权关闭、精确闹钟关闭、电池白名单缺失时的提示与兜底 |
| 11 | 潜睡 / 厂商 ROM | 后台被杀后闹钟仍可触发；小部件与快捷磁贴刷新 |
| 12 | 深浅色与长文案 | 规则行标题/摘要不截断错位，英文字符串不溢出 |

## 六、结论

本轮四项修复**全部落实且有单测/静态证据**；干净基线 apply 后 `assembleDebug` + 80 条单测全绿，上一轮全量回归的核心结论（规则列表、seed、迁移、引擎）无回退。唯一需跟进的是 R1 清理残留与 R2 槽位口径分裂（均低风险），以及 12 项真机验证。
