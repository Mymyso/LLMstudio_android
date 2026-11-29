package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.example.domain.model.DeviceMemorySnapshot
import com.example.domain.model.RamBudgetEstimate
import com.example.domain.model.RamRiskLevel

@Composable
fun MemoryBudgetCard(
  device: DeviceMemorySnapshot,
  budget: RamBudgetEstimate?,
  modifier: Modifier = Modifier,
) {
  val colors = MaterialTheme.colorScheme
  Surface(
    color = colors.surface.copy(alpha = 0.90f),
    shape = RoundedCornerShape(18.dp),
    border = BorderStroke(1.dp, colors.outline.copy(alpha = 0.7f)),
    modifier = modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = "设备内存评估",
          style = MaterialTheme.typography.titleSmall,
          color = colors.onSurface,
        )
        if (budget != null) {
          val (badgeBg, badgeFg) =
            when (budget.riskLevel) {
              RamRiskLevel.COMFORTABLE -> colors.primaryContainer to colors.onPrimaryContainer
              RamRiskLevel.WARM_THROTTLE -> colors.tertiaryContainer to colors.onTertiaryContainer
              RamRiskLevel.OOM_DANGER -> colors.errorContainer to colors.onErrorContainer
            }
          Surface(color = badgeBg, shape = RoundedCornerShape(6.dp)) {
            Text(
              text = budget.riskLevel.label,
              style = MaterialTheme.typography.labelSmall,
              color = badgeFg,
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            )
          }
        }
      }

      val usedMb = (device.totalRamMb - device.availableRamMb).coerceAtLeast(0L)
      val estExtraMb = budget?.totalEstimatedMb ?: 0L
      val ratio =
        ((usedMb + estExtraMb).toFloat() / device.totalRamMb.coerceAtLeast(1024L).toFloat())
          .coerceIn(0.05f, 1f)

      val barColor =
        when (budget?.riskLevel) {
          RamRiskLevel.OOM_DANGER -> colors.error
          RamRiskLevel.WARM_THROTTLE -> colors.tertiary
          else -> colors.primary
        }

      LinearProgressIndicator(
        progress = { ratio },
        color = barColor,
        trackColor = colors.outlineVariant,
        modifier = Modifier.fillMaxWidth().height(7.dp).clip(RoundedCornerShape(4.dp)),
      )

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(
          text = "总内存 ${device.totalRamMb} MB · 可用 ${device.availableRamMb} MB",
          style = MaterialTheme.typography.labelSmall,
          color = colors.onSurface,
        )
        Text(
          text = "${device.cpuCores} 核 · 推荐 ${device.recommendedThreads}T",
          style = MaterialTheme.typography.labelSmall,
          color = colors.onSurfaceVariant,
        )
      }

      if (budget != null) {
        Text(
          text =
            "权重 ${budget.weightsMb}MB + KV ${budget.kvCacheMb}MB + 激活 ${budget.activationOverheadMb}MB = ${budget.totalEstimatedMb}MB",
          style = MaterialTheme.typography.labelSmall,
          color = colors.onSurfaceVariant,
        )
        Text(
          text = budget.adviceText,
          style = MaterialTheme.typography.bodySmall,
          color = colors.onSurfaceVariant,
        )
      }
    }
  }
}
