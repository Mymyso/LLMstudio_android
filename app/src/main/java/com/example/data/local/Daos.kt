package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.domain.model.ChatTemplateId
import kotlinx.coroutines.flow.Flow

@Dao
interface ModelDao {
  @Query("SELECT * FROM local_models ORDER BY isDownloaded DESC, createdAt DESC")
  fun observeAllModels(): Flow<List<LocalModelEntity>>

  @Query("SELECT * FROM local_models WHERE isDownloaded = 1 ORDER BY createdAt DESC")
  fun observeDownloadedModels(): Flow<List<LocalModelEntity>>

  @Query("SELECT * FROM local_models WHERE id = :id LIMIT 1")
  suspend fun getById(id: String): LocalModelEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsert(model: LocalModelEntity)

  @Insert(onConflict = OnConflictStrategy.IGNORE)
  suspend fun insertIgnoreAll(models: List<LocalModelEntity>)

  @Query("UPDATE local_models SET chatTemplate = :templateId WHERE id = :modelId")
  suspend fun updateTemplate(modelId: String, templateId: ChatTemplateId)

  @Query("DELETE FROM local_models WHERE id = :id")
  suspend fun deleteById(id: String)
}

@Dao
interface ChatDao {
  @Query("SELECT * FROM chat_sessions ORDER BY updatedAt DESC")
  fun observeSessions(): Flow<List<ChatSessionEntity>>

  @Query("SELECT * FROM chat_messages WHERE sessionId = :sessionId ORDER BY createdAt ASC, id ASC")
  fun observeMessages(sessionId: Long): Flow<List<ChatMessageEntity>>

  @Query("SELECT * FROM chat_messages WHERE sessionId = :sessionId ORDER BY createdAt ASC, id ASC")
  suspend fun getMessagesOnce(sessionId: Long): List<ChatMessageEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertSession(session: ChatSessionEntity): Long

  @Query("UPDATE chat_sessions SET title = :title, updatedAt = :updatedAt WHERE id = :sessionId")
  suspend fun updateSessionTitle(sessionId: Long, title: String, updatedAt: Long)

  @Query("UPDATE chat_sessions SET modelId = :modelId, templateId = :templateId, updatedAt = :updatedAt WHERE id = :sessionId")
  suspend fun updateSessionModel(
    sessionId: Long,
    modelId: String?,
    templateId: ChatTemplateId,
    updatedAt: Long,
  )

  @Query("DELETE FROM chat_sessions WHERE id = :sessionId")
  suspend fun deleteSession(sessionId: Long)

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertMessage(message: ChatMessageEntity): Long

  @Query("DELETE FROM chat_messages WHERE sessionId = :sessionId")
  suspend fun clearSessionMessages(sessionId: Long)
}
