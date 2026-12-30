package dev.ddgrcf.docklet.ui

import dev.ddgrcf.docklet.R
import dev.ddgrcf.docklet.data.terminalReturn
import dev.ddgrcf.docklet.proto.v1.Backend
import dev.ddgrcf.docklet.data.WebPreviewTarget
import dev.ddgrcf.docklet.i18n.tr
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarResult
import android.app.Activity
import android.content.Intent
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import dev.ddgrcf.docklet.data.HandoverReceipt
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.ddgrcf.docklet.core.relay.ConnectionState
import dev.ddgrcf.docklet.core.store.HistoryEntity
import dev.ddgrcf.docklet.core.store.conversationName
import dev.ddgrcf.docklet.vm.NativeTerminalState
import dev.ddgrcf.docklet.vm.SessionViewMode
import dev.ddgrcf.docklet.vm.SessionViewModel
import dev.ddgrcf.docklet.vm.StreamingMessageState
import kotlinx.coroutines.delay
import java.io.File

@Composable
internal fun HandoverFeedback(host: SnackbarHostState, takeReceipt: () -> HandoverReceipt?) {
    var detail by remember(host) { mutableStateOf<String?>(null) }
    LaunchedEffect(host) {
        val receipt = takeReceipt() ?: return@LaunchedEffect
        val result = host.showSnackbar(
            message = receipt.message,
            actionLabel = if (receipt.prompt.isNotBlank()) tr(R.string.docklet_view) else null,
            duration = SnackbarDuration.Long,
        )
        if (result == SnackbarResult.ActionPerformed) detail = receipt.prompt
    }
    detail?.let { prompt ->
        AlertDialog(
            containerColor = MaterialTheme.colorScheme.surface,
            onDismissRequest = { detail = null },
            title = { Text(tr(R.string.docklet_actual_handoff_content)) },
            text = {
                SelectionContainer {
                    Text(prompt, Modifier.verticalScroll(rememberScrollState()))
                }
            },
            confirmButton = { TextButton(onClick = { detail = null }) { Text(tr(R.string.docklet_close)) } },
        )
    }
}

@Composable
fun SessionScreen(
    bridgeId: String,
    sid: String,
    tool: String,
    title: String,
    convId: String,
    structuredHistory: Boolean,
    vm: SessionViewModel,
    onBack: () -> Unit,
    onOpenSession: (sid: String, tool: String, title: String, convId: String, structured: Boolean) -> Unit = { _, _, _, _, _ -> },
    historyOnly: Boolean = false,
    historyResumable: Boolean = false,
    parentId: String = "",
    relation: String = "",
    onOpenOrigin: (HistoryEntity) -> Unit = {},
    pendingResume: Boolean = false,
    resumeCwd: String = "",
    initialTerminalMode: Boolean = false,
    onOpenSessionWithMode: ((sid: String, tool: String, title: String, convId: String, structured: Boolean, initialTerminalMode: Boolean) -> Unit)? = null,
) {
    val context = LocalContext.current
    val activity = context as? Activity
    LaunchedEffect(bridgeId, sid, convId) {
        if (convId.isNotBlank() && !convId.startsWith("_pending_")) {
            rememberHistoryVisit(context, bridgeId, tool, convId)
        }
        vm.attach(
            bridgeId = bridgeId,
            sid = sid,
            tool = tool,
            convId = convId,
            structuredHistory = structuredHistory,
            historyOnly = historyOnly,
            pendingResume = pendingResume,
            resumeCwd = resumeCwd,
            initialTerminalMode = initialTerminalMode,
        )
        if (historyOnly && historyResumable && relation != "subagent") {
            vm.resumeConversation(joinOnly = true) { id, cid -> onOpenSession(id, tool, title, cid, structuredHistory) }
        }
    }
    DisposableEffect(bridgeId, sid) {
        onDispose {
            if (activity?.isChangingConfigurations != true) {
                vm.detach(bridgeId, sid)
            }
        }
    }
    val sessionOwner = LocalLifecycleOwner.current
    DisposableEffect(sessionOwner, vm, bridgeId, sid) {
        var wasStopped = false
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> wasStopped = true
                Lifecycle.Event.ON_START -> {
                    if (wasStopped) vm.recoverForeground()
                    wasStopped = false
                }
                else -> Unit
            }
        }
        sessionOwner.lifecycle.addObserver(observer)
        onDispose { sessionOwner.lifecycle.removeObserver(observer) }
    }
    val nativeTitle by vm.nativeTitle.collectAsStateWithLifecycle()
    val activeConvId by vm.activeConvId.collectAsStateWithLifecycle()
    val avatarBridgeOnline by remember(vm, bridgeId) { vm.bridgeOnline(bridgeId) }
        .collectAsStateWithLifecycle(initialValue = false)
    val liveActivity by remember(vm, bridgeId, sid, tool, activeConvId, convId) {
        vm.liveActivity(bridgeId, sid, tool, activeConvId.ifBlank { convId })
    }.collectAsStateWithLifecycle(initialValue = null)
    val terminalFontId by vm.terminalFontId.collectAsStateWithLifecycle()
    val terminalFontSize by vm.terminalFontSize.collectAsStateWithLifecycle()
    val connState by vm.connectionState.collectAsStateWithLifecycle()
    val transcript by vm.transcript.collectAsStateWithLifecycle()
    val precomputedAttachments by vm.sessionAttachments.collectAsStateWithLifecycle()
    val isStreamingActive by vm.isStreamingActive.collectAsStateWithLifecycle()
    val screenLines by vm.screenLines.collectAsStateWithLifecycle()
    val pendingAttachments by vm.pendingAttachments.collectAsStateWithLifecycle()
    val sendingFiles by vm.sendingFiles.collectAsStateWithLifecycle()
    val sentAttachmentText by vm.sentAttachmentText.collectAsStateWithLifecycle()
    val fetchedMediaPaths by vm.fetchedMediaPaths.collectAsStateWithLifecycle()
    val loadingMediaIds by vm.loadingMediaIds.collectAsStateWithLifecycle()
    val mediaDownloadProgress by vm.mediaDownloadProgress.collectAsStateWithLifecycle()
    val mediaDownloadSpeed by vm.mediaDownloadSpeed.collectAsStateWithLifecycle()
    val mediaDownloadErrors by vm.mediaDownloadError.collectAsStateWithLifecycle()
    val mediaDownloads = remember(
        fetchedMediaPaths, loadingMediaIds, mediaDownloadProgress, mediaDownloadErrors, mediaDownloadSpeed,
    ) {
        MediaDownloadsUi(
            paths = fetchedMediaPaths,
            loading = loadingMediaIds,
            progress = mediaDownloadProgress,
            errors = mediaDownloadErrors,
            bytesPerSecond = mediaDownloadSpeed,
        )
    }
    val fileSuggestions by vm.fileSuggestions.collectAsStateWithLifecycle()
    val slashCommands by vm.slashCommands.collectAsStateWithLifecycle()
    val availableTools by vm.availableTools.collectAsStateWithLifecycle()
    val otherSessions by vm.otherSessions.collectAsStateWithLifecycle()
    val pendingAgentReferences by vm.pendingAgentReferences.collectAsStateWithLifecycle()
    val handoverBusy by vm.handoverBusy.collectAsStateWithLifecycle()
    val btwState by vm.btwState.collectAsStateWithLifecycle()
    val syncingHistory by vm.syncingHistory.collectAsStateWithLifecycle()
    val loadingOlder by vm.loadingOlder.collectAsStateWithLifecycle()
    val interactiveDialog by vm.interactiveDialog.collectAsStateWithLifecycle()
    val serverConfig by vm.sessionConfig.collectAsStateWithLifecycle()
    val quota = visibleQuota(serverConfig?.quota)
    val sessionConfig = serverConfig?.let { if (it.quota === quota) it else it.copy(quota = quota) }
    val agentDefault by vm.agentDefault.collectAsStateWithLifecycle()
    val changingAccess by vm.changingAccess.collectAsStateWithLifecycle()
    val maintenance by vm.maintenance.collectAsStateWithLifecycle()
    val agentDefaultBusy by vm.agentDefaultBusy.collectAsStateWithLifecycle()
    val pendingRuntimeRequests by vm.pendingRuntimeRequests.collectAsStateWithLifecycle()
    val recoveredAnswer by vm.recoveredAnswer.collectAsStateWithLifecycle()
    val answeredRuntimeRequestIds by vm.answeredRuntimeRequestIds.collectAsStateWithLifecycle()
    val sessionBackend by vm.sessionBackend.collectAsStateWithLifecycle()
    val isRpcSession = sessionBackend == Backend.BACKEND_RPC
    val historyRecord = if (historyOnly && convId.isNotBlank()) {
        remember(vm, bridgeId, tool, convId) { vm.historyEntry(bridgeId, tool, convId) }
            .collectAsStateWithLifecycle(initialValue = null).value
    } else null
    val parentConversation = activeConvId.ifBlank { convId }
    val taskHistory by remember(vm, bridgeId) { vm.taskHistory(bridgeId) }
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val currentRecord = if (historyOnly) historyRecord else remember(taskHistory, bridgeId, parentConversation, tool) {
        taskHistory.firstOrNull { it.bridgeId == bridgeId && it.tool == tool && it.convId == parentConversation }
    }
    val children = remember(taskHistory, parentConversation, tool) {
        taskHistory.filter { parentConversation.isNotBlank() && it.parentId == parentConversation &&
            it.tool == tool && it.relation == "subagent" }
    }
    val sourceId = historyRecord?.parentId ?: parentId
    val sourceKind = historyRecord?.relation ?: relation
    val canResume = !historyOnly || (sourceKind != "subagent" && (historyRecord?.resumable ?: historyResumable))
    val source = if (historyOnly && sourceId.isNotBlank() && sourceId != convId) {
        remember(vm, bridgeId, tool, sourceId) { vm.historyEntry(bridgeId, tool, sourceId) }
            .collectAsStateWithLifecycle(initialValue = null).value
    } else null
    val previewOwner by vm.previewOwner.collectAsStateWithLifecycle()
    val sessionClosed by vm.sessionClosed.collectAsStateWithLifecycle()
    val switchingMode by vm.switchingMode.collectAsStateWithLifecycle()
    val pendingTerminalSwitch by vm.pendingTerminalSwitch.collectAsStateWithLifecycle()
    val optimisticUserMessages by vm.optimisticUserMessages.collectAsStateWithLifecycle()
    val workspaceContext by vm.workspaceContext.collectAsStateWithLifecycle()
    val workspaceContextLoading by vm.workspaceContextLoading.collectAsStateWithLifecycle()
    val sessionConfigRefreshing by vm.sessionConfigRefreshing.collectAsStateWithLifecycle()
    val interruptingTurn by vm.interruptingTurn.collectAsStateWithLifecycle()
    val isCompacting by vm.isCompacting.collectAsStateWithLifecycle()
    val viewMode by vm.viewMode.collectAsStateWithLifecycle()
    val nativeTerminal = if (viewMode == SessionViewMode.TERMINAL) {
        vm.nativeTerminal.collectAsStateWithLifecycle().value
    } else NativeTerminalState()
    val fileBrowser by vm.fileBrowser.collectAsStateWithLifecycle()
    val fileViewer by vm.fileViewer.collectAsStateWithLifecycle()
    val downloadRows = vm.downloads.rows.collectAsStateWithLifecycle()
    val fileDownloads by remember(bridgeId, sid, vm, workspaceContext?.cwd) {
        androidx.compose.runtime.derivedStateOf { downloadRows.value.filter {
        it.request.path.isNotEmpty() && it.request.bridge == bridgeId && it.request.session == sid &&
            it.request.cwd == vm.fileBrowseCwd()
        }.asReversed().associate { it.request.path to it.progress } }
    }
    val sessionDownloads = remember(vm, bridgeId, sid) { SessionDownloads(vm.downloads, bridgeId, sid) }
    LaunchedEffect(sessionOwner, bridgeId, sid, connState, tool, sessionClosed, historyOnly, isRpcSession) {
        if (historyOnly || sessionClosed || sid.isBlank() || tool.lowercase() !in sessionQuotaTools ||
            connState != ConnectionState.CONNECTED || !isRpcSession) return@LaunchedEffect
        sessionOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            // Entry already requests config. Updated snapshots arrive via config_updated.
            delay(if (dev.ddgrcf.docklet.vm.shouldBackfillUsage(serverConfig)) 15_000L else 65_000L)
            while (true) {
                vm.refreshCurrentQuota()
                delay(65_000L)
            }
        }
    }
    val previewScope = rememberCoroutineScope()
    val notices = remember(bridgeId, sid) { SessionNotices(previewScope) }
    if (!historyOnly && !pendingResume) {
        HandoverFeedback(notices.host) { vm.takeHandoverReceipt(bridgeId, sid) }
    }
    var attachment by remember(bridgeId, sid) { mutableStateOf<AttachmentSource?>(null) }
    var openGeneration by remember(bridgeId, sid) { mutableIntStateOf(0) }
    fun openLocal(file: File, name: String = file.name, mime: String = "") {
        attachment = localAttachment(context, file, name, mime)
        if (attachment == null) vm.showToast(tr(R.string.docklet_file_unavailable_download_it_again))
    }
    fun openWorkspaceFile(path: String, fromLink: Boolean = false) {
        openGeneration++
        attachment = null
        vm.openFile(path, fromLink)
    }
    val workstationName by remember(vm, bridgeId) { vm.workstationName(bridgeId) }
        .collectAsStateWithLifecycle(initialValue = null)
    val station = workstationName ?: tr(R.string.docklet_workstation)
    var webTarget by remember(bridgeId, sid, convId) { mutableStateOf<WebPreviewTarget?>(null) }
    val markdownLinkHandler = remember(
        workspaceContext?.cwd, fileBrowser.rootCwd, resumeCwd, notices, sessionOwner, context, bridgeId, sid, convId, station,
    ) {
        MarkdownLinkHandler(
            workspaceCwd = workspaceContext?.cwd.orEmpty().ifBlank { fileBrowser.rootCwd }.ifBlank { resumeCwd },
            onOpenWorkspaceFile = { openWorkspaceFile(it, fromLink = true) },
            webPreview = WebPreviewLauncher(station) { webTarget = it },
            onNotice = notices.show,
        )
    }
    val turnStartedMs by vm.turnStartedMs.collectAsStateWithLifecycle()
    var preview by remember(bridgeId, sid) { mutableStateOf<DesktopLayout?>(null) }
    var installVideo by remember(bridgeId, sid) { mutableStateOf(false) }
    if (installVideo) VideoInstallDialog { installVideo = false }
    val toast by vm.toast.collectAsStateWithLifecycle()
    val snackbarAction by vm.snackbarAction.collectAsStateWithLifecycle()
    val agentIdentities = rememberAgentIdentities(bridgeId)
    val avatarSession = rememberAvatarSession(agentIdentities, tool, activeConvId.ifBlank { convId }, sid)
    val avatarController = remember(bridgeId, avatarSession) {
        AgentAvatarHub.controller(bridgeId, avatarSession, greet = false)
    }
    val chat: @Composable (Modifier) -> Unit = { canvas ->
        SessionContent(
            terminalFontId = terminalFontId,
            terminalFontSize = terminalFontSize,
            onTerminalFontSizeChange = vm::setTerminalFontSize,
            sessionId = sid,
            historyOnly = historyOnly,
            live = !historyOnly && !sessionClosed,
            onEnterActive = previewOwner?.takeIf { historyOnly }?.let { owner ->
                { onOpenSession(owner, tool, title, convId, structuredHistory) }
            },
            historyRelation = sourceKind,
            childTasks = children,
            onOpenTask = onOpenOrigin,
            onRefreshTasks = vm::refreshTaskHistory,
            onFork = if (tool == "codex" && sourceKind != "subagent" && parentConversation.isNotBlank() &&
                !parentConversation.startsWith("_pending_") && (isRpcSession || historyOnly && canResume)) {
                { vm.forkConversation(parentConversation, historyRecord?.cwd.orEmpty(), onOpenSession) }
            } else null,
            sourceTitle = source?.title ?: sourceId.take(12),
            onViewSource = source?.let { parent -> { onOpenOrigin(parent) } },
            onResumeConversation = if (canResume && (sessionClosed || historyOnly) && activeConvId.isNotBlank() && !activeConvId.startsWith("_pending_")) {
                { vm.resumeConversation { id, cid -> onOpenSession(id, tool, title, cid, structuredHistory) } }
            } else null,
            title = if (currentRecord != null) conversationTitle(nativeTitle, currentRecord, sid)
                else nativeTitle.conversationName(tool, "", sid, parentConversation)
                    ?: title.conversationName(tool, "", sid, parentConversation)
                    ?: ToolVisuals.label(tool),
            tool = tool,
            convId = convId,
            structuredHistory = structuredHistory,
            isRpcSession = isRpcSession,
            switchingMode = switchingMode,
            connectionState = connState,
            liveActivity = liveActivity,
            avatarBridgeOnline = avatarBridgeOnline,
            messages = transcript.messages,
            precomputedTurns = transcript.turns,
            precomputedAttachments = precomputedAttachments,
            syncingHistory = syncingHistory,
            transcriptLoadState = transcript.loadState,
            loadingOlder = loadingOlder,
            onLoadOlder = vm::loadOlderMessages,
            onExpandTranscript = vm::expandTranscript,
            streamingDraft = if (isStreamingActive) StreamingMessageState(active = true) else StreamingMessageState(),
            streamingDraftFlow = vm.streamingDraft,
            lastEventMsFlow = vm.lastEventMs,
            interactiveDialog = interactiveDialog,
            sessionConfig = sessionConfig,
            agentDefault = agentDefault,
            agentDefaultBusy = agentDefaultBusy,
            maintenance = maintenance,
            onCheckVersion = vm::checkAgentVersion,
            onRestartAgent = vm::restartAgent,
            pendingRuntimeRequests = pendingRuntimeRequests,
            recoveredAnswer = recoveredAnswer,
            onConsumeRecoveredAnswer = vm::consumeRecoveredAnswer,
            answeredRuntimeRequestIds = answeredRuntimeRequestIds,
            optimisticUserMessages = optimisticUserMessages,
            workspaceContext = workspaceContext,
            workspaceContextLoading = workspaceContextLoading,
            sessionConfigRefreshing = sessionConfigRefreshing,
            interruptingTurn = interruptingTurn,
            isCompacting = isCompacting,
            viewMode = viewMode,
            onSetViewMode = vm::setViewMode,
            terminal = SessionTerminalUi(
                switchPending = pendingTerminalSwitch,
                cancelSwitch = vm::cancelPendingTerminalSwitch,
                state = nativeTerminal,
                output = vm.ptyOutputEvents,
                send = vm::sendPtyBytes,
                resize = vm::resizePty,
                toggleForceFit = vm::toggleTerminalForceFit,
                switchToTerminal = { cols, rows ->
                    vm.switchToNativeTerminal(cols, rows) { newSid, newTool, newTitle, newConv, newStructured, openTerm ->
                        if (onOpenSessionWithMode != null) {
                            onOpenSessionWithMode(newSid, newTool, newTitle, newConv, newStructured, openTerm)
                        } else {
                            onOpenSession(newSid, newTool, newTitle, newConv, newStructured)
                        }
                    }
                },
            ),
            turnStartedMs = turnStartedMs,
            lastEventMs = 0L,
            decodeParts = vm::decodeParts,
            screenLines = screenLines,
            screenRevision = vm.screenRevision.value,
            pendingAttachments = pendingAttachments,
            mediaDownloads = mediaDownloads,
            workspaceCwd = workspaceContext?.cwd.orEmpty().ifBlank { fileBrowser.rootCwd }.ifBlank { resumeCwd },
            fileSuggestions = fileSuggestions,
            slashCommands = slashCommands,
            availableTools = availableTools,
            otherSessions = otherSessions,
            pendingAgentReferences = pendingAgentReferences,
            onAddAgentReference = vm::addAgentReference,
            onRemoveAgentReference = vm::removeAgentReference,
            handoverBusy = handoverBusy,
            toast = toast,
            onClearToast = vm::clearToast,
            snackbarAction = snackbarAction,
            onSnackbarAction = vm::performSnackbarAction,
            onClearSnackbarAction = vm::clearSnackbarAction,
            onBack = onBack,
            onSendInput = vm::sendInput,
            onSendAttachments = vm::sendWithAttachments,
            onQueueInput = if (isRpcSession) vm::queueInput else null,
            sendingFiles = sendingFiles,
            sentAttachmentText = sentAttachmentText,
            consumeAttachmentReceipt = vm::consumeAttachmentReceipt,
            onSendKey = vm::sendKey,
            onSendKeys = vm::sendKeys,
            onSelectDialogOption = vm::selectDialogOption,
            onDialogSearch = vm::updateDialogSearch,
            onDismissDialog = vm::dismissDialog,
            onSelectModel = vm::updateModel,
            onSelectThinkingLevel = vm::updateThinkingLevel,
            onSaveAgentDefault = vm::saveAgentDefault,
            onClearAgentDefault = vm::clearAgentDefault,
            onRefreshAgentDefault = { vm.refreshAgentDefault() },
            changingAccess = changingAccess,
            onSelectRuntimeMode = vm::updateRuntimeMode,
            onRefreshSessionConfig = vm::refreshSessionConfig,
            onRespondApproval = vm::respondApproval,
            onRespondUserInput = vm::respondUserInput,
            onInterruptTurn = vm::interruptTurn,
            workspace = SessionWorkspaceUi(
                onRefreshWorkspaceContext = vm::refreshWorkspaceContext,
                fileBrowser = fileBrowser,
                fileViewer = fileViewer,
                onOpenFileBrowser = vm::openFileBrowser,
                onToggleDir = vm::toggleDir,
                onRetryDir = vm::retryDir,
                onReloadFileBrowser = vm::reloadFileBrowser,
                onCollapseLastDir = vm::collapseLastExpanded,
                onOpenWorkspaceFile = { openWorkspaceFile(it) },
                onDownloadWorkspaceFile = vm::downloadWorkspaceFile,
                fileDownloads = fileDownloads,
                onLoadMoreFile = vm::loadMoreFile,
                onCloseFileViewer = vm::closeFileViewer,
                onCancelWorkspaceDownload = vm::cancelFileDownload,
                onDismissFileDownloadError = vm::dismissFileDownloadError,
                onOpenDownloadedFile = { openGeneration++; openLocal(File(it)) },
            ),
            downloadNotices = sessionDownloads.events,
            onTakeOverAsRpc = if (!historyOnly && !sessionClosed && !isRpcSession &&
                terminalReturn(tool, sid, activeConvId.ifBlank { convId }, sessionBackend) != null
            ) {
                { vm.takeOverAsRpc(onOpenSession) }
            } else {
                null
            },
            onFocusChanged = vm::onFocusChanged,
            onSearchFiles = vm::searchWorkspaceFiles,
            onRequestCommands = vm::requestCommands,
            onAddAttachments = vm::addAttachments,
            onRemoveAttachment = vm::removeAttachment,
            onToggleLivePtyStream = vm::setLivePtyStreamEnabled,
            onRequestMedia = vm::fetchMediaIfNeeded,
            onOpenFile = { media ->
                val generation = ++openGeneration
                vm.fetchMediaAndOpen(media) { downloaded ->
                    if (generation == openGeneration && sessionOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                        openLocal(downloaded, media.name, media.mimeType)
                    }
                }
            },
            onCancelFileDownload = vm::cancelMediaFetch,
            onDismissMediaDownloadError = vm::dismissMediaDownloadError,
            onMediaSavedToPublic = vm::onMediaSavedToPublic,
            onHandoverSession = { targetTool, targetSid, note, includeCtx ->
                vm.handover(targetTool, targetSid, note, includeCtx, onOpenSession)
            },

            previewCanvas = canvas,
            onOpenPreview = {
                if (videoEngineAvailable(context)) {
                    if (preview == null) preview = DesktopLayout() else preview?.select(DesktopMode.Split)
                } else installVideo = true
            },
            btwState = btwState,
            onOpenBtw = vm::openBtwSheet,
            onDismissBtw = vm::dismissBtwSheet,
            onSendBtwQuestion = vm::sendBtwQuestion,
            onCancelBtwQuery = vm::cancelBtwQuery,
            onRetryBtwTurn = vm::retryBtwTurn,
            onClearBtwQuote = vm::clearBtwQuote,
            onClearBtwHistory = vm::clearBtwHistory,
            onCompactSession = vm::compactSession,
        )
    }

    // Everything that renders agent prose in this screen inherits a link handler that knows the
    // workspace root, so `file:///…` links open the bridge file viewer instead of throwing
    // FileUriExposedException out of a system Intent.
    CompositionLocalProvider(
        LocalAgentIdentities provides agentIdentities,
        LocalAvatarBridgeId provides bridgeId,
        LocalSessionAvatarKey provides avatarSession,
        LocalAgentAvatarController provides avatarController,
        LocalDownloads provides sessionDownloads,
        LocalSessionNotices provides notices,
        LocalMarkdownLinkHandler provides markdownLinkHandler,
        LocalHtmlSession provides rememberHtmlSession(bridgeId, avatarSession),
    ) {
        DesktopHost(preview, preview = { layout ->
            DesktopPreview(bridgeId, layout, vm::desktopPreview, vm::workstationStats) { preview = null }
        }, chat = chat)
        attachment?.let { source -> AttachmentPreview(source) { attachment = null } }
        webTarget?.let { target ->
            WebPreviewDialog(station, target, open = { vm.openWebPreview(bridgeId, target) }) { webTarget = null }
        }
    }
}
