package dev.ddgrcf.docklet.decision

import android.util.JsonReader
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.text.Normalizer
import java.util.zip.InflaterInputStream

/** 只统计上下文长度。推理和实际分词仍由 LiteRT-LM 完成。 */
internal class DecisionTokens(model: File) {
    // 单文件中 HF_Tokenizer_Zlib 的位置和长度随 DecisionRelease 的 SHA-256 固定。
    // 先核验整个模型，流式读取合并表，避免解压后保留词表和 JSON 树。
    private val ranks = LongArray(1 shl 19)
    private val pieces = Regex(
        """(?i:'s|'t|'re|'ve|'m|'ll|'d)|[^\r\n\p{L}\p{N}]?[\p{L}\p{M}]+|\p{N}| ?[^\s\p{L}\p{M}\p{N}]+[\r\n]*|\s*[\r\n]+|\s+(?!\S)|\s+"""
    )

    init {
        model.inputStream().use { input ->
            input.channel.position(684146688L)
            val size = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN)
            while (size.hasRemaining()) check(input.channel.read(size) > 0)
            check(size.getLong(0) == 12807982L)
            JsonReader(InflaterInputStream(input.buffered()).bufferedReader()).use { json ->
                json.beginObject()
                while (json.hasNext()) {
                    if (json.nextName() != "model") {
                        json.skipValue()
                        continue
                    }
                    json.beginObject()
                    while (json.hasNext()) {
                        if (json.nextName() == "merges") readMerges(json) else json.skipValue()
                    }
                    json.endObject()
                }
                json.endObject()
            }
        }
        check(ranks.any { it != 0L })
    }

    private fun readMerges(json: JsonReader) {
        // ByteLevel 使用可打印字符表示 256 个原始字节。其余符号以合并顺序编号。
        val ids = HashMap<String, Int>(340000)
        var escaped = 256
        for (b in 0..255) {
            val ch = if (b in 33..126 || b in 161..172 || b in 174..255) b else escaped++
            ids[ch.toChar().toString()] = b
        }
        json.beginArray()
        var rank = 256
        while (json.hasNext()) {
            val pair = json.nextString()
            val left = pair.substringBefore(' ')
            val right = pair.substringAfter(' ')
            val a = ids[left]
            val b = ids[right]
            if (a != null && b != null) {
                val key = key(a, b)
                ranks[slot(key)] = (key shl 18) or rank.toLong()
                ids[left + right] = rank
            }
            rank++
        }
        json.endArray()
        check(rank == 247587 + 256)
    }

    // 每个编号占 18 位。一张约 4 MiB 的只读表保存左右编号和合并次序。
    private fun key(a: Int, b: Int) = (a.toLong() shl 18) or b.toLong()

    private fun slot(key: Long): Int {
        var pos = ((key * -7046029254386353131L) ushr 45).toInt()
        while (ranks[pos] != 0L && ranks[pos] ushr 18 != key) pos = (pos + 1) and ranks.lastIndex
        return pos
    }

    private fun count(piece: String): Int {
        val bytes = piece.encodeToByteArray()
        val tokens = IntArray(bytes.size) { bytes[it].toInt() and 255 }
        var n = tokens.size
        while (n > 1) {
            var best = Int.MAX_VALUE
            var at = -1
            for (i in 1 until n) {
                val rank = ranks[slot(key(tokens[i - 1], tokens[i]))].toInt() and 0x3ffff
                if (rank in 1 until best) {
                    best = rank
                    at = i
                }
            }
            if (at < 0) break
            tokens[at - 1] = best
            tokens.copyInto(tokens, at, at + 1, n)
            n--
        }
        return n
    }

    // 最长的意图题模板及控制符占 365 个位置，另留出解码与边界余量。
    fun fits(state: String): Boolean {
        var remaining = DECISION_CONTEXT - 365 - 4
        for (piece in pieces.findAll(Normalizer.normalize(state, Normalizer.Form.NFC))) {
            remaining -= count(piece.value)
            if (remaining < 0) return false
        }
        return true
    }
}
