package dev.ddgrcf.docklet.motion

import dev.ddgrcf.docklet.motion.behavior.*
import dev.ddgrcf.docklet.motion.growth.Growth
import kotlinx.serialization.json.*
import kotlin.test.*

class RoomPerformanceTest {
    private fun seat(name: String, body: String = "cube_cat") =
        RoomSeat(RoomMember(name, Growth(42)), PixelStack.characters.first { it.id == body })

    private val seats = listOf(seat("a"), seat("b", "cube_astro"), seat("c"))
    private val visit = Visit()
    private val base = seats.map { PixelStack.pose("idle", 0) }

    private fun start(
        cast: List<RoomSeat> = seats, target: String? = "a", mode: Scene = Scene.AUTO,
        intent: String = "invite", reduced: Boolean = false, quiet: Boolean = false,
    ) = RoomPerformance.plan(
        ExpressionDecision(intent, "peer", "normal", "after"), cast, "c", target, mode,
        visit, revision = 8, now = 100L, safeAfter = 450L, reduced = reduced, quiet = quiet,
    )

    @Test fun everyBodyPairCanInitiateAndReply() {
        val replies = mapOf(
            "invite" to "welcome", "share" to "ponder", "insight" to "ponder",
            "comfort" to "thanks", "encourage" to "thanks", "apology" to "thanks",
            "challenge" to "challenge", "play" to "play", "welcome" to "ack",
            "thanks" to "ack", "celebrate" to "encourage", "rest" to "rest",
        )
        visit.complete("a", "c", Scene.CHAT)
        visit.complete("c", "a", Scene.CHAT)
        for (left in PixelStack.characters) for (right in PixelStack.characters) {
            val pair = listOf(seats[0].copy(character = left), seats[2].copy(character = right))
            for ((intent, expected) in replies) {
                val plan = assertNotNull(start(pair, intent = intent))
                assertEquals(expected, plan.response.decision.intent)
                assertEquals(-1f, plan.opening.direction)
                assertEquals(1f, plan.response.direction)
                assertNotEquals("still", PixelStack.resolveAction(plan.opening.action))
                assertNotEquals("still", PixelStack.resolveAction(plan.response.action))
                assertNull(plan.observer)
            }
        }
        for (other in CompanionPerformance.repertoire.keys - replies.keys) {
            assertNull(start(intent = other))
        }
    }

    @Test fun seatIdentityAndReplyTiming() {
        val plan = assertNotNull(start())
        assertEquals(2, plan.first)
        assertEquals(0, plan.second)
        assertEquals(-1f, plan.opening.direction)
        assertEquals(1f, plan.response.direction)
        assertEquals(450L, plan.startsAt)
        assertEquals(plan.startsAt + plan.opening.durationMs, plan.replyAt)
        assertTrue(plan.opening.durationMs > SharedRoom.BEAT_MS)
        assertSame(base, plan.poses(420, 8, Scene.AUTO, seats, base))
        val opening = plan.poses(1200L, 8, Scene.AUTO, seats, base)
        assertNotEquals(base[2], opening[2])
        assertTrue(opening[0].gazeX > base[0].gazeX)
        val reply = plan.poses(plan.replyAt + 650L, 8, Scene.AUTO, seats, base)
        assertNotEquals(base[0], reply[0])
        assertEquals(base[1], reply[1])
        assertTrue(reply[2].gazeX < base[2].gazeX)
        assertSame(base, plan.poses(plan.endsAt, 8, Scene.AUTO, seats, base))
        assertEquals(Bond(), visit.bond("a", "c"))
    }

    @Test fun gazeFollowsTheMemberAcrossTheRoom() {
        val cast = seats.mapIndexed { i, s -> s.copy(x = listOf(87f, 258f, 195f)[i]) }
        val plan = assertNotNull(start(cast, target = "b"))
        assertEquals(1f, plan.opening.direction)
        fun gaze(x: Float) = plan.poses(1200, 8, Scene.AUTO,
            cast.dropLast(1) + cast.last().copy(x = x), base)[1].gazeX
        assertTrue(gaze(195f) < base[1].gazeX)
        assertEquals(base[1].gazeX, gaze(258f))
        assertTrue(gaze(300f) > base[1].gazeX)
        assertNull(start(cast.dropLast(1) + seats.last()))
        assertNull(start(cast.dropLast(1) + seats.last().copy(x = Float.NaN)))
        assertSame(base, plan.poses(1250, 8, Scene.AUTO, seats, base))
    }

    @Test fun doesNotGuessOrOverride() {
        assertNull(start(target = null))
        assertNull(start(target = "c"))
        assertNull(start(target = "missing"))
        assertNull(start(cast = listOf(seats[0], seats[0], seats[2])))
        assertNotNull(start(cast = listOf(seats[0], seats[2]), target = null))
        assertNull(start(cast = listOf(seats.last())))
        assertNull(start(reduced = true))
        assertNull(start(quiet = true))
        assertNull(start(mode = Scene.SOLO))
        assertNull(start(mode = Scene.SPAR))
        assertNull(start(mode = Scene.CHAT, intent = "challenge"))
        assertNull(start(cast = seats.dropLast(1) + seats.last().copy(busy = true)))
        assertNull(start(cast = listOf(seats[0].copy(receptive = false)) + seats.drop(1)))
        assertNull(CompanionPerformance.plan(seats[0].character, ExpressionDecision("invite", "peer", "soft", "now")))
    }

    @Test fun bystanderAndFamiliarity() {
        assertNull(start(intent = "challenge"))
        visit.complete("a", "c", Scene.CHAT)
        visit.complete("c", "a", Scene.CHAT)
        val duel = assertNotNull(start(intent = "challenge"))
        assertEquals("encourage", duel.observer?.decision?.intent)
        val busy = seats.mapIndexed { i, seat -> seat.copy(busy = i == 1) }
        assertNull(start(busy, intent = "challenge")?.observer)
        seats[0].member.mind.record(Experience.FAIL, 0)
        assertNull(start(intent = "challenge"))
        assertEquals("listen", start(intent = "comfort")?.response?.decision?.intent)
        repeat(3) { seats[0].member.mind.record(Experience.DUEL, 10) }
        assertNull(start(intent = "play"))
        assertEquals(Bond(2), visit.bond("a", "c"))
    }

    @Test fun interruptionIsFinal() {
        val changes = listOf<(RoomPerformance) -> List<StackPose>>(
            { it.poses(1100, 9, Scene.AUTO, seats, base) },
            { it.poses(1100, 8, Scene.CHAT, seats, base) },
            { it.poses(1100, 8, Scene.AUTO, seats.reversed(), base) },
            { it.poses(1100, 8, Scene.AUTO, seats, base, reduced = true) },
            { it.poses(1100, 8, Scene.AUTO, seats, base, quiet = true) },
            { it.poses(1100, 8, Scene.AUTO, seats.dropLast(1), base) },
            { it.poses(1100, 8, Scene.AUTO, seats.map { seat -> seat.copy(busy = true) }, base) },
            { it.cancel(); it.poses(1100, 8, Scene.AUTO, seats, base) },
        )
        for (interrupt in changes) {
            val plan = assertNotNull(start())
            assertSame(base, interrupt(plan))
            assertSame(base, plan.poses(plan.replyAt + 550, 8, Scene.AUTO, seats, base))
        }
    }

    @Test fun rawModelToThreeActors() {
        val replay = companionFixture("room-replay.json").jsonArray
        fun decode(raw: String, revision: Long = 8L, quiet: Boolean = false) = DecisionReadout.decode(
            raw, "peer", "normal", "after", 0.45, 8, revision, quiet,
        )
        for ((i, entry) in replay.withIndex()) {
            val raw = entry.jsonObject.getValue("result").toString()
            val decision = decode(raw)
            if (i == 3) {
                assertNull(decision)
                continue
            }
            assertEquals(listOf("welcome", "share", "celebrate")[i], assertNotNull(decision).intent)
            assertNull(decode(raw, 9))
            assertNull(decode(raw, quiet = true))
            assertNull(decode(raw.replace("choice", "question")))
            assertNull(decode(raw.replace("quiet", "execute")))
            val plan = assertNotNull(RoomPerformance.plan(decision, seats, "c", "a", Scene.AUTO, visit, 8, 0))
            val pixels = IntArray(PixelStack.RESOLUTION * PixelStack.RESOLUTION)
            for (time in listOf(650L, plan.replyAt + 650L)) {
                val poses = plan.poses(time, 8L, Scene.AUTO, seats, base)
                val actor = if (time < plan.replyAt) plan.first else plan.second
                PixelStack.render(seats[actor].character, base[actor], pixels)
                val idle = pixels.copyOf()
                PixelStack.render(seats[actor].character, poses[actor], pixels)
                assertFalse(idle.contentEquals(pixels))
            }
        }
        assertNull(decode("not json"))
        assertNull(decode("{}"))
    }
}
