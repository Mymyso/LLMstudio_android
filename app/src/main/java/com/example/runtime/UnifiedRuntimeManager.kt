package com.example.runtime

import android.content.Context
import com.example.domain.engine.HfTokenizer
import com.example.data.local.LocalModelEntity
import com.example.domain.engine.MemoryEstimator
import com.example.domain.model.BackendType
import com.example.domain.model.DeviceMemorySnapshot
import com.example.domain.model.InferenceTelemetry
import com.example.domain.model.RuntimeConfig
import com.example.domain.model.RuntimeStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.onEach

class UnifiedRuntimeManager(
  private val appContext: Context,
  private val llamaBridge: LlamaBridge = LlamaBridge(),
  private val onnxEngine: OnnxInferenceEngine = OnnxInferenceEngine(),
) {

  private val _status = MutableStateFlow<RuntimeStatus>(RuntimeStatus.Unloaded)
  val status: StateFlow<RuntimeStatus> = _status.asStateFlow()

  private val _telemetry = MutableStateFlow(InferenceTelemetry())
  val telemetry: StateFlow<InferenceTelemetry> = _telemetry.asStateFlow()

  private var activeBackend: BackendType? = null
  private var activeModel: LocalModelEntity? = null
  private var lastNCtx: Int = 2048
  private var lastTensorSummary: String = ""

  fun getDeviceMemory(): DeviceMemorySnapshot = MemoryEstimator.readDeviceMemory(appContext)

  fun getActiveEngine(): InferenceEngine? =
    when (activeBackend) {
      BackendType.GGUF -> llamaBridge
      BackendType.ONNX -> onnxEngine
      null -> null
    }

  suspend fun loadModel(model: LocalModelEntity, config: RuntimeConfig): Result<Unit> {
    val filePath = model.localPath
    if (filePath.isNullOrBlank()) {
      val err = "模型尚未下载或导入到本地目录"
      _status.value = RuntimeStatus.Error(model.name, err)
      return Result.failure(IllegalStateException(err))
    }

    _status.value = RuntimeStatus.Loading(model.name, model.backend)
    unloadInternal()

    if (model.backend == BackendType.ONNX) {
      val tokenizer = model.tokenizerPath?.let { path ->
        runCatching { HfTokenizer.tryLoad(java.io.File(path)) }.getOrNull()
      }
      onnxEngine.attachTokenizer(tokenizer)
    }

    val engine: InferenceEngine =
      when (model.backend) {
        BackendType.GGUF -> llamaBridge
        BackendType.ONNX -> onnxEngine
      }

    val loadResult = engine.loadModel(filePath, config.nCtx, config.nThreads)
    return loadResult.fold(
      onSuccess = { info ->
        activeBackend = model.backend
        activeModel = model
        lastNCtx = config.nCtx
        lastTensorSummary = info.tensorSummary
        val mem = MemoryEstimator.readDeviceMemory(appContext)
        val budget =
          MemoryEstimator.estimateBudget(
            modelSizeMb = model.sizeMb,
            nCtx = config.nCtx,
            backend = model.backend,
            device = mem,
          )
        _status.value =
          RuntimeStatus.Ready(
            modelId = model.id,
            modelName = model.name,
            backend = model.backend,
            arch = info.arch.ifBlank { model.arch },
            estimatedRamMb = budget.totalEstimatedMb,
            tensorSummary = info.tensorSummary,
            nativeBridgeReady = info.nativeReady,
          )
        Result.success(Unit)
      },
      onFailure = { ex ->
        activeBackend = null
        activeModel = null
        _status.value =
          RuntimeStatus.Error(
            modelName = model.name,
            message = ex.message ?: "模型加载失败",
            isNativeMissing = false,
          )
        Result.failure(ex)
      },
    )
  }

  fun streamGeneration(
    formattedPrompt: String,
    stopTokens: List<String>,
    config: RuntimeConfig,
  ): Flow<GenerationEvent>? {
    val engine = getActiveEngine() ?: return null
    val model = activeModel ?: return null
    val startNs = System.nanoTime()
    var count = 0

    _status.value =
      RuntimeStatus.Generating(
        modelId = model.id,
        modelName = model.name,
        backend = model.backend,
        tokensGenerated = 0,
        tokensPerSec = 0.0,
      )

    return engine
      .generateStream(
        formattedPrompt = formattedPrompt,
        stopTokens = stopTokens,
        temperature = config.temperature,
        topP = config.topP,
        maxTokens = config.maxTokens,
      )
      .onEach { event ->
        when (event) {
          is GenerationEvent.Token -> {
            count++
            val elapsedSec = ((System.nanoTime() - startNs) / 1_000_000_000.0).coerceAtLeast(0.001)
            val tps = count / elapsedSec
            _status.value =
              RuntimeStatus.Generating(
                modelId = model.id,
                modelName = model.name,
                backend = model.backend,
                tokensGenerated = count,
                tokensPerSec = tps,
              )
          }
          is GenerationEvent.Completed -> {
            _telemetry.value = event.telemetry
            restoreReadyStatus(model)
          }
          is GenerationEvent.Cancelled -> {
            _telemetry.value = event.telemetry
            restoreReadyStatus(model)
          }
          is GenerationEvent.Failed -> {
            _status.value =
              RuntimeStatus.Error(
                modelName = model.name,
                message = event.message,
                isNativeMissing = event.isNativeMissing,
              )
          }
        }
      }
  }

  private fun restoreReadyStatus(model: LocalModelEntity) {
    val mem = MemoryEstimator.readDeviceMemory(appContext)
    val budget = MemoryEstimator.estimateBudget(model.sizeMb, lastNCtx, model.backend, mem)
    _status.value =
      RuntimeStatus.Ready(
        modelId = model.id,
        modelName = model.name,
        backend = model.backend,
        arch = model.arch,
        estimatedRamMb = budget.totalEstimatedMb,
        tensorSummary = lastTensorSummary,
        nativeBridgeReady =
          if (model.backend == BackendType.GGUF) LlamaBridge.isNativeLoaded else true,
      )
  }

  fun cancelGeneration() {
    getActiveEngine()?.cancel()
  }

  suspend fun unload() {
    unloadInternal()
    _status.value = RuntimeStatus.Unloaded
  }

  private suspend fun unloadInternal() {
    llamaBridge.unload()
    onnxEngine.unload()
    activeBackend = null
    activeModel = null
  }
}
