package dev.ddgrcf.docklet

import dev.ddgrcf.docklet.decision.*
import dev.ddgrcf.docklet.proto.v1.AgentGroup
import dev.ddgrcf.docklet.proto.v1.AgentGroupPost
import dev.ddgrcf.docklet.ui.AgentAvatarController
import dev.ddgrcf.docklet.ui.GroupAvatarDecision
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class GroupAvatarDecisionTest {
    private val members = listOf(
        DecisionMember("codex", "cube_cat", "calm", "working"),
        DecisionMember("pi", "head_kitty", "curious", "idle"),
        DecisionMember("claude", "cube_cat", "energetic", "idle"),
    )
    private val room = AgentGroup(id = "test", members = members.map { it.agent })
    private val question = AgentGroupPost(seq = 5, kind = "question", author = "human", topic_seq = 5,
        text = "一起看看进度", request_id = "first", mentions = listOf("pi"))
    private val reply = AgentGroupPost(seq = 6, kind = "answer", author = "pi", topic_seq = 5,
        text = "已完成一半", request_id = "first")
    private val choice = DecisionChoice("encourage", "pi", 0.60f)

    private fun CoroutineScope.runner(member: String, seen: MutableList<DecisionInput>) =
        GroupAvatarDecision(room.id, member, this, evaluate = { seen.add(it); choice },
            play = { _, _ -> }, clear = {})

    @Test fun pollingConfirmsOnlyVisibleSubmissionsAndNeverReplaysAfterClose() = runBlocking {
        val seen = mutableListOf<DecisionInput>()
        val observer = runner("codex", seen)
        val snapshot = room.copy(posts = listOf(question, reply))
        observer.submitting(room, "first", true)
        observer.observe(room, members, false)
        yield()
        assertTrue(seen.isEmpty())
        assertEquals(0L, observer.topic)
        observer.observe(snapshot, members, false)
        yield()
        assertEquals(question.seq, observer.topic)
        assertEquals(1, seen.size)
        observer.submitting(snapshot, "second", true)
        observer.close()
        val next = question.copy(seq = 7, topic_seq = 7, request_id = "second")
        observer.observe(snapshot.copy(posts = snapshot.posts + next), members, false)
        yield()
        assertEquals(0L, observer.topic)
        assertEquals(1, seen.size)
    }

    @Test fun samePublicPostsAreProjectedFromEachMembersPerspective() = runBlocking {
        val seen = mutableListOf<DecisionInput>()
        val snapshot = room.copy(posts = listOf(question, reply))
        val codex = runner("codex", seen)
        val pi = runner("pi", seen)
        for (actor in listOf(codex, pi)) {
            actor.observe(snapshot, members, false)
            yield()
            actor.submitting(room, "first", true)
            actor.observe(snapshot, members, false)
            actor.observe(snapshot, members, false)
            yield()
        }
        assertEquals(2, seen.size)
        assertEquals(listOf("codex", "pi"), seen.map { it.self.agent })
        assertEquals(listOf("peer", "assistant"), seen.map { it.turns.last().role })
        assertEquals(listOf("pi", "claude"), seen.first().peers.map { it.agent })
        for (input in seen) {
            assertEquals("group", input.scene)
            assertTrue(input.valid())
            assertEquals(DecisionTurn("user", "user", question.text, listOf("pi")), input.turns.first())
            assertEquals("pi", input.turns.last().agent)
        }
    }

    @Test fun noReplayOtherRoomsOrHiddenControlText() = runBlocking {
        val seen = mutableListOf<DecisionInput>()
        val runner = runner("codex", seen)
        val snapshot = room.copy(posts = listOf(question, reply))
        runner.submitting(room, "first", false)
        runner.observe(snapshot, members, false)
        runner.submitting(room, "first", true)
        runner.observe(snapshot.copy(id = "other"), members, false)
        yield()
        assertTrue(seen.isEmpty())
        val posts = listOf(
            question, reply.copy(kind = "error"), reply.copy(seq = 7, text = "NO_REPLY"),
            reply.copy(seq = 8, text = "NO_REPLY_END"),
            reply.copy(seq = 9, text = "迟到的上一轮", topic_seq = 1),
            reply.copy(seq = 10, request_id = "foreign"),
            reply.copy(seq = 11, author = "unknown"),
            reply.copy(seq = 12, kind = "review", text = "{\"group_self\":{}}\n仅公开这一句"),
        )
        runner.observe(room.copy(posts = posts), members, false)
        yield()
        assertEquals(listOf(question.text, "仅公开这一句"), seen.single().turns.map { it.text })
        runner.close()
        runner.observe(room.copy(posts = posts + reply.copy(seq = 13)), members, false)
        yield()
        assertEquals(1, seen.size)
    }

    @Test fun approvalInterruptionAndNewQuestionCancelObsoleteDecisions() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        val played = mutableListOf<DecisionInput>()
        val runner = GroupAvatarDecision(room.id, "codex", this, evaluate = { gate.await(); choice },
            play = { input, _ -> played.add(input) }, clear = {})
        val snapshot = room.copy(posts = listOf(question))
        runner.submitting(room, "first", true)
        runner.observe(snapshot, members, false)
        yield()
        runner.observe(snapshot, members, true)
        gate.complete(Unit)
        yield()
        assertTrue(played.isEmpty())
        runner.observe(snapshot.copy(posts = listOf(question, reply)), members, false)
        runner.submitting(snapshot, "second", true)
        yield()
        assertTrue(played.isEmpty())
        val amended = question.copy(seq = 7, topic_seq = 7, request_id = "second")
        val revised = room.copy(posts = listOf(question, reply, amended))
        runner.observe(revised, members, false)
        yield()
        assertEquals(listOf(question.text, reply.text, question.text), played.single().turns.map { it.text })
        runner.observe(revised.copy(stage = "interrupted"), members, false)
        runner.observe(revised.copy(posts = revised.posts + reply.copy(seq = 8, topic_seq = 7, request_id = "second")),
            members, false)
        yield()
        assertEquals(1, played.size)
    }

    @Test fun windowRetainsAtMostEightVisibleTurnsPerMember() = runBlocking {
        val seen = mutableListOf<DecisionInput>()
        val runner = runner("pi", seen)
        runner.submitting(room, "first", true)
        val posts = listOf(question) + (6L..16L).map { reply.copy(seq = it, text = "答复 $it") }
        runner.observe(room.copy(posts = posts), members, false)
        yield()
        assertEquals((9..16).map { "答复 $it" }, seen.single().turns.map { it.text })
    }

    @Test fun consecutiveAmendmentsKeepUserContextWithoutReplayingLateRepliesOrReceipts() = runBlocking {
        val seen = mutableListOf<DecisionInput>()
        val runner = runner("codex", seen)
        val first = room.copy(posts = listOf(question))
        val second = question.copy(seq = 6, topic_seq = 6, continues_topic = 5, request_id = "second",
            text = "限额改成七十五")
        val third = question.copy(seq = 7, topic_seq = 7, continues_topic = 6, request_id = "third",
            text = "最终只按七十", mentions = listOf("codex"))
        val updating = first.copy(stage = "updating", posts = first.posts + second)
        val updated = updating.copy(posts = updating.posts + third)
        runner.submitting(room, "first", true)
        runner.observe(first, members, false)
        runner.submitting(first, "second", true)
        runner.observe(updating, members, false)
        runner.submitting(updating, "third", true)
        runner.observe(updated, members, false)
        yield()
        assertEquals(1, seen.size)
        runner.submitting(updated, "second", true)
        runner.submitting(updated, "third", true)
        val late = updated.copy(posts = updated.posts + reply.copy(seq = 8) +
            reply.copy(seq = 9, request_id = "second", topic_seq = 6))
        runner.observe(late, members, false)
        yield()
        assertEquals(1, seen.size)
        val answer = reply.copy(seq = 10, request_id = "third", topic_seq = 7, author = "codex", text = "已改成七十")
        runner.observe(late.copy(stage = "idle", posts = late.posts + answer), members, false)
        yield()
        assertEquals(2, seen.size)
        assertEquals(listOf(question.text, second.text, third.text, answer.text), seen.last().turns.map { it.text })
        assertEquals("assistant", seen.last().turns.last().role)
    }

    @Test fun rosterChangeInvalidatesOldTargetsAndKeepsOnlyNewMembers() = runBlocking {
        val seen = mutableListOf<DecisionInput>()
        val runner = runner("codex", seen)
        val next = room.copy(members = listOf("codex", "claude"), posts = listOf(question, reply))
        val remaining = members.filterNot { it.agent == "pi" }
        runner.submitting(room, "first", true)
        runner.observe(room.copy(posts = listOf(question)), members, false)
        runner.observe(next, remaining, false)
        yield()
        assertTrue(seen.isEmpty())
        runner.submitting(next, "new", true)
        val incoming = question.copy(seq = 7, topic_seq = 7, request_id = "new", mentions = emptyList())
        val summary = reply.copy(seq = 8, kind = "summary", topic_seq = 7, request_id = "new", author = "claude")
        runner.observe(next.copy(posts = next.posts + incoming + summary), remaining, false)
        yield()
        val input = seen.single()
        assertEquals(listOf("claude"), input.peers.map { it.agent })
        assertEquals(listOf("user", "claude"), input.turns.map { it.agent })
        assertTrue(input.valid())
    }

    @Test fun sharedControllerGesturesCancelPendingMotionButKeepTheNextReplyInContext() = runBlocking {
        for (gesture in listOf<(AgentAvatarController) -> Unit>({ it.followTouch(0f, 0f) }, { it.tap() }, { it.doubleTap() })) {
            val ctrl = AgentAvatarController(greet = false)
            val gate = CompletableDeferred<Unit>()
            val played = mutableListOf<DecisionInput>()
            val runner = GroupAvatarDecision(room.id, "codex", this, evaluate = { gate.await(); choice },
                play = { input, _ -> played.add(input) }, clear = { ctrl.director.clearDecision() })
            ctrl.groupDecision = runner
            runner.submitting(room, "first", true)
            runner.observe(room.copy(posts = listOf(question)), members, false)
            yield()
            gesture(ctrl)
            gate.complete(Unit)
            yield()
            assertTrue(played.isEmpty())
            runner.observe(room.copy(posts = listOf(question, reply)), members, false)
            yield()
            assertEquals(listOf(question.text, reply.text), played.single().turns.map { it.text })
        }
    }
}
