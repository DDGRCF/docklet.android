package dev.ddgrcf.docklet.motion

import kotlin.test.*

class SignatureRenderTest {
    /** 只移除特效，保留同一帧动作，避免把转身、表情或随机眨眼误计为施放。 */
    @Test fun everySignatureIsVisibleInTheActualFrameAndReleasesAtBothEnds() {
        for ((slot, actor) in PixelStack.characters.withIndex()) {
            val body = actor.body
            assertEquals(slot, body.slot, actor.id)
            assertEquals(body.signature, body.action("signature"), actor.id)
            val ms = PixelStack.clipDurationMs(body.signature)
            val track = MotionTrack(17)
            for (i in listOf(0, 2, 4, 6, 8)) {
                val at = ms * i / 8
                val frame = track.sample(actor, "signature", at + 5000, localMs = at)
                assertEquals(body.signature, frame.clip, actor.id)
                val plain = frame.copy(fxMark = null)
                for (tier in AvatarResolution.entries) {
                    val label = "${actor.id} $tier $at"
                    val expected = PixelStack.renderFrame(actor, plain, tier).copyOf()
                    val pixels = PixelStack.renderFrame(actor, frame, tier)
                    val delta = pixels.indices.count { pixels[it] != expected[it] }
                    if (i == 0 || i == 8) assertEquals(0, delta, label)
                    else assertTrue(delta >= pixels.size / 500, "$label pixels=$delta")
                }
            }
            val still = track.sample(actor, "signature", 10000, reduced = true)
            assertNull(still.fxMark, actor.id)
        }
    }

    @Test fun wakingUpAllowsTheSignatureButGrippingKeepsThePawsInPlace() {
        val c = SculptCanvas.acquireBuffer().canvasFor(AvatarResolution.LIST)
        for (actor in PixelStack.characters.filterNot { it.body.slot in 36..44 }) {
            val body = actor.body
            val middle = PixelStack.clipDurationMs(body.signature) / 2
            val motion = MotionTrack(7)
            motion.sample(actor, "stopped", 0)
            var frame = motion.sample(actor, "signature", 33L, localMs = 0L)
            for (elapsed in 33L..middle step 33L) {
                frame = motion.sample(actor, "signature", elapsed + 33L, localMs = elapsed)
            }
            assertNotSame(frame, body.articulate(frame, c.sequence), actor.id)
            val held = PixelStack.sessionProjection(actor, frame, StackInteraction(clingPaws = 1))
            assertSame(held, body.articulate(held, c.sequence), actor.id)
            assertEquals(5.2f, held.pawL)
            assertEquals(5.2f, held.pawR)
        }
    }

    @Test fun petsTurnToShowTheTailWhileFoxesFaceTheViewerToCast() {
        fun yaw(slot: Int, phase: Int): Float {
            val body = PixelStack.character(slot).body
            val local = PixelStack.clipDurationMs(body.signature) * phase / 16
            return body.orient(PixelStack.pose(body.signature, local)).yaw
        }
        for (i in 0..16) for (slot in listOf(8, 16, 53)) {
            assertTrue(kotlin.math.abs(yaw(slot, i)) <= 0.55f, "slot=$slot phase=$i")
        }
        assertTrue(yaw(51, 8) > 0.9f)
        assertTrue(yaw(6, 8) < -0.35f)
        for (slot in listOf(6, 51)) for (i in listOf(0, 16)) assertEquals(0f, yaw(slot, i), 0.001f)
    }

    @Test fun radioWavesFollowBothLampsAndLeaveTheEyesClear() {
        val ids = setOf("robot", "cube_bot", "head_bot", "pet_robot")
        assertEquals(ids, PixelStack.characters.filter { it.body.signature == "antenna_signal" }.map { it.id }.toSet())
        for (actor in PixelStack.characters.filter { it.id in ids }) {
            val anchors = AvatarAnchors()
            val track = MotionTrack(37)
            for (ms in listOf(180L, 420L, 656L, 1080L, 1220L)) {
                val pose = track.sample(actor, "signature", ms, localMs = ms)
                val plain = PixelStack.renderFrame(actor, pose.copy(fxMark = null)).copyOf()
                val pixels = PixelStack.renderFrame(actor, pose, anchors)
                fun changed(part: String, radius: Int): Int {
                    val x = (anchors.x(part) * 384).toInt()
                    val y = (anchors.y(part) * 384).toInt()
                    assertTrue(x in radius until 384 - radius && y in radius until 384 - radius, "${actor.id} $part $ms $x $y")
                    var count = 0
                    for (j in y-radius..y+radius) for (i in x-radius..x+radius) {
                        val k = j * 384 + i
                        if (plain[k] != pixels[k]) count++
                    }
                    return count
                }
                for (side in listOf("L", "R")) {
                    assertTrue(changed("ear$side", 9) > 16, "${actor.id} $ms $side")
                    assertEquals(0, changed("eye$side", 5), "${actor.id} $ms $side")
                }
            }
        }
    }

    @Test fun foxfireHasBlueFlamesOnBothSidesEvenWithoutTheAndroidParticleLayer() {
        for (slot in listOf(8, 16, 53)) {
            val actor = PixelStack.character(slot)
            val pose = PixelStack.pose("foxfire", 820L)
            val n = AvatarResolution.THUMBNAIL.side
            val pixels = PixelStack.renderFrame(actor, pose, AvatarResolution.THUMBNAIL)
            for (x in listOf(0, n * 2 / 3)) {
                var lit = 0
                for (j in 0 until n) for (i in x until x + n / 3) {
                    if (pixels[j * n + i] == 0xFF44FFF2.toInt()) lit++
                }
                assertTrue(lit >= 12, "${actor.id} $x flame=$lit")
            }
        }
    }
}
