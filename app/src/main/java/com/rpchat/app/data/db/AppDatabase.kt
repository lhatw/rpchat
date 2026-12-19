package com.rpchat.app.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.rpchat.app.data.model.MessageRole

class Converters {
    @androidx.room.TypeConverter
    fun roleToString(role: MessageRole): String = role.name

    @androidx.room.TypeConverter
    fun stringToRole(value: String): MessageRole =
        runCatching { MessageRole.valueOf(value) }.getOrDefault(MessageRole.USER)
}

/** v1 → v2：会话表增加独立设置字段；新增 memories 表 */
val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE sessions ADD COLUMN use_session_override INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE sessions ADD COLUMN override_profile_id TEXT")
        db.execSQL("ALTER TABLE sessions ADD COLUMN override_model TEXT")
        db.execSQL("ALTER TABLE sessions ADD COLUMN temperature REAL")
        db.execSQL("ALTER TABLE sessions ADD COLUMN top_p REAL")
        db.execSQL("ALTER TABLE sessions ADD COLUMN max_tokens INTEGER")
        db.execSQL("ALTER TABLE sessions ADD COLUMN context_messages INTEGER")
        db.execSQL("ALTER TABLE sessions ADD COLUMN session_memory_doc TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE sessions ADD COLUMN rag_enabled INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE sessions ADD COLUMN rag_top_k INTEGER NOT NULL DEFAULT 3")
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS memories (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "character_id INTEGER NOT NULL DEFAULT 0, " +
                "session_id INTEGER NOT NULL DEFAULT 0, " +
                "content TEXT NOT NULL, " +
                "category TEXT NOT NULL DEFAULT '', " +
                "enabled INTEGER NOT NULL DEFAULT 1, " +
                "created_at INTEGER NOT NULL, " +
                "updated_at INTEGER NOT NULL)"
        )
        // 注意：不要在此创建 Entity 未声明的索引，否则 Room 迁移后 schema 校验会失败导致启动崩溃
    }
}

/** v2 → v3：会话增加上下文策略/预算/工具开关；新增 context_summaries、skills 表 */
val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE sessions ADD COLUMN context_strategy INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE sessions ADD COLUMN token_budget INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE sessions ADD COLUMN tools_enabled INTEGER NOT NULL DEFAULT 0")
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS context_summaries (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "session_id INTEGER NOT NULL, " +
                "level INTEGER NOT NULL DEFAULT 0, " +
                "start_msg_id INTEGER NOT NULL DEFAULT 0, " +
                "end_msg_id INTEGER NOT NULL DEFAULT 0, " +
                "content TEXT NOT NULL, " +
                "token_estimate INTEGER NOT NULL DEFAULT 0, " +
                "created_at INTEGER NOT NULL)"
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS skills (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "name TEXT NOT NULL, " +
                "description TEXT NOT NULL DEFAULT '', " +
                "path TEXT NOT NULL, " +
                "enabled INTEGER NOT NULL DEFAULT 0, " +
                "builtin INTEGER NOT NULL DEFAULT 0, " +
                "created_at INTEGER NOT NULL)"
        )
    }
}

/** v3 → v4：会话增加记忆助手专用 API 配置 id */
val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE sessions ADD COLUMN memory_profile_id TEXT")
    }
}

/** v4 → v5：会话增加上次总结消息 id（增量记忆助手节点） */
val MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE sessions ADD COLUMN last_summary_msg_id INTEGER NOT NULL DEFAULT 0")
    }
}

/** v5 → v6：会话增加各功能专用 API 配置与检索方式 */
val MIGRATION_5_6 = object : Migration(5, 6) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE sessions ADD COLUMN embedding_profile_id TEXT")
        db.execSQL("ALTER TABLE sessions ADD COLUMN tts_profile_id TEXT")
        db.execSQL("ALTER TABLE sessions ADD COLUMN image_profile_id TEXT")
        db.execSQL("ALTER TABLE sessions ADD COLUMN retrieval_mode INTEGER NOT NULL DEFAULT 0")
    }
}

/** v6 → v7：角色增加聊天背景（图片或预设颜色） */
val MIGRATION_6_7 = object : Migration(6, 7) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE characters ADD COLUMN background_uri TEXT")
        db.execSQL("ALTER TABLE characters ADD COLUMN background_color TEXT")
    }
}

/** v7 → v8：新增酒馆预设表 */
val MIGRATION_7_8 = object : Migration(7, 8) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS presets (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "name TEXT NOT NULL, " +
                "scope INTEGER NOT NULL DEFAULT 0, " +
                "owner_id INTEGER NOT NULL DEFAULT 0, " +
                "temperature REAL, " +
                "top_p REAL, " +
                "top_k INTEGER, " +
                "max_tokens INTEGER, " +
                "presence_penalty REAL, " +
                "frequency_penalty REAL, " +
                "repetition_penalty REAL, " +
                "prompt_template TEXT NOT NULL DEFAULT '', " +
                "enabled INTEGER NOT NULL DEFAULT 1, " +
                "raw_json TEXT NOT NULL DEFAULT '', " +
                "created_at INTEGER NOT NULL)"
        )
    }
}

/** v8 → v9：会话增加角色状态面板字段（开关 / 字段定义 / 当前状态） */
val MIGRATION_8_9 = object : Migration(8, 9) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE sessions ADD COLUMN state_enabled INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE sessions ADD COLUMN state_schema TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE sessions ADD COLUMN state_json TEXT NOT NULL DEFAULT ''")
    }
}

@Database(
    entities = [CharacterEntity::class, SessionEntity::class, MessageEntity::class, MemoryEntity::class,
        SummaryEntity::class, SkillEntity::class, PresetEntity::class],
    version = 9,
    exportSchema = false
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun characterDao(): CharacterDao
    abstract fun sessionDao(): SessionDao
    abstract fun messageDao(): MessageDao
    abstract fun memoryDao(): MemoryDao
    abstract fun summaryDao(): SummaryDao
    abstract fun skillDao(): SkillDao
    abstract fun presetDao(): PresetDao

    companion object {
        @Volatile
        private var instance: AppDatabase? = null

        fun get(context: Context): AppDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "rpchat.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9)
                    // 兜底：遇到无法处理的旧版本数据库时重建，避免启动崩溃（本机测试可接受）
                    .fallbackToDestructiveMigration()
                    .build().also { instance = it }
            }
    }
}
