package com.example.runtime

import ai.onnxruntime.OnnxJavaType
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import ai.onnxruntime.TensorInfo
import com.example.domain.engine.HfTokenizer
import com.example.domain.model.InferenceTelemetry
import java.io.File
import java.nio.LongBuffer
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.exp
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext

/**
 * Real ONNX Runtime Android inference engine (OrtEnvironment + OrtSession).
 * Supports inspecting arbitrary .onnx models (including 25M-30M BiCrossGate int8)
 * and executing autoregressive token decoding loops over INT64/INT32 sequence inputs.
 *
 * Text <-> token-id conversion uses a real vocab-aware [HfTokenizer] when one has been
 * attached via [attachTokenizer] (loaded from a model's tokenizer.json). Without one, it
 * falls back to a raw UTF-8 byte-as-token-id scheme that only produces valid text for a
 * model that was itself trained on that exact byte-level scheme — this fallback is kept
 * for such models, but is no longer the only option, and callers should prefer attaching
 * a real tokenizer whenever the ONNX checkpoint ships one.
 */
class OnnxInferenceEngine : InferenceEngine {

  private val env: OrtEnvironment by lazy { OrtEnvironment.getEnvironment() }
  private var session: OrtSession? = null
  private var inputNames: List<String> = emptyList()
  private var primaryInputType: OnnxJavaType = OnnxJavaType.INT64
  private var outputLogitName: String = ""
  private val cancelRequested = AtomicBoolean(false)
  private var tokenizer: HfTokenizer? = null

  /** Attach (or clear, with null) a real tokenizer loaded from the model's tokenizer.json. */
  fun attachTokenizer(tokenizer: HfTokenizer?) {
    this.tokenizer = tokenizer
  }

  fun inspectModelMetadata(path: String): Result<String> {
    return runCatching {
      val opts = OrtSession.SessionOptions().apply { setIntraOpNumThreads(2) }
      env.createSession(path, opts).use { tempSession ->
        formatTensorSignature(tempSession)
      }
    }
  }

  override suspend fun loadModel(path: String, nCtx: Int, nThreads: Int): Result<LoadedModelInfo> =
    withContext(Dispatchers.IO) {
      val file = File(path)
      if (!file.exists()) {
        return@withContext Result.failure(IllegalArgumentException("ONNX 文件不存在: $path"))
      }

      unload()

      runCatching {
        val opts =
          OrtSession.SessionOptions().apply {
            setIntraOpNumThreads(nThreads.coerceIn(1, 8))
            setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
          }
        val created = env.createSession(path, opts)
        session = created

        inputNames = created.inputInfo.keys.toList()
        val firstInputInfo = created.inputInfo.values.firstOrNull()?.info as? TensorInfo
        primaryInputType = firstInputInfo?.type ?: OnnxJavaType.INT64
        outputLogitName = created.outputInfo.keys.firstOrNull().orEmpty()

        val signature = formatTensorSignature(created)
        LoadedModelInfo(
          arch = "onnxruntime",
          tensorSummary = signature,
          nativeReady = true,
        )
      }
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
      val activeSession = session
      if (activeSession == null) {
        emit(GenerationEvent.Failed("ONNX 会话未加载，请先在模型管理器中挂载 .onnx 模型"))
        return@flow
      }

      val primaryInput = inputNames.firstOrNull()
      if (primaryInput.isNullOrBlank()) {
        emit(GenerationEvent.Failed("ONNX 模型缺少输入节点"))
        return@flow
      }

      val inputTensorInfo = activeSession.inputInfo[primaryInput]?.info as? TensorInfo
      if (inputTensorInfo == null ||
        (inputTensorInfo.type != OnnxJavaType.INT64 && inputTensorInfo.type != OnnxJavaType.INT32)
      ) {
        emit(
          GenerationEvent.Failed(
            "当前 ONNX 模型主输入类型为 ${inputTensorInfo?.type ?: "Unknown"}，" +
              "自回归文本解码需要 INT64/INT32 token_ids 张量。模型签名：${formatTensorSignature(activeSession)}"
          )
        )
        return@flow
      }

      val startNs = System.nanoTime()
      var ttftMs = 0L
      val generatedText = StringBuilder()
      val activeTokenizer = tokenizer
      val tokenBuffer: MutableList<Long> =
        if (activeTokenizer != null) {
          activeTokenizer.encode(formattedPrompt, addBos = true).map { it.toLong() }.toMutableList()
        } else {
          // No tokenizer.json attached: fall back to treating raw UTF-8 bytes as token ids.
          // Only produces coherent text for a model actually trained on this exact scheme.
          formattedPrompt.toByteArray(Charsets.UTF_8).map { (it.toInt() and 0xFF).toLong() }.toMutableList()
        }
      if (tokenBuffer.isEmpty()) tokenBuffer.add(1L)

      var tokensGenerated = 0
      val stepLimit = maxTokens.coerceIn(16, 256)
      val utf8Pending = ArrayList<Byte>(4)

      try {
        for (step in 0 until stepLimit) {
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

          val nextTokenId = runSingleStep(activeSession, primaryInput, tokenBuffer, temperature, topP)
          if (step == 0) {
            ttftMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
          }

          val isEos =
            if (activeTokenizer != null) activeTokenizer.isEos(nextTokenId.toInt())
            else nextTokenId == 0L || nextTokenId == 2L
          if (isEos) break
          tokenBuffer.add(nextTokenId)
          tokensGenerated++

          val piece =
            if (activeTokenizer != null) {
              activeTokenizer.decodeToken(nextTokenId.toInt())
            } else {
              utf8Pending.add((nextTokenId.toInt() and 0xFF).toByte())
              flushCompleteUtf8(utf8Pending)
            }
          if (piece.isNotEmpty()) {
            generatedText.append(piece)
            emit(GenerationEvent.Token(piece))
          }

          if (stopTokens.any { stop -> generatedText.endsWith(stop) }) {
            break
          }
        }
        if (utf8Pending.isNotEmpty()) {
          val tail = String(utf8Pending.toByteArray(), Charsets.UTF_8)
          utf8Pending.clear()
          if (tail.isNotEmpty()) {
            generatedText.append(tail)
            emit(GenerationEvent.Token(tail))
          }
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
        emit(GenerationEvent.Failed("ONNX 推理执行异常: ${ex.message ?: ex::class.simpleName}"))
      }
    }.flowOn(Dispatchers.Default)

  private fun runSingleStep(
    activeSession: OrtSession,
    primaryInput: String,
    tokens: List<Long>,
    temperature: Float,
    topP: Float,
  ): Long {
    val shape = longArrayOf(1L, tokens.size.toLong())
    val inputTensor =
      OnnxTensor.createTensor(env, LongBuffer.wrap(tokens.toLongArray()), shape)

    val extraTensors = mutableListOf<OnnxTensor>()
    val inputs = LinkedHashMap<String, OnnxTensor>()
    inputs[primaryInput] = inputTensor

    // Provide attention_mask if the ONNX graph expects one.
    if ("attention_mask" in inputNames) {
      val mask = LongArray(tokens.size) { 1L }
      val maskTensor = OnnxTensor.createTensor(env, LongBuffer.wrap(mask), shape)
      inputs["attention_mask"] = maskTensor
      extraTensors.add(maskTensor)
    }

    return try {
      activeSession.run(inputs).use { result ->
        val rawValue = result[0].value
        val lastLogits = extractLastStepLogits(rawValue)
        if (lastLogits.isEmpty()) 2L else sampleLogits(lastLogits, temperature, topP).toLong()
      }
    } finally {
      inputTensor.close()
      extraTensors.forEach { it.close() }
    }
  }

  private fun extractLastStepLogits(raw: Any?): FloatArray {
    return when (raw) {
      is Array<*> -> {
        val batch0 = raw.firstOrNull()
        when (batch0) {
          is Array<*> -> (batch0.lastOrNull() as? FloatArray) ?: FloatArray(0)
          is FloatArray -> batch0
          else -> FloatArray(0)
        }
      }
      is FloatArray -> raw
      else -> FloatArray(0)
    }
  }

  private fun sampleLogits(logits: FloatArray, temperature: Float, topP: Float): Int {
    if (temperature <= 0.05f) {
      var bestIdx = 0
      var bestVal = Float.NEGATIVE_INFINITY
      for (i in logits.indices) {
        if (logits[i] > bestVal) {
          bestVal = logits[i]
          bestIdx = i
        }
      }
      return bestIdx
    }
    val scaled = FloatArray(logits.size)
    var maxLogit = Float.NEGATIVE_INFINITY
    for (i in logits.indices) {
      val v = logits[i] / temperature
      scaled[i] = v
      if (v > maxLogit) maxLogit = v
    }
    var sumExp = 0.0
    val probs = DoubleArray(logits.size)
    for (i in logits.indices) {
      val p = exp((scaled[i] - maxLogit).toDouble())
      probs[i] = p
      sumExp += p
    }
    val indexed = probs.indices.sortedByDescending { probs[it] }
    var cumulative = 0.0
    val candidates = ArrayList<Pair<Int, Double>>()
    for (idx in indexed) {
      val norm = probs[idx] / sumExp
      candidates.add(idx to norm)
      cumulative += norm
      if (cumulative >= topP.toDouble()) break
    }
    val r = Random.nextDouble() * cumulative
    var acc = 0.0
    for ((idx, p) in candidates) {
      acc += p
      if (acc >= r) return idx
    }
    return candidates.firstOrNull()?.first ?: 0
  }

  override fun cancel() {
    cancelRequested.set(true)
  }

  override fun resetContext() {
    // Stateless sequence buffer reset per turn.
  }

  override suspend fun unload() =
    withContext(Dispatchers.IO) {
      runCatching { session?.close() }
      session = null
      inputNames = emptyList()
      outputLogitName = ""
    }

  private fun flushCompleteUtf8(pending: MutableList<Byte>): String {
    if (pending.isEmpty()) return ""
    val first = pending[0].toInt() and 0xFF
    val expectedLen =
      when {
        first < 0x80 -> 1
        (first and 0xE0) == 0xC0 -> 2
        (first and 0xF0) == 0xE0 -> 3
        (first and 0xF8) == 0xF0 -> 4
        else -> {
          pending.removeAt(0)
          return "\uFFFD"
        }
      }
    if (pending.size < expectedLen) return ""
    val bytes = ByteArray(expectedLen) { pending.removeAt(0) }
    return String(bytes, Charsets.UTF_8)
  }

  private fun formatTensorSignature(s: OrtSession): String {
    val ins =
      s.inputInfo.entries.joinToString(", ") { (name, node) ->
        val ti = node.info as? TensorInfo
        if (ti != null) "$name${ti.shape.contentToString()}:${ti.type}" else name
      }
    val outs =
      s.outputInfo.entries.joinToString(", ") { (name, node) ->
        val ti = node.info as? TensorInfo
        if (ti != null) "$name${ti.shape.contentToString()}:${ti.type}" else name
      }
    return "ONNX in[$ins] -> out[$outs]"
  }

  companion object {
    fun runtimeVersion(): String =
      runCatching { OrtEnvironment.getEnvironment().version }.getOrDefault("1.21.0")
  }
}
