package com.example.ui.screens

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.AppContainer
import com.example.data.local.ChatMessageEntity
import com.example.data.local.ChatSessionEntity
import com.example.data.local.LocalModelEntity
import com.example.domain.engine.ChatTemplateEngine
import com.example.domain.engine.MemoryEstimator
import com.example.domain.engine.PromptTurn
import com.example.domain.model.ChatTemplateId
import com.example.domain.model.DeviceMemorySnapshot
import com.example.domain.model.RamBudgetEstimate
import com.example.domain.model.RuntimeConfig
import com.example.domain.model.RuntimeStatus
import com.example.runtime.GenerationEvent
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ChatUiState(
  val sessions: List<ChatSessionEntity> = emptyList(),
  val currentSessionId: Long? = null,
  val messages: List<ChatMessageEntity> = emptyList(),
  val downloadedModels: List<LocalModelEntity> = emptyList(),
  val config: RuntimeConfig = RuntimeConfig(),
  val runtimeStatus: RuntimeStatus = RuntimeStatus.Unloaded,
  val streamingText: String = "",
  val isGenerating: Boolean = false,
  val isImporting: Boolean = false,
  val deviceMemory: DeviceMemorySnapshot = DeviceMemorySnapshot(8192L, 4096L, 8, 4),
  val activeRamBudget: RamBudgetEstimate? = null,
  val lastPromptPreview: String = "",
  val bannerError: String? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
class ChatViewModel(private val container: AppContainer) : ViewModel() {

  private val currentSessionIdFlow = MutableStateFlow<Long?>(null)
  private val streamingTextFlow = MutableStateFlow("")
  private val isGeneratingFlow = MutableStateFlow(false)
  private val isImportingFlow = MutableStateFlow(false)
  private val lastPromptPreviewFlow = MutableStateFlow("")
  private val bannerErrorFlow = MutableStateFlow<String?>(null)
  private var generationJob: Job? = null

  private val messagesFlow =
    currentSessionIdFlow.flatMapLatest { id ->
      if (id == null) flowOf(emptyList()) else container.chatRepository.observeMessages(id)
    }

  private val baseState =
    combine(
      container.chatRepository.sessions,
      currentSessionIdFlow,
      messagesFlow,
      container.modelRepository.downloadedModels,
      container.preferences.configFlow,
    ) { sessions, currentId, messages, models, config ->
      BaseSnapshot(sessions, currentId, messages, models, config)
    }

  private val streamState =
    combine(
      container.runtimeManager.status,
      streamingTextFlow,
      isGeneratingFlow,
      isImportingFlow,
      lastPromptPreviewFlow,
    ) { status, streaming, generating, importing, preview ->
      StreamSnapshot(status, streaming, generating, importing, preview)
    }

  val uiState: StateFlow<ChatUiState> =
    combine(baseState, streamState, bannerErrorFlow) { base, stream, error ->
        val mem = container.runtimeManager.getDeviceMemory()
        val activeModel = base.models.firstOrNull { it.id == base.config.activeModelId }
        val budget =
          activeModel?.let {
            MemoryEstimator.estimateBudget(it.sizeMb, base.config.nCtx, it.backend, mem)
          }
        ChatUiState(
          sessions = base.sessions,
          currentSessionId = base.currentId ?: base.sessions.firstOrNull()?.id,
          messages = base.messages,
          downloadedModels = base.models,
          config = base.config,
          runtimeStatus = stream.status,
          streamingText = stream.streaming,
          isGenerating = stream.generating,
          isImporting = stream.importing,
          deviceMemory = mem,
          activeRamBudget = budget,
          lastPromptPreview = stream.preview,
          bannerError = error,
        )
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = ChatUiState(),
      )

  init {
    viewModelScope.launch {
      container.modelRepository.seedManifestIfNeeded()
      container.chatRepository.sessions.collect { list ->
        if (currentSessionIdFlow.value == null && list.isNotEmpty()) {
          currentSessionIdFlow.value = list.first().id
        }
      }
    }
  }

  fun createNewSession() {
    viewModelScope.launch {
      val config = uiState.value.config
      val id =
        container.chatRepository.createSession(
          title = "新对话 #${uiState.value.sessions.size + 1}",
          modelId = config.activeModelId,
          templateId = config.activeTemplateId,
        )
      currentSessionIdFlow.value = id
    }
  }

  fun importLocalModel(uri: Uri) {
    if (isImportingFlow.value) return
    viewModelScope.launch {
      isImportingFlow.value = true
      bannerErrorFlow.value = null
      val result = container.modelRepository.importLocalUri(uri)
      isImportingFlow.value = false
      result
        .onSuccess { entity -> switchModel(entity) }
        .onFailure { ex -> bannerErrorFlow.value = ex.message ?: "模型导入失败" }
    }
  }

  fun selectSession(sessionId: Long) {
    currentSessionIdFlow.value = sessionId
  }

  fun deleteSession(sessionId: Long) {
    viewModelScope.launch {
      container.chatRepository.deleteSession(sessionId)
      if (currentSessionIdFlow.value == sessionId) {
        currentSessionIdFlow.value = null
      }
    }
  }

  fun clearCurrentSession() {
    val sessionId = uiState.value.currentSessionId ?: return
    viewModelScope.launch { container.chatRepository.clearMessages(sessionId) }
  }

  fun switchModel(model: LocalModelEntity) {
    viewModelScope.launch {
      bannerErrorFlow.value = null
      val nextConfig =
        uiState.value.config.copy(
          activeModelId = model.id,
          activeTemplateId = model.chatTemplate,
        )
      container.preferences.updateConfig {
        it.copy(activeModelId = model.id, activeTemplateId = model.chatTemplate)
      }
      uiState.value.currentSessionId?.let { sid ->
        container.chatRepository.updateSessionModel(sid, model.id, model.chatTemplate)
      }
      val result = container.runtimeManager.loadModel(model, nextConfig)
      result.onFailure { ex -> bannerErrorFlow.value = ex.message ?: "模型挂载失败" }
    }
  }

  fun switchTemplate(templateId: ChatTemplateId) {
    viewModelScope.launch {
      container.preferences.updateConfig { it.copy(activeTemplateId = templateId) }
      uiState.value.currentSessionId?.let { sid ->
        container.chatRepository.updateSessionModel(
          sid,
          uiState.value.config.activeModelId,
          templateId,
        )
      }
    }
  }

  fun sendMessage(rawText: String) {
    val text = rawText.trim()
    if (text.isBlank() || isGeneratingFlow.value) return

    viewModelScope.launch {
      bannerErrorFlow.value = null
      val state = uiState.value
      val config = state.config

      val sessionId =
        state.currentSessionId
          ?: container.chatRepository.createSession(
            title = text.take(20),
            modelId = config.activeModelId,
            templateId = config.activeTemplateId,
          ).also { currentSessionIdFlow.value = it }

      if (state.messages.isEmpty()) {
        container.chatRepository.updateSessionTitle(sessionId, text.take(24))
      }

      container.chatRepository.appendMessage(
        ChatMessageEntity(
          sessionId = sessionId,
          isUser = true,
          content = text,
        )
      )

      val activeModelName =
        (state.runtimeStatus as? RuntimeStatus.Ready)?.modelName
          ?: state.downloadedModels.firstOrNull { it.id == config.activeModelId }?.name
          ?: "未挂载模型"

      if (container.runtimeManager.getActiveEngine() == null) {
        val modelToLoad = state.downloadedModels.firstOrNull { it.id == config.activeModelId }
        if (modelToLoad != null) {
          val loadRes = container.runtimeManager.loadModel(modelToLoad, config)
          if (loadRes.isFailure) {
            bannerErrorFlow.value = loadRes.exceptionOrNull()?.message ?: "模型尚未就绪"
            return@launch
          }
        } else {
          bannerErrorFlow.value = "当前未挂载任何本地模型，请先前往「模型库」导入或下载 .gguf / .onnx 模型。"
          return@launch
        }
      }

      val historyTurns =
        container.chatRepository.getMessagesOnce(sessionId).dropLast(1).takeLast(12).map { msg ->
          PromptTurn(isUser = msg.isUser, content = msg.content)
        }

      val formatted =
        ChatTemplateEngine.formatPrompt(
          templateId = config.activeTemplateId,
          customPattern = config.customTemplatePattern,
          systemPrompt = config.systemPrompt,
          history = historyTurns,
          userMessage = text,
        )
      lastPromptPreviewFlow.value = formatted.rendered

      val stream =
        container.runtimeManager.streamGeneration(
          formattedPrompt = formatted.rendered,
          stopTokens = formatted.stopTokens,
          config = config,
        )

      if (stream == null) {
        bannerErrorFlow.value = "推理引擎未初始化，请重新选择模型。"
        return@launch
      }

      generationJob?.cancel()
      isGeneratingFlow.value = true
      streamingTextFlow.value = ""

      generationJob =
        viewModelScope.launch {
          val acc = StringBuilder()
          stream.collect { event ->
            when (event) {
              is GenerationEvent.Token -> {
                acc.append(event.piece)
                streamingTextFlow.value = acc.toString()
              }
              is GenerationEvent.Completed -> {
                isGeneratingFlow.value = false
                streamingTextFlow.value = ""
                if (acc.isNotEmpty()) {
                  container.chatRepository.appendMessage(
                    ChatMessageEntity(
                      sessionId = sessionId,
                      isUser = false,
                      content = acc.toString(),
                      modelName = activeModelName,
                      ttftMs = event.telemetry.ttftMs,
                      tokensPerSec = event.telemetry.tokensPerSec,
                      tokensGenerated = event.telemetry.tokensGenerated,
                    )
                  )
                }
              }
              is GenerationEvent.Cancelled -> {
                isGeneratingFlow.value = false
                streamingTextFlow.value = ""
                val partial = acc.toString().ifBlank { "[生成已被用户中断]" }
                container.chatRepository.appendMessage(
                  ChatMessageEntity(
                    sessionId = sessionId,
                    isUser = false,
                    content = partial,
                    modelName = activeModelName,
                    ttftMs = event.telemetry.ttftMs,
                    tokensPerSec = event.telemetry.tokensPerSec,
                    tokensGenerated = event.telemetry.tokensGenerated,
                    wasCancelled = true,
                  )
                )
              }
              is GenerationEvent.Failed -> {
                isGeneratingFlow.value = false
                streamingTextFlow.value = ""
                bannerErrorFlow.value = event.message
              }
            }
          }
        }
    }
  }

  fun stopGeneration() {
    container.runtimeManager.cancelGeneration()
  }

  fun dismissError() {
    bannerErrorFlow.value = null
  }

  fun toggleThemeMode(currentlyDark: Boolean) {
    viewModelScope.launch {
      val nextMode =
        if (currentlyDark) com.example.domain.model.ThemeMode.LIGHT
        else com.example.domain.model.ThemeMode.DARK
      container.preferences.updateConfig { it.copy(themeMode = nextMode) }
    }
  }

  private data class BaseSnapshot(
    val sessions: List<ChatSessionEntity>,
    val currentId: Long?,
    val messages: List<ChatMessageEntity>,
    val models: List<LocalModelEntity>,
    val config: RuntimeConfig,
  )

  private data class StreamSnapshot(
    val status: RuntimeStatus,
    val streaming: String,
    val generating: Boolean,
    val importing: Boolean,
    val preview: String,
  )

  companion object {
    fun factory(container: AppContainer): ViewModelProvider.Factory =
      object : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
          return ChatViewModel(container) as T
        }
      }
  }
}
