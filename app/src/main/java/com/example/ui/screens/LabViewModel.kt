package com.example.ui.screens

import android.os.Build
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.AppContainer
import com.example.domain.engine.ChatTemplateEngine
import com.example.domain.engine.MemoryEstimator
import com.example.domain.engine.PromptTurn
import com.example.domain.model.BackendType
import com.example.domain.model.ChatTemplateId
import com.example.domain.model.DeviceMemorySnapshot
import com.example.domain.model.InferenceTelemetry
import com.example.domain.model.RamBudgetEstimate
import com.example.domain.model.RuntimeConfig
import com.example.domain.model.RuntimeStatus
import com.example.runtime.LlamaBridge
import com.example.runtime.OnnxInferenceEngine
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class LabUiState(
  val config: RuntimeConfig = RuntimeConfig(),
  val runtimeStatus: RuntimeStatus = RuntimeStatus.Unloaded,
  val telemetry: InferenceTelemetry = InferenceTelemetry(),
  val deviceMemory: DeviceMemorySnapshot = DeviceMemorySnapshot(8192L, 4096L, 8, 4),
  val simulatedBudget: RamBudgetEstimate? = null,
  val renderedTemplatePreview: String = "",
  val stopTokensPreview: List<String> = emptyList(),
  val onnxRuntimeVersion: String = "",
  val llamaJniLoaded: Boolean = false,
  val llamaJniError: String? = null,
  val deviceAbi: String = "",
)

class LabViewModel(private val container: AppContainer) : ViewModel() {

  val uiState: StateFlow<LabUiState> =
    combine(
        container.preferences.configFlow,
        container.runtimeManager.status,
        container.runtimeManager.telemetry,
        container.modelRepository.downloadedModels,
      ) { config, status, telemetry, downloaded ->
        val mem = container.runtimeManager.getDeviceMemory()
        val activeModel = downloaded.firstOrNull { it.id == config.activeModelId }
        val previewSizeMb = activeModel?.sizeMb ?: 1120L
        val previewBackend = activeModel?.backend ?: BackendType.GGUF
        val budget = MemoryEstimator.estimateBudget(previewSizeMb, config.nCtx, previewBackend, mem)

        val formatted =
          ChatTemplateEngine.formatPrompt(
            templateId = config.activeTemplateId,
            customPattern = config.customTemplatePattern,
            systemPrompt = config.systemPrompt,
            history = listOf(PromptTurn(isUser = true, content = "解释 GGUF mmap 的作用"), PromptTurn(isUser = false, content = "mmap 直接将权重页映射到虚拟地址空间，避免挤占 JVM 堆内存。")),
            userMessage = "Qwen 模板错一个字会怎样？",
          )

        LabUiState(
          config = config,
          runtimeStatus = status,
          telemetry = telemetry,
          deviceMemory = mem,
          simulatedBudget = budget,
          renderedTemplatePreview = formatted.rendered,
          stopTokensPreview = formatted.stopTokens,
          onnxRuntimeVersion = OnnxInferenceEngine.runtimeVersion(),
          llamaJniLoaded = LlamaBridge.isNativeLoaded,
          llamaJniError = LlamaBridge.nativeError,
          deviceAbi = Build.SUPPORTED_ABIS.firstOrNull() ?: "arm64-v8a",
        )
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = LabUiState(),
      )

  fun setTemplate(templateId: ChatTemplateId) {
    viewModelScope.launch {
      container.preferences.updateConfig { it.copy(activeTemplateId = templateId) }
    }
  }

  fun setSystemPrompt(prompt: String) {
    viewModelScope.launch {
      container.preferences.updateConfig { it.copy(systemPrompt = prompt) }
    }
  }

  fun setCustomPattern(pattern: String) {
    viewModelScope.launch {
      container.preferences.updateConfig { it.copy(customTemplatePattern = pattern) }
    }
  }

  fun setNCtx(nCtx: Int) {
    viewModelScope.launch {
      container.preferences.updateConfig { it.copy(nCtx = nCtx) }
    }
  }

  fun setNThreads(nThreads: Int) {
    viewModelScope.launch {
      container.preferences.updateConfig { it.copy(nThreads = nThreads) }
    }
  }

  fun setTemperature(temp: Float) {
    viewModelScope.launch {
      container.preferences.updateConfig { it.copy(temperature = temp) }
    }
  }

  fun setTopP(topP: Float) {
    viewModelScope.launch {
      container.preferences.updateConfig { it.copy(topP = topP) }
    }
  }

  fun setMaxTokens(maxTokens: Int) {
    viewModelScope.launch {
      container.preferences.updateConfig { it.copy(maxTokens = maxTokens) }
    }
  }

  fun setThemeMode(mode: com.example.domain.model.ThemeMode) {
    viewModelScope.launch {
      container.preferences.updateConfig { it.copy(themeMode = mode) }
    }
  }

  companion object {
    fun factory(container: AppContainer): ViewModelProvider.Factory =
      object : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
          return LabViewModel(container) as T
        }
      }
  }
}
