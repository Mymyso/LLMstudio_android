package com.example.ui.screens

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.AppContainer
import com.example.data.local.LocalModelEntity
import com.example.data.repo.DownloadState
import com.example.domain.engine.MemoryEstimator
import com.example.domain.model.BackendType
import com.example.domain.model.ChatTemplateId
import com.example.domain.model.DeviceMemorySnapshot
import com.example.domain.model.RamBudgetEstimate
import com.example.domain.model.RuntimeConfig
import com.example.domain.model.RuntimeStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ModelCardUiItem(
  val entity: LocalModelEntity,
  val ramBudget: RamBudgetEstimate,
  val downloadState: DownloadState? = null,
  val isLoaded: Boolean = false,
)

data class ModelsUiState(
  val deviceMemory: DeviceMemorySnapshot = DeviceMemorySnapshot(8192L, 4096L, 8, 4),
  val config: RuntimeConfig = RuntimeConfig(),
  val runtimeStatus: RuntimeStatus = RuntimeStatus.Unloaded,
  val localModels: List<ModelCardUiItem> = emptyList(),
  val catalogModels: List<ModelCardUiItem> = emptyList(),
  val isImporting: Boolean = false,
  val statusMessage: String? = null,
)

class ModelsViewModel(private val container: AppContainer) : ViewModel() {

  private val isImportingFlow = MutableStateFlow(false)
  private val statusMessageFlow = MutableStateFlow<String?>(null)

  val uiState: StateFlow<ModelsUiState> =
    combine(
        container.modelRepository.allModels,
        container.modelRepository.downloadStates,
        container.preferences.configFlow,
        container.runtimeManager.status,
        combine(isImportingFlow, statusMessageFlow) { imp, msg -> imp to msg },
      ) { allModels, downloads, config, runtimeStatus, (isImporting, message) ->
        val mem = container.runtimeManager.getDeviceMemory()
        val loadedId =
          when (runtimeStatus) {
            is RuntimeStatus.Ready -> runtimeStatus.modelId
            is RuntimeStatus.Generating -> runtimeStatus.modelId
            else -> null
          }

        val items =
          allModels.map { entity ->
            ModelCardUiItem(
              entity = entity,
              ramBudget =
                MemoryEstimator.estimateBudget(
                  modelSizeMb = entity.sizeMb,
                  nCtx = config.nCtx,
                  backend = entity.backend,
                  device = mem,
                ),
              downloadState = downloads[entity.id],
              isLoaded = entity.id == loadedId,
            )
          }

        ModelsUiState(
          deviceMemory = mem,
          config = config,
          runtimeStatus = runtimeStatus,
          localModels = items.filter { it.entity.isDownloaded },
          catalogModels = items.filter { !it.entity.isDownloaded },
          isImporting = isImporting,
          statusMessage = message,
        )
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = ModelsUiState(),
      )

  fun downloadModel(model: LocalModelEntity) {
    viewModelScope.launch {
      statusMessageFlow.value = null
      val res = container.modelRepository.downloadModel(model)
      res.onSuccess {
        statusMessageFlow.value = "已完成 ${it.name} 下载与 SHA-256 校验"
      }
      res.onFailure { ex ->
        statusMessageFlow.value = ex.message ?: "下载失败"
      }
    }
  }

  fun cancelDownload(modelId: String) {
    container.modelRepository.cancelDownload(modelId)
  }

  fun importLocalFile(uri: Uri) {
    viewModelScope.launch {
      isImportingFlow.value = true
      statusMessageFlow.value = null
      val res = container.modelRepository.importLocalUri(uri)
      isImportingFlow.value = false
      res.onSuccess { entity ->
        statusMessageFlow.value =
          "已导入 ${entity.name} (${entity.backend.name}) · SHA-256: ${entity.actualSha256.take(12)}..."
      }
      res.onFailure { ex ->
        statusMessageFlow.value = ex.message ?: "本地模型导入失败"
      }
    }
  }

  fun addCustomManifestEntry(
    name: String,
    url: String,
    backend: BackendType,
    sizeMb: Long,
    sha256: String,
    templateId: ChatTemplateId,
  ) {
    viewModelScope.launch {
      container.modelRepository.addCustomManifestModel(
        name = name,
        url = url,
        backend = backend,
        sizeMb = sizeMb,
        sha256 = sha256,
        templateId = templateId,
      )
      statusMessageFlow.value = "已添加 $name 至 Manifest 清单"
    }
  }

  fun toggleMountModel(item: ModelCardUiItem) {
    viewModelScope.launch {
      statusMessageFlow.value = null
      if (item.isLoaded) {
        container.runtimeManager.unload()
        container.preferences.updateConfig { it.copy(activeModelId = null) }
        statusMessageFlow.value = "已卸载模型 ${item.entity.name}"
      } else {
        val config =
          uiState.value.config.copy(
            activeModelId = item.entity.id,
            activeTemplateId = item.entity.chatTemplate,
          )
        container.preferences.updateConfig {
          it.copy(
            activeModelId = item.entity.id,
            activeTemplateId = item.entity.chatTemplate,
          )
        }
        val res = container.runtimeManager.loadModel(item.entity, config)
        res.onSuccess {
          statusMessageFlow.value = "已挂载 ${item.entity.name}（预计内存 ${item.ramBudget.totalEstimatedMb} MB）"
        }
        res.onFailure { ex ->
          statusMessageFlow.value = ex.message ?: "模型挂载失败"
        }
      }
    }
  }

  fun updateModelTemplate(modelId: String, templateId: ChatTemplateId) {
    viewModelScope.launch {
      container.modelRepository.updateModelTemplate(modelId, templateId)
      if (uiState.value.config.activeModelId == modelId) {
        container.preferences.updateConfig { it.copy(activeTemplateId = templateId) }
      }
    }
  }

  fun deleteModel(model: LocalModelEntity) {
    viewModelScope.launch {
      if (uiState.value.config.activeModelId == model.id) {
        container.runtimeManager.unload()
        container.preferences.updateConfig { it.copy(activeModelId = null) }
      }
      container.modelRepository.deleteDownloadedModel(model)
      statusMessageFlow.value = "已清理本地文件 ${model.name}"
    }
  }

  fun clearMessage() {
    statusMessageFlow.value = null
  }

  companion object {
    fun factory(container: AppContainer): ViewModelProvider.Factory =
      object : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
          return ModelsViewModel(container) as T
        }
      }
  }
}
