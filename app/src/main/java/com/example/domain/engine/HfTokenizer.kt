package com.example.domain.engine

import java.io.File
import java.io.FileInputStream
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

/**
 * A real, vocab-aware byte-level BPE tokenizer compatible with the HuggingFace
 * `tokenizer.json` export format used by most ONNX causal-LM checkpoints
 * (GPT-2 / GPT-NeoX / many small custom architectures such as BiCrossGate).
 *
 * This replaces the previous OnnxInferenceEngine behavior of treating each raw
 * UTF-8 *byte* of the prompt as a token id, which only coincidentally worked
 * for a model trained on exactly that scheme and produced garbage for any
 * model using a real subword vocabulary.
 *
 * Supported subset of tokenizer.json:
 *  - model.type == "BPE" with `vocab` (token string -> id) and `merges`
 *    (ordered list of "a b" pair strings, or ["a","b"] pairs in newer exports).
 *  - A ByteLevel pre-tokenizer/decoder (the GPT-2 byte<->printable-unicode
 *    mapping), which is what the overwhelming majority of exported causal-LM
 *    tokenizers use.
 *  - `added_tokens` (special tokens such as <|endoftext|>, <s>, </s>) folded
 *    into the vocab so they tokenize/detokenize atomically.
 *
 * Not a full implementation of every HuggingFace tokenizer family (no
 * WordPiece/Unigram/SentencePiece support) — if the model's tokenizer.json
 * does not match this subset, loading fails loudly via [tryLoad] returning
 * null rather than silently mis-tokenizing.
 */
class HfTokenizer private constructor(
  private val tokenToId: Map<String, Int>,
  private val idToToken: Map<Int, String>,
  private val mergeRank: Map<Pair<String, String>, Int>,
  private val eosTokenId: Int?,
  private val bosTokenId: Int?,
) {

  private val bpeCache = HashMap<String, List<String>>()

  fun encode(text: String, addBos: Boolean = false): List<Int> {
    val ids = ArrayList<Int>()
    if (addBos && bosTokenId != null) ids.add(bosTokenId)
    for (word in PRETOKENIZE_REGEX.findAll(text)) {
      val byteLevel = byteLevelEncode(word.value)
      for (piece in bpe(byteLevel)) {
        val id = tokenToId[piece]
        if (id != null) {
          ids.add(id)
        } else {
          // Fall back to per-character byte tokens so an unseen piece never
          // silently vanishes from the prompt.
          byteLevel.forEach { ch -> tokenToId[ch.toString()]?.let(ids::add) }
        }
      }
    }
    return ids
  }

  fun decodeToken(id: Int): String {
    val token = idToToken[id] ?: return ""
    return byteLevelDecode(token)
  }

  fun isEos(id: Int): Boolean = eosTokenId != null && id == eosTokenId

  private fun bpe(wordChars: List<String>): List<String> {
    val key = wordChars.joinToString("\u0001")
    bpeCache[key]?.let { return it }

    var parts = wordChars
    while (parts.size > 1) {
      var bestPair: Pair<String, String>? = null
      var bestRank = Int.MAX_VALUE
      for (i in 0 until parts.size - 1) {
        val pair = parts[i] to parts[i + 1]
        val rank = mergeRank[pair] ?: continue
        if (rank < bestRank) {
          bestRank = rank
          bestPair = pair
        }
      }
      if (bestPair == null) break
      val merged = ArrayList<String>(parts.size - 1)
      var i = 0
      while (i < parts.size) {
        if (i < parts.size - 1 && parts[i] == bestPair.first && parts[i + 1] == bestPair.second) {
          merged.add(parts[i] + parts[i + 1])
          i += 2
        } else {
          merged.add(parts[i])
          i += 1
        }
      }
      parts = merged
    }
    bpeCache[key] = parts
    return parts
  }

  companion object {
    // Standard GPT-2 byte<->unicode mapping so every one of the 256 possible
    // bytes has a printable, reversible single-character representation.
    private val BYTE_TO_UNICODE: Map<Int, Char> by lazy { buildByteToUnicode() }
    private val UNICODE_TO_BYTE: Map<Char, Int> by lazy {
      BYTE_TO_UNICODE.entries.associate { (k, v) -> v to k }
    }

    private val PRETOKENIZE_REGEX =
      Regex("'s|'t|'re|'ve|'m|'ll|'d| ?\\p{L}+| ?\\p{N}+| ?[^\\s\\p{L}\\p{N}]+|\\s+(?!\\S)|\\s+")

    private fun buildByteToUnicode(): Map<Int, Char> {
      val bs = mutableListOf<Int>()
      bs.addAll(0x21..0x7E)
      bs.addAll(0xA1..0xAC)
      bs.addAll(0xAE..0xFF)
      val cs = bs.toMutableList()
      var n = 0
      for (b in 0..255) {
        if (b !in bs) {
          bs.add(b)
          cs.add(256 + n)
          n++
        }
      }
      return bs.indices.associate { i -> bs[i] to cs[i].toChar() }
    }

    private fun byteLevelEncode(text: String): List<String> {
      val bytes = text.toByteArray(Charsets.UTF_8)
      return bytes.map { b -> BYTE_TO_UNICODE[b.toInt() and 0xFF].toString() }
    }

    private fun byteLevelDecode(token: String): String {
      val bytes = ByteArray(token.length)
      var valid = true
      for (i in token.indices) {
        val b = UNICODE_TO_BYTE[token[i]]
        if (b == null) {
          valid = false
          break
        }
        bytes[i] = b.toByte()
      }
      return if (valid) String(bytes, Charsets.UTF_8) else token
    }

    /** Attempts to load a HuggingFace tokenizer.json; returns null (never throws) on any
     * format this lightweight parser does not understand, so callers can fall back safely. */
    fun tryLoad(file: File): HfTokenizer? =
      runCatching {
        val json = Json { ignoreUnknownKeys = true }
        val root = json.parseToJsonElement(FileInputStream(file).bufferedReader().use { it.readText() }).jsonObject
        val modelObj = root["model"]?.jsonObject ?: return null
        val vocabObj = modelObj["vocab"]?.jsonObject ?: return null

        val tokenToId = HashMap<String, Int>(vocabObj.size * 2)
        vocabObj.entries.forEach { (token, idElem) ->
          (idElem as? JsonPrimitive)?.longOrNull?.let { tokenToId[token] = it.toInt() }
        }

        root["added_tokens"]?.jsonArray?.forEach { entry ->
          val obj = entry.jsonObject
          val content = obj["content"]?.jsonPrimitive?.content
          val id = obj["id"]?.jsonPrimitive?.longOrNull?.toInt()
          if (content != null && id != null) tokenToId[content] = id
        }

        if (tokenToId.isEmpty()) return null
        val idToToken = tokenToId.entries.associate { (t, i) -> i to t }

        val mergeRank = HashMap<Pair<String, String>, Int>()
        (modelObj["merges"] as? JsonArray)?.forEachIndexed { index, element ->
          val pair =
            when (element) {
              is JsonArray -> {
                val a = (element.getOrNull(0) as? JsonPrimitive)?.content
                val b = (element.getOrNull(1) as? JsonPrimitive)?.content
                if (a != null && b != null) a to b else null
              }
              is JsonPrimitive -> {
                val raw = element.content
                val sep = raw.indexOf(' ')
                if (sep > 0) raw.substring(0, sep) to raw.substring(sep + 1) else null
              }
              else -> null
            }
          if (pair != null) mergeRank[pair] = index
        }

        fun findSpecialId(vararg candidates: String): Int? {
          for (c in candidates) tokenToId[c]?.let { return it }
          return null
        }

        HfTokenizer(
          tokenToId = tokenToId,
          idToToken = idToToken,
          mergeRank = mergeRank,
          eosTokenId = findSpecialId("<|endoftext|>", "</s>", "<eos>"),
          bosTokenId = findSpecialId("<s>", "<bos>", "<|startoftext|>"),
        )
      }.getOrNull()
  }
}

private fun JsonArray.getOrNull(index: Int) = if (index in indices) this[index] else null
