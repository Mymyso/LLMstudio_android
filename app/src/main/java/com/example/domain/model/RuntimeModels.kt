package com.example.domain.model

import kotlinx.serialization.Serializable

@Serializable
enum class BackendType {
  GGUF,
  ONNX,
}

@Serializable
enum class ChatTemplateId(val displayName: String, val shortTag: String) {
  QWEN_CHATML("Qwen / ChatML", "<|im_start|>"),
  LLAMA3("Llama 3", "<|start_header_id|>"),
  GEMMA("Gemma", "<start_of_turn>"),
  CUSTOM("自定义模板", "custom"),
}

enum class ModelVerificationStatus(val label: String) {
  VERIFIED("SHA-256 已校验"),
  UNVERIFIED_IMPORT("本地导入 (已计算摘要)"),
  HASH_MISMATCH("SHA-256 不匹配"),
  DOWNLOADING("下载中"),
}

enum class RamRiskLevel(val label: String) {
  COMFORTABLE("流畅运行"),
  WARM_THROTTLE("临界负载 · 易降频"),
  OOM_DANGER("极高 OOM 风险"),
}

enum class ThemeMode(val label: String) {
  LIGHT("浅色纸感"),
  DARK("深色炭墨"),
  SYSTEM("跟随系统"),
}

data class DeviceMemorySnapshot(
  val totalRamMb: Long,
  val availableRamMb: Long,
  val cpuCores: Int,
  val recommendedThreads: Int,
)

data class RamBudgetEstimate(
  val weightsMb: Long,
  val kvCacheMb: Long,
  val activationOverheadMb: Long,
  val totalEstimatedMb: Long,
  val riskLevel: RamRiskLevel,
  val adviceText: String,
)

data class InferenceTelemetry(
  val ttftMs: Long = 0L,
  val tokensPerSec: Double = 0.0,
  val tokensGenerated: Int = 0,
)

data class RuntimeConfig(
  val nCtx: Int = 2048,
  val nThreads: Int = 4,
  val temperature: Float = 0.7f,
  val topP: Float = 0.9f,
  val maxTokens: Int = 512,
  val activeModelId: String? = null,
  val activeTemplateId: ChatTemplateId = ChatTemplateId.QWEN_CHATML,
  val systemPrompt: String = "你是一个运行在 Android 端侧的严谨、高效的 AI 助手。",
  val customTemplatePattern: String = "System: {system}\nUser: {user}\nAssistant:",
  val themeMode: ThemeMode = ThemeMode.LIGHT,
)

sealed interface RuntimeStatus {
  data object Unloaded : RuntimeStatus

  data class Loading(val modelName: String, val backend: BackendType) : RuntimeStatus

  data class Ready(
    val modelId: String,
    val modelName: String,
    val backend: BackendType,
    val arch: String,
    val estimatedRamMb: Long,
    val tensorSummary: String = "",
    val nativeBridgeReady: Boolean = true,
  ) : RuntimeStatus

  data class Generating(
    val modelId: String,
    val modelName: String,
    val backend: BackendType,
    val tokensGenerated: Int,
    val tokensPerSec: Double,
  ) : RuntimeStatus

  data class Error(
    val modelName: String?,
    val message: String,
    val isNativeMissing: Boolean = false,
  ) : RuntimeStatus
}

@Serializable
data class ManifestModelEntry(
  val id: String,
  val name: String,
  val backend: BackendType,
  val arch: String,
  val quantization: String,
  val sizeMb: Long,
  val recommendedCtx: Int,
  val chatTemplate: ChatTemplateId,
  val sha256: String,
  val url: String,
  val summary: String,
)

data class GgufInspectionResult(
  val valid: Boolean,
  val version: Int = 0,
  val tensorCount: Long = 0L,
  val architecture: String = "unknown",
  val modelName: String = "",
  val contextLength: Int = 0,
  val blockCount: Int = 0,
  val chatTemplateRaw: String = "",
  val errorMessage: String? = null,
)
