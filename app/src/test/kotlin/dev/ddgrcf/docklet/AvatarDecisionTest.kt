package dev.ddgrcf.docklet

import dev.ddgrcf.docklet.data.UiPart
import dev.ddgrcf.docklet.decision.*
import dev.ddgrcf.docklet.data.GroupTaskInput
import dev.ddgrcf.docklet.ui.*
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AvatarDecisionTest {
    private val self = DecisionMember("codex", "cube_cat", "calm", "idle")
    private val user = ChatTurn.User("user", 5, listOf(UiPart.Text("好了没？")), emptyList())
    private val reply = ChatTurn.Assistant(
        "answer", 6, null, listOf("隐藏"), emptyList(),
        timeline = listOf(TurnWorkStep.Thinking("隐藏"), TurnWorkStep.Prose("通过啦")),
        textBlocks = listOf("通过啦", "图片说明"), mediaParts = emptyList(),
    )

    @Test fun reactsOncePerSendAndFinalTextAndIgnoresReplay() = runBlocking {
        val ctrl = AgentAvatarController(greet = false)
        val seen = mutableListOf<List<DecisionTurn>>()
        val runner = AvatarDecision(ctrl, this, { self }) { seen.add(it.turns); DecisionChoice("quiet", null, 0f) }
        val turns = listOf(user, reply)
        runner.observe(turns, "idle")
        yield()
        assertTrue(seen.isEmpty())
        ctrl.decision = runner
        ctrl.onSend("好了没？")
        yield()
        assertFalse(ctrl.director.hasRunningSequence())
        runner.observe(turns, "working")
        yield()
        assertEquals(1, seen.size)
        runner.observe(turns, "idle")
        runner.observe(turns, "idle")
        yield()
        assertEquals(2, seen.size)
        assertEquals(listOf(DecisionTurn("user", "user", "好了没？"), DecisionTurn("assistant", "codex", "通过啦")), seen.last())
        assertFalse(ctrl.director.hasRunningSequence())
    }

    @Test fun newTurnGestureAndApprovalSuppressOutdatedActions() = runBlocking {
        val ctrl = AgentAvatarController(greet = false)
        val gate = CompletableDeferred<Unit>()
        val runner = AvatarDecision(ctrl, this, { self }) {
            if (it.turns.last().text == "第一条") gate.await()
            DecisionChoice("celebrate", "self", 1f)
        }
        runner.sent("第一条", emptyList())
        yield()
        runner.sent("第二条", emptyList())
        runner.observe(emptyList(), "approval")
        gate.complete(Unit)
        yield()
        assertFalse(ctrl.director.hasRunningSequence())
        runner.sent("第三条", emptyList())
        yield()
        assertEquals("celebrate", ctrl.director.activeAction)
        assertEquals("approval", ctrl.director.resolveAndStep("approval", ctrl.birthMs + 50))
        assertFalse(ctrl.director.hasRunningSequence())
    }

    @Test fun modelQuietDoesNotAutoCelebrateOrOverrideTouch() {
        val director = AvatarDirector()
        director.onTurnFinished(32_000, 10L, autoReact = false)
        assertFalse(director.hasRunningSequence())
        director.enqueue(listOf(AvatarReactionStep("wave", 900)), AvatarPriority.USER, 20L)
        director.enqueue(listOf(AvatarReactionStep("nod", 750)), AvatarPriority.DECISION, 30L,
            window = AvatarWindow.DIALOGUE)
        assertEquals("wave", director.activeAction)
        director.clearDecision()
        assertTrue(director.hasRunningSequence())
    }

    @Test fun groupWorkCannotClaimSameTextOrSendThroughDirectChat() = runBlocking {
        val ctrl = AgentAvatarController(greet = false)
        val seen = mutableListOf<DecisionInput>()
        val runner = AvatarDecision(ctrl, this, { self }) {
            seen.add(it)
            DecisionChoice("quiet", null, 0f)
        }
        ctrl.decision = runner
        ctrl.onSend("好了没？")
        yield()
        ctrl.onGroupSend("好了没？")
        runner.observe(listOf(user.copy(groupInput = GroupTaskInput("codex", "", "好了没？",
            emptyList(), false, emptyList())), reply), "idle")
        yield()
        assertEquals(1, seen.size)
        assertEquals("direct", seen.single().scene)
        runner.observe(listOf(user, reply), "idle")
        yield()
        assertEquals("codex", seen.last().turns.last().agent)
        assertEquals(2, seen.size)
    }

    @Test fun targetUsesTheActivePeerOrderAndClearsWithTheAction() {
        val ctrl = AgentAvatarController(greet = false)
        val input = DecisionInput("group", self, listOf(self.copy(agent = "pi"), self.copy(agent = "claude")),
            listOf(DecisionTurn("peer", "claude", "好了")))
        applyDecision(ctrl, input, DecisionChoice("welcome", "other", 1f))
        assertFalse(ctrl.director.hasRunningSequence())
        applyDecision(ctrl, input, DecisionChoice("welcome", "claude", 1f))
        assertEquals(0.95f, ctrl.director.decisionLookX!!, 0.001f)
        ctrl.director.clearDecision()
        assertNull(ctrl.director.decisionLookX)
    }
}
