package dev.ddgrcf.docklet.groups

import dev.ddgrcf.docklet.proto.v1.*
import org.junit.Assert.*
import org.junit.Test

class GroupWorkTest {
    private val question = AgentGroupPost(seq = 7, topic_seq = 7, kind = "question", author = "human")
    private val source = AgentGroupPost(seq = 8, topic_seq = 7, kind = "answer", author = "pi")
    private val review = GroupWorkStep(kind = "review", member = "codex", peer = "pi",
        state = "running", source_seq = 8)
    private val room = AgentGroup(posts = listOf(question, source), run_id = "active")

    @Test fun onlySameTopicAndMemberCanSupplyTheEvidence() {
        fun link(post: AgentGroupPost, row: GroupWorkStep) =
            room.copy(posts = listOf(question, post))
                .workSummary(question.copy(work = listOf(row)), true)?.items?.single()?.evidence
        assertEquals(8L, link(source, review))
        assertNull(link(source.copy(topic_seq = 6), review))
        assertNull(link(source.copy(kind = "error"), review))
        assertNull(link(source.copy(author = "claude"), review))
        val finished = review.copy(state = "done", result_seq = 9)
        assertNull(link(source, finished))
        assertEquals(9L, link(source.copy(seq = 9, author = "codex", kind = "review"), finished))
    }

    @Test fun interruptedOrStaleItemsNeverBecomeCompleted() {
        val states = listOf("done", "blocked", "interrupted", "limit", "pending", "waiting", "stopped", "superseded", "running")
        val post = question.copy(work = states.map { review.copy(state = it) })
        val live = checkNotNull(room.workSummary(post, true))
        assertEquals(1, live.completed)
        assertEquals("running", live.current?.state)
        for (past in listOf(room.workSummary(post, false), room.copy(run_id = "").workSummary(post, true))) {
            assertEquals(1, past?.completed)
            assertEquals("blocked", past?.current?.state)
            assertFalse(past?.items?.any { it.state in listOf("running", "waiting", "pending") } == true)
        }
    }

    @Test fun onlyTheOwnersPublicBlockReasonAppearsInThePanel() {
        val row = review.copy(state = "blocked", result_seq = 9)
        val item = question.copy(work = listOf(row))
        val evidence = source.copy(seq = 9, author = "codex", kind = "review", text = "缺少原始单据")
        fun note(post: AgentGroupPost) = room.copy(posts = room.posts + post)
            .workSummary(item, true)?.current?.note
        assertEquals("缺少原始单据", note(evidence))
        assertEquals("", note(evidence.copy(topic_seq = 6)))
        assertEquals("", note(evidence.copy(author = "pi")))
        assertEquals("", note(evidence.copy(kind = "error")))
        assertEquals("", room.workSummary(item, true)?.current?.note)
    }

    @Test fun taskSummaryExcludesPersonalNotesProposalsAndExpiredItems() {
        fun entry(kind: String, state: String) = GroupRecord(kind = kind, state = state, topic = 7,
            title = kind, body = "data")
        val other = listOf(entry("task", "revoked"), entry("task", "pending"),
            entry("task", "active").copy(expires_ms = 100), entry("personal", "active"),
            entry("fact", "active"), entry("plan", "active"))
        val board = GroupBoard(records = other)
        assertNull(room.copy(board = board).workSummary(question, true, 100))
        val tasks = room.copy(board = board.copy(records = other + listOf(
            entry("task", "done"), entry("task", "active").copy(members = listOf("claude")))))
        val current = checkNotNull(tasks.workSummary(question, true, 100))
        assertEquals(2, current.items.size)
        assertEquals(1, current.completed)
        assertEquals("claude", current.current?.member)
        assertNull(tasks.workSummary(question, false, 100))
    }

    @Test fun refreshOnlyAtAnExpiryThatChangesTheVisibleTaskList() {
        val active = GroupRecord(kind = "task", state = "active", title = "公开")
        val board = GroupBoard(records = listOf(
            active.copy(expires_ms = 300), active.copy(expires_ms = 200),
            active.copy(kind = "personal", expires_ms = 120), active.copy(state = "pending", expires_ms = 140),
        ))
        fun snapshot(now: Long) = room.copy(board = board).workSummary(question, latest = true, now = now)
        assertEquals(200L, snapshot(100)?.expiresAt)
        assertEquals(300L, snapshot(200)?.expiresAt)
        assertEquals(1, snapshot(200)?.items?.size)
        assertNull(snapshot(300))
        assertNull(room.copy(board = board).workSummary(question, latest = false, now = 100))
    }

    @Test fun scheduledRunUsesOnlyItsOwnLogAndDoesNotDoubleCountSteps() {
        val plan = GroupRecord(id = 8, kind = "plan", title = "每日核对", state = "active")
        val q = question.copy(author = "schedule")
        val board = GroupBoard(records = listOf(plan), running_topic = 7, running = 8)
        assertEquals("running", room.copy(board = board).workSummary(q, true)?.current?.state)
        val ended = room.copy(board = board.copy(log = listOf(
            GroupRun(record_id = 8, topic = 6, status = "success"),
            GroupRun(record_id = 8, topic = 7, status = "limit"))), run_id = "")
        assertEquals("limit", ended.workSummary(q, true)?.current?.state)
        val detailed = q.copy(work = listOf(review.copy(state = "done", result_seq = 9)))
        assertEquals(1, ended.workSummary(detailed, true)?.items?.size)
    }
}
