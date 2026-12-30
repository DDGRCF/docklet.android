package dev.ddgrcf.docklet

import dev.ddgrcf.docklet.core.store.SessionEntity
import dev.ddgrcf.docklet.data.projects.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 只使用合成的会话记录，工程规则无需 Android 应用、Compose 或网络连接。 */
class ProjectSnapshotTest {
    private val rows = List(4) { SessionEntity("b", "s$it", "pi", "/work", null, "c$it", true, 1, 1) }
    private val keys = rows.map { it.memberKey() }
    private val first = ConversationProject("a", "A", keys.take(2).toSet())
    private val second = ConversationProject("b", "B", keys.drop(2).toSet())
    private val blocks = listOf(ProjectBlock(first, rows.take(2)), ProjectBlock(second, rows.drop(2)))
    private val order = ConversationOrder(mapOf(
        "" to blocks.map { it.orderKey() }, "a" to keys.take(2), "b" to keys.drop(2),
    ))
    private val state = ProjectSnapshot(listOf(first, second), order)

    @Test fun draggingOutsideWithoutAnInsertionRemovesTheOriginalMembership() {
        val next = state.move(keys[0], blocks[0], blocks, remove = true, insertion = null)
        assertEquals(setOf(keys[1]), next.projects.first().members)
        assertEquals(second, next.projects.last())
        assertEquals(listOf(blocks[0].orderKey(), keys[0], blocks[1].orderKey()), next.order.scopes[""])
        assertEquals(listOf(keys[1]), next.order.scopes["a"])
        assertEquals(first, state.projects.first())
    }

    @Test fun movingWithinAProjectOnlyChangesItsOrder() {
        val next = state.move(keys[0], blocks[0], blocks, false, InsertAt("a", keys[1], true))
        assertEquals(state.projects, next.projects)
        assertEquals(order.scopes + ("a" to listOf(keys[1], keys[0])), next.order.scopes)
    }

    @Test fun crossingProjectsKeepsTheExplicitDropPosition() {
        val next = state.move(keys[0], blocks[0], blocks, false, InsertAt("b", keys[3], false))
        assertEquals(setOf(keys[1]), next.projects.first().members)
        assertEquals(second.members + keys[0], next.projects.last().members)
        assertEquals(listOf(keys[1]), next.order.scopes["a"])
        assertEquals(listOf(keys[2], keys[0], keys[3]), next.order.scopes["b"])
    }

    @Test fun dissolvingATemporaryFolderReplacesItsAnchorWithTheLastMember() {
        val snapshot = state.copy(projects = listOf(first.copy(automatic = true), second))
        val moved = snapshot.move(keys[0], blocks[0], blocks, true, InsertAt("", blocks[0].orderKey(), true))
        assertEquals(listOf(second), moved.projects)
        assertEquals(listOf(keys[1], keys[0], blocks[1].orderKey()), moved.order.scopes[""])
    }

    @Test fun groupRefreshKeepsManualRemovalAcrossFullAndPartialResponses() {
        val group = ProjectGroup("room", "Room", listOf(ProjectGroup.Link(keys[0], rows[0].temporaryMemberKey())))
        val linked = ProjectSnapshot().acceptGroups(listOf(group), true, "New")
        assertEquals(setOf(keys[0]), linked.projects.single().members)
        val deleted = linked.copy(projects = emptyList())
        assertEquals(deleted, deleted.acceptGroups(listOf(group), false, "New"))
        assertTrue(deleted.acceptGroups(emptyList(), true, "New").groupMembers.isEmpty())
    }

    @Test fun memberEditsKeepConcurrentMovesAndAdditionsByAnotherDevice() {
        val edits = ProjectEdits(first.id).select(keys[2], true, first.members)
        val remote = listOf(
            first.copy(name = "Renamed", members = setOf(keys[1], keys[3])),
            second.copy(members = setOf(keys[0], keys[2])),
        )
        val result = edits.applyTo(remote)
        assertEquals(remote.first().copy(members = setOf(keys[1], keys[2], keys[3])), result.first())
        assertEquals(setOf(keys[0]), result.last().members)
        assertEquals(result.first(), edits.preview(remote.first()))
    }

    @Test fun deselectionOnlyRemovesTheMemberFromTheEditedProject() {
        val edits = ProjectEdits(first.id)
            .select(keys[0], false, first.members)
            .select(keys[1], false, first.members)
        val remote = state.projects.putProject(second.copy(members = second.members + keys[0]))
        val result = edits.applyTo(remote)
        assertTrue(result.first().members.isEmpty())
        assertEquals(remote.last(), result.last())
    }

    @Test fun untouchedAndRevertedChecksNeverReclaimMembersOrRestoreADeletedProject() {
        val edits = ProjectEdits(first.id)
            .select(keys[0], false, first.members)
            .select(keys[0], true, first.members)
        val remote = state.projects.putProject(second.copy(members = second.members + keys[0] + keys[1]))
        assertEquals(remote, edits.applyTo(remote))
        val deleted = listOf(remote.last())
        assertEquals(deleted, edits.select(keys[3], true, first.members).applyTo(deleted))
    }

    @Test fun appearanceEditsPreserveUntouchedFieldsAndNewMembership() {
        val remote = first.copy(name = "Renamed", tint = "青绿", icon = "server", members = setOf(keys[3]))
        val icon = ProjectEdits(first.id, icon = "code")
        val tint = ProjectEdits(first.id, tint = "海蓝")
        assertEquals(remote.copy(icon = "code"), icon.applyTo(listOf(remote)).single())
        assertEquals(remote.copy(tint = "海蓝"), tint.applyTo(listOf(remote)).single())
    }

    @Test fun openMenusAndUnsavedSelectionsFollowOnlyTheFirstConfirmedIdentity() {
        val pending = rows[0].copy(convId = "_pending_0")
        val other = rows[0].copy(convId = "later")
        val bindings = MemberBindings(rows)
        assertEquals(rows[0], bindings.resolve(pending))
        assertEquals(rows[0], MemberBindings(listOf(other)).resolve(rows[0]))
        assertEquals(pending, MemberBindings(listOf(pending, other.copy(live = false))).resolve(pending))
        val draft = ProjectEdits(first.id).select(pending.memberKey(), false, setOf(pending.memberKey()))
        val bound = draft.bind(bindings).bind(MemberBindings(listOf(other)))
        assertEquals(setOf(keys[1]), bound.preview(first).members)
        val added = ProjectEdits(second.id).select(pending.memberKey(), true, second.members).bind(bindings)
        assertEquals(second.members + keys[0], added.preview(second).members)
    }
}
