package com.notidoze.app.application.port

import com.notidoze.app.domain.model.AppSettings
import com.notidoze.app.domain.model.AppSummary
import com.notidoze.app.domain.model.Decision
import com.notidoze.app.domain.model.NotificationRecord
import com.notidoze.app.domain.model.NotificationSnapshot
import com.notidoze.app.domain.model.RecordStatus
import com.notidoze.app.domain.model.ReleaseBatch
import com.notidoze.app.domain.model.Rule
import com.notidoze.app.domain.model.RuleDraft
import com.notidoze.app.domain.model.SystemState
import kotlinx.coroutines.flow.Flow

/** 通知记录仓储：UI 与用例只依赖该接口，Room 适配在 data 层 */
interface NotificationRepository {

    fun observePending(): Flow<List<NotificationRecord>>

    fun observeRecent(): Flow<List<NotificationRecord>>

    fun observePassed(): Flow<List<NotificationRecord>>

    fun observeReleased(): Flow<List<NotificationRecord>>

    fun observeAllMessages(): Flow<List<NotificationRecord>>

    fun observeAppMessages(packageName: String): Flow<List<NotificationRecord>>

    fun observeAppSummaries(): Flow<List<AppSummary>>

    fun observeNappingCount(): Flow<Int>

    suspend fun record(record: NotificationRecord): Long

    suspend fun update(record: NotificationRecord)

    suspend fun due(now: Long): List<NotificationRecord>

    suspend fun byIds(ids: List<Long>): List<NotificationRecord>

    suspend fun nextReleaseAt(): Long?

    suspend fun pendingIds(): List<Long>

    suspend fun pendingCount(): Int

    /** 再打盹：重新入队（可用于撤销清除、延长打盹、把已叫醒的拉回队列） */
    suspend fun snooze(ids: List<Long>, releaseAt: Long)

    suspend fun markReleased(ids: List<Long>, at: Long)

    /** 原应用撤回：仅把还在打盹的记录标记为已撤回 */
    suspend fun markWithdrawn(key: String)

    /** 丢弃：把指定记录标记为已清除 */
    suspend fun markDiscarded(ids: List<Long>)

    suspend fun deleteByStatus(status: RecordStatus)

    suspend fun deleteByIds(ids: List<Long>)

    suspend fun purgeOlderThan(before: Long)

    /** 防轰炸：统计某应用在窗口内的通知条数（含全部状态） */
    suspend fun countByPackageSince(packageName: String, since: Long): Int

    /** 防轰炸锚点：同应用仍在打盹且由防轰炸触发的最新叫醒时间 */
    suspend fun burstAnchorReleaseAt(packageName: String): Long?

    /** 会话重锚：把仍按旧截止时间排队的通知改到新截止时间 */
    suspend fun reanchorQueue(fromReleaseAt: Long, toReleaseAt: Long)
}

/** 规则仓储：编辑形态与决策形态都从这里取 */
interface RuleRepository {

    fun observeDrafts(): Flow<List<RuleDraft>>

    suspend fun drafts(): List<RuleDraft>

    /** 决策用规则：自定义/内置在前，应用默认行为在后；带 2s 进程内缓存 */
    suspend fun decisionRules(): List<Rule>

    suspend fun appDefaultFor(packageName: String): RuleDraft?

    /** 应用默认行为（消息页按应用设置的兜底动作），规则页只读展示 */
    fun observeAppDefaults(): Flow<List<RuleDraft>>

    /** 按 id 取一条规则（详情里区分内置 / 自定义） */
    suspend fun draftById(id: Long): RuleDraft?

    /** 命中规则在规则列表中的序号（1 起；规则已被删除返回 0），用于详情展示，避免暴露数据库 id */
    suspend fun ordinalOf(id: Long): Int

    suspend fun save(draft: RuleDraft): Long

    suspend fun saveAll(drafts: List<RuleDraft>)

    suspend fun delete(id: Long)

    suspend fun deleteAppDefault(packageName: String)

    fun invalidate()
}

/** 决策端口：RuleEngine 是该端口的门面实现 */
fun interface DecisionPort {
    suspend fun decide(snapshot: NotificationSnapshot, settings: AppSettings, now: Long): Decision
}

/** 系统状态一次性采样（通知渠道/音频/电源/日历/刷屏计数） */
interface SystemStateSampler {
    suspend fun sample(
        snapshot: NotificationSnapshot,
        now: Long,
        burstWindows: Set<Int>,
        includeBurstAnchor: Boolean,
    ): SystemState
}

/** 日历能力 */
interface CalendarGateway {
    fun hasPermission(): Boolean

    /** 当前忙碌日程的结束时刻；无忙碌日程或无权限返回 null */
    fun busyUntil(now: Long): Long?
}

/** 闹钟能力（精确闹钟不可用时自动降级） */
interface AlarmScheduler {

    /** 排下一次叫醒；null 表示取消 */
    suspend fun scheduleAt(triggerAt: Long?)

    /** 2 秒后的自检闹钟（requestCode 独立，不影响真实叫醒） */
    fun selfTest()

    val lastSetAt: Long
    val lastTargetAt: Long
    val lastTriggerAt: Long
}

/** 叫醒送达：逐条还原或合并摘要 */
interface WakeUpPresenter {

    /** true = 已送达；false = 通知权限被关闭或发送被拒 */
    suspend fun present(batch: ReleaseBatch): Boolean

    fun cancelDelivered(id: Long)

    fun cancelSummary()
}

/** 外部展示刷新：占位通知 + 桌面小部件 */
interface DisplayPort {
    suspend fun refresh()
}

/** 撤下原通知并校验（由监听服务实现） */
interface NotificationCanceller {
    suspend fun cancelAndVerify(key: String): Boolean
}

/** 原通知跳转意图的内存缓存 */
interface IntentMemorizer {
    fun remember(key: String, contentIntent: Any?)

    fun get(key: String): Any?

    fun forget(keys: List<String>)
}

/** 权限快照：首页/设置/诊断共用同一来源 */
data class PermissionSnapshot(
    val listener: Boolean,
    val notificationPost: Boolean,
    val exactAlarm: Boolean,
    /** 已忽略电池优化（后台运行不受限） */
    val batteryUnrestricted: Boolean,
    val calendar: Boolean,
) {
    /** 必需项是否齐全（监听 / 通知 / 精确闹钟） */
    val requiredGranted: Boolean get() = listener && notificationPost && exactAlarm
}

interface PermissionGateway {
    fun snapshot(): PermissionSnapshot
}

/**
 * 设置读写端口：application 只依赖该接口，DataStore 实现放在 data 层。
 * 只暴露用例真正需要的读写面，选项级 setter 仍留在 data 实现上。
 */
interface SettingsPort {
    val settings: Flow<AppSettings>

    suspend fun current(): AppSettings

    suspend fun setMasterEnabled(v: Boolean)

    suspend fun setSession(mode: Int, until: Long)

    suspend fun clearSession()
}
