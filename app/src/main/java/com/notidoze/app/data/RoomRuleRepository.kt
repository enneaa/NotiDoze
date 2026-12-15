package com.notidoze.app.data

import androidx.room.withTransaction
import com.notidoze.app.application.port.RuleRepository
import com.notidoze.app.domain.model.Rule
import com.notidoze.app.domain.model.RuleDraft
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * Room 适配：规则查询/保存，并对决策用规则做 2s 进程内缓存
 * （每条通知不必重复查库；保存/删除后立即失效）。
 */
class RoomRuleRepository(database: AppDatabase) : RuleRepository {

    private val db = database
    private val dao = database.ruleDao()

    @Volatile private var cachedRules: List<Rule> = emptyList()
    @Volatile private var cachedAt = 0L

    override fun observeDrafts(): Flow<List<RuleDraft>> =
        dao.allFlow().map { list -> list.map { it.toDraft() } }

    override suspend fun drafts(): List<RuleDraft> = dao.all().map { it.toDraft() }

    override suspend fun decisionRules(): List<Rule> {
        val now = System.currentTimeMillis()
        if (now - cachedAt > CACHE_TTL_MS) {
            cachedRules = (dao.all() + dao.appDefaults()).map { it.toRule() }
            cachedAt = now
        }
        return cachedRules
    }

    override suspend fun appDefaultFor(packageName: String): RuleDraft? =
        dao.appDefaultFor(packageName)?.toDraft()

    override fun observeAppDefaults(): Flow<List<RuleDraft>> =
        dao.appDefaultsFlow().map { list -> list.map { it.toDraft() } }

    override suspend fun draftById(id: Long): RuleDraft? = dao.byId(id)?.toDraft()

    override suspend fun ordinalOf(id: Long): Int {
        if (id <= 0) return 0
        val index = dao.all().indexOfFirst { it.id == id }
        return if (index < 0) 0 else index + 1
    }

    override suspend fun save(draft: RuleDraft): Long {
        val id = dao.put(draft.toEntity())
        invalidate()
        return id
    }

    override suspend fun saveAll(drafts: List<RuleDraft>) {
        db.withTransaction { drafts.forEach { dao.put(it.toEntity()) } }
        invalidate()
    }

    override suspend fun delete(id: Long) {
        dao.deleteById(id)
        invalidate()
    }

    override suspend fun deleteAppDefault(packageName: String) {
        dao.deleteAppDefault(packageName)
        invalidate()
    }

    override fun invalidate() {
        cachedAt = 0L
    }

    private companion object {
        const val CACHE_TTL_MS = 2_000L
    }
}
