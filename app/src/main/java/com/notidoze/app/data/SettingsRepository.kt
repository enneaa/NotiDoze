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
import com.notidoze.app.application.port.SettingsPort
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

/** 全局会话模式：暂停（全部放行）与专注（全部打盹）是同一会话概念的两个方向 */
const val SESSION_NONE = 0
const val SESSION_PAUSE = 1
const val SESSION_FOCUS = 2

/** 偏好快照定义在 domain 层，data 层保留别名以兼容既有调用点 */
typealias AppSettings = com.notidoze.app.domain.model.AppSettings

class SettingsRepository(private val context: Context) : SettingsPort {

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

        /** 版本化 seed 标记：0=未 seed、1=旧版、2=当前版 */
        val BUILTIN_SEED_VERSION = intPreferencesKey("builtin_seed_version")

        /** 旧布尔标记，仅用于把老用户识别为「已 seed 过旧版（1）」 */
        val BUILTIN_SEEDED_LEGACY = booleanPreferencesKey("builtin_seeded_v1")
    }

    override val settings: Flow<AppSettings> = context.dataStore.data.map { p ->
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
            scheduleInverse = p[Keys.SCHEDULE_INVERSE] ?: false,
            themeMode = p[Keys.THEME_MODE] ?: 0,
            dynamicColor = p[Keys.DYNAMIC_COLOR] ?: true,
            // 旧布尔标记 true 视为「旧版已 seed（1）」，避免老用户被当成新装重新补种
            builtinSeedVersion = p[Keys.BUILTIN_SEED_VERSION]
                ?: if (p[Keys.BUILTIN_SEEDED_LEGACY] == true) 1 else 0,
        )
    }

    override suspend fun current(): AppSettings = settings.first()

    override suspend fun setMasterEnabled(v: Boolean) {
        context.dataStore.edit { it[Keys.MASTER] = v }
    }

    suspend fun setPlaceholderEnabled(v: Boolean) = context.dataStore.edit { it[Keys.PLACEHOLDER] = v }

    /** 设置全局会话（暂停/专注）并刷新会话截止时间 */
    override suspend fun setSession(mode: Int, until: Long) {
        context.dataStore.edit {
            it[Keys.SESSION_MODE] = mode
            it[Keys.SESSION_UNTIL] = until
        }
    }

    override suspend fun clearSession() {
        setSession(SESSION_NONE, 0L)
    }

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

    @Deprecated("规则收敛后不再使用：高优先级穿透改为「新建规则」模板")
    suspend fun setHighPriorityBypass(v: Boolean) = context.dataStore.edit { it[Keys.HIGH_PRIORITY] = v }

    suspend fun setScheduleInverse(v: Boolean) = context.dataStore.edit { it[Keys.SCHEDULE_INVERSE] = v }

    @Deprecated("规则收敛后不再使用：勿扰联动由内置规则承载")
    suspend fun setDndLinked(v: Boolean) = context.dataStore.edit { it[Keys.DND_LINKED] = v }

    @Deprecated("规则收敛后不再使用：铃声联动改为新建规则模板")
    suspend fun setRingerLinked(v: Boolean) = context.dataStore.edit { it[Keys.RINGER_LINKED] = v }

    @Deprecated("规则收敛后不再使用：屏幕联动改为新建规则模板")
    suspend fun setScreenLinked(v: Boolean) = context.dataStore.edit { it[Keys.SCREEN_LINKED] = v }

    @Deprecated("规则收敛后不再使用：日历联动改为新建规则模板")
    suspend fun setCalendarLinked(v: Boolean) = context.dataStore.edit { it[Keys.CALENDAR_LINKED] = v }

    suspend fun setThemeMode(v: Int) = context.dataStore.edit { it[Keys.THEME_MODE] = v }

    suspend fun setDynamicColor(v: Boolean) = context.dataStore.edit { it[Keys.DYNAMIC_COLOR] = v }

    /** 记录内置规则 seed 代次：0=未 seed、1=旧版、2=当前版 */
    suspend fun setBuiltinSeedVersion(v: Int) = context.dataStore.edit {
        it[Keys.BUILTIN_SEED_VERSION] = v
    }
}
