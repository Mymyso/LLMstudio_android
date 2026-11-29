package com.example.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.MonoBodyStyle
import kotlinx.coroutines.delay

private sealed interface MdBlock {
  data class Paragraph(val text: String) : MdBlock

  data class Heading(val level: Int, val text: String) : MdBlock

  data class Quote(val text: String) : MdBlock

  data class Bullet(val marker: String, val text: String) : MdBlock

  data class CodeFence(val lang: String, val code: String) : MdBlock
}

@Composable
fun TerminalMarkdown(
  markdown: String,
  isStreaming: Boolean = false,
  modifier: Modifier = Modifier,
) {
  val colors = MaterialTheme.colorScheme
  val blocks = remember(markdown) { parseMarkdownBlocks(markdown) }
  val cursorAlpha =
    if (isStreaming) {
      val transition = rememberInfiniteTransition(label = "stream_cursor")
      val alpha by
        transition.animateFloat(
          initialValue = 1f,
          targetValue = 0.15f,
          animationSpec = infiniteRepeatable(tween(420), RepeatMode.Reverse),
          label = "cursor_alpha",
        )
      alpha
    } else {
      0f
    }

  Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
    blocks.forEachIndexed { idx, block ->
      val isLast = idx == blocks.lastIndex
      when (block) {
        is MdBlock.Heading -> {
          val style =
            when (block.level) {
              1 -> MaterialTheme.typography.titleMedium
              2 -> MaterialTheme.typography.titleSmall
              else -> MaterialTheme.typography.bodyLarge
            }
          Text(
            text = formatInlineMarkdown(block.text, colors),
            style = style.copy(fontWeight = FontWeight.SemiBold),
            color = colors.secondary,
          )
        }
        is MdBlock.Quote -> {
          Surface(
            color = colors.surfaceVariant.copy(alpha = 0.65f),
            shape = RoundedCornerShape(6.dp),
            border = BorderStroke(1.dp, colors.outline),
          ) {
            Text(
              text = formatInlineMarkdown(block.text, colors),
              style = MaterialTheme.typography.bodyMedium,
              color = colors.onSurfaceVariant,
              modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
            )
          }
        }
        is MdBlock.Bullet -> {
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
              text = block.marker,
              style = MonoBodyStyle,
              color = colors.primary,
            )
            Text(
              text = formatInlineMarkdown(block.text, colors),
              style = MaterialTheme.typography.bodyMedium,
              color = colors.onSurface,
              modifier = Modifier.weight(1f),
            )
          }
        }
        is MdBlock.CodeFence -> {
          CodeBlockCard(lang = block.lang, code = block.code)
        }
        is MdBlock.Paragraph -> {
          Row(verticalAlignment = Alignment.Bottom) {
            Text(
              text = formatInlineMarkdown(block.text, colors),
              style = MaterialTheme.typography.bodyMedium,
              color = colors.onSurface,
            )
            if (isStreaming && isLast) {
              Text(
                text = " ▍",
                style = MonoBodyStyle,
                color = colors.primary,
                modifier = Modifier.alpha(cursorAlpha),
              )
            }
          }
        }
      }
    }
    if (isStreaming && blocks.isEmpty()) {
      Text(
        text = "▍",
        style = MonoBodyStyle,
        color = colors.primary,
        modifier = Modifier.alpha(cursorAlpha),
      )
    }
  }
}

@Composable
private fun CodeBlockCard(lang: String, code: String) {
  val colors = MaterialTheme.colorScheme
  val clipboard = LocalClipboardManager.current
  var copied by remember { mutableStateOf(false) }

  LaunchedEffect(copied) {
    if (copied) {
      delay(1500)
      copied = false
    }
  }

  Surface(
    color = colors.background,
    shape = RoundedCornerShape(8.dp),
    border = BorderStroke(1.dp, colors.outline),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column {
      Row(
        modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = lang.ifBlank { "plain" }.lowercase(),
          style = MaterialTheme.typography.labelSmall,
          color = colors.onSurfaceVariant,
        )
        IconButton(
          onClick = {
            clipboard.setText(AnnotatedString(code))
            copied = true
          },
          modifier = Modifier.size(40.dp).testTag("copy_code_button"),
        ) {
          Icon(
            imageVector = if (copied) Icons.Outlined.Check else Icons.Outlined.ContentCopy,
            contentDescription = "复制代码",
            tint = if (copied) colors.primary else colors.onSurfaceVariant,
            modifier = Modifier.size(16.dp),
          )
        }
      }
      Text(
        text = code,
        style = MonoBodyStyle,
        color = colors.onSurface,
        modifier =
          Modifier.fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(start = 12.dp, end = 12.dp, bottom = 10.dp),
      )
    }
  }
}

private fun parseMarkdownBlocks(raw: String): List<MdBlock> {
  if (raw.isEmpty()) return emptyList()
  val lines = raw.lines()
  val blocks = mutableListOf<MdBlock>()
  var i = 0
  val paraBuf = mutableListOf<String>()

  fun flushPara() {
    if (paraBuf.isNotEmpty()) {
      blocks.add(MdBlock.Paragraph(paraBuf.joinToString("\n")))
      paraBuf.clear()
    }
  }

  while (i < lines.size) {
    val line = lines[i]
    val trimmed = line.trim()
    when {
      trimmed.startsWith("```") -> {
        flushPara()
        val lang = trimmed.removePrefix("```").trim()
        val codeLines = mutableListOf<String>()
        i++
        while (i < lines.size && !lines[i].trim().startsWith("```")) {
          codeLines.add(lines[i])
          i++
        }
        blocks.add(MdBlock.CodeFence(lang = lang, code = codeLines.joinToString("\n")))
      }
      trimmed.startsWith("### ") -> {
        flushPara()
        blocks.add(MdBlock.Heading(3, trimmed.removePrefix("### ")))
      }
      trimmed.startsWith("## ") -> {
        flushPara()
        blocks.add(MdBlock.Heading(2, trimmed.removePrefix("## ")))
      }
      trimmed.startsWith("# ") -> {
        flushPara()
        blocks.add(MdBlock.Heading(1, trimmed.removePrefix("# ")))
      }
      trimmed.startsWith("> ") -> {
        flushPara()
        blocks.add(MdBlock.Quote(trimmed.removePrefix("> ")))
      }
      trimmed.startsWith("- ") || trimmed.startsWith("* ") -> {
        flushPara()
        blocks.add(MdBlock.Bullet("•", trimmed.drop(2)))
      }
      trimmed.isEmpty() -> {
        flushPara()
      }
      else -> paraBuf.add(line)
    }
    i++
  }
  flushPara()
  return blocks
}

private fun formatInlineMarkdown(text: String, colors: ColorScheme): AnnotatedString {
  return buildAnnotatedString {
    var i = 0
    while (i < text.length) {
      when {
        text.startsWith("**", i) -> {
          val end = text.indexOf("**", i + 2)
          if (end != -1) {
            withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = colors.onSurface)) {
              append(text.substring(i + 2, end))
            }
            i = end + 2
          } else {
            append(text[i])
            i++
          }
        }
        text[i] == '`' -> {
          val end = text.indexOf('`', i + 1)
          if (end != -1) {
            withStyle(
              SpanStyle(
                fontFamily = JetBrainsMonoFamily,
                color = colors.secondary,
                background = colors.surfaceVariant,
              )
            ) {
              append(" ${text.substring(i + 1, end)} ")
            }
            i = end + 1
          } else {
            append(text[i])
            i++
          }
        }
        text[i] == '*' -> {
          val end = text.indexOf('*', i + 1)
          if (end != -1 && end > i + 1) {
            withStyle(SpanStyle(fontStyle = FontStyle.Italic, color = colors.onSurfaceVariant)) {
              append(text.substring(i + 1, end))
            }
            i = end + 1
          } else {
            append(text[i])
            i++
          }
        }
        else -> {
          append(text[i])
          i++
        }
      }
    }
  }
}
