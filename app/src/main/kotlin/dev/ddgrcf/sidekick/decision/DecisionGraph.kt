package dev.ddgrcf.sidekick.decision

import java.io.DataInputStream
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** 只更新固定发布包的执行图。权重和分词器来自同一个已校验的下载文件。 */
internal object DecisionGraph {
    const val SHA256 = "0fe03ce6540c07d7ca75ce23ac73ffc8107869577bd1141b1708dbe81a72dea0"

    fun digest(bytes: ByteArray) = MessageDigest.getInstance("SHA-256")
        .digest(bytes).joinToString("") { "%02x".format(it) }

    suspend fun prepare(file: File, graph: () -> InputStream): Boolean {
        if (file.length() != decisionRelease.bytes) return false
        val bytes = file.readBytes()
        if (digest(bytes) != decisionRelease.sha256) return false
        currentCoroutineContext().ensureActive()
        DataInputStream(graph()).use { input ->
            val source = input.readInt()
            val target = input.readInt()
            val size = input.readInt()
            val tail = input.readInt()
            bytes.copyInto(bytes, target, source, source + size)
            input.readFully(bytes, 0, target)
            input.readFully(bytes, target + size, tail)
        }
        check(digest(bytes) == SHA256)
        currentCoroutineContext().ensureActive()
        val staged = File(file.parentFile, file.name + ".graph")
        try {
            staged.writeBytes(bytes)
            currentCoroutineContext().ensureActive()
            check(staged.renameTo(file))
        } finally {
            staged.delete()
        }
        return true
    }
}
