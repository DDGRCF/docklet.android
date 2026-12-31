package dev.ddgrcf.docklet.groups

import dev.ddgrcf.docklet.proto.v1.AgentGroup
import dev.ddgrcf.docklet.proto.v1.AgentGroupMember
import org.junit.Assert.*
import org.junit.Test

class TeamPanelTest {
    @Test fun runningRenameHasNoSessionOrRoleFields() {
        val group = AgentGroup(id = "group-sample", name = "开发", run_id = "active", revision = 12,
            members = listOf("pi", "codex"), profiles = listOf(AgentGroupMember(tool = "pi", name = "小派", role = "开发")))
        val request = checkNotNull(group.renameRequest("项目", mapOf("pi" to "小林")))
        assertEquals("rename", request.action)
        assertEquals(group.run_id, request.continue_run_id)
        assertEquals("小林", request.display_names.single().name)
        assertTrue(request.profiles.isEmpty() && request.role_changes.isEmpty())
        assertNull(group.renameRequest("开发", mapOf("codex" to "小派")))
        assertNull(group.renameRequest("开发", mapOf("pi" to "Codex")))
        assertNull(group.renameRequest("开发", mapOf("pi" to "小派")))
        assertEquals("", group.renameRequest("开发", mapOf("pi" to ""))?.display_names?.single()?.name)
    }

    @Test fun timeIsIndependentOfPhonesZone() {
        assertEquals("1970-01-01 08:01 +08:00", teamTime(60000))
        assertEquals(60000L, parseTeamTime("1969-12-31 19:01 -05:00")?.toInstant()?.toEpochMilli())
        assertNull(parseTeamTime("2027-02-29 08:10 +08:00"))
    }
}
