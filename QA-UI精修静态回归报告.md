# NotiDoze UI 精修 — 静态回归验证报告

- 验证日期：2026-12-14
- 基线：`origin/main` `4670ea7e4f93a0345101c1a8e9d9cba2b114f734`（分支 `qa/ui-polish`，干净工作区 apply）
- 被测 patch：`/trae/shared/agv2_623b483f99559bd4c4bb9735688b1836a5acebc2/notidoze-iter1/notidoze-architecture-refactor.patch`
- 校验结果：sha256 `f46005282150a0c803ecb1ce92ad79d45ba5a1c4d7fe7a268503ce58f26b1daa` **与开发给定一致**；大小 **546,770 B**（本轮未提供期望大小，实测记录）
- 应用结果：`git apply --check` 通过 → `git apply` 成功，81 个文件（7384 insertions / 1833 deletions）；仅 `gradlew.bat` 行尾空白告警，无冲突、无 reject
- 工具链：JDK 17.0.21.1 + Gradle Wrapper 8.11.1 + SDK 35 / Build-Tools 35.0.0（`./gradlew --version` 正常输出 Gradle 8.11.1、Launcher JVM 17.0.21.1）

## 一、构建与单测结论

| 项目 | 命令 | 结果 |
|---|---|---|
| 编译 | `./gradlew :app:assembleDebug :app:testDebugUnitTest --rerun-tasks` | **BUILD SUCCESSFUL**（5m19s，47 tasks executed） |
| 单测 | 同上（`--rerun-tasks` 全量重跑） | **60 / 60 通过，0 失败 0 错误 0 跳过** |
| 产物 | `app/build/outputs/apk/debug/app-debug.apk` | 17,195,962 B（≈17.20 MB） |
| Kotlin 编译告警 | `w:` 行 | 0 条 |

用例分布（与预期 60 一致）：
BurstWindowTest 6 + CsvExporterTest 5 + DecisionEngineTest 22 + GridTest 6 + KeywordMatcherTest 10 + MigrationTest 2 + SessionStateMachineTest 9 = **60**。

> 构建日志中两行 `e: The daemon has terminated unexpectedly on startup attempt #1/#2 ... GC auto-selection` 属于沙箱 JVM GC 自选失败后的自动重试，Kotlin daemon 随后正常启动、构建成功，非代码问题。

## 二、12 项 UI 精修逐条核对（代码/布局层面已验证）

| # | 要求 | 结论 | 证据 |
|---|---|---|---|
| 1 | 统一 `ChoiceChip` / `ChoiceChipRow`；`maxLines=1`、`softWrap=false`、`FlowRow` 换行 | 通过 | 新增 [Design.kt](file:///workspace/NotiDoze-52t9nd47/app/src/main/java/com/notidoze/app/ui/Design.kt#L56-L115)：`ChoiceChip` 用 `labelLarge` + `maxLines=1` + `softWrap=false` + `heightIn(min=40dp)`；`ChoiceChipRow` 用 `FlowRow(spacedBy 8dp)` 自动换行；四项选择器全部改为调用该组件 |
| 2 | 打盹周期改用统一 chip；120 分钟显示「2 小时」或单行 | 通过 | [HomeScreen.kt](file:///workspace/NotiDoze-52t9nd47/app/src/main/java/com/notidoze/app/ui/HomeScreen.kt#L824-L832)（间隔 15/30/60/120）、[HomeScreen.kt](file:///workspace/NotiDoze-52t9nd47/app/src/main/java/com/notidoze/app/ui/HomeScreen.kt#L853-L861)（时长 30/60/90/120）均为 `ChoiceChipRow`，`v>=120` 走 `R.string.hours_fmt`（中文「2 小时」/英文「2 h」） |
| 3 | 历史保留改用统一 chip | 通过 | [SettingsScreen.kt](file:///workspace/NotiDoze-52t9nd47/app/src/main/java/com/notidoze/app/ui/SettingsScreen.kt#L205-L215)（0/7/14/30） |
| 4 | 主题改用统一 chip | 通过 | [SettingsScreen.kt](file:///workspace/NotiDoze-52t9nd47/app/src/main/java/com/notidoze/app/ui/SettingsScreen.kt#L231-L246)（跟随系统/浅色/深色） |
| 5 | 叫醒方式改用统一 chip，选中态 `primaryContainer` | 通过 | [SettingsScreen.kt](file:///workspace/NotiDoze-52t9nd47/app/src/main/java/com/notidoze/app/ui/SettingsScreen.kt#L162-L173)；选中色定义于 [Design.kt](file:///workspace/NotiDoze-52t9nd47/app/src/main/java/com/notidoze/app/ui/Design.kt#L74-L88)（`selectedContainerColor = primaryContainer` + 1dp primary 描边） |
| 6 | 首页两处空态共用 `EmptyState`，minHeight 72dp | 通过 | 组件 [Design.kt](file:///workspace/NotiDoze-52t9nd47/app/src/main/java/com/notidoze/app/ui/Design.kt#L119-L154)（`heightIn(min = 72.dp)`）；使用点 [HomeScreen.kt](file:///workspace/NotiDoze-52t9nd47/app/src/main/java/com/notidoze/app/ui/HomeScreen.kt#L519-L524)（打盹中）、[HomeScreen.kt](file:///workspace/NotiDoze-52t9nd47/app/src/main/java/com/notidoze/app/ui/HomeScreen.kt#L881-L886)（消息），原两处内联 Card 空态已删除 |
| 7 | 规则行：26dp 序号 / Switch 最右 / ⋮ 左间距 12dp / 48dp 触控 / 动作状态点 / 元数据 12sp / 行高≥64dp / 分隔线 54dp | 通过 | [RulesScreen.kt](file:///workspace/NotiDoze-52t9nd47/app/src/main/java/com/notidoze/app/ui/RulesScreen.kt#L319-L419)：`heightIn(min = Ui.RowMinHeight)`(64dp)、`spacedBy(12.dp)`、序号 `size(26.dp)`+`labelMedium`、`IconButton(size(48.dp))`、`StatusDot` + 动作文案同排、`Switch` 置于末尾并包在 48dp Box；元数据 `bodySmall`(12sp) 独立一行（L374-L383）；分隔线 `padding(start = 54.dp)`（L223，16+26+12 与标题左对齐） |
| 8 | 规则头部说明合并、无「长按排序」文案、排序仍在 ⋮ 菜单 | 通过 | 副标题 [RulesScreen.kt](file:///workspace/NotiDoze-52t9nd47/app/src/main/java/com/notidoze/app/ui/RulesScreen.kt#L180-L189) 使用 `rules_subtitle_fmt`（「共 N 条规则 · 从上到下匹配，首条生效」，maxLines=2）；独立的 `rule_order_hint` 文本块已删除（该 key 已无任何引用）；置顶/上移/下移/删除仍在 `DropdownMenu`（L393-L410），长按同样打开该菜单（L324） |
| 9 | 全局兜底改为规则卡内 footer | 通过 | [RulesScreen.kt](file:///workspace/NotiDoze-52t9nd47/app/src/main/java/com/notidoze/app/ui/RulesScreen.kt#L239-L260)：卡内 `HorizontalDivider()` + `StatusDot` + `fallback_footer_fmt`（「未命中任何规则 · 打盹 N 分钟」），原独立兜底 Card 已删除 |
| 10 | `SettingRow` 统一设置行 + 权限 leading 状态图标 +「可选」标签 | 通过 | 组件 [Design.kt](file:///workspace/NotiDoze-52t9nd47/app/src/main/java/com/notidoze/app/ui/Design.kt#L172-L263)（`CheckCircle`/`Warning` leading 18dp、颜色按必需/可选分级、「可选」labelSmall 胶囊、未开启时右侧「去开启」）；5 条权限行统一接入 [SettingsScreen.kt](file:///workspace/NotiDoze-52t9nd47/app/src/main/java/com/notidoze/app/ui/SettingsScreen.kt#L90-L139)，旧 `PermissionRow` 已删除；诊断入口同用 `SettingRow`（L263-L275） |
| 11 | `SwitchCard` 描述 `weight(1f)` + end padding | 通过 | [Common.kt](file:///workspace/NotiDoze-52t9nd47/app/src/main/java/com/notidoze/app/ui/Common.kt#L48-L71)：`heightIn(min = Ui.RowMinHeight)`、说明列 `weight(1f).padding(end = 12.dp)`、标题/说明均设 `maxLines` + `Ellipsis` |
| 12 | `Ui` token（16/12/16/24/16/64）+ 诊断/版本 footer 合并 | 通过 | token 定义 [Design.kt](file:///workspace/NotiDoze-52t9nd47/app/src/main/java/com/notidoze/app/ui/Design.kt#L41-L49)：CardShape 16 / ChipShape 12 / ButtonShape 16 / SectionGap 24 / CardPadding 16 / RowMinHeight 64；规则卡、模式卡、各设置卡、首页 section 间距均改用 token；版本与 GPL 合并为一行 `about_footer_fmt`（[SettingsScreen.kt](file:///workspace/NotiDoze-52t9nd47/app/src/main/java/com/notidoze/app/ui/SettingsScreen.kt#L276-L286)），旧版本卡已删除 |

补充核对（同属本轮改动）：
- 模式分段按钮去掉默认对勾、三段 `weight(1f)` 等宽、选中色 `primaryContainer`（[HomeScreen.kt](file:///workspace/NotiDoze-52t9nd47/app/src/main/java/com/notidoze/app/ui/HomeScreen.kt#L785-L808)）。
- 规则条件新增关键词展示（`keyword_chip_fmt`）与元数据行（防轰炸窗口 / 生效时段，含放行=时段外、拦截=时段内语义）（[RulesScreen.kt](file:///workspace/NotiDoze-52t9nd47/app/src/main/java/com/notidoze/app/ui/RulesScreen.kt#L480-L529)）。
- 模式卡顶部 padding 12dp、左右/底 16dp，避免与 Card 圆角冲突（[HomeScreen.kt](file:///workspace/NotiDoze-52t9nd47/app/src/main/java/com/notidoze/app/ui/HomeScreen.kt#L765-L769)）。
- 新增规则按钮最小高 48dp、文本 `maxLines=1`（[RulesScreen.kt](file:///workspace/NotiDoze-52t9nd47/app/src/main/java/com/notidoze/app/ui/RulesScreen.kt#L190-L201)）。

## 三、文案与 patch 卫生

- 中英文键集：`values/strings.xml` **439** 个键，`values-en/strings.xml` **439** 个键，差集为空、无重复键。
- 悬空引用：扫描 `app/src` 全部 Kotlin/XML 中的 `R.string.*` 与 `@string/*` 共 310 个引用，**缺失 0 个**。
- 新增键：`about_footer_fmt`、`hours_fmt`、`messages_empty_desc`（中英各 3 个，合计 +6 行，键数 435→439）。
- 文案改动：`rules_subtitle_fmt`（去掉「长按可排序」）、`fallback_summary_fmt`、`master_title`（→「总开关」/「Master switch」），中英一致。
- patch 内垃圾文件：`diff --git` 共 81 项，含 `*.patch` **0** 个、`.attachments` **0** 处、无 `build/` 或 `.gradle/` 产物；新增 `gradlew`/`gradlew.bat`/`gradle-wrapper.jar`/`gradle-wrapper.properties`，wrapper 指向 Gradle 8.11.1。

## 四、无回退复核

以「上一轮已验收的提交 `0bbc71b`（架构重构 + UI 迭代收口）」为对照，做全仓逐文件比对：

- 差异仅 7 个文件：`ui/Common.kt`、`ui/HomeScreen.kt`、`ui/RulesScreen.kt`、`ui/SettingsScreen.kt`、新增 `ui/Design.kt`、`values/strings.xml`、`values-en/strings.xml`。
- 其余 70+ 个文件（domain / application / data / platform / release / listener / widget / tile / rules / util / res 布局与 drawable / 单测 / 构建脚本 / CI / README）**逐字节一致**，因此上一轮已验证的分层架构、纯函数决策、端口与门面、状态机、Room 13 + 迁移、18 项功能需求、10 项 UI 改造均无回退。
- 本轮 UI 文件内被移除的内容均为「被新组件替代」：`ModeChips`、两处内联空态 Card、`rule_order_hint` 文本块、独立兜底 Card、设置页 `PermissionRow`、独立版本 Card；对应能力均在新结构中保留（已在上表逐项确认）。

## 五、失败项

**无失败项。** 编译、60 个单测、12 项 UI 静态核对、文案键集、patch 卫生、无回退复核全部通过。

## 六、观察项与风险（不阻塞）

1. 遗留未使用文案键（中英各 4 个，值一致、无引用）：`rule_order_hint`、`fallback_title`、`fallback_summary_fmt`、`about_version_fmt`；`perm_required_label` 亦随 `PermissionRow` 删除而失效。属无害残留，建议后续清理，或保留给未来复用。
2. 设置页权限行改为 `SettingRow` 后，原先 `PermissionRow` 的 `semantics { stateDescription = "必需·已开启" }` 合并语义不再存在，「必需」标签也不再显示（仅保留「可选」标签 + 未开启时的 error 色）。可见状态文字仍在（已开启/未开启），TalkBack 可读，但播报粒度与上一版不同，需真机 TalkBack 复核。
3. `RulesScreen.kt` 的 `PaddingValues`、`widthIn` 导入已无使用（Kotlin 不告警、不影响构建），可在后续清理。
4. 规则编辑器内的打盹间隔（15/30/60/120）仍用裸 `FilterChip` 且 120 固定显示「120 分钟」；本轮范围只要求四处统一 chip，故按「单行」判通过，但与首页「2 小时」表述不完全一致，属一致性瑕疵。
5. 本轮未执行 `lintDebug`（任务未要求）；上一轮 lint 结论为 3 个历史 `MissingPermission` 错误（`AndroidWakeUpPresenter.kt`）与约 148 条告警，本轮未新增 lint 目标文件之外的风险。
6. 沙箱环境 Kotlin daemon 因 GC 自选失败重试两次后成功，属环境噪声，不代表代码问题。

## 七、需真机 / 截图验证（当前环境不具备）

以下仅能编译与静态确认，必须在 Android 8.0+ 真机/模拟器上验证：

1. **360×640 小屏**：`ChoiceChipRow` 的 4 个 chip（15/30/60/120 与 30/60/90/120）是否换行为 2×2 且不截断；「2 小时」文案是否完整。
2. **英文 + 1.3 字号 / 200% 字号**：`SwitchCard` 标题/描述 2 行截断、`SettingRow` 标题 2 行截断、「可选」胶囊是否与标题挤压；规则行 26dp 序号与大字号下的行高（应仍 ≥64dp）。
3. **规则行视觉**：26dp 徽标与 16dp 起始边距的实际对齐、分隔线 54dp 是否与标题首字对齐、Switch 与 ⋮ 的 12dp 间距在窄屏是否误触（48dp 触控域重叠情况）。
4. **TalkBack**：规则行读屏是否为「第 N 条 · 条件 · 元数据 · 动作」连续播报（`clearAndSetSemantics`）；设置权限行读屏是否仍能分清必需/可选与已开启/未开启；模式分段按钮三段读屏。
5. **动态字体与深色/浅色**：`primaryContainer` 选中 chip、`secondaryContainer` 序号徽标、`StatusDot` 四种动作色在深色主题下的对比度。
6. **交互回归**：⋮ 菜单置顶/上移/下移后 `animateItemPlacement` 动画、重排后序号刷新、规则卡 footer 中兜底分钟数随全局间隔设置实时变化。
7. **首页空态**：打盹中/消息两处 `EmptyState` 同时出现时首屏高度是否仍可一屏看完模式卡与消息区。

## 八、清理确认

- 共享盘 patch `/trae/shared/agv2_623b483f99559bd4c4bb9735688b1836a5acebc2/notidoze-iter1/notidoze-architecture-refactor.patch` 已删除（删除前复核 sha256 与大小，删除后 `ls` 确认目录仅剩 `notidoze-first-iteration.patch`）。
- 工作区保留 `qa/ui-polish` 分支（基于 `4670ea7` + 已应用 patch），非 detached HEAD；未提交、未修改产品代码。
