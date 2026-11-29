package com.example.runtime

import com.example.domain.model.InferenceTelemetry
import kotlinx.coroutines.flow.Flow

sealed interface GenerationEvent {
  data class Token(val piece: String) : GenerationEvent

  data class Completed(val telemetry: InferenceTelemetry) : GenerationEvent

  data class Cancelled(val telemetry: InferenceTelemetry) : GenerationEvent

  data class Failed(
    val message: String,
    val isNativeMissing: Boolean = false,
  ) : GenerationEvent
}

data class LoadedModelInfo(
  val arch: String,
  val tensorSummary: String,
  val nativeReady: Boolean,
)

interface InferenceEngine {
  suspend fun loadModel(path: String, nCtx: Int, nThreads: Int): Result<LoadedModelInfo>

  fun generateStream(
    formattedPrompt: String,
    stopTokens: List<String>,
    temperature: Float,
    topP: Float,
    maxTokens: Int,
  ): Flow<GenerationEvent>

  fun cancel()

  fun resetContext()

  suspend fun unload()
}
