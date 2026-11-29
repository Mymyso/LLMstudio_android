package com.example.domain.engine

import com.example.domain.model.GgufInspectionResult
import java.io.BufferedInputStream
import java.io.DataInputStream
import java.io.EOFException
import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Pure-Kotlin binary GGUF header & metadata parser.
 * Reads magic ("GGUF"), format version, tensor count, and selected KV metadata
 * without mapping tensor weights into JVM heap.
 */
object GgufHeaderParser {

  private const val GGUF_MAGIC_LE = 0x46554747 // "GGUF" little-endian

  private const val TYPE_UINT8 = 0
  private const val TYPE_INT8 = 1
  private const val TYPE_UINT16 = 2
  private const val TYPE_INT16 = 3
  private const val TYPE_UINT32 = 4
  private const val TYPE_INT32 = 5
  private const val TYPE_FLOAT32 = 6
  private const val TYPE_BOOL = 7
  private const val TYPE_STRING = 8
  private const val TYPE_ARRAY = 9
  private const val TYPE_UINT64 = 10
  private const val TYPE_INT64 = 11
  private const val TYPE_FLOAT64 = 12

  fun inspect(file: File): GgufInspectionResult {
    if (!file.exists() || !file.isFile) {
      return GgufInspectionResult(valid = false, errorMessage = "文件不存在或不可读")
    }
    return runCatching {
      DataInputStream(BufferedInputStream(FileInputStream(file), 64 * 1024)).use { stream ->
        val magic = readIntLE(stream)
        if (magic != GGUF_MAGIC_LE) {
          return GgufInspectionResult(
            valid = false,
            errorMessage = "非有效 GGUF 魔数头 (0x${magic.toUInt().toString(16)})",
          )
        }
        val version = readIntLE(stream)
        if (version !in 2..3) {
          return GgufInspectionResult(
            valid = false,
            version = version,
            errorMessage = "不支持的 GGUF 版本: v$version",
          )
        }
        val tensorCount = readLongLE(stream)
        val kvCount = readLongLE(stream)

        var architecture = "unknown"
        var modelName = ""
        var contextLength = 0
        var blockCount = 0
        var chatTemplateRaw = ""

        val maxKvsToScan = kvCount.coerceAtMost(512L).toInt()
        for (i in 0 until maxKvsToScan) {
          val key = readGgufString(stream, maxBytes = 512) ?: break
          val valueType = readIntLE(stream)
          val value = readValueOrSkip(stream, valueType, captureString = isInterestingKey(key))

          when {
            key == "general.architecture" && value is String -> architecture = value
            key == "general.name" && value is String -> modelName = value
            key == "tokenizer.chat_template" && value is String -> chatTemplateRaw = value
            key.endsWith(".context_length") && value is Number -> contextLength = value.toInt()
            key.endsWith(".block_count") && value is Number -> blockCount = value.toInt()
          }
        }

        GgufInspectionResult(
          valid = true,
          version = version,
          tensorCount = tensorCount,
          architecture = architecture,
          modelName = modelName,
          contextLength = contextLength,
          blockCount = blockCount,
          chatTemplateRaw = chatTemplateRaw,
        )
      }
    }.getOrElse { ex ->
      GgufInspectionResult(
        valid = false,
        errorMessage = "GGUF 解析失败: ${ex.message ?: ex::class.simpleName}",
      )
    }
  }

  private fun isInterestingKey(key: String): Boolean {
    return key == "general.architecture" ||
      key == "general.name" ||
      key == "tokenizer.chat_template" ||
      key.endsWith(".context_length") ||
      key.endsWith(".block_count")
  }

  private fun readValueOrSkip(
    stream: DataInputStream,
    type: Int,
    captureString: Boolean,
  ): Any? {
    return when (type) {
      TYPE_UINT8, TYPE_INT8, TYPE_BOOL -> stream.readUnsignedByte()
      TYPE_UINT16, TYPE_INT16 -> readShortLE(stream)
      TYPE_UINT32, TYPE_INT32 -> readIntLE(stream)
      TYPE_FLOAT32 -> java.lang.Float.intBitsToFloat(readIntLE(stream))
      TYPE_UINT64, TYPE_INT64 -> readLongLE(stream)
      TYPE_FLOAT64 -> java.lang.Double.longBitsToDouble(readLongLE(stream))
      TYPE_STRING -> {
        val len = readLongLE(stream)
        if (!captureString || len > 16_384L || len < 0L) {
          skipFully(stream, len.coerceAtLeast(0L))
          null
        } else {
          val bytes = ByteArray(len.toInt())
          stream.readFully(bytes)
          String(bytes, Charsets.UTF_8)
        }
      }
      TYPE_ARRAY -> {
        val elemType = readIntLE(stream)
        val count = readLongLE(stream).coerceAtLeast(0L)
        val fixedSize = fixedScalarSize(elemType)
        if (fixedSize > 0) {
          skipFully(stream, fixedSize * count)
        } else {
          for (idx in 0 until count) {
            readValueOrSkip(stream, elemType, captureString = false)
          }
        }
        null
      }
      else -> throw IllegalStateException("未知 GGUF KV 类型: $type")
    }
  }

  private fun fixedScalarSize(type: Int): Long =
    when (type) {
      TYPE_UINT8, TYPE_INT8, TYPE_BOOL -> 1L
      TYPE_UINT16, TYPE_INT16 -> 2L
      TYPE_UINT32, TYPE_INT32, TYPE_FLOAT32 -> 4L
      TYPE_UINT64, TYPE_INT64, TYPE_FLOAT64 -> 8L
      else -> -1L
    }

  private fun readGgufString(stream: DataInputStream, maxBytes: Int): String? {
    val len = readLongLE(stream)
    if (len < 0L || len > 65_536L) return null
    val bytes = ByteArray(len.toInt())
    stream.readFully(bytes)
    return if (len <= maxBytes) {
      String(bytes, Charsets.UTF_8)
    } else {
      String(bytes, 0, maxBytes, Charsets.UTF_8)
    }
  }

  private fun skipFully(stream: DataInputStream, bytes: Long) {
    var remaining = bytes
    while (remaining > 0L) {
      val skipped = stream.skip(remaining)
      if (skipped > 0L) {
        remaining -= skipped
      } else {
        if (stream.read() == -1) throw EOFException("Unexpected EOF while skipping $bytes bytes")
        remaining -= 1L
      }
    }
  }

  private fun readShortLE(stream: DataInputStream): Int {
    val b = ByteArray(2)
    stream.readFully(b)
    return ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN).short.toInt()
  }

  private fun readIntLE(stream: DataInputStream): Int {
    val b = ByteArray(4)
    stream.readFully(b)
    return ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN).int
  }

  private fun readLongLE(stream: DataInputStream): Long {
    val b = ByteArray(8)
    stream.readFully(b)
    return ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN).long
  }
}
