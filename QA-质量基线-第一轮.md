# NotiDoze 第一轮质量基线

- 仓库：`https://github.com/enneaa/NotiDoze`（main）
- 版本：3.4.3 / versionCode 34，基线提交 `4670ea7`
- 范围：只做测试盘点、现有单测执行、回归清单与测试建议；**未修改产品代码**
- 环境：JDK 17.0.21.1、Gradle 8.9、Android SDK Platform 35、Build-Tools 35.0.0、AGP 8.7.3、Kotlin 2.0.21、JUnit4、时区 Asia/Shanghai
- 设备：当前环境**没有 Android 真机/模拟器**，所有运行时链路只能给出真机清单，不能在本轮判定通过

## 0. 结论摘要

| 项目 | 结论 |
|---|---|
| 现有 JVM 单测 | **已验证通过**：16 个测试方法 × debug/release 两个变体 = 32 次执行，0 失败、0 错误、0 跳过 |
| 全量编译 | **编译层面通过**：debug/release 的 Kotlin、Java、KSP、资源、Manifest 合并均成功；仅 2 条 `Notification.priority` 弃用警告 |
| Debug 打包 | **编译层面通过**：`assembleDebug` 成功，产出 17 MB APK |
| 核心链路 | **未验证**：通知监听、规则优先级、闹钟、开机恢复、权限降级均无自动化，且本轮无设备 |
| 静态审查 | 发现 1 个 P0 + 4 个 P1 风险，需要优先在真机确认：快捷磁贴 API 兼容、内置兜底规则排序、升级清库、时间变更无恢复、精确闹钟自检异常 |

> 结论口径：**「已验证通过」只代表纯 JVM 逻辑与构建；不代表通知拦截、规则引擎、闹钟和权限链路可用。**

---

## 1. 现有测试与可测试性盘点

### 1.1 现有测试清单

| 测试类 | 用例数 | 覆盖内容 | 运行层级 |
|---|---:|---|---|
| `GridTest` | 6 | `nextGridPoint` 向上取整、严格晚于当前；`inWindow` 同日/跨午夜；`atTimeOfDay` 今天/明天 | 纯 JVM |
| `KeywordMatcherTest` | 10 | 分隔符解析、空关键字、普通关键字、标题/正文/大文本范围、正则、非法正则降级、空匹配域 | 纯 JVM |

现有测试文件：

- [GridTest.kt](file:///workspace/NotiDoze-52t9nd47/app/src/test/java/com/notidoze/app/GridTest.kt)
- [KeywordMatcherTest.kt](file:///workspace/NotiDoze-52t9nd47/app/src/test/java/com/notidoze/app/KeywordMatcherTest.kt)

### 1.2 纯 JVM 可测 vs 必须真机

| 分类 | 模块/类 | 说明 |
|---|---|---|
| **纯 JVM 可直接测** | [Grid.kt](file:///workspace/NotiDoze-52t9nd47/app/src/main/java/com/notidoze/app/util/Grid.kt) | 只依赖 `java.util.Calendar`，无 Android API |
| **纯 JVM 可直接测** | [KeywordMatcher.kt](file:///workspace/NotiDoze-52t9nd47/app/src/main/java/com/notidoze/app/util/KeywordMatcher.kt) | 纯 Kotlin 字符串/正则逻辑 |
| **纯 JVM 可直接测** | [DecisionLog.kt](file:///workspace/NotiDoze-52t9nd47/app/src/main/java/com/notidoze/app/util/DecisionLog.kt) | 无 Android import，仅环形缓冲与动作常量，可测容量/顺序/清空 |
| **JVM + Robolectric 可测（当前未接入）** | `DigestDao` / `RuleDao` | 需要内存 Room；可测 `record` 状态机、排序、`due/nextReleaseAt/snooze/markReleased/markCancelled` |
| **JVM + Robolectric 可测（当前未接入）** | [RuleEngine.kt](file:///workspace/NotiDoze-52t9nd47/app/src/main/java/com/notidoze/app/rules/RuleEngine.kt) | 依赖 `StatusBarNotification`、`Context`、Room DAO、系统服务；需 fake Context/DAO 或抽出纯决策核心 |
| **JVM + Robolectric 可测（当前未接入）** | [ReleaseManager.kt](file:///workspace/NotiDoze-52t9nd47/app/src/main/java/com/notidoze/app/release/ReleaseManager.kt) | 可用 ShadowAlarmManager/ShadowNotificationManager 验证调度与释放；真实 Doze/开机仍须真机 |
| **必须真机/仪器测试** | `NotiDozeListener` | 系统绑定、`onNotificationPosted/Removed`、`cancelNotification`、分组摘要、ROM 取消行为 |
| **必须真机/仪器测试** | 通知权限/精确闹钟/电池白名单/日历权限 | 系统授权、Doze、厂商 ROM 行为 |
| **必须真机/仪器测试** | 桌面小部件、快捷磁贴、Compose 界面 | RemoteViews、TileService、系统 UI 与生命周期 |
| **必须真机/仪器测试** | 开机、时间/时区变更、监听服务重连 | 系统广播与 AlarmManager 真实行为 |
| **需要设备或 Robolectric** | `CalendarChecker`、`AppUtils`、`SettingsRepository` | ContentResolver/PackageManager/DataStore 文件 I/O |

### 1.3 当前可测试性障碍

1. `RuleEngine` 直接 `new` 系统服务并调用静态 `CalendarChecker`，私有分层方法无法从测试注入系统状态；`evaluate` 入参是 Android 的 `StatusBarNotification`。
2. `ReleaseManager` 是 object，直接操作 `AlarmManager`、`NotificationManagerCompat`、Room，副作用无法隔离。
3. 测试依赖只有 `junit:junit:4.13.2`，没有 Robolectric、`room-testing`、Compose UI Test、Espresso。
4. 仓库没有 `gradlew`/`gradle/wrapper`，也没有 CI，测试只能在本地手工搭环境后运行。
5. Room 使用 `fallbackToDestructiveMigration()`，且 `exportSchema=false`，DAO 与升级行为完全没有测试保护。

---

## 2. 现有单元测试实际运行结果

### 2.1 环境说明

仓库本身缺 JDK、Android SDK 和 Gradle Wrapper。本轮在**仓库外**临时安装并使用了：

- Temurin JDK 17.0.21.1
- Gradle 8.9
- Android SDK Platform 35 + Build-Tools 35.0.0（AGP 额外自动安装了 Build-Tools 34.0.0）
- 通过 `ANDROID_HOME` 指向临时 SDK；没有创建 `local.properties`，没有改动仓库文件

依赖仓库为项目已配置的阿里云镜像 + Google/MavenCentral。首次运行时 Gradle JVM 不会继承 shell 的 `http_proxy`，依赖解析卡住；改用 JVM 代理参数后正常。

执行命令：

```bash
JAVA_HOME=<jdk17> ANDROID_HOME=<sdk35> gradle --no-daemon test
JAVA_HOME=<jdk17> ANDROID_HOME=<sdk35> gradle --no-daemon assembleDebug
```

### 2.2 实际结果

| 任务 | 结果 | 耗时 | 明细 |
|---|---|---:|---|
| `gradle test`（debug + release） | **BUILD SUCCESSFUL** | 41 s | 16 个测试 × 2 变体 = 32 次执行；0 失败 / 0 错误 / 0 跳过 |
| `testDebugUnitTest` 首次 | **BUILD SUCCESSFUL** | 2 m 03 s | Grid 6 + KeywordMatcher 10 全部通过 |
| `assembleDebug` | **BUILD SUCCESSFUL** | 1 m 25 s | 产出 17 MB debug APK |
| 编译警告 | 2 条 | — | [RuleEngine.kt#L216](file:///workspace/NotiDoze-52t9nd47/app/src/main/java/com/notidoze/app/rules/RuleEngine.kt#L216) 使用已弃用的 `Notification.priority` |

测试证据：

- [Debug 测试结果](file:///workspace/NotiDoze-52t9nd47/app/build/test-results/testDebugUnitTest)
- [Release 测试结果](file:///workspace/NotiDoze-52t9nd47/app/build/test-results/testReleaseUnitTest)
- [HTML 测试报告](file:///workspace/NotiDoze-52t9nd47/app/build/reports/tests/testDebugUnitTest/index.html)
- [Debug APK](computer:///workspace/NotiDoze-52t9nd47/app/build/outputs/apk/debug/app-debug.apk)

### 2.3 结果分类

| 结论 | 内容 |
|---|---|
| **已验证通过** | `Grid` 的 6 个用例、`KeywordMatcher` 的 10 个用例，在 debug/release 两个变体均通过 |
| **编译层面通过** | 全量 Kotlin/Java/KSP 编译、资源处理、Manifest 合并、debug D8/打包成功；未运行 lint，未运行 release R8 混淆打包 |
| **无法在当前环境验证** | 通知监听、规则引擎运行时行为、闹钟与 Doze、开机/时间变更、权限撤销、小部件/磁贴、厂商 ROM 差异、升级迁移 |
| **未覆盖** | 无仪器测试、无 Compose UI 测试、无性能/耗电/长稳测试、无备份恢复与隐私测试 |

### 2.4 现有测试的盲区

- `Grid`：未覆盖 1/60/120 分钟间隔、整点边界、秒级余数、跨午夜网格点、夏令时/非中国时区；`atTimeOfDay` 的“明天”用例只断言 `> now`，没有断言具体日期。
- `KeywordMatcher`：覆盖已较好，但未覆盖仅大文本命中、换行文本、Unicode 大小写、正则逗号保留的边界组合。
- 规则引擎、DAO、释放调度、权限降级：**0 自动化**。

---

## 3. 第一轮真机回归验证清单

### 3.1 前置条件

- 设备：至少覆盖 Android 8.0/8.1（API 26/27）、Android 9（28）、Android 12（31）、Android 13（33）、Android 14/15（34/35）。
- 安装 Debug APK，并手动授予：
  - 通知使用权（Notification access）
  - `POST_NOTIFICATIONS`（Android 13+）
  - 精确闹钟（Android 12+；未授予时记录降级行为）
  - 忽略电池优化（至少主测机）
  - `READ_CALENDAR`（仅日历用例）
- 关闭系统省电/后台限制；记录厂商、ROM 版本、是否开启自启动。
- 准备一个“测试通知 App”，能设置：包名、标题/正文/大文本、`category`、`priority`、`ongoing`、`clearable`、点击意图，并能定时重发/更新同 key 通知。仅靠 `adb shell cmd notification post` 无法覆盖全部字段。
- 证据采集：
  - App 内：打盹中的消息、历史详情的原因码、状态徽标、诊断页（权限/闹钟/最近 50 条判定）
  - `adb shell dumpsys notification --noredact` 查看通知是否仍在、渠道、分组
  - `adb shell dumpsys alarm` 查看 `com.notidoze.app` 的 alarm 目标时间
  - Debug 包可用 `adb exec-out run-as com.notidoze.app cat databases/notidoze.db > notidoze.db`，再用 sqlite 查 `notifications` / `rules`
  - 声音/振动用录屏或人工确认
- 判定记号：`PASS` / `FAIL` / `BLOCKED`（环境不满足）；每个用例记录实际值、截图/日志、复现步骤。

### 3.2 A. 通知拦截与动作

| ID | 场景 | 操作步骤 | 期望判定标准（按当前实现/产品语义） | 证据 |
|---|---|---|---|---|
| A1 | 默认打盹 | 无任何规则；测试 App 发普通通知 | 原通知从通知栏消失；首页出现打盹项；历史 `status=0`，原因 `nap_grid`；`releaseAt` 为下一个网格点；占位通知显示条数与时间；`dumpsys alarm` 有目标时间 | 历史详情、dumpsys |
| A2 | 总闸关闭 | 关闭“打盹总闸”；发通知 | 通知原样保留；历史 `status=1`，原因 `master_off`；不产生新闹钟/占位 | 历史、通知栏 |
| A3 | 暂停会话 | 设置暂停 30/60 分钟；发通知 | 通知保留；原因 `paused`；会话到期后再发 → 恢复打盹 | 历史、时间 |
| A4 | 专注会话 | 设置专注 30/60 分钟；发通知 | 通知被撤下；原因 `focus`；`releaseAt = sessionUntil`（不是网格点）；到期后恢复默认打盹 | 历史 `releaseAt` |
| A5 | 自身应用通知 | 触发占位通知/已叫醒通知（均来自 `com.notidoze.app`） | 监听服务不记录自身包；不产生重复历史/循环打盹 | 历史、dumpsys |
| A6 | 常驻/不可清除/免拦截分类 | 发 `ongoing=true`、`clearable=false`，以及 `CATEGORY_CALL/ALARM/EVENT/REMINDER/NAVIGATION` 通知 | 通知保留；历史 `status=1`，原因 `system`；不撤下 | 历史、dumpsys |
| A7 | 静音动作 | 规则动作设为“静音”；发通知 | 原通知先消失，随后以无声渠道重发；无声音/振动；历史 `muted=true`、`status=2`；叫醒通知不显示“再打盹/忽略”快捷按钮 | 录屏、历史、通知渠道 |
| A8 | 消除动作 | 规则动作设为“消除”；发通知 | 通知消失且不重发；历史 `status=3`、原因 `discard`、徽标“已消除” | 历史、通知栏 |
| A9 | 撤下失败补偿 | 用会立即重发/分组摘要的通知源，触发撤下失败 | 原通知仍在；历史改判 `status=1`、原因 `cancel_failed`；诊断页出现 `cancel_failed`；不反复空转 | 历史、诊断、dumpsys |
| A10 | 同 key 更新 | 先发通知触发打盹，再更新同一 `key` 的通知 | 历史只有一条打盹记录，标题/正文/`releaseAt` 更新；不新增重复行；只保留一个闹钟 | sqlite、历史 |
| A11 | 多条叫醒样式 | 暂存 3 条以上；分别用逐条还原/合并摘要叫醒 | 逐条：每条独立通知 + 分组摘要，带“再打盹 10 分钟/忽略”；合并：一条 Inbox 摘要，超过 8 条显示“还有 N 条”；历史均 `status=2` | 通知栏、历史 |
| A12 | 手动叫醒/再打盹/忽略 | 首页与已叫醒通知上分别操作 | 叫醒：立即重发并标记 `released`；再打盹：撤掉代发通知，回到 `napping`，新 `releaseAt=+10min`；忽略：撤掉代发并标记 `cancelled` | 历史、dumpsys |
| A13 | 占位通知开关 | 开关“打盹期间保留占位通知”；分别在有条目/暂停/无条目时观察 | 开启且有打盹或暂停时显示；关闭时立即消失；无打盹且非暂停时不显示 | 通知栏 |
| A14 | 小部件/磁贴 | 添加小部件；添加快捷磁贴并点击 | 小部件显示条数与下次叫醒；点“全部叫醒”释放队列；磁贴暂停 1 小时并立即释放已暂存项，再点恢复。**重点在 API 26–28 观察磁贴是否崩溃**（见 5.1） | 录屏、logcat |

### 3.3 B. 规则优先级与条件

| ID | 场景 | 操作步骤 | 期望判定标准 | 证据 |
|---|---|---|---|---|
| B1 | 分层优先级 | 同时开启专注会话和一条“放行”自定义规则；再关闭总闸 | 顺序必须是 L0 总闸 > L1 专注/暂停 > L2 规则 > L3 兜底；总闸关闭时应放行，不能被打盹 | 历史原因、诊断 |
| B2 | 首条命中 | 创建两条都匹配同一通知的规则，动作分别为打盹/放行；调整顺序后再测 | 只执行 `ORDER BY createdAt, id` 的第一条；长按“置顶/上移/下移”后顺序和生效结果同步变化 | 规则列表、历史 |
| B3 | 禁用规则 | 禁用第一条匹配规则；发通知 | 跳过禁用规则，继续匹配下一条；历史原因对应第二条动作 | 历史 |
| B4 | 应用默认行为 | 给应用 A 设置“一直放行”，再创建一条匹配 A 的“打盹”自定义规则 | 自定义规则优先；删除/禁用自定义规则后，应用默认行为才生效；应用默认行为是“打盹”时使用其间隔 | 历史原因 `rule_app` |
| B5 | 条件与关系 | 规则同时设置应用 + 分类 + 关键词 + 系统状态 + 时段 | 所有条件必须同时满足才命中；任一不满足 → 继续匹配下一条，不能误命中 | 历史 |
| B6 | 时段语义 | 规则窗口 09:00–18:00；分别选“时段外生效/时段内生效”；在 08:59、09:00、18:00、18:01、22:00（跨午夜 22:00–07:00）测试 | “时段外生效”在窗口外命中，“时段内生效”在窗口内命中；跨午夜区间按 `start > end` 处理；边界按分钟闭区间（当前 `inWindow` 含起止分钟） | 历史、时间 |
| B7 | 内置联动 | 分别开启勿扰、静音/振动、亮屏、高优先级、日历忙碌 | 对应规则命中并放行/打盹；关闭系统状态后不再命中；**高优先级用例必须用真正设置 `priority=PRIORITY_HIGH` 的通知验证**（见 5.5） | 历史原因、系统状态 |
| B8 | 防轰炸 | 设置窗口 5 分钟、阈值 5；在窗口内发第 1–7 条 | 第 5 条以内按普通规则；达到阈值后的通知打盹到 `now + 窗口`，`burst=true`，原因 `nap_burst`；统计包含全部状态；边界 4/5/6 条逐一记录 | 历史、sqlite |
| B9 | 默认作息 | 开启打盹时段 09:00–18:00；在 10:00 和 20:00 各发一条 | 默认（未反向）时段内打盹、时段外放行；开启“反向作息”后结果相反；18:00 整点按当前实现算“时段内” | 历史 |
| B10 | **内置兜底排序（高风险）** | 首次启动完成 seeding；等待超过 50 分钟（或直接把系统时间调后）后新建一条自定义规则；在作息时段外发通知 | 期望自定义规则优先于“时段外放行”兜底。按当前代码推演：seeding 把作息/防轰炸规则的 `createdAt` 设为启动时间 + 3,000,000 ms；启动 50 分钟后创建的用户规则 `createdAt` 更大，会排在兜底规则**之后**，于是“时段外放行”兜底先命中，自定义规则可能不生效。**必须实测确认**（见 5.2） | 规则列表、sqlite、历史 |
| B11 | 规则缓存生效时延 | 修改规则后 0 秒、1 秒、3 秒内各发一条 | 当前缓存 TTL 实际是 2 秒（注释写 10 秒），最多约 2 秒后生效；记录实际时延，避免误判为规则失效 | 历史时间戳 |

### 3.4 C. 打盹与叫醒

| ID | 场景 | 操作步骤 | 期望判定标准 | 证据 |
|---|---|---|---|---|
| C1 | 网格对齐 | 间隔 15/30/60/120；在 10:05、10:30、23:50 发通知 | `releaseAt` 为本地零点 + N×间隔的**严格下一个**点；整点通知不能留在当前点；跨午夜落到次日网格 | 历史详情 |
| C2 | 闹钟到点 | 暂存 1–3 条，等待到点 | 到点后全部 `releaseAt <= now` 的项被叫醒并标记 `released`；按剩余队列重排下一次闹钟；队列空时取消 alarm | 通知栏、dumpsys alarm、sqlite |
| C3 | Doze/息屏 | 断开充电，强制 idle，息屏等待 | 已授予精确闹钟时应在 Doze 中触发；未授予时允许延迟，但不应崩溃；记录实际延迟 | 录屏、dumpsys |
| C4 | 逾期补偿 | 让闹钟被延迟/吞掉（或先禁用精确闹钟），过了 `releaseAt` 后再发一条新通知 | 新通知到达时会触发 `wakeOverdue`，逾期项被叫醒，状态 `released`；不依赖原闹钟 | 历史、诊断 |
| C5 | 原通知被撤回 | 打盹后由原应用撤回通知；分别在 `wakeOnOriginalRemove=false/true` 下测试 | 默认：历史 `status=3`，不再叫醒；开启“原应用撤回仍叫醒”：保持打盹并按计划重发 | 历史、通知栏 |
| C6 | 点击跳转 | 叫醒后点击通知；再杀进程后重复 | 进程存活时尽量直达原会话；进程被杀/缓存失效时回退打开对应 App；不得无响应 | 录屏 |
| C7 | 叫醒时通知权限被关 | 暂存后撤销 `POST_NOTIFICATIONS`，等到点 | 当前实现会把到期项直接标记 `released` 但无法送达；不应反复触发同一闹钟；记录“静默丢失”风险 | sqlite、dumpsys |
| C8 | 已叫醒再打盹 | 对已叫醒通知点“再打盹” | 撤掉代发通知，状态回 `napping`，`releaseAt=+10min`；再次叫醒可送达（点击意图可能退化为打开 App） | 历史、通知栏 |

### 3.5 D. 开机、时间变更与服务恢复

| ID | 场景 | 操作步骤 | 期望判定标准 | 证据 |
|---|---|---|---|---|
| D1 | 开机恢复（有队列） | 暂存 1 条未到期 + 1 条已逾期，重启设备并解锁 | `BootReceiver` 收到 `BOOT_COMPLETED`；逾期项被叫醒，未到期项保留并重排闹钟；无重复通知 | 历史、dumpsys alarm |
| D2 | 开机恢复（空队列） | 无打盹项，重启 | 不创建空 alarm；占位通知不残留 | dumpsys alarm、通知栏 |
| D3 | 时间向前变更 | 有打盹项时把系统时间 +2 小时 | 期望按新的本地时间重新对齐网格并尽快叫醒；**当前代码没有 `TIME_SET` 接收器，且 alarm 用 `ELAPSED_REALTIME`，很可能仍按旧偏移触发**，需实测并记录偏差 | 历史 `releaseAt`、dumpsys alarm、系统时间 |
| D4 | 时间向后变更 | 把系统时间 −2 小时 | 不应提前叫醒；alarm 不应在错误墙钟时间触发；记录是否出现“早醒/晚醒” | 同上 |
| D5 | 时区变更 | 切换时区（如上海 ↔ 洛杉矶） | 下一次网格点应按新时区本地零点计算；当前无 `TIMEZONE_CHANGED` 接收器，需实测是否仍按旧时区 | 同上 |
| D6 | 跨午夜 | 23:50 发通知，间隔 30 分钟 | `releaseAt` 为次日 00:00 或 00:30（取决于严格下一个网格点）；日期正确 | 历史详情 |
| D7 | 强制停止/进程被杀 | `am force-stop` 后发通知；再打开 App | 强停期间监听不工作；重新打开/服务重连后补偿逾期并恢复闹钟；注意强停后 `BOOT_COMPLETED` 也不会自动恢复，属于系统限制 | 历史、dumpsys |
| D8 | 监听断开重连 | 撤销再授予通知使用权，或让系统杀掉监听服务 | `onListenerDisconnected` 后请求重绑；恢复后新通知继续拦截，逾期项被补偿；记录重连耗时和漏拦截 | 历史、logcat |

### 3.6 E. 权限撤销与降级

| ID | 场景 | 操作步骤 | 期望判定标准 | 证据 |
|---|---|---|---|---|
| E1 | 通知使用权撤销 | 设置中关闭 Notification access；发通知；再开启 | 关闭期间不拦截、首页显示红色权限横幅；重新授予后服务重连，逾期补偿恢复 | 界面、历史 |
| E2 | 通知发布权限撤销 | Android 13+ 撤销 `POST_NOTIFICATIONS`；暂存后等到点 | 不崩溃；到期项被标记 `released` 但无法展示；不无限重试；重新授予后新队列正常 | sqlite、界面 |
| E3 | 精确闹钟撤销 | Android 12+ 关闭“闹钟和提醒”；暂存并等待；点诊断页“自检” | 调度降级为 `setAndAllowWhileIdle`，允许延迟但不崩溃；**诊断页自检不应因 `SecurityException` 崩溃**（见 5.4） | 录屏、logcat |
| E4 | 电池优化未忽略 | 不加入白名单，开启省电/后台限制，息屏等待 | 可能延迟或被杀；恢复前台后能补偿；界面/诊断能解释；记录厂商差异 | 录屏、历史 |
| E5 | 日历权限撤销 | 开启日历规则后撤销 `READ_CALENDAR` | 不崩溃；日历规则不再命中；重新授予后恢复 | 历史 |
| E6 | 勿扰读取异常 | 开启勿扰联动，切换勿扰状态 | 勿扰开启时放行；关闭后恢复；某些 ROM 返回 `INTERRUPTION_FILTER_UNKNOWN` 时不得崩溃 | 历史、logcat |
| E7 | 厂商后台清理 | 锁屏/清理后台/重启后观察 | 监听、闹钟、磁贴、小部件按厂商策略可能失效；记录是否需要自启动/电池白名单；不能出现重复叫醒 | 录屏、历史 |

### 3.7 F. 升级、兼容与厂商 ROM

| ID | 场景 | 操作步骤 | 期望判定标准 | 证据 |
|---|---|---|---|---|
| F1 | 版本升级 | 安装旧版（3.4.2 或上一构建），创建规则/历史/打盹项，再覆盖安装 3.4.3 | 期望规则、历史、打盹队列保留；当前 Room 使用 `fallbackToDestructiveMigration`，若 DB 版本不一致会清库，**必须实测并记录数据丢失**（见 5.3） | 升级前后 sqlite |
| F2 | 首次启动 seeding | 清数据后首次启动；退出再启动；再中途杀进程后启动 | 内置规则只写一次；第二次不重复；若首次 seeding 被中断，当前实现可能重复插入（无事务/幂等保护），记录重复条数 | 规则列表、sqlite |
| F3 | 旧关键字迁移 | 从带旧 `keyword_bypass` 的版本升级 | 旧关键字应转成放行规则，旧字段清空；迁移后不重复 | 规则列表、DataStore |
| F4 | API 26–28 磁贴 | 在 Android 8.0/8.1/9 添加磁贴并下拉 | 不应崩溃；当前 `Tile.setSubtitle` 是 API 29+，minSdk 26 且无版本判断，**预期会 `NoSuchMethodError`**（见 5.1） | logcat、录屏 |
| F5 | Android 12/13/14/15 权限 | 分别在 31/33/34/35 上走授权/拒绝/再次授权 | 精确闹钟、通知权限、前台服务/后台限制行为符合系统；不崩溃 | 录屏、诊断 |
| F6 | 厂商 ROM 矩阵 | 小米/红米、华为、荣耀、OPPO/realme/一加、vivo/iQOO、三星、魅族 | 通知监听保活、取消通知、分组摘要、精确闹钟、开机恢复、磁贴/小部件；记录差异与必开白名单 | 每机型记录表 |

---

## 4. 最值得补充的 3–5 个 JVM 单元测试点

> 优先级按“核心链路风险 × 可自动化收益”排序。1–3 需要 Robolectric/内存 Room，或在测试前把纯决策逻辑抽出；4–5 可以立即写。

### 4.1 `RuleEngine.evaluate` 决策矩阵与优先级（P0）

- **类/方法**：`RuleEngine.evaluate(sbn, settings, now)`，以及 `evaluateL0/L1/L2/L3`、`ruleMatches`、`applyRule`
- **建议用例**：
  - L0：总闸关闭、暂停未过期/已过期、自身包、`ongoing`、`!isClearable`、免拦截 category
  - L1：专注未过期返回 `releaseAt=sessionUntil`；过期后落到 L2/L3
  - L2：首条命中、禁用规则跳过、应用默认行为优先级低于自定义规则、`WINDOW_CUSTOM`/`WINDOW_INVERSE` 的窗口内外、时段边界、关键词/分类/包名 AND 关系、防轰炸阈值、日历规则 `busyUntil` 缺失时回退网格
  - L3：`Grid.nextGridPoint` 兜底、间隔非法值（0/负数）不应崩溃
- **价值**：这是产品最核心、最容易回归的部分；目前 0 覆盖。
- **前置**：建议先把纯条件匹配/动作映射抽成不依赖 Android 的 `RuleEvaluator`（测试重构，不改变行为）；否则用 Robolectric 构造 `StatusBarNotification` 和 fake DAO。

### 4.2 `AppContainer.seedBuiltinRulesIfNeeded` + `RuleDao.all` 排序（P0/P1）

- **类/方法**：`AppContainer.seedBuiltinRulesIfNeeded()`、`RuleDao.all()` / `appDefaults()`、`migrateLegacyKeywords()`
- **建议用例**：
  - 首次 seeding 后规则数量、顺序、`enabled` 与设置一致
  - 连续调用两次不重复插入
  - **模拟“启动后 50 分钟以上再创建自定义规则”**，断言自定义规则排在作息/防轰炸兜底之前；这是当前代码最可疑的排序缺陷（见 5.2）
  - seeding 中途抛异常后再次启动是否重复插入
  - 旧 `keywordBypass` 迁移后规则内容、正则/范围、旧字段清空
- **价值**：规则顺序直接决定“用户规则是否被兜底规则抢先”，且当前 `ORDER BY createdAt, id` 与 seeding 的 `base + 3_000_000` 组合存在明显风险。

### 4.3 `DigestDao` 状态机与查询（P0/P1）

- **类/方法**：`DigestDao.record`、`latestByKey`、`due`、`nextReleaseAt`、`snooze`、`markReleased`、`markCancelled`、`markCancelledByIds`
- **建议用例**：
  - 同 key 已有 `NAPPING` → 原地更新，不新增行；同 key 已完成 → 新增历史行
  - 同 key 从 `NAPPING` 改判 `PASSED/CANCELLED` 时状态正确
  - `due(now)` 只返回 `status=0 AND releaseAt<=now`，按 `releaseAt` 升序
  - `nextReleaseAt()` 只取 `status=0` 的最小值；空队列返回 null
  - `snooze` 把 `RELEASED` 拉回 `NAPPING` 并更新 `releaseAt`
  - `markReleased` 写 `releasedAt`；`markCancelled` 只影响 `NAPPING`
- **价值**：通知记录/叫醒队列的所有状态迁移都在这里，错一行就会丢通知或重复叫醒。
- **前置**：Robolectric + `Room.inMemoryDatabaseBuilder`（测试依赖）。

### 4.4 `Grid` 边界、间隔与时区（P1）

- **类/方法**：`Grid.nextGridPoint`、`Grid.inWindow`、`Grid.atTimeOfDay`
- **建议用例**：
  - 间隔 1/15/30/60/120；整点、半点、`now` 带秒/毫秒余数
  - 23:59 跨午夜；间隔不能整除一天时的下一个点
  - `inWindow` 起止分钟、跨午夜、`start=end`、非法/负分钟
  - `atTimeOfDay` 返回值必须严格大于 `now`，并断言具体是今天还是明天
  - 固定 `TimeZone`（如 Asia/Shanghai）并增加一个 DST 时区用例（如 America/Los_Angeles），明确 DST 日行为
- **价值**：纯 JVM、成本最低；当前测试没有覆盖最容易出错的边界和时区。

### 4.5 `KeywordMatcher` 边界补充（P1/P2）

- **类/方法**：`KeywordMatcher.parse`、`KeywordMatcher.hit`
- **建议用例**：
  - 仅 `bigText` 命中（`text` 为空、标题为空）
  - 正则模式只按换行拆分，逗号保留在 `{m,n}` 中
  - 非法正则降级为普通关键字；包含正则元字符的普通关键字
  - 标题/正文含换行、空字符串、全空白
  - Unicode 大小写/中文标点分隔符
- **价值**：现有 10 个用例质量不错，补边界即可形成回归护栏；成本很低。

**次选（如果只能做 5 个之外的补充）**：`ReleaseManager` 的“下次闹钟触发时刻”纯算术（`next - now` 为负/零/正、精确/非精确分支）和 `DecisionLog` 的 50 条环形缓冲/倒序/清空。

---

## 5. 静态审查发现与风险（未改代码，需真机/单测确认）

### 5.1 P0：快捷磁贴在 Android 8.0–9 上可能崩溃

- 位置：[NotiDozeTileService.kt#L65-L77](file:///workspace/NotiDoze-52t9nd47/app/src/main/java/com/notidoze/app/tile/NotiDozeTileService.kt#L65-L77)
- 代码在 `render()` 中无条件调用 `tile.subtitle = ...`。
- `Tile.setSubtitle(CharSequence)` 的 API level 是 **29**，而应用 `minSdk=26`（见 [app/build.gradle.kts](file:///workspace/NotiDoze-52t9nd47/app/build.gradle.kts)）。
- 在 Android 8.0/8.1/9（API 26/27/28）上添加磁贴或下拉快捷设置时，预期触发 `NoSuchMethodError`。
- 本轮只做了 API 版本静态确认，未在设备复现；列入 F4，优先验证。

### 5.2 P1：内置兜底规则的排序键可能把用户规则挤到后面

- 位置：
  - [AppContainer.kt#L46-L131](file:///workspace/NotiDoze-52t9nd47/app/src/main/java/com/notidoze/app/AppContainer.kt#L46-L131)
  - [Daos.kt#L145-L150](file:///workspace/NotiDoze-52t9nd47/app/src/main/java/com/notidoze/app/data/Daos.kt#L145-L150)
- seeding 把“作息”规则设为 `createdAt = base + 3_000_000`（启动后 50 分钟），防轰炸为 `base + 3_000_001`；用户新建规则的 `createdAt = System.currentTimeMillis()`。
- `RuleDao.all()` 按 `createdAt, id` 升序匹配：**启动 50 分钟后新建的任何自定义规则都会排在作息/防轰炸兜底之后**。
- 在作息时段外，作息兜底规则是“放行”；它可能先于用户自定义的“打盹/静音”规则命中，导致用户规则看起来不生效。
- 这不是“未实现功能”，而是排序语义与“自定义规则优先”的产品预期冲突；列入 B10，建议作为第一轮首要回归项。

### 5.3 P1：升级可能清空规则与历史

- 位置：[AppContainer.kt#L13-L19](file:///workspace/NotiDoze-52t9nd47/app/src/main/java/com/notidoze/app/AppContainer.kt#L13-L19)、[AppDatabase.kt](file:///workspace/NotiDoze-52t9nd47/app/src/main/java/com/notidoze/app/data/AppDatabase.kt)
- Room 使用 `fallbackToDestructiveMigration()`，数据库版本 11，`exportSchema=false`，没有任何 `Migration`。
- 一旦后续版本修改 schema 且未提供迁移，升级会**静默清空** `notifications` 和 `rules`；用户规则、历史、打盹队列全部丢失。
- 本轮 3.4.3 内部升级不一定触发，但这是升级兼容的高风险项；F1 必须覆盖“旧版本 → 3.4.3 → 下一版本”的链路。

### 5.4 P1：诊断页“自检”在未授予精确闹钟时可能崩溃

- 位置：[ReleaseManager.kt#L52-L64](file:///workspace/NotiDoze-52t9nd47/app/src/main/java/com/notidoze/app/release/ReleaseManager.kt#L52-L64)
- `selfTestAlarm()` 直接调用 `setExactAndAllowWhileIdle`，没有 `canScheduleExactAlarms()` 判断，也没有 `try/catch`。
- Android 12+ 未授予精确闹钟时，该调用预期抛 `SecurityException`；诊断页按钮在 `DiagScreen.kt` 中直接调用，可能导致崩溃。
- 对比 `scheduleNext()` 在 [ReleaseManager.kt#L336-L343](file:///workspace/NotiDoze-52t9nd47/app/src/main/java/com/notidoze/app/release/ReleaseManager.kt#L336-L343) 做了 `canExact` 分支，自检路径遗漏。
- 列入 E3，优先验证。

### 5.5 P2：高优先级穿透依赖已弃用的 `Notification.priority`

- 位置：[RuleEngine.kt#L215-L217](file:///workspace/NotiDoze-52t9nd47/app/src/main/java/com/notidoze/app/rules/RuleEngine.kt#L215-L217)
- 使用 `sbn.notification.priority < PRIORITY_HIGH` 判断；该字段在 Android 8.0+ 已弃用，很多应用不设置或系统以 importance 排名为准。
- 结果可能是“高优先级穿透”对多数现代应用不生效，或只在显式调用 `setPriority(PRIORITY_HIGH)` 的通知上生效。
- 需要在 B7 用真实应用与测试 App 分别验证，并记录限制。

### 5.6 P2：时间/时区变更没有恢复入口

- 位置：[AndroidManifest.xml#L38-L44](file:///workspace/NotiDoze-52t9nd47/app/src/main/AndroidManifest.xml#L38-L44)、[ReleaseManager.kt#L327-L346](file:///workspace/NotiDoze-52t9nd47/app/src/main/java/com/notidoze/app/release/ReleaseManager.kt#L327-L346)
- 只注册了 `BOOT_COMPLETED`，没有 `ACTION_TIME_CHANGED` / `ACTION_TIMEZONE_CHANGED`。
- 闹钟用 `ELAPSED_REALTIME_WAKEUP` + “墙钟差值”计算触发点；系统时间/时区变化后，已有 alarm 不会按新的墙钟重新对齐。
- 结果可能是：改时间后仍按旧偏移叫醒，网格点与用户看到的本地时间不一致。
- 列入 D3–D5；这是产品明确要求覆盖的“时间变更恢复”，当前代码层面看不到处理。

### 5.7 其他观察（不阻塞本轮）

| 级别 | 观察 | 位置/影响 |
|---|---|---|
| P2 | 规则缓存注释写 10 秒，实际常量 2,000 ms | [RuleEngine.kt#L67](file:///workspace/NotiDoze-52t9nd47/app/src/main/java/com/notidoze/app/rules/RuleEngine.kt#L67)、[#L271](file:///workspace/NotiDoze-52t9nd47/app/src/main/java/com/notidoze/app/rules/RuleEngine.kt#L271)；规则修改后最多约 2 秒生效 |
| P2 | 内置联动/日历/时段的 reason 被统一成 `rule_pass/rule_nap`，`Reasons.CALENDAR/DND_LINK/RINGER_LINK/SCREEN_LINK/HIGH_PRIORITY` 等未实际产生 | 诊断页无法区分是“内置联动”还是“自定义规则”，QA 只能靠规则列表/顺序判断 |
| P2 | `Grid.inWindow` 以分钟为单位且起止闭区间，18:00:59 仍算“时段内” | [Grid.kt#L30-L35](file:///workspace/NotiDoze-52t9nd47/app/src/main/java/com/notidoze/app/util/Grid.kt#L30-L35)；边界语义需产品确认 |
| P2 | 日历查询返回“第一个包含当前时间的忙碌日程”的结束时间，重叠日程可能提前叫醒 | [CalendarChecker.kt#L51-L59](file:///workspace/NotiDoze-52t9nd47/app/src/main/java/com/notidoze/app/util/CalendarChecker.kt#L51-L59) |
| P2 | `allowBackup=true`，Room 中保存通知标题/正文，可能进入系统云备份 | [AndroidManifest.xml#L15](file:///workspace/NotiDoze-52t9nd47/app/src/main/AndroidManifest.xml#L15)；需确认备份策略与隐私要求 |
| P3 | 应用无 logcat 日志，诊断仅保留进程内最近 50 条，重启清零 | [DecisionLog.kt](file:///workspace/NotiDoze-52t9nd47/app/src/main/java/com/notidoze/app/util/DecisionLog.kt)；QA 证据应优先落 sqlite/历史页 |
| P3 | 未使用 `INTERNET`、`QUERY_ALL_PACKAGES` 权限面偏大 | Manifest L9/L11；属权限最小化/上架合规问题，非本轮核心 |

---

## 6. 建议的下一步（不改产品代码）

1. **先做 B10、F4、E3、D3–D5**：分别验证内置规则排序、磁贴 API 崩溃、自检精确闹钟异常、时间/时区恢复；这四项最可能直接产生用户可见故障。
2. **补 4.4/4.5 两个纯 JVM 测试**：成本最低，立即形成回归护栏。
3. **接入 Robolectric + 内存 Room，补 4.1–4.3**：覆盖规则决策、seeding 排序、DAO 状态机；测试代码与依赖属于测试改动，不改变产品行为。
4. **把 3.2–3.7 固化为真机回归清单**：每轮迭代按 P0 用例优先执行，记录机型/ROM/权限状态。
5. **补齐工程基线**：Gradle Wrapper、CI（至少运行 `test` + `assembleDebug`）、Room schema 导出与迁移测试；这是后续质量能否持续的前提。

---

## 附录：本轮产物与证据

- 测试报告：[Debug HTML](file:///workspace/NotiDoze-52t9nd47/app/build/reports/tests/testDebugUnitTest/index.html)
- 测试 XML：[Debug](file:///workspace/NotiDoze-52t9nd47/app/build/test-results/testDebugUnitTest)、[Release](file:///workspace/NotiDoze-52t9nd47/app/build/test-results/testReleaseUnitTest)
- Debug APK：[app-debug.apk](computer:///workspace/NotiDoze-52t9nd47/app/build/outputs/apk/debug/app-debug.apk)
- 仓库工作区：`git status` 干净，未修改任何产品源码；`build/` 产物已被 `.gitignore` 忽略
