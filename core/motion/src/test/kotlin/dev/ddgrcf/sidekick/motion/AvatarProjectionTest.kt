package dev.ddgrcf.sidekick.motion

import kotlin.math.abs
import kotlin.test.*

class AvatarProjectionTest {
    private val n = PixelStack.RESOLUTION
    private val pixels = IntArray(n * n)
    private val anchors = AvatarAnchors()

    @Test fun strongMotionKeepsEachProjectedSilhouetteInsideTheAvatar() {
        val poses = listOf(StackPose(), StackPose(yaw = -0.6f, roll = 0.32f, bobY = -5f),
            StackPose(yaw = 1.4f, roll = -0.3f), StackPose(yaw = 3.14f, outline = false))
        for (actor in PixelStack.characters) for (pose in poses) {
            PixelStack.render(actor, pose, pixels, null, anchors)
            var left = n
            var top = n
            var right = 0
            var bottom = 0
            for (i in pixels.indices) if (pixels[i] ushr 24 != 0) {
                left = minOf(left, i % n)
                right = maxOf(right, i % n + 1)
                top = minOf(top, i / n)
                bottom = maxOf(bottom, i / n + 1)
            }
            assertTrue(left < right, actor.id)
            val margins = anchors.margins
            for (side in listOf(30f, 36f, 44f)) {
                for (delta in listOf(-0.5f, 0f, 0.5f)) {
                    val dx = side * margins.horizontal(delta)
                    val dy = side * margins.vertical(delta)
                    assertTrue(left * side / n + dx >= 0f && right * side / n + dx <= side, actor.id)
                    assertTrue(top * side / n + dy >= 0f && bottom * side / n + dy <= side, actor.id)
                }
            }
        }
    }

    @Test fun edgeResistancePreservesSmallMotionAndDirection() {
        val margins = AvatarMargins(0.1f, 0f, 0.25f, 0.2f)
        assertEquals(-0.04f, margins.horizontal(-0.04f))
        assertEquals(0f, margins.vertical(-0.1f))
        assertTrue(margins.horizontal(-0.5f) in -0.1f..-0.08f)
        assertTrue(margins.horizontal(0.5f) > margins.horizontal(0.3f))
        assertTrue(margins.horizontal(0.5f) < 0.25f)
    }

    @Test fun marksScaleWithThePortraitInsteadOfStayingAtDesignCoordinates() {
        fun checkCenter(pose: StackPose, x: Float, y: Float) {
            val canvas = SculptCanvas.acquireBuffer().canvas
            canvas.reset(0f)
            PixelStack.queueMarks("cat", pose, canvas)
            canvas.finish(pixels, outline = false)
            val lit = pixels.indices.filter { pixels[it] != 0 }
            assertTrue(lit.isNotEmpty())
            val cx = (lit.minOf { it % n } + lit.maxOf { it % n }) / (2f * n)
            val cy = (lit.minOf { it / n } + lit.maxOf { it / n }) / (2f * n)
            assertEquals(x, cx, 0.03f)
            assertEquals(y, cy, 0.03f)
        }
        checkCenter(StackPose(badge = "keys"), 0.805f, 0.18f)
        checkCenter(StackPose(fxMark = "crown"), 0.5f, 0.102f)
    }

    @Test fun landmarksFollowTheCameraAcrossAllModels() {
        val preview = ModelPreview()
        val camera = ModelView.DEFAULT.transform(0.5f, 0.5f, 1.4f, 0.1f, -0.1f)
        val pose = StackPose(yaw = -0.31f, roll = 0.21f, bobY = -2f)
        for (actor in PixelStack.characters) {
            preview.render(actor, pose, ModelView.DEFAULT)
            anchors.copyFrom(preview.anchors)
            preview.render(actor, pose, camera)
            for (part in listOf("head", "eyeL", "eyeR", "mouth", "pawL", "pawR", "body", "feet")) {
                assertEquals(0.6f + (anchors.x(part) - 0.5f) * 1.4f, preview.anchors.x(part), 0.0001f, actor.id)
                assertEquals(0.4f + (anchors.y(part) - 0.5f) * 1.4f, preview.anchors.y(part), 0.0001f, actor.id)
            }
        }
    }

    @Test fun breathTouchesTheMovingJawAndStopsAtRest() {
        val plain = IntArray(n * n)
        for (actor in PixelStack.characters.filter { PixelStack.signatureBurst(it.id) == "fire" && it.id !in setOf("phoenix", "blazing_ape") }) {
            val action = PixelStack.signatureAction(actor.id)
            val duration = PixelStack.clipDurationMs(action)
            var visible = 0
            for (i in 0..8) {
                val time = duration * i / 8
                val pose = PixelStack.pose(action, time, interaction = StackInteraction(tiltX = (i - 4) / 4f),
                    localElapsedMs = time)
                PixelStack.render(actor, pose, pixels, null, anchors)
                PixelStack.render(actor, pose.copy(fxMark = null), plain)
                if (i == 0 || i == 8) assertContentEquals(plain, pixels, actor.id)
                val x = (anchors.x("mouth") * n).toInt()
                val y = (anchors.y("mouth") * n).toInt()
                if (pixels.indices.any { pixels[it] != plain[it] && abs(it % n - x) <= 9 && abs(it / n - y) <= 9 }) visible++
            }
            assertTrue(visible >= 3, actor.id)
        }
    }

    @Test fun apeHitsTheGroundTwiceAfterLiftingBothFists() {
        val actor = PixelStack.characters[44]
        val action = actor.body.signature
        val plain = IntArray(n * n)
        var raised = 0f
        for (step in listOf(8, 11, 19, 21)) {
            val time = PixelStack.clipDurationMs(action) * step / 32
            val pose = PixelStack.pose(action, time, localElapsedMs = time)
            PixelStack.render(actor, pose, pixels, null, anchors)
            val height = (anchors.y("pawL") + anchors.y("pawR")) * 0.5f
            if (step == 8 || step == 19) {
                raised = height
                continue
            }
            assertTrue(height > raised + 0.06f, "第 $step 帧双拳没有落下")
            PixelStack.render(actor, pose.copy(fxMark = null), plain)
            val ground = (anchors.y("feet").coerceIn(86f / 128, 109f / 128) * n).toInt()
            for (hand in listOf("pawL", "pawR")) {
                val x = (anchors.x(hand).coerceIn(27f / 128, 100f / 128) * n).toInt()
                assertTrue(pixels.indices.any { pixels[it] != plain[it] &&
                    abs(it % n - x) < n / 10 && it / n in ground..ground + n / 10 },
                    "第 $step 帧 $hand 下方没有冲击")
            }
        }
    }

    @Test fun defaultFramingLeavesRoomForJumpsTurnsAndSignatures() {
        for (actor in PixelStack.characters) {
            for (action in listOf("jump", "cartwheel", "spin", PixelStack.signatureAction(actor.id))) {
                for (i in 1..5) {
                    val ms = PixelStack.clipDurationMs(action) * i / 6
                    val pose = PixelStack.pose(action, ms, interaction = StackInteraction(tiltX = i % 3 - 1f), localElapsedMs = ms)
                    PixelStack.render(actor, pose, pixels)
                    for (line in 0 until n) {
                        val a = line * n
                        if (pixels[a + 2] != 0 || pixels[a + n - 3] != 0 ||
                            pixels[line + 2 * n] != 0 || pixels[line + (n - 3) * n] != 0) {
                            fail("${actor.id} $action $ms")
                        }
                    }
                }
            }
        }
    }
}
