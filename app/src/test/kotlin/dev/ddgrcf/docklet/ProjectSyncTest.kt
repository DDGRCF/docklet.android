package dev.ddgrcf.docklet

import dev.ddgrcf.docklet.core.store.SessionEntity
import dev.ddgrcf.docklet.data.metadata.MetadataKey
import dev.ddgrcf.docklet.data.projects.*
import org.junit.Assert.*
import org.junit.Test

class ProjectSyncTest {
    private val rows = List(5) { SessionEntity("b", "s$it", "pi", "/work", null, "c$it", true, 1, 1) }
    private val keys = rows.map { it.memberKey() }
    private val base = ProjectSnapshot(order = ConversationOrder(mapOf("" to keys)))
    private val project = ConversationProject("a", "A", setOf(keys[0], keys[1]), "蓝", true, keys[1], "code")

    @Test fun temporaryIdentitiesAndAutomaticListRefreshDoNotProduceOrderMutations() {
        val pending = rows[0].copy(convId = "_pending_0")
        val draft = pending.memberKey()
        val order = ConversationOrder().move("", listOf(draft, keys[1]), draft, keys[1], true)
        val snapshot = ProjectSnapshot(listOf(project.copy(members = setOf(draft), anchor = draft)), order)
        val fields = snapshot.syncFields()
        assertFalse(fields.keys.any { it.field == "placement" || it.field == "position" || it.field == "project.anchor" })
        val bindings = MemberBindings(rows)
        val bound = snapshot.copy(projects = snapshot.projects.bindSessions(bindings), order = order.bind(bindings))
        assertEquals("a", bound.syncFields()[MetadataKey("placement", keys[0])])
        assertEquals(keys[0], bound.syncFields()[MetadataKey("project.anchor", "a")])
        assertTrue(base.syncFields().isEmpty())
    }

    @Test fun projectionRoundTripsAndDoesNotDependOnFieldOrder() {
        val fields = ProjectSnapshot(listOf(project)).syncFields()
        val reverse = fields.toList().reversed().toMap()
        val snapshot = ProjectSnapshot().applyRemote(reverse)
        assertEquals(listOf(project), snapshot.projects)
        assertEquals(fields, snapshot.syncFields())
        assertEquals(snapshot, snapshot.applyRemote(fields))
        val firstPage = ProjectSnapshot().applyRemote(fields.filterKeys { it.field == "placement" })
        assertEquals(snapshot, firstPage.applyRemote(fields))
    }

    @Test fun concurrentMovesKeepBothPositionsAndReplayIdempotently() {
        val left = base.copy(order = base.order.move("", keys, keys[4], keys[0], false)).syncFields()
        val right = base.copy(order = base.order.move("", keys, keys[3], keys[1], false)).syncFields()
        assertEquals(setOf(MetadataKey("position", keys[4])), left.keys)
        assertEquals(setOf(MetadataKey("position", keys[3])), right.keys)
        val expected = listOf(keys[4], keys[0], keys[3], keys[1], keys[2])
        val merged = base.applyRemote(left + right)
        assertEquals(expected, merged.order.scopes[""])
        assertEquals(merged, base.applyRemote(right + left))
        assertEquals(merged, merged.applyRemote(left + right))
        val early = ProjectSnapshot().applyRemote(left + right)
        val refreshed = early.order.reconcile(projectBlocks(rows, emptyList(), emptyMap()), emptyMap())
        assertEquals(expected, refreshed.scopes[""])
    }

    @Test fun creatingAFolderPreservesTheReplacedRowOnLocalEchoAndRemoteRefresh() {
        val folder = ConversationProject("group", "Work", setOf(keys[1], keys[2]))
        val created = base.copy(projects = listOf(folder))
        val fields = created.syncFields()
        assertSame(created, created.applyRemote(fields))
        val remote = base.applyRemote(fields)
        assertEquals(listOf(keys[0], "folder:group", keys[3], keys[4]), remote.order.scopes[""])
        assertEquals(remote, remote.applyRemote(fields))
        val removed = remote.applyRemote(fields.mapValues { null })
        assertEquals(keys, removed.order.scopes[""])
    }

    @Test fun movingToAnotherFolderDropsTheOldPositionAndKeepsTheNewOne() {
        val target = ConversationProject("b", "B", setOf(keys[2], keys[3]))
        val order = ConversationOrder(mapOf("a" to keys.take(2), "b" to keys.subList(2, 4)))
        val start = ProjectSnapshot(listOf(project, target), order)
        val moved = start.copy(
            projects = listOf(project.copy(members = setOf(keys[1])), target.copy(members = target.members + keys[0])),
            order = order.move("b", keys.subList(2, 4), keys[0], keys[3], false),
        )
        val result = start.applyRemote(moved.syncFields())
        assertEquals(listOf(keys[1]), result.order.scopes["a"])
        assertEquals(listOf(keys[2], keys[0], keys[3]), result.order.scopes["b"])
        val removed = result.applyRemote(mapOf(MetadataKey("placement", keys[0]) to null))
        assertTrue(removed.projects.none { keys[0] in it.members })
        assertFalse(keys[0] in removed.order.positions)
    }

    @Test fun deletionWinsOverStaleMembershipWithoutDeletingConversations() {
        val start = base.copy(projects = listOf(project))
        val tombstone = MetadataKey("project.name", project.id) to null
        val result = start.applyRemote(start.syncFields() + tombstone)
        assertTrue(result.projects.isEmpty())
        assertEquals(keys, result.order.scopes[""])
        assertTrue(result.syncFields().isEmpty())
    }

    @Test fun sameNameFromTwoOfflineDevicesDoesNotPreventMovingById() {
        val initial = ProjectSnapshot(listOf(project.copy(automatic = false)))
        val merged = initial.applyRemote(mapOf(MetadataKey("project.name", "b") to project.name))
        val moved = merged.projects.putProject(merged.projects.last().copy(members = setOf(keys[0])))
        assertEquals(setOf(keys[1]), moved.first().members)
        assertEquals(setOf(keys[0]), moved.last().members)
    }

    @Test fun firstGroupRefreshHonorsExplicitlyUnassignedMembers() {
        val fields = mapOf(MetadataKey("placement", keys[0]) to null)
        val links = keys.take(2).mapIndexed { index, key ->
            ProjectGroup.Link(key, rows[index].temporaryMemberKey(), fields.hasPlacement(key))
        }
        val group = ProjectGroup("room", "Room", links)
        val result = ProjectSnapshot().acceptGroups(listOf(group), true, "New")
        assertEquals(setOf(keys[1]), result.projects.single().members)
        assertEquals(keys.take(2).toSet(), result.groupMembers["room"])
    }

    @Test fun changedFieldsAndDeletionTombstonesDoNotUploadTheWholeLayout() {
        val state = base.copy(projects = listOf(project))
        val renamed = state.copy(projects = listOf(project.copy(name = "Renamed")))
        val known = state.syncFields().keys
        assertEquals(mapOf(MetadataKey("project.name", "a") to "Renamed"), renamed.editsSince(state).resolve(known))
        val deleted = base.editsSince(state).resolve(known)
        assertEquals(state.syncFields().keys, deleted.keys)
        assertTrue(deleted.values.all { it == null })
        assertTrue(base.editsSince(ProjectSnapshot()).changes.isEmpty())
    }

    @Test fun changingALocalOnlyFolderProvidesItsNameWithoutOverwritingUnrelatedMembers() {
        val state = base.copy(projects = listOf(project))
        val moved = state.copy(projects = listOf(project.copy(members = project.members + keys[2])))
        val edits = moved.editsSince(state).resolve(emptySet())
        assertEquals(project.name, edits[MetadataKey("project.name", "a")])
        assertEquals("a", edits[MetadataKey("placement", keys[2])])
        assertFalse(MetadataKey("placement", keys[0]) in edits)
    }

    @Test fun restoredMetadataPreventsImplicitRenameButPreservesExplicitEdits() {
        val state = base.copy(projects = listOf(project))
        val moved = state.copy(projects = listOf(project.copy(members = project.members + keys[2])))
        val changed = moved.copy(projects = listOf(moved.projects.single().copy(tint = "青绿")))
        val pending = moved.editsSince(state) + changed.editsSince(moved)
        val name = MetadataKey("project.name", project.id)
        val placement = MetadataKey("placement", keys[2])
        val tint = MetadataKey("project.tint", project.id)
        assertEquals(project.name, pending.resolve(emptySet())[name])
        val expected = mapOf(placement to project.id, tint to "青绿")
        assertEquals(expected, pending.resolve(setOf(name)))
        val renamed = changed.copy(projects = listOf(changed.projects.single().copy(name = "Explicit")))
        assertEquals(expected + (name to "Explicit"), (pending + renamed.editsSince(changed)).resolve(setOf(name)))
    }

    @Test fun invalidNameNeverDeletesAnExistingFolderOrItsMembers() {
        val state = base.copy(projects = listOf(project))
        val bad = state.copy(projects = listOf(project.copy(name = "a\tb")))
        val known = state.syncFields().keys
        assertTrue(bad.editsSince(state).resolve(known).isEmpty())
        assertEquals(known, base.editsSince(bad).resolve(known).keys)
        assertEquals("AB", projectTitle("A\tB", emptyList(), "Project"))
    }

    @Test fun unknownAndMalformedFieldsDoNotDiscardLocalData() {
        val state = base.copy(projects = listOf(project))
        val result = state.applyRemote(mapOf(
            MetadataKey("title", keys[0]) to "编辑",
            MetadataKey("position", keys[1]) to "{",
            MetadataKey("placement", rows[2].temporaryMemberKey()) to "a",
        ))
        assertEquals(state.projects, result.projects)
        assertTrue(result.order.positions.isEmpty())
    }
}
