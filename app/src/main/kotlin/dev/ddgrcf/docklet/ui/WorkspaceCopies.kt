package dev.ddgrcf.docklet.ui

import dev.ddgrcf.docklet.R
import dev.ddgrcf.docklet.i18n.tr
import dev.ddgrcf.docklet.proto.v1.ReadFileResponse
import dev.ddgrcf.docklet.vm.DOWNLOAD_FILE_LIMIT
import dev.ddgrcf.docklet.vm.MAX_DOWNLOAD_BYTES
import dev.ddgrcf.docklet.vm.MAX_PREVIEW_BYTES
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

internal sealed interface WorkspaceContent {
    data class Local(val file: File) : WorkspaceContent
    data class Page(val first: ReadFileResponse) : WorkspaceContent
}

/** 预览和显式下载共享私有副本。路径仅用于定位候选，每次打开都由 Bridge 重新授权和确认版本。 */
internal class WorkspaceCopies(
    private val root: File,
    private val read: suspend (request: DownloadRequest, offset: Long, limit: Int, revision: String) -> ReadFileResponse,
) {
    private val locks = Array(64) { Mutex() }
    private val slots = Semaphore(3)
    private val revisionPattern = Regex("[A-Za-z0-9_-]{1,96}")

    suspend fun download(request: DownloadRequest, progress: (Long, Long) -> Unit): File =
        (acquire(request, false, progress) as WorkspaceContent.Local).file

    suspend fun preview(request: DownloadRequest, progress: (Long, Long) -> Unit): WorkspaceContent =
        acquire(request, true, progress)

    private suspend fun acquire(
        request: DownloadRequest,
        preview: Boolean,
        progress: (Long, Long) -> Unit,
    ): WorkspaceContent = withContext(Dispatchers.IO) {
        val target = request.workspaceTarget() ?: request.key
        val key = UUID.nameUUIDFromBytes("${request.bridge}\u0000$target".toByteArray()).toString()
        locks[key.hashCode() and 63].withLock {
            slots.withPermit {
                val dir = File(root, key)
                val name = safeDisplayName(request.name)
                val previous = dir.listFiles()?.asSequence()
                    ?.filter { revisionPattern.matches(it.name) }
                    ?.map { File(it, name) }?.filter { it.isFile && it.canRead() }
                    ?.maxByOrNull { it.lastModified() }
                val kind = previewKind(name, request.mime)
                val text = kind == PreviewKind.TEXT || kind == PreviewKind.DOCUMENT
                val paged = preview && text
                // 大文本始终保留分页视图，即使下载中心已经保存了整份文件。
                val candidate = previous?.takeUnless { paged && it.length() > MAX_PREVIEW_BYTES }
                    ?.parentFile?.name.orEmpty()
                val limit = if (paged) 0 else DOWNLOAD_FILE_LIMIT
                var first = read(request, 0, limit, candidate)
                if (first.not_modified) {
                    check(candidate.isNotBlank() && first.revision == candidate && previous != null)
                    if (previous.isFile && previous.length() == first.total_size) {
                        previous.setLastModified(System.currentTimeMillis())
                        progress(first.total_size, first.total_size)
                        return@withPermit WorkspaceContent.Local(previous)
                    }
                    // 系统可能在校验期间回收私有缓存。
                    first = read(request, 0, limit, "")
                }
                check(!first.not_modified && revisionPattern.matches(first.revision)) {
                    tr(R.string.docklet_file_changed_download_it_again)
                }
                if (paged && !first.is_binary && first.total_size > MAX_PREVIEW_BYTES) {
                    return@withPermit WorkspaceContent.Page(first)
                }
                val file = File(File(dir, first.revision), name)
                writeCopy(request, first, file, progress)
                // 不覆盖已授予第三方读取权限的 URI。新版就绪后回收旧版。
                if (previous != null && previous != file && previous.delete()) previous.parentFile?.delete()
                WorkspaceContent.Local(file)
            }
        }
    }

    private suspend fun writeCopy(
        request: DownloadRequest,
        first: ReadFileResponse,
        target: File,
        progress: (Long, Long) -> Unit,
    ) {
        val size = first.total_size
        check(size in 0..MAX_DOWNLOAD_BYTES) { tr(R.string.docklet_file_exceeds_512_mib) }
        val dir = checkNotNull(target.parentFile)
        check(dir.mkdirs() || dir.isDirectory) { tr(R.string.docklet_could_not_write_to_cache) }
        check(dir.usableSpace > size) { tr(R.string.docklet_not_enough_storage) }
        val temp = File.createTempFile("pull", ".part", dir)
        try {
            temp.outputStream().use { output ->
                var offset = 0L
                var part = first
                while (true) {
                    currentCoroutineContext().ensureActive()
                    check(!part.not_modified && part.revision == first.revision && part.total_size == size) {
                        tr(R.string.docklet_file_changed_download_it_again)
                    }
                    val count = part.data_.size
                    check((count > 0 || size == 0L) && part.next_offset == offset + count &&
                        part.next_offset <= size && part.eof == (part.next_offset == size)) {
                        tr(R.string.docklet_incomplete_file_chunks)
                    }
                    part.data_.write(output)
                    offset = part.next_offset
                    progress(offset, size)
                    if (part.eof) break
                    part = read(request, offset, DOWNLOAD_FILE_LIMIT, first.revision)
                }
            }
            currentCoroutineContext().ensureActive()
            check(temp.renameTo(target)) { tr(R.string.docklet_could_not_write_to_cache) }
        } finally {
            temp.delete()
            if (!target.exists()) dir.delete()
        }
    }
}
