package com.notidoze.app.data

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [NotificationEntity::class, RuleEntity::class],
    version = 13,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun digestDao(): DigestDao
    abstract fun ruleDao(): RuleDao

    companion object {
        /** 11 → 12：新增原渠道静音标记（叫醒时用于选择有声 / 静默渠道） */
        val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE notifications ADD COLUMN originSilent INTEGER NOT NULL DEFAULT 0"
                )
            }
        }

        /** 12 → 13：新增命中规则 id，用于历史详情可解释展示 */
        val MIGRATION_12_13 = object : Migration(12, 13) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE notifications ADD COLUMN matchedRuleId INTEGER NOT NULL DEFAULT 0"
                )
            }
        }
    }
}
