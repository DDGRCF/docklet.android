package dev.ddgrcf.docklet.vm

import dev.ddgrcf.docklet.R
import dev.ddgrcf.docklet.i18n.tr
import dev.ddgrcf.docklet.data.SessionRepository
import dev.ddgrcf.docklet.ui.DownloadRequest
import dev.ddgrcf.docklet.ui.isApkMedia
import dev.ddgrcf.docklet.ui.WorkspaceContent
import dev.ddgrcf.docklet.ui.WorkspaceCopies
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal class WorkspaceBrowser(
    private val scope: CoroutineScope,
    private val repo: SessionRepository,
    private val copies: WorkspaceCopies,
    private val route: () -> SessionRoute,
    private val fileBrowseCwd: () -> String,
) {
    private val bridgeId get() = route().bridge
    private val sid get() = route().session
    private val _fileBrowser = MutableStateFlow(WorkspaceFileBrowserUi())
    val fileBrowser: StateFlow<WorkspaceFileBrowserUi> = _fileBrowser.asStateFlow()

    private val _fileViewer = MutableStateFlow(WorkspaceFileViewerUi())
    val fileViewer: StateFlow<WorkspaceFileViewerUi> = _fileViewer.asStateFlow()

    private var fileBrowserJob: Job? = null
    private var fileViewerJob: Job? = null

    // One in-flight `list_dir` per directory, plus the order directories were expanded in, so the
    // system back key can unwind them one by one.
    private val dirLoadJobs = mutableMapOf<String, Job>()
    private val expandedDirStack = mutableListOf<String>()
    /** Loads the workspace root once; re-entering the files tab keeps the expanded tree. */
    fun openFileBrowser() {
        if (bridgeId.isBlank()) return
        val cur = _fileBrowser.value
        if (cur.loading || (cur.loaded && cur.error == null && cur.root != null)) return
        reloadFileBrowser()
    }

    /** Drops every expanded directory and lists the workspace root again. */
    fun reloadFileBrowser() {
        val bid = bridgeId
        val s = sid
        if (bid.isBlank()) return
        fileBrowserJob?.cancel()
        dirLoadJobs.values.forEach { it.cancel() }
        dirLoadJobs.clear()
        expandedDirStack.clear()
        _fileBrowser.value = WorkspaceFileBrowserUi(rootCwd = _fileBrowser.value.rootCwd, loading = true)
        fileBrowserJob = scope.launch {
            try {
                val resp = repo.listDir(bid, s, "", fileBrowseCwd())
                _fileBrowser.value = WorkspaceFileBrowserUi(
                    rootCwd = resp.root_cwd,
                    root = WorkspaceTreeNode(
                        name = "",
                        relPath = "",
                        isDir = true,
                        depth = 0,
                        expanded = true,
                        loaded = true,
                        truncated = resp.truncated,
                        children = resp.entries.map { it.toTreeNode("", 1) },
                    ),
                    loaded = true,
                )
            } catch (c: kotlinx.coroutines.CancellationException) {
                throw c
            } catch (t: Throwable) {
                _fileBrowser.update {
                    it.copy(loading = false, error = t.message ?: tr(R.string.docklet_failed_to_read_directory), loaded = true)
                }
            }
        }
    }

    /** Expands / collapses one directory in place, listing it the first time it is opened. */
    fun toggleDir(relPath: String) {
        if (relPath.isBlank()) return
        val node = findTreeNode(_fileBrowser.value.root, relPath) ?: return
        if (!node.isDir) return
        if (node.expanded) {
            collapseDir(relPath)
            return
        }
        expandDir(relPath)
        if (!node.loaded && !node.loading) loadDirInto(relPath)
    }

    /** Re-lists a directory that failed to load. */
    fun retryDir(relPath: String) {
        val node = findTreeNode(_fileBrowser.value.root, relPath) ?: return
        if (!node.isDir) return
        if (!node.expanded) expandDir(relPath)
        loadDirInto(relPath)
    }

    /**
     * Collapses the most recently expanded directory that is still visible; returns false when
     * nothing is expanded, which is the UI's cue to close the panel instead.
     */
    fun collapseLastExpanded(): Boolean {
        val root = _fileBrowser.value.root ?: return false
        while (expandedDirStack.isNotEmpty()) {
            val relPath = expandedDirStack.removeAt(expandedDirStack.lastIndex)
            val node = findTreeNode(root, relPath)
            if (node != null && node.expanded && ancestorsExpanded(root, relPath)) {
                updateNode(relPath) { it.copy(expanded = false) }
                return true
            }
        }
        return false
    }

    private fun expandDir(relPath: String) {
        expandedDirStack.remove(relPath)
        expandedDirStack += relPath
        updateNode(relPath) { it.copy(expanded = true) }
    }

    private fun collapseDir(relPath: String) {
        // Hidden subtrees would otherwise linger in the stack and eat the next back press.
        expandedDirStack.removeAll { it == relPath || it.startsWith("$relPath/") }
        updateNode(relPath) { it.copy(expanded = false) }
    }

    /** True when every directory above [relPath] is expanded, i.e. the row is on screen. */
    private fun ancestorsExpanded(root: WorkspaceTreeNode, relPath: String): Boolean {
        var current = root
        for (segment in relPath.split('/').dropLast(1)) {
            val child = current.children.firstOrNull { it.name == segment } ?: return false
            if (!child.expanded) return false
            current = child
        }
        return true
    }

    private fun updateNode(relPath: String, transform: (WorkspaceTreeNode) -> WorkspaceTreeNode) {
        _fileBrowser.update { state ->
            val root = state.root ?: return@update state
            val updated = updateTreeNode(root, relPath, transform) ?: return@update state
            state.copy(root = updated)
        }
    }

    private fun loadDirInto(relPath: String) {
        val bid = bridgeId
        val s = sid
        if (bid.isBlank()) return
        dirLoadJobs[relPath]?.cancel()
        updateNode(relPath) { it.copy(loading = true, error = null) }
        val job = scope.launch {
            try {
                val resp = repo.listDir(bid, s, relPath, fileBrowseCwd())
                updateNode(relPath) { node ->
                    node.copy(
                        loading = false,
                        loaded = true,
                        error = null,
                        truncated = resp.truncated,
                        children = resp.entries.map { it.toTreeNode(relPath, node.depth + 1) },
                    )
                }
            } catch (c: kotlinx.coroutines.CancellationException) {
                throw c
            } catch (t: Throwable) {
                updateNode(relPath) {
                    it.copy(loading = false, loaded = false, error = t.message ?: tr(R.string.docklet_failed_to_read_directory))
                }
            }
        }
        dirLoadJobs[relPath] = job
        job.invokeOnCompletion { if (dirLoadJobs[relPath] === job) dirLoadJobs.remove(relPath) }
    }

    fun openFile(request: DownloadRequest) {
        val current = _fileViewer.value
        if (current.loading && current.relPath == request.path) return
        fileViewerJob?.cancel()
        val initial = WorkspaceFileViewerUi(visible = true, relPath = request.path)
        if (isApkMedia(request.mime, request.name)) {
            _fileViewer.value = initial.copy(isBinary = true)
            return
        }
        _fileViewer.value = initial.copy(loading = true)
        fileViewerJob = scope.launch {
            try {
                val result = copies.preview(request) { bytes, total ->
                    _fileViewer.update { state ->
                        if (state.loading && state.relPath == request.path) state.copy(received = bytes, totalSize = total)
                        else state
                    }
                }
                _fileViewer.value = when (result) {
                    is WorkspaceContent.Local -> initial.copy(localPath = result.file.path)
                    is WorkspaceContent.Page -> with(result.first) {
                        initial.copy(data = data_.toByteArray(), revision = revision, totalSize = total_size,
                            nextOffset = next_offset, eof = eof, truncated = truncated)
                    }
                }
            } catch (c: CancellationException) {
                throw c
            } catch (e: Exception) {
                ensureActive()
                _fileViewer.value = initial.copy(error = e.message ?: tr(R.string.docklet_failed_to_read_file))
            }
        }
    }

    fun loadMoreFile() {
        val cur = _fileViewer.value
        val bid = bridgeId
        val s = sid
        if (!cur.visible || cur.loading || cur.loadingMore || cur.eof || bid.isBlank()) return
        _fileViewer.update { it.copy(loadingMore = true, error = null) }
        fileViewerJob = scope.launch {
            try {
                val resp = repo.readFile(bid, s, cur.relPath, cur.nextOffset, 0, fileBrowseCwd(), cur.revision)
                check(resp.revision == cur.revision && !resp.not_modified) { tr(R.string.docklet_file_changed_download_it_again) }
                val chunk = resp.data_.toByteArray()
                check(chunk.isNotEmpty() && resp.next_offset == cur.nextOffset + chunk.size &&
                    resp.next_offset <= MAX_PREVIEW_BYTES && resp.total_size == cur.totalSize) {
                    tr(R.string.docklet_incomplete_file_chunks)
                }
                _fileViewer.update {
                    it.copy(
                        data = if (it.data.isEmpty()) chunk else it.data + chunk,
                        nextOffset = resp.next_offset,
                        eof = resp.eof,
                        isBinary = it.isBinary || resp.is_binary,
                        truncated = it.truncated || resp.truncated,
                        totalSize = if (resp.total_size > 0L) resp.total_size else it.totalSize,
                        loadingMore = false,
                    )
                }
            } catch (c: kotlinx.coroutines.CancellationException) {
                throw c
            } catch (t: Throwable) {
                _fileViewer.update {
                    it.copy(loadingMore = false, error = t.message ?: tr(R.string.docklet_failed_to_read_file))
                }
            }
        }
    }

    fun closeFileViewer() {
        fileViewerJob?.cancel()
        fileViewerJob = null
        _fileViewer.value = WorkspaceFileViewerUi()
    }

    fun reset() {
        fileBrowserJob?.cancel()
        fileViewerJob?.cancel()
        dirLoadJobs.values.forEach { it.cancel() }
        dirLoadJobs.clear()
        expandedDirStack.clear()
        _fileBrowser.value = WorkspaceFileBrowserUi()
        _fileViewer.value = WorkspaceFileViewerUi()
    }
}
