package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BrightnessAuto
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.domain.model.ChatTemplateId
import com.example.domain.model.ThemeMode
import com.example.ui.components.LiquidAmbientCanvas
import com.example.ui.components.LocalIsDarkTheme
import com.example.ui.components.MemoryBudgetCard
import com.example.ui.components.liquidGlass
import com.example.ui.theme.MonoBodyStyle
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import kotlin.math.roundToInt

@Composable
fun LabScreen(
  viewModel: LabViewModel,
  bottomBarClearance: Dp = 88.dp,
  leftRailClearance: Dp = 0.dp,
  modifier: Modifier = Modifier,
) {
  val colors = MaterialTheme.colorScheme
  val isDark = LocalIsDarkTheme.current
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val cfg = state.config
  val labBackdrop = rememberLayerBackdrop()
  val cardAlpha = if (isDark) 0.78f else 0.86f

  Box(
    modifier = modifier.fillMaxSize().padding(start = leftRailClearance),
    contentAlignment = Alignment.Center,
  ) {
    Box(
      modifier = Modifier.fillMaxSize().layerBackdrop(labBackdrop),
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
        // 0. Theme Mode Selector
        item {
          Surface(
            color = colors.surface.copy(alpha = cardAlpha),
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, colors.outline.copy(alpha = 0.65f)),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(
              modifier = Modifier.padding(14.dp),
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Text(
                text = "外观主题",
                style = MaterialTheme.typography.titleSmall,
                color = colors.onSurface,
              )
              WrapChipRow(
                horizontalSpacing = 8.dp,
                verticalSpacing = 6.dp,
              ) {
                ThemeMode.entries.forEach { mode ->
                  val selected = cfg.themeMode == mode
                  val icon =
                    when (mode) {
                      ThemeMode.DARK -> Icons.Outlined.DarkMode
                      ThemeMode.LIGHT -> Icons.Outlined.LightMode
                      ThemeMode.SYSTEM -> Icons.Outlined.BrightnessAuto
                    }
                  FilterChip(
                    selected = selected,
                    onClick = { viewModel.setThemeMode(mode) },
                    leadingIcon = {
                      Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp))
                    },
                    label = { Text(mode.label) },
                    colors =
                      FilterChipDefaults.filterChipColors(
                        selectedContainerColor = colors.primaryContainer,
                        selectedLabelColor = colors.onPrimaryContainer,
                        selectedLeadingIconColor = colors.onPrimaryContainer,
                      ),
                    modifier = Modifier.testTag("lab_theme_chip_${mode.name}"),
                  )
                }
              }
            }
          }
        }

        // 1. Chat Template Inspector
        item {
          Surface(
            color = colors.surface.copy(alpha = cardAlpha),
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, colors.outline.copy(alpha = 0.65f)),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(
              modifier = Modifier.padding(14.dp),
              verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              Text(
                text = "对话模板与系统提示词",
                style = MaterialTheme.typography.titleSmall,
                color = colors.onSurface,
              )

              WrapChipRow(
                horizontalSpacing = 8.dp,
                verticalSpacing = 6.dp,
              ) {
                ChatTemplateId.entries.forEach { tpl ->
                  val selected = tpl == cfg.activeTemplateId
                  FilterChip(
                    selected = selected,
                    onClick = { viewModel.setTemplate(tpl) },
                    label = { Text(tpl.displayName) },
                    colors =
                      FilterChipDefaults.filterChipColors(
                        selectedContainerColor = colors.secondaryContainer,
                        selectedLabelColor = colors.onSecondaryContainer,
                      ),
                    modifier = Modifier.testTag("lab_template_chip_${tpl.name}"),
                  )
                }
              }

              OutlinedTextField(
                value = cfg.systemPrompt,
                onValueChange = { viewModel.setSystemPrompt(it) },
                label = { Text("System Prompt") },
                minLines = 2,
                maxLines = 3,
                modifier = Modifier.fillMaxWidth().testTag("lab_system_prompt_input"),
              )

              if (cfg.activeTemplateId == ChatTemplateId.CUSTOM) {
                OutlinedTextField(
                  value = cfg.customTemplatePattern,
                  onValueChange = { viewModel.setCustomPattern(it) },
                  label = { Text("自定义模板格式 ({system} / {user} / {history})") },
                  minLines = 2,
                  modifier = Modifier.fillMaxWidth().testTag("lab_custom_pattern_input"),
                )
              }

              Text(
                text = "原始拼接预览 (Stop Tokens: ${state.stopTokensPreview.joinToString(", ")})",
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant,
              )
              Surface(
                color = colors.background.copy(alpha = 0.75f),
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, colors.outline.copy(alpha = 0.6f)),
                modifier = Modifier.fillMaxWidth(),
              ) {
                Text(
                  text = state.renderedTemplatePreview,
                  style = MonoBodyStyle,
                  color = colors.primary,
                  modifier =
                    Modifier.fillMaxWidth()
                      .horizontalScroll(rememberScrollState())
                      .padding(10.dp),
                )
              }
            }
          }
        }

        // 2. Context Window & KV Cache Memory Impact
        item {
          Surface(
            color = colors.surface.copy(alpha = cardAlpha),
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, colors.outline.copy(alpha = 0.65f)),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(
              modifier = Modifier.padding(14.dp),
              verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              Text(
                text = "生成参数与上下文窗口",
                style = MaterialTheme.typography.titleSmall,
                color = colors.onSurface,
              )

              Text(
                text = "上下文窗口 nCtx = ${cfg.nCtx}",
                style = MaterialTheme.typography.labelMedium,
                color = colors.onSurface,
              )
              WrapChipRow(horizontalSpacing = 8.dp, verticalSpacing = 6.dp) {
                listOf(512, 1024, 2048, 4096, 8192).forEach { ctx ->
                  FilterChip(
                    selected = cfg.nCtx == ctx,
                    onClick = { viewModel.setNCtx(ctx) },
                    label = { Text("$ctx") },
                    colors =
                      FilterChipDefaults.filterChipColors(
                        selectedContainerColor = colors.primaryContainer,
                        selectedLabelColor = colors.onPrimaryContainer,
                      ),
                  )
                }
              }

              val maxThreads = state.deviceMemory.cpuCores.coerceAtLeast(2)
              Text(
                text = "推理线程 nThreads = ${cfg.nThreads}（推荐 ${state.deviceMemory.recommendedThreads}）",
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant,
              )
              Slider(
                value = cfg.nThreads.toFloat(),
                onValueChange = { viewModel.setNThreads(it.roundToInt().coerceIn(1, maxThreads)) },
                valueRange = 1f..maxThreads.toFloat(),
                steps = (maxThreads - 2).coerceAtLeast(0),
                colors = SliderDefaults.colors(thumbColor = colors.primary, activeTrackColor = colors.primary),
              )

              Text(
                text = "Temperature = ${String.format("%.2f", cfg.temperature)} · Top-P = ${String.format("%.2f", cfg.topP)}",
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant,
              )
              Slider(
                value = cfg.temperature,
                onValueChange = { viewModel.setTemperature(it) },
                valueRange = 0.0f..1.5f,
                colors = SliderDefaults.colors(thumbColor = colors.secondary, activeTrackColor = colors.secondary),
              )
              Slider(
                value = cfg.topP,
                onValueChange = { viewModel.setTopP(it) },
                valueRange = 0.1f..1.0f,
                colors = SliderDefaults.colors(thumbColor = colors.secondary, activeTrackColor = colors.secondary),
              )

              Text(
                text = "单轮最大生成 Token = ${cfg.maxTokens}",
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant,
              )
              Slider(
                value = cfg.maxTokens.toFloat(),
                onValueChange = { viewModel.setMaxTokens(it.roundToInt()) },
                valueRange = 64f..1024f,
                colors = SliderDefaults.colors(thumbColor = colors.primary, activeTrackColor = colors.primary),
              )
            }
          }
        }

        item {
          MemoryBudgetCard(device = state.deviceMemory, budget = state.simulatedBudget)
        }

        // 3. Dual-Backend Diagnostics
        item {
          Surface(
            color = colors.surface.copy(alpha = cardAlpha),
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, colors.outline.copy(alpha = 0.65f)),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(
              modifier = Modifier.padding(14.dp),
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Text(
                text = "双后端运行时自检 (${state.deviceAbi})",
                style = MaterialTheme.typography.titleSmall,
                color = colors.onSurface,
              )

              DiagnosticRow(
                name = "ONNX Runtime (OrtSession)",
                badge = "v${state.onnxRuntimeVersion} · 就绪",
                ok = true,
                detail = "支持直接加载 .onnx（含 25M/30M BiCrossGate INT8），校验输入/输出张量签名并执行自回归解码。",
              )

              DiagnosticRow(
                name = "GGUF JNI (LlamaBridge / llama_jni.so)",
                badge = if (state.llamaJniLoaded) "已链接" else "骨架待链接",
                ok = state.llamaJniLoaded,
                detail =
                  if (state.llamaJniLoaded) {
                    "libllama_jni.so 已加载，可执行 load / eval / reset / cancel。"
                  } else {
                    "Kotlin GGUF 二进制头解析器已就绪，C++ JNI 源码与 CMakeLists 已生成；接入上游 llama.cpp 源码编译即可启用原生推理。"
                  },
              )
            }
          }
        }

        item { Spacer(modifier = Modifier.height(12.dp)) }
      }
    }

    // Floating Liquid Glass Header over labBackdrop
    Row(
      modifier =
        Modifier.align(Alignment.TopCenter)
          .statusBarsPadding()
          .widthIn(max = 820.dp)
          .fillMaxWidth()
          .padding(horizontal = 12.dp, vertical = 6.dp)
          .liquidGlass(
            backdrop = labBackdrop,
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
        text = "偏好与设置",
        style = MaterialTheme.typography.titleLarge,
        color = colors.onSurface,
      )
    }
  }
}

@Composable
private fun DiagnosticRow(
  name: String,
  badge: String,
  ok: Boolean,
  detail: String,
) {
  val colors = MaterialTheme.colorScheme
  Surface(
    color = colors.surfaceVariant.copy(alpha = 0.72f),
    shape = RoundedCornerShape(10.dp),
    border = BorderStroke(1.dp, colors.outline.copy(alpha = 0.6f)),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(10.dp),
      verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(name, style = MaterialTheme.typography.labelMedium, color = colors.onSurface)
        Surface(
          color = if (ok) colors.primaryContainer else colors.tertiaryContainer,
          shape = RoundedCornerShape(6.dp),
        ) {
          Text(
            text = badge,
            style = MaterialTheme.typography.labelSmall,
            color = if (ok) colors.onPrimaryContainer else colors.onTertiaryContainer,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
          )
        }
      }
      Text(detail, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
    }
  }
}

@Composable
private fun WrapChipRow(
  horizontalSpacing: Dp = 8.dp,
  verticalSpacing: Dp = 6.dp,
  modifier: Modifier = Modifier,
  content: @Composable () -> Unit,
) {
  Layout(content = content, modifier = modifier) { measurables, constraints ->
    val hGap = horizontalSpacing.roundToPx()
    val vGap = verticalSpacing.roundToPx()
    val maxWidth = constraints.maxWidth
    val childConstraints = constraints.copy(minWidth = 0, minHeight = 0)
    val placeables = measurables.map { it.measure(childConstraints) }

    val rows = mutableListOf<MutableList<Pair<androidx.compose.ui.layout.Placeable, Int>>>()
    var currentRow = mutableListOf<Pair<androidx.compose.ui.layout.Placeable, Int>>()
    var x = 0
    for (p in placeables) {
      val nextX = if (currentRow.isEmpty()) p.width else x + hGap + p.width
      if (currentRow.isNotEmpty() && nextX > maxWidth) {
        rows.add(currentRow)
        currentRow = mutableListOf()
        x = 0
      }
      val posX = if (currentRow.isEmpty()) 0 else x + hGap
      currentRow.add(p to posX)
      x = posX + p.width
    }
    if (currentRow.isNotEmpty()) rows.add(currentRow)

    val rowHeights = rows.map { row -> row.maxOfOrNull { it.first.height } ?: 0 }
    val totalHeight =
      if (rowHeights.isEmpty()) 0
      else rowHeights.sum() + vGap * (rowHeights.size - 1)

    layout(width = maxWidth, height = totalHeight.coerceIn(constraints.minHeight, constraints.maxHeight)) {
      var y = 0
      rows.forEachIndexed { rIdx, row ->
        val rowHeight = rowHeights[rIdx]
        row.forEach { (placeable, px) ->
          placeable.placeRelative(x = px, y = y + (rowHeight - placeable.height) / 2)
        }
        y += rowHeight + vGap
      }
    }
  }
}
