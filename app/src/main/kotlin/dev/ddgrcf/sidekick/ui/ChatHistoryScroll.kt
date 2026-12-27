package dev.ddgrcf.sidekick.ui

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow

private class HistoryHead {
    var seq: Long? = null
    var item: ChatItem? = null
}

@Composable
internal fun ChatHistoryScroll(
    state: LazyListState,
    items: List<ChatItem>,
    totalItems: Int,
    firstSeq: Long?,
    reading: Boolean,
    loading: Boolean,
    onLoadOlder: () -> Unit,
) {
    val head = remember(state) { HistoryHead() }
    SideEffect {
        val previous = head.seq
        val oldHead = head.item
        head.seq = firstSeq
        head.item = items.firstOrNull()
        if (reading && firstSeq != null && previous != null && firstSeq < previous) {
            // 在新列表测量前读最后一次布局。等待网络期间用户可能又滚了几屏。
            state.keepReadingPosition(items, oldHead)
        }
    }

    val currentFirst by rememberUpdatedState(firstSeq)
    val currentTotal by rememberUpdatedState(totalItems)
    val enabled by rememberUpdatedState(reading)
    val busy by rememberUpdatedState(loading)
    val load by rememberUpdatedState(onLoadOlder)
    LaunchedEffect(state) {
        var requested: Long? = null
        snapshotFlow {
            val layout = state.layoutInfo
            // 按屏幕上的轮次数预读约两屏。单条回复可能很长，还要看轮内的像素距离。
            val reach = (layout.visibleItemsInfo.size * 2).coerceIn(5, 16)
            val near = enabled && state.firstVisibleItemIndex <= reach &&
                state.firstVisibleItemScrollOffset <= layout.viewportSize.height * 2
            val ready = !busy && layout.totalItemsCount == currentTotal && state.firstVisibleItemScrollOffset >= 0
            (if (near) currentFirst else null) to ready
        }.collect { (cursor, ready) ->
            // Room 落库到分组出画之间 loading 已可能复位。同一页停留期间只发一次。
            if (cursor == null) requested = null
            else if (ready && cursor != requested) {
                requested = cursor
                load()
            }
        }
    }
}

private fun LazyListState.keepReadingPosition(items: List<ChatItem>, oldHead: ChatItem?) {
    val first = layoutInfo.visibleItemsInfo.firstOrNull { it.index == firstVisibleItemIndex } ?: return
    if (first.index == 0 && oldHead is ChatItem.Turn && first.key == oldHead.key) {
        // 首条的时间标签可能消失，截断的助手轮也可能和上一页合并而换 key。
        // 从下一项的顶部向前测量，新增内容和标签高度的变化都留在原正文上方。
        val index = items.indexOfFirst {
            it.key == first.key || (oldHead.turn is ChatTurn.Assistant &&
                it is ChatItem.Turn && it.turn is ChatTurn.Assistant &&
                oldHead.turn.seq in it.turn.seq..it.turn.lastSeq)
        }
        if (index >= 0) {
            requestScrollToItem(index + 1, -(first.offset + first.size))
            return
        }
    }
    // 单独显示的工具结果可能被归回上一页，改用仍然可见的下一行。
    for (row in layoutInfo.visibleItemsInfo) {
        if (row.index < first.index) continue
        val index = items.indexOfFirst { it.key == row.key }
        if (index < 0) continue
        // 常规补页交给 LazyColumn 按 key 保持惯性滚动。大批补入可能越过它的局部索引范围。
        if (row.index != first.index || index - first.index > 100) requestScrollToItem(index, -row.offset)
        return
    }
}
