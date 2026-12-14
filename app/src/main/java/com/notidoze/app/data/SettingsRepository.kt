package com.notidoze.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

/** 全局会话模式：暂停（全部放行）与专注（全部打盹）是同一会话概念的两个方向 */
const val SESSION_NONE = 0
const val SESSION_PAUSE = 1
const val SESSION_FOCUS = 2

data class AppSettings(
    /** 打盹总闸 */
    val masterEnabled: Boolean = true,
    /** 打盹期间在状态栏保留一条占位通知 */
    val placeholderEnabled: Boolean = true,
    /** 当前全局会话：SESSION_NONE / SESSION_PAUSE / SESSION_FOCUS */
    val sessionMode: Int = SESSION_NONE,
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
    val highPriorityBypass: Boolean = false,
    /** 作息反向：时段外打盹，时段内放行 */
    val scheduleInverse: Boolean = false,
    /** 勿扰联动：系统勿扰开启时通知直接放行 */
    val dndLinked: Boolean = false,
    /** 铃声联动：手机静音/振动时通知直接放行 */
    val ringerLinked: Boolean = false,
    /** 屏幕联动：亮屏时通知直接放行，熄屏才打盹 */
    val screenLinked: Boolean = false,
    /** 日历联动：日历中有忙碌日程时通知打盹到日程结束 */
    val calendarLinked: Boolean = false,
    /** 主题模式：0=跟随系统 1=浅色 2=深色 */
    val themeMode: Int = 0,
    /** 动态取色（Android 12+ 跟随壁纸配色） */
    val dynamicColor: Boolean = true,
    /** 是否已写入过内置规则（只执行一次） */
    val builtinSeeded: Boolean = false,
)

class SettingsRepository(private val context: Context) {

    private object Keys {
        val MASTER = booleanPreferencesKey("master_enabled")
        val PLACEHOLDER = booleanPreferencesKey("placeholder_enabled")
        val SESSION_MODE = intPreferencesKey("session_mode")
        val SESSION_UNTIL = longPreferencesKey("session_until")
        val INTERVAL = intPreferencesKey("default_interval_min")
        val STYLE = intPreferencesKey("release_style")
        val KEYWORDS = stringPreferencesKey("keyword_bypass")
        val KEYWORD_REGEX = booleanPreferencesKey("keyword_regex_enabled")
        val BURST_ENABLED = booleanPreferencesKey("burst_enabled")
        val BURST_WINDOW = intPreferencesKey("burst_window_min")
        val BURST_MAX = intPreferencesKey("burst_max_count")
        val SCHEDULE_ENABLED = booleanPreferencesKey("schedule_enabled")
        val SCHEDULE_START = intPreferencesKey("schedule_start_min")
        val SCHEDULE_END = intPreferencesKey("schedule_end_min")
        val KEEP_DAYS = intPreferencesKey("keep_history_days")
        val WAKE_ON_REMOVE = booleanPreferencesKey("wake_on_original_remove")
        val BATTERY_HINT = booleanPreferencesKey("battery_hint_dismissed")
        val BYPASS_PACKAGES = stringPreferencesKey("bypass_packages")
        val KEYWORD_SCOPE = intPreferencesKey("keyword_match_scope")
        val HIGH_PRIORITY = booleanPreferencesKey("high_priority_bypass")
        val SCHEDULE_INVERSE = booleanPreferencesKey("schedule_inverse")
        val DND_LINKED = booleanPreferencesKey("dnd_linked")
        val RINGER_LINKED = booleanPreferencesKey("ringer_linked")
        val SCREEN_LINKED = booleanPreferencesKey("screen_linked")
        val CALENDAR_LINKED = booleanPreferencesKey("calendar_linked")
        val THEME_MODE = intPreferencesKey("theme_mode")
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val BUILTIN_SEEDED = booleanPreferencesKey("builtin_seeded_v1")
    }

    val settings: Flow<AppSettings> = context.dataStore.data.map { p ->
        AppSettings(
            masterEnabled = p[Keys.MASTER] ?: true,
            placeholderEnabled = p[Keys.PLACEHOLDER] ?: true,
            sessionMode = p[Keys.SESSION_MODE] ?: SESSION_NONE,
            sessionUntil = p[Keys.SESSION_UNTIL] ?: 0L,
            defaultIntervalMin = p[Keys.INTERVAL] ?: 30,
            releaseStyle = p[Keys.STYLE] ?: 0,
            keywordBypass = p[Keys.KEYWORDS] ?: "",
            keywordRegexEnabled = p[Keys.KEYWORD_REGEX] ?: false,
            burstEnabled = p[Keys.BURST_ENABLED] ?: true,
            burstWindowMin = p[Keys.BURST_WINDOW] ?: 5,
            burstMaxCount = p[Keys.BURST_MAX] ?: 5,
            scheduleEnabled = p[Keys.SCHEDULE_ENABLED] ?: false,
            scheduleStartMin = p[Keys.SCHEDULE_START] ?: 9 * 60,
            scheduleEndMin = p[Keys.SCHEDULE_END] ?: 18 * 60,
            keepHistoryDays = p[Keys.KEEP_DAYS] ?: 14,
            wakeOnOriginalRemove = p[Keys.WAKE_ON_REMOVE] ?: false,
            batteryHintDismissed = p[Keys.BATTERY_HINT] ?: false,
            bypassPackages = p[Keys.BYPASS_PACKAGES] ?: "",
            keywordMatchScope = p[Keys.KEYWORD_SCOPE] ?: 0,
            highPriorityBypass = p[Keys.HIGH_PRIORITY] ?: false,
            scheduleInverse = p[Keys.SCHEDULE_INVERSE] ?: false,
            dndLinked = p[Keys.DND_LINKED] ?: false,
            ringerLinked = p[Keys.RINGER_LINKED] ?: false,
            screenLinked = p[Keys.SCREEN_LINKED] ?: false,
            calendarLinked = p[Keys.CALENDAR_LINKED] ?: false,
            themeMode = p[Keys.THEME_MODE] ?: 0,
            dynamicColor = p[Keys.DYNAMIC_COLOR] ?: true,
            builtinSeeded = p[Keys.BUILTIN_SEEDED] ?: false,
        )
    }

    suspend fun current(): AppSettings = settings.first()

    suspend fun setMasterEnabled(v: Boolean) = context.dataStore.edit { it[Keys.MASTER] = v }

    suspend fun setPlaceholderEnabled(v: Boolean) = context.dataStore.edit { it[Keys.PLACEHOLDER] = v }

    /** 设置全局会话（暂停/专注）并刷新会话截止时间 */
    suspend fun setSession(mode: Int, until: Long) = context.dataStore.edit {
        it[Keys.SESSION_MODE] = mode
        it[Keys.SESSION_UNTIL] = until
    }

    suspend fun clearSession() = setSession(SESSION_NONE, 0L)

    suspend fun setDefaultInterval(min: Int) = context.dataStore.edit { it[Keys.INTERVAL] = min }

    suspend fun setReleaseStyle(style: Int) = context.dataStore.edit { it[Keys.STYLE] = style }

    suspend fun setKeywordBypass(v: String) = context.dataStore.edit { it[Keys.KEYWORDS] = v }

    suspend fun setKeywordRegexEnabled(v: Boolean) = context.dataStore.edit { it[Keys.KEYWORD_REGEX] = v }

    suspend fun setBurstEnabled(v: Boolean) = context.dataStore.edit { it[Keys.BURST_ENABLED] = v }

    suspend fun setBurstWindow(min: Int) = context.dataStore.edit { it[Keys.BURST_WINDOW] = min }

    suspend fun setBurstMaxCount(count: Int) = context.dataStore.edit { it[Keys.BURST_MAX] = count }

    suspend fun setScheduleEnabled(v: Boolean) = context.dataStore.edit { it[Keys.SCHEDULE_ENABLED] = v }

    suspend fun setScheduleWindow(startMin: Int, endMin: Int) = context.dataStore.edit {
        it[Keys.SCHEDULE_START] = startMin
        it[Keys.SCHEDULE_END] = endMin
    }

    suspend fun setKeepHistoryDays(days: Int) = context.dataStore.edit { it[Keys.KEEP_DAYS] = days }

    suspend fun setWakeOnOriginalRemove(v: Boolean) = context.dataStore.edit { it[Keys.WAKE_ON_REMOVE] = v }

    suspend fun setBatteryHintDismissed(v: Boolean) = context.dataStore.edit { it[Keys.BATTERY_HINT] = v }

    suspend fun setBypassPackages(v: String) = context.dataStore.edit { it[Keys.BYPASS_PACKAGES] = v }

    suspend fun setKeywordMatchScope(v: Int) = context.dataStore.edit { it[Keys.KEYWORD_SCOPE] = v }

    suspend fun setHighPriorityBypass(v: Boolean) = context.dataStore.edit { it[Keys.HIGH_PRIORITY] = v }

    suspend fun setScheduleInverse(v: Boolean) = context.dataStore.edit { it[Keys.SCHEDULE_INVERSE] = v }

    suspend fun setDndLinked(v: Boolean) = context.dataStore.edit { it[Keys.DND_LINKED] = v }

    suspend fun setRingerLinked(v: Boolean) = context.dataStore.edit { it[Keys.RINGER_LINKED] = v }

    suspend fun setScreenLinked(v: Boolean) = context.dataStore.edit { it[Keys.SCREEN_LINKED] = v }

    suspend fun setCalendarLinked(v: Boolean) = context.dataStore.edit { it[Keys.CALENDAR_LINKED] = v }

    suspend fun setThemeMode(v: Int) = context.dataStore.edit { it[Keys.THEME_MODE] = v }

    suspend fun setDynamicColor(v: Boolean) = context.dataStore.edit { it[Keys.DYNAMIC_COLOR] = v }

    suspend fun setBuiltinSeeded(v: Boolean) = context.dataStore.edit { it[Keys.BUILTIN_SEEDED] = v }
}
