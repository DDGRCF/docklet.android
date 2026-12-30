// 2026-12-23 工程默认样式、配色保存和拖拽命名。
// 2026-12-22 验证工程归属、历史定位和正文搜索。
package dev.ddgrcf.docklet

import dev.ddgrcf.docklet.data.projects.*
import dev.ddgrcf.docklet.ui.*
import dev.ddgrcf.docklet.data.UiPart
import dev.ddgrcf.docklet.data.bindRestoredConversation
import dev.ddgrcf.docklet.proto.v1.Session
import dev.ddgrcf.docklet.proto.v1.Conversation
import dev.ddgrcf.docklet.data.historyExcerpt
import dev.ddgrcf.docklet.core.store.HistoryEntity
import dev.ddgrcf.docklet.core.store.SessionEntity
import java.time.LocalDate
import java.time.ZoneOffset
import org.junit.Assert.*
import org.junit.Test

/** 以同一对话的临时、正式、恢复三种状态检验归属。 */
@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [30])
class HistoryFinderTest {
    private val row = HistoryEntity("b", "c", "codex", "/", null, null, 1L, null)
    private val active = SessionEntity("b", "s", "codex", "/", null, "c", true, 1, 1)

    /** 返回时跟随同一条记录，删除后限制在有效范围。 */
    @Test fun anchor() {
        val rows = listOf(HistoryGroup(row.copy(convId = "x")), HistoryGroup(row))
        assertEquals(1, historyAnchorIndex(rows, row.branchKey(), 0))
        assertEquals(0, historyAnchorIndex(rows.take(1), row.branchKey(), 8))
    }

    /** 最近访问去重且不超过五十条，日期可跨年。 */
    @Test fun visits() {
        val recent = visitOrder((1..55).map { it.toString() }, "5")
        assertEquals(50, recent.toSet().size)
        assertEquals("5", recent.first())
        val today = LocalDate.of(2026, 1, 2)
        assertEquals(LocalDate.of(2025, 12, 27).toEpochDay() * 86400000L, historySince(today, 7, ZoneOffset.UTC))
    }

    /** 思考内容不能成为命中片段。 */
    @Test fun excerpt() {
        val parts = listOf(UiPart.Thinking("hidden"), UiPart.Text("Hello\n世界"))
        assertNull(historyExcerpt(parts, "hidden"))
        assertEquals("Hello 世界", historyExcerpt(parts, "hello"))
    }

    /** 恢复后 sid 改变仍可找到所属工程，移组后原工程不重复展示。 */
    @Test fun projects() {
        val pending = active.copy(convId = null)
        val first = ConversationProject("a", "A", setOf(pending.memberKey()))
        val bindings = MemberBindings(listOf(active))
        val bound = listOf(first).bindSessions(bindings)
        assertEquals(setOf(row.memberKey()), bound.single().members)
        assertEquals(row.memberKey(), active.copy(sid = "new").memberKey())
        assertNotEquals(row.copy(tool = "pi").memberKey(), active.memberKey())
        val renamed = bound.putProject(bound.single().copy(name = "B"))
        assertEquals("B", renamed.single().name)
        val moved = renamed.putProject(ConversationProject("c", "C", setOf(row.memberKey())))
        assertTrue(moved.first().members.isEmpty())
        assertEquals(bound.single().members, moved.last().members)
        assertEquals(moved, listOf(first, moved.last()).bindSessions(bindings).mapIndexed { i, p -> if (i == 0) p.copy(name = "B") else p })
    }

    @Test fun restoredEmptyConversationsKeepProjectWithoutFirstMessage() {
        for (tool in listOf("codex", "claude", "pi", "omp", "opencode", "antigravity", "devin", "grok")) {
            val closed = active.copy(tool = tool, live = false)
            val folder = ConversationProject("project", "Work", setOf(closed.memberKey()))
            val history = withPreviousHistory("b", emptyList(), listOf(closed)).single()
            val result = Session(id = "new", tool = tool, live = true, cwd = "/")
            val restored = result.bindRestoredConversation(tool, history.convId)
            val current = closed.copy(live = true, sid = restored.id, convId = restored.conversation?.id)
            val neighbor = current.copy(sid = "other", convId = "different")
            val rows = projectBlocks(listOf(current, neighbor), listOf(folder), mapOf(history.memberKey() to folder))
            val blocks = orderedBlocks(rows, ConversationOrder()) { false }
            assertEquals(tool, listOf(current), blocks.single { it.folder == folder }.rows)
            assertEquals(tool, listOf(neighbor), blocks.single { it.folder == null }.rows)
            assertSame(restored, restored.bindRestoredConversation(tool, history.convId))
            assertThrows(IllegalStateException::class.java) {
                result.copy(conversation = Conversation(id = "different")).bindRestoredConversation(tool, history.convId)
            }
            assertThrows(IllegalStateException::class.java) {
                restored.copy(tool = "other").bindRestoredConversation(tool, history.convId)
            }
            assertThrows(IllegalStateException::class.java) {
                result.copy(conversation = Conversation(provider = "other")).bindRestoredConversation(tool, history.convId)
            }
        }
    }

    @Test fun highlightWholeDestinationOnlyForMerges() {
        val drop = ProjectDrop("a", "p", null, "Demo")
        for (key in listOf("folder:p", "a", "b")) {
            assertTrue(drop.highlights(key, "p"))
            assertTrue(drop.copy(row = "folder:p").highlights(key, "p"))
            assertFalse(drop.copy(remove = true).highlights(key, "p"))
            assertFalse(drop.copy(insert = InsertAt("p", "b", true)).highlights(key, "p"))
        }
        assertFalse(drop.highlights("c", "other"))
        assertFalse(drop.highlights("c", null))
        assertTrue(ProjectDrop("a", null, "key", "New").highlights("a", null))
    }

    /** 新工程默认跟随主题，改名和移入对话保留自选配色。 */
    @Test fun projectTint() {
        val project = ConversationProject("p", "Task", emptySet())
        assertEquals("默认", project.tint)
        assertEquals(ProjectIcon.Folder, project.symbol)
        val colored = project.copy(tint = "紫藤", icon = "terminal")
        val updated = listOf(colored).putProject(colored.copy(name = "Team", members = setOf(row.memberKey())))
        val json = kotlinx.serialization.json.Json
        val raw = json.encodeToString(ConversationProject.serializer(), updated.single())
        val restored = json.decodeFromString<ConversationProject>(raw)
        assertEquals("紫藤", restored.tint)
        assertEquals(ProjectIcon.Terminal, restored.symbol)
    }

    @Test fun iconOnlyCustomizationKeepsAutomaticProject() {
        val group = ConversationProject("p", "Task", setOf("a", "b"), automatic = true)
        val updated = listOf(group).putProject(group.copy(icon = "code")).removeMember("a")
        assertEquals(ProjectIcon.Code, updated.single().symbol)
        assertFalse(updated.single().automatic)
    }

    /** 同名加编号，多行标题取首个非空行，避免截断代理对。 */
    @Test fun dropNames() {
        val existing = listOf(ConversationProject("a", "Task", emptySet()))
        assertEquals("task (2)", projectTitle("\n task \nother", existing, "新工程"))
        assertEquals("新工程", projectTitle("  ", existing, "新工程"))
        assertEquals("a".repeat(35), projectTitle("a".repeat(35) + "🌲", existing, "新工程"))
    }

    /** 移出后解散自动工程。改名再改回仍保留。 */
    @Test fun detachAndKeepCustomized() {
        val a = ConversationProject("a", "A", setOf("x", "y"), automatic = true)
        val b = ConversationProject("b", "B", setOf("x", "z"), automatic = true)
        assertEquals(emptyList<ConversationProject>(), listOf(a).removeMember("x"))
        assertEquals(listOf(b), listOf(a).putProject(b))
        val renamed = listOf(a).putProject(a.copy(name = "other"))
        val restored = renamed.putProject(renamed.single().copy(name = "A"))
        assertFalse(restored.removeMember("x").removeMember("y").single().automatic)
        val colored = listOf(a).putProject(a.copy(tint = "紫藤"))
        assertEquals("紫藤", colored.removeMember("y").single().tint)
        assertFalse(ConversationProject("manual", "A", setOf("x")).automatic)
    }

    /** 工程占据目标会话的位置，解散后的顺序仍由会话列表决定。 */
    @Test fun keepDropPosition() {
        val rows = List(4) { active.copy(sid = "s$it", convId = "c$it") }
        val keys = setOf(rows[0].memberKey(), rows[2].memberKey())
        val folder = ConversationProject("a", "A", keys, automatic = true, anchor = rows[2].memberKey())
        val blocks = projectBlocks(rows, listOf(folder), keys.associateWith { folder })
        assertEquals(listOf(null, folder, null), blocks.map { it.folder })
        assertEquals(listOf(rows[0], rows[2]), blocks[1].rows)
        assertEquals(rows, projectBlocks(rows, emptyList(), emptyMap()).single().rows)
    }

    /** 原始边界内不移出，回到内部可逆转，先收缩后淡出。 */
    @Test fun departureBoundary() {
        val group = DragGroup("p", 80f, 300f, setOf("s"), true)
        assertFalse(group.outside(295f, 45f, 66f, 6f, false))
        assertTrue(group.outside(310f, 0f, 66f, 6f, false))
        assertTrue(group.outside(298f, 0f, 66f, 6f, true))
        assertFalse(group.outside(290f, 0f, 66f, 6f, true))
        assertTrue(group.outside(100f, -80f, 66f, 6f, false))
        assertTrue(motionPart(.4f, .08f, .62f) > .5f)
        assertEquals(0f, motionPart(.4f, .44f, .98f), .0001f)
        assertEquals(1f, motionPart(1f, .44f, .98f), .0001f)
    }

    /** 工程和成员独立记录排序，置顶分区优先，临时会话转正后不丢顺序。 */
    @Test fun orderScopes() {
        val keys = listOf("folder:a", "x", "y")
        val order = ConversationOrder().move("", keys, "folder:a", "x", true)
            .move("a", listOf("p", "q"), "q", "p", false)
        assertEquals(listOf("x", "folder:a", "y"), order.sorted("", keys.reversed(), { false }) { it })
        assertEquals(listOf("y", "x", "folder:a"), order.sorted("", keys, { it == "y" }) { it })
        assertEquals(listOf("q", "p"), order.scopes["a"])
        val pending = active.copy(convId = null)
        val bound = order.move("", keys, pending.memberKey(), "x", true).bind(MemberBindings(listOf(active)))
        assertEquals(active.memberKey(), bound.scopes.getValue("")[2])
    }

    @Test fun activityAndReconnectDoNotResortSessionsOrProjects() {
        val rows = List(5) { active.copy(sid = "s$it", convId = "c$it") }
        val grouped = setOf(rows[2].memberKey(), rows[3].memberKey())
        val folder = ConversationProject("p", "Work", grouped)
        val owners = grouped.associateWith { folder }
        fun blocks(list: List<SessionEntity>) = projectBlocks(list, listOf(folder), owners)
        val order = ConversationOrder().reconcile(blocks(rows), owners)
        val refreshed = rows.reversed().map { it.copy(lastActivityMs = 100L, activity = "IDLE") }
        val afterEmpty = order.reconcile(blocks(emptyList()), owners)
        assertEquals(order, afterEmpty.reconcile(blocks(refreshed), owners))
        val sorted = orderedBlocks(blocks(refreshed), order) { false }
        assertEquals(rows.map { it.sid }, sorted.flatMap { it.rows }.map { it.sid })
        val collapsed = sessionSections(sorted, emptySet())
        assertEquals(listOf(true, false, true, true), collapsed.map { it.header })
        assertNull(collapsed.locateSession(rows[2].memberKey()))
        assertEquals(5, collapsed.locateSession(rows[4].memberKey())?.first)
        val expanded = sessionSections(sorted, setOf(folder.id))
        assertEquals(5, expanded.locateSession(rows[3].memberKey())?.first)
        assertEquals(7, expanded.locateSession(rows[4].memberKey())?.first)
    }

    @Test fun newRowsEnterTheirOwnScopeAfterPinsAndKeepTheirSlotWhenBound() {
        val pinned = active.copy(sid = "p", convId = "p")
        val pending = active.copy(sid = "new", convId = null)
        val other = active.copy(sid = "other", convId = "other")
        val folder = ConversationProject("work", "Work", setOf(active.memberKey(), pinned.memberKey(), pending.memberKey()))
        val owners = folder.members.associateWith { folder }
        fun blocks(vararg rows: SessionEntity) = projectBlocks(rows.toList(), listOf(folder), owners)
        val before = ConversationOrder().reconcile(blocks(active, pinned), owners)
        val current = blocks(pinned, active, pending, other)
        val order = before.reconcile(current, owners)
        val sorted = orderedBlocks(current, order) { it == pinned }
        assertEquals(other, sorted.first().rows.single())
        assertEquals(listOf(pinned, pending, active), sorted.last().rows)
        val bound = pending.copy(convId = "bound")
        assertEquals(bound.memberKey(), order.bind(MemberBindings(listOf(bound))).scopes.getValue(folder.id).first())
        assertEquals(listOf(pending, active, pinned), orderedBlocks(current, order) { false }.last().rows)
    }

    @Test fun menuGroupingAndDissolutionKeepTheSurroundingRows() {
        val rows = List(4) { active.copy(sid = "s$it", convId = "c$it") }
        val keys = rows.map { it.memberKey() }
        val folder = ConversationProject("a", "A", setOf(keys[1], keys[2]))
        val owners = folder.members.associateWith { folder }
        val before = ConversationOrder().reconcile(projectBlocks(rows, emptyList(), emptyMap()), emptyMap())
        val grouped = before.reconcile(projectBlocks(rows, listOf(folder), owners), owners)
        assertEquals(listOf(keys[0], "folder:a", keys[3]), grouped.scopes[""])
        val detached = grouped.reconcile(projectBlocks(rows.reversed(), emptyList(), emptyMap()), emptyMap())
        assertEquals(keys, detached.scopes[""])
        assertFalse("a" in detached.scopes)
    }

    @Test fun folderCenterToleratesJitterButStillAllowsDeliberateEdgeDrops() {
        assertEquals(FolderZone.BEFORE, folderZone(8f, 48f, 6f, false))
        assertEquals(FolderZone.INSIDE, folderZone(11f, 48f, 6f, false))
        for (y in listOf(8f, 10f, 24f, 37f, 40f)) {
            assertEquals(FolderZone.INSIDE, folderZone(y, 48f, 6f, true))
        }
        assertEquals(FolderZone.BEFORE, folderZone(3f, 48f, 6f, true))
        assertEquals(FolderZone.AFTER, folderZone(45f, 48f, 6f, true))
        val drag = ProjectDrag()
        val folder = ProjectDrop("folder:p", "p", null, "Work")
        drag.hover(folder)
        assertEquals(folder, drag.ready)
        drag.hover(ProjectDrop("x", null, "other", "New"))
        assertNull(drag.ready)
    }
}
