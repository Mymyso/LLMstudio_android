package com.example.domain.engine

import android.app.ActivityManager
import android.content.Context
import com.example.domain.model.BackendType
import com.example.domain.model.DeviceMemorySnapshot
import com.example.domain.model.RamBudgetEstimate
import com.example.domain.model.RamRiskLevel
import kotlin.math.max
import kotlin.math.roundToLong

object MemoryEstimator {

  fun readDeviceMemory(context: Context): DeviceMemorySnapshot {
    val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
    val memInfo = ActivityManager.MemoryInfo()
    activityManager?.getMemoryInfo(memInfo)

    val totalMb = max(1024L, memInfo.totalMem / (1024L * 1024L))
    val availMb = max(256L, memInfo.availMem / (1024L * 1024L))
    val cores = Runtime.getRuntime().availableProcessors().coerceAtLeast(2)
    val recommendedThreads = (cores / 2).coerceIn(2, 6)

    return DeviceMemorySnapshot(
      totalRamMb = totalMb,
      availableRamMb = availMb,
      cpuCores = cores,
      recommendedThreads = recommendedThreads,
    )
  }

  fun estimateBudget(
    modelSizeMb: Long,
    nCtx: Int,
    backend: BackendType,
    device: DeviceMemorySnapshot,
  ): RamBudgetEstimate {
    // GGUF mmap maps weights from flash; resident working set + page cache is ~1.05x file size,
    // while ONNX Runtime holds runtime session buffers (~1.2x file size).
    val weightsMb =
      if (backend == BackendType.GGUF) {
        (modelSizeMb * 1.05).roundToLong()
      } else {
        (modelSizeMb * 1.20).roundToLong()
      }

    // Approximate FP16/Q8 KV cache budget scaled by model size tier and context window.
    val kvPer1kCtxMb =
      when {
        modelSizeMb <= 120L -> 16L
        modelSizeMb <= 600L -> 64L
        modelSizeMb <= 1600L -> 140L
        else -> 260L
      }
    val kvCacheMb = max(8L, (kvPer1kCtxMb * (nCtx / 1024.0)).roundToLong())
    val activationOverheadMb = max(64L, (modelSizeMb * 0.14).roundToLong().coerceAtMost(480L))
    val totalEstMb = weightsMb + kvCacheMb + activationOverheadMb

    val totalGb = String.format("%.1f", device.totalRamMb / 1024.0)
    val estGb = String.format("%.2f", totalEstMb / 1024.0)
    val availRatio = totalEstMb.toDouble() / device.availableRamMb.coerceAtLeast(512L)
    val totalRatio = totalEstMb.toDouble() / device.totalRamMb.coerceAtLeast(1024L)

    val (risk, advice) =
      when {
        totalRatio > 0.62 || availRatio > 0.92 ->
          RamRiskLevel.OOM_DANGER to
            "设备总内存 ${totalGb}GB，当前模型+KV 预计占用 ${estGb}GB，极易触发系统强杀 (OOM)。"
        totalRatio > 0.36 || availRatio > 0.65 ->
          RamRiskLevel.WARM_THROTTLE to
            "设备总内存 ${totalGb}GB，预计占用 ${estGb}GB，建议降低 nCtx 或短轮次使用以防降频。"
        else ->
          RamRiskLevel.COMFORTABLE to
            "设备总内存 ${totalGb}GB，预计占用 ${estGb}GB，内存余量充足，适合端侧流畅运行。"
      }

    return RamBudgetEstimate(
      weightsMb = weightsMb,
      kvCacheMb = kvCacheMb,
      activationOverheadMb = activationOverheadMb,
      totalEstimatedMb = totalEstMb,
      riskLevel = risk,
      adviceText = advice,
    )
  }
}
