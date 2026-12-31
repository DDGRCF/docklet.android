package dev.ddgrcf.docklet.groups

import dev.ddgrcf.docklet.proto.v1.AgentGroupMember
import dev.ddgrcf.docklet.proto.v1.AgentGroupSession
import dev.ddgrcf.docklet.proto.v1.GroupBoard
import dev.ddgrcf.docklet.proto.v1.GroupRecord
import org.junit.Assert.*
import org.junit.Test

class GroupToolPolicyTest {
    private val pi = AgentGroupMember(tool = "pi", role = "执行者", name = "小派", automatic = true,
        session_id = "auto", conversation_id = "private", model = "test")

    @Test fun blankListDeniesAllOnlyWhenEnabled() {
        assertEquals(pi, ToolPolicyDraft(pi).applyTo(pi))
        val disabled = pi.copy(restrict_tools = true)
        assertEquals(disabled, ToolPolicyDraft(true, "  \n ").applyTo(pi))
        assertEquals(disabled, ToolPolicyDraft(disabled).applyTo(disabled))
        assertEquals(pi, ToolPolicyDraft(false, "invalid*").applyTo(disabled))
    }

    @Test fun exactNamesSurviveSavingAndChangingTheSession() {
        val expected = listOf("read", "Read", "_repo.git:status", "2-test")
        val restricted = checkNotNull(ToolPolicyDraft(true, " read，Read, _repo.git:status\n2-test ").applyTo(pi))
        assertEquals(pi.copy(restrict_tools = true, allowed_tools = expected), restricted)
        val linked = restricted.link(AgentGroupSession(tool = "pi", session_id = "new", conversation_id = "current"))
        for (member in listOf(restricted, linked, linked.unlink())) {
            val draft = ToolPolicyDraft(member)
            assertTrue(draft.enabled)
            assertEquals(expected.joinToString(", "), draft.names)
            assertEquals(member, draft.applyTo(member))
            assertEquals(member.copy(restrict_tools = false, allowed_tools = emptyList()), draft.copy(enabled = false).applyTo(member))
        }
    }

    @Test fun invalidOrDuplicateNamesBlockSavingWithoutTruncation() {
        val limit = (1..32).joinToString(",") { "_".repeat(94) + it }
        assertEquals(32, ToolPolicyDraft(true, limit).applyTo(pi)?.allowed_tools?.size)
        for (names in listOf(limit + ",extra", "x".repeat(97), "read, read", "read,,edit", "read,",
            "read edit", "-read", ".edit", ":bash", "中文", "a/b", "a*", "a+b")) {
            assertNull(names, ToolPolicyDraft(true, names).applyTo(pi))
        }
    }

    @Test fun approvalModeIsOptInAndDoesNotSendAPiToolList() {
        for (tool in listOf("codex", "claude")) {
            val member = AgentGroupMember(tool = tool, session_id = "existing", conversation_id = "active")
            assertEquals(member, ToolPolicyDraft(member).applyTo(member))
            val approval = member.copy(require_approval_mode = true)
            assertEquals(approval, ToolPolicyDraft(true, "read,edit").applyTo(member))
            assertTrue(ToolPolicyDraft(approval).enabled)
            assertEquals(member, ToolPolicyDraft(approval).copy(enabled = false).applyTo(approval))
        }
    }

    @Test fun onlyActiveAutomationNeedsAPauseWarning() {
        val records = listOf(GroupRecord(kind = "task", state = "active"), GroupRecord(kind = "plan", state = "paused"),
            GroupRecord(kind = "rule", state = "pending"))
        assertFalse(GroupBoard(records = records).hasActivePlans())
        for (kind in listOf("plan", "reminder", "rule")) {
            assertTrue(GroupBoard(records = records + GroupRecord(kind = kind, state = "active")).hasActivePlans())
        }
    }
}
