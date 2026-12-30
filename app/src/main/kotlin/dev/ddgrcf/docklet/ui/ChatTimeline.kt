package dev.ddgrcf.docklet.ui

import dev.ddgrcf.docklet.R
import dev.ddgrcf.docklet.i18n.tr
import androidx.compose.animation.core.Animatable
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.layout.LazyLayoutCacheWindow
import androidx.compose.foundation.shape.RoundedCornerShape
import java.time.LocalDate
import java.time.ZoneId
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.UnfoldLess
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import dev.ddgrcf.docklet.util.ChatTrace
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.ddgrcf.docklet.core.store.MessageEntity
import dev.ddgrcf.docklet.data.UiPart
import dev.ddgrcf.docklet.vm.FileDownloadUi
import dev.ddgrcf.docklet.vm.OptimisticUserMessage
import dev.ddgrcf.docklet.vm.StreamingMessageState
import dev.ddgrcf.docklet.vm.TranscriptLoadState
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

// 超大偏移由 LazyColumn 限制到实际末尾，最后一条超过一屏时也能看到最新内容。
private const val CHAT_END_OFFSET = 1_000_000

// 位置随导航页存活。只有系统重建这一页时才需要用消息 key 恢复，主动退出后不写入历史。
private class ChatViewport(val list: LazyListState, following: Boolean) {
    var followBottom by mutableStateOf(following)
}

@Composable
private fun rememberChatViewport(items: List<ChatItem>, total: Int): ChatViewport =
    rememberSaveable(saver = listSaver<ChatViewport, Any>(
        save = { viewport ->
            val list = viewport.list
            val first = list.layoutInfo.visibleItemsInfo.firstOrNull { it.index == list.firstVisibleItemIndex }
            if (viewport.followBottom || first == null) emptyList()
            else listOf(first.key, list.firstVisibleItemScrollOffset)
        },
        restore = { saved ->
            val index = items.indexOfFirst { it.key == saved[0] }
            if (index < 0) null else ChatViewport(LazyListState(index, saved[1] as Int), false)
        },
    )) { ChatViewport(LazyListState(total - 1, CHAT_END_OFFSET), true) }

private data class ChatLayout(
    val index: Int,
    val offset: Int,
    val scrolling: Boolean,
    val count: Int,
    val viewport: Int,
    val last: Int,
    val height: Int,
    val gap: Int,
)

internal suspend fun smoothScrollToListEnd(listState: LazyListState, lastIndex: Int) {
    if (lastIndex < 0) return
    val visibleNow = listState.layoutInfo.visibleItemsInfo.any { it.index == lastIndex }
    if (!visibleNow) {
        val firstVisible = listState.firstVisibleItemIndex
        if (lastIndex - firstVisible > 4) {
            listState.scrollToItem((lastIndex - 3).coerceAtLeast(0))
        }
        listState.animateScrollToItem(lastIndex)
    }
    repeat(3) { pass ->
        if (!listState.canScrollForward) return
        val updated = listState.layoutInfo
        val lastInfo = updated.visibleItemsInfo.lastOrNull() ?: return
        if (lastInfo.index != lastIndex) {
            listState.animateScrollToItem(lastIndex)
            return@repeat
        }
        val gap = (lastInfo.offset + lastInfo.size + updated.afterContentPadding) - updated.viewportEndOffset
        if (gap <= 1) return
        val duration = if (pass == 0) 220 else 140
        listState.animateScrollBy(
            gap.toFloat(),
            animationSpec = tween(durationMillis = duration, easing = FastOutSlowInEasing),
        )
    }
}

@Composable
internal fun ChatView(
    tool: String,
    isRpcSession: Boolean = false,
    messages: List<MessageEntity>,
    syncingHistory: Boolean,
    transcriptLoadState: TranscriptLoadState = if (syncingHistory) TranscriptLoadState.SYNCING else TranscriptLoadState.READY,
    optimisticUserMessages: List<OptimisticUserMessage>,
    streamingDraft: StreamingMessageState,
    lastEventMs: Long = 0L,
    decodeParts: (String) -> List<UiPart>,
    mediaDownloads: MediaDownloadsUi = MediaDownloadsUi(),
    onDismissMediaDownloadError: (String) -> Unit = {},
    onMediaSavedToPublic: (String, String, String) -> Unit = { _, _, _ -> },
    fileDownloads: Map<String, FileDownloadUi> = emptyMap(),
    onCancelWorkspaceDownload: (String) -> Unit = {},
    workspaceCwd: String = "",
    onCopyText: (String, String) -> Unit,
    canReply: Boolean = true,
    onQuoteMessage: (String, String, String?) -> Unit,
    onBtwQuoteMessage: (String, String, String?) -> Unit = { author, excerpt, thumb -> onQuoteMessage(author, excerpt, thumb) },
    onReeditMessage: (String) -> Unit = {},
    onAutoFetchMedia: (UiPart.Media) -> Unit,
    onOpenImage: (UiPart.Media) -> Unit,
    onOpenVideo: (UiPart.Media) -> Unit,
    onOpenFile: (UiPart.Media) -> Unit = {},
    onCancelFileDownload: (String) -> Unit = {},
    onSelectQuestionOption: ((optionIndex: Int, optionLabel: String, isSingleSelect: Boolean) -> Unit)? = null,
    pendingForm: (@Composable (Modifier) -> Unit)? = null,
    answeredByDock: Boolean = false,
    loadingOlder: Boolean = false,
    onLoadOlder: () -> Unit = {},
    onExpandTranscript: () -> Boolean = { false },
    modifier: Modifier = Modifier,
    onTimelineDrag: () -> Unit = {},
    scrollToBottomSignal: Int = 0,
    sessionId: String = "",
    precomputedTurns: List<ChatTurn>? = null,
    searchTarget: String? = null,
    jumpToAttachmentRequest: Triple<Int, Int, String>? = null,
    streamingDraftFlow: StateFlow<StreamingMessageState>? = null,
    lastEventMsFlow: StateFlow<Long>? = null,
    turnStartedMs: Long? = null,
    showCompactionProgress: Boolean = false,
    headerOverlay: (@Composable () -> Unit)? = null,
    contextHint: (@Composable () -> Unit)? = null,
) {
    val turns = precomputedTurns ?: remember(messages, decodeParts) {
        groupMessagesIntoChatTurns(messages, decodeParts)
    }

    // The draft can clear before Room emits the committed turn. Removing a tall
    // tail even for one frame makes LazyColumn clamp the reader's scroll offset.
    // Keep just the last visible snapshot while paused, scoped to this transcript tail.
    val incomingDraft = streamingDraftFlow?.collectAsStateWithLifecycle()?.value ?: streamingDraft
    val tail = turns.lastOrNull()
    val record = if (turns.isEmpty()) null else messages.firstOrNull()
    var pausedDraft by remember(record?.bridgeId, record?.convId, tail?.lastSeq, optimisticUserMessages.lastOrNull { !it.queued }?.id) {
        mutableStateOf<StreamingMessageState?>(null)
    }
    val hasLiveBody = incomingDraft.active && (incomingDraft.text.isNotBlank() || incomingDraft.thinking.isNotBlank())
    val handoff = if (hasLiveBody) null else pausedDraft
    if (handoff != null) {
        LaunchedEffect(handoff) {
            // A cancelled or failed stream may never produce a committed message.
            delay(1000)
            pausedDraft = null
        }
    }
    val resolvedDraft = handoff ?: incomingDraft
    val draftHasContent = resolvedDraft.text.isNotBlank() || resolvedDraft.thinking.isNotBlank()
    // A turn that has emitted nothing but a status must not paint a model header over an empty body:
    // that read as a frozen bubble. A status on its own still counts as the agent telling us what it
    // is doing though, so it renders as the timeline's live status row instead of a header.
    val hasAgentStatus = resolvedDraft.status.isNotBlank()
    val liveStreaming = resolvedDraft.active && (draftHasContent || hasAgentStatus)

    // 缓存尚未分组时，抢先到达的草稿或表单不能单独挂载一个从底部开始的列表。
    val loadingCache = transcriptLoadState == TranscriptLoadState.LOADING_CACHE
    val empty = pendingForm == null && optimisticUserMessages.isEmpty() && !resolvedDraft.active
    if (turns.isEmpty() && (loadingCache || empty)) {
        Box(modifier = modifier.fillMaxSize()) {
            when (transcriptLoadState) {
                TranscriptLoadState.LOADING_CACHE -> {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.dp)
                            .align(Alignment.TopCenter),
                    )
                }
                TranscriptLoadState.CONNECTING -> {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.dp)
                            .align(Alignment.TopCenter),
                    )
                    Column(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        SessionAvatar(tool = tool, slot = SessionAvatarSlot.STAGE, phase = "dispatch")
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = tr(R.string.docklet_connecting_to_session, LocalAgentIdentities.current?.getOrNull(LocalSessionAvatarKey.current, tool)?.name ?: ToolVisuals.label(tool)),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = tr(R.string.docklet_conversation_will_sync_automatically_after_the),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                TranscriptLoadState.SYNCING -> {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.dp)
                            .align(Alignment.TopCenter),
                    )
                    ConversationLoadingSkeleton(
                        tool = tool,
                        modifier = Modifier.align(Alignment.TopCenter),
                    )
                    Text(
                        text = tr(R.string.docklet_syncing_conversation),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 24.dp),
                    )
                }
                TranscriptLoadState.READY -> {
                    Column(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        SessionAvatar(tool = tool, slot = SessionAvatarSlot.STAGE, phase = "wave")
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = tr(R.string.docklet_connected_to_session, LocalAgentIdentities.current?.getOrNull(LocalSessionAvatarKey.current, tool)?.name ?: ToolVisuals.label(tool)),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = if (isRpcSession) {
                                tr(R.string.docklet_send_a_prompt_to_start_a)
                            } else {
                                tr(R.string.docklet_send_a_prompt_to_start_a_2)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            headerOverlay?.invoke()
        }
        return
    }

    val mergeStreamingIntoLastTurn = liveStreaming &&
        optimisticUserMessages.all { it.queued } &&
        tail is ChatTurn.Assistant && resolvedDraft.ownerSeq <= tail.lastSeq
    // Rendering a standalone turn needs real content. A status-only draft belongs to the merged
    // timeline row; painting it as its own header is exactly the empty bubble this avoids.
    val showStandaloneStreaming = resolvedDraft.active && draftHasContent && !mergeStreamingIntoLastTurn
    // Nothing but a status is available and no existing turn can host it, so the wait would render
    // as literally nothing. This line is the only thing on screen until the first token arrives.
    val isWaitingForFirstToken = resolvedDraft.active && !draftHasContent && !mergeStreamingIntoLastTurn
    val showAwaitingLine = pendingForm == null && isWaitingForFirstToken && !showStandaloneStreaming
    // One ordered list for turns and optimistic prompts. They used to be two separate `items()`
    // blocks, so anything the bridge committed while the prompt was still bouncing through the
    // relay landed above the bubble the user just sent. Optimistic prompts anchor on the seq they
    // were queued after instead, which keeps them at the bottom of the transcript.
    val standalone = showStandaloneStreaming || showAwaitingLine
    val chatItems = remember(turns, optimisticUserMessages, standalone) {
        buildChatItems(turns, optimisticUserMessages, standalone)
    }
    val mirroredReply = latestReplyAvatarKey(
        chatItems, showStandaloneStreaming, if (resolvedDraft.active) resolvedDraft.ownerSeq else 0L,
    )
    // 底部留白也是一个定位点，只有一条跨页长回复时也能固定它的下沿。
    val totalItems = chatItems.size + (if (pendingForm != null) 1 else 0) + 1

    val viewport = androidx.compose.runtime.key(sessionId, record?.bridgeId, record?.convId) {
        rememberChatViewport(chatItems, totalItems)
    }
    val listState = viewport.list
    // 只监听主列表真正开始拖动，不把内层输入框、表单和 IME 的嵌套滚动当成收键盘手势。
    val drag by rememberUpdatedState(onTimelineDrag)
    LaunchedEffect(listState) {
        listState.interactionSource.interactions.collect {
            if (it is androidx.compose.foundation.interaction.DragInteraction.Start) drag()
        }
    }
    val scope = rememberCoroutineScope()
    var followBottom by viewport::followBottom
    val retainBody = !followBottom && hasLiveBody
    if (retainBody || followBottom) {
        SideEffect { pausedDraft = if (retainBody) incomingDraft else null }
    }
    // A single sample after a burst. Do not log on every draft token or scroll.
    val receivedSeq = messages.lastOrNull()?.seq
    LaunchedEffect(listState, receivedSeq, tail?.lastSeq, optimisticUserMessages.size, resolvedDraft.active) {
        delay(300)
        val assistant = tail as? ChatTurn.Assistant
        ChatTrace.i(
            "ui.timeline",
            "conv=${record?.convId} received=$receivedSeq grouped=${tail?.lastSeq} " +
                "texts=${assistant?.textBlocks?.size ?: 0} tools=${assistant?.activities?.size ?: 0} " +
                "pending=${optimisticUserMessages.size} active=${resolvedDraft.active} follow=$followBottom " +
                "visible=${listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index} items=${listState.layoutInfo.totalItemsCount}",
        )
    }
    val showJumpToBottom by remember(listState) {
        derivedStateOf { !followBottom && listState.canScrollForward }
    }
    var programmaticScrolling by remember(listState) { mutableStateOf(false) }
    var programmaticScrollJob by remember(listState) { mutableStateOf<Job?>(null) }
    var allowBackfill by remember(listState) { mutableStateOf(!followBottom) }

    // 同一助手轮追加消息或接上首段草稿时，列表行数可能不变。逐字输出仍按实测高度跟随。
    var lastTailSeq by remember(listState) { mutableStateOf(tail?.lastSeq) }
    var hadDraftBody by remember(listState) { mutableStateOf(draftHasContent) }
    // 缓存之后才到的消息、草稿行或待答卡片要在本次测量就贴底。
    // 用上次布局确认用户仍在底部，避免抢走刚开始的手势或无障碍滚动。
    SideEffect {
        val measured = listState.layoutInfo.totalItemsCount
        val changed = measured != totalItems || lastTailSeq != tail?.lastSeq || (!hadDraftBody && draftHasContent)
        lastTailSeq = tail?.lastSeq
        hadDraftBody = draftHasContent
        if (measured > 0 && changed && followBottom && !programmaticScrolling &&
            !listState.isScrollInProgress && !listState.canScrollForward
        ) {
            listState.requestScrollToItem(totalItems - 1, CHAT_END_OFFSET)
        }
    }

    // Use measured bounds as the single source of truth. Draft text, image decode, keyboard
    // and header changes all affect the viewport without necessarily changing the turn list.
    LaunchedEffect(listState) {
        var previous: ChatLayout? = null
        snapshotFlow {
            val info = listState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()
            val gap = when {
                last == null -> 0
                last.index != info.totalItemsCount - 1 -> Int.MAX_VALUE
                else -> last.offset + last.size + info.afterContentPadding - info.viewportEndOffset
            }
            ChatLayout(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset,
                listState.isScrollInProgress, info.totalItemsCount, info.viewportEndOffset,
                last?.index ?: -1, last?.size ?: 0, gap)
        }.collect { now ->
            val prev = previous
            previous = now
            if (now.last < 0 || programmaticScrolling) return@collect
            // Accessibility scroll-to-index can start and finish in the same frame.
            val movedUp = prev != null && now.count == prev.count && now.viewport == prev.viewport &&
                (now.last < prev.last || (now.last == prev.last && now.height == prev.height)) &&
                (now.index < prev.index || (now.index == prev.index && now.offset < prev.offset))
            if (now.scrolling || prev?.scrolling == true || movedUp) {
                allowBackfill = true
                followBottom = now.gap <= 2
            }
            if (followBottom && !now.scrolling && now.gap > 1) {
                if (now.last != now.count - 1) {
                    listState.requestScrollToItem(now.count - 1, CHAT_END_OFFSET)
                } else {
                    listState.scrollBy(now.gap.toFloat())
                }
            }
        }
    }

    // 只有自己在页面内提交输入才会中断正在进行的上翻。
    var previousSignal by remember(listState) { mutableIntStateOf(scrollToBottomSignal) }
    LaunchedEffect(listState, scrollToBottomSignal) {
        if (previousSignal == scrollToBottomSignal) return@LaunchedEffect
        previousSignal = scrollToBottomSignal
        if (!followBottom && totalItems > 0) {
            programmaticScrollJob?.cancel()
            followBottom = true
            listState.requestScrollToItem(totalItems - 1, CHAT_END_OFFSET)
        }
    }

    ChatHistoryScroll(
        listState, chatItems, totalItems, record?.seq,
        reading = allowBackfill && !programmaticScrolling && !followBottom,
        loading = loadingOlder, onLoadOlder = onLoadOlder,
    )

    var highlightedMediaId by remember(listState) { mutableStateOf<String?>(null) }
    var highlightedTurnKey by remember(listState) { mutableStateOf<String?>(null) }
    var jumpToQuotedTurnSeq by remember { mutableIntStateOf(0) }
    var jumpToQuotedTurnRequest by remember(listState) { mutableStateOf<Pair<Int, String>?>(null) }
    var mediaLinkJumpMediaId by remember(listState) { mutableStateOf<String?>(null) }

    var pendingQuote by remember(listState) { mutableStateOf<Pair<String, ParsedQuotedPrompt>?>(null) }
    var fallbackQuote by remember(listState) { mutableStateOf<ParsedQuotedPrompt?>(null) }
    val latestItems by rememberUpdatedState(chatItems)
    LaunchedEffect(pendingQuote) {
        val (key, quote) = pendingQuote ?: return@LaunchedEffect
        val source = kotlinx.coroutines.withTimeoutOrNull(2_000L) {
            snapshotFlow { latestItems }.first { items ->
                val i = items.indexOfFirst { it.key == key }
                findQuotedSourceIndex(items, i, quote) != null
            }
        }
        if (source == null) fallbackQuote = quote else {
            val i = source.indexOfFirst { it.key == key }
            findQuotedSourceIndex(source, i, quote)?.let {
                jumpToQuotedTurnRequest = ++jumpToQuotedTurnSeq to source[it].key
            }
        }
        pendingQuote = null
    }
    fallbackQuote?.let { QuotePreviewDialog(it.author, it.excerpt) { fallbackQuote = null } }

    LaunchedEffect(jumpToAttachmentRequest) {
        val req = jumpToAttachmentRequest ?: return@LaunchedEffect
        val (_, turnIndex, mediaId) = req
        if (turns.isEmpty()) return@LaunchedEffect
        followBottom = false
        val turn = turns.getOrNull(turnIndex.coerceIn(0, turns.lastIndex)) ?: return@LaunchedEffect
        val targetIndex = chatItems.indexOfFirst { it.key == turn.key }.takeIf { it >= 0 }
            ?: turnIndex.coerceIn(0, chatItems.lastIndex)
        listState.animateScrollToItem(targetIndex)
        if (mediaId.isNotBlank()) {
            highlightedMediaId = mediaId
            delay(2_000L)
            if (highlightedMediaId == mediaId) {
                highlightedMediaId = null
            }
        }
    }

    LaunchedEffect(mediaLinkJumpMediaId) {
        val mediaId = mediaLinkJumpMediaId ?: return@LaunchedEffect
        val targetIndex = chatItems.indexOfFirst { item ->
            item is ChatItem.Turn && turnMediaIds(item.turn).contains(mediaId)
        }
        if (targetIndex >= 0) {
            followBottom = false
            listState.animateScrollToItem(targetIndex)
            highlightedMediaId = mediaId
            delay(2_000L)
            if (highlightedMediaId == mediaId) {
                highlightedMediaId = null
            }
        }
        mediaLinkJumpMediaId = null
    }

    val linkContext = LocalContext.current
    val outerLinkHandler = LocalMarkdownLinkHandler.current ?: DefaultMarkdownLinkHandler
    val turnLinkClick: (String) -> Unit = remember(outerLinkHandler, listState) {
        { url ->
            if (url.startsWith("docklet-media://")) {
                mediaLinkJumpMediaId = url.removePrefix("docklet-media://").substringBefore('/').trim()
            } else {
                outerLinkHandler.open(linkContext, url)
            }
        }
    }
    // Progress updates change the byte count, not the source of the download.
    val downloadsByTurnKey = rememberTurnDownloads(chatItems, fileDownloads, workspaceCwd)

    LaunchedEffect(searchTarget) {
        if (searchTarget != null) jumpToQuotedTurnRequest = ++jumpToQuotedTurnSeq to searchTarget
    }

    LaunchedEffect(jumpToQuotedTurnRequest) {
        val (_, targetKey) = jumpToQuotedTurnRequest ?: return@LaunchedEffect
        val targetIndex = chatItems.indexOfFirst { it.key == targetKey }
        if (targetIndex < 0) return@LaunchedEffect
        followBottom = false
        programmaticScrolling = true
        try {
            listState.animateScrollToItem(targetIndex)
        } finally {
            programmaticScrolling = false
        }
        highlightedTurnKey = targetKey
        delay(1_400L)
        if (highlightedTurnKey == targetKey) {
            highlightedTurnKey = null
        }
    }

    var bubbleMenuText by remember { mutableStateOf<Pair<String, String?>?>(null) }
    val workLogs = remember(listState) { mutableStateMapOf<String, WorkLogDisclosure>() }
    var assistantMenuTarget by remember { mutableStateOf<AssistantTurnMenuTarget?>(null) }
    val anyAssistantHasWorkLog = remember(turns, mergeStreamingIntoLastTurn, resolvedDraft.thinking) {
        turns.any { t ->
            t is ChatTurn.Assistant && (
                t.timeline.isNotEmpty() ||
                    t.thinkingBlocks.isNotEmpty() ||
                    t.activities.isNotEmpty()
                )
        } || (mergeStreamingIntoLastTurn && resolvedDraft.thinking.isNotBlank())
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        // Account for both list insets and the actual space left by the IME/composer.
        val formHeight = (maxHeight - 28.dp).coerceAtLeast(196.dp)
        CompositionLocalProvider(LocalReadingHistory provides !followBottom) {
            LazyColumn(
                state = listState,
                // 只预排相邻的一小段，翻回刚经过的消息时复用布局。
                cacheWindow = remember { LazyLayoutCacheWindow(aheadFraction = 0.75f, behindFraction = 0.25f) },
                modifier = Modifier.fillMaxSize().testTag("chat_list"),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp),
            ) {
                itemsIndexed(
                    chatItems,
                    key = { _, item -> item.key },
                    contentType = { _, item -> item.contentType },
                ) { itemIndex, item ->
                    if (itemIndex > 0) Spacer(Modifier.height(22.dp))
                    if (item === ChatItem.Live) {
                        if (showStandaloneStreaming) {
                            TraceOutputFrame(resolvedDraft)
                            StreamingAssistantTurn(
                                tool = tool, activeDraft = resolvedDraft, onCopyText = onCopyText,
                                mirrorHeader = item.key == mirroredReply,
                            )
                        } else {
                            AwaitingModelLine(startedMs = turnStartedMs ?: 0L, status = resolvedDraft.status)
                        }
                        return@itemsIndexed
                    }
                    val isTurnHighlighted = highlightedTurnKey == item.key || searchTarget == item.key
                    val highlightColor by animateColorAsState(
                        targetValue = if (isTurnHighlighted) {
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                        } else {
                            Color.Transparent
                        },
                        animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing),
                        label = "quotedTurnHighlight",
                    )
                    val jumpToQuote: (ParsedQuotedPrompt) -> Boolean = { quote ->
                        val sourceIndex = findQuotedSourceIndex(chatItems, itemIndex, quote)
                        if (sourceIndex != null) {
                            jumpToQuotedTurnSeq++
                            jumpToQuotedTurnRequest = jumpToQuotedTurnSeq to chatItems[sourceIndex].key
                            true
                        } else if (onExpandTranscript()) {
                            pendingQuote = item.key to quote
                            true
                        } else {
                            false
                        }
                    }
                    // Only locally sent prompts enter. Never animate a history page or a draft revision.
                    val arrival = remember(item.key) {
                        if (item is ChatItem.Optimistic && followBottom &&
                            System.currentTimeMillis() - item.message.createdMs in 0L..300L
                        ) Animatable(0f) else null
                    }
                    if (arrival != null) LaunchedEffect(arrival) { arrival.animateTo(1f, tween(150)) }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(if (arrival == null) Modifier else Modifier.graphicsLayer {
                                alpha = arrival.value
                                translationY = (1f - arrival.value) * 6.dp.toPx()
                            })
                            .then(
                                if (highlightColor.alpha > 0f) {
                                    Modifier.background(highlightColor, RoundedCornerShape(18.dp))
                                } else {
                                    Modifier
                                },
                            ),
                    ) {
                        val previous = chatItems.getOrNull(itemIndex - 1)
                        val previousMs = (if (previous === ChatItem.Live) chatItems.getOrNull(itemIndex - 2) else previous)
                            ?.timeMs(messages, end = true)
                        val currentMs = item.timeMs(messages, end = false)
                        val zone = ZoneId.systemDefault()
                        val today = LocalDate.now(zone)
                        val label = remember(previousMs, currentMs, zone, today) {
                            chatTimeLabel(previousMs, currentMs, zone, today)
                        }
                        if (label != null) {
                            Text(
                                label,
                                modifier = Modifier.align(Alignment.CenterHorizontally).padding(bottom = 14.dp),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        when (item) {
                            is ChatItem.Turn -> {
                                val turn = item.turn
                                val isLastTurn = turn === turns.lastOrNull()
                                when (turn) {
                                    is ChatTurn.User -> {
                                        if (turn.groupInput != null) {
                                            GroupTaskPrompt(turn.groupInput) { text, thumb -> bubbleMenuText = text to thumb }
                                        }
                                        if (turn.groupInput == null || turn.mediaParts.isNotEmpty()) UserPromptTurn(
                                            parts = if (turn.groupInput == null) turn.textParts + turn.mediaParts else turn.mediaParts,
                                            mediaDownloads = mediaDownloads,
                                            onDismissMediaDownloadError = onDismissMediaDownloadError,
                                            onMediaSavedToPublic = onMediaSavedToPublic,
                                            highlightedMediaId = highlightedMediaId,
                                            onLongPressText = { text, thumb -> bubbleMenuText = text to thumb },
                                            onJumpToQuote = jumpToQuote,
                                            onAutoFetchMedia = onAutoFetchMedia,
                                            onOpenImage = onOpenImage,
                                            onOpenVideo = onOpenVideo,
                                            onOpenFile = onOpenFile,
                                            onCancelFileDownload = onCancelFileDownload,
                                        )
                                    }
                                    is ChatTurn.Assistant -> {
                                        val attachLiveFlows = mergeStreamingIntoLastTurn && isLastTurn
                                        if (attachLiveFlows) TraceOutputFrame(resolvedDraft)
                                        ModernAssistantTurn(
                                            tool = tool,
                                            turn = turn,
                                            mirrorHeader = turn.key == mirroredReply,
                                            liveDraft = if (attachLiveFlows) resolvedDraft else null,
                                            lastEventMs = if (attachLiveFlows && lastEventMsFlow == null) lastEventMs else 0L,
                                            lastEventMsFlow = if (attachLiveFlows) lastEventMsFlow else null,
                                            disclosure = workLogs[turn.key] ?: WorkLogDisclosure(),
                                            onDisclosureChange = { value ->
                                                if (value == WorkLogDisclosure()) workLogs.remove(turn.key)
                                                else workLogs[turn.key] = value
                                            },
                                            onLongPressTurn = { target -> assistantMenuTarget = target },
                                            mediaDownloads = mediaDownloads,
                                            onDismissMediaDownloadError = onDismissMediaDownloadError,
                                            onMediaSavedToPublic = onMediaSavedToPublic,
                                            workspaceCwd = workspaceCwd,
                                            onLinkClick = turnLinkClick,
                                            highlightedMediaId = highlightedMediaId,
                                            onCopyText = onCopyText,
                                            onQuote = if (canReply) onQuoteMessage else null,
                                            onAutoFetchMedia = onAutoFetchMedia,
                                            onOpenImage = onOpenImage,
                                            onOpenVideo = onOpenVideo,
                                            onOpenFile = onOpenFile,
                                            onCancelFileDownload = onCancelFileDownload,
                                            onSelectQuestionOption = onSelectQuestionOption,
                                            answeredByDock = answeredByDock,
                                        )
                                    }
                                    is ChatTurn.SystemEvent -> SystemEventDividerRow(turn, showCompactionProgress)
                                }
                            }
                            ChatItem.Live -> Unit
                            is ChatItem.Optimistic -> {
                                UserPromptTurn(
                                    parts = listOf(UiPart.Text(item.message.text)),
                                    mediaDownloads = mediaDownloads,
                                    onDismissMediaDownloadError = onDismissMediaDownloadError,
                                    onMediaSavedToPublic = onMediaSavedToPublic,
                                    onLongPressText = { text, thumb -> bubbleMenuText = text to thumb },
                                    onJumpToQuote = jumpToQuote,
                                    onAutoFetchMedia = onAutoFetchMedia,
                                    onOpenImage = onOpenImage,
                                    onOpenVideo = onOpenVideo,
                                    onOpenFile = onOpenFile,
                                    onCancelFileDownload = onCancelFileDownload,
                                )
                                if (item.message.queued) {
                                    Text(
                                        tr(R.string.docklet_queued),
                                        modifier = Modifier.align(Alignment.End).padding(top = 4.dp),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                        DownloadProgressUnderTurn(
                            downloads = downloadsByTurnKey[item.key].orEmpty(),
                            onCancel = onCancelWorkspaceDownload,
                        )
                    }
                }
                if (pendingForm != null) {
                    item(key = "pending-form", contentType = "pending-form") {
                        if (chatItems.isNotEmpty()) Spacer(Modifier.height(22.dp))
                        pendingForm(Modifier.heightIn(max = formHeight))
                    }
                }
                item(key = "chat-end", contentType = "chat-end") { Spacer(Modifier.height(14.dp)) }
            }
        }

        if (headerOverlay != null) {
            Box(Modifier.align(Alignment.TopCenter)) { headerOverlay() }
        }
        // 压缩提示固定浮在输入框正上方，不顶动消息列表、不挤占输入栏，翻看历史时自动隐藏让位。
        if (contextHint != null && followBottom && !programmaticScrolling) {
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                contextHint()
            }
        }
        AnimatedVisibility(
            visible = showJumpToBottom && totalItems > 0,
            enter = fadeIn(tween(150)) + scaleIn(initialScale = 0.85f, animationSpec = tween(180)),
            exit = fadeOut(tween(160)) + scaleOut(targetScale = 0.85f, animationSpec = tween(160)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(12.dp),
        ) {
            ScrollToBottomButton(
                hasLiveActivity = liveStreaming,
                onClick = {
                    programmaticScrollJob?.cancel()
                    followBottom = true
                    programmaticScrollJob = scope.launch {
                        programmaticScrolling = true
                        try {
                            smoothScrollToListEnd(listState, totalItems - 1)
                            withFrameNanos {}
                        } finally {
                            programmaticScrolling = false
                        }
                    }
                },
            )
        }
    }

    bubbleMenuText?.let { (targetText, targetThumb) ->
        val actions = buildList<Triple<ImageVector, String, () -> Unit>> {
            add(Triple(ActionIcons.Copy, tr(R.string.docklet_copy_message)) {
                bubbleMenuText = null
                onCopyText(targetText, tr(R.string.docklet_message))
            })
            if (!canReply) return@buildList
            add(Triple(ActionIcons.Quote, tr(R.string.docklet_quote_reply)) {
                bubbleMenuText = null
                onQuoteMessage(tr(R.string.docklet_you_author), summarizeExcerpt(targetText), targetThumb)
            })
            add(Triple(Icons.Rounded.Edit, tr(R.string.docklet_edit_in_input)) {
                bubbleMenuText = null
                onReeditMessage(targetText)
            })
            add(Triple(ActionIcons.Aside, tr(R.string.docklet_aside_follow_up)) {
                bubbleMenuText = null
                onBtwQuoteMessage(tr(R.string.docklet_you_author), summarizeExcerpt(targetText), targetThumb)
            })
        }
        ChatTurnActionSheet(
            headerText = summarizeExcerpt(targetText),
            actions = actions,
            onDismiss = { bubbleMenuText = null },
        )
    }

    assistantMenuTarget?.let { target ->
        val actions = buildList<Triple<ImageVector, String, () -> Unit>> {
            if (target.hasWorkLog) {
                if (!target.workLogExpanded || target.chainCollapsed) {
                    add(
                        Triple(Icons.Rounded.UnfoldMore, tr(R.string.docklet_expand_current_call_chain)) {
                            assistantMenuTarget = null
                            val turn = turns.firstOrNull { it.key == target.turnKey } as? ChatTurn.Assistant
                            val ids = turn?.activities?.mapTo(mutableSetOf()) { it.callId }.orEmpty()
                            workLogs[target.turnKey] = WorkLogDisclosure(openCalls = ids)
                        },
                    )
                }
                if (target.workLogExpanded || !target.chainCollapsed) {
                    add(
                        Triple(Icons.Rounded.UnfoldLess, tr(R.string.docklet_collapse_current_call_chain)) {
                            assistantMenuTarget = null
                            workLogs[target.turnKey] = WorkLogDisclosure(collapsed = true)
                        },
                    )
                }
            }
            if (anyAssistantHasWorkLog) {
                add(
                    Triple(Icons.Rounded.ExpandLess, tr(R.string.docklet_collapse_all_call_chains)) {
                        assistantMenuTarget = null
                        turns.filterIsInstance<ChatTurn.Assistant>().forEach { t ->
                            workLogs[t.key] = WorkLogDisclosure(collapsed = true)
                        }
                    },
                )
            }
            if (target.plainText.isNotBlank()) {
                add(
                    Triple(ActionIcons.Copy, tr(R.string.docklet_copy_response)) {
                        assistantMenuTarget = null
                        onCopyText(target.plainText, tr(R.string.docklet_response))
                    },
                )
                if (!canReply) return@buildList
                add(
                    Triple(ActionIcons.Quote, tr(R.string.docklet_quote_reply)) {
                        assistantMenuTarget = null
                        onQuoteMessage(target.authorLabel, summarizeExcerpt(target.plainText), target.mediaThumbnailB64)
                    },
                )
                add(
                    Triple(ActionIcons.Aside, tr(R.string.docklet_aside_follow_up)) {
                        assistantMenuTarget = null
                        onBtwQuoteMessage(target.authorLabel, summarizeExcerpt(target.plainText), target.mediaThumbnailB64)
                    },
                )
            }
        }
        if (actions.isNotEmpty()) {
            val previewHeader = if (target.plainText.isNotBlank()) {
                "${target.authorLabel} · ${summarizeExcerpt(target.plainText)}"
            } else {
                target.authorLabel
            }
            ChatTurnActionSheet(
                headerText = previewHeader,
                actions = actions,
                onDismiss = { assistantMenuTarget = null },
            )
        }
    }
}
