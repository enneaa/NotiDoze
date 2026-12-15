package com.notidoze.app.domain.model

/**
 * 全局偏好快照（纯数据，无 Android 依赖）。
 * 由 data 层的 SettingsRepository 从 DataStore 读取后构造。
 */
data class AppSettings(
    /** 打盹总闸 */
    val masterEnabled: Boolean = true,
    /** 打盹期间在状态栏保留一条占位通知 */
    val placeholderEnabled: Boolean = true,
    /** 当前全局会话：SESSION_NONE / SESSION_PAUSE / SESSION_FOCUS */
    val sessionMode: Int = 0,
    /** 会话截止时间（epoch ms） */
    val sessionUntil: Long = 0,
    /** 默认打盹间隔（分钟） */
    val defaultIntervalMin: Int = 30,
    /** 叫醒方式：0=逐条还原, 1=合并摘要 */
    val releaseStyle: Int = 0,
    /** 命中关键字的通知直接放行（逗号分隔） */
    val keywordBypass: String = "",
    /** 关键字按正则表达式匹配 */
    val keywordRegexEnabled: Boolean = false,
    /** 防轰炸：同一应用窗口内刷屏超阈值后，自动把后续通知再打盹到窗口末尾 */
    val burstEnabled: Boolean = true,
    /** 防轰炸统计窗口（分钟） */
    val burstWindowMin: Int = 5,
    /** 防轰炸触发阈值（条） */
    val burstMaxCount: Int = 5,
    /** 作息时间：仅指定时段内生效打盹，其余时间直接放行 */
    val scheduleEnabled: Boolean = false,
    /** 作息开始（当日分钟数） */
    val scheduleStartMin: Int = 9 * 60,
    /** 作息结束（当日分钟数），可跨午夜 */
    val scheduleEndMin: Int = 18 * 60,
    /** 历史保留天数，0 = 不自动清理 */
    val keepHistoryDays: Int = 14,
    /** 原应用撤回后仍照常叫醒 */
    val wakeOnOriginalRemove: Boolean = false,
    /** 电池优化提示卡不再显示 */
    val batteryHintDismissed: Boolean = false,
    /** 排除应用清单（逗号分隔包名），这些应用的通知不打盹直接送达 */
    val bypassPackages: String = "",
    /** 关键字匹配范围：0=标题+正文, 1=仅标题, 2=仅正文 */
    val keywordMatchScope: Int = 0,
    /** 高优先级通知穿透：系统标记为高优先级的通知直接放行 */
    @Deprecated("规则收敛后由内置规则承载，旧偏好仅保留数据键，不再读取")
    val highPriorityBypass: Boolean = false,
    /** 作息反向：时段外打盹，时段内放行 */
    val scheduleInverse: Boolean = false,
    /** 勿扰联动：系统勿扰开启时通知直接放行 */
    @Deprecated("规则收敛后由内置规则 dnd 承载，旧偏好不再读取")
    val dndLinked: Boolean = false,
    /** 铃声联动：手机静音/振动时通知直接放行 */
    @Deprecated("规则收敛后改为「新建规则」里的铃声联动模板，旧偏好不再读取")
    val ringerLinked: Boolean = false,
    /** 屏幕联动：亮屏时通知直接放行，熄屏才打盹 */
    @Deprecated("规则收敛后改为「新建规则」里的屏幕联动模板，旧偏好不再读取")
    val screenLinked: Boolean = false,
    /** 日历联动：日历中有忙碌日程时通知打盹到日程结束 */
    @Deprecated("规则收敛后改为「新建规则」里的日历联动模板，旧偏好不再读取")
    val calendarLinked: Boolean = false,
    /** 主题模式：0=跟随系统 1=浅色 2=深色 */
    val themeMode: Int = 0,
    /** 动态取色（Android 12+ 跟随壁纸配色） */
    val dynamicColor: Boolean = true,
    /** 内置规则 seed 代次：0=未 seed、1=旧版、2=当前版 */
    val builtinSeedVersion: Int = 0,
) {
    /** 当前会话快照 */
    val session: Session get() = Session.of(sessionMode, sessionUntil)
}
