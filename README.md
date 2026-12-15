# NotiDoze（通知打盹）

Android 通知管理应用：通过 `NotificationListenerService` 监听通知，按分层规则（总闸 → 会话 → 规则 → 兜底）决定
**放行 / 静音 / 清除 / 暂存（打盹）**，到点由 `AlarmManager` 统一叫醒，并还原原通知的标题、正文、应用图标与点击意图。
单一 `:app` 模块，Kotlin + Jetpack Compose，无后端、无网络请求。

## 构建

环境要求：

- JDK 17
- Android SDK Platform 35 与 Build-Tools 35（`compileSdk` / `targetSdk` = 35，`minSdk` = 26）
- Gradle 8.9+（仓库自带 Wrapper 8.11.1，直接使用 `./gradlew` 即可）

步骤：

```bash
# 1. 指定 SDK 位置（也可写入 local.properties，已被 .gitignore 忽略）
export ANDROID_HOME="$HOME/Android/Sdk"
export ANDROID_SDK_ROOT="$ANDROID_HOME"
# 或在仓库根目录创建 local.properties： sdk.dir=/path/to/Android/Sdk

# 2. 单元测试（JVM）
./gradlew :app:testDebugUnitTest --console=plain

# 3. 构建 Debug APK
./gradlew :app:assembleDebug --console=plain
# 产物：app/build/outputs/apk/debug/app-debug.apk
```

依赖源：

- 默认优先使用阿里云镜像（`maven.aliyun.com`），便于国内网络拉取。
- CI 或海外环境可用 `NOTIDOZE_ALIYUN_MIRROR=false ./gradlew ...`（或 `-Dnotidoze.aliyunMirror=false`）
  关闭镜像，只走 `google()` / `mavenCentral()`。
- 仓库内 [.github/workflows/ci.yml](.github/workflows/ci.yml) 即按此方式在 GitHub Actions 上跑单测与 `assembleDebug`。

## 权限与系统设置

应用需要以下能力，首页顶部的「叫醒可靠性」清单会按缺失顺序逐项列出并给出入口：

| 项目 | 作用 | 申请方式 |
| --- | --- | --- |
| 通知使用权 | 监听、撤下与重发通知，是核心链路的前提 | 系统设置 → 通知使用权 → 勾选「通知打盹」 |
| 发送通知（Android 13+） | 叫醒与占位通知的发送 | 运行时权限弹窗 |
| 精确闹钟（Android 12+） | 到点准时叫醒；未授予时会退化为非精确闹钟，可能延迟 | 首页清单 / 设置页「精确闹钟」 |
| 电池白名单 | 避免系统冻结后台进程导致闹钟与监听失效 | 首页清单 / 设置页「电池白名单」 |
| 厂商自启动 / 后台管理 | 小米、华为、荣耀、OPPO、vivo、三星、魅族等 ROM 的额外限制 | 首页清单按机型跳转厂商页面 |
| 日历读取（可选） | 「日历忙碌时打盹到日程结束」联动 | 规则编辑 / 设置页 |

`allowBackup=false`，应用不申请 `INTERNET`、不使用 `QUERY_ALL_PACKAGES`（通过 `<queries>` 声明可启动应用可见性）。

## 真机验证步骤

下面的项目无法用 JVM 单测覆盖，需要在 Android 8.0+ 真机（或带 Google API 的模拟器）上手动走一遍：

1. **监听与拦截**：授予通知使用权 → 用另一个应用发一条通知 → 首页「打盹中」出现该条，状态栏原通知消失，占位通知显示「已暂存 N 条」。
2. **到点叫醒**：把打盹间隔设为 15/30 分钟（或在详情里点「立即叫醒」）→ 到点后收到还原后的通知（标题、正文、大文本、应用图标、时间、点击直达原会话），并带「再打盹 10 分钟 / 忽略 / 打开」按钮。
3. **精确闹钟降级**：在系统设置里收回「闹钟和提醒」权限 → 首页出现精确闹钟缺失项与「可能延迟叫醒」提示；打盹仍可用，叫醒可能延迟，日志（诊断页）可见闹钟设置时间。
4. **改时间 / 改时区**：打盹若干条后修改系统时间或时区 → 闹钟按新时刻重排，不会漏叫醒或提前叫醒。
5. **重启与覆盖安装**：重启手机、覆盖安装新版本 → 打盹中的通知仍会在到点叫醒（`BOOT_COMPLETED` / `MY_PACKAGE_REPLACED`）。
6. **暂停立即叫醒**：首页切到「暂停」或点快捷磁贴 → 打盹中的通知立即全部叫醒；暂停期间新通知直接放行；专注模式下新通知压到会话结束。
7. **防轰炸锚点**：让同一应用在窗口内连发超过阈值条 → 后续通知复用到同一叫醒窗口，不会各自无限顺延。
8. **静音镜像**：把原应用的通知渠道设为静音后再触发打盹 → 叫醒时同样无声（走静默渠道）；原渠道有声则叫醒保留系统默认提示音与震动。
9. **历史与导出**：历史页切换状态 tab、按应用名/标题/正文搜索、多选批量叫醒/删除；导出 CSV 会先弹隐私提示，确认后经系统文件选择器保存；取消保存不会产生空文件。
10. **小部件与磁贴**：桌面小部件显示条数与下次叫醒时间，「全部叫醒」可用；快捷磁贴可暂停/恢复，Android 10 以下不显示副标题但仍可点击。

## 已知验证缺口

- 通知授权、精确闹钟、电池白名单、厂商自启动等系统行为依赖真机与 ROM，CI 仅能验证编译与 JVM 单测。
- 部分 ROM（如 MIUI、EMUI）对 `cancelNotification` 与后台启动限制较严格，撤下失败与重连行为需要逐机型确认。
- 叫醒通知的点击意图来自监听时的 `PendingIntent` 内存缓存，进程被回收后回退为「打开源应用」。
