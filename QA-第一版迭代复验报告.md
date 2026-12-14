# NotiDoze 第一版迭代 · 最终复验报告

- 复验日期：2026-12-14
- 复验对象：`notidoze-first-iteration.patch`（194,004 B，sha256 `7282578cc125cc4c661b24d773c73d14f62cbd3441db63a85c9ce4f6d12a3fdb`）
- 校验结果：**大小与 sha256 均与开发提供值一致**
- 基线：`origin/main` = `4670ea7`；工作区分支 `qa/iter1-final`
- 原则：不修改产品代码，仅应用补丁、构建、测试与静态复核

## 1. 复验结论

**通过。** 上轮唯一阻断项（缺 Gradle Wrapper JAR）已修复，`./gradlew` 开箱可用；构建成功、27 个 JVM 单测全绿；三项指定修复全部落实；上轮 18 项需求静态核对无回退。

| 复核项 | 结论 |
|---|---|
| 补丁 sha256 / 大小 | 通过（194,004 B，`7282578c…12a3fdb`） |
| 干净基线 `git apply --check` / 应用 | 通过 |
| `./gradlew --version` | 通过，输出 Gradle 8.11.1，无 WrapperMain 报错 |
| `:app:assembleDebug` | 通过，APK 17,060,136 B |
| `:app:testDebugUnitTest` | **27/27 通过**（0 失败 / 0 错误 / 0 跳过） |
| 三项指定修复 | 3/3 通过 |
| 上轮 18 项需求 | 无回退 |
| 中英文案 | 380/380，键集完全一致 |

## 2. 补丁与环境

```text
$ sha256sum notidoze-first-iteration.patch
7282578cc125cc4c661b24d773c73d14f62cbd3441db63a85c9ce4f6d12a3fdb
$ stat -c %s notidoze-first-iteration.patch
194004
$ git apply --check <patch>
（无冲突）
$ git apply <patch>
（仅 94 行尾随空白告警，不影响内容）
```

环境：JDK 17.0.21.1、Android SDK Platform 35 / Build-Tools 35.0.0、Gradle Wrapper 8.11.1、AGP 8.7.3、Kotlin 2.0.21、KSP 2.0.21-1.0.28。

说明：上轮为验证生成的 `gradle/wrapper/gradle-wrapper.jar` 被本机全局 `*.jar` 忽略规则隐藏，`git clean -fd` 未清除，导致首次应用提示“已存在”；删除该测试残留后，在干净基线上 `git apply --check` 通过。这属于本机环境残留，不是补丁缺陷。

## 3. 构建与测试结果

```text
$ ./gradlew --version
Gradle 8.11.1

$ ./gradlew :app:assembleDebug :app:testDebugUnitTest --no-daemon --stacktrace
BUILD SUCCESSFUL in 30s
45 actionable tasks: 10 executed, 35 up-to-date
```

- APK：`app/build/outputs/apk/debug/app-debug.apk`，17,060,136 B（2026-12-14 12:24）
- 合并清单：`app/build/intermediates/merged_manifest/debug/processDebugMainManifest/AndroidManifest.xml`

| 测试类 | 用例 | 失败 | 错误 | 跳过 |
|---|---|---|---|---|
| `BurstWindowTest` | 6 | 0 | 0 | 0 |
| `CsvExporterTest` | 5 | 0 | 0 | 0 |
| `GridTest` | 6 | 0 | 0 | 0 |
| `KeywordMatcherTest` | 10 | 0 | 0 | 0 |
| **合计** | **27** | **0** | **0** | **0** |

## 4. 三项指定修复抽查

### 4.1 Wrapper JAR 存在且权限正确 —— 通过

| 检查项 | 实测 |
|---|---|
| 文件存在 | `gradle/wrapper/gradle-wrapper.jar`，43,583 B |
| 完整性 | `unzip -t` → `No errors detected`；含 `org/gradle/wrapper/GradleWrapperMain.class` |
| 启动脚本权限 | `gradlew` = `755`（可执行）；`gradlew.bat` = `644` |
| JAR 权限 | `644`（只读即可，JAR 不作为可执行文件运行，属正确权限） |
| 版本 | `gradle-wrapper.properties` → Gradle 8.11.1 |
| 防再次漏交付 | `.gitignore:15-16` 新增 `!gradle/wrapper/gradle-wrapper.jar`，覆盖全局 `*.jar` 忽略 |
| 实际运行 | `./gradlew --version` 正常输出 8.11.1，不再出现 `ClassNotFoundException` |

### 4.2 `postIndividually` 分组摘要已设 `contentIntent` —— 通过

`release/ReleaseManager.kt:356-366`：

```kotlin
if (items.size > 1) {
    val summary = NotificationCompat.Builder(context, summaryChannel(items))
        ...
        .setAutoCancel(true)
        // 分组摘要也要可点击，否则逐条模式点摘要没有任何响应
        .setContentIntent(defaultOpenIntent(context))   // 363-364
```

上轮 D1（逐条模式摘要点击无响应）已修复；合并摘要 `postDigestSummary` 的 `contentIntent` 仍在（387 行）。

### 4.3 小部件 / 磁贴已调用 `onTrigger` —— 通过

- `widget/NotiDozeWidgetProvider.kt:23-32`：`onUpdate` 内 `goAsync()` + IO 协程调用 `ReleaseManager.onTrigger(context)`，`onTrigger` 末尾统一刷新小部件（`WidgetUpdater.update` 仅 `updateAppWidget`，不会反向触发 `onUpdate`，无递归风险）。
- `tile/NotiDozeTileService.kt:27-37`：`onStartListening` 保留设置订阅，并新增 IO 协程调用 `ReleaseManager.onTrigger(applicationContext)`。
- 现有 `onTrigger` 调用点：`MainActivity:42`、`NotiDozeListener:58`、`ReleaseAlarmReceiver:466`、`BootReceiver:487`、Widget:28、Tile:35，冷启动路径已覆盖。

## 5. 上轮 18 项需求复核（无回退）

| # | 需求 | 复核位置 | 结论 |
|---|---|---|---|
| 1 | 无 `INTERNET` / `QUERY_ALL_PACKAGES` | 合并清单 `uses-permission` 列表；`QUERY_ALL_PACKAGES` 仅出现在注释 | 通过 |
| 2 | `allowBackup=false` | `AndroidManifest.xml:21`、合并清单 | 通过 |
| 3 | `<queries>` MAIN/LAUNCHER | `AndroidManifest.xml:11-17` | 通过 |
| 4 | Room 12 + `Migration(11,12)`，无 destructive fallback | `AppDatabase.kt:10,19`；`AppContainer.kt:19`；全仓无 `fallbackToDestructiveMigration` | 通过 |
| 5 | 叫醒渠道 v2 + 旧渠道删除 | `ReleaseManager.kt:36-41, 96-149` | 通过 |
| 6 | `originSilent` 采集与三路路由 | `NotiDozeListener.kt:99, 164-174`；`ReleaseManager.kt:318-320` | 通过 |
| 7 | 摘要 `contentIntent` | `ReleaseManager.kt:364`（分组）、`387`（合并） | 通过（本轮修复 D1） |
| 8 | 防轰炸锚点复用 + 2×窗口钳制 | `BurstWindow.kt:14-22`；`RuleEngine.kt:184-195`；`Daos.kt:112-120`；单测 6 条 | 通过 |
| 9 | `applySession` 暂停即叫醒、首页/磁贴统一 | `ReleaseManager.kt:208-224`；`HomeScreen.kt:433-441, 496`；`NotiDozeTileService.kt:53-55` | 通过 |
| 10 | 历史 tab / 搜索 / 批量叫醒删除 / CSV / 隐私提示 | `HistoryScreen.kt:78-81, 95-120, 122-187, 312-342, 565-597` | 通过 |
| 11 | Tile API 29 守卫 | `NotiDozeTileService.kt:72` | 通过 |
| 12 | RankingMap importance | `NotiDozeListener.kt:101-103, 177-190`；`RuleEngine.kt:225` | 通过 |
| 13 | 规则缓存失效 | `RuleEngine.kt:75-87`；`RulesScreen.kt:96-104`；`MessagesScreen.kt:585` | 通过 |
| 14 | seed 事务幂等 | `AppContainer.kt:48-142`（`withTransaction` + 双重标记检查） | 通过 |
| 15 | purge 排除打盹中 | `Daos.kt:141-143`（`status IN (1,2)`） | 通过 |
| 16 | 重连退避 | `NotiDozeListener.kt:49-75`（1/2/4/8/16 s，上限 5 次） | 通过 |
| 17 | 启动 `onTrigger` | Activity / 监听重连 / 闹钟 / 开机 / 小部件 / 磁贴 | 通过（上轮 R3 已补） |
| 18 | 静音状态语义 | `NotiDozeListener.kt:122-131, 156-159`；`ReleaseManager.kt:318-320` | 通过 |

中英文案：`values/strings.xml` 380 个 `<string>`，`values-en/strings.xml` 380 个，`comm -3` 无差异；上轮两处偏差（API 35 渠道列表替代三参 `getNotificationChannel`、442→380 收敛）结论不变，均**可接受**。

## 6. 剩余风险（非阻断）

| ID | 级别 | 描述 | 状态 |
|---|---|---|---|
| R1 | 中 | 11→12 迁移仍只有编译期保证，无仪器测试；跨 11 以前旧库直接升级会崩（先装 3.4.3 正常） | 未变化，需真机 |
| R2 | 中 | 汇总叫醒模式会把规则静音 / 原渠道静音条目并入有声摘要 | 未变化，需产品确认 |
| R4 | 中 | `requestRebind` 在 IO 线程调用（官方建议主线程） | 未变化，需 ROM 实测 |
| R5 | 中 | `activeNotifications` 缓存滞后可能误判撤销成功 | 未变化，需真机 |
| R7 | 低 | 重连 5 次后放弃，长期断连需手动恢复 | 未变化 |
| R9 | 低 | 小部件 `onUpdate` 完全依赖 `onTrigger` 刷新；若 `onTrigger` 异常，小部件不会本地渲染 | 本轮新增调用方式带来的观察项 |

## 7. 仍需真机验证项

1. 通知使用权授予/撤销 + 监听断开后的 1/2/4/8/16 s 重连。
2. 拦截四动作：打盹、静音、清除、放行；分组/ongoing/不可清除/通话类通知。
3. `originSilent`：微信/QQ 静音会话叫醒无声；规则静音走 `notidoze_mute`；有声走 `notidoze_release_v2`。
4. 渠道升级：3.4.3 覆盖安装后旧 `notidoze_release` 删除、v2 声音为系统默认。
5. 防轰炸：连发阈值、锚点复用、2×窗口钳制、DB `burst=1`。
6. 闹钟：精确闹钟授权/未授权两条路径、锁屏/Doze、自检闹钟。
7. 恢复：重启、覆盖安装、改时间/时区；强杀后从桌面/小部件/磁贴冷启动。
8. 暂停：首页与磁贴立即叫醒、总闸自动开启、API 26–28 磁贴无副标题不崩。
9. 历史：4 tab、中英文搜索、批量叫醒/删除、清空、CSV Excel 中文与转义、隐私弹窗。
10. DB 升级：3.4.3（v11）→ 本版，规则/历史保留，`originSilent` 默认 0。
11. 权限降级：关闭通知权限不循环触发；撤销精确闹钟；厂商自启动清单与跳转。
12. API 26 / 29 / 31 / 33 / 35 覆盖。

## 8. 清理

共享盘 patch 已在本复验结束后删除，删除前复核 sha256 与大小，删除后目录已确认为空：

```text
删除前：7282578cc125cc4c661b24d773c73d14f62cbd3441db63a85c9ce4f6d12a3fdb  194004 bytes
删除后：/trae/shared/agv2_623b483f99559bd4c4bb9735688b1836a5acebc2/notidoze-iter1/ 为空
```

---

**证据索引**

- 单测结果：`app/build/test-results/testDebugUnitTest/TEST-*.xml`
- APK：`app/build/outputs/apk/debug/app-debug.apk`
- 合并清单：`app/build/intermediates/merged_manifest/debug/processDebugMainManifest/AndroidManifest.xml`
- 首轮报告：`QA-第一版迭代回归验证.md`
- 本报告：`QA-第一版迭代复验报告.md`
