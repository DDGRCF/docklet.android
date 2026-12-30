package dev.ddgrcf.docklet.ui

import dev.ddgrcf.docklet.vm.NativeTerminalState
import dev.ddgrcf.docklet.vm.PtyOutputChunk
import kotlinx.coroutines.flow.SharedFlow

/** 终端切换与 PTY 操作由路由层绑定，内容层无需访问会话 ViewModel。 */
data class SessionTerminalUi(
    val switchPending: Boolean = false,
    val cancelSwitch: () -> Unit = {},
    val state: NativeTerminalState = NativeTerminalState(),
    val output: SharedFlow<PtyOutputChunk>? = null,
    val send: (ByteArray) -> Unit = {},
    val resize: (cols: Int, rows: Int, force: Boolean) -> Unit = { _, _, _ -> },
    val toggleForceFit: (phoneCols: Int, phoneRows: Int) -> Unit = { _, _ -> },
    val switchToTerminal: (cols: Int, rows: Int) -> Unit = { _, _ -> },
)
