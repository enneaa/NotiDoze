package com.notidoze.app

import android.app.Application
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.notidoze.app.data.AppDatabase
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * Room 迁移测试（11 → 12 → 13 → 14）。
 *
 * 手工构造旧版本数据库文件，再让 Room 带上真实 Migration 打开，
 * 校验新增列（originSilent / matchedRuleId / source / seedKey / seedVersion）
 * 与历史、详情字段都不丢。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class MigrationTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    @After
    fun tearDown() {
        context.deleteDatabase(DB_NAME)
    }

    @Test
    fun migrate11To14_keepsHistoryAndDetailFields() {
        createLegacyDatabase(version = 11, originSilent = false)

        withDatabase { db ->
            assertEquals(14, db.openHelper.readableDatabase.version)

            db.openHelper.readableDatabase.query(
                "SELECT key, title, text, reason, status, originSilent, matchedRuleId FROM notifications"
            ).use { c ->
                assertEquals(1, c.count)
                c.moveToFirst()
                assertEquals("k1", c.getString(0))
                assertEquals("标题", c.getString(1))
                assertEquals("正文", c.getString(2))
                assertEquals("rule_nap", c.getString(3))
                assertEquals(0, c.getInt(4))
                // 11 → 12 新增列：老数据默认 0（未知即视为原渠道有声）
                assertEquals(0, c.getInt(5))
                // 12 → 13 新增列：老数据默认 0（无命中规则）
                assertEquals(0, c.getInt(6))
            }
            assertEquals(1, countRules(db))
        }
    }

    @Test
    fun migrate12To14_preservesOriginSilentAndReason() {
        createLegacyDatabase(version = 12, originSilent = true)

        withDatabase { db ->
            assertEquals(14, db.openHelper.readableDatabase.version)

            db.openHelper.readableDatabase.query(
                "SELECT key, title, text, reason, originSilent, matchedRuleId, releaseAt FROM notifications"
            ).use { c ->
                assertEquals(1, c.count)
                c.moveToFirst()
                assertEquals("k1", c.getString(0))
                assertEquals("标题", c.getString(1))
                assertEquals("正文", c.getString(2))
                assertEquals("rule_nap", c.getString(3))
                // 12 已有的 originSilent 必须原样保留
                assertEquals(1, c.getInt(4))
                assertEquals(0, c.getInt(5))
                assertEquals(2_000L, c.getLong(6))
            }
            assertEquals(1, countRules(db))
        }
    }

    @Test
    fun migrate13To14_addsRuleSourceColumnsAsUser() {
        createLegacyDatabase(version = 13, originSilent = true)

        withDatabase { db ->
            assertEquals(14, db.openHelper.readableDatabase.version)
            db.openHelper.readableDatabase.query(
                "SELECT source, seedKey, seedVersion, packages, action FROM rules"
            ).use { c ->
                assertEquals(1, c.count)
                c.moveToFirst()
                // 13 → 14：老规则默认按用户规则处理，seed 字段为空
                assertEquals(0, c.getInt(0))
                assertTrue(c.isNull(1))
                assertTrue(c.isNull(2))
                assertEquals("com.example.app", c.getString(3))
                assertEquals(0, c.getInt(4))
            }
        }
    }

    /** 只写旧版本 schema 与一行样例数据，version 决定 Room 从哪一版开始升级 */
    private fun createLegacyDatabase(version: Int, originSilent: Boolean) {
        val file: File = context.getDatabasePath(DB_NAME)
        file.parentFile?.mkdirs()
        file.delete()
        val db = SQLiteDatabase.openOrCreateDatabase(file, null)
        db.execSQL(NOTIFICATIONS_V11)
        NOTIFICATION_INDICES.forEach(db::execSQL)
        db.execSQL(RULES_V12)
        db.execSQL(
            "INSERT INTO notifications (key, packageName, appName, title, text, bigText, category, " +
                "postedAt, releaseAt, releasedAt, status, muted, burst, reason) VALUES " +
                "('k1', 'com.example.app', 'Example', '标题', '正文', NULL, 'msg', " +
                "1000, 2000, 0, 0, 0, 0, 'rule_nap')"
        )
        if (originSilent) {
            db.execSQL("ALTER TABLE notifications ADD COLUMN originSilent INTEGER NOT NULL DEFAULT 0")
            db.execSQL("UPDATE notifications SET originSilent = 1")
        }
        // 13 版 schema 已包含 matchedRuleId（12 → 13 迁移的产物）
        if (version >= 13) {
            db.execSQL("ALTER TABLE notifications ADD COLUMN matchedRuleId INTEGER NOT NULL DEFAULT 0")
        }
        db.execSQL(
            "INSERT INTO rules (enabled, packages, keyword, regexEnabled, matchScope, categories, " +
                "systemCondition, burstWindowMin, burstCount, appDefault, action, intervalMinutes, " +
                "windowMode, windowStartMin, windowEndMin, createdAt) VALUES " +
                "(1, 'com.example.app', '', 0, 0, '', 0, NULL, NULL, 0, 0, 30, 0, NULL, NULL, 1)"
        )
        db.version = version
        db.close()
    }

    private fun withDatabase(block: (AppDatabase) -> Unit) {
        val db = Room.databaseBuilder(context, AppDatabase::class.java, DB_NAME)
            .addMigrations(
                AppDatabase.MIGRATION_11_12,
                AppDatabase.MIGRATION_12_13,
                AppDatabase.MIGRATION_13_14,
            )
            .allowMainThreadQueries()
            .build()
        try {
            // 触发打开与升级
            db.openHelper.readableDatabase
            block(db)
        } finally {
            db.close()
        }
    }

    private fun countRules(db: AppDatabase): Int =
        db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM rules").use { c ->
            c.moveToFirst()
            c.getInt(0)
        }

    private companion object {
        const val DB_NAME = "migration-test.db"

        /** 11 版 notifications：没有 originSilent，也没有 matchedRuleId */
        val NOTIFICATIONS_V11 = """
            CREATE TABLE IF NOT EXISTS `notifications` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `key` TEXT NOT NULL,
                `packageName` TEXT NOT NULL,
                `appName` TEXT NOT NULL,
                `title` TEXT NOT NULL,
                `text` TEXT NOT NULL,
                `bigText` TEXT,
                `category` TEXT,
                `postedAt` INTEGER NOT NULL,
                `releaseAt` INTEGER NOT NULL,
                `releasedAt` INTEGER NOT NULL,
                `status` INTEGER NOT NULL,
                `muted` INTEGER NOT NULL,
                `burst` INTEGER NOT NULL,
                `reason` TEXT
            )
        """.trimIndent()

        val NOTIFICATION_INDICES = listOf(
            "CREATE INDEX IF NOT EXISTS `index_notifications_key` ON `notifications` (`key`)",
            "CREATE INDEX IF NOT EXISTS `index_notifications_status` ON `notifications` (`status`)",
            "CREATE INDEX IF NOT EXISTS `index_notifications_postedAt` ON `notifications` (`postedAt`)",
            "CREATE INDEX IF NOT EXISTS `index_notifications_packageName_postedAt` " +
                "ON `notifications` (`packageName`, `postedAt`)",
        )

        /** rules 表从 11 到 13 没有变化 */
        val RULES_V12 = """
            CREATE TABLE IF NOT EXISTS `rules` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `enabled` INTEGER NOT NULL,
                `packages` TEXT NOT NULL,
                `keyword` TEXT NOT NULL,
                `regexEnabled` INTEGER NOT NULL,
                `matchScope` INTEGER NOT NULL,
                `categories` TEXT NOT NULL,
                `systemCondition` INTEGER NOT NULL,
                `burstWindowMin` INTEGER,
                `burstCount` INTEGER,
                `appDefault` INTEGER NOT NULL,
                `action` INTEGER NOT NULL,
                `intervalMinutes` INTEGER,
                `windowMode` INTEGER NOT NULL,
                `windowStartMin` INTEGER,
                `windowEndMin` INTEGER,
                `createdAt` INTEGER NOT NULL
            )
        """.trimIndent()
    }
}
