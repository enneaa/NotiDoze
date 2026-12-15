package com.notidoze.app.data

import com.notidoze.app.application.port.NotificationRepository
import com.notidoze.app.domain.model.AppSummary
import com.notidoze.app.domain.model.NotificationRecord
import com.notidoze.app.domain.model.RecordStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Room 适配：把实体映射成领域记录，UI/用例不再直接接触 Dao */
class RoomNotificationRepository(private val dao: DigestDao) : NotificationRepository {

    override fun observePending(): Flow<List<NotificationRecord>> =
        dao.pendingFlow().mapRecords()

    override fun observeRecent(): Flow<List<NotificationRecord>> =
        dao.recentFlow().mapRecords()

    override fun observePassed(): Flow<List<NotificationRecord>> =
        dao.passedFlow().mapRecords()

    override fun observeReleased(): Flow<List<NotificationRecord>> =
        dao.releasedFlow().mapRecords()

    override fun observeAllMessages(): Flow<List<NotificationRecord>> =
        dao.allMessagesFlow().mapRecords()

    override fun observeAppMessages(packageName: String): Flow<List<NotificationRecord>> =
        dao.appMessagesFlow(packageName).mapRecords()

    override fun observeAppSummaries(): Flow<List<AppSummary>> =
        dao.appSummariesFlow().map { rows -> rows.map { it.toSummary() } }

    override fun observeNappingCount(): Flow<Int> = dao.nappingCount()

    override suspend fun record(record: NotificationRecord): Long =
        dao.record(record.toEntity())

    override suspend fun update(record: NotificationRecord) = dao.update(record.toEntity())

    override suspend fun due(now: Long): List<NotificationRecord> =
        dao.due(now).map { it.toRecord() }

    override suspend fun byIds(ids: List<Long>): List<NotificationRecord> =
        dao.byIds(ids).map { it.toRecord() }

    override suspend fun nextReleaseAt(): Long? = dao.nextReleaseAt()

    override suspend fun pendingIds(): List<Long> = dao.pendingIds()

    override suspend fun pendingCount(): Int = dao.pendingCount()

    override suspend fun snooze(ids: List<Long>, releaseAt: Long) = dao.snooze(ids, releaseAt)

    override suspend fun markReleased(ids: List<Long>, at: Long) = dao.markReleased(ids, at)

    override suspend fun markWithdrawn(key: String) = dao.markCancelled(key)

    override suspend fun markDiscarded(ids: List<Long>) = dao.markCancelledByIds(ids)

    override suspend fun deleteByStatus(status: RecordStatus) = dao.deleteByStatus(status.code)

    override suspend fun deleteByIds(ids: List<Long>) = dao.deleteByIds(ids)

    override suspend fun purgeOlderThan(before: Long) = dao.purgeOlderThan(before)

    override suspend fun countByPackageSince(packageName: String, since: Long): Int =
        dao.countByPackageSince(packageName, since)

    override suspend fun burstAnchorReleaseAt(packageName: String): Long? =
        dao.burstAnchor(packageName)?.releaseAt

    override suspend fun reanchorQueue(fromReleaseAt: Long, toReleaseAt: Long) =
        dao.reanchorQueue(fromReleaseAt, toReleaseAt)

    private fun Flow<List<NotificationEntity>>.mapRecords(): Flow<List<NotificationRecord>> =
        map { list -> list.map { it.toRecord() } }
}
