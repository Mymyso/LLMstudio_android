package com.example

import com.example.domain.engine.ChatTemplateEngine
import com.example.domain.engine.GgufHeaderParser
import com.example.domain.engine.MemoryEstimator
import com.example.domain.engine.PromptTurn
import com.example.domain.model.BackendType
import com.example.domain.model.ChatTemplateId
import com.example.domain.model.DeviceMemorySnapshot
import com.example.domain.model.RamRiskLevel
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DomainEngineTest {

  @Test
  fun chatTemplateEngine_formatsQwenLlama3AndGemmaCorrectly() {
    val qwen =
      ChatTemplateEngine.formatPrompt(
        templateId = ChatTemplateId.QWEN_CHATML,
        customPattern = "",
        systemPrompt = "sys",
        history = listOf(PromptTurn(true, "hi"), PromptTurn(false, "hello")),
        userMessage = "next",
      )
    assertTrue(qwen.rendered.contains("<|im_start|>system\nsys<|im_end|>"))
    assertTrue(qwen.rendered.endsWith("<|im_start|>assistant\n"))
    assertTrue("<|im_end|>" in qwen.stopTokens)

    val llama3 =
      ChatTemplateEngine.formatPrompt(
        templateId = ChatTemplateId.LLAMA3,
        customPattern = "",
        systemPrompt = "sys",
        history = emptyList(),
        userMessage = "ping",
      )
    assertTrue(llama3.rendered.startsWith("<|begin_of_text|><|start_header_id|>system<|end_header_id|>"))
    assertTrue("<|eot_id|>" in llama3.stopTokens)

    val gemma =
      ChatTemplateEngine.formatPrompt(
        templateId = ChatTemplateId.GEMMA,
        customPattern = "",
        systemPrompt = "sys",
        history = emptyList(),
        userMessage = "ping",
      )
    assertTrue(gemma.rendered.contains("<start_of_turn>user\nsys\n\nping<end_of_turn>"))
    assertTrue(gemma.rendered.endsWith("<start_of_turn>model\n"))
  }

  @Test
  fun memoryEstimator_flagsOomDangerOnLargeModelFor8GbDevice() {
    val device8Gb = DeviceMemorySnapshot(totalRamMb = 8192L, availableRamMb = 4200L, cpuCores = 8, recommendedThreads = 4)
    val small = MemoryEstimator.estimateBudget(420L, 2048, BackendType.GGUF, device8Gb)
    assertEquals(RamRiskLevel.COMFORTABLE, small.riskLevel)

    val huge = MemoryEstimator.estimateBudget(5120L, 4096, BackendType.GGUF, device8Gb)
    assertEquals(RamRiskLevel.OOM_DANGER, huge.riskLevel)
  }

  @Test
  fun ggufHeaderParser_parsesValidBinaryHeader() {
    val tmp = File.createTempFile("test_model", ".gguf")
    try {
      val baos = ByteArrayOutputStream()
      val out = DataOutputStream(baos)
      fun writeIntLE(v: Int) = out.write(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(v).array())
      fun writeLongLE(v: Long) = out.write(ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putLong(v).array())
      fun writeStr(s: String) {
        val bytes = s.toByteArray(Charsets.UTF_8)
        writeLongLE(bytes.size.toLong())
        out.write(bytes)
      }

      // Magic "GGUF", version 3, 128 tensors, 2 KVs
      writeIntLE(0x46554747)
      writeIntLE(3)
      writeLongLE(128L)
      writeLongLE(2L)

      // KV 1: general.architecture = "qwen3"
      writeStr("general.architecture")
      writeIntLE(8) // TYPE_STRING
      writeStr("qwen3")

      // KV 2: qwen3.context_length = 4096
      writeStr("qwen3.context_length")
      writeIntLE(4) // TYPE_UINT32
      writeIntLE(4096)

      out.flush()
      tmp.writeBytes(baos.toByteArray())

      val parsed = GgufHeaderParser.inspect(tmp)
      assertTrue(parsed.valid)
      assertEquals(3, parsed.version)
      assertEquals(128L, parsed.tensorCount)
      assertEquals("qwen3", parsed.architecture)
      assertEquals(4096, parsed.contextLength)

      // Invalid file check
      tmp.writeBytes(byteArrayOf(1, 2, 3, 4))
      val invalid = GgufHeaderParser.inspect(tmp)
      assertFalse(invalid.valid)
    } finally {
      tmp.delete()
    }
  }
}
