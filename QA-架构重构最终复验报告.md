# NotiDoze 架构重构收口 · 最终复验报告

- 复验日期：2026-12-14
- 复验对象：`notidoze-architecture-refactor.patch`（收口版）
- 开发提供值：513,058 B，sha256 `bb781865eee651b2752c9e6cf20d01ecf13c8657b8c29525cc04a3a1dcfbdf57`
- 实测值：**513,058 B，sha256 完全一致**
- 基线：`origin/main` = `4670ea7`；工作区分支 `qa/final`（补丁已应用、未提交）
- 原则：不修改产品代码，仅应用补丁、构建、测试、lint 与静态核对

## 1. 最终结论

**收口通过。** 5 项收口内容全部落实，构建成功，**60/60 单测通过（含 11→12→13 迁移测试 2 条）**，上一轮全量回归结论（分层、纯函数、端口、状态机、18 项需求、10 项 UI、文案键集）无回退。

| 维度 | 结果 | 判定 |
|---|---|---|
| sha256 / 大小 | 513,058 B，`bb781865…df57` | **已验证** |
| 干净基线 `git apply --check` / 应用 | 无冲突，80 文件 +6960/−1606 | **已验证** |
| `./gradlew --version` | Gradle 8.11.1 / JVM 17.0.21.1 | **已验证** |
| `:app:assembleDebug` | 成功，APK **17,194,146 B** | **已验证** |
| `:app:testDebugUnitTest --rerun-tasks` | **60/60 通过**（0 失败 / 0 错误 / 0 跳过），与预期 60 一致 | **已验证** |
| 收口项 1：patch 内 `*.patch` 为 0 | `diff --git` 头 0 命中，工作区 0 个 `.patch` | **已验证** |
| 收口项 2：`SettingsPort` 端口化 | `application/port/Ports.kt:189`；application 0 处 `data.*` import | **已验证**（grep） |
| 收口项 3：`MigrationTest` | 11→13、12→13 两条用例均通过 | **已验证** |
| 收口项 4：命中规则显示「第 N 条」 | `ordinalOf()` + `detail_matched_rule_fmt` 已改 | 编译层面通过（展示需真机） |
| 收口项 5：两种摘要均 `setOnlyAlertOnce` | 逐条分组摘要 112 行、合并摘要 134 行 | 编译层面通过（响铃行为需真机） |
| `:app:lintDebug` | **失败**：3 errors / 148 warnings；全部为历史 `MissingPermission` | **已验证** |
| 中英文案 | **435/435**，键集一致，0 悬空引用 | **已验证** |

## 2. 补丁与环境

```text
$ sha256sum notidoze-architecture-refactor.patch
bb781865eee651b2752c9e6cf20d01ecf13c8657b8c29525cc04a3a1dcfbdf57
$ stat -c %s notidoze-architecture-refactor.patch
513058
$ git apply --check <patch>
（无输出，退出码 0）
$ git apply --whitespace=nowarn <patch>
（80 files changed, 6960 insertions(+), 1606 deletions(-)）
$ ./gradlew --version
Gradle 8.11.1
Launcher JVM: 17.0.21.1 (Eclipse Adoptium 17.0.21.1+2)
```

- 本轮沙箱 `/tmp/toolchain` 再次重置，验证前重装 JDK 17.0.21.1、Android SDK Platform 35 / Build-Tools 35.0.0。
- 补丁体积从上一轮 1,019,891 B 收敛到 513,058 B，`*.patch` 文件数为 **0**，上一轮 R4（仓库根目录被两份历史补丁污染）已消除。
- `gradlew`（755）与 `gradle/wrapper/gradle-wrapper.jar`（43,583 B，644）随补丁交付，`.gitignore` 保留 `!gradle/wrapper/gradle-wrapper.jar`。

## 3. 构建与单测

```text
$ ./gradlew :app:assembleDebug            # 通过
$ ./gradlew :app:testDebugUnitTest --rerun-tasks --no-daemon
BUILD SUCCESSFUL in 1m 24s
30 actionable tasks: 30 executed
```

APK：`app/build/outputs/apk/debug/app-debug.apk`，**17,194,146 B**。

| 测试类 | 用例 | 失败 | 错误 | 跳过 |
|---|---|---|---|---|
| `BurstWindowTest` | 6 | 0 | 0 | 0 |
| `CsvExporterTest` | 5 | 0 | 0 | 0 |
| `DecisionEngineTest` | 22 | 0 | 0 | 0 |
| `GridTest` | 6 | 0 | 0 | 0 |
| `KeywordMatcherTest` | 10 | 0 | 0 | 0 |
| **`MigrationTest`** | **2** | **0** | **0** | **0** |
| `SessionStateMachineTest` | 9 | 0 | 0 | 0 |
| **合计** | **60** | **0** | **0** | **0** |

合并清单复核：无 `android.permission.INTERNET`；`QUERY_ALL_PACKAGES` 仅在注释；`allowBackup="false"`；`<queries>` 仅 MAIN/LAUNCHER。

**环境说明（非代码问题）**：本沙箱访问 Maven Central 返回 429/连接拒绝，Robolectric 首次运行需下载 `android-all-instrumented`（本地缓存共约 347 MB）。通过在测试 JVM 注入代理（`JAVA_TOOL_OPTIONS`）并将 `robolectric.dependency.repo.url` 指向阿里云镜像后，60 条用例全部通过。CI 直连 Maven Central 不受此限制，但 Robolectric 首跑会明显变慢。

## 4. lintDebug

```text
Lint found 3 errors, 148 warnings. First failure:
AndroidWakeUpPresenter.kt:102 MissingPermission  nm.notify(n.id.toInt(), builder.build())
AndroidWakeUpPresenter.kt:115 MissingPermission  nm.notify(SUMMARY_NOTIFY_ID, summary.build())
AndroidWakeUpPresenter.kt:136 MissingPermission  nm.notify(SUMMARY_NOTIFY_ID, builder.build())
```

- 3 个 error 与上一轮同源（`present()` 外层已有 `try/catch SecurityException`，lint 不跨函数识别），行号因新增 `setOnlyAlertOnce` 注释由 102/113/134 变为 102/115/136。
- warning 分类与数量同上一轮：`UnusedResources` 124、`PluralsCandidate` 18、`InlinedApi` 1、`ObsoleteSdkInt` 1、`DataExtractionRules` 1、`BatteryLife` 1，另有 `ComposableNaming` / `MutableCollectionMutableState` 各 1；**新增 domain/application/data 代码无任何 lint 警告**。
- CI 仍只跑 test + assemble，lint 为红但不阻断流水线。

## 5. 本轮收口项核对

### 5.1 patch 内 `*.patch` 文件为 0 —— 已验证

```text
$ grep -E "^diff --git" <patch> | grep -c "\.patch"
0
$ ls *.patch
（工作区无 .patch 文件）
```

上一轮带入仓库的两份历史补丁已从交付物中移除。

### 5.2 `SettingsPort` 位于 application/port，application 不再依赖 data —— 已验证

| 检查 | 结果 |
|---|---|
| 端口定义 | `application/port/Ports.kt:189` `interface SettingsPort`（`settings: Flow<AppSettings>`、`current()`、`setMasterEnabled()`、`setSession()`、`clearSession()`） |
| 实现位置 | `data/SettingsRepository.kt:27` `class SettingsRepository(...) : SettingsPort` |
| application 引用 | `WakeUpCoordinator.kt:27`、`SessionCoordinator.kt:21`、`HandleIncomingNotification.kt:21` 均注入 `SettingsPort` |
| 直接 import 检查 | `application/` 下 `com.notidoze.app.data` import 数为 **0** |
| 平台实现 | `AndroidWakeUpPresenter.kt:25` 也改为 `SettingsPort` |

说明：`application/` 仍通过 `util.DecisionLog` 间接引用 `data.ACTION_*` 常量（util→data），application 自身对 data 无直接依赖，不影响本条判定。

### 5.3 `MigrationTest` 覆盖 11→12→13 且通过 —— 已验证

`app/src/test/java/com/notidoze/app/MigrationTest.kt`（Robolectric，`@Config(sdk=[33])`）：

| 用例 | 构造 | 断言 | 结果 |
|---|---|---|---|
| `migrate11To13_keepsHistoryAndDetailFields` | 手工建 v11 库 + 1 条通知 + 1 条规则 | 打开后 version=13；历史字段保留；`originSilent=0`、`matchedRuleId=0`；规则保留 | **通过** |
| `migrate12To13_preservesOriginSilentAndReason` | 手工建 v12 库，`originSilent=1` | version=13；`originSilent` 原样为 1；`matchedRuleId=0`；`releaseAt` 保留 | **通过** |

构建侧同步补充：`testOptions.unitTests.isIncludeAndroidResources = true`、`robolectric:4.14.1`、`androidx.test:core:1.6.1`。上一轮 R3（迁移只有编译期保证）已由用例覆盖，真机跨版本升级仍需回归。

### 5.4 命中规则显示「第 N 条」而非 DB id —— 编译层面通过

| 位置 | 实现 |
|---|---|
| 端口 | `Ports.kt:88-89` `suspend fun ordinalOf(id): Int`（注释明确「避免暴露数据库 id」） |
| 实现 | `RoomRuleRepository.kt:39-43`：按 `dao.all()` 顺序（`createdAt, id`，与规则列表一致）返回 1 起序号；id≤0 或规则已删返回 0 |
| UI | `Common.kt:135-146` `rememberMatchedRuleOrdinal()`；`HistoryScreen.kt:762-769`、`MessagesScreen.kt:336-341` 仅在序号 >0 时展示 |
| 文案 | 中：`命中规则：第 %1$d 条`；英：`Matched rule: #%1$d in the list` |

观察（低）：应用默认行为（appDefault）不参与规则列表，`ordinalOf` 返回 0，详情不显示序号行（也不暴露 id），原因行仍显示「规则·应用默认」；行为可接受。

### 5.5 逐条分组摘要与摘要模式均 `setOnlyAlertOnce` —— 编译层面通过

`release/AndroidWakeUpPresenter.kt`：

```kotlin
// 逐条模式分组摘要（112 行）
.setGroupSummary(true)
.setAutoCancel(true)
.setOnlyAlertOnce(true)
.setContentIntent(defaultOpenIntent())

// 合并摘要（134 行）
.setStyle(style)
.setAutoCancel(true)
.setOnlyAlertOnce(true)
.setContentIntent(defaultOpenIntent())
```

两者均使用固定 `SUMMARY_NOTIFY_ID`，多批叫醒不会二次响铃（上一轮 R7 已消除）。

## 6. 上一轮全量回归结论复核（无回退）

| 维度 | 复核结果 | 证据 |
|---|---|---|
| 分层存在 | 通过 | `domain/ application/ data/ platform/ ui/` 目录齐全 |
| `RuleEngine` 仅门面 | 通过 | `rules/RuleEngine.kt:12-19` 只转发 `DecisionPort` |
| 纯函数决策 | 通过 | domain/application 中 `^import android` 命中数 **0**；`DecisionEngineTest` 22 条可脱离 Android 运行 |
| 端口/门面 | 通过 | `Ports.kt` 12 个端口/快照（新增 `SettingsPort`）；`ReleaseManager` 仅转发；队列/发布/闹钟/渠道/展示实现分离 |
| 状态机 effects | 通过 | `SessionStateMachine.kt` 定义 6 类 `SessionEffect`，`SessionCoordinator` 执行；`SessionStateMachineTest` 9 条通过 |
| UI 无 DAO 直连 | 通过 | `ui/ widget/ tile/` 中 `digestDao|ruleDao` 命中 **0** |
| Room 13 + 迁移 | 通过 | `AppDatabase.kt:10` version 13、`MIGRATION_11_12`、`MIGRATION_12_13`；`fallbackToDestructiveMigration` 命中 0 |
| 18 项功能需求 | 无回退 | 清单（INTERNET/QUERY_ALL_PACKAGES/allowBackup）、渠道 v2 + 旧渠道删除、originSilent 路由、摘要 contentIntent、防轰炸锚点、applySession 首页/磁贴统一、历史 tab/搜索/CSV/隐私、Tile API29 守卫、RankingMap importance、规则缓存失效、seed 幂等、purge 排除打盹中、重连退避、6 处 `onTrigger`、静音终态语义均保留 |
| 10 项 UI 改造 | 无回退 | 首页顺序（权限清单 410→模式卡 421→打盹中 458→…→高级 996）、历史 stickyHeader/BottomAppBar/长按多选/无假 MoreVert、规则 Radio/Chip/日历阻断/重排动画、设置权限分级 + 统一电池入口、小部件模式行/0 条隐藏/磁贴 label、诊断 reasonLabel/stateDescription/dot 均在位 |
| 中英文案 | 通过 | 435/435，键集无差异，Kotlin/XML 引用 0 缺失 |

## 7. 失败项、风险与需真机

### 失败项

| ID | 项 | 说明 |
|---|---|---|
| F1 | `:app:lintDebug` | 3 个历史 `MissingPermission`（`AndroidWakeUpPresenter.kt:102/115/136`）。非本轮新增问题，CI 不跑 lint，不阻断流水线。 |

除 F1 外，收口项与回归核对**未发现失败项**。

### 风险 / 观察

| ID | 级别 | 描述 |
|---|---|---|
| R1 | 中 | 无 Compose UI/仪器测试；视觉、交互、无障碍仍只能静态核对 |
| R2 | 中 | `MigrationTest` 为 Robolectric 级验证，未在真机/模拟器执行真实 SQLite 升级；跨 v11 之前旧库仍不支持 |
| R3 | 中 | `application/` 经 `util.DecisionLog` 间接依赖 `data.ACTION_*` 常量，分层未绝对纯净（application 直接 import data 为 0） |
| R4 | 低 | `UnusedResources` 124 条；3 个新增文案仍未引用（`diag_copy_failed`、`perm_autostart`、`perm_vendor_unknown`） |
| R5 | 低 | Robolectric 首跑需下载两份 `android-all-instrumented`（约 347 MB），CI 首次构建明显变慢且依赖外网 |
| R6 | 低 | appDefault 规则命中时详情不显示规则序号（仅显示原因），可接受但信息略少 |
| R7 | 低 | 规则若只设「全天」而无条件会匹配全部通知，依赖保存前空条件确认 |
| R8 | 低 | 逐条模式分组摘要与合并摘要共用固定 id，同一时间窗内只有一条摘要可保留（符合设计，但历史摘要会被覆盖） |

### 仍需真机验证

1. **权限绑定**：通知使用权授予/撤销、监听断开后 1/2/4/8/16 s 重连。
2. **精确闹钟降级**：Android 12+ 未授权时走 `setAndAllowWhileIdle`，到点偏差与自检闹钟。
3. **OEM 限制**：小米/华为/OPPO 自启动、后台限制、电池白名单跳转（首页与设置入口一致）。
4. **数据库升级**：真机安装 v11 / v12 → 覆盖本版，验证历史与规则保留、新增列默认 0、详情序号展示。
5. **小部件/磁贴**：冷启动 `onTrigger`、0 条隐藏按钮、深浅色、API 26–28 无 subtitle。
6. **TalkBack**：规则行播报、诊断 `stateDescription`、首页打盹行自定义动作。
7. **会话语义**：暂停立即叫醒、暂停中新通知不入队、专注延长重锚、总闸自动开启提示。
8. **叫醒与摘要**：静音终态、`originSilent` 无声还原、逐条分组摘要与合并摘要均只响一次。
9. **历史**：撤回记录在「全部」可见、4 tab、搜索、批量叫醒/删除、CSV 中文与转义、隐私弹窗。
10. **防轰炸**：阈值、锚点复用、2×窗口钳制、DB `burst=1`。

## 8. 清理

复验结束后已删除共享盘上的本轮补丁（删除前复核 sha256 与大小一致）：

```text
删除前：bb781865eee651b2752c9e6cf20d01ecf13c8657b8c29525cc04a3a1dcfbdf57  513058 bytes
删除后：notidoze-architecture-refactor.patch 已不存在
```

同目录的 `notidoze-first-iteration.patch` 不属于本轮验证对象，未删除。

---

**证据索引**

- 单测结果：`app/build/test-results/testDebugUnitTest/TEST-*.xml`（7 个类，60 条）
- APK：`app/build/outputs/apk/debug/app-debug.apk`（17,194,146 B）
- lint 报告：`app/build/reports/lint-results-debug.txt`
- 合并清单：`app/build/intermediates/merged_manifest/debug/processDebugMainManifest/AndroidManifest.xml`
- 历史报告：`QA-第一版迭代回归验证.md`、`QA-第一版迭代复验报告.md`、`QA-UI迭代专项回归报告.md`、`QA-架构重构全量回归报告.md`
