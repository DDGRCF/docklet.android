package dev.ddgrcf.sidekick.motion

import dev.ddgrcf.sidekick.motion.behavior.Visit
import dev.ddgrcf.sidekick.motion.growth.Growth
import kotlin.math.*
import kotlin.test.*

class PlayroomTest {
    private fun field(count: Int) = Playroom(List(count) { RoomMember("test$it", Growth(it)) })

    @Test fun staticPlayStillPlacesTheBallAndCompletesOneExchangeWithoutAnimation() {
        val visit = Visit()
        val room = Playroom(List(2) { RoomMember("test$it", Growth(it)) }, visit, reduced = true)
        val start = room.actors.map { it.x to it.y }
        room.advance(0L, Scene.CHAT, Cue.NEUTRAL, 0L)
        room.toss(260f, 162f)
        room.poke(0)
        assertEquals(260f, room.ballX)
        assertEquals(162f, room.ballY)
        assertEquals(0f, room.flash)
        assertEquals(-1, room.catcher)
        room.advance(1700L, Scene.CHAT, Cue.NEUTRAL, 1700L)
        assertEquals(100L, room.untilBeatMs)
        room.advance(100L, Scene.CHAT, Cue.NEUTRAL, 1800L)
        assertEquals(0, visit.bond("test0", "test1").chats)
        room.advance(1800L, Scene.CHAT, Cue.NEUTRAL, 3600L)
        assertEquals(1, visit.bond("test0", "test1").chats)
        assertEquals(start, room.actors.map { it.x to it.y })
    }

    @Test fun editorPlatformHasASolidSurface() {
        val pixels = RoomRenderer.platform
        assertTrue(pixels.take(Playroom.WIDTH * 90).all { it == 0 })
        assertEquals(255, pixels[159 * Playroom.WIDTH + 192] ushr 24)
        val renderer = RoomRenderer(listOf(PixelStack.character(4)))
        val frame = renderer.render(field(1), 100)
        assertEquals(0, frame.first())
        assertEquals(0, frame.last())
        assertTrue(frame.any { it ushr 24 == 255 })
    }

    @Test fun stageKeepsCachedPortraitAndCompositesLayersInSubmittedOrder() {
        val room = field(1)
        val actor = room.actors.single()
        val platform = RoomRenderer.platform
        val stage = StagePixels(1, 2, platform)
        // 两列像素分处透明度阈值的两边。原图在上传后立即被下一次绘制复用。
        val portrait = intArrayOf(0x6DFF0000, 0x6E0033FF, 0x6DFF0000, 0x6E0033FF)
        stage.update(0, portrait)
        portrait.fill(0)
        stage.actor(0, 0, actor, signal = 1)
        stage.ball(1, room)
        val frame = stage.render()
        fun at(x: Int, y: Int) = y * Playroom.WIDTH + x
        assertEquals(platform[at(60, 90)], frame[at(60, 90)])
        assertEquals(0xFF0033FF.toInt(), frame[at(110, 90)])
        val statusY = (actor.y - actor.size.roundToInt() * 0.845f).roundToInt() + 2
        assertEquals(0xFFFFDD8A.toInt(), frame[at(actor.x.toInt(), statusY)])
        assertEquals(0xFF95A4C8.toInt(), frame[at(actor.x.toInt() - 6, statusY)])

        val ball = at(room.ballX.toInt(), room.ballY.toInt() - 9)
        assertEquals(0xFFFFF8BA.toInt(), frame[ball])
        assertNotEquals(platform[ball + 15], frame[ball + 15])
        actor.x = room.ballX
        actor.y = 196f
        stage.ball(0, room)
        stage.actor(1, 0, actor, signal = -1)
        assertSame(frame, stage.render())
        assertEquals(0xFF0033FF.toInt(), frame[ball])
        assertEquals(platform[at(110, 90)], frame[at(110, 90)])

        room.poke(0)
        stage.actor(0, 0, actor, signal = -1)
        stage.ball(1, room)
        stage.render()
        assertEquals(0xFFFFF8BA.toInt(), frame[ball])
        assertEquals(0xFFFFF2A2.toInt(), frame[at(room.sparkX.toInt() + 11, room.sparkY.toInt())])
    }

    @Test fun allRegisteredModelsAreSelectable() {
        assertEquals(6, RoomModels.sections.size)
        assertEquals(RoomModels.sections.indices.associateWith { 9 }, RoomModels.slots.groupingBy(RoomModels::section).eachCount())
        assertEquals(PixelStack.characters.indices.toList(), RoomModels.slots)
        assertEquals("head_bot", PixelStack.character(27).id)
        assertEquals("head_king", PixelStack.character(35).id)
        assertEquals((36..44).toList(), RoomModels.sprites)
        assertTrue(RoomModels.sprites.all { RoomModels.section(it) == 4 })
        assertEquals((45..53).toList(), RoomModels.pets)
        assertTrue(RoomModels.pets.all { RoomModels.section(it) == 5 })
        assertEquals(
            listOf("leiyi", "gaia", "cassius", "blake", "muse", "puni", "hamoret", "mika", "blazing_ape"),
            RoomModels.sprites.map { PixelStack.character(it).id },
        )
        for (id in listOf("codex", "pi", "claude", "agy", "omp", "opencode", "devin", "grok")) {
            assertTrue(PixelStack.defaultSlot(id) in RoomModels.slots)
        }
    }

    @Test fun limbsKeepBothLengthsEvenWhenFullyExtendedOrFolded() {
        val link = Limb()
        fun length(x: Float,y: Float,z: Float) = sqrt(x*x + y*y + z*z)
        for (x in -60..60 step 5) for (y in -60..60 step 5) for (z in -30..45 step 5) {
            for (pole in -1..1) with(link) {
                solve(28f,x.toFloat(),y.toFloat(),z.toFloat(),pole)
                assertEquals(14f,length(midX,midY,midZ),0.002f)
                assertEquals(14f,length(this.x-midX,this.y-midY,this.z-midZ),0.002f)
            }
        }
    }

    @Test fun visibleEarsCanBePulledAndSpringBack() {
        val view = ModelPreview()
        for (slot in RoomModels.slots) {
            val ch = PixelStack.character(slot)
            if (!ModelPreview.hasJoints(ch.id)) continue
            val still = view.render(ch, StackPose(), ModelView.DEFAULT).copyOf()
            assertTrue((3..45).any { y -> (5..95).any { x -> view.beginDrag(x/100f, y/100f) } },ch.id)
            view.dragBy(0.09f,-0.03f)
            assertFalse(view.render(ch, StackPose(), ModelView.DEFAULT).contentEquals(still), ch.id)
            view.endDrag()
            view.render(ch, StackPose(animSec = 1f), ModelView.DEFAULT)
            assertContentEquals(still,view.render(ch, StackPose(), ModelView.DEFAULT),ch.id)
        }
    }

    @Test fun aTossReachesEveryoneWithoutTeleportingOrLeavingTheFloor() {
        for (size in 1..3) for (x in listOf(-15f,192f,420f)) {
            val play = field(size)
            play.advance(0,Scene.CHAT,Cue.NEUTRAL,0)
            play.toss(x,229f)
            var peak = 0f
            repeat(500) { index ->
                val prev = play.actors.map { it.x to it.y }
                play.advance(16, Scene.CHAT,Cue.NEUTRAL,index * 16L)
                peak = max(peak, play.height)
                for ((i,a) in play.actors.withIndex()) {
                    assertTrue(a.x in 46f..338f && a.y in 121f..209f)
                    assertTrue(hypot((a.x-Playroom.CX)/153f,(a.y-Playroom.CY)/51f) <= 1.001f)
                    assertTrue(hypot(a.x-prev[i].first,a.y-prev[i].second) < 5f)
                    for (j in 0 until i) {
                        val b = play.actors[j]
                        assertTrue(hypot(a.x-b.x,1.45f*(a.y-b.y)) > 59f)
                    }
                }
            }
            assertTrue(peak > 20f)
            assertEquals(size,play.passes,"x=$x")
            assertEquals(-1,play.catcher)
        }
    }

    @Test fun anEarTouchHasItsOwnDampedReaction() {
        val play = field(3)
        play.advance(0, Scene.CHAT,Cue.NEUTRAL,0)
        play.poke(0,-1)
        play.advance(64,Scene.CHAT,Cue.NEUTRAL,64)
        val pose = play.pose(0, PixelStack.character(4),64,false,false)
        assertTrue(pose.earLeft > pose.earRight + 0.24f)
        assertEquals(0f,play.actors[0].jump)
        assertEquals(0f,play.pose(0,PixelStack.character(4),64,false,true).earLeft)
    }

    @Test fun aTapOnTheRenderedHandRaisesOnlyThatHand() {
        for (slot in RoomModels.dolls + RoomModels.pets) {
            val play = field(1)
            val model = PixelStack.character(slot)
            val renderer = RoomRenderer(listOf(model))
            val actor = play.actors.single()
            renderer.render(play, 0L, reduced = true)
            val markers = AvatarAnchors()
            val pixels = IntArray(PixelStack.RESOLUTION * PixelStack.RESOLUTION)
            PixelStack.render(model, play.pose(0,model,0L,false,true), pixels, null, markers)
            for ((hand,side) in listOf("pawL" to -1, "pawR" to 1)) {
                val x = actor.x + actor.size * (markers.x(hand) - 0.5f)
                val y = actor.y + actor.size * (markers.y(hand) - 0.845f)
                assertEquals(0,renderer.touch(play,x,y))
                assertEquals(side,actor.wave, "${model.id} $hand")
                assertEquals(0f,actor.jump)
            }
        }
    }
}
