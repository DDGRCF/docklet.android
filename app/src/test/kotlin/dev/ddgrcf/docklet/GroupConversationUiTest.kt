package dev.ddgrcf.docklet

import android.content.Context
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.test.core.app.ApplicationProvider
import dev.ddgrcf.docklet.proto.v1.*
import dev.ddgrcf.docklet.vm.MediaKind
import dev.ddgrcf.docklet.vm.PendingAttachment
import dev.ddgrcf.docklet.ui.*
import dev.ddgrcf.docklet.ui.theme.DockletTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "zh-rCN-w360dp-h720dp")
class GroupConversationUiTest {
    @get:Rule val ui = createComposeRule()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val pi = AgentGroupSession(tool = "pi", session_id = "s-pi", conversation_id = "p1", model = "demo-pi")
    private val codex = AgentGroupSession(tool = "codex", session_id = "s-c", conversation_id = "c1", model = "demo-c")
    private var linked = pi
    private var sessions = listOf(codex, pi)
    private var members = listOf("codex", "pi")
    private var speakers = listOf("pi")
    private val opened = mutableListOf<AgentGroupSession>()
    private val sent = mutableListOf<AgentGroupRequest>()
    private var revision = 2L
    private lateinit var draftMedia: WorkstationGroupAttachments
    private val station = "group-navigation"
    private var posts = listOf(
        AgentGroupPost(seq=1, author="human",kind="question",text="请@小派看看登录页。",mentions=listOf("pi")),
        AgentGroupPost(seq=2, author="pi",kind="answer",text="已修好登录按钮，请 @Codex 复查。"),
        AgentGroupPost(seq=3, author="codex",kind="review",text="验证通过，@小派 可以继续。"),
    )

    private fun show(dark: Boolean = false, navigate: Boolean = false, active: String = "", freezeClock: Boolean = false) {
        ui.setContent {
            DockletTheme(darkTheme = dark) {
                val away = remember { mutableStateOf(false) }
                val pages = rememberSaveableStateHolder()
                if (away.value) {
                    Button(onClick = { away.value = false }) { Text("返回工作群") }
                } else pages.SaveableStateProvider("station") {
                    WorkstationGroups(bridge = station, attachments = { room ->
                        rememberGroupAttachments(station, room) {
                            WorkstationGroupAttachments(sendItem = { _, _, _ -> error("unexpected") },
                                fetchItem = { _, _ -> error("unexpected") })
                        }.also { draftMedia = it }
                    }, openSession = {
                        opened += it
                        away.value = navigate
                    }, request = { command ->
                        val room = AgentGroup(id="test-room", name="版本验收", members=members,
                            stage=if (active.isBlank()) "idle" else "answer", run_id=active,
                            speakers=if (active.isBlank()) emptyList() else speakers, revision=revision, profiles=listOf(
                                AgentGroupMember(tool="codex", session_id=codex.session_id, conversation_id=codex.conversation_id, role="监督员"),
                                AgentGroupMember(tool="pi", session_id=linked.session_id, conversation_id=linked.conversation_id, name="小派")
                            ), posts=posts)
                        val response = AgentGroupResponse(available=room.members, sessions=sessions)
                        when (command.action) {
                            "list" -> response.copy(groups=listOf(room))
                            "get" -> if (command.revision == room.revision) response else response.copy(group=room)
                            "send", "stop", "roles", "rename", "board" -> { sent += command; response.copy(group=room) }
                            else -> error("unexpected action")
                        }
                    }) {}
                }
            }
        }
        val title = ui.onNodeWithText("版本验收").assertIsDisplayed()
        if (freezeClock) ui.mainClock.autoAdvance = false
        title.performClick()
        ui.mainClock.advanceTimeBy(480)
    }

    private fun annotated(node: SemanticsNodeInteraction): AnnotatedString =
        node.fetchSemanticsNode().config[SemanticsProperties.Text].single()

    private fun clickMention(text: String, name: String) {
        val node = ui.onNodeWithText(text, useUnmergedTree=true)
        val label = annotated(node)
        val mark = label.getLinkAnnotations(0, label.length).single { label.text.substring(it.start,it.end) == name }
        assertTrue(mark.item is LinkAnnotation.Clickable)
        val layout = mutableListOf<TextLayoutResult>()
        node.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { assertTrue(it(layout)) }
        val target = layout.single().getBoundingBox(mark.start+1).center
        node.performTouchInput { click(target) }
        ui.waitForIdle()
    }

    @Test fun plainAnswersHaveNoTaskPanel() {
        show()
        ui.onNodeWithTag("group_work").assertDoesNotExist()
        ui.onNodeWithText("任务进度").assertDoesNotExist()
    }

    @Test @Config(qualifiers = "zh-rCN-w320dp-h568dp")
    fun oneTapShowsLiveTaskProgressWithoutSendingTheDraft() {
        val rows = listOf(
            GroupWorkStep(kind = "step", member = "pi", title = "整理原始材料", state = "done", result_seq = 2),
            GroupWorkStep(kind = "step", member = "pi", title = "交叉核对", state = "running"),
            GroupWorkStep(kind = "step", member = "pi", title = "交付报告", state = "pending"),
        )
        posts = listOf(posts.first().copy(work = rows), posts[1].copy(topic_seq = 1))
        show(active = "task-run")
        ui.onNode(hasSetTextAction()).performTextInput("不要发出去")
        val trigger = ui.onNodeWithTag("group_work")
        trigger.assertIsDisplayed().assertHeightIsAtLeast(48.dp).performClick()
        ui.onNodeWithText("未完成", substring = true).assertIsDisplayed()
        ui.onNodeWithText("交付报告").assertIsDisplayed()
        ui.onNodeWithText("整理原始材料").performScrollTo().assertIsDisplayed()
        ui.runOnIdle {
            posts = listOf(posts.first().copy(work = rows.map { it.copy(state = "done", result_seq = 2) }), posts[1])
            revision++
        }
        ui.mainClock.advanceTimeBy(1600)
        ui.onNodeWithText("未完成", substring = true).assertDoesNotExist()
        ui.onNodeWithText("交付报告").performScrollTo().assertIsDisplayed()
        ui.onNodeWithContentDescription("关闭任务进度").performClick()
        ui.onNodeWithText("不要发出去").assertExists()
        assertTrue(sent.isEmpty())
        assertTrue(opened.isEmpty())
    }

    @Test fun blockedBeforePlanningShowsWhatIsMissingAndOpensTheExplanation() {
        val row = GroupWorkStep(member = "pi", kind = "step", state = "blocked", result_seq = 2)
        posts = listOf(posts.first().copy(work = listOf(row)), posts[1].copy(topic_seq = 1, text = "缺少价格表"))
        show()
        ui.onNodeWithTag("group_work").assertTextContains("受阻 · 缺少价格表").performClick()
        ui.onNodeWithTag("work_row_0").assertTextContains("小派 · 受阻")
            .assertTextContains("缺少价格表").performClick()
        ui.onNodeWithText("缺少价格表").assertIsDisplayed()
        assertTrue(sent.isEmpty())
    }

    @Test fun pastQuestionKeepsItsWorkAndNamesAfterAPlainFollowUp() {
        val review = GroupWorkStep(member = "pi", kind = "review", peer = "codex", state = "blocked",
            source_seq = 2, result_seq = 3)
        posts = listOf(posts.first().copy(work = listOf(review),
            display_names = listOf(AgentGroupName(tool = "pi", name = "小紫"))),
            posts[1].copy(topic_seq = 1, author = "codex"),
            posts[2].copy(topic_seq = 1, author = "pi", text = "缺原始记录"),
            AgentGroupPost(seq = 4, kind = "question", author = "human", text = "另一件事"))
        show()
        ui.onNodeWithTag("group_work").assertDoesNotExist()
        ui.onNodeWithTag("group_work_1").performScrollTo().performClick()
        ui.onNodeWithTag("work_row_0").assertTextContains("小紫 · 受阻").assertIsDisplayed()
        ui.onNodeWithTag("work_row_0").performClick()
        ui.onNodeWithContentDescription("关闭任务进度").assertDoesNotExist()
        ui.onNodeWithText("缺原始记录").assertIsDisplayed()
        assertTrue(sent.isEmpty())
        assertTrue(opened.isEmpty())
    }

    @Test @Config(qualifiers = "zh-rCN-w320dp-h568dp")
    fun openPanelStaysOnTheSameQuestionThroughANewTask() {
        val original = GroupWorkStep(member = "pi", kind = "step", title = "检查原单", state = "running")
        val newer = original.copy(title = "核对新单")
        val names = listOf(AgentGroupName(tool = "pi", name = "晚风"))
        posts = listOf(posts.first().copy(work = listOf(original), display_names = names))
        show(dark = true, active = "run")
        ui.onNodeWithTag("group_work").performClick()
        ui.onNodeWithTag("work_row_0").assertTextContains("检查原单")
        ui.runOnIdle {
            posts = listOf(
                posts.first().copy(work = listOf(original.copy(state = "blocked", result_seq = 2))),
                AgentGroupPost(seq = 2, author = "pi", kind = "review", topic_seq = 1, text = "缺少附件"),
                AgentGroupPost(seq = 3, author = "human", kind = "question", text = "换一单", work = listOf(newer)),
            )
            revision++
        }
        ui.mainClock.advanceTimeBy(1800)
        ui.onNodeWithTag("work_row_0").assertTextContains("晚风 · 受阻")
            .assertTextContains("缺少附件").assertTextContains("检查原单")
        ui.onNodeWithContentDescription("关闭任务进度").performClick()
        ui.onNodeWithTag("group_work").performClick()
        ui.onNodeWithTag("work_row_0").assertTextContains("核对新单")
        assertTrue(sent.isEmpty())
        assertTrue(opened.isEmpty())
    }

    @Test fun compactionAlertTracksSessionOnlyRefreshesWithoutInterruptingChat() {
        show()
        ui.onNode(hasSetTextAction()).performTextInput("等会再发")
        ui.onNodeWithText("压缩提醒 ›").assertDoesNotExist()
        val summary = SessionCompaction(auto_count = 3, manual_count = 1, metered_count = 2, summary_tokens = 12345,
            tokens_before = 98765, estimated_tokens_after = 3210, frequent = true, high_usage = true)
        sessions = listOf(codex, pi.copy(compaction = summary))
        ui.mainClock.advanceTimeBy(4000)
        ui.onNodeWithText("团队记忆与计划").assertDoesNotExist()
        ui.onNodeWithText("等会再发").assertExists()
        ui.onNodeWithText("压缩提醒 ›").assertIsDisplayed().performClick()
        ui.onNodeWithText("记录").assertIsSelected().assertIsDisplayed()
        ui.onNodeWithText("自动压缩频繁").assertIsDisplayed()
        ui.onNodeWithText("摘要用量较高").assertIsDisplayed()
        ui.onNodeWithText("自动 3 次 · 手动 1 次").assertIsDisplayed()
        ui.onNodeWithText("摘要用量已上报 12345 token（2/4 次有报告）").assertIsDisplayed()
        ui.onNodeWithText("压缩前 98765 → 压缩后估算 3210", substring = true).assertIsDisplayed()
        sessions = listOf(codex, pi)
        ui.mainClock.advanceTimeBy(4000)
        ui.onNodeWithText("上下文压缩 · 最近 10 分钟").assertDoesNotExist()
        ui.onNodeWithText("暂无记录").assertIsDisplayed()
        ui.onNodeWithText("压缩提醒 ›").assertDoesNotExist()
        assertTrue(sent.isEmpty())
    }

    @Test fun compactionActivityDistinguishesUnreportedUsageFromReportedZero() {
        sessions = listOf(
            codex.copy(compaction = SessionCompaction(manual_count = 128, capped = true, estimated_tokens_after = 42)),
            pi.copy(compaction = SessionCompaction(manual_count = 1, metered_count = 1, tokens_before = 500)),
        )
        show()
        ui.onNodeWithText("压缩提醒 ›").assertDoesNotExist()
        ui.onNodeWithContentDescription("团队记忆与计划").performClick()
        ui.onNodeWithText("记录").performScrollTo().performClick()
        ui.onNodeWithText("上下文压缩 · 最近 10 分钟").assertIsDisplayed()
        ui.onNodeWithText("仅统计最近 128 次").assertIsDisplayed()
        ui.onNodeWithText("摘要用量未上报").assertIsDisplayed()
        ui.onNodeWithText("压缩前 未知 → 压缩后估算 42", substring = true).assertIsDisplayed()
        ui.onNodeWithText("摘要用量已上报 0 token").performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("压缩前 500 → 压缩后估算 未知", substring = true).performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("暂无记录").assertDoesNotExist()
        assertTrue(sent.isEmpty())
    }

    @Test fun renameDuringWorkPreservesDraftAndSession() {
        show(active = "running-question")
        ui.onNode(hasSetTextAction()).performTextInput("草稿")
        ui.onNodeWithContentDescription("团队记忆与计划").performClick()
        ui.onNodeWithText("改名").performClick()
        ui.onNode(hasSetTextAction() and hasText("小派")).performTextReplacement("小林")
        ui.onNodeWithText("保存").performScrollTo().performClick()
        ui.onNodeWithText("草稿").assertExists()
        assertEquals("rename", sent.single().action)
        assertEquals("running-question", sent.single().continue_run_id)
        assertEquals("小林", sent.single().display_names.single().name)
        assertTrue(sent.single().profiles.isEmpty())
    }

    @Test fun createReminderWithoutSendingToAgents() {
        show()
        ui.onNodeWithContentDescription("团队记忆与计划").performClick()
        ui.onNodeWithText("计划").performClick()
        ui.onNodeWithText("新增").performClick()
        ui.onNodeWithText("群内提醒").performClick()
        ui.onNode(hasSetTextAction() and hasText("标题")).performTextInput("例会")
        ui.onNode(hasSetTextAction() and hasText("内容或任务要求")).performTextInput("准备开会")
        ui.onNodeWithText("保存").performScrollTo().performClick()
        val command = sent.single()
        assertEquals("board", command.action)
        assertEquals("reminder", command.record?.kind)
        assertTrue(checkNotNull(command.record).due_ms > 0)
    }

    @Test fun reassignTwoRolesMidTurnWithoutSendingTheDraftOrStoppingWork() {
        show(active = "running-question")
        ui.onNode(hasSetTextAction()).performTextInput("还没发的草稿")
        ui.onNodeWithContentDescription("分配角色").performClick()
        ui.mainClock.advanceTimeBy(500)
        ui.onNodeWithText("保存分工").assertIsNotEnabled()
        ui.onNodeWithContentDescription("给Codex分配角色").performClick()
        ui.onNodeWithText("审批者").performClick()
        ui.onNodeWithContentDescription("给小派分配角色").performClick()
        ui.onNodeWithText("产品经理").performClick()
        ui.mainClock.advanceTimeBy(500)
        ui.captureGroupPreview("roles-running")
        ui.onNodeWithText("保存分工").performClick()
        ui.mainClock.advanceTimeBy(500)
        ui.onNodeWithText("还没发的草稿").assertExists()
        val command = sent.single()
        assertEquals("roles", command.action)
        assertEquals("running-question", command.continue_run_id)
        assertEquals(listOf(AgentGroupRoleChange(tool = "codex", previous_role = "监督员", role = "审批者"),
            AgentGroupRoleChange(tool = "pi", role = "产品经理")), command.role_changes)
        assertTrue(command.profiles.isEmpty())
    }

    @Test fun customRoleAndCancelStayLocalAndClearOnlyChangesOneMember() {
        show(active = "running-question")
        ui.onNodeWithContentDescription("分配角色").performClick()
        ui.onNodeWithContentDescription("给小派分配角色").performClick()
        ui.onNodeWithText("自定义职责").performClick()
        ui.onNode(hasSetTextAction()).performTextInput("只核对账单")
        ui.onNodeWithText("取消").performClick()
        ui.mainClock.advanceTimeBy(500)
        assertTrue(sent.isEmpty())
        ui.onNodeWithContentDescription("分配角色").performClick()
        ui.onNodeWithText("只核对账单").assertDoesNotExist()
        ui.onNodeWithContentDescription("给Codex分配角色").performClick()
        ui.onNodeWithText("清除角色").performClick()
        ui.onNodeWithText("保存分工").performClick()
        ui.runOnIdle {
            assertEquals(listOf(AgentGroupRoleChange(tool = "codex", previous_role = "监督员")), sent.single().role_changes)
        }
    }

    @Test @Config(qualifiers = "zh-rCN-w320dp-h568dp")
    fun longPressDuringWorkOpensRolesWithoutNavigatingOrSending() {
        show(dark = true, active = "running-question")
        ui.onNodeWithText("Codex").performTouchInput { longClick() }
        ui.mainClock.advanceTimeBy(500)
        ui.onNodeWithText("分配角色").assertIsDisplayed()
        ui.onNodeWithContentDescription("给Codex分配角色").performClick()
        ui.onNodeWithText("产品经理").performClick()
        ui.mainClock.advanceTimeBy(500)
        ui.onNodeWithText("保存分工").assertIsDisplayed().assertIsEnabled()
        ui.captureGroupPreview("roles-dark")
        ui.onNodeWithText("保存分工").performClick()
        ui.runOnIdle {
            assertTrue(opened.isEmpty())
            assertEquals("产品经理", sent.single().role_changes.single().role)
        }
    }

    private fun progressRow() = ui.onNodeWithTag("group_reply_row")
    private fun face(tool: String) = ui.onNodeWithTag("group_reply_face_$tool", useUnmergedTree = true)
    private fun progress() = ui.onNodeWithTag("group_reply_progress", useUnmergedTree = true)

    @Test fun activeMembersStackThenExpandInPlaceBeforeOpening() {
        sessions = listOf(codex.copy(state = "working"), pi)
        members = listOf("codex", "pi", "claude")
        speakers = members
        val identities = AgentIdentities(context, station)
        identities.save(AvatarSession("codex", codex.conversation_id, codex.session_id).key, AgentIdentity("codex", 18, "Codex"))
        identities.save(AvatarSession("pi", pi.conversation_id, pi.session_id).key, AgentIdentity("pi", 20, "Pi"))
        identities.save(AvatarSession.member("test-room", "claude"), AgentIdentity("claude", 28, "Claude"))
        posts = listOf(posts.first().copy(text = "请一起检查登录页，看看还有哪些地方需要调整。", mentions = emptyList()))
        val recording = System.getenv("DOCKLET_REPLY_FRAMES") == "1" && System.getenv("DOCKLET_GROUP_PREVIEW_DIR") != null
        show(active = "run", freezeClock = true)
        ui.waitForIdle()
        ui.mainClock.advanceTimeBy(640)
        ui.captureGroupPreview("reply-active")
        val folded = progressRow().assertIsDisplayed().assertHasClickAction()
            .assertHeightIsEqualTo(48.dp).fetchSemanticsNode().boundsInRoot
        progress().assert(hasProgressBarRangeInfo(androidx.compose.ui.semantics.ProgressBarRangeInfo.Indeterminate))
            .assertIsDisplayed().assertWidthIsEqualTo(12.dp)
        for (label in listOf("思考中", "正在判断", "执行中", "在看大家发言")) {
            ui.onNodeWithText(label, useUnmergedTree = true).assertDoesNotExist()
        }
        fun gap() = face("pi").fetchSemanticsNode().boundsInRoot.left -
            face("codex").fetchSemanticsNode().boundsInRoot.right
        val first = face("codex").fetchSemanticsNode().boundsInRoot
        val overlap = gap()
        assertTrue(overlap < 0f)
        var frame = 0
        fun advance(steps: Int) {
            repeat(steps) {
                if (recording) ui.captureGroupPreview("reply-frame-${frame++}")
                ui.mainClock.advanceTimeBy(48)
            }
        }
        advance(8)
        face("pi").performTouchInput { click() }
        advance(2)
        val opening = gap()
        face("codex").performTouchInput { click() }
        advance(12)
        val spread = gap()
        assertTrue(opened.isEmpty())
        assertTrue(spread > 0f && opening > overlap && opening < spread)
        val unfolded = progressRow().fetchSemanticsNode().boundsInRoot
        assertTrue(unfolded.width > folded.width)
        assertEquals(folded.top, unfolded.top, 0f)
        assertEquals(folded.height, unfolded.height, 0f)
        assertEquals(first, face("codex").fetchSemanticsNode().boundsInRoot)
        for (tool in members) {
            ui.onNodeWithTag("group_reply_member_$tool").assertHasClickAction().assertHeightIsEqualTo(48.dp)
            face(tool).assertWidthIsEqualTo(24.dp).assertHeightIsEqualTo(24.dp)
        }
        ui.captureGroupPreview("reply-expanded")
        progress().performTouchInput { click() }
        advance(2)
        val closing = gap()
        assertTrue(closing > overlap && closing < spread)
        advance(12)
        assertEquals(folded, progressRow().fetchSemanticsNode().boundsInRoot)
        assertEquals(overlap, gap(), 0f)
        ui.mainClock.autoAdvance = true
        progressRow().performClick()
        ui.mainClock.advanceTimeBy(480)
        face("codex").performTouchInput { click() }
        ui.waitForIdle()
        assertEquals(listOf("codex"), opened.map { it.tool })
    }

    @Test @Config(qualifiers = "zh-rCN-w320dp-h640dp")
    fun overflowShowsTheHiddenCountAndOpensEveryMember() {
        // 未来扩容后的列表快照，不改变现有建群上限。
        members = listOf("codex", "pi", "claude", "omp", "opencode", "grok", "devin", "antigravity")
        speakers = members
        show(active = "run", dark = true)
        progressRow().assertHeightIsEqualTo(48.dp)
        face("grok").assertIsDisplayed()
        face("devin").assertDoesNotExist()
        progress().assertIsDisplayed()
        ui.captureGroupPreview("reply-overflow-stacked")
        ui.onNodeWithText("+2", useUnmergedTree = true).performTouchInput { click() }
        ui.mainClock.advanceTimeBy(480)
        ui.onNodeWithText("Antigravity").assertDoesNotExist()
        ui.captureGroupPreview("reply-overflow")
        ui.onNodeWithText("+2", useUnmergedTree = true).performTouchInput { click() }
        ui.mainClock.advanceTimeBy(320)
        ui.onNodeWithText("Antigravity").assertIsDisplayed()
        ui.onNode(hasText("小派") and hasAnyAncestor(isPopup())).performClick()
        ui.waitForIdle()
        assertEquals(listOf("pi"), opened.map { it.tool })
    }

    @Test @Config(qualifiers = "zh-rCN-w348dp-h720dp")
    fun singleWorkingMemberUsesASmallIconBelowTheLastReply() {
        posts = listOf(posts.first(), posts.last().copy(text = """
            ## 登录页检查结果

            已检查常用设备和深色模式，小屏幕下还有两处需要调整。

            - 错误提示和输入框之间需要留白
            - 键盘打开时要能看到提交按钮

            请 @小派 再检查一遍。
        """.trimIndent()))
        show(active = "run")
        face("pi").assertIsDisplayed().assertWidthIsEqualTo(24.dp)
        ui.onNodeWithTag("group_reply_member_pi").assertHasClickAction()
        progress().assertIsDisplayed()
        ui.captureGroupPreview("reply-single")
        face("pi").performTouchInput { click() }
        ui.waitForIdle()
        assertEquals(listOf("pi"), opened.map { it.tool })
    }

    @Test fun approvalStaysSeparateAndSingleMemberOpensDirectly() {
        speakers = members
        sessions = listOf(codex.copy(state = "approval"), pi.copy(state = "working"))
        show(active = "run")
        ui.onNodeWithText("等待审批", useUnmergedTree = true).assertIsDisplayed()
        face("codex").assertDoesNotExist()
        face("pi").assertIsDisplayed()
        progress().assertIsDisplayed()
        face("pi").performTouchInput { click() }
        ui.waitForIdle()
        assertEquals(listOf("pi"), opened.map { it.tool })
    }

    @Test fun approvalAndQuestionsPauseTheReplyMotion() {
        sessions = listOf(codex.copy(state = "approval"), pi.copy(state = "input"))
        speakers = listOf("codex", "pi")
        show(dark = true, active = "run")
        ui.onNodeWithText("等待审批", useUnmergedTree = true).assertIsDisplayed()
        ui.onNodeWithText("等待你回答", useUnmergedTree = true).assertIsDisplayed()
        progressRow().assertDoesNotExist()
        progress().assertDoesNotExist()
        ui.captureGroupPreview("reply-waiting")
    }

    @Test fun sendAndStopRemainDistinctWhileAnAgentIsWorking() {
        show(active = "running-question")
        ui.onNodeWithTag("composer_stop_button").assertExists()
        ui.onNodeWithTag("composer_steer_button").assertDoesNotExist()
        ui.onNode(hasSetTextAction()).performClick().performTextInput("改成75元，@小派 继续")
        ui.mainClock.advanceTimeBy(480)
        ui.onNodeWithTag("composer_steer_button").assertIsDisplayed()
        ui.onNodeWithTag("composer_stop_button").assertIsDisplayed()
        ui.onNodeWithText("小派 · 空闲").assertDoesNotExist()
        ui.captureGroupPreview("interject")
        ui.onNodeWithTag("composer_steer_button").performClick()
        assertEquals("send", sent.single().action)
        assertEquals("running-question", sent.single().continue_run_id)
        assertNotEquals(sent.single().continue_run_id, sent.single().request_id)
        assertEquals(listOf("pi"), sent.single().mentions)
        assertTrue(sent.single().allow_listeners)
        ui.onNodeWithTag("composer_stop_button").performClick()
        assertEquals("stop", sent.last().action)
        assertEquals("running-question", sent.last().request_id)
    }

    @Test fun oldResultAfterAmendmentIsLabelledOnlyOnce() {
        posts = listOf(posts.first(), AgentGroupPost(seq=2, author="human", kind="question", topic_seq=2,
            text="改成75元", continues_topic=1), posts[1].copy(seq=3, topic_seq=1), posts[2].copy(seq=4, topic_seq=2))
        show()
        ui.onAllNodesWithText("补充前的答复").assertCountEquals(1)
    }

    @Test fun repliesUseSessionSizesAndNoRepeatedMetadata() {
        show()
        progressRow().assertDoesNotExist()
        ui.onNodeWithTag("group_profile_pi").assertWidthIsEqualTo(22.dp)
        fun fontSize(text: String) = mutableListOf<TextLayoutResult>().also { layouts ->
            ui.onNodeWithText(text, useUnmergedTree = true)
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { assertTrue(it(layouts)) }
        }.single().layoutInput.style.fontSize
        assertEquals(15.sp, fontSize("小派"))
        assertEquals(16.sp, fontSize(posts[1].text))
        ui.onNodeWithText("demo-pi").assertDoesNotExist()
        ui.onNodeWithText("监督员", substring=true).assertDoesNotExist()
        ui.onNodeWithText("接话").assertDoesNotExist()
        ui.onAllNodesWithText("分享").assertCountEquals(2)
        ui.onAllNodesWithText("复制").assertCountEquals(2)
        val body = ui.onNodeWithText(posts[1].text).fetchSemanticsNode().boundsInRoot
        val author = ui.onNodeWithTag("group_profile_pi").fetchSemanticsNode().boundsInRoot
        assertEquals(author.left, body.left, 1f)
        ui.captureGroupPreview("conversation")
    }

    @Test fun userAndAgentMentionsReadTheLatestBindingAndOpenAtTheEnd() {
        show()
        linked = pi.copy(session_id="s-new", conversation_id="p2")
        sessions = listOf(pi, codex, linked)
        revision++
        clickMention(posts.first().text, "@小派")
        assertEquals(linked, opened.single())
        clickMention(posts[1].text, "@Codex")
        assertEquals(codex, opened.last())
        assertTrue(sent.isEmpty())
    }

    @Test fun mentionAndAuthorOpenTheSameSessionWhileReplyOnlyTargetsIt() {
        posts = listOf(posts.first().copy(text="核对这份结果。"), posts[1])
        show(dark=true)
        ui.captureGroupPreview("mention-dark")
        clickMention("@小派 核对这份结果。", "@小派")
        ui.onNodeWithText("小派").performClick()
        assertEquals(listOf(pi, pi), opened)
        ui.onNodeWithContentDescription("@ 小派").performClick()
        ui.onNodeWithTag("group_target_pi").assertIsOn()
        assertEquals(2, opened.size)
    }

    @Test fun noUnrelatedSessionIsOpenedWhenAMemberIsReboundOrOffline() {
        show()
        sessions = listOf(codex, pi.copy(conversation_id="wrong"), pi.copy(session_id="wrong"))
        clickMention(posts.first().text, "@小派")
        assertTrue(opened.isEmpty())
        assertTrue(sent.isEmpty())
    }

    @Test fun agentCodeMailAndLinksAreNotMemberActions() {
        posts = listOf(posts[1].copy(text = "联系 test@pi.dev，`@Pi` 和 [@Pi](https://example.org) 保持原样。请 @Codex 复核。"))
        show()
        val text = annotated(ui.onNodeWithText("联系 test@pi.dev", substring=true, useUnmergedTree=true))
        val links = text.getLinkAnnotations(0,text.length)
        assertEquals(1, links.count { it.item is LinkAnnotation.Clickable })
        assertEquals(1, links.count { it.item is LinkAnnotation.Url })
    }

    @Test fun mentionPrioritizesOneMemberAndAllowsReplies() {
        show()
        val field = ui.onNode(hasSetTextAction())
        field.performClick().performTextInput("请＠小派继续")
        ui.onNodeWithText("允许接话").assertIsDisplayed()
        ui.captureGroupPreview("mention-writing")
        ui.onNodeWithContentDescription("发送到群聊").performClick()
        assertEquals("请＠小派继续", sent.single().text)
        assertEquals(listOf("pi"), sent.single().mentions)
        assertEquals("小派", sent.single().display_names.single { it.tool == "pi" }.name)
        assertTrue(sent.single().allow_listeners)
        assertFalse(sent.single().brief)
    }

    @Test fun aHistoricalNameDoesNotMoveWhenReusedByAnotherMember() {
        val original = listOf(AgentGroupName(tool = "codex", name = "小派"), AgentGroupName(tool = "pi", name = "旧名"))
        posts = listOf(posts[0].copy(mentions = listOf("codex"), display_names = original),
            posts[2].copy(topic_seq = 1))
        show()
        clickMention(posts[0].text, "@小派")
        clickMention(posts[1].text, "@小派")
        assertEquals(listOf(codex, codex), opened)
    }

    @Test fun unlistedNamesInOpenDiscussionGoToModelsUnchanged() {
        show()
        val text = "这次请@上次帮我修登录的那位来看看"
        ui.onNode(hasSetTextAction()).performClick().performTextInput(text)
        ui.onNodeWithContentDescription("发送到群聊").performClick()
        assertEquals(text, sent.single().text)
        assertTrue(sent.single().mentions.isEmpty())
        assertTrue(sent.single().allow_listeners)
    }

    @Test fun turningDiscussionOffStillRestrictsTheRequestToTheExplicitTarget() {
        show()
        ui.onNode(hasSetTextAction()).performClick().performTextInput("请@小派看一下")
        ui.onNodeWithText("允许接话").performClick()
        ui.onNodeWithContentDescription("发送到群聊").performClick()
        assertEquals(listOf("pi"), sent.single().mentions)
        assertFalse(sent.single().allow_listeners)
        assertTrue(sent.single().brief)
    }

    @Test fun aFileReferenceNextToAMentionCannotBroadenAClosedDiscussion() {
        val text = "@Pi请看@src/App.kt"
        show()
        ui.onNode(hasSetTextAction()).performClick().performTextInput(text)
        ui.onNodeWithText("允许接话").performClick()
        ui.onNodeWithContentDescription("发送到群聊").performClick()
        val request = sent.single()
        assertEquals(text, request.text)
        assertEquals(listOf("pi"), request.mentions)
        assertFalse(request.allow_listeners)
        assertTrue(request.brief)
    }

    @Test fun aSettledQuestionWithoutAnyPublicReplyIsDistinguishableFromWaiting() {
        posts = listOf(posts.first())
        show()
        ui.onNodeWithText("本轮无人回复").assertIsDisplayed()
        assertTrue(sent.isEmpty())
    }

    @Test fun draggingHistoryDismissesFocusButProgrammaticScrollingKeepsTheDraftActive() {
        posts = (1L..30L).map { posts.first().copy(seq = it, text = "验收记录 $it", mentions = emptyList()) }
        show()
        ui.onNodeWithText("验收记录 30").assertIsDisplayed()
        val field = ui.onNode(hasSetTextAction())
        field.performClick().performTextInput("草稿保留")
        ui.mainClock.advanceTimeBy(480)
        val history = ui.onNode(hasScrollToIndexAction())
        history.performScrollToIndex(12)
        field.assertIsFocused()
        history.performTouchInput { swipeDown() }
        ui.mainClock.advanceTimeBy(800)
        field.assertIsNotFocused().assertTextContains("草稿保留")
        assertTrue(sent.isEmpty())
    }

    @Test fun returningFromMemberKeepsTheSameVisibleMessageWhenHistoryShifts() {
        posts = (1L..30L).map { posts.first().copy(seq = it, text = "记录 $it 请@小派核对。") }
        show(navigate = true)
        ui.onNode(hasSetTextAction()).performTextInput("回来继续")
        ui.mainClock.advanceTimeBy(480)
        ui.onNode(hasScrollToIndexAction()).performScrollToIndex(7)
        val anchor = posts[7].text
        val before = ui.onNodeWithText(anchor).fetchSemanticsNode().boundsInRoot.top
        clickMention(anchor, "@小派")
        ui.onNodeWithText("返回工作群").assertExists()
        posts = posts.drop(3) + posts.last().copy(seq = 31, text = "最新验收记录")
        revision++
        ui.onNodeWithText("返回工作群").performClick()
        ui.mainClock.advanceTimeBy(480)
        val after = ui.onNodeWithText(anchor).assertIsDisplayed().fetchSemanticsNode().boundsInRoot.top
        assertEquals(before, after, 1f)
        ui.onNode(hasSetTextAction()).assertTextContains("回来继续")
        ui.onNodeWithContentDescription("新消息").assertIsDisplayed().performClick()
        ui.mainClock.advanceTimeBy(1200)
        // 最后一条沿用结构化点名，原文没有手写名字，群消息会在开头补上收件人。
        ui.onNodeWithText("@小派 最新验收记录").assertIsDisplayed()
        assertTrue(sent.isEmpty())
    }

    @Test fun returningFromWorkKeepsTheDraftAndDoesNotBroadenRecipients() {
        show(navigate = true)
        ui.onNodeWithContentDescription("@ 小派").performClick()
        ui.onNode(hasSetTextAction()).performTextInput("把刚才的修改测一次")
        ui.onNodeWithText("允许接话").performClick()
        val file = PendingAttachment("sample", "content://synthetic/test", "模拟.txt", "text/plain", 12L, MediaKind.FILE)
        ui.runOnIdle { assertNull(draftMedia.addPicked(listOf(file))) }
        ui.onNode(hasText("小派") and hasContentDescription("进入原会话")).performClick()
        ui.onNodeWithText("返回工作群").assertExists()
        assertEquals(listOf(pi), opened)
        revision += 1
        posts += AgentGroupPost(seq=4, author="codex", kind="answer", text="刚补了验收记录。")
        ui.onNodeWithText("返回工作群").performClick()
        ui.mainClock.advanceTimeBy(480)
        ui.onNodeWithText("刚补了验收记录。").assertExists()
        ui.runOnIdle {
            assertEquals(listOf(file), draftMedia.pending.toList())
            draftMedia.remove(file)
        }
        ui.onNode(hasSetTextAction()).assertTextContains("把刚才的修改测一次")
        ui.onNodeWithTag("group_target_pi").assertExists()
        ui.onNodeWithContentDescription("发送到群聊").performClick()
        val request = sent.single()
        assertEquals("把刚才的修改测一次", request.text)
        assertEquals(listOf("pi"), request.mentions)
        assertEquals(revision, request.revision)
        assertFalse(request.allow_listeners)
    }
}
