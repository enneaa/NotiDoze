package com.notidoze.app.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface DigestDao {

    @Insert
    suspend fun insert(n: NotificationEntity): Long

    @Update
    suspend fun update(n: NotificationEntity)

    /**
     * 全量记录入口：
     * - 同一 key 已有“打盹中”的记录 → 原地更新（应用刷新通知场景）
     * - 同 key 重新判定为放行/清除 → 以最新结果为准，避免记录与实际状态不符
     * - 旧记录已完成（已放行/已叫醒/已撤回）→ 保留历史，插入新记录
     */
    @Transaction
    suspend fun record(n: NotificationEntity): Long {
        val existing = latestByKey(n.key)
        if (existing != null && existing.status == STATUS_NAPPING) {
            update(
                existing.copy(
                    appName = n.appName,
                    title = n.title,
                    text = n.text,
                    bigText = n.bigText,
                    category = n.category,
                    postedAt = n.postedAt,
                    releaseAt = n.releaseAt,
                    status = n.status,
                    muted = n.muted,
                    originSilent = n.originSilent,
                    burst = n.burst,
                    reason = n.reason,
                    matchedRuleId = n.matchedRuleId,
                )
            )
            return existing.id
        }
        return insert(n)
    }

    @Query("SELECT * FROM notifications WHERE key = :key ORDER BY id DESC LIMIT 1")
    suspend fun latestByKey(key: String): NotificationEntity?

    @Query("SELECT * FROM notifications WHERE status = 0 ORDER BY postedAt DESC, id DESC")
    fun pendingFlow(): Flow<List<NotificationEntity>>

    @Query("SELECT * FROM notifications WHERE status = 0 AND releaseAt <= :now ORDER BY releaseAt")
    suspend fun due(now: Long): List<NotificationEntity>

    @Query("SELECT * FROM notifications WHERE id IN (:ids)")
    suspend fun byIds(ids: List<Long>): List<NotificationEntity>

    @Query("SELECT MIN(releaseAt) FROM notifications WHERE status = 0")
    suspend fun nextReleaseAt(): Long?

    @Query("SELECT id FROM notifications WHERE status = 0")
    suspend fun pendingIds(): List<Long>

    /** 会话重锚：专注延长时把按旧截止时间排队项改到新截止时间 */
    @Query("UPDATE notifications SET releaseAt = :toReleaseAt WHERE status = 0 AND releaseAt = :fromReleaseAt")
    suspend fun reanchorQueue(fromReleaseAt: Long, toReleaseAt: Long)

    /** 再打盹：重新入队（可用于延长打盹，也可把已叫醒的重新拉回打盹） */
    @Query("UPDATE notifications SET status = 0, releaseAt = :releaseAt WHERE id IN (:ids)")
    suspend fun snooze(ids: List<Long>, releaseAt: Long)

    /** 幂等：只把仍在打盹的记录标记为已叫醒，重复触发不会二次覆盖 */
    @Query("UPDATE notifications SET status = 2, releasedAt = :at WHERE id IN (:ids) AND status = 0")
    suspend fun markReleased(ids: List<Long>, at: Long)

    /** 原应用撤回：仅把还在打盹的记录标记为已撤回 */
    @Query("UPDATE notifications SET status = 3 WHERE key = :key AND status = 0")
    suspend fun markCancelled(key: String)

    /** 丢弃：把指定记录标记为已消除（首页清空打盹队列） */
    @Query("UPDATE notifications SET status = 3, reason = 'discard' WHERE id IN (:ids)")
    suspend fun markCancelledByIds(ids: List<Long>)

    /** 按状态清空记录（已放行 / 已叫醒） */
    @Query("DELETE FROM notifications WHERE status = :status")
    suspend fun deleteByStatus(status: Int)

    /** 多选删除历史记录 */
    @Query("DELETE FROM notifications WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<Long>)

    /** 消息列表：打盹中 / 已放行 / 已叫醒合并，按到达时间倒序 */
    @Query(
        "SELECT * FROM notifications WHERE status IN (0, 1, 2, 3) " +
            "ORDER BY postedAt DESC LIMIT 1000"
    )
    fun recentFlow(): Flow<List<NotificationEntity>>

    @Query("SELECT * FROM notifications WHERE status = 1 ORDER BY postedAt DESC LIMIT 500")
    fun passedFlow(): Flow<List<NotificationEntity>>

    @Query("SELECT * FROM notifications WHERE status = 2 ORDER BY releasedAt DESC LIMIT 500")
    fun releasedFlow(): Flow<List<NotificationEntity>>

    @Query("SELECT COUNT(*) FROM notifications WHERE status = 0")
    fun nappingCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM notifications WHERE status = 0")
    suspend fun pendingCount(): Int

    /** 防轰炸：统计某应用在窗口内的通知条数（含全部状态） */
    @Query("SELECT COUNT(*) FROM notifications WHERE packageName = :pkg AND postedAt >= :since")
    suspend fun countByPackageSince(pkg: String, since: Long): Int

    /**
     * 防轰炸锚点：同应用仍在打盹且由防轰炸触发的最新一条记录。
     * 后续刷屏通知复用它已排定的叫醒时间，形成同一叫醒窗口。
     */
    @Query(
        "SELECT * FROM notifications WHERE packageName = :pkg AND status = 0 AND burst = 1 " +
            "ORDER BY releaseAt DESC LIMIT 1"
    )
    suspend fun burstAnchor(pkg: String): NotificationEntity?

    @Query("SELECT COUNT(*) FROM notifications WHERE status = :status AND postedAt >= :since")
    fun countSince(status: Int, since: Long): Flow<Int>

    /** 消息页：按应用聚合，最近有消息的排在前面 */
    @Query(
        "SELECT packageName, MAX(appName) AS appName, COUNT(*) AS total, MAX(postedAt) AS lastAt, " +
            "SUM(CASE WHEN status = 0 THEN 1 ELSE 0 END) AS napping " +
            "FROM notifications GROUP BY packageName ORDER BY lastAt DESC"
    )
    fun appSummariesFlow(): Flow<List<AppSummaryRow>>

    /** 某应用下的全部消息 */
    @Query("SELECT * FROM notifications WHERE packageName = :pkg ORDER BY postedAt DESC LIMIT 500")
    fun appMessagesFlow(pkg: String): Flow<List<NotificationEntity>>

    /** 全部消息（含已清除） */
    @Query("SELECT * FROM notifications ORDER BY postedAt DESC LIMIT 1000")
    fun allMessagesFlow(): Flow<List<NotificationEntity>>

    /** 清理历史：只删已放行 / 已叫醒，打盹中的记录必须保留 */
    @Query("DELETE FROM notifications WHERE postedAt < :before AND status IN (1, 2)")
    suspend fun purgeOlderThan(before: Long)
}

/** 消息页应用聚合行（Room 投影） */
data class AppSummaryRow(
    val packageName: String,
    val appName: String,
    val total: Int,
    val lastAt: Long,
    val napping: Int,
)

@Dao
interface RuleDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(rule: RuleEntity): Long

    /** 自定义规则（应用默认行为不参与规则列表排序） */
    @Query("SELECT * FROM rules WHERE appDefault = 0 ORDER BY createdAt, id")
    suspend fun all(): List<RuleEntity>

    @Query("SELECT * FROM rules WHERE appDefault = 0 ORDER BY createdAt, id")
    fun allFlow(): Flow<List<RuleEntity>>

    @Query("SELECT * FROM rules WHERE id = :id")
    suspend fun byId(id: Long): RuleEntity?

    @Query("SELECT * FROM rules WHERE appDefault = 1")
    suspend fun appDefaults(): List<RuleEntity>

    /** 应用默认行为：规则页「应用默认行为」小节数据源 */
    @Query("SELECT * FROM rules WHERE appDefault = 1 ORDER BY packages")
    fun appDefaultsFlow(): Flow<List<RuleEntity>>

    @Query("SELECT * FROM rules WHERE appDefault = 1 AND packages = :pkg LIMIT 1")
    suspend fun appDefaultFor(pkg: String): RuleEntity?

    @Query("DELETE FROM rules WHERE appDefault = 1 AND packages = :pkg")
    suspend fun deleteAppDefault(pkg: String)

    @Query("DELETE FROM rules WHERE id = :id")
    suspend fun deleteById(id: Long)
}
