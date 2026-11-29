package com.example.domain.engine

import com.example.domain.model.ChatTemplateId

data class PromptTurn(
  val isUser: Boolean,
  val content: String,
)

data class FormattedPrompt(
  val rendered: String,
  val stopTokens: List<String>,
)

object ChatTemplateEngine {

  fun formatPrompt(
    templateId: ChatTemplateId,
    customPattern: String,
    systemPrompt: String,
    history: List<PromptTurn>,
    userMessage: String,
  ): FormattedPrompt {
    val allTurns = history + PromptTurn(isUser = true, content = userMessage)
    return when (templateId) {
      ChatTemplateId.QWEN_CHATML -> formatQwenChatMl(systemPrompt, allTurns)
      ChatTemplateId.LLAMA3 -> formatLlama3(systemPrompt, allTurns)
      ChatTemplateId.GEMMA -> formatGemma(systemPrompt, allTurns)
      ChatTemplateId.CUSTOM -> formatCustom(customPattern, systemPrompt, allTurns)
    }
  }

  fun detectTemplateFromArch(arch: String, embeddedTemplate: String = ""): ChatTemplateId {
    val normalized = arch.lowercase()
    val tpl = embeddedTemplate.lowercase()
    return when {
      "qwen" in normalized || "<|im_start|>" in tpl -> ChatTemplateId.QWEN_CHATML
      "llama" in normalized || "<|start_header_id|>" in tpl -> ChatTemplateId.LLAMA3
      "gemma" in normalized || "<start_of_turn>" in tpl -> ChatTemplateId.GEMMA
      "bicrossgate" in normalized -> ChatTemplateId.CUSTOM
      else -> ChatTemplateId.QWEN_CHATML
    }
  }

  private fun formatQwenChatMl(systemPrompt: String, turns: List<PromptTurn>): FormattedPrompt {
    val sb = StringBuilder()
    if (systemPrompt.isNotBlank()) {
      sb.append("<|im_start|>system\n")
      sb.append(systemPrompt.trim())
      sb.append("<|im_end|>\n")
    }
    for (turn in turns) {
      val role = if (turn.isUser) "user" else "assistant"
      sb.append("<|im_start|>").append(role).append('\n')
      sb.append(turn.content.trim())
      sb.append("<|im_end|>\n")
    }
    sb.append("<|im_start|>assistant\n")
    return FormattedPrompt(
      rendered = sb.toString(),
      stopTokens = listOf("<|im_end|>", "<|endoftext|>"),
    )
  }

  private fun formatLlama3(systemPrompt: String, turns: List<PromptTurn>): FormattedPrompt {
    val sb = StringBuilder("<|begin_of_text|>")
    if (systemPrompt.isNotBlank()) {
      sb.append("<|start_header_id|>system<|end_header_id|>\n\n")
      sb.append(systemPrompt.trim())
      sb.append("<|eot_id|>")
    }
    for (turn in turns) {
      val role = if (turn.isUser) "user" else "assistant"
      sb.append("<|start_header_id|>").append(role).append("<|end_header_id|>\n\n")
      sb.append(turn.content.trim())
      sb.append("<|eot_id|>")
    }
    sb.append("<|start_header_id|>assistant<|end_header_id|>\n\n")
    return FormattedPrompt(
      rendered = sb.toString(),
      stopTokens = listOf("<|eot_id|>", "<|end_of_text|>"),
    )
  }

  private fun formatGemma(systemPrompt: String, turns: List<PromptTurn>): FormattedPrompt {
    val sb = StringBuilder("<bos>")
    var injectedSystem = false
    for (turn in turns) {
      val role = if (turn.isUser) "user" else "model"
      sb.append("<start_of_turn>").append(role).append('\n')
      if (turn.isUser && !injectedSystem && systemPrompt.isNotBlank()) {
        sb.append(systemPrompt.trim()).append("\n\n")
        injectedSystem = true
      }
      sb.append(turn.content.trim())
      sb.append("<end_of_turn>\n")
    }
    sb.append("<start_of_turn>model\n")
    return FormattedPrompt(
      rendered = sb.toString(),
      stopTokens = listOf("<end_of_turn>", "<eos>"),
    )
  }

  private fun formatCustom(
    pattern: String,
    systemPrompt: String,
    turns: List<PromptTurn>,
  ): FormattedPrompt {
    val lastUser = turns.lastOrNull { it.isUser }?.content.orEmpty()
    val historyBlock =
      turns.dropLast(1).joinToString("\n") { turn ->
        val prefix = if (turn.isUser) "User" else "Assistant"
        "$prefix: ${turn.content.trim()}"
      }
    val effectivePattern =
      pattern.ifBlank { "System: {system}\nUser: {user}\nAssistant:" }
    val base =
      effectivePattern
        .replace("{system}", systemPrompt.trim())
        .replace("{user}", lastUser.trim())
        .replace("{history}", historyBlock)
    val rendered =
      if (historyBlock.isNotBlank() && !effectivePattern.contains("{history}")) {
        "$historyBlock\n$base"
      } else {
        base
      }
    return FormattedPrompt(
      rendered = rendered,
      stopTokens = listOf("User:", "\n\nUser:", "<|endoftext|>"),
    )
  }
}
