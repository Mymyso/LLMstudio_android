package com.example.data.repo

import com.example.data.local.ChatDao
import com.example.data.local.ChatMessageEntity
import com.example.data.local.ChatSessionEntity
import com.example.domain.model.ChatTemplateId
import kotlinx.coroutines.flow.Flow

class ChatRepository(private val chatDao: ChatDao) {

  val sessions: Flow<List<ChatSessionEntity>> = chatDao.observeSessions()

  fun observeMessages(sessionId: Long): Flow<List<ChatMessageEntity>> =
    chatDao.observeMessages(sessionId)

  suspend fun getMessagesOnce(sessionId: Long): List<ChatMessageEntity> =
    chatDao.getMessagesOnce(sessionId)

  suspend fun createSession(
    title: String = "新终端会话",
    modelId: String? = null,
    templateId: ChatTemplateId = ChatTemplateId.QWEN_CHATML,
  ): Long {
    return chatDao.insertSession(
      ChatSessionEntity(
        title = title,
        modelId = modelId,
        templateId = templateId,
        updatedAt = System.currentTimeMillis(),
      )
    )
  }

  suspend fun updateSessionTitle(sessionId: Long, title: String) {
    chatDao.updateSessionTitle(sessionId, title.take(36), System.currentTimeMillis())
  }

  suspend fun updateSessionModel(
    sessionId: Long,
    modelId: String?,
    templateId: ChatTemplateId,
  ) {
    chatDao.updateSessionModel(sessionId, modelId, templateId, System.currentTimeMillis())
  }

  suspend fun deleteSession(sessionId: Long) {
    chatDao.deleteSession(sessionId)
  }

  suspend fun clearMessages(sessionId: Long) {
    chatDao.clearSessionMessages(sessionId)
  }

  suspend fun appendMessage(message: ChatMessageEntity): Long {
    return chatDao.insertMessage(message)
  }
}
