package dev.ddgrcf.sidekick

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import dev.ddgrcf.sidekick.proto.v1.AgentGroup
import dev.ddgrcf.sidekick.proto.v1.AgentGroupMember
import dev.ddgrcf.sidekick.proto.v1.AgentGroupRequest
import dev.ddgrcf.sidekick.proto.v1.AgentGroupResponse
import dev.ddgrcf.sidekick.proto.v1.AgentGroupSession
import dev.ddgrcf.sidekick.ui.WorkstationGroups
import dev.ddgrcf.sidekick.ui.theme.SidekickTheme
import org.junit.Assert.assertEquals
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
class GroupInvitesUiTest {
    @get:Rule val compose = createComposeRule()
    private val sent = mutableListOf<AgentGroupRequest>()
    private val pi = AgentGroupSession(tool = "pi", session_id = "pi-first", conversation_id = "a",
        title = "网络排查", cwd = "/work/alpha", state = "idle", model = "demo-small")
    private val other = pi.copy(session_id = "pi-second", conversation_id = "b", cwd = "/work/beta")
    private val codex = AgentGroupSession(tool = "codex", session_id = "codex-live", conversation_id = "c",
        title = "验收脚本", cwd = "/work/check", state = "working")

    private fun open(existing: AgentGroup? = null, sessions: List<AgentGroupSession> = listOf(pi, codex)) {
        var room = existing
        val snapshot = AgentGroupResponse(available = listOf("codex", "pi", "claude"), sessions = sessions,
            profiles_supported = true, auto_sessions_supported = true)
        compose.setContent {
            SidekickTheme(darkTheme = false) {
                WorkstationGroups(bridge = "invite-test", request = { request ->
                    when (request.action) {
                        "list" -> snapshot.copy(groups = listOfNotNull(room))
                        "get" -> snapshot.copy(group = checkNotNull(room))
                        "create", "edit" -> {
                            sent += request
                            room = AgentGroup(id = room?.id ?: request.request_id, members = request.members,
                                profiles = request.profiles, name = request.name, revision = request.revision + 1, stage = "idle")
                            snapshot.copy(group = room)
                        }
                        else -> error("Unexpected group operation")
                    }
                }) {}
            }
        }
        if (existing == null) {
            compose.onNodeWithContentDescription("新建群聊").performClick()
            compose.mainClock.advanceTimeBy(600)
            compose.onNode(hasSetTextAction()).performTextInput("临时项目")
            compose.onNode(hasSetTextAction()).performImeAction()
            compose.onNodeWithText("从已有会话邀请").performClick()
        } else {
            compose.onNodeWithText(existing.name).performClick()
            compose.onNodeWithContentDescription("从已有会话邀请").performClick()
        }
        compose.mainClock.advanceTimeBy(500)
    }

    @Test fun inviteDirectlyThenUnlinkWithoutEndingTheSession() {
        open()
        compose.onNodeWithText(pi.title).performClick()
        compose.onNodeWithText("取消").performClick()
        compose.onNodeWithText("创建群聊").assertIsNotEnabled()
        compose.onNodeWithText("从已有会话邀请").performClick()
        compose.onNodeWithText(pi.title).assertIsOff()
        compose.onNodeWithText(pi.title).performClick().assertIsOn()
        compose.onNodeWithText(codex.title).performClick().assertIsOn()
        compose.captureGroupPreview("invite")
        compose.onNodeWithText("完成").performClick()
        compose.onNodeWithText("已选 2 位").assertExists()
        compose.runOnIdle { assertTrue(sent.isEmpty()) }
        compose.onNodeWithText("创建群聊").performClick()
        compose.onNodeWithContentDescription("管理群聊").performClick()
        compose.runOnIdle {
            val created = sent.single()
            assertEquals(listOf("pi", "codex"), created.members)
            assertEquals(listOf("pi-first", "codex-live"), created.profiles.map { it.session_id })
            assertTrue(created.profiles.all { !it.automatic && it.model.isBlank() })
        }
        compose.onNodeWithText("从已有会话邀请").performClick()
        compose.onNodeWithText(pi.title).assertIsOn().performClick().assertIsOff()
        compose.onNodeWithText("完成").performClick()
        compose.onNodeWithText("保存群聊").performClick()
        compose.runOnIdle {
            assertEquals(listOf("create", "edit"), sent.map { it.action })
            assertEquals(sent.first().members, sent.last().members)
            assertEquals(AgentGroupMember(tool = "pi"), sent.last().profiles.single { it.tool == "pi" })
            assertEquals("codex-live", sent.last().profiles.single { it.tool == "codex" }.session_id)
        }
    }

    @Test fun directInviteAddsAThirdMemberInOneSaveAndCancelDoesNothing() {
        val room = AgentGroup(id = "existing-room", name = "排查", members = listOf("codex", "claude"),
            revision = 6, stage = "idle")
        open(room)
        compose.onNodeWithText(pi.title).performClick()
        compose.onNodeWithText("取消").performClick()
        compose.onNodeWithContentDescription("从已有会话邀请").performClick()
        compose.onNodeWithText(pi.title).assertIsOff().performClick()
        compose.onNodeWithText("完成").performClick()
        compose.onNodeWithText("选择会话").assertDoesNotExist()
        compose.runOnIdle {
            val request = sent.single()
            assertEquals("edit", request.action)
            assertEquals(room.id, request.group_id)
            assertEquals(room.members + "pi", request.members)
            assertEquals(pi.session_id, request.profiles.single().session_id)
        }
    }

    @Test fun searchAndConfirmBeforeReplacingAWorkingSessionWithTheSameTitle() {
        val original = AgentGroupMember(tool = "pi", name = "小舟", role = "工程师", automatic = true,
            session_id = pi.session_id, conversation_id = pi.conversation_id)
        val room = AgentGroup(id = "existing-group", name = "项目协作", members = listOf("codex", "pi"),
            revision = 6, profiles = listOf(original), stage = "idle")
        open(room, listOf(pi, other, codex,
            codex.copy(session_id = "codex-two", conversation_id = "d"),
            codex.copy(session_id = "codex-three", conversation_id = "e")))
        compose.onNode(hasSetTextAction()).performTextInput("beta")
        compose.onNode(hasSetTextAction()).performImeAction()
        compose.onNodeWithText(pi.cwd).assertDoesNotExist()
        compose.onNodeWithText(other.cwd).assertIsOff().performClick()
        compose.onNodeWithText("取消").performClick()
        compose.onNodeWithText(other.cwd).assertIsOff().performClick()
        compose.onNodeWithText("更换会话").performClick()
        compose.onNodeWithText(other.cwd).assertIsOn()
        compose.onNodeWithText("完成").performClick()
        compose.onNodeWithText("保存群聊").assertDoesNotExist()
        compose.onNodeWithContentDescription("从已有会话邀请").assertIsDisplayed()
        compose.runOnIdle {
            val edit = sent.single()
            assertEquals(room.revision, edit.revision)
            assertEquals(room.members, edit.members)
            assertEquals(original.copy(session_id = other.session_id, conversation_id = other.conversation_id,
                automatic = false), edit.profiles.single())
        }
    }
}
