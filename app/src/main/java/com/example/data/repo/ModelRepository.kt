package com.example.data.repo

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.example.data.local.LocalModelEntity
import com.example.data.local.ModelDao
import com.example.domain.engine.ChatTemplateEngine
import com.example.domain.engine.GgufHeaderParser
import com.example.domain.model.BackendType
import com.example.domain.model.ChatTemplateId
import com.example.domain.model.ManifestModelEntry
import com.example.domain.model.ModelVerificationStatus
import com.example.runtime.OnnxInferenceEngine
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request

sealed interface DownloadState {
  data class Downloading(
    val bytesRead: Long,
    val totalBytes: Long,
    val speedMbps: Double,
  ) : DownloadState

  data object VerifyingSha256 : DownloadState

  data class Failed(val message: String) : DownloadState
}

class ModelRepository(
  private val context: Context,
  private val modelDao: ModelDao,
  private val onnxInspector: OnnxInferenceEngine = OnnxInferenceEngine(),
) {

  private val json = Json { ignoreUnknownKeys = true }
  private val okHttp = OkHttpClient.Builder().followRedirects(true).build()
  private val activeCalls = ConcurrentHashMap<String, Call>()

  private val _downloadStates = MutableStateFlow<Map<String, DownloadState>>(emptyMap())
  val downloadStates: StateFlow<Map<String, DownloadState>> = _downloadStates.asStateFlow()

  private val modelsDir: File by lazy {
    File(context.filesDir, "models").apply { if (!exists()) mkdirs() }
  }

  val allModels: Flow<List<LocalModelEntity>> = modelDao.observeAllModels()
  val downloadedModels: Flow<List<LocalModelEntity>> = modelDao.observeDownloadedModels()

  suspend fun seedManifestIfNeeded() =
    withContext(Dispatchers.IO) {
      val raw = context.assets.open("manifest.json").bufferedReader().use { it.readText() }
      val entries = json.decodeFromString<List<ManifestModelEntry>>(raw)
      val entities =
        entries.map { entry ->
          LocalModelEntity(
            id = entry.id,
            name = entry.name,
            backend = entry.backend,
            arch = entry.arch,
            quantization = entry.quantization,
            sizeMb = entry.sizeMb,
            recommendedCtx = entry.recommendedCtx,
            chatTemplate = entry.chatTemplate,
            expectedSha256 = entry.sha256,
            sourceUrl = entry.url,
            summary = entry.summary,
            isDownloaded = false,
          )
        }
      modelDao.insertIgnoreAll(entities)
    }

  /**
   * Imports a `tokenizer.json` (HuggingFace format) via SAF and attaches it to [model],
   * so [OnnxInferenceEngine]/[HfTokenizer] can do real vocab-aware encode/decode instead of
   * the raw-byte fallback. GGUF models do not need this — llama.cpp reads the tokenizer
   * straight out of the GGUF file's own embedded metadata.
   */
  suspend fun importTokenizerForModel(model: LocalModelEntity, uri: Uri): Result<LocalModelEntity> =
    withContext(Dispatchers.IO) {
      runCatching {
        val destFile = File(modelsDir, "${model.id}_tokenizer.json")
        context.contentResolver.openInputStream(uri)?.use { input ->
          FileOutputStream(destFile).use { output -> input.copyTo(output) }
        } ?: throw IllegalStateException("无法读取所选 tokenizer.json 文件流")

        if (com.example.domain.engine.HfTokenizer.tryLoad(destFile) == null) {
          destFile.delete()
          throw IllegalArgumentException("无法解析该 tokenizer.json（需要 BPE + vocab/merges 格式）")
        }

        val updated = model.copy(tokenizerPath = destFile.absolutePath)
        modelDao.upsert(updated)
        updated
      }
    }

  suspend fun downloadModel(model: LocalModelEntity): Result<LocalModelEntity> =
    withContext(Dispatchers.IO) {
      if (model.sourceUrl.isBlank()) {
        return@withContext Result.failure(IllegalArgumentException("该模型无远程下载链接，请使用本地文件导入"))
      }

      val ext = if (model.backend == BackendType.GGUF) "gguf" else "onnx"
      val safeName = model.name.replace(Regex("[^A-Za-z0-9._-]"), "_")
      val partFile = File(modelsDir, "$safeName.$ext.part")
      val finalFile = File(modelsDir, "$safeName.$ext")

      val request = Request.Builder().url(model.sourceUrl).build()
      val call = okHttp.newCall(request)
      activeCalls[model.id] = call

      try {
        _downloadStates.update { it + (model.id to DownloadState.Downloading(0L, model.sizeMb * 1024L * 1024L, 0.0)) }
        val response = call.execute()
        if (!response.isSuccessful) {
          val msg = "HTTP ${response.code}: 下载失败"
          _downloadStates.update { it + (model.id to DownloadState.Failed(msg)) }
          return@withContext Result.failure(IllegalStateException(msg))
        }

        val body = response.body ?: throw IllegalStateException("响应体为空")
        val contentLength = body.contentLength().takeIf { it > 0L } ?: (model.sizeMb * 1024L * 1024L)
        val digest = MessageDigest.getInstance("SHA-256")
        var totalRead = 0L
        val startNs = System.nanoTime()

        body.byteStream().use { input ->
          FileOutputStream(partFile).use { output ->
            val buf = ByteArray(64 * 1024)
            var lastUiUpdate = 0L
            while (true) {
              val read = input.read(buf)
              if (read == -1) break
              output.write(buf, 0, read)
              digest.update(buf, 0, read)
              totalRead += read

              val now = System.currentTimeMillis()
              if (now - lastUiUpdate >= 200L) {
                lastUiUpdate = now
                val elapsedSec = ((System.nanoTime() - startNs) / 1_000_000_000.0).coerceAtLeast(0.1)
                val mbps = (totalRead / (1024.0 * 1024.0)) / elapsedSec
                _downloadStates.update {
                  it + (model.id to DownloadState.Downloading(totalRead, contentLength, mbps))
                }
              }
            }
          }
        }

        _downloadStates.update { it + (model.id to DownloadState.VerifyingSha256) }
        val shaHex = digest.digest().joinToString("") { "%02x".format(it) }

        val hasPinnedHash =
          model.expectedSha256.length == 64 && model.expectedSha256.all { it in '0'..'9' || it in 'a'..'f' }
        val verificationStatus =
          when {
            !hasPinnedHash -> ModelVerificationStatus.UNVERIFIED_IMPORT
            shaHex.equals(model.expectedSha256, ignoreCase = true) -> ModelVerificationStatus.VERIFIED
            else -> ModelVerificationStatus.HASH_MISMATCH
          }

        if (verificationStatus == ModelVerificationStatus.HASH_MISMATCH) {
          partFile.delete()
          val msg = "SHA-256 校验失败：期望 ${model.expectedSha256.take(12)}，实际 ${shaHex.take(12)}"
          _downloadStates.update { it + (model.id to DownloadState.Failed(msg)) }
          return@withContext Result.failure(SecurityException(msg))
        }

        if (finalFile.exists()) finalFile.delete()
        if (!partFile.renameTo(finalFile)) {
          partFile.copyTo(finalFile, overwrite = true)
          partFile.delete()
        }

        val inspected = inspectLocalModelFile(finalFile, model.backend)
        val actualSizeMb = (finalFile.length() / (1024L * 1024L)).coerceAtLeast(1L)

        val updated =
          model.copy(
            sizeMb = actualSizeMb,
            actualSha256 = shaHex,
            verificationStatus = verificationStatus,
            localPath = finalFile.absolutePath,
            arch = inspected.arch.ifBlank { model.arch },
            metadataSummary = inspected.metadataSummary,
            recommendedCtx = inspected.recommendedCtx ?: model.recommendedCtx,
            isDownloaded = true,
          )
        modelDao.upsert(updated)
        _downloadStates.update { it - model.id }
        Result.success(updated)
      } catch (ex: Exception) {
        partFile.delete()
        if (ex is CancellationException || call.isCanceled()) {
          _downloadStates.update { it - model.id }
          Result.failure(CancellationException("下载已取消"))
        } else {
          val msg = ex.message ?: "下载异常"
          _downloadStates.update { it + (model.id to DownloadState.Failed(msg)) }
          Result.failure(ex)
        }
      } finally {
        activeCalls.remove(model.id)
      }
    }

  fun cancelDownload(modelId: String) {
    activeCalls[modelId]?.cancel()
    _downloadStates.update { it - modelId }
  }

  suspend fun importLocalUri(uri: Uri): Result<LocalModelEntity> =
    withContext(Dispatchers.IO) {
      runCatching {
        val displayName = resolveFileName(uri)
        val lower = displayName.lowercase()
        val backend =
          when {
            lower.endsWith(".gguf") -> BackendType.GGUF
            lower.endsWith(".onnx") -> BackendType.ONNX
            else -> throw IllegalArgumentException("仅支持导入 .gguf 或 .onnx 模型文件（当前：$displayName）")
          }

        val safeName = displayName.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val destFile = File(modelsDir, "${System.currentTimeMillis()}_$safeName")
        val digest = MessageDigest.getInstance("SHA-256")

        context.contentResolver.openInputStream(uri)?.use { input ->
          FileOutputStream(destFile).use { output ->
            val buf = ByteArray(64 * 1024)
            while (true) {
              val read = input.read(buf)
              if (read == -1) break
              output.write(buf, 0, read)
              digest.update(buf, 0, read)
            }
          }
        } ?: throw IllegalStateException("无法读取所选文件流")

        val shaHex = digest.digest().joinToString("") { "%02x".format(it) }
        val inspected = inspectLocalModelFile(destFile, backend)
        if (!inspected.valid) {
          destFile.delete()
          throw IllegalArgumentException(inspected.errorMessage ?: "模型文件头校验失败")
        }

        val sizeMb = (destFile.length() / (1024L * 1024L)).coerceAtLeast(1L)
        val detectedTemplate =
          if (backend == BackendType.GGUF) {
            ChatTemplateEngine.detectTemplateFromArch(inspected.arch, inspected.chatTemplateRaw)
          } else {
            ChatTemplateId.CUSTOM
          }

        val entity =
          LocalModelEntity(
            id = "local-${UUID.randomUUID().toString().take(8)}",
            name = displayName.removeSuffix(".gguf").removeSuffix(".onnx"),
            backend = backend,
            arch = inspected.arch.ifBlank { if (backend == BackendType.ONNX) "onnx-custom" else "gguf" },
            quantization = guessQuantFromName(displayName, backend),
            sizeMb = sizeMb,
            recommendedCtx = inspected.recommendedCtx ?: 2048,
            chatTemplate = detectedTemplate,
            expectedSha256 = shaHex,
            actualSha256 = shaHex,
            verificationStatus = ModelVerificationStatus.UNVERIFIED_IMPORT,
            localPath = destFile.absolutePath,
            summary = "通过系统 SAF 本地导入",
            metadataSummary = inspected.metadataSummary,
            isDownloaded = true,
          )
        modelDao.upsert(entity)
        entity
      }
    }

  suspend fun addCustomManifestModel(
    name: String,
    url: String,
    backend: BackendType,
    sizeMb: Long,
    sha256: String,
    templateId: ChatTemplateId,
  ) {
    val entity =
      LocalModelEntity(
        id = "custom-${UUID.randomUUID().toString().take(8)}",
        name = name.trim(),
        backend = backend,
        arch = if (backend == BackendType.GGUF) "gguf" else "onnx",
        quantization = guessQuantFromName(name, backend),
        sizeMb = sizeMb.coerceAtLeast(1L),
        recommendedCtx = 2048,
        chatTemplate = templateId,
        expectedSha256 = sha256.trim().ifBlank { "pending_verify_from_upstream" },
        sourceUrl = url.trim(),
        summary = "用户自定义 Manifest 源",
        isDownloaded = false,
      )
    modelDao.upsert(entity)
  }

  suspend fun updateModelTemplate(modelId: String, templateId: ChatTemplateId) {
    modelDao.updateTemplate(modelId, templateId)
  }

  suspend fun deleteDownloadedModel(model: LocalModelEntity) =
    withContext(Dispatchers.IO) {
      model.localPath?.let { path ->
        runCatching { File(path).delete() }
      }
      if (model.sourceUrl.isNotBlank()) {
        modelDao.upsert(
          model.copy(
            isDownloaded = false,
            localPath = null,
            actualSha256 = "",
            verificationStatus = ModelVerificationStatus.UNVERIFIED_IMPORT,
            metadataSummary = "",
          )
        )
      } else {
        modelDao.deleteById(model.id)
      }
    }

  private data class FileInspection(
    val valid: Boolean,
    val arch: String = "",
    val metadataSummary: String = "",
    val recommendedCtx: Int? = null,
    val chatTemplateRaw: String = "",
    val errorMessage: String? = null,
  )

  private fun inspectLocalModelFile(file: File, backend: BackendType): FileInspection {
    return when (backend) {
      BackendType.GGUF -> {
        val res = GgufHeaderParser.inspect(file)
        if (!res.valid) {
          FileInspection(valid = false, errorMessage = res.errorMessage)
        } else {
          val summary =
            buildString {
              append("GGUF v${res.version} · ${res.architecture}")
              append(" · ${res.tensorCount} tensors")
              if (res.blockCount > 0) append(" · ${res.blockCount}L")
              if (res.contextLength > 0) append(" · ctx=${res.contextLength}")
            }
          FileInspection(
            valid = true,
            arch = res.architecture,
            metadataSummary = summary,
            recommendedCtx = res.contextLength.takeIf { it in 256..8192 },
            chatTemplateRaw = res.chatTemplateRaw,
          )
        }
      }
      BackendType.ONNX -> {
        val sig = onnxInspector.inspectModelMetadata(file.absolutePath)
        sig.fold(
          onSuccess = { summary ->
            FileInspection(
              valid = true,
              arch = "onnxruntime",
              metadataSummary = summary,
            )
          },
          onFailure = { ex ->
            FileInspection(
              valid = false,
              errorMessage = "ONNX OrtSession 校验失败: ${ex.message ?: ex::class.simpleName}",
            )
          },
        )
      }
    }
  }

  private fun resolveFileName(uri: Uri): String {
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
      if (cursor.moveToFirst()) {
        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        if (idx >= 0) {
          val name = cursor.getString(idx)
          if (!name.isNullOrBlank()) return name
        }
      }
    }
    return uri.lastPathSegment?.substringAfterLast('/') ?: "imported_model.gguf"
  }

  private fun guessQuantFromName(name: String, backend: BackendType): String {
    val upper = name.uppercase()
    return when {
      "Q4_K_M" in upper -> "Q4_K_M"
      "Q6_K" in upper -> "Q6_K"
      "Q8_0" in upper -> "Q8_0"
      "Q4_0" in upper -> "Q4_0"
      "INT8" in upper -> "INT8"
      "FP16" in upper -> "FP16"
      backend == BackendType.ONNX -> "ONNX"
      else -> "GGUF"
    }
  }
}
