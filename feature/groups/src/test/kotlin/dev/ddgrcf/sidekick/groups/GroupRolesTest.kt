package dev.ddgrcf.sidekick.groups

import dev.ddgrcf.sidekick.proto.v1.AgentGroup
import dev.ddgrcf.sidekick.proto.v1.AgentGroupMember
import dev.ddgrcf.sidekick.proto.v1.AgentGroupRoleChange
import org.junit.Assert.*
import org.junit.Test

class GroupRolesTest {
    private val room = AgentGroup(id = "group-id-test", run_id = "active-group-task", revision = 9,
        members = listOf("pi", "codex", "claude"),
        profiles = listOf(AgentGroupMember(tool = "pi", role = "执行者", session_id = "private",
            conversation_id = "conversation", name = "小派", automatic = true)))

    @Test fun updatesOnlyChangedRolesWithoutHavingToReadOrWriteTheSession() {
        val command = checkNotNull(room.roleRequest(mapOf("pi" to " ", "codex" to "  审批者  ", "claude" to "")))
        assertEquals("roles", command.action)
        assertEquals(room.id, command.group_id)
        assertEquals(room.run_id, command.continue_run_id)
        assertEquals(room.revision, command.revision)
        assertEquals(listOf(AgentGroupRoleChange(tool = "pi", previous_role = "执行者"),
            AgentGroupRoleChange(tool = "codex", role = "审批者")), command.role_changes)
        assertTrue(command.profiles.isEmpty() && command.members.isEmpty() && command.text.isEmpty())
    }

    @Test fun byteLimitAndRoleValidationDoNotSilentlyTruncateOrRetarget() {
        assertNull(room.roleRequest(mapOf("pi" to " 执行者 ")))
        assertNull(room.roleRequest(mapOf("other" to "产品经理")))
        assertNull(room.roleRequest(mapOf("pi" to "新角色", "codex" to "A\nB")))
        assertNull(room.roleRequest(mapOf("pi" to "审".repeat(171))))
        val custom = "审".repeat(170) + "xy"
        assertEquals(custom, room.roleRequest(mapOf("pi" to custom))?.role_changes?.single()?.role)
    }
}
