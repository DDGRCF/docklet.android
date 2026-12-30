package dev.ddgrcf.docklet.vm

import dev.ddgrcf.docklet.core.ansi.AnsiLine
import dev.ddgrcf.docklet.core.ansi.AnsiParser
import dev.ddgrcf.docklet.proto.v1.PtyOutput
import dev.ddgrcf.docklet.proto.v1.Screen
import dev.ddgrcf.docklet.util.ChatTrace
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** 每个会话独占一份终端缓冲区。视图切换只重置 PTY，换会话时同时清空旧屏幕。 */
@OptIn(ExperimentalCoroutinesApi::class)
internal class SessionTerminalController(
    private val scope: CoroutineScope,
    private val route: () -> SessionRoute,
    private val write: suspend (SessionRoute, ByteArray) -> Unit,
    private val resize: suspend (SessionRoute, Int, Int, Boolean) -> Unit,
) {
    private val _screenLines = MutableStateFlow<List<AnsiLine>>(emptyList())
    val screenLines: StateFlow<List<AnsiLine>> = _screenLines.asStateFlow()

    private val _screenRevision = MutableStateFlow(0L)
    val screenRevision: StateFlow<Long> = _screenRevision.asStateFlow()

    private val _nativeTerminal = MutableStateFlow(NativeTerminalState())
    val nativeTerminal: StateFlow<NativeTerminalState> = _nativeTerminal.asStateFlow()

    private val _ptyOutputEvents = MutableSharedFlow<PtyOutputChunk>(
        // The initial snapshot may arrive before Compose mounts the terminal.
        replay = 16,
        extraBufferCapacity = 256,
        onBufferOverflow = BufferOverflow.SUSPEND,
    )
    val ptyOutputEvents: SharedFlow<PtyOutputChunk> = _ptyOutputEvents.asSharedFlow()
    private var lastSentPtyResize: Triple<Int, Int, Boolean>? = null

    fun resetSession() {
        _screenLines.value = emptyList()
        _screenRevision.value = 0L
        resetPty(keepFit = false)
    }

    fun resetPty(keepFit: Boolean = true) {
        _ptyOutputEvents.resetReplayCache()
        lastSentPtyResize = null
        _nativeTerminal.update { NativeTerminalState(forceFitPhone = keepFit && it.forceFitPhone) }
    }

    fun disconnected() {
        lastSentPtyResize = null
        _nativeTerminal.update { it.copy(streamConnected = false) }
    }

    fun switching(active: Boolean, error: String? = null) {
        _nativeTerminal.update { it.copy(switchingToTerminal = active, error = error) }
    }

    fun screen(screen: Screen) {
        _screenRevision.value = screen.revision
        _screenLines.value = AnsiParser.parse(screen.ansi.utf8())
    }

    suspend fun output(po: PtyOutput) {
        if (po.reset) lastSentPtyResize = null
        _nativeTerminal.update { cur ->
            cur.copy(
                remoteCols = if (po.cols > 0) po.cols else cur.remoteCols,
                remoteRows = if (po.rows > 0) po.rows else cur.remoteRows,
                attachedLocally = po.attached_locally,
                streamConnected = true,
                error = null,
            )
        }
        val bytes = po.data_.toByteArray()
        if (bytes.isNotEmpty() || po.reset) {
            if (po.reset) _ptyOutputEvents.resetReplayCache()
            _ptyOutputEvents.emit(
                PtyOutputChunk(
                    data = bytes,
                    reset = po.reset,
                    cols = po.cols,
                    rows = po.rows,
                ),
            )
        }
    }

    fun send(bytes: ByteArray) {
        val target = route()
        if (target.bridge.isBlank() || target.session.isBlank() || target.session.startsWith("_resume_") || bytes.isEmpty()) return
        scope.launch {
            runCatchingNonCancel { write(target, bytes) }
                .onFailure { ChatTrace.w("vm.pty", "ptyWrite failed sid=${target.session}: ${it.message}") }
        }
    }

    fun resizePty(cols: Int, rows: Int, force: Boolean) {
        val target = route()
        if (target.bridge.isBlank() || target.session.isBlank() || target.session.startsWith("_resume_")) return
        if (cols < 20 || rows < 8) return
        val key = Triple(cols, rows, force)
        if (lastSentPtyResize == key) return
        lastSentPtyResize = key
        scope.launch {
            runCatchingNonCancel { resize(target, cols, rows, force) }
                .onFailure { ChatTrace.w("vm.pty", "ptyResize failed sid=${target.session}: ${it.message}") }
        }
    }

    fun toggleForceFit(): Boolean {
        val next = !_nativeTerminal.value.forceFitPhone
        _nativeTerminal.update { it.copy(forceFitPhone = next) }
        lastSentPtyResize = null
        return next
    }
}
