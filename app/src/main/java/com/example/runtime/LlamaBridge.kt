package com.example.runtime

import com.example.domain.engine.GgufHeaderParser
import com.example.domain.model.InferenceTelemetry
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext

/**
 * JNI bridge to llama.cpp C API (libllama_jni.so).
 * Safely probes native library availability and pairs with pure-Kotlin GgufHeaderParser
 * so GGUF files can be inspected even before linking upstream llama.cpp binaries.
 */
class LlamaBridge : InferenceEngine {

  private var nativeHandle: Long = 0L
  private var loadedPath: String? = null
  private val cancelRequested = AtomicBoolean(false)

  external fun load(path: String, nCtx: Int, nThreads: Int): Long

  external fun eval(handle: Long, tokens: IntArray): FloatArray

  external fun reset(handle: Long)

  external fun cancel(handle: Long)

  external fun unload(handle: Long)

  override suspend fun loadModel(path: String, nCtx: Int, nThreads: Int): Result<LoadedModelInfo> =
    withContext(Dispatchers.IO) {
      val file = File(path)
      val inspection = GgufHeaderParser.inspect(file)
      if (!inspection.valid) {
        return@withContext Result.failure(
          IllegalArgumentException(inspection.errorMessage ?: "无效的 GGUF 文件")
        )
      }

      if (nativeHandle != 0L && isNativeLoaded) {
        runCatching { unload(nativeHandle) }
        nativeHandle = 0L
      }

      val summary =
        buildString {
          append("GGUF v${inspection.version}")
          append(" · ${inspection.tensorCount} tensors")
          if (inspection.blockCount > 0) append(" · ${inspection.blockCount}L")
          if (inspection.contextLength > 0) append(" · maxCtx=${inspection.contextLength}")
        }

      if (!isNativeLoaded) {
        loadedPath = path
        return@withContext Result.success(
          LoadedModelInfo(
            arch = inspection.architecture,
            tensorSummary = summary,
            nativeReady = false,
          )
        )
      }

      val handle = runCatching { load(path, nCtx, nThreads) }.getOrDefault(0L)
      if (handle == 0L) {
        return@withContext Result.failure(
          IllegalStateException("llama_jni.load() 返回空句柄，请检查模型文件与上下文参数。")
        )
      }
      nativeHandle = handle
      loadedPath = path
      Result.success(
        LoadedModelInfo(
          arch = inspection.architecture,
          tensorSummary = summary,
          nativeReady = true,
        )
      )
    }

  override fun generateStream(
    formattedPrompt: String,
    stopTokens: List<String>,
    temperature: Float,
    topP: Float,
    maxTokens: Int,
  ): Flow<GenerationEvent> =
    flow {
      cancelRequested.set(false)
      if (!isNativeLoaded) {
        emit(
          GenerationEvent.Failed(
            message =
              "已成功读取 GGUF 元信息 (${loadedPath?.substringAfterLast('/') ?: "model"})，" +
                "但 APK 尚未链接编译后的 libllama_jni.so（需接入 llama.cpp C++ 源码编译）。",
            isNativeMissing = true,
          )
        )
        return@flow
      }

      if (nativeHandle == 0L) {
        emit(GenerationEvent.Failed("GGUF 会话句柄未加载"))
        return@flow
      }

      val startNs = System.nanoTime()
      // Native JNI scaffold is linked; invoke eval/cancel safely.
      val logits = eval(nativeHandle, intArrayOf(1))
      if (cancelRequested.get()) {
        emit(GenerationEvent.Cancelled(InferenceTelemetry()))
        return@flow
      }
      if (logits.isEmpty()) {
        emit(
          GenerationEvent.Failed(
            message =
              "libllama_jni.so 已加载，但当前为骨架实现（尚未链接上游 llama.cpp decode/sampler 循环）。",
            isNativeMissing = true,
          )
        )
        return@flow
      }
      val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
      emit(GenerationEvent.Completed(InferenceTelemetry(ttftMs = elapsedMs)))
    }.flowOn(Dispatchers.Default)

  override fun cancel() {
    cancelRequested.set(true)
    if (isNativeLoaded && nativeHandle != 0L) {
      runCatching { cancel(nativeHandle) }
    }
  }

  override fun resetContext() {
    if (isNativeLoaded && nativeHandle != 0L) {
      runCatching { reset(nativeHandle) }
    }
  }

  override suspend fun unload() =
    withContext(Dispatchers.IO) {
      if (isNativeLoaded && nativeHandle != 0L) {
        runCatching { unload(nativeHandle) }
      }
      nativeHandle = 0L
      loadedPath = null
    }

  companion object {
    val nativeProbeResult: Pair<Boolean, String?> by lazy {
      try {
        System.loadLibrary("llama_jni")
        true to null
      } catch (t: UnsatisfiedLinkError) {
        false to (t.message ?: "UnsatisfiedLinkError: libllama_jni.so 未打包")
      }
    }

    val isNativeLoaded: Boolean
      get() = nativeProbeResult.first

    val nativeError: String?
      get() = nativeProbeResult.second
  }
}
