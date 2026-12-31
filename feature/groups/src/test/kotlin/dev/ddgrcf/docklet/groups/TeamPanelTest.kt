package dev.ddgrcf.docklet.groups

import dev.ddgrcf.docklet.proto.v1.AgentGroup
import dev.ddgrcf.docklet.proto.v1.AgentGroupMember
import dev.ddgrcf.docklet.proto.v1.AgentGroupSession
import dev.ddgrcf.docklet.proto.v1.SessionCompaction
import org.junit.Assert.*
import org.junit.Test

class TeamPanelTest {
    @Test fun compactionsRequireAnExactCurrentBindingAndRecentSuccess() {
        val member = AgentGroupMember(tool = "pi", session_id = "work", conversation_id = "current")
        val group = AgentGroup(members = listOf("pi"), profiles = listOf(member))
        val session = AgentGroupSession(tool = "pi", session_id = "work", conversation_id = "current",
            compaction = SessionCompaction(auto_count = 3, frequent = true))
        val stale = listOf(session.copy(tool = "codex"), session.copy(session_id = "old"),
            session.copy(conversation_id = "old"))
        assertTrue(group.memberCompactions(stale).isEmpty())
        assertTrue(group.memberCompactions(stale + session.copy(compaction = null)).isEmpty())
        assertTrue(group.memberCompactions(listOf(session.copy(compaction = SessionCompaction()))).isEmpty())
        assertTrue(group.copy(members = emptyList()).memberCompactions(listOf(session)).isEmpty())
        assertTrue(group.copy(profiles = listOf(member.copy(conversation_id = "_pending_1")))
            .memberCompactions(listOf(session.copy(conversation_id = "_pending_1"))).isEmpty())
        assertEquals(session.compaction, group.memberCompactions(stale + session).single().stats)
    }

    @Test fun compactionsPrioritizeOnlyBridgeAlertsAndFollowTheSession() {
        val sessions = listOf("pi", "codex", "claude").map {
            AgentGroupSession(tool = it, session_id = "s-$it", conversation_id = "c-$it")
        }
        val group = AgentGroup(members = sessions.map { it.tool }, profiles = sessions.map {
            AgentGroupMember(tool = it.tool, session_id = it.session_id, conversation_id = it.conversation_id)
        })
        // 客户端不复刻阈值，模拟工作站调整阈值后的结果。
        val normal = sessions[0].copy(compaction = SessionCompaction(auto_count = 10, metered_count = 1, summary_tokens = 15000))
        val frequent = sessions[1].copy(compaction = SessionCompaction(auto_count = 2, frequent = true))
        val costly = sessions[2].copy(compaction = SessionCompaction(manual_count = 1, metered_count = 1,
            summary_tokens = 5000, high_usage = true))
        val result = group.memberCompactions(listOf(normal, frequent, costly))
        assertEquals(listOf("codex", "claude", "pi"), result.map { it.tool })
        assertEquals(listOf(true, true, false), result.map { it.alert })
        assertTrue(group.memberCompactions(sessions).isEmpty())
    }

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
