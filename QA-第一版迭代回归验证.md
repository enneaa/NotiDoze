# NotiDoze 第一版迭代 · 独立回归验证报告

- 验证日期：2026-12-14
- 验证对象：`notidoze-first-iteration.patch`（141,573 B，sha256 `4e3629b6…e15b557c`，校验一致）
- 基线：`origin/main` = `4670ea7`（chore: 初始化仓库，NotiDoze 3.4.3）
- 工作区：`/workspace/NotiDoze-52t9nd47`，分支 `qa/iter1-regression`（基于 4670ea7，补丁未提交）
- 原则：不修改产品代码，仅应用补丁、构建、测试与静态核对

## 1. 结论摘要

| 维度 | 结论 | 依据 |
|---|---|---|
| 补丁可应用性 | **通过** | `git apply --check` 无冲突（仅 94 行尾随空白告警） |
| 开箱构建（`./gradlew`） | **失败（阻断）** | 补丁缺 `gradle/wrapper/gradle-wrapper.jar`，`./gradlew` 直接 `ClassNotFoundException` |
| 补全 Wrapper 后构建 | **通过** | `:app:assembleDebug` 成功，APK 17,020,004 B |
| JVM 单元测试 | **通过 27/27** | 0 失败 / 0 错误 / 0 跳过 |
| 第一版需求静态核对 | **18/18 通过** | 逐项代码定位见第 4 节 |
| 中英文案一致性 | **通过 380/380** | 键集 `comm` 完全一致 |
| 运行时功能验收 | **未验证（需真机）** | 本环境无模拟器/真机与通知使用权 |

**总体判定：有条件通过。** 代码层面第一版需求已落实、可编译、单测全绿；但交付物缺少 Gradle Wrapper JAR，导致 README 与 CI 中承诺的 `./gradlew` 流程在干净环境必然失败，属于发布前必须修复的阻断项。

## 2. 验证环境

| 项 | 值 |
|---|---|
| JDK | Temurin 17.0.21.1（`/tmp/toolchain/jdk`） |
| Android SDK | Platform 35、Build-Tools 35.0.0（`/tmp/toolchain/sdk`） |
| Gradle（本地引导） | 8.9（`/tmp/toolchain/gradle`） |
| Gradle（Wrapper） | 8.11.1（首次运行经代理下载） |
| AGP / Kotlin / KSP | 8.7.3 / 2.0.21 / 2.0.21-1.0.28 |
| 网络 | `https_proxy=127.0.0.1:18080`，依赖已缓存 |

## 3. 构建与自动化测试

### 3.1 打补丁

```bash
git checkout -B qa/iter1-regression 4670ea7
git apply --check <patch>   # 通过
git apply <patch>           # 通过（94 行尾随空白告警，不影响内容）
```

### 3.2 原始 `./gradlew`（失败）

```text
$ ./gradlew --version
错误: 找不到或无法加载主类 org.gradle.wrapper.GradleWrapperMain
原因: java.lang.ClassNotFoundException: org.gradle.wrapper.GradleWrapperMain
```

原因：补丁新增了 `gradlew`、`gradlew.bat`、`gradle/wrapper/gradle-wrapper.properties`，但**未包含** `gradle/wrapper/gradle-wrapper.jar`（`gradlew` 第 2858 行 `CLASSPATH=$APP_HOME/gradle/wrapper/gradle-wrapper.jar` 所依赖）。

为继续验证，仅做测试侧补救（不触碰产品源码）：用本地 Gradle 8.9 执行 `gradle wrapper --gradle-version 8.11.1` 生成 43,504 B 的 `gradle-wrapper.jar`。

### 3.3 构建 + 单测（补救后）

```bash
./gradlew :app:assembleDebug :app:testDebugUnitTest --no-daemon --stacktrace
```

```text
BUILD SUCCESSFUL in 4m 23s
45 actionable tasks: 45 executed
```

- 产物：`app/build/outputs/apk/debug/app-debug.apk`（17,020,004 B，2026-12-14 12:18）
- 合并清单：`app/build/intermediates/merged_manifest/debug/processDebugMainManifest/AndroidManifest.xml`

### 3.4 单元测试明细

`app/build/test-results/testDebugUnitTest/`：

| 测试类 | 用例数 | 失败 | 错误 | 跳过 |
|---|---|---|---|---|
| `BurstWindowTest`（新增） | 6 | 0 | 0 | 0 |
| `CsvExporterTest`（新增） | 5 | 0 | 0 | 0 |
| `GridTest`（原有） | 6 | 0 | 0 | 0 |
| `KeywordMatcherTest`（原有） | 10 | 0 | 0 | 0 |
| **合计** | **27** | **0** | **0** | **0** |

新增测试覆盖：防轰炸锚点复用 / 过期重开 / `now` 边界 / 2×窗口钳制 / 非正窗口回退；CSV 逗号、引号、换行转义、BOM、九列结构。

## 4. 第一版需求静态核对

判定口径：**已验证通过**＝实际执行构建/测试；**静态通过**＝代码与合并清单核对（含编译期校验）；**需真机**＝必须有设备才能确认运行时行为。

| # | 需求 | 代码证据 | 结论 | 类别 |
|---|---|---|---|---|
| 1 | Manifest 无 `INTERNET` / `QUERY_ALL_PACKAGES` | `AndroidManifest.xml` 全文；合并清单同样无 | 通过 | 已验证（合并清单） |
| 2 | `allowBackup=false` | `AndroidManifest.xml:21` | 通过 | 已验证（合并清单） |
| 3 | `<queries>` 含 MAIN/LAUNCHER，替代全量包可见 | `AndroidManifest.xml:11-17` | 通过 | 已验证（合并清单） |
| 4 | Room 升到 12，有 `Migration(11,12)`，移除 `fallbackToDestructiveMigration` | `data/AppDatabase.kt:8-25`；`AppContainer.kt:14-20` | 通过 | 静态通过（迁移运行需真机/仪器测试） |
| 5 | 叫醒渠道 v2 + 旧渠道删除 | `release/ReleaseManager.kt:36-41, 93-150` | 通过 | 静态通过（删除效果需真机） |
| 6 | `originSilent` 采集与路由 | `listener/NotiDozeListener.kt:99, 164-174`；`Entities.kt:59-62`；`ReleaseManager.kt:316-321` | 通过 | 静态通过（采集准确度需真机） |
| 7 | 摘要 `contentIntent` | `ReleaseManager.kt:368-387`（`setContentIntent` 在 385 行） | 通过（汇总样式） | 静态通过 |
| 8 | 防轰炸锚点复用 + 2×窗口钳制 | `rules/BurstWindow.kt:14-22`；`RuleEngine.kt:184-195`；`Daos.kt:112-120` | 通过 | 已验证（纯函数单测）+ 静态 |
| 9 | `applySession` 暂停即叫醒、首页/磁贴统一 | `ReleaseManager.kt:208-224`；`HomeScreen.kt:433-441, 496-500`；`NotiDozeTileService.kt:49-51` | 通过 | 静态通过（行为需真机） |
| 10 | 历史 tab / 搜索 / 批量叫醒删除 / CSV / 隐私提示 | `ui/HistoryScreen.kt:78-81, 95-120, 122-187, 312-342, 565-597` | 通过 | 静态通过（UI 需真机） |
| 11 | Tile API 29 守卫 | `NotiDozeTileService.kt:67-74` | 通过 | 静态通过（API 26–28 需真机） |
| 12 | RankingMap importance 替代 `Notification.priority` | `NotiDozeListener.kt:81-84, 177-190`；`RuleEngine.kt:225` | 通过 | 静态通过 |
| 13 | 规则缓存失效 | `RuleEngine.kt:75-87`；`RulesScreen.kt:96-104`；`MessagesScreen.kt:585` | 通过 | 静态通过 |
| 14 | seed 事务幂等 | `AppContainer.kt:48-142`（`withTransaction` + 双重标记检查 + 已有规则短路） | 通过 | 静态通过 |
| 15 | purge 排除打盹中 | `Daos.kt:141-143`（`status IN (1,2)`） | 通过 | 静态通过 |
| 16 | 重连退避 | `NotiDozeListener.kt:49-75`（1/2/4/8/16 s，上限 5 次，连上后清零） | 通过 | 静态通过（ROM 差异需真机） |
| 17 | 启动 `onTrigger` | `ui/MainActivity.kt:36-42`；`ReleaseManager.kt:453-490` | 通过（仅 Activity 冷启动） | 静态通过（见风险 R3） |
| 18 | 静音状态语义 | `NotiDozeListener.kt:122-131, 156-159`；`ReleaseManager.kt:316-321` | 通过 | 静态通过（见风险 R2） |

补充：`RuleEngine` 的 L0→L1→L2→L3 分层与首条命中语义未在本次补丁中改动，仅替换高优先级判定与防轰炸计算；静音动作记为「已叫醒 + muted 标记」，避免先记「已放行」再被覆盖。

## 5. 中英文案与两处已知偏差

### 5.1 键集一致性

- 中文 `values/strings.xml`：**380** 个 `<string>`；英文 `values-en/strings.xml`：**380** 个
- `comm -3` 比较：**无差异**（键集合完全相同，无缺译/多译）
- 补丁前为 442/442；本次删除 74 个、新增 12 个，净减 62 → 380

### 5.2 删除键安全性

逐项检查 74 个被删键：

- Kotlin 中 `R.string.<key>` 引用：仅 `channel_release_desc` 命中 1 处，该键在同文件末尾重新加入，非缺失
- XML 布局 / 小部件中 `@string/<key>` 引用：**0 处**
- 删除内容主要为未落地能力（`ai_*`、`analytics_*`、`stat_*`）与旧导航/图例文案

结论：**可接受**，与仓库指引「AI 智能、分析页属于未落地能力」一致。

### 5.3 偏差一：API 35 用渠道列表替代三参 `getNotificationChannel`

`NotiDozeListener.kt:164-174` 使用 `getNotificationChannels(pkg, user)` 再按 `channelId` 过滤，而不是 `getNotificationChannel(pkg, user, channelId)`。

- 功能等价：都能拿到目标渠道的 `importance`
- 代价：每条通知多一次渠道列表查询（通常个位数渠道，开销可忽略）
- 失败兜底：异常时返回 `false`（按有声处理），不会误吞提示音

结论：**可接受**，建议后续在真机验证渠道较多应用（如微信）时的耗时。

### 5.4 偏差二：文案键 442 → 380

结论：**可接受**，理由见 5.1/5.2；构建资源链接无报错，说明无悬空引用。

## 6. 失败项

### F1（阻断）补丁缺少 Gradle Wrapper JAR，`./gradlew` 在干净环境不可用

- 复现：
  1. 干净 `4670ea7` 工作区应用补丁
  2. 执行 `./gradlew --version` 或 `./gradlew :app:testDebugUnitTest`
- 期望：输出 Gradle 版本 / 正常构建
- 实际：`错误: 找不到或无法加载主类 org.gradle.wrapper.GradleWrapperMain`
- 定位：`gradle/wrapper/` 仅有 `gradle-wrapper.properties`，缺 `gradle-wrapper.jar`
- 影响面：
  - `README.md:13` 声称「仓库自带 Wrapper 8.11.1，直接使用 `./gradlew` 即可」——与实际不符
  - `.github/workflows/ci.yml:34,37` 两步均调用 `./gradlew`——CI 首次运行必然失败
  - 新开发者按 README 操作会在第一步卡住
- 建议修复（供研发，不在本次验证内实施）：将 `gradle-wrapper.jar`（43,504 B，Gradle 8.11.1 生成）纳入补丁/提交，或改为文档明确要求本地 Gradle 8.9+。注意 `.gitignore` 未忽略该 JAR。

## 7. 缺陷与风险（非阻断）

| ID | 级别 | 描述 | 位置 | 建议 |
|---|---|---|---|---|
| D1 | 低 | 逐条叫醒模式下的**分组摘要**没有 `contentIntent`，点击摘要无响应（汇总样式摘要已有） | `ReleaseManager.kt:356-364` | 补 `setContentIntent(defaultOpenIntent(context))` |
| R1 | 中 | 11→12 迁移只有编译期保证，无仪器测试；移除 destructive fallback 后，**直接跨越 11 以前的旧库**升级会在打开时抛 `IllegalStateException`（先装 3.4.3 再升级则正常） | `AppContainer.kt:14-20` | 增加 `MigrationTestHelper` 仪器测试；真机覆盖 3.4.3→本版 |
| R2 | 中 | 汇总叫醒模式（`releaseStyle=1`）会把「规则静音 / 原渠道静音」条目并入同一条摘要，只要同批存在有声条目，摘要就走有声渠道，静音条目可能发声 | `ReleaseManager.kt:368-392` | 产品确认；可考虑按静音分组拆分摘要 |
| R3 | 中 | 启动补偿只在 `MainActivity` 的 `LaunchedEffect` 调用；经桌面小部件/磁贴冷启动进程时不会执行 `onTrigger`，逾期通知可能滞留到下次闹钟/新通知/打开首页 | `MainActivity.kt:36-42`；`NotiDozeApp.kt` | 在 `Application.onCreate` 增加轻量补偿 |
| R4 | 中 | `requestRebind` 在 IO 协程中调用，官方建议主线程调用；部分 ROM 可能无效 | `NotiDozeListener.kt:62-74` | 真机验证；必要时切主线程 |
| R5 | 中 | `isStillActive` 依赖 `activeNotifications`，部分 ROM 缓存滞后，撤销校验可能误判「已撤下」，通知仍留在栏中 | `NotiDozeListener.kt:197-228` | 真机覆盖分组/应用秒重发场景 |
| R6 | 低 | `originSilent` 每条通知全量查渠道列表；异常按有声处理（安全但可能把静音变有声，仅在查询失败时） | `NotiDozeListener.kt:164-174` | 观察性能与失败率 |
| R7 | 低 | 重连 5 次后放弃，系统长期不回调 `onListenerConnected` 时需用户手动重开权限 | `NotiDozeListener.kt:65-74` | 真机长时间断连验证 |
| R8 | 低 | 补丁含 94 行尾随空白（`gradlew.bat` 等），`git apply` 仅告警 | 补丁 | 提交前清理 |

## 8. 需真机回归重点

以下项目**无法在当前 CI 环境验证**，需 Android 8.0+ 真机/模拟器，手动授予通知使用权、精确闹钟、电池白名单：

1. **监听与重连**：授予/撤销通知使用权；`adb shell cmd notification` 断开监听，确认 1/2/4/8/16 s 退避后恢复拦截。
2. **拦截链路**：普通/分组/ongoing/不可清除/通话·闹钟·导航类通知；打盹、静音、清除、放行四种动作与历史状态一致。
3. **静音语义**：原渠道静音的会话（微信/QQ 静音）叫醒无声（`notidoze_release_silent_v2`）；规则静音走 `notidoze_mute`；有声通知走 `notidoze_release_v2`（默认提示音）。
4. **渠道升级**：从 3.4.3 覆盖安装，确认 `notidoze_release` 被删除、v2 渠道存在且声音为系统默认。
5. **防轰炸**：同一应用连续发 N 条，确认后续通知复用首个锚点、最终不超过 `now+2×window`；DB 中 `burst=1` 且状态为打盹。
6. **闹钟**：授权/未授权精确闹钟两种路径（`setExactAndAllowWhileIdle` / `setAndAllowWhileIdle`）；锁屏与 Doze 下到点；自检闹钟 2 s 触发。
7. **恢复**：重启、覆盖安装、改时间、改时区后闹钟重排；强杀进程后从桌面冷启动，逾期通知被叫醒。
8. **暂停**：首页与磁贴各暂停一次，确认已暂存通知立即叫醒、总闸自动开启、磁贴 ACTIVE/副标题正确；API 26–28 无副标题不崩溃。
9. **历史页**：4 个 tab、中英文搜索、全选/批量叫醒（仅打盹项）/删除、清空已放行与已叫醒、CSV 在 Excel 打开中文不乱码且逗号引号转义正确、导出前隐私弹窗。
10. **数据库升级**：从 3.4.3（v11）升级，规则与历史保留，`originSilent` 默认 0，打盹中记录可正常叫醒。
11. **权限降级**：关闭通知权限后到点不循环触发（标记已叫醒）；撤销精确闹钟后降级不崩溃；电池白名单/厂商自启动清单展示与跳转（小米/华为/荣耀/OPPO/vivo/三星/魅族）。
12. **API 覆盖**：26（Tile 无副标题）、29（副标题）、31（精确闹钟）、33（POST_NOTIFICATIONS）、35（渠道列表读取）。

## 9. 未覆盖项

- 无 `androidTest`/仪器测试：Room 迁移、监听服务、闹钟广播、Tile、Compose UI、CSV 落盘均无自动化。
- 27 个 JVM 用例只覆盖 4 个纯逻辑类（Grid、KeywordMatcher、BurstWindow、CsvExporter）；`RuleEngine`、`ReleaseManager`、DAO 查询、权限降级均未覆盖。
- 厂商 ROM 差异、Doze/省电策略、通知栏行为无法在 CI 复现。

## 10. 清理

共享盘补丁在报告生成后删除，删除前已确认 sha256 与大小均匹配：

```text
删除前：4e3629b65825faed2ab5bc0ef310aae789b66691fc288c4650a02639e15b557c  141573 bytes
删除后：目录 /trae/shared/agv2_623b483f99559bd4c4bb9735688b1836a5acebc2/notidoze-iter1/ 为空
```

工作区说明：为验证 `./gradlew` 流程，测试侧用本地 Gradle 8.9 生成了 `gradle/wrapper/gradle-wrapper.jar`（43,504 B，未提交、未纳入产品代码）；补丁修改仍以未提交状态保留在 `qa/iter1-regression` 分支工作区。

---

**证据索引**

- 单测结果：`app/build/test-results/testDebugUnitTest/TEST-*.xml`
- 构建产物：`app/build/outputs/apk/debug/app-debug.apk`
- 合并清单：`app/build/intermediates/merged_manifest/debug/processDebugMainManifest/AndroidManifest.xml`
- 本报告：`QA-第一版迭代回归验证.md`
