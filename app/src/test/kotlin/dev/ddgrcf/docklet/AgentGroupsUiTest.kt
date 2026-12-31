package dev.ddgrcf.docklet

import android.graphics.Insets
import android.view.WindowInsets
import android.view.WindowManager.LayoutParams
import androidx.compose.ui.test.*
import androidx.compose.runtime.*
import androidx.compose.material3.Text
import androidx.compose.material3.Button
import dev.ddgrcf.docklet.groups.GroupAttachments
import dev.ddgrcf.docklet.core.protocol.RpcRemoteException
import dev.ddgrcf.docklet.proto.v1.ErrorCode
import dev.ddgrcf.docklet.proto.v1.MediaPart
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.junit4.createComposeRule
import dev.ddgrcf.docklet.proto.v1.AgentGroup
import dev.ddgrcf.docklet.proto.v1.AgentGroupMember
import dev.ddgrcf.docklet.proto.v1.AgentGroupSession
import dev.ddgrcf.docklet.proto.v1.AgentGroupPost
import dev.ddgrcf.docklet.proto.v1.AgentGroupRequest
import dev.ddgrcf.docklet.proto.v1.AgentGroupResponse
import androidx.test.core.app.ApplicationProvider
import dev.ddgrcf.docklet.ui.AgentAvatarHub
import dev.ddgrcf.docklet.ui.AgentIdentities
import dev.ddgrcf.docklet.ui.AgentIdentity
import dev.ddgrcf.docklet.ui.AvatarSession
import dev.ddgrcf.docklet.ui.WorkstationGroups
import dev.ddgrcf.docklet.ui.ProjectGap
import dev.ddgrcf.docklet.ui.ProjectIconSlot
import dev.ddgrcf.docklet.ui.ProjectInset
import dev.ddgrcf.docklet.ui.TopBarHeight
import dev.ddgrcf.docklet.ui.WorkstationGroupAttachments
import dev.ddgrcf.docklet.ui.WorkstationGroupAvatars
import dev.ddgrcf.docklet.ui.theme.DockletTheme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "zh-rCN-w360dp-h720dp")
class AgentGroupsUiTest {
    @get:Rule val compose = createComposeRule()
    private val sent = mutableListOf<AgentGroupRequest>()
    private var remoteMembers: List<String>? = null
    private var deletedRemotely = false
    private var available: List<String>? = null
    private var beforeSend: () -> Unit = {}
    private var afterSend: suspend () -> Unit = {}

    private fun hostMedia() = WorkstationGroupAttachments(
        sendItem = { _, _, _ -> error("Unexpected upload") },
        fetchItem = { _, _ -> error("Unexpected download") },
    )

    private var opened: AgentGroupSession? = null
    private val task = AgentGroupSession(tool = "pi", session_id = "live-pi", conversation_id = "existing",
        title = "重连测试", model = "demo-small", state = "idle", models = listOf("demo-small", "demo-large"))

    private fun newGroup(dark: Boolean = false, tools: List<String> = listOf("codex", "claude", "pi")) {
        var created: AgentGroup? = null
        val snapshot = AgentGroupResponse(available = tools, sessions = listOf(task))
        compose.setContent {
            DockletTheme(darkTheme = dark) {
                WorkstationGroups(bridge = "test", openSession = { opened = it }, request = { command ->
                    when (command.action) {
                        "list" -> snapshot
                        "create" -> {
                            sent += command
                            beforeSend()
                            created = AgentGroup(id = command.request_id, name = command.name,
                                members = command.members, profiles = command.profiles, revision = 1, stage = "idle")
                            snapshot.copy(group = created)
                        }
                        "edit" -> {
                            sent += command
                            created = checkNotNull(created).copy(profiles = command.profiles, revision = command.revision + 1)
                            snapshot.copy(group = created)
                        }
                        "get" -> snapshot.copy(group = checkNotNull(created))
                        else -> error("Unexpected request")
                    }
                }) {}
            }
        }
        compose.onNodeWithContentDescription("新建群聊").performClick()
        compose.mainClock.advanceTimeBy(600)
    }

    @Test fun assignRolesAtCreationWithoutOpeningSettingsOrChangingTheSelection() {
        newGroup()
        compose.onNode(hasSetTextAction()).performTextInput("上新计划")
        compose.onNodeWithText("Codex").performClick()
        compose.onNodeWithText("Pi").performClick()
        compose.onNodeWithContentDescription("给Codex分配角色").performClick()
        compose.onNodeWithText("审批者").performClick()
        compose.onNodeWithContentDescription("给Pi分配角色").performClick()
        compose.onNodeWithText("执行者").performClick()
        compose.mainClock.advanceTimeBy(500)
        compose.onNodeWithText("已选 2 位").assertExists()
        preview("roles-create")
        compose.onNodeWithText("创建群聊").performClick()
        compose.runOnIdle {
            val command = sent.single()
            assertEquals("create", command.action)
            assertEquals(listOf("codex", "pi"), command.members)
            assertEquals(mapOf("codex" to "审批者", "pi" to "执行者"), command.profiles.associate { it.tool to it.role })
            assertTrue(command.profiles.all { it.session_id.isEmpty() && it.model.isEmpty() && it.name.isEmpty() })
        }
    }

    @Test @Config(qualifiers = "zh-rCN-w320dp-h568dp")
    fun narrowDarkCreationCanAssignCustomRoleWithoutLosingTheMemberOrGroupName() {
        newGroup(dark = true)
        compose.onNode(hasSetTextAction()).performTextInput("活动验收")
        compose.onNodeWithText("Codex").performScrollTo().performClick()
        compose.onNodeWithText("Claude").performScrollTo().performClick()
        compose.onNodeWithContentDescription("给Codex分配角色").performScrollTo().performClick()
        compose.onNodeWithText("产品经理").performClick()
        compose.onNodeWithContentDescription("给Claude分配角色").performScrollTo().performClick()
        compose.onNodeWithText("自定义职责").performClick()
        compose.mainClock.advanceTimeBy(420)
        compose.onAllNodes(hasSetTextAction()).onLast().performTextInput("核实报价并说明风险")
        compose.onNodeWithText("产品经理").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("创建群聊").assertIsEnabled().assertIsDisplayed()
        preview("roles-narrow")
        compose.onNodeWithText("创建群聊").performClick()
        compose.runOnIdle {
            val created = sent.single()
            assertEquals("活动验收", created.name)
            assertEquals(mapOf("codex" to "产品经理", "claude" to "核实报价并说明风险"),
                created.profiles.associate { it.tool to it.role })
        }
    }

    @Test fun createGroupSelectsOnlyInvitedMembers() {
        newGroup()
        preview("new-empty")
        compose.onNode(hasSetTextAction()).performTextInput("周末计划")
        compose.onNode(hasSetTextAction()).performImeAction()
        compose.onNodeWithText("Claude").performClick().assertIsOn()
        compose.onNodeWithText("创建群聊").assertIsNotEnabled()
        compose.onNodeWithText("Codex").performClick().assertIsOn()
        compose.onNodeWithText("已选 2 位").assertIsDisplayed()
        compose.mainClock.advanceTimeBy(350)
        preview("new-selected")
        compose.onNodeWithText("创建群聊").performClick()
        compose.onNodeWithContentDescription("管理群聊").assertIsDisplayed()
        compose.runOnIdle {
            val request = sent.single()
            assertEquals("周末计划", request.name)
            assertEquals(listOf("claude", "codex"), request.members)
            assertTrue(request.request_id.isNotBlank())
        }
    }

    @Test fun memberToolRestrictionsRoundTripAndKeepAnEmptyListDistinctFromDefaultAccess() {
        newGroup()
        compose.onNode(hasSetTextAction()).performTextInput("权限测试")
        compose.onNodeWithText("Codex").performClick()
        compose.onNodeWithText("Pi").performClick()
        compose.onNodeWithContentDescription("Pi 的成员设置").performClick()
        compose.onNodeWithText("限制 Pi 可用工具").performScrollTo().assertIsOff().performClick()
        val field = compose.onNodeWithText("允许的工具名")
        field.performScrollTo().performTextInput("read, read")
        compose.onNodeWithText("完成").assertIsNotEnabled()
        field.performTextReplacement("read，edit")
        compose.onNodeWithText("重连测试").performScrollTo().performClick()
        compose.onNodeWithText("完成").performClick()
        compose.onNodeWithContentDescription("Codex 的成员设置").performClick()
        compose.onNodeWithText("仅审批模式接单").performScrollTo().assertIsOff().performClick()
        compose.onNodeWithText("允许的工具名").assertDoesNotExist()
        compose.onNodeWithText("完成").performClick()
        compose.onNodeWithText("创建群聊").performClick()
        compose.onNodeWithContentDescription("管理群聊").performClick()
        compose.runOnIdle {
            val profiles = sent.single().profiles
            val pi = profiles.single { it.tool == "pi" }
            assertEquals(task.conversation_id, pi.conversation_id)
            assertTrue(pi.restrict_tools)
            assertEquals(listOf("read", "edit"), pi.allowed_tools)
            assertTrue(profiles.single { it.tool == "codex" }.require_approval_mode)
        }
        compose.onNodeWithContentDescription("Pi 的成员设置").performClick()
        compose.onNodeWithText("限制 Pi 可用工具").performScrollTo().assertIsOn()
        field.performScrollTo().assertTextContains("read, edit").performTextClearance()
        compose.onNodeWithText("完成").performClick()
        compose.onNodeWithText("禁用全部工具", substring = true).assertExists()
        compose.onNodeWithText("保存群聊").performClick()
        compose.runOnIdle {
            val pi = sent.last().profiles.single { it.tool == "pi" }
            assertTrue(pi.restrict_tools)
            assertTrue(pi.allowed_tools.isEmpty())
            assertEquals(task.conversation_id, pi.conversation_id)
        }
    }

    @Test fun linkAnExistingSessionAndUnlinkWithoutClosingItOrChangingItsModel() {
        newGroup()
        compose.onNode(hasSetTextAction()).performTextInput("稳定性排查")
        compose.onNodeWithText("Codex").performClick()
        compose.onNodeWithText("Pi").performClick()
        compose.onNodeWithContentDescription("Codex 的成员设置").performClick()
        compose.onNodeWithText("群内称呼").performTextInput("小林")
        compose.onNodeWithText("职责").performTextInput("审核员")
        compose.onNodeWithText("模型 ID").performTextInput("demo-review")
        compose.onNodeWithText("完成").performClick()
        compose.onNodeWithContentDescription("Pi 的成员设置").performClick()
        compose.mainClock.advanceTimeBy(450)
        preview("profile")
        compose.onNodeWithText("重连测试").performScrollTo().performClick()
        compose.onNodeWithText("模型 ID").assertDoesNotExist()
        compose.onNodeWithText("完成").performClick()
        compose.onNodeWithText("创建群聊").performClick()
        compose.onNodeWithContentDescription("管理群聊").performClick()
        compose.runOnIdle {
            val req = sent.single()
            val reviewer = req.profiles.single { it.tool == "codex" }
            assertEquals("小林", reviewer.name)
            assertEquals("审核员", reviewer.role)
            assertEquals("demo-review", reviewer.model)
            val pi = req.profiles.single { it.tool == "pi" }
            assertEquals("existing", pi.conversation_id)
            assertTrue(pi.model.isEmpty())
        }
        compose.onNodeWithContentDescription("Pi 的成员设置").performClick()
        compose.onNodeWithText("重连测试").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(task, opened) }
        compose.onNodeWithText("解除关联，保留原会话").performScrollTo().performClick()
        compose.onNodeWithText("完成").performClick()
        compose.onNodeWithText("保存群聊").performClick()
        compose.runOnIdle {
            assertEquals(listOf("create", "edit"), sent.map { it.action })
            assertTrue(sent.last().profiles.single { it.tool == "pi" }.session_id.isBlank())
        }
    }

    @Test fun groupNameValidationAndRetryKeepTheSelectionAndRequestId() {
        newGroup(dark = true)
        for (tool in listOf("Pi", "Codex", "Claude")) compose.onNodeWithText(tool).performClick()
        val field = compose.onNode(hasSetTextAction())
        val create = compose.onNodeWithText("创建群聊")
        field.performTextReplacement("   ")
        create.assertIsNotEnabled()
        field.performTextReplacement("群".repeat(41))
        compose.onNodeWithText("群名过长", substring = true).assertIsDisplayed()
        create.assertIsNotEnabled()
        field.performTextReplacement("群".repeat(40))
        create.assertIsEnabled()
        compose.onNodeWithContentDescription("清空群名").performClick()
        create.assertIsNotEnabled()
        field.performTextReplacement("  周末计划  ")
        field.performImeAction()
        compose.onNodeWithText("已选 3 位").assertIsDisplayed()
        compose.mainClock.advanceTimeBy(500)
        preview("new-dark")
        beforeSend = { error("No receipt") }
        create.performClick()
        compose.onNodeWithText("操作未确认", substring = true).assertIsDisplayed()
        compose.onAllNodes(isOn()).assertCountEquals(3)
        beforeSend = {}
        create.performClick()
        compose.onNodeWithContentDescription("管理群聊").assertIsDisplayed()
        compose.runOnIdle {
            assertEquals(2, sent.size)
            assertEquals(sent.first(), sent.last())
            assertEquals("周末计划", sent.last().name)
        }
    }

    @Test @Config(qualifiers = "zh-rCN-w320dp-h432dp")
    fun compactGroupSheetKeepsActionsVisibleAndDropsCancelledDrafts() {
        newGroup()
        compose.onNode(hasSetTextAction()).performTextInput("草稿")
        compose.onNodeWithText("Claude").performScrollTo().performClick()
        compose.onNodeWithText("Pi").performScrollTo().performClick()
        compose.onNodeWithText("创建群聊").assertIsDisplayed().assertIsEnabled()
        compose.onNodeWithText("取消").performClick()
        compose.onNodeWithContentDescription("新建群聊").performClick()
        compose.onAllNodes(isOn()).assertCountEquals(0)
        compose.onNodeWithText("草稿").assertDoesNotExist()
        compose.onNodeWithText("创建群聊").assertIsNotEnabled()
        compose.runOnIdle { assertTrue(sent.isEmpty()) }
    }

    @Test fun workstationWithOneToolExplainsWhyCreationIsDisabled() {
        newGroup(tools = listOf("pi"))
        compose.onNodeWithText("工作站上至少", substring = true).assertIsDisplayed()
        compose.onNodeWithText("创建群聊").assertIsNotEnabled()
    }

    @Test fun linkedMemberOpensTheOriginalSessionAndSupervisorUsesTheirPublicName() {
        openRoom(false, linked = true)
        compose.mainClock.advanceTimeBy(500)
        compose.onAllNodesWithText("小林").onLast().assertIsDisplayed()
        compose.onNodeWithContentDescription("进入原会话").assertIsDisplayed()
        preview("linked")
        compose.onNodeWithContentDescription("进入原会话").performClick()
        compose.runOnIdle { assertEquals(task, opened) }
        compose.onNode(hasSetTextAction()).performTextInput("请@小林再看看")
        compose.onNodeWithContentDescription("发送到群聊").performClick()
        compose.onNodeWithText("@小林").assertDoesNotExist()
        compose.runOnIdle { assertEquals(listOf("codex"), sent.single().mentions) }
    }

    @Test fun linkedAvatarUsesOnlyTheActualConversationInBothDirections() {
        val store = AgentIdentities(ApplicationProvider.getApplicationContext(), "test")
        val canonical = AvatarSession("pi", task.conversation_id, task.session_id).key
        val old = AvatarSession.member("synthetic-001", "pi")
        store.save(canonical, AgentIdentity("pi", 2, "阿青"))
        store.save(old, AgentIdentity("pi", 4, "旧副本"))
        openRoom(false, linked = true)
        compose.onNodeWithTag("group_profile_pi").assertContentDescriptionContains("阿青")
        compose.onNodeWithText("旧副本").assertDoesNotExist()
        compose.runOnIdle { store.save(canonical, AgentIdentity("pi", 5, "阿蓝")) }
        compose.onNodeWithTag("group_profile_pi").assertContentDescriptionContains("阿蓝").performClick()
        compose.onNodeWithText("保存").performClick()
        compose.runOnIdle {
            assertEquals("阿蓝", store.getOrNull(canonical)?.name)
            assertEquals(5, store.getOrNull(canonical)?.portrait)
            assertTrue(sent.isEmpty())
        }
    }

    @Test fun linkedMemberStaysDefaultUntilTheUserChoosesAnAvatarInChat() {
        val store = AgentIdentities(ApplicationProvider.getApplicationContext(), "test")
        val canonical = AvatarSession("pi", task.conversation_id, task.session_id).key
        val placeholder = AvatarSession.member("synthetic-001", "pi")
        openRoom(false, linked = true)
        compose.runOnIdle {
            assertEquals(null, store.getOrNull(canonical))
            assertEquals(null, store.getOrNull(placeholder))
        }
        compose.onNodeWithTag("group_profile_pi").performClick()
        compose.onNodeWithText("保存").performClick()
        compose.runOnIdle {
            assertEquals("Pi", store.getOrNull(canonical)?.name)
            assertEquals(null, store.getOrNull(placeholder))
            assertTrue(sent.isEmpty())
        }
    }

    @Test fun creatingGroupCanChooseAvatarBeforeSavingWithoutTouchingAnotherSession() {
        newGroup()
        compose.onNode(hasSetTextAction()).performTextInput("头像测试")
        compose.onNodeWithText("Pi").performClick()
        compose.onNodeWithText("Codex").performClick()
        compose.onNodeWithTag("group_profile_pi").performTouchInput { click() }
        compose.onNodeWithTag("avatar_inspector").assertExists()
        compose.onNodeWithText("保存").performClick()
        compose.runOnIdle {
            val store = AgentIdentities(ApplicationProvider.getApplicationContext(), "test")
            assertTrue(store.neighbors("").isEmpty())
            assertTrue(sent.isEmpty())
        }
        compose.onNodeWithText("创建群聊").performClick()
        compose.onNodeWithContentDescription("管理群聊").assertIsDisplayed()
        compose.runOnIdle {
            val store = AgentIdentities(ApplicationProvider.getApplicationContext(), "test")
            val group = sent.single().request_id
            assertEquals("Pi", store.getOrNull(AvatarSession.member(group, "pi"))?.name)
            assertEquals(null, store.getOrNull(AvatarSession.member(group, "codex")))
        }
    }

    @Test fun recentRoomsShowPublicPreviewsAndLinkToInvitesWithoutExtraMenus() {
        val now = System.currentTimeMillis()
        val old = AgentGroup(id = "room-weekend", name = "周末计划", updated_unix_ms = now - 3_600_000,
            members = listOf("pi", "codex"), stage = "idle", posts = listOf(
                AgentGroupPost(author = "pi", kind = "answer", text = "周六上午去骑车，午饭在江边吃。")))
        val current = old.copy(id = "room-review", name = "版本验收", updated_unix_ms = now,
            members = listOf("codex", "claude", "pi"), run_id = "run", stage = "answer", speakers = listOf("pi"),
            posts = listOf(AgentGroupPost(author = "codex", kind = "answer", text = "我来检查登录和断线重连的测试结果。")))
        compose.setContent {
            DockletTheme(darkTheme = false) {
                WorkstationGroups(bridge = "test", request = { cmd ->
                    AgentGroupResponse(groups = listOf(old, current), available = current.members,
                        sessions = listOf(task),
                        group = old.takeIf { cmd.action == "get" })
                }) {}
            }
        }
        compose.onNodeWithText("Pi：周六上午去骑车", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Pi · 执行中").assertIsDisplayed()
        assertTrue(compose.onNodeWithText("版本验收").fetchSemanticsNode().boundsInWindow.top <
            compose.onNodeWithText("周末计划").fetchSemanticsNode().boundsInWindow.top)
        val title = compose.onNodeWithText("版本验收", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val header = compose.onNodeWithText("Agent 群聊", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        with(compose.density) {
            assertEquals((ProjectInset + ProjectIconSlot + ProjectGap).toPx(), title.left, 1f)
            assertEquals(TopBarHeight.toPx() / 2, header.center.y, 1f)
        }
        preview("inbox")
        compose.runOnIdle {
            assertEquals(null, AgentAvatarHub.peek("test", AvatarSession.member(old.id, "pi")))
        }
        compose.onNodeWithText("周末计划").performClick()
        compose.onNodeWithContentDescription("从已有会话邀请").performClick()
        compose.onNodeWithText("选择会话").assertIsDisplayed()
        compose.onNodeWithText("重连测试").assertIsDisplayed()
        compose.runOnIdle {
            val sessionKey = AvatarSession(task.tool, task.conversation_id, task.session_id).key
            assertEquals(null, AgentIdentities(ApplicationProvider.getApplicationContext(), "test").getOrNull(sessionKey))
        }
    }

    @Test fun singleGroupUsesTheLastPublicMessageAndShowsPendingApprovals() {
        val room = AgentGroup(id = "room-first", name = "移动端联调",
            members = listOf("pi", "codex"), stage = "answer", run_id = "new", speakers = listOf("pi"),
            profiles = listOf(AgentGroupMember(tool = "pi", session_id = task.session_id,
                conversation_id = task.conversation_id, automatic = true)),
            posts = listOf(AgentGroupPost(author = "human", kind = "question", text = "看看新版的输入框，键盘展开时还有没有留白？")))
        compose.setContent {
            DockletTheme(darkTheme = true) {
                WorkstationGroups(bridge = "test", request = {
                    AgentGroupResponse(groups = listOf(room), available = room.members, sessions = listOf(task.copy(state = "approval")))
                }) {}
            }
        }
        compose.onNodeWithText("你：看看新版", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Pi · 等待审批").assertIsDisplayed()
        compose.onNodeWithText(task.title).assertDoesNotExist()
        compose.onNodeWithText("新建").assertIsDisplayed()
        preview("inbox-dark")
    }

    private fun openRoom(
        dark: Boolean, media: GroupAttachments? = hostMedia(), silent: String? = null,
        linked: Boolean = false,
    ) {
        var room = AgentGroup(id = "synthetic-001", name = "周末计划", members = listOf("codex", "claude", "pi"),
            revision = 3, stage = "idle", posts = listOf(
                AgentGroupPost(seq = 1, kind = "question", author = "human", text = "周末想出去走走，又怕下雨，有想法吗？"),
                AgentGroupPost(seq = 2, kind = "answer", author = "codex", text = "去江边骑车怎么样？上午人少，骑完刚好去吃午饭。"),
                AgentGroupPost(seq = 3, kind = "answer", author = "claude", text = "江边那家书店也不错，下雨就进去坐坐。开窗能看到江景。"),
                AgentGroupPost(seq = 4, kind = "answer", author = "pi", text = "书店附近有共享单车，到了再看天气决定就行。"),
                AgentGroupPost(seq = 5, kind = "review", author = "codex", text = "那就约在书店门口吧，晴天骑车，雨天看书。"),
            ))
        if (linked) room = room.copy(profiles = listOf(
            AgentGroupMember(tool = "codex", name = "小林", role = "规划师", model = "demo-review"),
            AgentGroupMember(tool = "pi", session_id = task.session_id, conversation_id = task.conversation_id),
        ))
        if (silent != null) room = room.copy(posts = room.posts.filterNot { it.author == silent })
        compose.setContent {
            DockletTheme(darkTheme = dark) {
                WorkstationGroups(bridge = "test", openSession = { opened = it }, attachments = media?.let { mock -> { _ -> mock } }, request = { command ->
                    when (command.action) {
                        "list" -> AgentGroupResponse(groups = if (deletedRemotely) emptyList() else listOf(room))
                        "get" -> {
                            if (deletedRemotely) throw RpcRemoteException(ErrorCode.ERROR_CODE_NOT_FOUND.name, "missing")
                            remoteMembers?.let { room = room.copy(members = it, revision = room.revision + 1) }
                            AgentGroupResponse(group = room, available = available ?: room.members, sessions = if (linked) listOf(task) else emptyList())
                        }
                        "send", "stop" -> {
                            sent += command
                            room = if (command.action == "send") {
                                beforeSend()
                                val nextSeq = (room.posts.maxOfOrNull { it.seq } ?: 0L) + 1L
                                val q = AgentGroupPost(
                                    seq = nextSeq, kind = "question", author = "human",
                                    text = command.text, topic_seq = nextSeq,
                                    attachments = command.attachment_ids.map { MediaPart(media_id = it, filename = "合成图.png") },
                                    mentions = command.mentions, request_id = command.request_id,
                                )
                                room.copy(revision = 4, stage = "answer", run_id = command.request_id, speakers = command.mentions.ifEmpty { room.members }, posts = room.posts + q)
                            } else room.copy(revision = 5, stage = "stopped", run_id = "")
                            if (command.action == "send") afterSend()
                            AgentGroupResponse(group = room, available = room.members, sessions = if (linked) listOf(task) else emptyList())
                        }
                        else -> error("Unexpected request")
                    }
                }) {}
            }
        }
        compose.onNodeWithText("周末计划").performClick()
        compose.onNodeWithTag("group_profile_pi").assertExists()
        compose.onNodeWithTag("group_room_island").assertDoesNotExist()
        compose.onNodeWithTag("room_playfield").assertDoesNotExist()
        compose.onNodeWithContentDescription("伙伴圆盘").assertDoesNotExist()
        compose.onNodeWithContentDescription("伙伴活动").assertDoesNotExist()
        compose.onNodeWithText("汇总与分工").assertDoesNotExist()
    }

    private class DraftMedia(private val transfer: suspend () -> List<String>) : GroupAttachments {
        override var draftKeys by mutableStateOf(emptyList<String>())
        override val selecting = false
        var invalidations = 0
        @Composable override fun Picker(enabled: Boolean) {
            Button({ draftKeys = listOf("local") }, enabled = enabled) { Text("+") }
        }
        @Composable override fun Draft(enabled: Boolean) { if (draftKeys.isNotEmpty()) Text("本地预览") }
        @Composable override fun Message(part: MediaPart) { Text(part.filename) }
        override suspend fun upload() = transfer()
        override fun invalidateReceipts() { invalidations++ }
        override fun clear() { draftKeys = emptyList() }
    }

    @Test fun cancellingUploadKeepsDraftAndCannotCancelCommitOrStartASecondDiscussion() {
        var attempts = 0
        val media = DraftMedia {
            if (++attempts == 1) awaitCancellation()
            listOf("agf-test")
        }
        val committed = CompletableDeferred<Unit>()
        afterSend = {
            committed.await()
            error("synthetic lost response")
        }
        openRoom(false, media)
        compose.onNodeWithText("+").performClick()
        compose.onNode(hasSetTextAction()).performTextInput("合成草稿")
        compose.mainClock.advanceTimeBy(300)
        compose.onNodeWithContentDescription("发送到群聊").performClick()
        compose.onNodeWithContentDescription("取消上传").performClick()
        compose.runOnIdle { assertTrue(sent.isEmpty()) }
        compose.onNodeWithText("本地预览").assertExists()
        compose.onNode(hasSetTextAction()).assertTextContains("合成草稿")
        compose.onNodeWithContentDescription("发送到群聊").performClick()
        compose.onNodeWithContentDescription("取消上传").assertDoesNotExist()
        compose.onNodeWithContentDescription("停止讨论").assertDoesNotExist()
        compose.onNodeWithContentDescription("返回").assertIsNotEnabled()
        compose.runOnIdle { committed.complete(Unit) }
        compose.mainClock.advanceTimeBy(4000)
        compose.onNodeWithContentDescription("停止讨论").assertExists()
        compose.onNodeWithText("本地预览").assertDoesNotExist()
        compose.onNodeWithText("合成图.png").assertExists()
        compose.runOnIdle {
            assertEquals(2, attempts)
            assertEquals("send", sent.single().action)
            assertEquals("合成草稿", sent.single().text)
        }
    }

    @Test fun onlyRejectedReceiptsAreInvalidatedOnCommitFailure() {
        val media = DraftMedia { listOf("agf-test") }
        beforeSend = {
            when (sent.size) {
                1 -> throw RpcRemoteException(ErrorCode.ERROR_CODE_UNAVAILABLE.name, "synthetic revision conflict")
                2 -> throw RpcRemoteException(ErrorCode.ERROR_CODE_INVALID_ARGUMENT.name, "synthetic restart")
                else -> Unit
            }
        }
        openRoom(false, media)
        compose.onNodeWithText("+").performClick()
        compose.mainClock.advanceTimeBy(300)
        compose.onNodeWithContentDescription("发送到群聊").performClick()
        compose.runOnIdle { assertEquals(0, media.invalidations) }
        compose.onNodeWithContentDescription("发送到群聊").performClick()
        compose.runOnIdle { assertEquals(1, media.invalidations) }
        compose.onNodeWithText("本地预览").assertExists()
        compose.onNodeWithContentDescription("发送到群聊").performClick()
        compose.runOnIdle {
            assertEquals(3, sent.size)
            assertEquals(1, sent.map { it.request_id }.distinct().size)
        }
    }

    @Test fun attachmentOnlySendUsesReceiptsAndRetainsDraftOnFailure() {
        var attempts = 0
        val media = DraftMedia {
            if (++attempts == 1) error("synthetic upload error")
            listOf("agf-test")
        }
        openRoom(false, media)
        compose.onNodeWithText("+").performClick()
        compose.mainClock.advanceTimeBy(300)
        compose.onNode(hasSetTextAction()).performClick().performTextInput("@")
        compose.onNodeWithTag("group_target_pi").performClick()
        compose.onNodeWithContentDescription("管理群聊").performClick()
        compose.onNodeWithContentDescription("返回").performClick()
        compose.onNodeWithText("本地预览").assertExists()
        compose.onNodeWithContentDescription("发送到群聊").performClick()
        compose.onNodeWithText("本地预览").assertExists()
        compose.runOnIdle { assertTrue(sent.isEmpty()) }
        compose.onNodeWithContentDescription("发送到群聊").performClick()
        compose.mainClock.advanceTimeBy(400)
        compose.onNodeWithText("合成图.png").assertExists()
        compose.onNodeWithText("本地预览").assertDoesNotExist()
        compose.runOnIdle {
            assertEquals(listOf("agf-test"), sent.single().attachment_ids)
            assertEquals(listOf("pi"), sent.single().mentions)
            assertEquals("", sent.single().text)
        }
    }

    @Test fun receivedPhotoLoadsFromGroupReceiptAndOpensInTheSharedPreview() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val directory = java.io.File(context.cacheDir, "docklet_media").apply { mkdirs() }
        val file = java.io.File(directory, "group-synthetic.png")
        val image = android.graphics.Bitmap.createBitmap(48, 32, android.graphics.Bitmap.Config.ARGB_8888)
        image.eraseColor(android.graphics.Color.BLUE)
        file.outputStream().use { image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        val part = MediaPart(media_id = "agf-synthetic", filename = "test-only.png", mime_type = "image/png",
            kind = dev.ddgrcf.docklet.proto.v1.MediaKind.MEDIA_KIND_IMAGE, size_bytes = file.length())
        var requests = 0
        val host = WorkstationGroupAttachments(
            sendItem = { _, _, _ -> error("Unexpected upload") },
            fetchItem = { requested, _ ->
                assertEquals(part.media_id, requested.media_id)
                requests++
                file
            },
        )
        compose.setContent { DockletTheme(darkTheme = false) { host.Message(part) } }
        compose.mainClock.advanceTimeBy(600)
        compose.onNodeWithContentDescription(part.filename).performClick()
        compose.waitUntil(6000) { compose.onAllNodes(isDialog()).fetchSemanticsNodes().isNotEmpty() }
        compose.runOnIdle { assertEquals(1, requests) }
        file.delete()
    }

    @Test fun missingMediaProviderHidesAttachmentPicker() {
        openRoom(false, null)
        compose.onNodeWithContentDescription("添加附件").assertDoesNotExist()
        compose.onNodeWithText("发消息，输入 @ 提及成员").assertIsDisplayed()
    }

    @Test fun pickerOffersTheSameMediaKindsAsSessionChat() {
        openRoom(false)
        compose.onNodeWithContentDescription("添加附件").performClick()
        compose.mainClock.advanceTimeBy(300)
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        listOf(R.string.docklet_image, R.string.docklet_video, R.string.docklet_audio, R.string.docklet_file).forEach {
            compose.onNodeWithText(context.getString(it)).assertExists()
        }
    }

    @Test fun chooseMemberAndSendToOnlyThatMember() {
        openRoom(false)
        compose.onNodeWithText("@Pi").assertDoesNotExist()
        compose.onNodeWithText("允许接话").assertDoesNotExist()
        compose.onNodeWithContentDescription("发送到群聊").assertIsNotEnabled()
        preview("idle")
        val lastMessage = compose.onNodeWithText("那就约在书店", substring = true)
        val originalHeight = lastMessage.fetchSemanticsNode().boundsInRoot.height
        compose.onNode(hasSetTextAction()).performClick().performTextInput("@")
        compose.onNodeWithTag("group_target_pi").performClick()
        compose.onNode(hasSetTextAction()).performTextInput("附近有好吃的吗？")
        compose.onNodeWithText("允许接话").performClick()
        assertEquals(originalHeight, lastMessage.fetchSemanticsNode().boundsInRoot.height, 1f)
        preview("mention")
        compose.onNodeWithContentDescription("发送到群聊").performClick()
        compose.mainClock.advanceTimeBy(300)
        preview("typing")
        compose.runOnIdle {
            assertEquals(listOf("pi"), sent.single().mentions)
            assertFalse(sent.single().allow_listeners)
            assertEquals("synthetic-001", sent.single().group_id)
            assertEquals(3L, sent.single().revision)
            assertEquals("附近有好吃的吗？", sent.single().text)
        }
        compose.onNodeWithContentDescription("停止讨论").performClick()
        compose.runOnIdle {
            assertEquals("stop", sent.last().action)
            assertEquals(sent.first().request_id, sent.last().request_id)
        }
    }

    @Test fun mentionsUseOnlyTheSecondRowAndKeepTheRestOfTheMessage() {
        openRoom(false)
        fun rows() = compose.onNodeWithTag("composer_rows").fetchSemanticsNode().boundsInRoot.height
        val field = compose.onNode(hasSetTextAction())
        val idle = rows()
        field.performClick().assertIsFocused()
        compose.onNodeWithText("允许接话").assertIsDisplayed()
        val expanded = rows()
        assertTrue(expanded > idle)
        preview("focused")
        field.performTextInput("看看＠")
        compose.onNodeWithTag("group_target_codex").assertIsDisplayed()
        compose.onNodeWithTag("group_target_pi").assertIsDisplayed()
        preview("choose")
        assertEquals(expanded, rows(), 1f)
        compose.onNodeWithTag("group_target_pi").performClick().assertIsOn()
        field.assertIsFocused().assertTextContains("看看")
        assertEquals(expanded, rows(), 1f)
        field.performTextInput("这个")
        compose.onNodeWithContentDescription("发送到群聊").performClick()
        assertEquals(idle, rows(), 1f)
        compose.runOnIdle {
            assertEquals("看看这个", sent.single().text)
            assertEquals(listOf("pi"), sent.single().mentions)
        }
    }

    @Test fun tappingAnExistingReplyTargetsOnlyItsAuthorAndFocusesTheInput() {
        openRoom(false)
        compose.onNodeWithContentDescription("@ Pi").performClick()
        compose.onNodeWithTag("group_target_pi").assertIsOn()
        compose.onNode(hasSetTextAction()).assertIsFocused().performTextInput("继续")
        compose.onNodeWithContentDescription("发送到群聊").performClick()
        compose.runOnIdle { assertEquals(listOf("pi"), sent.single().mentions) }
    }

    @Test fun compactComposerExpandsWithoutLosingTheDraft() {
        openRoom(true)
        compose.onNode(hasSetTextAction()).performClick().performTextInput("十点见怎么样？")
        preview("expanded")
        compose.onNodeWithText("允许接话").performClick()
        compose.onNode(hasSetTextAction()).assertTextContains("十点见怎么样？")
        compose.onNodeWithContentDescription("发送到群聊").performClick()
        compose.runOnIdle {
            assertTrue(sent.single().brief)
            assertEquals(emptyList<String>(), sent.single().mentions)
        }
    }

    @Test
    @Config(sdk = [36], qualifiers = "zh-rCN-w347dp-h754dp-560dpi")
    fun groupKeyboardKeepsTheHeaderStillAndTheComposerAtTheImeEdge() {
        openRoom(false)
        val input = compose.onNode(hasSetTextAction())
        input.performClick().assertIsFocused()
        compose.onNodeWithText("允许接话").assertIsDisplayed()
        input.performTextInput("继续讨论")
        compose.mainClock.advanceTimeBy(400)
        val window = compose.runOnIdle {
            checkNotNull(org.robolectric.shadows.ShadowDialog.getShownDialogs().last { it.isShowing }.window)
        }
        // 全屏页由 Compose 处理键盘。系统再平移或缩窗会让标题移出屏幕、输入栏悬空。
        assertEquals(LayoutParams.SOFT_INPUT_ADJUST_NOTHING,
            window.attributes.softInputMode and LayoutParams.SOFT_INPUT_MASK_ADJUST)
        val decor = window.decorView
        val density = decor.resources.displayMetrics.density
        val nav = (24 * density).toInt()
        val status = (32 * density).toInt()
        fun insets(ime: Int) {
            compose.runOnIdle {
                decor.dispatchApplyWindowInsets(WindowInsets.Builder()
                    .setInsets(WindowInsets.Type.statusBars(), Insets.of(0, status, 0, 0))
                    .setInsets(WindowInsets.Type.navigationBars(), Insets.of(0, 0, 0, nav))
                    .setInsets(WindowInsets.Type.ime(), Insets.of(0, 0, 0, ime))
                    .setVisible(WindowInsets.Type.ime(), ime > 0)
                    .build())
            }
            compose.mainClock.advanceTimeBy(400)
        }
        fun titleTop() = compose.onNodeWithText("周末计划").fetchSemanticsNode().boundsInWindow.top
        fun controlsBottom() = compose.onNodeWithContentDescription("添加附件")
            .fetchSemanticsNode().boundsInWindow.bottom
        insets(0)
        val top = titleTop()
        val bottom = controlsBottom()
        assertTrue(top >= status)
        assertTrue(decor.height - bottom - nav in 0f..(16 * density))
        for (ime in listOf(991, 730, 0)) {
            insets(ime)
            assertEquals(top, titleTop(), 1f)
            assertEquals(bottom - (maxOf(ime, nav) - nav), controlsBottom(), 1f)
        }
        input.assertTextContains("继续讨论").performTextClearance()
        input.assertIsFocused()
        compose.onNodeWithText("允许接话").assertIsDisplayed()
        insets(991)
        val single = controlsBottom()
        input.performTextInput("继续讨论")
        compose.onNodeWithText("允许接话").assertExists()
        compose.onNodeWithContentDescription("发送到群聊").performClick()
        compose.mainClock.advanceTimeBy(450)
        compose.onNodeWithText("允许接话").assertDoesNotExist()
        compose.onNodeWithContentDescription("停止讨论").assertIsDisplayed()
        assertEquals(single, controlsBottom(), 1f)
        assertEquals(top, titleTop(), 1f)
    }

    @Test fun companionPreviewIsOnlyOpenedInsideTheMemberEditor() {
        val store = AgentIdentities(ApplicationProvider.getApplicationContext(), "test")
        val privateKey = AvatarSession("pi", "synthetic-001", "").key
        store.save(privateKey, AgentIdentity("pi", 1, "Private"))
        openRoom(false)
        // 早期发言可能只剩正文露在屏幕上，直接点击最新一条可见回复的头像。
        compose.onAllNodesWithTag("group_profile_codex").onLast().assertIsDisplayed().performClick()
        compose.onNodeWithTag("avatar_inspector").assertExists()
        compose.onNodeWithTag("room_playfield").assertDoesNotExist()
        compose.onNodeWithText("伙伴圆盘").performClick()
        compose.onNodeWithText("Private").assertDoesNotExist()
        compose.onNodeWithText("切磋").assertIsEnabled().performClick()
        compose.mainClock.advanceTimeBy(300)
        compose.waitUntil(8000) { compose.onAllNodesWithTag("room_playfield").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("room_playfield").performTouchInput { click(percentOffset(.83f, .85f)) }
        compose.mainClock.advanceTimeBy(350)
        compose.onNodeWithText("返回编辑").performClick()
        compose.onNodeWithText("养成").performClick()
        compose.onNodeWithText("保存").performClick()
        compose.runOnIdle {
            assertTrue(sent.isEmpty())
            assertTrue(store.getOrNull(AvatarSession.member("synthetic-001", "codex")) != null)
            assertEquals("Private", store.getOrNull(privateKey)?.name)
            assertTrue(store.neighbors(privateKey).isEmpty())
        }
    }

    @Test fun timelineStartsWithTheFirstPostAndHasNoPinnedCompanions() {
        openRoom(false)
        val listing = compose.onNode(hasScrollToIndexAction())
        listing.performScrollToIndex(0)
        val first = compose.onNodeWithText("周末想出去走走", substring = true)
        val gap = first.fetchSemanticsNode().boundsInRoot.top - listing.fetchSemanticsNode().boundsInRoot.top
        assertTrue(gap in 0f..with(compose.density) { 36.dp.toPx() })
        compose.onNode(hasSetTextAction()).performClick()
        listing.performScrollToIndex(4)
        compose.onNodeWithTag("group_room_island").assertDoesNotExist()
        compose.onNodeWithText("那就约在书店", substring = true).assertIsDisplayed()
        compose.runOnIdle { assertTrue(sent.isEmpty()) }
    }

    @Test fun managingTheGroupCanEditASilentMemberWithoutChangingMembership() {
        openRoom(false, silent = "claude")
        compose.onNodeWithTag("group_profile_claude").assertDoesNotExist()
        compose.onNode(hasSetTextAction()).performClick().performTextInput("@")
        compose.onNodeWithTag("group_target_pi").performClick()
        compose.onNode(hasSetTextAction()).performTextInput("原来的问题")
        compose.onNodeWithContentDescription("管理群聊").performClick()
        compose.onAllNodes(isOn()).assertCountEquals(3)
        preview("avatar-members")
        compose.onNodeWithTag("group_profile_claude").performTouchInput { click() }
        compose.onNodeWithTag("avatar_inspector").assertExists()
        compose.onNodeWithText("保存").performClick()
        compose.onAllNodes(isOn()).assertCountEquals(3)
        compose.runOnIdle {
            val store = AgentIdentities(ApplicationProvider.getApplicationContext(), "test")
            assertEquals(null, store.getOrNull(AvatarSession.member("synthetic-001", "claude")))
            assertTrue(sent.isEmpty())
        }
        compose.onNodeWithContentDescription("返回").performClick()
        compose.onNode(hasSetTextAction()).assertTextContains("原来的问题")
        compose.onNodeWithContentDescription("发送到群聊").performClick()
        compose.runOnIdle { assertEquals(listOf("pi"), sent.single().mentions) }
    }

    @Test fun groupDeletedElsewhereClosesTheStaleComposerAndForgetsOnlyItsMembers() {
        val store = AgentIdentities(ApplicationProvider.getApplicationContext(), "test")
        val removed = AvatarSession.member("synthetic-001", "pi")
        val retained = AvatarSession.member("another", "pi")
        store.save(removed, AgentIdentity("pi", 5, "Momo"))
        store.save(retained, AgentIdentity("pi", 7, "Kiki"))
        openRoom(false)
        compose.runOnIdle { deletedRemotely = true }
        compose.mainClock.advanceTimeBy(4000)
        compose.onNodeWithContentDescription("发送到群聊").assertDoesNotExist()
        compose.onNodeWithContentDescription("新建群聊").assertExists()
        compose.runOnIdle {
            assertEquals(null, store.getOrNull(removed))
            assertEquals("Kiki", store.getOrNull(retained)?.name)
        }
    }

    @Test fun renamingAGroupCannotSilentlyRemoveAnUnavailableTool() {
        available = listOf("codex", "claude")
        openRoom(false)
        compose.onNodeWithContentDescription("管理群聊").performClick()
        compose.onNodeWithText("保存群聊").assertIsNotEnabled()
        // 点行尾的勾选图标，行中间有独立的角色选择器。
        compose.onNodeWithText("暂不可用", substring = true).assertIsOn()
            .performTouchInput { click(percentOffset(.93f, .5f)) }
        compose.onAllNodes(isOn()).assertCountEquals(2)
        compose.onNodeWithText("保存群聊").assertIsEnabled()
    }

    @Test fun aRemovedSpeakerMustBeExplicitlyDeselectedBeforeSending() {
        openRoom(false)
        compose.onNode(hasSetTextAction()).performClick().performTextInput("@")
        compose.onNodeWithTag("group_target_pi").performClick()
        compose.onNode(hasSetTextAction()).performTextInput("先看看")
        compose.runOnIdle { remoteMembers = listOf("codex", "claude") }
        compose.mainClock.advanceTimeBy(4000)
        compose.onNodeWithContentDescription("发送到群聊").assertIsNotEnabled()
        compose.onNodeWithTag("group_target_pi").performClick()
        compose.onNode(hasSetTextAction()).performTextInput("@")
        compose.onNodeWithTag("group_target_codex").performClick()
        compose.onNodeWithContentDescription("发送到群聊").performClick()
        compose.runOnIdle { assertEquals(listOf("codex"), sent.single().mentions) }
    }

    @Test fun messageAvatarEditsOnlyTheChosenCompanion() {
        openRoom(false)
        compose.onNodeWithTag("group_profile_pi").performClick()
        compose.onNodeWithTag("avatar_inspector").assertExists()
        compose.onNodeWithText("保存").performClick()
        compose.runOnIdle {
            val store = AgentIdentities(ApplicationProvider.getApplicationContext(), "test")
            assertEquals("Pi", store.getOrNull(AvatarSession.member("synthetic-001", "pi"))?.name)
            assertEquals(null, store.getOrNull(AvatarSession.member("synthetic-001", "claude")))
            assertTrue(sent.isEmpty())
        }
    }

    @Test fun nicknamesAreScopedToOneMemberAndWorkspace() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val store = AgentIdentities(context, "test")
        val member = AvatarSession.member("synthetic-001", "pi")
        store.save(member, AgentIdentity("pi", 1, "Sunny"))
        openRoom(false)
        compose.onAllNodesWithText("Sunny").assertCountEquals(1)
        compose.onAllNodesWithText("Claude").assertCountEquals(1)
        compose.onNodeWithTag("group_profile_pi").performClick()
        compose.onNodeWithTag("avatar_inspector").assertExists()
        compose.runOnIdle {
            val avatars = WorkstationGroupAvatars("test", store)
            assertTrue(avatars.name(AgentGroup(id = "elsewhere"), "pi") != "Sunny")
            assertTrue(avatars.name(AgentGroup(id = "synthetic-001"), "codex") != "Sunny")
            assertTrue(AgentIdentities(context, "other").getOrNull(member) == null)
            assertTrue(sent.isEmpty())
        }
    }

    private fun preview(name: String) = compose.captureGroupPreview(name)
}

// 可选的本地预览仅渲染测试构造的群消息。
internal fun androidx.compose.ui.test.junit4.ComposeContentTestRule.captureGroupPreview(name: String) {
    val destination = System.getenv("DOCKLET_GROUP_PREVIEW_DIR") ?: return
    runOnIdle {
        val windows = org.robolectric.shadows.ShadowDialog.getShownDialogs()
            .filter { it.isShowing }.map { checkNotNull(it.window).decorView }
        val root = windows.last()
        val bitmap = android.graphics.Bitmap.createBitmap(root.width, root.height, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bitmap)
        windows.forEach { it.draw(canvas) }
        java.io.File(destination, "$name.png").outputStream().use {
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
    }
}
