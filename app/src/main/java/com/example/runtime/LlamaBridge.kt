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
 * JNI bridge to llama.cpp's public C API (libllama_jni.so), fetched and compiled from upstream
 * llama.cpp source by app/src/main/cpp/CMakeLists.txt (see LLAMA_CPP_GIT_TAG there).
 *
 * Contract with the native side (app/src/main/cpp/llama_jni.cpp):
 *  - nativeLoad          : load GGUF weights + create an inference context, returns a handle.
 *  - nativeTokenize       : vocab-aware text -> token ids (replaces any guesswork tokenization).
 *  - nativeEvalPrompt      : runs the forward pass over the prompt tokens and builds the sampler
 *                            chain for this generation (temperature / top-k / top-p).
 *  - nativeGenerateNext     : samples + decodes exactly one new token per call, so the Kotlin
 *                            Flow below can stream pieces as soon as they are produced.
 *  - nativeTokenToPiece / nativeIsEog : vocab-aware detokenization + end-of-generation check.
 *  - nativeReset / nativeCancel / nativeUnload : KV-cache reset, cooperative cancellation, free.
 *
 * Still safely probes native library availability so GGUF header parsing keeps working even on
 * a build where libllama_jni.so has not been compiled yet (see isNativeLoaded / nativeError).
 */
class LlamaBridge : InferenceEngine {

  private var nativeHandle: Long = 0L
  private var loadedPath: String? = null
  private val cancelRequested = AtomicBoolean(false)

  private external fun nativeLoad(path: String, nCtx: Int, nThreads: Int): Long

  private external fun nativeTokenize(handle: Long, text: String, addSpecial: Boolean): IntArray

  private external fun nativeEvalPrompt(
    handle: Long,
    tokens: IntArray,
    temperature: Float,
    topK: Int,
    topP: Float,
  ): Boolean

  private external fun nativeGenerateNext(handle: Long): Int

  private external fun nativeTokenToPiece(handle: Long, token: Int): String

  private external fun nativeIsEog(handle: Long, token: Int): Boolean

  private external fun nativeReset(handle: Long)

  private external fun nativeCancel(handle: Long)

  private external fun nativeUnload(handle: Long)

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
        runCatching { nativeUnload(nativeHandle) }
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

      val handle = runCatching { nativeLoad(path, nCtx, nThreads) }.getOrDefault(0L)
      if (handle == 0L) {
        return@withContext Result.failure(
          IllegalStateException(
            "llama_model_load_from_file() 返回空句柄，请检查模型文件是否损坏、架构是否受支持，或设备内存是否不足。"
          )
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
                "但 APK 尚未链接编译后的 libllama_jni.so（需要本机联网并由 Android Studio 的" +
                " CMake/NDK 构建拉取并编译 llama.cpp 上游源码）。",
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
      val tokens = runCatching { nativeTokenize(nativeHandle, formattedPrompt, true) }.getOrNull()
      if (tokens == null || tokens.isEmpty()) {
        emit(GenerationEvent.Failed("llama_tokenize() 失败或返回空 token 序列"))
        return@flow
      }

      val evalOk =
        runCatching { nativeEvalPrompt(nativeHandle, tokens, temperature, DEFAULT_TOP_K, topP) }
          .getOrDefault(false)
      if (!evalOk) {
        emit(GenerationEvent.Failed("llama_decode() 处理 prompt 失败，可能是上下文长度(nCtx)不足或内存不够"))
        return@flow
      }
      val ttftMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)

      val generatedText = StringBuilder()
      var tokensGenerated = 0

      try {
        for (step in 0 until maxTokens.coerceIn(1, 4096)) {
          if (cancelRequested.get()) {
            val elapsedSec = ((System.nanoTime() - startNs) / 1_000_000_000.0).coerceAtLeast(0.001)
            emit(
              GenerationEvent.Cancelled(
                InferenceTelemetry(
                  ttftMs = ttftMs,
                  tokensPerSec = tokensGenerated / elapsedSec,
                  tokensGenerated = tokensGenerated,
                )
              )
            )
            return@flow
          }

          val token = nativeGenerateNext(nativeHandle)
          if (token < 0) {
            emit(GenerationEvent.Failed("llama_decode() 在生成过程中失败，已中止"))
            return@flow
          }
          if (nativeIsEog(nativeHandle, token)) break

          val piece = nativeTokenToPiece(nativeHandle, token)
          if (piece.isNotEmpty()) {
            generatedText.append(piece)
            tokensGenerated++
            emit(GenerationEvent.Token(piece))
          }

          if (stopTokens.any { stop -> stop.isNotEmpty() && generatedText.endsWith(stop) }) break
        }

        val elapsedSec = ((System.nanoTime() - startNs) / 1_000_000_000.0).coerceAtLeast(0.001)
        emit(
          GenerationEvent.Completed(
            InferenceTelemetry(
              ttftMs = ttftMs,
              tokensPerSec = tokensGenerated / elapsedSec,
              tokensGenerated = tokensGenerated,
            )
          )
        )
      } catch (ex: Exception) {
        emit(GenerationEvent.Failed("GGUF 推理执行异常: ${ex.message ?: ex::class.simpleName}"))
      }
    }.flowOn(Dispatchers.Default)

  override fun cancel() {
    cancelRequested.set(true)
    if (isNativeLoaded && nativeHandle != 0L) {
      runCatching { nativeCancel(nativeHandle) }
    }
  }

  override fun resetContext() {
    if (isNativeLoaded && nativeHandle != 0L) {
      runCatching { nativeReset(nativeHandle) }
    }
  }

  override suspend fun unload() =
    withContext(Dispatchers.IO) {
      if (isNativeLoaded && nativeHandle != 0L) {
        runCatching { nativeUnload(nativeHandle) }
      }
      nativeHandle = 0L
      loadedPath = null
    }

  companion object {
    private const val DEFAULT_TOP_K = 40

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
