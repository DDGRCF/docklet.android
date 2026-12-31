package dev.ddgrcf.docklet

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.SoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.test.core.app.ApplicationProvider
import dev.ddgrcf.docklet.core.relay.ConnectionState
import dev.ddgrcf.docklet.core.store.MessageEntity
import dev.ddgrcf.docklet.data.UiPart
import dev.ddgrcf.docklet.data.forCache
import dev.ddgrcf.docklet.data.withMetadataFrom
import dev.ddgrcf.docklet.proto.v1.ContextUsage
import dev.ddgrcf.docklet.proto.v1.SessionConfig
import dev.ddgrcf.docklet.proto.v1.SessionCompaction
import dev.ddgrcf.docklet.ui.MediaPartCard
import dev.ddgrcf.docklet.ui.RenderCaches
import dev.ddgrcf.docklet.ui.SessionContent
import dev.ddgrcf.docklet.ui.surfaceExample
import dev.ddgrcf.docklet.ui.mediaBitmapCacheKey
import dev.ddgrcf.docklet.ui.theme.DockletTheme
import dev.ddgrcf.docklet.vm.RuntimeQuestionUi
import dev.ddgrcf.docklet.vm.RuntimeRequestKindUi
import dev.ddgrcf.docklet.vm.RuntimeRequestOptionUi
import dev.ddgrcf.docklet.vm.RuntimeRequestUi
import dev.ddgrcf.docklet.vm.SessionConfigUi
import dev.ddgrcf.docklet.vm.StreamingMessageState
import dev.ddgrcf.docklet.vm.TranscriptLoadState
import dev.ddgrcf.docklet.vm.forDisplay
import java.io.File
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = "zh-rCN-w411dp-h880dp")
class ChatEntryTest {
    @get:Rule val ui = createComposeRule()
    private var visible by mutableStateOf(true)
    private var start by mutableStateOf(1)
    private var end by mutableStateOf(48)
    private var loadingOlder by mutableStateOf(false)
    private var requests = 0
    private var stage by mutableStateOf(TranscriptLoadState.READY)
    private var draft by mutableStateOf(false)
    private val restoration by lazy { StateRestorationTester(ui) }
    private var config by mutableStateOf<SessionConfigUi?>(null)
    private var compactRequests = 0
    private val sentInputs = mutableListOf<String>()

    private fun show(preview: Boolean = false, owner: LifecycleOwner? = null, assistant: Boolean = false) {
        restoration.setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides (owner ?: LocalLifecycleOwner.current)) {
                DockletTheme(darkTheme = false) {
                    if (visible) SessionContent(
                        title = "聊天", tool = "codex", sessionId = "entry", historyOnly = preview,
                        sessionConfig = config, onCompactSession = { compactRequests++ },
                        structuredHistory = true, connectionState = ConnectionState.CONNECTED,
                        loadingOlder = loadingOlder, onLoadOlder = { requests++ },
                        messages = if (stage == TranscriptLoadState.READY) (start..end).map { n ->
                            MessageEntity("test", "entry", n.toLong(),
                                if (assistant) "ROLE_ASSISTANT" else "ROLE_USER", "段落 $n",
                                createdMs = n.toLong(), model = null)
                        } else emptyList(),
                        transcriptLoadState = stage,
                        streamingDraft = if (draft) StreamingMessageState(active = true, text = "最新回复")
                            else StreamingMessageState(),
                        decodeParts = { listOf(UiPart.Text(it)) }, screenLines = emptyList(),
                        screenRevision = 1L, toast = null, onClearToast = {}, onBack = {},
                        onSendInput = { text, _ -> sentInputs += text }, onSendKey = {}, onFocusChanged = {},
                    )
                }
            }
        }
    }

    @Test fun manualCompactNeedsLiveSupportAndNeverFallsThroughToChat() {
        val live = SessionConfig(session_id = "entry", context_usage = ContextUsage(percent = 96))
        config = live.forDisplay("codex", live)
        show()
        ui.mainClock.advanceTimeBy(600)
        ui.onNodeWithTag("high_context_nudge_banner").assertDoesNotExist()
        val field = ui.onNode(hasSetTextAction())
        field.performClick().performTextInput("/comp")
        ui.onNodeWithText("/compact").assertDoesNotExist()
        field.performTextReplacement("/compact 保留约定")
        ui.onNodeWithContentDescription("发送").performClick()
        field.assertTextContains("/compact 保留约定")
        assertEquals(0, compactRequests)
        val enabled = live.copy(supports_compact = true, compact_via_command = true)
        ui.runOnIdle { config = enabled.forDisplay("codex", enabled) }
        field.performTextReplacement("/comp")
        ui.onNodeWithText("/compact").assertIsDisplayed()
        field.performTextReplacement("/compact 保留约定")
        ui.onNodeWithContentDescription("发送").performClick()
        assertEquals(1, compactRequests)
        assertEquals(emptyList<String>(), sentInputs)
    }

    @Test fun usageShowsReportedCompactionsIndependentlyOfManualSupport() {
        val stats = SessionCompaction(auto_count = 3, metered_count = 1, summary_tokens = 11000,
            frequent = true, high_usage = true)
        config = SessionConfigUi(sessionId = "entry", compaction = stats)
        show()
        ui.onNodeWithText("自动压缩频繁").assertDoesNotExist()
        ui.onNode(hasSetTextAction()).performClick().assertIsFocused()
        ui.onNodeWithTag("composer_config_pill").assertIsDisplayed().performClick()
        ui.onNodeWithTag("session_settings_sheet").performScrollToNode(hasText("最近一次上报前 10 分钟的压缩"))
        ui.onNodeWithText("最近一次上报前 10 分钟的压缩").assertIsDisplayed()
        ui.onNodeWithText("自动压缩频繁").assertIsDisplayed()
        ui.onNodeWithText("摘要用量较高").assertIsDisplayed()
        ui.onNodeWithText("摘要用量已上报 11000 token（1/3 次有报告）").assertIsDisplayed()
        ui.onNodeWithTag("settings_compact_button").assertDoesNotExist()
        ui.runOnIdle { config = config?.copy(supportsCompact = true, compactViaCommand = true, compaction = null) }
        ui.onNodeWithText("自动压缩频繁").assertDoesNotExist()
        ui.onNodeWithTag("settings_compact_button").assertIsDisplayed().performClick()
        assertEquals(1, compactRequests)
        assertEquals(emptyList<String>(), sentInputs)
    }

    @Test fun cachedUsageAndPartialSnapshotsNeverNudgeOrMoveTheLastMessage() {
        val cached = SessionConfig(session_id = "entry", is_running = true,
            context_usage = ContextUsage(percent = 96, used_tokens = 960, max_tokens = 1000)).forCache()
        show()
        fun top() = ui.onNodeWithText("段落 48").assertIsDisplayed().fetchSemanticsNode().boundsInRoot.top
        val before = top()
        val nudge = ui.onNodeWithTag("high_context_nudge_banner", useUnmergedTree = true)
        val partial = SessionConfig(session_id = "entry", supports_compact = true)
        val capacityOnly = partial.copy(context_usage = ContextUsage(max_tokens = 1000, percent = -1))
        val supported = cached.copy(supports_compact = true)
        val active = supported.copy(is_running = true)
        val low = supported.copy(context_usage = ContextUsage(percent = 24))
        for (raw in listOf(null, partial, capacityOnly, active, low, cached)) {
            ui.runOnIdle { config = (raw?.withMetadataFrom(cached, "codex") ?: cached).forDisplay("codex", raw) }
            ui.waitForIdle()
            ui.mainClock.advanceTimeBy(600)
            nudge.assertDoesNotExist()
            assertEquals(before, top(), 1f)
        }
        ui.runOnIdle { config = supported.forDisplay("codex", supported) }
        ui.waitForIdle()
        ui.mainClock.advanceTimeBy(600)
        nudge.assertIsDisplayed()
        assertEquals(before, top(), 1f)
        ui.onNodeWithText("压缩").performClick()
        nudge.assertDoesNotExist()
        assertEquals(1, compactRequests)
        assertEquals(before, top(), 1f)
        assertEquals(0, requests)
    }

    @Config(qualifiers = "zh-rCN-w320dp-h640dp")
    @Test fun compactHintDoesNotTakeOverTheComposerAndCanBeDismissedOnSmallScreens() {
        val live = SessionConfig(session_id = "entry", supports_compact = true, context_usage = ContextUsage(percent = 85))
        config = live.forDisplay("codex", live)
        show()
        ui.waitForIdle()
        ui.mainClock.advanceTimeBy(600)
        ui.onNodeWithText("上下文已用 85%，建议压缩释放空间").assertIsDisplayed()
        ui.onNode(hasSetTextAction()).performClick().assertIsFocused()
        ui.waitForIdle()
        ui.mainClock.advanceTimeBy(600)
        assertEquals(0, compactRequests)
        ui.onNodeWithTag("composer_config_pill").assertIsDisplayed()
        ui.onNodeWithText("上下文已用 85%，建议压缩释放空间").assertIsDisplayed()
        val details = ui.onNodeWithTag("session_details_meta_row", useUnmergedTree = true)
        val dismiss = ui.onNodeWithContentDescription("忽略提示")
        org.junit.Assert.assertTrue(dismiss.fetchSemanticsNode().boundsInRoot.top >= details.fetchSemanticsNode().boundsInRoot.bottom)
        dismiss.performClick()
        ui.onNodeWithText("上下文已用 85%，建议压缩释放空间").assertDoesNotExist()
        assertEquals(0, compactRequests)
    }

    @Test fun transientUsageNeverFlashesAndReadingHidesTheHint() {
        val high = SessionConfig(session_id = "entry", supports_compact = true, context_usage = ContextUsage(percent = 91))
        val low = high.copy(context_usage = ContextUsage(percent = 30))
        val hint = ui.onNodeWithTag("high_context_nudge_banner")
        show()
        ui.runOnIdle { config = high.forDisplay("codex", high) }
        ui.waitForIdle()
        ui.mainClock.advanceTimeBy(150)
        hint.assertDoesNotExist()
        ui.runOnIdle { config = low.forDisplay("codex", low) }
        ui.waitForIdle()
        ui.mainClock.advanceTimeBy(600)
        hint.assertDoesNotExist()
        ui.runOnIdle { config = high.forDisplay("codex", high) }
        ui.waitForIdle()
        ui.mainClock.advanceTimeBy(600)
        hint.assertIsDisplayed()
        ui.onNodeWithTag("chat_list").performScrollToIndex(12)
        ui.waitForIdle()
        ui.mainClock.advanceTimeBy(600)
        hint.assertDoesNotExist()
        ui.onNodeWithText("段落 13").assertIsDisplayed()
        assertEquals(0, compactRequests)
    }

    @Test fun liveTailIsVisibleOnFirstLayoutAndDoesNotInterruptReading() = checkLiveTail(assistant = false)

    @Test fun mergedAssistantTailAndDraftAreVisibleOnFirstLayout() = checkLiveTail(assistant = true)

    private fun checkLiveTail(assistant: Boolean) {
        show(assistant = assistant)
        ui.onNodeWithText("段落 48").assertIsDisplayed()
        ui.mainClock.autoAdvance = false
        try {
            // 暂停时钟后先通知重组，下一帧才是新数据参与布局的首帧。
            ui.runOnIdle {
                end = 68
                Snapshot.sendApplyNotifications()
            }
            repeat(3) {
                ui.mainClock.advanceTimeByFrame()
                ui.onNodeWithText("段落 68").assertIsDisplayed()
            }
            ui.runOnIdle {
                draft = true
                Snapshot.sendApplyNotifications()
            }
            repeat(3) {
                ui.mainClock.advanceTimeByFrame()
                ui.onNodeWithText("最新回复", substring = true).assertIsDisplayed()
            }
        } finally {
            ui.mainClock.autoAdvance = true
        }
        assertEquals(0, requests)
        if (assistant) return
        ui.onNodeWithTag("chat_list").performScrollToIndex(19)
        fun top() = ui.onNodeWithText("段落 20").assertIsDisplayed().fetchSemanticsNode().boundsInRoot.top
        val before = top()
        ui.runOnIdle { end = 88; draft = false }
        assertEquals(before, top(), 1f)
    }

    @Test fun readsAheadOncePerPageAndKeepsTheCurrentRowAcrossLargePrepends() {
        start = 201
        end = 248
        show()
        val list = ui.onNodeWithTag("chat_list")
        list.assertIsDisplayed()
        assertEquals(0, requests)
        list.performScrollToIndex(5)
        ui.waitForIdle()
        assertEquals(1, requests)
        ui.runOnIdle { loadingOlder = true }
        list.performScrollToIndex(2)
        ui.runOnIdle { loadingOlder = false }
        ui.waitForIdle()
        // 请求已结束，Room 和分组还没有交付新页。
        assertEquals(1, requests)
        fun top() = ui.onNodeWithText("段落 203").assertIsDisplayed().fetchSemanticsNode().boundsInRoot.top
        val before = top()
        ui.runOnIdle { start = 41; end++ }
        assertEquals(before, top(), 1f)
        list.performScrollToIndex(3)
        ui.waitForIdle()
        assertEquals(2, requests)
    }

    @Test fun backfillDoesNotMoveTextWhenTheFirstTimeLabelDisappears() {
        start = 21
        show(preview = true)
        ui.onNodeWithTag("chat_list").performScrollToIndex(0)
        assertStableDuringBackfill("段落 21")
    }

    @Test fun backfillIntoOneLongAssistantTurnKeepsTheSameParagraphOnScreen() {
        start = 11
        show(assistant = true)
        ui.onNodeWithTag("chat_list").performScrollToIndex(0)
        assertStableDuringBackfill("段落 13")
    }

    private fun assertStableDuringBackfill(text: String) {
        fun top() = ui.onNodeWithText(text).assertIsDisplayed().fetchSemanticsNode().boundsInRoot.top
        val before = top()
        ui.mainClock.autoAdvance = false
        try {
            ui.runOnIdle { start = 1 }
            repeat(5) {
                ui.mainClock.advanceTimeByFrame()
                assertEquals(before, top(), 1f)
            }
        } finally {
            ui.mainClock.autoAdvance = true
        }
        ui.onNodeWithTag("chat_list").performScrollToIndex(0)
        ui.onNodeWithText("段落 1").assertIsDisplayed()
    }

    @Test fun documentLoadingDoesNotMoveTextInsideAScrolledReply() {
        val file = File(ApplicationProvider.getApplicationContext<Context>().cacheDir, "scroll.md")
        file.writeText("# 标题")
        val doc = UiPart.Media("doc", "file", "text/markdown", file.name, sizeBytes = file.length())
        var path by mutableStateOf<String?>(null)
        var loading by mutableStateOf(false)
        var error by mutableStateOf<String?>(null)
        ui.setContent {
            DockletTheme(darkTheme = false) {
                LazyColumn(Modifier.testTag("reply")) {
                    item {
                        Column {
                            Spacer(Modifier.height(400.dp))
                            repeat(2) { i ->
                                MediaPartCard(doc.copy(mediaId = "doc-$i"), path,
                                    downloadProgress = if (loading) 1L to file.length() else null,
                                    downloadError = error, onAutoFetch = {}, onOpenImage = {}, onOpenVideo = {})
                            }
                            Text("附件下方")
                            Spacer(Modifier.height(900.dp))
                        }
                    }
                }
            }
        }
        ui.onNodeWithTag("reply").performTouchInput { swipeUp(endY = centerY, durationMillis = 900) }
        fun top() = ui.onNodeWithText("附件下方").assertIsDisplayed().fetchSemanticsNode().boundsInRoot.top
        val before = top()
        ui.runOnIdle { loading = true }
        assertEquals(before, top(), 1f)
        ui.runOnIdle { loading = false; error = "下载失败" }
        assertEquals(before, top(), 1f)
        ui.runOnIdle { error = null; path = file.absolutePath }
        ui.waitUntil(5000) { ui.onAllNodesWithTag("document_thumbnail").fetchSemanticsNodes().size == 2 }
        assertEquals(before, top(), 1f)
        ui.runOnIdle { path = null }
        assertEquals(before, top(), 1f)
    }

    @Test fun imageDecodeKeepsTheNextParagraphInPlace() {
        var path by mutableStateOf<String?>(null)
        val image = UiPart.Media("preview", "image", "image/png", "example.png", width = 640, height = 320)
        ui.setContent {
            DockletTheme(darkTheme = false) {
                Column {
                    MediaPartCard(image, path, onAutoFetch = {}, onOpenImage = {}, onOpenVideo = {})
                    Text("图片下方")
                }
            }
        }
        fun top() = ui.onNodeWithText("图片下方").assertIsDisplayed().fetchSemanticsNode().boundsInRoot.top
        val before = top()
        ui.runOnIdle {
            val file = "/test/scroll-preview.png"
            val bitmap = Bitmap.createBitmap(160, 80, Bitmap.Config.ARGB_8888).asImageBitmap()
            RenderCaches.putBitmap(checkNotNull(mediaBitmapCacheKey(file, null, null, 1080)), bitmap)
            path = file
        }
        ui.onNodeWithContentDescription("example.png").assertIsDisplayed()
        assertEquals(before, top(), 1f)
    }

    @Test fun reopeningIgnoresOldPositionAndDoesNotWriteAnotherOne() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("chat_reading_positions", Context.MODE_PRIVATE)
        val key = UUID.nameUUIDFromBytes("test\u0000entry".toByteArray()).toString()
        prefs.edit().putString(key, "user-15:16").apply()
        show()
        ui.onNodeWithText("段落 48").assertIsDisplayed()
        ui.onNodeWithTag("chat_list").performScrollToIndex(6)
        ui.onNodeWithText("段落 7").assertIsDisplayed()
        ui.runOnIdle { end = 49 }
        ui.onNodeWithText("段落 7").assertIsDisplayed()
        ui.onNodeWithText("段落 49").assertDoesNotExist()
        ui.runOnIdle { visible = false }
        ui.waitForIdle()
        assertEquals("user-15:16", prefs.getString(key, null))
        ui.runOnIdle { visible = true }
        ui.onNodeWithText("段落 49").assertIsDisplayed()
        ui.onNodeWithText("段落 7").assertDoesNotExist()
    }

    @Test fun historyReopensAtTailEvenWhenDraftPrecedesTheCache() {
        show(preview = true)
        ui.onNodeWithTag("chat_list").performScrollToIndex(14)
        ui.onNodeWithText("段落 15").assertIsDisplayed()
        ui.runOnIdle { visible = false }
        ui.waitForIdle()
        ui.mainClock.autoAdvance = false
        try {
            ui.runOnIdle { stage = TranscriptLoadState.LOADING_CACHE; draft = true; visible = true }
            repeat(3) {
                ui.mainClock.advanceTimeByFrame()
                ui.onNodeWithTag("chat_list").assertDoesNotExist()
            }
            ui.runOnIdle { stage = TranscriptLoadState.READY }
            repeat(12) {
                ui.mainClock.advanceTimeByFrame()
                ui.onNodeWithText("段落 48").assertIsDisplayed()
                // 流式回复末尾还会显示光标。
                ui.onNodeWithText("最新回复", substring = true).assertIsDisplayed()
                ui.onNodeWithText("段落 15").assertDoesNotExist()
            }
        } finally {
            ui.mainClock.autoAdvance = true
        }
    }

    private class Page : LifecycleOwner {
        override val lifecycle = LifecycleRegistry(this)
    }

    private fun openPage(): Page {
        val page = Page()
        ui.runOnUiThread { page.lifecycle.currentState = Lifecycle.State.RESUMED }
        show(owner = page)
        return page
    }

    private fun backgroundRoundTrip(page: Page, whileStopped: () -> Unit = {}) {
        ui.runOnIdle { page.lifecycle.currentState = Lifecycle.State.CREATED }
        ui.runOnIdle(whileStopped)
        ui.runOnIdle { page.lifecycle.currentState = Lifecycle.State.RESUMED }
        ui.waitForIdle()
    }

    @Test fun cancellingChooserAndReturningWithNewMessagesKeepReadingPosition() {
        val page = openPage()
        val list = ui.onNodeWithTag("chat_list")
        list.performScrollToIndex(20)
        list.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 19f) }
        fun top() = ui.onNodeWithText("段落 22").assertIsDisplayed().fetchSemanticsNode().boundsInRoot.top
        val before = top()
        backgroundRoundTrip(page)
        assertEquals(before, top(), 1f)
        backgroundRoundTrip(page) { end = 51 }
        assertEquals(before, top(), 1f)
        ui.onNodeWithText("段落 51").assertDoesNotExist()
    }

    @Test fun recreatingCurrentPageRestoresTheRowAndPixelOffset() {
        show()
        val list = ui.onNodeWithTag("chat_list")
        list.performScrollToIndex(20)
        list.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 19f) }
        fun top() = ui.onNodeWithText("段落 22").assertIsDisplayed().fetchSemanticsNode().boundsInRoot.top
        val before = top()
        restoration.emulateSavedInstanceStateRestore()
        ui.runOnIdle { end = 51 }
        assertEquals(before, top(), 1f)
    }

    @Test fun backgroundReturnAtBottomFollowsNewMessages() {
        val page = openPage()
        ui.onNodeWithText("段落 48").assertIsDisplayed()
        backgroundRoundTrip(page) { end = 51 }
        ui.onNodeWithText("段落 51").assertIsDisplayed()
    }

    @Test fun a2uiFieldsKeepTheirOwnValuesWhileSwitchingToAndFromChat() {
        val example = surfaceExample()
        val fields = example.detail.replaceRange(
            example.detail.indexOf("""{"id":"scope","component":"ChoicePicker"""),
            example.detail.indexOf("""{"id":"separator","component":"Divider"""),
            """{"id":"scope","component":"TextField","label":"测试范围","value":{"path":"/scope"}},""",
        )
        val request = example.copy(
            detail = fields,
            questions = listOf(RuntimeQuestionUi("scope", question = "测试范围")) + example.questions.drop(1),
        )
        var pending by mutableStateOf(emptyList<RuntimeRequestUi>())
        ui.setContent {
            DockletTheme(darkTheme = false) {
                SessionContent(
                    title = "A2UI", tool = "codex", sessionId = "a2ui-draft",
                    structuredHistory = true, live = true, isRpcSession = true,
                    connectionState = ConnectionState.CONNECTED, pendingRuntimeRequests = pending,
                    messages = emptyList(), decodeParts = { emptyList() },
                    screenLines = emptyList(), screenRevision = 1L, toast = null, onClearToast = {},
                    onBack = {}, onSendInput = { _, _ -> error("意外发送") }, onSendKey = {}, onFocusChanged = {},
                )
            }
        }
        val scope = hasTestTag("agent_field_scope")
        val branch = hasTestTag("agent_field_branch")
        val draft = ui.onNode(hasSetTextAction() and !scope and !branch)
        draft.performClick().performTextReplacement("未发送的草稿")
        ui.runOnIdle { pending = listOf(request) }
        draft.assertIsFocused()
        ui.onNode(scope).performScrollTo().performClick().assertIsFocused().performTextInput("群聊")
        ui.onNode(branch).performScrollTo().performClick().assertIsFocused().performTextInput("rust")
        draft.performClick().assertIsFocused().assertTextContains("未发送的草稿")
        ui.onNode(scope).assertTextContains("群聊")
        ui.onNode(branch).assertTextContains("rust")
    }

    @Test fun lateReceiptCannotDismissAnswerEditorAndScrollingInsideCardKeepsFocus() {
        var availableHeight by mutableStateOf(880)
        var requests by mutableStateOf(emptyList<RuntimeRequestUi>())
        var receipt by mutableStateOf<String?>(null)
        var hidden = 0
        var shown = 0
        val keyboard = object : SoftwareKeyboardController {
            override fun show() { shown++ }
            override fun hide() { hidden++ }
        }
        ui.setContent {
            DockletTheme(darkTheme = false) {
                CompositionLocalProvider(LocalSoftwareKeyboardController provides keyboard) {
                    Box(Modifier.height(availableHeight.dp)) {
                        SessionContent(
                            title = "输入切换", tool = "codex", sessionId = "draft-answer",
                            structuredHistory = true, live = true, isRpcSession = true,
                            connectionState = ConnectionState.CONNECTED,
                            pendingRuntimeRequests = requests, sentAttachmentText = receipt,
                            messages = emptyList(), decodeParts = { emptyList() },
                            screenLines = emptyList(), screenRevision = 1L, toast = null, onClearToast = {},
                            onBack = {}, onSendInput = { _, _ -> }, onSendKey = {}, onFocusChanged = {},
                        )
                    }
                }
            }
        }
        val composer = ui.onNode(hasSetTextAction() and !hasTestTag("answer_field_0"))
        composer.performClick().performTextReplacement("草稿")
        ui.runOnIdle {
            requests = listOf(RuntimeRequestUi(
                requestId = "question", kind = RuntimeRequestKindUi.USER_INPUT, title = "请选择",
                questions = listOf(RuntimeQuestionUi("q", question = "选择方案", allowCustomAnswer = true,
                    options = listOf(RuntimeRequestOptionUi("a", "方案一"), RuntimeRequestOptionUi("b", "方案二")))),
            ))
        }
        composer.assertIsFocused().assertTextContains("草稿")
        ui.onNodeWithTag("docked_question_custom_option_0").performClick()
        val before = shown
        val answer = ui.onNodeWithTag("answer_field_0")
        answer.performTouchInput { click() }
        ui.waitForIdle()
        org.junit.Assert.assertTrue(shown > before)
        ui.runOnIdle { availableHeight = 475 }
        answer.assertIsFocused().assertIsDisplayed().performTextInput("回答")
        composer.assertTextContains("草稿")
        ui.onNodeWithTag("user_input_questions_list").performTouchInput { swipeUp() }
        val hides = hidden
        ui.runOnIdle { receipt = "草稿" }
        answer.assertIsFocused().assertTextContains("回答")
        assertEquals(hides, hidden)
        composer.performClick().assertIsFocused().performTextInput("新的消息")
        answer.assertTextContains("回答")
    }
}
