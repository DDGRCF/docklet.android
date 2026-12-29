package dev.ddgrcf.docklet.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp

/** 输入框、附件和发送按钮始终各一份。过渡中只移动它们，输入法和光标都留在原节点。 */
@Composable
internal fun ComposerRows(
    expanded: Boolean,
    leading: (@Composable () -> Unit)?,
    field: @Composable (Modifier) -> Unit,
    tools: @Composable RowScope.() -> Unit,
    trailing: @Composable () -> Unit,
) {
    val progress by animateFloatAsState(
        if (expanded) 1f else 0f,
        tween(if (expanded) DockletMotion.Swap else DockletMotion.Control, easing = FastOutSlowInEasing),
        label = "composerRows",
    )
    // 先让两侧按钮下移，再拓宽正文。收起时沿同一条路径返回。
    val release = ((progress - .50f) * 2f).coerceIn(0f, 1f)
    val edge = lerp(48.dp, 4.dp, release)
    Box(Modifier.fillMaxWidth().testTag("composer_rows").padding(start = 4.dp, end = 4.dp, top = 2.dp)) {
        field(Modifier.fillMaxWidth().sessionEditor().padding(
            start = if (leading != null) edge else 4.dp,
            end = edge, bottom = 52.dp * progress,
        ))
        Row(
            Modifier.fillMaxWidth().align(Alignment.BottomCenter).padding(bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            leading?.invoke()
            val opacity = ((progress - .70f) / .30f).coerceIn(0f, 1f)
            if (opacity > 0f) {
                Row(Modifier.weight(1f).alpha(opacity), verticalAlignment = Alignment.CenterVertically, content = tools)
            } else Spacer(Modifier.weight(1f))
            trailing()
        }
    }
}
