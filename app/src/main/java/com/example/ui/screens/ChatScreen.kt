package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.FileOpen
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.ChatMessageEntity
import com.example.domain.model.ChatTemplateId
import com.example.domain.model.RuntimeStatus
import com.example.ui.components.LiquidAmbientCanvas
import com.example.ui.components.TerminalMarkdown
import com.example.ui.components.liquidGlass
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
  viewModel: ChatViewModel,
  isDarkTheme: Boolean,
  bottomBarClearance: Dp = 84.dp,
  leftRailClearance: Dp = 0.dp,
  onNavigateToModels: () -> Unit,
  onNavigateToLab: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val colors = MaterialTheme.colorScheme
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  var inputText by rememberSaveable { mutableStateOf("") }
  var showModelSheet by remember { mutableStateOf(false) }
  var showTemplateSheet by remember { mutableStateOf(false) }
  var showSessionsSheet by remember { mutableStateOf(false) }
  val listState = rememberLazyListState()
  val chatBackdrop = rememberLayerBackdrop()

  val modelPicker =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
      if (uri != null) {
        viewModel.importLocalModel(uri)
      }
    }

  LaunchedEffect(state.messages.size, state.streamingText.length) {
    val total = state.messages.size + if (state.isGenerating) 1 else 0
    if (total > 0) {
      listState.animateScrollToItem(total - 1)
    }
  }

  val savedActiveModelName =
    state.downloadedModels.firstOrNull { it.id == state.config.activeModelId }?.name

  val (statusDotColor, activeModelLabel) =
    when (val s = state.runtimeStatus) {
      RuntimeStatus.Unloaded ->
        if (savedActiveModelName != null) {
          colors.secondary.copy(alpha = 0.8f) to savedActiveModelName
        } else {
          colors.onSurfaceVariant.copy(alpha = 0.6f) to "选择模型"
        }
      is RuntimeStatus.Loading -> colors.tertiary to "加载 ${s.modelName}..."
      is RuntimeStatus.Ready -> colors.primary to s.modelName
      is RuntimeStatus.Generating -> colors.primary to s.modelName
      is RuntimeStatus.Error -> colors.error to (s.modelName ?: "模型异常")
    }

  Box(
    // imePadding() lives here, at the single root shared by the scrollable content (Layer 1,
    // including the empty state's "导入模型" button) and the floating input composer
    // (Layer 3) below. Previously only Layer 3 had its own imePadding(), so when the keyboard
    // opened only the composer rose to meet it while the empty-state content stayed put —
    // the composer visually flew up and overlapped it. Consuming the IME inset once here
    // makes every layer rise together by the same amount, so their relative layout never breaks.
    modifier = modifier.fillMaxSize().padding(start = leftRailClearance).imePadding(),
    contentAlignment = Alignment.Center,
  ) {
    // Layer 1: Scrollable canvas captured by chatBackdrop
    Box(
      modifier = Modifier.fillMaxSize().layerBackdrop(chatBackdrop),
      contentAlignment = Alignment.Center,
    ) {
      LiquidAmbientCanvas(isDarkTheme = isDarkTheme)

      Box(modifier = Modifier.fillMaxSize().widthIn(max = 760.dp).padding(horizontal = 16.dp)) {
        if (state.messages.isEmpty() && !state.isGenerating) {
          MinimalClaudeEmptyState(
            isImporting = state.isImporting,
            topClearance = 78.dp,
            bottomClearance = bottomBarClearance + 88.dp,
            onImportClick = { modelPicker.launch(arrayOf("*/*")) },
          )
        } else {
          LazyColumn(
            state = listState,
            contentPadding =
              PaddingValues(
                top = 84.dp,
                bottom = bottomBarClearance + 96.dp,
              ),
            verticalArrangement = Arrangement.spacedBy(20.dp),
            modifier = Modifier.fillMaxSize(),
          ) {
            items(state.messages, key = { it.id }) { msg ->
              EditorialMessageItem(message = msg)
            }
            if (state.isGenerating) {
              item(key = "streaming_bubble") {
                val genStatus = state.runtimeStatus as? RuntimeStatus.Generating
                StreamingEditorialItem(
                  text = state.streamingText,
                  modelName = genStatus?.modelName ?: activeModelLabel,
                  tokensPerSec = genStatus?.tokensPerSec ?: 0.0,
                )
              }
            }
          }
        }
      }
    }

    // Layer 2: Compact Split Floating Liquid Glass Top Controls (leaves top center clear)
    Column(
      modifier =
        Modifier.align(Alignment.TopCenter)
          .statusBarsPadding()
          .widthIn(max = 820.dp)
          .fillMaxWidth()
          .padding(horizontal = 14.dp, vertical = 8.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        // Left compact glass pill: History + EdgeLLM / Active model trigger
        Row(
          modifier =
            Modifier.height(44.dp)
              .liquidGlass(
                backdrop = chatBackdrop,
                isDarkTheme = isDarkTheme,
                shape = CircleShape,
                blurRadius = 18.dp,
                refractionHeight = 10.dp,
                refractionAmount = 20.dp,
              )
              .padding(start = 2.dp, end = 12.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          IconButton(
            onClick = { showSessionsSheet = true },
            modifier = Modifier.size(40.dp).testTag("sessions_history_button"),
          ) {
            Icon(
              imageVector = Icons.Outlined.History,
              contentDescription = "历史对话",
              tint = colors.onSurface,
              modifier = Modifier.size(20.dp),
            )
          }
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier =
              Modifier.clip(CircleShape)
                .clickable { showModelSheet = true }
                .padding(horizontal = 4.dp, vertical = 6.dp)
                .testTag("switch_model_header_button"),
          ) {
            Text(
              text = "EdgeLLM",
              style = MaterialTheme.typography.titleSmall,
              color = colors.onSurface,
            )
            if (savedActiveModelName != null || state.runtimeStatus !is RuntimeStatus.Unloaded) {
              Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(statusDotColor))
            }
          }
        }

        // Right compact glass pill: Theme toggle + New session (+ optional Clear)
        Row(
          modifier =
            Modifier.height(44.dp)
              .liquidGlass(
                backdrop = chatBackdrop,
                isDarkTheme = isDarkTheme,
                shape = CircleShape,
                blurRadius = 18.dp,
                refractionHeight = 10.dp,
                refractionAmount = 20.dp,
              )
              .padding(horizontal = 4.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          IconButton(
            onClick = { viewModel.toggleThemeMode(isDarkTheme) },
            modifier = Modifier.size(40.dp).testTag("toggle_theme_button"),
          ) {
            Icon(
              imageVector = if (isDarkTheme) Icons.Outlined.LightMode else Icons.Outlined.DarkMode,
              contentDescription = if (isDarkTheme) "切换至浅色模式" else "切换至深色模式",
              tint = colors.onSurface,
              modifier = Modifier.size(19.dp),
            )
          }
          IconButton(
            onClick = { viewModel.createNewSession() },
            modifier = Modifier.size(40.dp).testTag("new_session_button"),
          ) {
            Icon(
              imageVector = Icons.Filled.Add,
              contentDescription = "新建对话",
              tint = colors.primary,
              modifier = Modifier.size(20.dp),
            )
          }
          if (state.messages.isNotEmpty()) {
            IconButton(
              onClick = { viewModel.clearCurrentSession() },
              modifier = Modifier.size(40.dp).testTag("clear_chat_button"),
            ) {
              Icon(
                imageVector = Icons.Outlined.DeleteOutline,
                contentDescription = "清空当前对话",
                tint = colors.onSurfaceVariant,
                modifier = Modifier.size(19.dp),
              )
            }
          }
        }
      }

      AnimatedVisibility(visible = state.bannerError != null) {
        val errorMsg = state.bannerError.orEmpty()
        Surface(
          color = colors.surface.copy(alpha = 0.96f),
          shape = RoundedCornerShape(16.dp),
          border = BorderStroke(1.dp, colors.error.copy(alpha = 0.45f)),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.Top,
            ) {
              Text(
                text = errorMsg,
                style = MaterialTheme.typography.bodySmall,
                color = colors.error,
                modifier = Modifier.weight(1f),
              )
              IconButton(
                onClick = { viewModel.dismissError() },
                modifier = Modifier.size(32.dp),
              ) {
                Icon(
                  imageVector = Icons.Outlined.Close,
                  contentDescription = "关闭提示",
                  tint = colors.onSurfaceVariant,
                  modifier = Modifier.size(16.dp),
                )
              }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              TextButton(onClick = onNavigateToModels) {
                Text("前往模型库", color = colors.primary)
              }
              TextButton(onClick = onNavigateToLab) {
                Text("查看设置", color = colors.secondary)
              }
            }
          }
        }
      }
    }

    // Layer 3: Slim Compact Floating Liquid Glass Input Composer
    Box(
      modifier =
        Modifier.align(Alignment.BottomCenter)
          .navigationBarsPadding()
          .padding(bottom = bottomBarClearance - 4.dp)
          .widthIn(max = 520.dp)
          .fillMaxWidth()
          .padding(horizontal = 24.dp),
    ) {
      Row(
        modifier =
          Modifier.fillMaxWidth()
            .liquidGlass(
              backdrop = chatBackdrop,
              isDarkTheme = isDarkTheme,
              shape = RoundedCornerShape(24.dp),
              blurRadius = 20.dp,
              refractionHeight = 12.dp,
              refractionAmount = 24.dp,
            )
            .padding(start = 16.dp, end = 5.dp, top = 5.dp, bottom = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Box(
          modifier = Modifier.weight(1f).padding(vertical = 6.dp),
          contentAlignment = Alignment.CenterStart,
        ) {
          if (inputText.isEmpty()) {
            Text(
              text = "输入消息...",
              style = MaterialTheme.typography.bodyMedium,
              color = colors.onSurfaceVariant,
            )
          }
          BasicTextField(
            value = inputText,
            onValueChange = { inputText = it },
            textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.onSurface),
            cursorBrush = SolidColor(colors.primary),
            maxLines = 4,
            modifier = Modifier.fillMaxWidth().testTag("chat_prompt_input"),
          )
        }

        if (state.isGenerating) {
          FilledIconButton(
            onClick = { viewModel.stopGeneration() },
            colors =
              IconButtonDefaults.filledIconButtonColors(
                containerColor = colors.onSurface,
                contentColor = colors.surface,
              ),
            modifier = Modifier.size(36.dp).testTag("stop_generation_button"),
          ) {
            Icon(
              imageVector = Icons.Filled.Stop,
              contentDescription = "停止生成",
              modifier = Modifier.size(18.dp),
            )
          }
        } else {
          FilledIconButton(
            onClick = {
              val payload = inputText
              inputText = ""
              viewModel.sendMessage(payload)
            },
            enabled = inputText.isNotBlank(),
            colors =
              IconButtonDefaults.filledIconButtonColors(
                containerColor = colors.primary,
                contentColor = colors.onPrimary,
                disabledContainerColor = colors.surfaceVariant.copy(alpha = 0.55f),
                disabledContentColor = colors.onSurfaceVariant.copy(alpha = 0.65f),
              ),
            modifier = Modifier.size(36.dp).testTag("send_prompt_button"),
          ) {
            Icon(
              imageVector = Icons.Filled.ArrowUpward,
              contentDescription = "发送",
              modifier = Modifier.size(18.dp),
            )
          }
        }
      }
    }
  }

  if (showModelSheet) {
    ModalBottomSheet(
      onDismissRequest = { showModelSheet = false },
      containerColor = colors.surface,
    ) {
      Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = "选择本地模型",
            style = MaterialTheme.typography.titleLarge,
            color = colors.onSurface,
          )
          TextButton(
            onClick = {
              showModelSheet = false
              showTemplateSheet = true
            }
          ) {
            Icon(
              imageVector = Icons.Outlined.Tune,
              contentDescription = null,
              tint = colors.secondary,
              modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(state.config.activeTemplateId.displayName, color = colors.secondary)
          }
        }

        if (state.downloadedModels.isEmpty()) {
          Text(
            text = "当前还没有本地模型文件，导入 .gguf 或 .onnx 文件后即可直接对话。",
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant,
          )
        } else {
          state.downloadedModels.forEach { model ->
            val isActive = model.id == state.config.activeModelId
            Surface(
              color = if (isActive) colors.primaryContainer.copy(alpha = 0.5f) else colors.surfaceVariant,
              shape = RoundedCornerShape(14.dp),
              border =
                BorderStroke(
                  1.dp,
                  if (isActive) colors.primary.copy(alpha = 0.7f) else colors.outline.copy(alpha = 0.5f),
                ),
              modifier =
                Modifier.fillMaxWidth()
                  .clip(RoundedCornerShape(14.dp))
                  .clickable {
                    viewModel.switchModel(model)
                    showModelSheet = false
                  },
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Column(modifier = Modifier.weight(1f)) {
                  Text(model.name, style = MaterialTheme.typography.titleSmall, color = colors.onSurface)
                  Text(
                    "${model.backend.name} · ${model.sizeMb} MB · ${model.chatTemplate.displayName}",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                  )
                }
                if (isActive) {
                  Text("使用中", style = MaterialTheme.typography.labelSmall, color = colors.primary)
                }
              }
            }
          }
        }

        HorizontalDivider(color = colors.outline.copy(alpha = 0.5f))

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Button(
            onClick = {
              showModelSheet = false
              modelPicker.launch(arrayOf("*/*"))
            },
            shape = CircleShape,
            colors =
              ButtonDefaults.buttonColors(
                containerColor = colors.primary,
                contentColor = colors.onPrimary,
              ),
            modifier = Modifier.weight(1f),
          ) {
            Icon(Icons.Outlined.FileOpen, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("导入文件")
          }
          OutlinedButton(
            onClick = {
              showModelSheet = false
              onNavigateToModels()
            },
            shape = CircleShape,
            border = BorderStroke(1.dp, colors.outline),
            modifier = Modifier.weight(1f).testTag("sheet_goto_models_button"),
          ) {
            Text("前往模型库", color = colors.onSurface)
          }
        }
        Spacer(modifier = Modifier.height(16.dp))
      }
    }
  }

  if (showTemplateSheet) {
    ModalBottomSheet(
      onDismissRequest = { showTemplateSheet = false },
      containerColor = colors.surface,
    ) {
      Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Text(
          text = "对话模板",
          style = MaterialTheme.typography.titleLarge,
          color = colors.onSurface,
        )
        ChatTemplateId.entries.forEach { tpl ->
          val selected = tpl == state.config.activeTemplateId
          Surface(
            color = if (selected) colors.secondaryContainer.copy(alpha = 0.6f) else colors.surfaceVariant,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, if (selected) colors.secondary else colors.outline.copy(alpha = 0.5f)),
            modifier =
              Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .clickable {
                  viewModel.switchTemplate(tpl)
                  showTemplateSheet = false
                },
          ) {
            Row(
              modifier = Modifier.padding(14.dp),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Column {
                Text(tpl.displayName, style = MaterialTheme.typography.titleSmall, color = colors.onSurface)
                Text(tpl.shortTag, style = MaterialTheme.typography.labelSmall, color = colors.secondary)
              }
              if (selected) {
                Text("当前", style = MaterialTheme.typography.labelSmall, color = colors.secondary)
              }
            }
          }
        }
        Spacer(modifier = Modifier.height(16.dp))
      }
    }
  }

  if (showSessionsSheet) {
    ModalBottomSheet(
      onDismissRequest = { showSessionsSheet = false },
      containerColor = colors.surface,
    ) {
      Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text("历史对话", style = MaterialTheme.typography.titleLarge, color = colors.onSurface)
          Row {
            if (state.messages.isNotEmpty()) {
              TextButton(
                onClick = {
                  viewModel.clearCurrentSession()
                  showSessionsSheet = false
                }
              ) {
                Text("清空当前", color = colors.onSurfaceVariant)
              }
            }
            TextButton(
              onClick = {
                viewModel.createNewSession()
                showSessionsSheet = false
              }
            ) {
              Text("+ 新建", color = colors.primary)
            }
          }
        }
        if (state.sessions.isEmpty()) {
          Text("暂无历史对话", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        } else {
          state.sessions.forEach { sess ->
            val active = sess.id == state.currentSessionId
            Surface(
              color = if (active) colors.surfaceVariant else colors.background,
              shape = RoundedCornerShape(14.dp),
              border =
                BorderStroke(
                  1.dp,
                  if (active) colors.primary.copy(alpha = 0.65f) else colors.outline.copy(alpha = 0.5f),
                ),
              modifier =
                Modifier.fillMaxWidth()
                  .clip(RoundedCornerShape(14.dp))
                  .clickable {
                    viewModel.selectSession(sess.id)
                    showSessionsSheet = false
                  },
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  modifier = Modifier.weight(1f),
                ) {
                  Icon(
                    imageVector = Icons.Outlined.Forum,
                    contentDescription = null,
                    tint = if (active) colors.primary else colors.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                  )
                  Spacer(modifier = Modifier.width(10.dp))
                  Text(
                    text = sess.title,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
                IconButton(onClick = { viewModel.deleteSession(sess.id) }) {
                  Icon(
                    imageVector = Icons.Outlined.DeleteOutline,
                    contentDescription = "删除对话",
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                  )
                }
              }
            }
          }
        }
        Spacer(modifier = Modifier.height(16.dp))
      }
    }
  }
}

@Composable
private fun MinimalClaudeEmptyState(
  isImporting: Boolean,
  topClearance: Dp,
  bottomClearance: Dp,
  onImportClick: () -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  Box(
    modifier = Modifier.fillMaxSize().padding(top = topClearance, bottom = bottomClearance),
    contentAlignment = Alignment.Center,
  ) {
    Column(
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.Center,
      modifier = Modifier.widthIn(max = 360.dp).padding(horizontal = 24.dp),
    ) {
      Icon(
        imageVector = Icons.Outlined.AutoAwesome,
        contentDescription = null,
        tint = colors.primary,
        modifier = Modifier.size(28.dp),
      )
      Spacer(modifier = Modifier.height(16.dp))
      Text(
        text = "本地对话",
        style = MaterialTheme.typography.headlineMedium,
        color = colors.onBackground,
        textAlign = TextAlign.Center,
      )
      Spacer(modifier = Modifier.height(8.dp))
      Text(
        text = "导入本地 GGUF 或 ONNX 模型文件即可开始对话",
        style = MaterialTheme.typography.bodyMedium,
        color = colors.onSurfaceVariant,
        textAlign = TextAlign.Center,
      )
      Spacer(modifier = Modifier.height(28.dp))
      Button(
        onClick = onImportClick,
        enabled = !isImporting,
        shape = CircleShape,
        colors =
          ButtonDefaults.buttonColors(
            containerColor = colors.primary,
            contentColor = colors.onPrimary,
          ),
        contentPadding = PaddingValues(horizontal = 28.dp, vertical = 14.dp),
        modifier = Modifier.minimumInteractiveComponentSize().testTag("empty_import_model_button"),
      ) {
        if (isImporting) {
          CircularProgressIndicator(
            color = colors.onPrimary,
            strokeWidth = 2.dp,
            modifier = Modifier.size(18.dp),
          )
        } else {
          Icon(
            imageVector = Icons.Outlined.FileOpen,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
          )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Text(
          text = if (isImporting) "正在导入..." else "导入模型",
          style = MaterialTheme.typography.titleSmall,
        )
      }
    }
  }
}

@Composable
private fun EditorialMessageItem(message: ChatMessageEntity) {
  val colors = MaterialTheme.colorScheme
  if (message.isUser) {
    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
      Surface(
        color = colors.surfaceVariant,
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.widthIn(max = 540.dp),
      ) {
        Text(
          text = message.content,
          style = MaterialTheme.typography.bodyLarge,
          color = colors.onSurface,
          modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
        )
      }
    }
  } else {
    Column(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(colors.primary))
          Text(
            text = message.modelName.ifBlank { "EdgeLLM" },
            style = MaterialTheme.typography.labelMedium,
            color = colors.onSurfaceVariant,
          )
        }
        if (message.tokensGenerated > 0 || message.wasCancelled) {
          Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            if (message.wasCancelled) {
              Surface(color = colors.tertiaryContainer, shape = RoundedCornerShape(6.dp)) {
                Text(
                  text = "已中断",
                  style = MaterialTheme.typography.labelSmall,
                  color = colors.onTertiaryContainer,
                  modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                )
              }
            }
            if (message.tokensGenerated > 0) {
              Text(
                text = "${String.format("%.1f", message.tokensPerSec)} tok/s",
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant,
              )
            }
          }
        }
      }
      TerminalMarkdown(markdown = message.content, isStreaming = false)
    }
  }
}

@Composable
private fun StreamingEditorialItem(
  text: String,
  modelName: String,
  tokensPerSec: Double,
) {
  val colors = MaterialTheme.colorScheme
  val transition = rememberInfiniteTransition(label = "stream_dot")
  val dotAlpha by
    transition.animateFloat(
      initialValue = 1f,
      targetValue = 0.25f,
      animationSpec = infiniteRepeatable(tween(520), RepeatMode.Reverse),
      label = "stream_dot_alpha",
    )

  Column(
    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Box(
          modifier =
            Modifier.size(8.dp)
              .alpha(dotAlpha)
              .clip(CircleShape)
              .background(colors.primary)
        )
        Text(
          text = modelName,
          style = MaterialTheme.typography.labelMedium,
          color = colors.onSurfaceVariant,
        )
      }
      if (tokensPerSec > 0.0) {
        Text(
          text = "${String.format("%.1f", tokensPerSec)} tok/s",
          style = MaterialTheme.typography.labelSmall,
          color = colors.onSurfaceVariant,
        )
      }
    }
    TerminalMarkdown(markdown = text, isStreaming = true)
  }
}
