package dev.ddgrcf.docklet.vm

import dev.ddgrcf.docklet.proto.v1.FileEntry
import dev.ddgrcf.docklet.proto.v1.SlashCommand
import dev.ddgrcf.docklet.proto.v1.SlashCommandSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** 输入框的文件与命令补全。切换会话时作废上一轮请求，包括重进同一会话的情况。 */
internal class ComposerSuggestionsController(
    private val scope: CoroutineScope,
    private val route: () -> SessionRoute,
    private val listFiles: suspend (SessionRoute, String) -> List<FileEntry>,
    private val listCommands: suspend (SessionRoute) -> List<SlashCommand>,
    private val isRpc: () -> Boolean,
    private val now: () -> Long = android.os.SystemClock::elapsedRealtime,
) {
    private val _files = MutableStateFlow<List<WorkspaceFileSuggestion>>(emptyList())
    val files = _files.asStateFlow()
    private val _commands = MutableStateFlow<List<SlashCommandSuggestion>>(emptyList())
    val commands = _commands.asStateFlow()
    private var search: Job? = null
    private var commandsAt: Long? = null
    private var commandRequest = 0L

    fun reset() {
        search?.cancel()
        search = null
        _files.value = emptyList()
        commandRequest++
        commandsAt = null
        _commands.value = coreBuiltinSlashCommands(route().tool)
    }

    fun searchFiles(query: String) {
        search?.cancel()
        val target = route()
        if (target.bridge.isBlank() || target.session.isBlank()) return
        search = scope.launch {
            delay(160)
            val results = runCatchingNonCancel { listFiles(target, query.trim()) }.getOrNull() ?: return@launch
            ensureActive()
            val current = route()
            if (current.bridge != target.bridge || current.session != target.session || current.cwd != target.cwd) return@launch
            _files.value = results.map { WorkspaceFileSuggestion(it.rel_path, it.is_dir, it.size_bytes) }
        }
    }

    fun requestCommands() {
        if (commandsAt?.let { now() - it < 3_000L } == true) return
        scope.launch { refreshCommands() }
    }

    suspend fun refreshCommands() {
        val target = route()
        if (target.bridge.isBlank() || target.session.isBlank()) return
        val request = ++commandRequest
        commandsAt = now()
        val remote = runCatchingNonCancel { listCommands(target) }.getOrNull().orEmpty()
        val active = route()
        if (request != commandRequest || active.session != target.session || active.bridge != target.bridge || remote.isEmpty()) return
        val mapped = remote.map { cmd ->
            val src = when (cmd.source) {
                SlashCommandSource.SLASH_COMMAND_SOURCE_SKILL -> SlashCommandSourceUi.SKILL
                SlashCommandSource.SLASH_COMMAND_SOURCE_PROJECT -> SlashCommandSourceUi.PROJECT
                SlashCommandSource.SLASH_COMMAND_SOURCE_USER -> SlashCommandSourceUi.USER
                SlashCommandSource.SLASH_COMMAND_SOURCE_PLUGIN -> SlashCommandSourceUi.PLUGIN
                else -> SlashCommandSourceUi.BUILTIN
            }
            SlashCommandSuggestion(
                name = cmd.name,
                description = cmd.description,
                argsHint = cmd.args_hint,
                source = src,
            )
        }
        if (isRpc()) {
            _commands.value = mapped
            return
        }
        val merged = LinkedHashMap<String, SlashCommandSuggestion>()
        for (c in coreBuiltinSlashCommands(target.tool)) merged[c.name.lowercase()] = c
        for (c in mapped) merged.putIfAbsent(c.name.lowercase(), c)
        _commands.value = merged.values.toList()
    }
}
