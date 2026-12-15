package com.notidoze.app.data

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [NotificationEntity::class, RuleEntity::class],
    version = 14,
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

        /**
         * 13 → 14：规则收敛（内置规则显性化）
         * - source：0=用户 1=内置，内置规则不可删除
         * - seedKey：内置规则稳定标识，跨版本识别同一条内置
         * - seedVersion：行级 seed 代次（0/1/2），支持只升级某条内置
         * 老数据默认 source=0、seedKey/seedVersion 为 NULL，随后由启动迁移按字段指纹整理。
         */
        val MIGRATION_13_14 = object : Migration(13, 14) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE rules ADD COLUMN source INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE rules ADD COLUMN seedKey TEXT")
                db.execSQL("ALTER TABLE rules ADD COLUMN seedVersion INTEGER")
            }
        }
    }
}
