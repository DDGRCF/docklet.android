package dev.ddgrcf.docklet.ui

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import kotlinx.coroutines.flow.collectLatest

/** 以实际焦点为准。旧编辑器失焦时取消待执行的请求，不替新编辑器关闭输入法。 */
@Composable
internal fun Modifier.sessionEditor(keepVisible: Boolean = false): Modifier {
    val keyboard = LocalSoftwareKeyboardController.current
    var focused by remember { mutableStateOf(false) }
    val requester = if (keepVisible) remember { BringIntoViewRequester() } else null
    if (focused) {
        // 等本次焦点交接建立输入连接，特别是从投屏原生 View 切回 Compose 时。
        LaunchedEffect(keyboard) {
            withFrameNanos {}
            if (focused) keyboard?.show()
        }
        if (requester != null) {
            val ime = WindowInsets.ime
            val density = LocalDensity.current
            LaunchedEffect(requester, ime, density) {
                snapshotFlow { ime.getBottom(density) }.collectLatest {
                    withFrameNanos {}
                    if (focused) requester.bringIntoView()
                }
            }
        }
    }
    val field = onFocusChanged { focused = it.isFocused }
    return if (requester == null) field else field.bringIntoViewRequester(requester)
}
