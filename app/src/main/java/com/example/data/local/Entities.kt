package com.example.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.domain.model.BackendType
import com.example.domain.model.ChatTemplateId
import com.example.domain.model.ModelVerificationStatus

@Entity(tableName = "local_models")
data class LocalModelEntity(
  @PrimaryKey val id: String,
  val name: String,
  val backend: BackendType,
  val arch: String,
  val quantization: String,
  val sizeMb: Long,
  val recommendedCtx: Int,
  val chatTemplate: ChatTemplateId,
  val expectedSha256: String,
  val actualSha256: String = "",
  val verificationStatus: ModelVerificationStatus = ModelVerificationStatus.UNVERIFIED_IMPORT,
  val localPath: String? = null,
  val sourceUrl: String = "",
  // Path to an imported tokenizer.json (HuggingFace format). ONNX models without one fall
  // back to a raw-byte scheme in OnnxInferenceEngine; GGUF models ignore this (llama.cpp
  // reads its own tokenizer from the GGUF file's embedded metadata).
  val tokenizerPath: String? = null,
  val summary: String = "",
  val metadataSummary: String = "",
  val isDownloaded: Boolean = false,
  val createdAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "chat_sessions")
data class ChatSessionEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0L,
  val title: String,
  val modelId: String?,
  val templateId: ChatTemplateId = ChatTemplateId.QWEN_CHATML,
  val updatedAt: Long = System.currentTimeMillis(),
)

@Entity(
  tableName = "chat_messages",
  foreignKeys =
    [
      ForeignKey(
        entity = ChatSessionEntity::class,
        parentColumns = ["id"],
        childColumns = ["sessionId"],
        onDelete = ForeignKey.CASCADE,
      )
    ],
  indices = [Index("sessionId")],
)
data class ChatMessageEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0L,
  val sessionId: Long,
  val isUser: Boolean,
  val content: String,
  val modelName: String = "",
  val ttftMs: Long = 0L,
  val tokensPerSec: Double = 0.0,
  val tokensGenerated: Int = 0,
  val wasCancelled: Boolean = false,
  val createdAt: Long = System.currentTimeMillis(),
)
