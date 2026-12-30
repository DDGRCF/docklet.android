package dev.ddgrcf.docklet.ui

import dev.ddgrcf.docklet.R
import dev.ddgrcf.docklet.i18n.tr
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import dev.ddgrcf.docklet.util.ChatTrace
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.ddgrcf.docklet.data.UiPart
import dev.ddgrcf.docklet.ui.theme.DockletThemeExtras
import dev.ddgrcf.docklet.vm.StreamingMessageState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow

@Composable
private fun ReplyAvatar(tool: String, mirrorHeader: Boolean) {
    SessionAvatar(
        tool = tool,
        slot = if (mirrorHeader) SessionAvatarSlot.REPLY_LIVE else SessionAvatarSlot.REPLY_STILL,
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ModernAssistantTurn(
    tool: String,
    turn: ChatTurn.Assistant,
    mirrorHeader: Boolean,
    liveDraft: StreamingMessageState? = null,
    lastEventMs: Long = 0L,
    lastEventMsFlow: StateFlow<Long>? = null,
    disclosure: WorkLogDisclosure,
    onDisclosureChange: (WorkLogDisclosure) -> Unit,
    onLongPressTurn: (AssistantTurnMenuTarget) -> Unit = {},
    mediaDownloads: MediaDownloadsUi = MediaDownloadsUi(),
    onDismissMediaDownloadError: (String) -> Unit = {},
    onMediaSavedToPublic: (String, String, String) -> Unit = { _, _, _ -> },
    workspaceCwd: String = "",
    onLinkClick: ((String) -> Unit)? = null,
    highlightedMediaId: String? = null,
    onCopyText: (String, String) -> Unit,
    onQuote: ((String, String, String?) -> Unit)?,
    onAutoFetchMedia: (UiPart.Media) -> Unit,
    onOpenImage: (UiPart.Media) -> Unit,
    onOpenVideo: (UiPart.Media) -> Unit,
    onOpenFile: (UiPart.Media) -> Unit = {},
    onCancelFileDownload: (String) -> Unit = {},
    onSelectQuestionOption: ((optionIndex: Int, optionLabel: String, isSingleSelect: Boolean) -> Unit)? = null,
    answeredByDock: Boolean = false,
) {
    val activeDraft = liveDraft
    val effectiveLastEventMs = lastEventMsFlow?.collectAsStateWithLifecycle()?.value ?: lastEventMs
    val haptic = LocalHapticFeedback.current
    val plainText = remember(turn.textBlocks) { turn.textBlocks.joinToString("\n\n") }
    val authorLabel = turn.model?.takeIf { it.isNotBlank() }
        ?: activeDraft?.model?.takeIf { it.isNotBlank() }
        ?: ToolVisuals.label(tool)
    val liveText = remember(activeDraft?.text, turn.questions) {
        val text = sanitizeStreamingDraftText(activeDraft?.text.orEmpty())
        if (turn.questions.isEmpty()) text else stripQuestionEcho(text, turn.questions)
    }
    // Prose now lives inside `timeline` (TurnWorkStep.Prose), so the work-log card no longer
    // needs to be told about it separately — see ChatTurnTranslator.flushAssistant.
    val steps = remember(turn.timeline, turn.questions, tool, onSelectQuestionOption == null) {
        val timeline = if (turn.questions.isNotEmpty() && turn.timeline.none { it is TurnWorkStep.Question }) {
            turn.timeline + turn.questions.map { TurnWorkStep.Question(it) }
        } else turn.timeline
        if (onSelectQuestionOption == null && (tool.equals("pi", true) || tool.equals("omp", true))) {
            withoutPiQuestionEchoes(timeline)
        } else timeline
    }
    val hasVisibleQuestions = turn.questions.any { it.answered || !answeredByDock }
    val hasTimelineMedia = turn.timeline.any { it is TurnWorkStep.Media }
    val hasWorkLog = turn.timeline.any { it !is TurnWorkStep.Prose && it !is TurnWorkStep.Question } ||
        hasVisibleQuestions ||
        turn.thinkingBlocks.isNotEmpty() ||
        turn.activities.isNotEmpty() ||
        !activeDraft?.thinking.isNullOrBlank()
    val triggerLongPress: () -> Unit = {
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        onLongPressTurn(
            AssistantTurnMenuTarget(
                turnKey = turn.key,
                authorLabel = authorLabel,
                plainText = plainText,
                hasWorkLog = hasWorkLog,
                workLogExpanded = disclosure.openCalls.isNotEmpty(),
                chainCollapsed = disclosure.collapsed,
                mediaThumbnailB64 = turn.mediaParts.firstOrNull { !it.thumbnailB64.isNullOrBlank() }?.thumbnailB64,
            ),
        )
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        ConversationAuthor(
            name = authorLabel,
            avatar = { ReplyAvatar(tool, mirrorHeader) },
            modifier = Modifier.fillMaxWidth()
                .combinedClickable(onClick = {}, onLongClick = triggerLongPress),
        ) {
            // 工具和思考记录在各自的进度行显示转圈，长回复滑到底部也能看见。
            if (activeDraft?.active == true && !hasWorkLog) AssistantHeaderProgress()
        }

        if (hasWorkLog) {
            AssistantTimeline(
                steps = steps,
                liveDraft = activeDraft,
                lastEventMs = effectiveLastEventMs,
                disclosure = disclosure,
                onDisclosureChange = onDisclosureChange,
                onCopyText = onCopyText,
                onLongPress = { expanded, collapsed ->
                    // Report live expansion and collapse state so the menu offers matching actions.
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLongPressTurn(
                        AssistantTurnMenuTarget(
                            turnKey = turn.key,
                            authorLabel = authorLabel,
                            plainText = plainText,
                            hasWorkLog = hasWorkLog,
                            workLogExpanded = expanded,
                            chainCollapsed = collapsed,
                            mediaThumbnailB64 = turn.mediaParts.firstOrNull { !it.thumbnailB64.isNullOrBlank() }?.thumbnailB64,
                        ),
                    )
                },
                answeredByDock = answeredByDock,
                renderUnansweredQuestion = if (onSelectQuestionOption == null) null else { prompt ->
                    InteractiveQuestionCard(
                        prompt = prompt,
                        canSelect = true,
                        onSelectOption = { idx, opt ->
                            onSelectQuestionOption(idx, opt.label, turn.questions.size == 1 && !prompt.multiSelect)
                        },
                    )
                },
                renderMedia = { media ->
                    val isHighlighted = highlightedMediaId != null && highlightedMediaId == media.mediaId
                    val highlightColor by animateColorAsState(
                        targetValue = if (isHighlighted) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else Color.Transparent,
                        label = "media-highlight",
                    )
                    Box(
                        modifier = Modifier.background(highlightColor, RoundedCornerShape(14.dp)),
                    ) {
                        MediaPartCard(
                            media = media,
                            resolvedPath = mediaDownloads.paths[media.mediaId],
                            downloadProgress = mediaDownloads.progress[media.mediaId],
                            downloadError = mediaDownloads.errors[media.mediaId],
                            downloadSpeed = mediaDownloads.bytesPerSecond[media.mediaId] ?: 0L,
                            onDismissDownloadError = { onDismissMediaDownloadError(media.mediaId) },
                            onMediaSaved = onMediaSavedToPublic,
                            onAutoFetch = { onAutoFetchMedia(media) },
                            onOpenImage = { onOpenImage(media) },
                            onOpenVideo = { onOpenVideo(media) },
                            onOpenFile = { onOpenFile(media) },
                            onCancelFileDownload = { onCancelFileDownload(media.mediaId) },
                        )
                    }
                },
            )
        }

        if (!hasWorkLog && turn.textBlocks.isNotEmpty()) {
            // A plain answer with no tool activity: one Markdown pass over the whole reply so a
            // code fence split across text parts cannot break in half.
            val mergedMd = remember(turn.textBlocks) { turn.textBlocks.joinToString("\n\n") }
            val btwAside = remember(mergedMd) { parseBtwAsideMessage(mergedMd) }
            if (btwAside != null) {
                BtwAsideCard(
                    question = btwAside.first,
                    answer = btwAside.second,
                    onCopyCode = { code -> onCopyText(code, tr(R.string.docklet_code)) },
                )
            } else {
                MarkdownContent(
                    md = mergedMd,
                    htmlSession = LocalHtmlSession.current,
                    textColor = MaterialTheme.colorScheme.onBackground,
                    onCopyCode = { code -> onCopyText(code, tr(R.string.docklet_code)) },
                    workspaceCwd = workspaceCwd,
                    onLinkClick = onLinkClick,
                )
            }
        }

        if (activeDraft != null && activeDraft.active && liveText.isNotBlank() && liveText != plainText) {
            val renderedMd = remember(liveText) { streamingMarkdown(liveText) }
            MarkdownContent(
                md = renderedMd,
                streaming = activeDraft.active,
                htmlSession = LocalHtmlSession.current,
                textColor = MaterialTheme.colorScheme.onBackground,
                onCopyCode = { code -> onCopyText(code, tr(R.string.docklet_code)) },
                workspaceCwd = workspaceCwd,
                onLinkClick = onLinkClick,
            )
        }

        if (!hasTimelineMedia) {
            turn.mediaParts.forEach { media ->
                val isHighlighted = highlightedMediaId != null && highlightedMediaId == media.mediaId
                val highlightColor by animateColorAsState(
                    targetValue = if (isHighlighted) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else Color.Transparent,
                    label = "media-highlight",
                )
                Box(
                    modifier = Modifier.background(highlightColor, RoundedCornerShape(14.dp)),
                ) {
                    MediaPartCard(
                        media = media,
                        resolvedPath = mediaDownloads.paths[media.mediaId],
                        downloadProgress = mediaDownloads.progress[media.mediaId],
                        downloadError = mediaDownloads.errors[media.mediaId],
                        downloadSpeed = mediaDownloads.bytesPerSecond[media.mediaId] ?: 0L,
                        onDismissDownloadError = { onDismissMediaDownloadError(media.mediaId) },
                        onMediaSaved = onMediaSavedToPublic,
                        onAutoFetch = { onAutoFetchMedia(media) },
                        onOpenImage = { onOpenImage(media) },
                        onOpenVideo = { onOpenVideo(media) },
                        onOpenFile = { onOpenFile(media) },
                        onCancelFileDownload = { onCancelFileDownload(media.mediaId) },
                    )
                }
            }
        }

        if (liveDraft == null && plainText.isNotBlank()) {
            MessageActionRow(
                shareText = plainText,
                copyContentDescription = tr(R.string.docklet_copy_response),
                quoteContentDescription = tr(R.string.docklet_quote_reply),
                onCopy = { onCopyText(plainText, tr(R.string.docklet_response)) },
                onQuote = onQuote?.let { quote ->
                    { quote(authorLabel, summarizeExcerpt(plainText), turn.mediaParts.firstOrNull { !it.thumbnailB64.isNullOrBlank() }?.thumbnailB64) }
                },
            )
        }
    }
}

private const val STALL_NOTICE_MS = 75_000L

/**
 * One quiet line for the gap between "send accepted" and "the model produced something".
 *
 * Deliberately not a bubble and not a header: it has no model name and no spinner, because the
 * empty header it replaces was indistinguishable from a hung turn. Past [STALL_NOTICE_MS] it turns
 * into a warning so a genuinely stuck backend is visible.
 */
@Composable
internal fun AwaitingModelLine(startedMs: Long, status: String = "") {
    val anchorMs = remember { if (startedMs > 0L) startedMs else System.currentTimeMillis() }
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            nowMs = System.currentTimeMillis()
            delay(500L)
        }
    }
    val elapsed = (nowMs - anchorMs).coerceAtLeast(0L)
    val stalled = elapsed > STALL_NOTICE_MS
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("awaiting_model_line"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = when {
                stalled -> tr(R.string.docklet_the_model_is_responding_slowly_still)
                status.isNotBlank() -> status
                else -> tr(R.string.docklet_connecting_to_model)
            },
            style = MaterialTheme.typography.labelMedium,
            color = if (stalled) DockletThemeExtras.colors.warning else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
        if (elapsed >= 1000L) {
            Text(
                text = "· ${formatPulseDuration(elapsed)}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun AssistantHeaderProgress() {
    CircularProgressIndicator(
        modifier = Modifier.size(14.dp).testTag("assistant_header_progress"),
        strokeWidth = 1.8.dp,
        color = MaterialTheme.colorScheme.primary,
    )
}

@Composable
internal fun StreamingAssistantTurn(
    tool: String,
    activeDraft: StreamingMessageState,
    onCopyText: (String, String) -> Unit,
    mirrorHeader: Boolean,
) {
    val authorLabel = activeDraft.model?.takeIf { it.isNotBlank() }
        ?: LocalAgentIdentities.current?.getOrNull(LocalSessionAvatarKey.current, tool)?.name
        ?: ToolVisuals.label(tool)
    // Render live tokens directly and immediately with ZERO artificial typewriter delay.
    val visibleText = remember(activeDraft.text) { sanitizeStreamingDraftText(activeDraft.text) }
    val liveThinking = remember(activeDraft.thinking) { activeDraft.thinking.trim() }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("streaming_assistant_turn"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        ConversationAuthor(authorLabel, { ReplyAvatar(tool, mirrorHeader) }) {
            if (liveThinking.isBlank() || visibleText.isNotBlank()) AssistantHeaderProgress()
        }
        if (liveThinking.isNotBlank()) {
            LiveThinkingBlock(
                text = liveThinking,
                isStreaming = visibleText.isBlank(),
                modifier = Modifier.testTag("streaming_thinking_box"),
            )
        }
        if (visibleText.isNotBlank()) {
            val renderedMd = remember(visibleText, activeDraft.active) {
                val clean = visibleText.trimEnd('\n')
                if (activeDraft.active) streamingMarkdown(clean) else clean
            }
            MarkdownContent(
                md = renderedMd,
                streaming = activeDraft.active,
                htmlSession = LocalHtmlSession.current,
                textColor = MaterialTheme.colorScheme.onBackground,
                onCopyCode = { code -> onCopyText(code, tr(R.string.docklet_code)) },
            )
        }
    }
}

@Composable
private fun LiveThinkingBlock(
    text: String,
    isStreaming: Boolean,
    modifier: Modifier = Modifier,
) {
    val clean = remember(text) { text.trim() }
    if (clean.isEmpty()) return
    var showFull by remember(clean.length > 1200) { mutableStateOf(false) }
    val displayText = when {
        isStreaming -> if (clean.length > 1600) "…" + clean.takeLast(1600) else clean
        clean.length > 1200 && !showFull -> clean.take(1200) + "…"
        else -> clean
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .then(if (isStreaming) Modifier else Modifier.animateContentSize())
            .padding(vertical = 2.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (isStreaming) {
                CircularProgressIndicator(
                    modifier = Modifier.size(12.dp),
                    strokeWidth = 1.6.dp,
                    color = MaterialTheme.colorScheme.primary,
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.Psychology,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp),
                )
            }
            Text(
                text = if (isStreaming) tr(R.string.docklet_thinking) else tr(R.string.docklet_thinking_process),
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                color = if (isStreaming) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
                .then(
                    if (!isStreaming && clean.length > 1200) {
                        Modifier.clickable { showFull = !showFull }
                    } else {
                        Modifier
                    },
                )
                .padding(start = 6.dp, top = 2.dp, bottom = 2.dp),
        ) {
            Box(
                modifier = Modifier
                    .width(2.dp)
                    .fillMaxHeight()
                    .background(
                        if (isStreaming) MaterialTheme.colorScheme.primary.copy(alpha = 0.55f) else MaterialTheme.colorScheme.outlineVariant,
                        RoundedCornerShape(1.dp),
                    ),
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = displayText,
                style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
internal fun TraceOutputFrame(draft: StreamingMessageState) {
    val timing = draft.timing ?: return
    LaunchedEffect(timing) {
        androidx.compose.runtime.withFrameNanos {
            timing.frameDelay(android.os.SystemClock.elapsedRealtime())?.let { delay ->
                ChatTrace.i("output.frame", "waitMs=${timing.waitMs} frameMs=$delay totalMs=${timing.waitMs + delay}")
            }
        }
    }
}
