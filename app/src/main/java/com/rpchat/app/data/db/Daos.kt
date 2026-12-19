package com.rpchat.app.data.db

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface CharacterDao {
    @Query("SELECT * FROM characters ORDER BY updated_at DESC")
    fun getAll(): Flow<List<CharacterEntity>>

    @Query("SELECT * FROM characters")
    suspend fun getAllOnce(): List<CharacterEntity>

    @Query("SELECT * FROM characters WHERE id = :id")
    suspend fun getById(id: Long): CharacterEntity?

    @Query("SELECT * FROM characters WHERE id = :id")
    fun getByIdFlow(id: Long): Flow<CharacterEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: CharacterEntity): Long

    @Update
    suspend fun update(entity: CharacterEntity)

    @Delete
    suspend fun delete(entity: CharacterEntity)

    @Query("DELETE FROM characters WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM characters")
    suspend fun deleteAll()
}

@Dao
interface SessionDao {
    @Query("SELECT * FROM sessions ORDER BY pinned DESC, updated_at DESC")
    fun getAll(): Flow<List<SessionEntity>>

    @Query("SELECT * FROM sessions")
    suspend fun getAllOnce(): List<SessionEntity>

    @Query("SELECT * FROM sessions WHERE character_id = :characterId ORDER BY updated_at DESC")
    fun getByCharacter(characterId: Long): Flow<List<SessionEntity>>

    @Query("SELECT * FROM sessions WHERE character_id = :characterId")
    suspend fun getByCharacterOnce(characterId: Long): List<SessionEntity>

    @Query("SELECT * FROM sessions WHERE id = :id")
    suspend fun getById(id: Long): SessionEntity?

    @Query("SELECT * FROM sessions WHERE id = :id")
    fun getByIdFlow(id: Long): Flow<SessionEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: SessionEntity): Long

    @Update
    suspend fun update(entity: SessionEntity)

    @Delete
    suspend fun delete(entity: SessionEntity)

    @Query("DELETE FROM sessions WHERE character_id = :characterId")
    suspend fun deleteByCharacter(characterId: Long)

    @Query("UPDATE sessions SET pinned = :pinned WHERE id = :id")
    suspend fun setPinned(id: Long, pinned: Boolean)

    @Query("UPDATE sessions SET title = :title, note = :note, updated_at = :updatedAt WHERE id = :id")
    suspend fun updateMeta(id: Long, title: String, note: String, updatedAt: Long)

    @Query("UPDATE sessions SET use_session_override = :enabled, override_profile_id = :profileId, " +
            "override_model = :model, temperature = :temperature, top_p = :topP, max_tokens = :maxTokens, " +
            "context_messages = :contextMessages, session_memory_doc = :memoryDoc, rag_enabled = :ragEnabled, " +
            "rag_top_k = :ragTopK, updated_at = :updatedAt WHERE id = :id")
    suspend fun updateSessionConfig(
        id: Long, enabled: Boolean, profileId: String?, model: String?,
        temperature: Float?, topP: Float?, maxTokens: Int?, contextMessages: Int?,
        memoryDoc: String, ragEnabled: Boolean, ragTopK: Int, updatedAt: Long
    )

    @Query("UPDATE sessions SET context_strategy = :strategy, token_budget = :budget, tools_enabled = :tools, updated_at = :updatedAt WHERE id = :id")
    suspend fun updateContextTools(id: Long, strategy: Int, budget: Int, tools: Boolean, updatedAt: Long)

    @Query("UPDATE sessions SET memory_profile_id = :profileId WHERE id = :id")
    suspend fun setMemoryProfile(id: Long, profileId: String?)

    @Query("UPDATE sessions SET last_summary_msg_id = :msgId WHERE id = :id")
    suspend fun setLastSummaryMsgId(id: Long, msgId: Long)

    @Query("UPDATE sessions SET state_enabled = :enabled, state_schema = :schema WHERE id = :id")
    suspend fun updateStateConfig(id: Long, enabled: Boolean, schema: String)

    @Query("UPDATE sessions SET state_json = :json WHERE id = :id")
    suspend fun setStateJson(id: Long, json: String)

    @Query("UPDATE sessions SET memory_profile_id = :memoryId, embedding_profile_id = :embeddingId, " +
            "tts_profile_id = :ttsId, image_profile_id = :imageId, retrieval_mode = :mode WHERE id = :id")
    suspend fun setFunctionProfiles(
        id: Long, memoryId: String?, embeddingId: String?, ttsId: String?, imageId: String?, mode: Int
    )

    @Query("DELETE FROM sessions")
    suspend fun deleteAll()
}

@Dao
interface MessageDao {
    @Query("SELECT * FROM messages WHERE session_id = :sessionId ORDER BY id ASC")
    fun getBySession(sessionId: Long): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages WHERE session_id = :sessionId ORDER BY id ASC")
    suspend fun getBySessionOnce(sessionId: Long): List<MessageEntity>

    @Query("SELECT * FROM messages WHERE id = :id")
    suspend fun getById(id: Long): MessageEntity?

    @Query("SELECT * FROM messages WHERE session_id = :sessionId AND id > :afterId ORDER BY id ASC")
    suspend fun getAfterOnce(sessionId: Long, afterId: Long): List<MessageEntity>

    @Query("SELECT * FROM messages ORDER BY id ASC")
    suspend fun getAllOnce(): List<MessageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: MessageEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(entities: List<MessageEntity>)

    @Update
    suspend fun update(entity: MessageEntity)

    @Delete
    suspend fun delete(entity: MessageEntity)

    @Query("DELETE FROM messages WHERE session_id = :sessionId")
    suspend fun deleteBySession(sessionId: Long)

    @Query("SELECT content FROM messages WHERE session_id = :sessionId AND role = 'ASSISTANT' ORDER BY id DESC LIMIT 1")
    suspend fun getLastAssistant(sessionId: Long): String?

    @Query("DELETE FROM messages")
    suspend fun deleteAll()
}

@Dao
interface SummaryDao {
    @Query("SELECT * FROM context_summaries WHERE session_id = :sessionId ORDER BY level ASC, end_msg_id ASC")
    fun getBySession(sessionId: Long): Flow<List<SummaryEntity>>

    @Query("SELECT * FROM context_summaries WHERE session_id = :sessionId ORDER BY level ASC, end_msg_id ASC")
    suspend fun getBySessionOnce(sessionId: Long): List<SummaryEntity>

    @Query("SELECT * FROM context_summaries WHERE session_id = :sessionId AND level = :level ORDER BY end_msg_id ASC")
    suspend fun getByLevelOnce(sessionId: Long, level: Int): List<SummaryEntity>

    @Query("SELECT MAX(end_msg_id) FROM context_summaries WHERE session_id = :sessionId AND level = 0")
    suspend fun getMaxCoveredMsgId(sessionId: Long): Long?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: SummaryEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(entities: List<SummaryEntity>)

    @Delete
    suspend fun delete(entity: SummaryEntity)

    @Query("SELECT * FROM context_summaries")
    suspend fun getAllOnce(): List<SummaryEntity>

    @Query("DELETE FROM context_summaries WHERE session_id = :sessionId")
    suspend fun deleteBySession(sessionId: Long)

    @Query("DELETE FROM context_summaries WHERE session_id = :sessionId AND level = 0")
    suspend fun deleteLevel0BySession(sessionId: Long)

    @Query("DELETE FROM context_summaries WHERE session_id = :sessionId AND end_msg_id >= :msgId")
    suspend fun deleteFromMsg(sessionId: Long, msgId: Long)

    @Query("DELETE FROM context_summaries")
    suspend fun deleteAll()
}

@Dao
interface SkillDao {
    @Query("SELECT * FROM skills ORDER BY builtin DESC, name ASC")
    fun getAll(): Flow<List<SkillEntity>>

    @Query("SELECT * FROM skills WHERE enabled = 1")
    suspend fun getEnabledOnce(): List<SkillEntity>

    @Query("SELECT * FROM skills WHERE name = :name")
    suspend fun getByName(name: String): SkillEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: SkillEntity): Long

    @Update
    suspend fun update(entity: SkillEntity)

    @Delete
    suspend fun delete(entity: SkillEntity)

    @Query("DELETE FROM skills")
    suspend fun deleteAll()
}

@Dao
interface PresetDao {
    @Query("SELECT * FROM presets ORDER BY created_at DESC")
    fun getAll(): Flow<List<PresetEntity>>

    @Query("SELECT * FROM presets WHERE scope = :scope AND owner_id = :ownerId ORDER BY created_at DESC")
    fun getByOwner(scope: Int, ownerId: Long): Flow<List<PresetEntity>>

    @Query("SELECT * FROM presets")
    suspend fun getAllOnce(): List<PresetEntity>

    @Query("SELECT * FROM presets WHERE scope = :scope AND owner_id = :ownerId AND enabled = 1 ORDER BY created_at DESC")
    suspend fun getEnabledByOwnerOnce(scope: Int, ownerId: Long): List<PresetEntity>

    @Query("SELECT * FROM presets WHERE id = :id")
    suspend fun getById(id: Long): PresetEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: PresetEntity): Long

    @Update
    suspend fun update(entity: PresetEntity)

    @Delete
    suspend fun delete(entity: PresetEntity)

    @Query("DELETE FROM presets WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM presets WHERE scope = :scope AND owner_id = :ownerId")
    suspend fun deleteByOwner(scope: Int, ownerId: Long)

    @Query("DELETE FROM presets")
    suspend fun deleteAll()
}

@Dao
interface MemoryDao {
    /** 记忆条目：角色级(session_id=0) + 当前会话级 */
    @Query("SELECT * FROM memories WHERE character_id = :characterId AND (session_id = 0 OR session_id = :sessionId) AND enabled = 1 ORDER BY updated_at DESC")
    fun getForChat(characterId: Long, sessionId: Long): Flow<List<MemoryEntity>>

    @Query("SELECT * FROM memories WHERE character_id = :characterId AND (session_id = 0 OR session_id = :sessionId) AND enabled = 1")
    suspend fun getForChatOnce(characterId: Long, sessionId: Long): List<MemoryEntity>

    @Query("SELECT * FROM memories WHERE character_id = :characterId AND session_id = 0 ORDER BY updated_at DESC")
    fun getByCharacter(characterId: Long): Flow<List<MemoryEntity>>

    @Query("SELECT * FROM memories WHERE character_id = :characterId AND session_id = :sessionId ORDER BY updated_at DESC")
    fun getBySession(characterId: Long, sessionId: Long): Flow<List<MemoryEntity>>

    @Query("SELECT * FROM memories WHERE id = :id")
    suspend fun getById(id: Long): MemoryEntity?

    @Query("SELECT * FROM memories")
    suspend fun getAllOnce(): List<MemoryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: MemoryEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(entities: List<MemoryEntity>)

    @Update
    suspend fun update(entity: MemoryEntity)

    @Delete
    suspend fun delete(entity: MemoryEntity)

    @Query("DELETE FROM memories WHERE character_id = :characterId")
    suspend fun deleteByCharacter(characterId: Long)

    @Query("DELETE FROM memories WHERE session_id = :sessionId")
    suspend fun deleteBySession(sessionId: Long)

    @Query("DELETE FROM memories")
    suspend fun deleteAll()
}
