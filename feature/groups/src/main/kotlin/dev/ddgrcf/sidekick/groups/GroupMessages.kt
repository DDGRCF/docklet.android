package dev.ddgrcf.sidekick.groups

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString

/** 群聊负责消息归属、点名与会话定位。消息外观和 Markdown 由普通会话提供。 */
interface GroupMessages {
    suspend fun scrollToEnd(list: LazyListState, lastIndex: Int)
    @Composable fun Question(text: AnnotatedString)
    @Composable fun Author(name: String, nameModifier: Modifier, avatar: @Composable () -> Unit)
    @Composable fun Body(text: String, annotate: (String) -> AnnotatedString)
    @Composable fun Actions(text: String, name: String, selected: Boolean, reply: (() -> Unit)?)
}
