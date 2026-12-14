# NotiDoze UI/UX 迭代 · 专项回归报告

- 验证日期：2026-12-14
- 验证对象：`notidoze-ui-iteration.patch`（315,529 B，sha256 `cefcf4c9a6c7209a2c710fc13fefd7027864102e985ea73ee3654b046504069f`）
- 校验结果：**大小与 sha256 与开发提供值一致**
- 基线：`origin/main` = `4670ea7`；工作区分支 `qa/ui-iteration`（补丁未提交）
- 原则：不修改产品代码，仅应用补丁、构建、测试、lint 与静态核对

## 1. 结论摘要

**代码层面通过，无新增 UI 阻断项；lint 门禁仍因历史遗留的 3 个非 UI 错误失败。**

| 维度 | 结果 |
|---|---|
| 补丁 sha256 / 大小 | 通过（315,529 B） |
| 干净基线 `git apply --check` / 应用 | 通过 |
| `./gradlew --version` | 通过，Gradle 8.11.1，无 WrapperMain 报错 |
| `:app:assembleDebug` | 通过，APK **17,111,561 B** |
| `:app:testDebugUnitTest` | **27/27 通过**（0 失败 / 0 错误 / 0 跳过） |
| `:app:lintDebug` | **失败**：3 errors / 149 warnings；3 个 error 均为历史遗留 `MissingPermission`，非 UI |
| 10 项 UI/UX 静态核对 | 10/10 代码落实 |
| 上一版 18 项需求 | 无回退 |
| 中英文案 | **434/434**，键集完全一致，无悬空引用 |

## 2. 环境与执行

本次沙箱的 `/tmp/toolchain` 被重置，验证前重新安装了 JDK 17.0.13、Android SDK Platform 35 / Build-Tools 35.0.0，Gradle 由仓库 Wrapper 自动下载 8.11.1。

```text
$ sha256sum notidoze-ui-iteration.patch
cefcf4c9a6c7209a2c710fc13fefd7027864102e985ea73ee3654b046504069f
$ stat -c %s notidoze-ui-iteration.patch
315529
$ git apply --check <patch>
（无冲突；git apply 仅 94 行尾随空白告警）
$ ./gradlew --version
Gradle 8.11.1
$ ./gradlew :app:assembleDebug :app:testDebugUnitTest --no-daemon
BUILD SUCCESSFUL in 4m 1s
45 actionable tasks: 45 executed
```

- APK：`app/build/outputs/apk/debug/app-debug.apk`（17,111,561 B，2026-12-14 13:01）
- 单测：`BurstWindowTest` 6、`CsvExporterTest` 5、`GridTest` 6、`KeywordMatcherTest` 10，合计 **27**，全部通过
- 合并清单：无 `INTERNET`，`QUERY_ALL_PACKAGES` 仅出现在注释，`allowBackup=false`

## 3. lintDebug 结果

```text
Lint found 3 errors, 149 warnings. First failure:
ReleaseManager.kt:354 MissingPermission  nm.notify(n.id.toInt(), builder.build())
ReleaseManager.kt:365 MissingPermission  nm.notify(SUMMARY_NOTIFY_ID, summary.build())
ReleaseManager.kt:388 MissingPermission  nm.notify(SUMMARY_NOTIFY_ID, builder.build())
```

- 3 个 error 均位于 `release/ReleaseManager.kt` 的通知发送调用，**与 UI 改造无关**；已在上一版提交 `b43b384` 的同名文件同位置确认存在，属历史遗留，不是本次新增。
- 警告分布：`UnusedResources` 124、`PluralsCandidate` 18、`InlinedApi` 2、`ObsoleteSdkInt` 1、`DataExtractionRules` 1、`BatteryLife` 1。
- **UI 相关 warning（无 UI error）**：
  - `ui/RulesScreen.kt:767`：`Notification.CATEGORY_NAVIGATION` 需 API 28（minSdk 26），为静态字符串常量、运行期安全，仅 API 26/27 上该筛选项无实际意义。
  - `values-en/strings.xml`：18 处 `%d + 英文单词` 建议改 plurals（如 "1 items"）。
  - 新增文案中有 2 个未被引用：`diag_copy_failed`、`perm_vendor_unknown`（复制失败无提示、未知厂商兜底文案未使用）。
- 当前 CI（`.github/workflows/ci.yml`）只跑 test + assemble，不跑 lint，因此 lint 失败不阻断现有流水线；但建议后续补 lint 基线或修复 `MissingPermission`。

## 4. 10 项 UI/UX 静态核对

判定口径：**已验证**＝实际执行构建/脚本；**编译层面通过**＝代码与资源核对且编译成功；**需真机**＝视觉/交互/无障碍/系统设置相关，必须设备确认。

### 4.1 首页信息层级与权限清单 —— 编译层面通过

| 子项 | 证据 | 结论 |
|---|---|---|
| 顺序：权限清单→模式卡→打盹中→消息→规则→高级 | `HomeScreen.kt:415-424`（清单）、`427`（模式卡）、`463-563`（打盹中）、`566`（消息）、`573`（规则）、`575`（高级） | 通过 |
| 清单默认收起 | `permsExpanded` 默认 `false`，`HomeScreen.kt:406` | 通过 |
| 旋转保留 | `rememberSaveable`，`HomeScreen.kt:406` | 通过（需真机旋转确认） |
| 必需 / 可选样式 | 必需 `errorContainer`（610-612），可选中性容器（656-658），可选卡片收起时仅必需摘要可见（654） | 通过 |
| 已完成 N/5 | `doneCount` 五项计数，`HomeScreen.kt:397-403`；`total=5`（420） | 通过 |

### 4.2 暂停会话与 Snackbar —— 编译层面通过

| 子项 | 证据 | 结论 |
|---|---|---|
| 暂停确认对话框 | `pauseConfirmUntil` + `AlertDialog`，`HomeScreen.kt:236-257`；仅队列非空时弹出（443-447） | 通过 |
| 「已暂停至 HH:mm」+ 结束暂停 | `snackbar_paused_fmt` + `snackbar_end_pause`，`HomeScreen.kt:205-211` | 通过 |
| 总闸自动开启提示 | `masterWasOff` → `snackbar_master_auto_on`，`HomeScreen.kt:196-204` | 通过 |
| 重复点击去重 | 当前模式再次点击直接返回，`HomeScreen.kt:440` | 通过 |

**观察（低风险）**：总闸原本关闭时，`when` 分支优先显示「已自动开启」，不再显示「已暂停至 HH:mm」与「结束暂停」动作（`HomeScreen.kt:199-212`）。功能正确，但用户看不到暂停截止时间，建议后续合并为一条文案。

### 4.3 清空 / 撤销 / 菜单 / 无障碍动作 —— 编译层面通过

| 子项 | 证据 | 结论 |
|---|---|---|
| 清空 error 语义 + 二次确认 | 红色文字按钮（481-486）+ 确认对话框（259-282），确认按钮 error 色 | 通过 |
| 撤销按原 `releaseAt` 恢复并 reschedule | `clearWithUndo`：`dismissNow` → `dao.snooze(id, releaseAt)` → `ReleaseManager.reschedule`（217-229）；`reschedule` 在 `ReleaseManager.kt:426-432` | 通过（AlarmManager 行为需真机） |
| MoreVert 菜单 | `DropdownMenu`：全部叫醒 / 清空（487-521） | 通过 |
| TalkBack 自定义动作 | `customActions`：叫醒 / 丢弃（`HomeScreen.kt:1104-1115`） | 通过（播报需真机） |

### 4.4 历史多选交互 —— 编译层面通过

| 子项 | 证据 | 结论 |
|---|---|---|
| 普通态无 Checkbox | `HistoryScreen.kt:105` 注释 + `HistoryRow` 仅图标/文本（625-669） | 通过 |
| 长按进入上下文选择 | `combinedClickable(onLongClick=...)`（628-632），`toggleSelection`（130-133） | 通过 |
| BottomAppBar 可用性 | 仅 `selectionMode` 显示（368-420）；`canWake`/`canDelete` 按选中状态启用（381、413） | 通过 |
| 假 MoreVert 已删 | 文件内无 `MoreVert` 引用 | 通过 |
| 行点击详情 | 普通态 `detail = n`（529-531） | 通过 |
| 切 tab 清空选择 | tab 点击调用 `exitSelection()`（481-484） | 通过 |

### 4.5 历史分组、时间与空态 —— 编译层面通过

| 子项 | 证据 | 结论 |
|---|---|---|
| stickyHeader 日期分组 | `dayGroups` + `stickyHeader`（173、520-523） | 通过 |
| 今天显示时间、非今天显示 MM-dd + 时间 | `HistoryScreen.kt:662-665`；`TimeFmt.clock/dateTime`（`TimeFmt.kt:19-27`） | 通过（时间制式跟随系统） |
| 搜索清除 | 有内容时显示清空图标（444-453）；`clearFilters`（137-141） | 通过 |
| 两类空态 | tab 无记录（491-511）与搜索无命中 `NoMatchState`（514、580-600） | 通过 |
| 导出条数 + 空列表禁用 | 导出确认显示 `export_confirm_fmt`（234）；顶部导出/清空按钮 `enabled=messages.isNotEmpty()`（337-363） | 通过 |

说明：「今天 HH:mm」使用 `DateFormat.getTimeFormat`，在 12 小时制系统显示「下午 3:05」，与第 10 项「系统 12/24 小时」要求一致，属预期行为。

### 4.6 规则编辑面板 —— 编译层面通过

| 子项 | 证据 | 结论 |
|---|---|---|
| 动作纵向 RadioButton | 4 个动作 `Row + selectable(Role.RadioButton)`（690-731） | 通过 |
| 通知类型多选 FilterChip | 8 类 `FilterChip`（758-801），固定顺序回写 | 通过 |
| 日历权限拒绝常驻警告并阻止保存 | `calendarBlocked`（560）+ 警告行（802-817）+ 保存按钮 `enabled=!calendarBlocked`（977） | 通过（授权流程需真机） |
| 防轰炸两行 | `BurstOptionRow` 窗口/条数各一行（851-867、996-1031） | 通过 |
| navigationBars / IME padding | 底部操作区 `.navigationBarsPadding().imePadding()`（964-970） | 通过 |
| 空条件确认 | `hasNoCondition` + `confirmEmptySave` 对话框（579-602、975） | 通过 |

### 4.7 规则列表顺序与无障碍 —— 编译层面通过

| 子项 | 证据 | 结论 |
|---|---|---|
| 序号徽标 | 1 起圆形徽标，`labelSmall`（338-351） | 通过 |
| MoreVert 排序菜单 | 置顶/上移/下移/删除（374-400） | 通过 |
| 长按保留 | `combinedClickable` 长按打开排序菜单（333） | 通过 |
| 「从上到下匹配」提示 | `rule_order_hint`（219-227） | 通过 |
| 重排动画 | `animateItemPlacement` 自定义位移动画（418-434） | 通过（动画效果需真机） |
| TalkBack 播报 | 行描述合并「序号 · 条件 · 动作」（318-327、355） | 通过（播报需真机） |
| Switch ≥48dp | 48dp 容器包裹 Switch（401-409） | 通过 |

### 4.8 设置页权限分级 —— 编译层面通过

| 子项 | 证据 | 结论 |
|---|---|---|
| PermissionRow required 分级 | 必填 error 色、可选中性色（`SettingsScreen.kt:349-408`）；必需项 133-156，可选项 158-175 | 通过 |
| 日历说明 | `perm_calendar_desc`（169-175） | 通过 |
| 电池入口与首页统一 | 两处均调用 `AppUtils.vendorBatteryIntent`（Settings:165、Home:391） | 通过 |
| 诊断显式行 | 可点击进入 `DiagDialog`（298-310） | 通过 |

### 4.9 桌面小部件与磁贴 —— 编译层面通过

| 子项 | 证据 | 结论 |
|---|---|---|
| 暂停 / 专注模式行 | `WidgetUpdater.kt:66-86`，模式文案替代「下次叫醒」 | 通过 |
| 0 条隐藏全部叫醒 | `setViewVisibility(GONE)`（91-95） | 通过 |
| 根布局可点 | `widget_root` + 启动 PendingIntent（100-109）；布局根 id 在 `widget_notidoze.xml:3` | 通过（Launcher 行为需真机） |
| colors / values-night / selector | `values/colors.xml`、`values-night/colors.xml`、`widget_button_bg.xml` 三态 selector 及 normal/pressed drawable | 通过 |
| 磁贴 label 状态 | `tile_label_napping` / `tile_label_paused`（`NotiDozeTileService.kt:65-84`），API 29 副标题守卫保留 | 通过 |

### 4.10 诊断页可读性 —— 编译层面通过

| 子项 | 证据 | 结论 |
|---|---|---|
| reasonLabel 中文化 | `Common.kt:90-112` 覆盖 20 个原因码 | 通过 |
| 复制诊断信息 | 整体复制（`DiagScreen.kt:210-223`）+ 单行复制（245-271） | 通过（剪贴板需真机） |
| 自检结论 | 等待 / 成功耗时 / 失败三态（190-208） | 通过（需真机自检闹钟） |
| DiagRow 图标 / stateDescription | 勾/叹号图标 + 48dp + `stateDescription`（284-300） | 通过（TalkBack 需真机） |
| 徽标 `labelSmall` | 规则序号、历史状态徽标均为 `labelSmall` | 通过 |
| 48dp | DiagRow、规则 Switch 容器、日志行均 ≥48dp | 通过 |
| 系统 12/24 小时 | 全站 UI 统一走 `TimeFmt`（Home/History/Messages/Diag/Widget） | 通过 |
| dot / count 格式化字符串 | `dot_fmt`、`count_fmt`、`burst_count_fmt`、`rule_position_fmt` 等中英文均存在并被引用 | 通过 |

## 5. 中英文案与引用完整性

- 中文 434 / 英文 434 个 `<string>`，`comm -3` **无差异**。
- Kotlin `R.string.*` 引用 306 个、XML `@string/*` 引用 3 个，**均能在中文资源中找到**，无悬空引用。
- 本次新增 54 个键；其中 52 个已被引用，2 个未引用（`diag_copy_failed`、`perm_vendor_unknown`），属未使用文案而非缺失。

## 6. 上一版 18 项需求无回退

| # | 需求 | 复核结果 |
|---|---|---|
| 1-3 | 无 INTERNET / QUERY_ALL_PACKAGES；allowBackup=false；queries MAIN/LAUNCHER | 通过（合并清单复核） |
| 4 | Room 12 + `Migration(11,12)`，无 destructive fallback | 通过 |
| 5-7 | 叫醒渠道 v2 + 旧渠道删除；originSilent 采集/路由；摘要 contentIntent | 通过（`ReleaseManager.kt:36-41,145-146,318-320,364,387`） |
| 8 | 防轰炸锚点复用 + 2×窗口钳制 | 通过（`BurstWindow` + 单测 6 条） |
| 9 | `applySession` 暂停即叫醒、首页/磁贴统一 | 通过 |
| 10 | 历史 tab/搜索/批量/CSV/隐私 | 通过（本轮进一步重构 UI） |
| 11-13 | Tile API 29 守卫；RankingMap importance；规则缓存失效 | 通过 |
| 14-15 | seed 事务幂等；purge 排除打盹中 | 通过 |
| 16-17 | 重连退避；启动 onTrigger（Activity/Listener/闹钟/开机/Widget/Tile） | 通过 |
| 18 | 静音状态语义 | 通过 |

## 7. 失败项与风险

### 失败项

| ID | 项 | 说明 |
|---|---|---|
| F1 | `:app:lintDebug` 失败 | 3 个 `MissingPermission` error（`ReleaseManager.kt:354/365/388`）。**非 UI、非本次新增**，上一版提交同样存在；当前 CI 不跑 lint，因此不阻断流水线，但 lint 门禁本身为红。 |

10 项 UI 改造本身**未发现代码级失败项**。

### 风险 / 待确认

| ID | 级别 | 描述 | 位置 |
|---|---|---|---|
| R1 | 中 | 仅静态核对，无 Compose UI/仪器测试；视觉、间距、对比度、动画未实际渲染 | 全局 |
| R2 | 低 | 总闸关闭时暂停，只显示「已自动开启」，暂停截止时间与「结束暂停」被抑制 | `HomeScreen.kt:199-212` |
| R3 | 低 | `CATEGORY_NAVIGATION` 为 API 28 常量，minSdk 26 上该筛选项无实际来源 | `RulesScreen.kt:767` |
| R4 | 低 | `diag_copy_failed` 未使用：剪贴板失败无用户反馈；`perm_vendor_unknown` 未使用 | `values/strings.xml` |
| R5 | 低 | 英文 18 处 plurals 警告，可能出现「1 items」 | `values-en/strings.xml` |
| R6 | 低 | 自定义重排动画依赖已测量的行高，首次重排可能不动画 | `RulesScreen.kt:418-434` |
| R7 | 低 | Snackbar 使用 `Short` 时长，撤销/结束暂停动作对慢速用户可能来不及点击 | `MainScreen.kt:60-64` |
| R8 | 低 | 系统切换 12/24 小时后，小部件要等下一次刷新才更新 | `WidgetUpdater.kt` |
| R9 | 低 | 日历权限在规则保存后被撤销时无 UI 提示，规则运行期退化为网格打盹 | `RuleEngine.kt` + `RulesScreen.kt` |

## 8. 仍需真机验证（重点）

1. **360×640 小屏**：首页权限清单收起/展开、模式卡三段、规则编辑底部按钮、防轰炸两行、历史 BottomAppBar 是否溢出/遮挡。
2. **英文 + 1.3 字号**：`values-en` 长文案、按钮 `maxLines`、规则条件/动作两行。
3. **200% 字号**：权限清单、模式卡、历史行、规则编辑面板、诊断对话框；确认无裁切、可滚动。
4. **TalkBack**：首页打盹行的「叫醒/丢弃」自定义动作、规则行「第 N 条规则 · 条件 · 动作」播报、设置/诊断 `stateDescription`、历史长按进入多选。
5. **12/24 小时切换**：首页 Snackbar、打盹中摘要、历史行/分组、诊断、小部件同时刷新且一致。
6. **深浅色小部件**：桌面切换深色模式，检查 `values-night/colors.xml` 对比度、按钮 selector 按下态、根布局点击。
7. **日历权限流程**：选择「日历联动」→ 拒绝授权，确认常驻警告 + 保存禁用；去设置授权后返回，确认警告消失、可保存；保存后撤销权限观察运行期降级。
8. **暂停撤销后的 AlarmManager**：暂停→立即叫醒→Snackbar 结束暂停；清空→撤销，确认按原 `releaseAt` 重新排闹钟（含 past releaseAt 立即触发），Doze/精确闹钟两种授权状态都要覆盖。
9. **暂停确认与去重**：队列非空时弹确认；空队列直接暂停；快速连点模式按钮不产生重复会话。
10. **0 条小部件**：全部叫醒按钮隐藏；有 1 条时按钮出现且可点；磁贴 API 26–28 无副标题、29+ 有副标题。

## 9. 清理

共享盘 UI patch 已在本报告生成后删除，删除前复核 sha256 与大小，删除后确认不存在：

```text
删除前：cefcf4c9a6c7209a2c710fc13fefd7027864102e985ea73ee3654b046504069f  315529 bytes
删除后：notidoze-ui-iteration.patch 已不存在
```

同目录仍保留上一轮开发上传的 `notidoze-first-iteration.patch`（194,004 B），本次未删除该文件（非本次验证对象）。

---

**证据索引**

- 单测：`app/build/test-results/testDebugUnitTest/TEST-*.xml`
- APK：`app/build/outputs/apk/debug/app-debug.apk`
- lint 报告：`app/build/intermediates/lint_intermediate_text_report/debug/lintReportDebug/lint-results-debug.txt`
- 合并清单：`app/build/intermediates/merged_manifest/debug/processDebugMainManifest/AndroidManifest.xml`
- 历史报告：`QA-第一版迭代回归验证.md`、`QA-第一版迭代复验报告.md`
- 本报告：`QA-UI迭代专项回归报告.md`
