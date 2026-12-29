package dev.ddgrcf.docklet.decision

import android.content.Context
import android.net.Uri
import androidx.work.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

/** 下载可跨页面、进程和系统调度周期续传。工作数据中只有安装信息，不传对话。 */
internal class DecisionTransfer(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    companion object {
        val NAME = "companion-${decisionRelease.sha256}"
        private val transfer = Mutex()

        fun validUrl(value: String) = value.length in 1..1024 && runCatching {
            val uri = java.net.URI(value)
            uri.scheme == "https" && !uri.host.isNullOrBlank() && uri.userInfo == null &&
                uri.fragment == null && uri.query == null && uri.path.endsWith(".litertlm")
        }.getOrDefault(false)

        fun start(manager: WorkManager, uri: Uri? = null, url: String? = if (uri == null) decisionRelease.url else null) {
            require(if (url == null) uri != null else uri == null && validUrl(url))
            val request = OneTimeWorkRequestBuilder<DecisionTransfer>()
                .setInputData(workDataOf("url" to url, "uri" to uri?.toString(), "sha256" to decisionRelease.sha256))
                .setConstraints(Constraints.Builder().apply {
                    if (url != null) setRequiredNetworkType(NetworkType.CONNECTED)
                }.build()).build()
            manager.enqueueUniqueWork(NAME, ExistingWorkPolicy.KEEP, request)
        }
    }

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        transfer.withLock {
            val model = DecisionModel.get(applicationContext)
            val files = model.files
            val release = files.release
            // 应用升级后，不接管旧任务的 URI、文件或断点。
            if (inputData.getString("sha256") != release.sha256) return@withLock Result.failure()
            val local = inputData.getString("uri")
            val url = inputData.getString("url")
            if ((url == null) == (local == null)) return@withLock Result.failure()
            if (url != null && !validUrl(url)) return@withLock Result.failure()
            val part = if (url != null) files.partial else files.importing
            try {
                if (files.installed) return@withLock Result.success()
                if (url != null) {
                    if (part.length() != release.bytes) download(part, url, release.bytes)
                } else {
                    val input = applicationContext.contentResolver.openInputStream(Uri.parse(local))
                        ?: return@withLock Result.failure()
                    input.use { copy(it, part, false, release.bytes) }
                }
                setProgress(workDataOf("verify" to true, "bytes" to part.length()))
                if (!model.install(part)) {
                    part.delete()
                    return@withLock Result.failure(workDataOf("invalid" to true))
                }
                Result.success()
            } catch (e: CancellationException) {
                throw e
            } catch (_: IOException) {
                if (url != null && runAttemptCount < 3) Result.retry() else Result.failure()
            } catch (_: Exception) {
                Result.failure()
            } finally {
                if (url == null) part.delete()
                withContext(NonCancellable) { model.refresh() }
            }
        }
    }

    private suspend fun download(part: File, url: String, bytes: Long) {
        val offset = part.length()
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 20_000
            connection.readTimeout = 30_000
            connection.setRequestProperty("Accept-Encoding", "identity")
            if (offset > 0) connection.setRequestProperty("Range", "bytes=$offset-")
            val append = when (connection.responseCode) {
                200 -> false
                206 -> {
                    check(connection.getHeaderField("Content-Range")?.startsWith("bytes $offset-") == true)
                    true
                }
                else -> throw IOException()
            }
            connection.inputStream.use { copy(it, part, append, bytes) }
            if (part.length() < bytes) throw IOException()
        } finally {
            connection.disconnect()
        }
    }

    private suspend fun copy(input: InputStream, part: File, append: Boolean, bytes: Long) {
        var count = if (append) part.length() else 0L
        var next = count
        val buffer = ByteArray(256 * 1024)
        FileOutputStream(part, append).use { output ->
            while (true) {
                currentCoroutineContext().ensureActive()
                val n = input.read(buffer)
                if (n < 0) break
                count += n
                check(count <= bytes)
                output.write(buffer, 0, n)
                if (count >= next) {
                    setProgress(workDataOf("bytes" to count))
                    next = count + 4 * 1024 * 1024
                }
            }
        }
    }
}
