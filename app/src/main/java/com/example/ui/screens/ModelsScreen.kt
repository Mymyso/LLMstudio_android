package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddLink
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FileOpen
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.StopCircle
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.repo.DownloadState
import com.example.domain.model.BackendType
import com.example.domain.model.ChatTemplateId
import com.example.domain.model.ModelVerificationStatus
import com.example.domain.model.RamRiskLevel
import com.example.ui.components.LiquidAmbientCanvas
import com.example.ui.components.LocalIsDarkTheme
import com.example.ui.components.MemoryBudgetCard
import com.example.ui.components.liquidGlass
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop

@Composable
fun ModelsScreen(
  viewModel: ModelsViewModel,
  bottomBarClearance: Dp = 88.dp,
  leftRailClearance: Dp = 0.dp,
  modifier: Modifier = Modifier,
) {
  val colors = MaterialTheme.colorScheme
  val isDark = LocalIsDarkTheme.current
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  var showAddManifestDialog by remember { mutableStateOf(false) }
  var pendingOomConfirmItem by remember { mutableStateOf<ModelCardUiItem?>(null) }
  val modelsBackdrop = rememberLayerBackdrop()

  val filePicker =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
      if (uri != null) {
        viewModel.importLocalFile(uri)
      }
    }

  val activeBudget =
    (state.localModels.firstOrNull { it.isLoaded } ?: state.localModels.firstOrNull())?.ramBudget

  Box(
    modifier = modifier.fillMaxSize().padding(start = leftRailClearance),
    contentAlignment = Alignment.Center,
  ) {
    // Scrollable Layer captured by modelsBackdrop
    Box(
      modifier = Modifier.fillMaxSize().layerBackdrop(modelsBackdrop),
      contentAlignment = Alignment.Center,
    ) {
      LiquidAmbientCanvas(isDarkTheme = isDark)

      LazyColumn(
        modifier = Modifier.fillMaxSize().widthIn(max = 820.dp),
        contentPadding =
          PaddingValues(
            start = 12.dp,
            end = 12.dp,
            top = 74.dp,
            bottom = bottomBarClearance + 20.dp,
          ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        item {
          MemoryBudgetCard(device = state.deviceMemory, budget = activeBudget)
        }

        item {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Button(
              onClick = { filePicker.launch(arrayOf("*/*")) },
              enabled = !state.isImporting,
              colors =
                ButtonDefaults.buttonColors(
                  containerColor = colors.primary,
                  contentColor = colors.onPrimary,
                ),
              modifier = Modifier.weight(1f).testTag("import_local_model_button"),
            ) {
              Icon(Icons.Outlined.FileOpen, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text(if (state.isImporting) "解析导入中..." else "导入 .gguf / .onnx")
            }

            OutlinedButton(
              onClick = { showAddManifestDialog = true },
              border = BorderStroke(1.dp, colors.outline),
              modifier = Modifier.testTag("add_manifest_entry_button"),
            ) {
              Icon(Icons.Outlined.AddLink, contentDescription = null, tint = colors.secondary, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text("自定义 URL", color = colors.onSurface)
            }
          }
        }

        item {
          AnimatedVisibility(visible = state.statusMessage != null) {
            Surface(
              color = colors.surfaceVariant.copy(alpha = 0.88f),
              shape = RoundedCornerShape(12.dp),
              border = BorderStroke(1.dp, colors.secondary.copy(alpha = 0.5f)),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(
                  text = state.statusMessage.orEmpty(),
                  style = MaterialTheme.typography.bodySmall,
                  color = colors.onSurface,
                  modifier = Modifier.weight(1f),
                )
                IconButton(onClick = { viewModel.clearMessage() }, modifier = Modifier.size(32.dp)) {
                  Icon(Icons.Outlined.Close, contentDescription = "关闭", tint = colors.onSurfaceVariant, modifier = Modifier.size(16.dp))
                }
              }
            }
          }
        }

        item {
          Text(
            text = "已导入与下载 (${state.localModels.size})",
            style = MaterialTheme.typography.titleSmall,
            color = colors.onSurface,
          )
        }

        if (state.localModels.isEmpty()) {
          item {
            Surface(
              color = colors.surface.copy(alpha = if (isDark) 0.85f else 0.92f),
              shape = RoundedCornerShape(18.dp),
              border = BorderStroke(1.dp, colors.outline.copy(alpha = 0.65f)),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Text(
                text = "暂无本地模型。可通过上方按钮导入手机中的 .gguf 或 .onnx 文件，也可从下方清单下载。",
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(16.dp),
              )
            }
          }
        } else {
          items(state.localModels, key = { it.entity.id }) { item ->
            LocalModelCard(
              item = item,
              isDarkTheme = isDark,
              onToggleMount = {
                if (!item.isLoaded && item.ramBudget.riskLevel == RamRiskLevel.OOM_DANGER) {
                  pendingOomConfirmItem = item
                } else {
                  viewModel.toggleMountModel(item)
                }
              },
              onDelete = { viewModel.deleteModel(item.entity) },
            )
          }
        }

        item {
          Spacer(modifier = Modifier.height(4.dp))
          Text(
            text = "推荐模型清单 (${state.catalogModels.size})",
            style = MaterialTheme.typography.titleSmall,
            color = colors.onSurface,
          )
        }

        items(state.catalogModels, key = { it.entity.id }) { item ->
          CatalogModelCard(
            item = item,
            isDarkTheme = isDark,
            onDownload = { viewModel.downloadModel(item.entity) },
            onCancelDownload = { viewModel.cancelDownload(item.entity.id) },
          )
        }
      }
    }

    // Floating Liquid Glass Header over modelsBackdrop
    Row(
      modifier =
        Modifier.align(Alignment.TopCenter)
          .statusBarsPadding()
          .widthIn(max = 820.dp)
          .fillMaxWidth()
          .padding(horizontal = 12.dp, vertical = 6.dp)
          .liquidGlass(
            backdrop = modelsBackdrop,
            isDarkTheme = isDark,
            shape = RoundedCornerShape(18.dp),
            blurRadius = 18.dp,
            refractionHeight = 10.dp,
            refractionAmount = 20.dp,
          )
          .padding(horizontal = 16.dp, vertical = 14.dp),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = "模型库",
        style = MaterialTheme.typography.titleLarge,
        color = colors.onSurface,
      )
      Text(
        text = "${state.localModels.size} 个可用",
        style = MaterialTheme.typography.labelMedium,
        color = colors.primary,
      )
    }
  }

  pendingOomConfirmItem?.let { item ->
    AlertDialog(
      onDismissRequest = { pendingOomConfirmItem = null },
      containerColor = colors.surface,
      title = { Text("高 OOM 风险警告", color = colors.error) },
      text = {
        Text(
          text =
            "${item.entity.name} 预计占用 ${item.ramBudget.totalEstimatedMb} MB 内存，超出当前设备安全余量，可能被 Android LMK 强杀。确定强制挂载吗？",
          color = colors.onSurface,
        )
      },
      confirmButton = {
        Button(
          onClick = {
            viewModel.toggleMountModel(item)
            pendingOomConfirmItem = null
          },
          colors = ButtonDefaults.buttonColors(containerColor = colors.error, contentColor = colors.onError),
        ) {
          Text("强制挂载")
        }
      },
      dismissButton = {
        TextButton(onClick = { pendingOomConfirmItem = null }) {
          Text("取消", color = colors.onSurfaceVariant)
        }
      },
    )
  }

  if (showAddManifestDialog) {
    AddManifestDialog(
      onDismiss = { showAddManifestDialog = false },
      onConfirm = { name, url, backend, sizeMb, sha256, tpl ->
        viewModel.addCustomManifestEntry(name, url, backend, sizeMb, sha256, tpl)
        showAddManifestDialog = false
      },
    )
  }
}

@Composable
private fun LocalModelCard(
  item: ModelCardUiItem,
  isDarkTheme: Boolean,
  onToggleMount: () -> Unit,
  onDelete: () -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val m = item.entity
  val alpha = if (isDarkTheme) 0.78f else 0.86f
  Surface(
    color = colors.surface.copy(alpha = alpha),
    shape = RoundedCornerShape(16.dp),
    border = BorderStroke(1.dp, if (item.isLoaded) colors.primary else colors.outline.copy(alpha = 0.65f)),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(m.name, style = MaterialTheme.typography.titleSmall, color = colors.onSurface)
          Text(
            text = "${m.backend.name} · ${m.sizeMb} MB · ${m.arch} · 模板 ${m.chatTemplate.displayName}",
            style = MaterialTheme.typography.labelSmall,
            color = colors.onSurfaceVariant,
          )
        }
        RiskBadge(item.ramBudget.riskLevel)
      }

      if (m.metadataSummary.isNotBlank()) {
        Surface(
          color = colors.background.copy(alpha = 0.7f),
          shape = RoundedCornerShape(8.dp),
          border = BorderStroke(1.dp, colors.outline.copy(alpha = 0.6f)),
        ) {
          Text(
            text = m.metadataSummary,
            style = MaterialTheme.typography.labelSmall,
            color = colors.secondary,
            modifier = Modifier.fillMaxWidth().padding(8.dp),
          )
        }
      }

      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Icon(
          imageVector =
            if (m.verificationStatus == ModelVerificationStatus.HASH_MISMATCH) Icons.Outlined.WarningAmber
            else Icons.Outlined.CheckCircle,
          contentDescription = null,
          tint =
            if (m.verificationStatus == ModelVerificationStatus.HASH_MISMATCH) colors.error
            else colors.primary,
          modifier = Modifier.size(15.dp),
        )
        Text(
          text = "${m.verificationStatus.label} · ${m.actualSha256.take(12)}...",
          style = MaterialTheme.typography.labelSmall,
          color = colors.onSurfaceVariant,
        )
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Button(
          onClick = onToggleMount,
          colors =
            ButtonDefaults.buttonColors(
              containerColor = if (item.isLoaded) colors.surfaceVariant else colors.primary,
              contentColor = if (item.isLoaded) colors.onSurface else colors.onPrimary,
            ),
          modifier = Modifier.testTag("mount_model_button_${m.id}"),
        ) {
          Icon(
            imageVector = if (item.isLoaded) Icons.Outlined.StopCircle else Icons.Outlined.PlayArrow,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
          )
          Spacer(modifier = Modifier.width(6.dp))
          Text(if (item.isLoaded) "卸载句柄" else "挂载运行")
        }

        IconButton(
          onClick = onDelete,
          modifier = Modifier.testTag("delete_model_button_${m.id}"),
        ) {
          Icon(
            imageVector = Icons.Outlined.DeleteOutline,
            contentDescription = "删除本地模型",
            tint = colors.error,
          )
        }
      }
    }
  }
}

@Composable
private fun CatalogModelCard(
  item: ModelCardUiItem,
  isDarkTheme: Boolean,
  onDownload: () -> Unit,
  onCancelDownload: () -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val m = item.entity
  val dl = item.downloadState
  val alpha = if (isDarkTheme) 0.78f else 0.86f

  Surface(
    color = colors.surface.copy(alpha = alpha),
    shape = RoundedCornerShape(16.dp),
    border = BorderStroke(1.dp, colors.outline.copy(alpha = 0.65f)),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(m.name, style = MaterialTheme.typography.titleSmall, color = colors.onSurface)
          Text(
            text = "${m.backend.name} · 文件 ${m.sizeMb} MB · 预计 RAM ${item.ramBudget.totalEstimatedMb} MB",
            style = MaterialTheme.typography.labelSmall,
            color = colors.onSurfaceVariant,
          )
        }
        RiskBadge(item.ramBudget.riskLevel)
      }

      if (m.summary.isNotBlank()) {
        Text(
          text = m.summary,
          style = MaterialTheme.typography.bodySmall,
          color = colors.onSurfaceVariant,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
      }

      when (dl) {
        is DownloadState.Downloading -> {
          val progress =
            if (dl.totalBytes > 0L) (dl.bytesRead.toFloat() / dl.totalBytes.toFloat()).coerceIn(0f, 1f)
            else 0f
          LinearProgressIndicator(
            progress = { progress },
            color = colors.secondary,
            trackColor = colors.outlineVariant,
            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
          )
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text =
                "${dl.bytesRead / (1024 * 1024)} / ${dl.totalBytes / (1024 * 1024)} MB · ${String.format("%.1f", dl.speedMbps)} MB/s",
              style = MaterialTheme.typography.labelSmall,
              color = colors.secondary,
            )
            TextButton(onClick = onCancelDownload) {
              Text("取消", color = colors.error)
            }
          }
        }
        DownloadState.VerifyingSha256 -> {
          LinearProgressIndicator(
            color = colors.primary,
            trackColor = colors.outlineVariant,
            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
          )
          Text("正在计算并核验 SHA-256 摘要...", style = MaterialTheme.typography.labelSmall, color = colors.primary)
        }
        is DownloadState.Failed -> {
          Text(dl.message, style = MaterialTheme.typography.bodySmall, color = colors.error)
          OutlinedButton(onClick = onDownload, border = BorderStroke(1.dp, colors.outline)) {
            Text("重试下载", color = colors.secondary)
          }
        }
        null -> {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Surface(
              color = if (m.backend == BackendType.ONNX) colors.secondaryContainer else colors.surfaceVariant,
              shape = RoundedCornerShape(6.dp),
            ) {
              Text(
                text = "模板: ${m.chatTemplate.displayName}",
                style = MaterialTheme.typography.labelSmall,
                color = if (m.backend == BackendType.ONNX) colors.onSecondaryContainer else colors.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
              )
            }

            if (m.sourceUrl.isBlank()) {
              Text(
                text = "请用上方 SAF 导入本地 .onnx",
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant,
              )
            } else {
              OutlinedButton(
                onClick = onDownload,
                border = BorderStroke(1.dp, colors.secondary.copy(alpha = 0.6f)),
                modifier = Modifier.testTag("download_model_button_${m.id}"),
              ) {
                Icon(Icons.Outlined.Download, contentDescription = null, tint = colors.secondary, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("下载校验", color = colors.secondary)
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun RiskBadge(level: RamRiskLevel) {
  val colors = MaterialTheme.colorScheme
  val (bg, fg) =
    when (level) {
      RamRiskLevel.COMFORTABLE -> colors.primaryContainer to colors.onPrimaryContainer
      RamRiskLevel.WARM_THROTTLE -> colors.tertiaryContainer to colors.onTertiaryContainer
      RamRiskLevel.OOM_DANGER -> colors.errorContainer to colors.onErrorContainer
    }
  Surface(color = bg, shape = RoundedCornerShape(6.dp)) {
    Text(
      text = level.label,
      style = MaterialTheme.typography.labelSmall,
      color = fg,
      modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
    )
  }
}

@Composable
private fun AddManifestDialog(
  onDismiss: () -> Unit,
  onConfirm: (String, String, BackendType, Long, String, ChatTemplateId) -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  var name by remember { mutableStateOf("") }
  var url by remember { mutableStateOf("https://hf-mirror.com/") }
  var sizeStr by remember { mutableStateOf("1100") }
  var sha256 by remember { mutableStateOf("") }
  var backend by remember { mutableStateOf(BackendType.GGUF) }
  var template by remember { mutableStateOf(ChatTemplateId.QWEN_CHATML) }

  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = colors.surface,
    title = { Text("添加 Manifest 模型条目", color = colors.onSurface) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
          value = name,
          onValueChange = { name = it },
          label = { Text("模型名称 (如 Qwen3-1.7B-Q4_K_M)") },
          singleLine = true,
        )
        OutlinedTextField(
          value = url,
          onValueChange = { url = it },
          label = { Text("直链 URL (hf-mirror / 自定义)") },
          singleLine = true,
        )
        OutlinedTextField(
          value = sizeStr,
          onValueChange = { sizeStr = it.filter(Char::isDigit) },
          label = { Text("预估体积 (MB)") },
          singleLine = true,
        )
        OutlinedTextField(
          value = sha256,
          onValueChange = { sha256 = it },
          label = { Text("期望 SHA-256 (可选)") },
          singleLine = true,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          BackendType.entries.forEach { b ->
            FilterChip(
              selected = backend == b,
              onClick = { backend = b },
              label = { Text(b.name) },
            )
          }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          listOf(ChatTemplateId.QWEN_CHATML, ChatTemplateId.LLAMA3, ChatTemplateId.GEMMA).forEach { tpl ->
            FilterChip(
              selected = template == tpl,
              onClick = { template = tpl },
              label = { Text(tpl.name.take(5)) },
            )
          }
        }
      }
    },
    confirmButton = {
      Button(
        onClick = {
          onConfirm(
            name.ifBlank { "Custom-Model" },
            url,
            backend,
            sizeStr.toLongOrNull() ?: 500L,
            sha256,
            template,
          )
        },
        enabled = url.startsWith("http"),
      ) {
        Text("添加到清单")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("取消", color = colors.onSurfaceVariant) }
    },
  )
}
