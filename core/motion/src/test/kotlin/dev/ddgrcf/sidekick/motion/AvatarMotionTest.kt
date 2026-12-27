package dev.ddgrcf.sidekick.motion

import kotlin.test.*

/** 覆盖动作入口和实际排程。只检查参与描边的模型，不把气泡、徽标或粒子算作身体。 */
class AvatarMotionTest {
    @Test fun everyActorCanRenderItsFullActionSet() {
        val canvas = SculptCanvas.acquireBuffer().canvasFor(AvatarResolution.THUMBNAIL)
        val side = canvas.buf.side
        val mask = BooleanArray(side * side)
        val requests = PixelStack.actions + PixelStack.observing + listOf("soar", "swim")
        val parts = listOf("head", "mouth", "body", "pawL", "pawR", "feet", "eyeL", "eyeR")
        val clipped = mutableMapOf<String, String>()

        fun check(actor: PixelCharacter, action: String, pose: StackPose, ms: Long) {
            val label = "${actor.id} $action"
            HiResSculpt.render(actor, pose, canvas.buf.out, mask, canvas)
            assertTrue(mask.count { it } > mask.size / 100, "$label $ms 画面为空或主体过小")
            for (part in parts) {
                val x = canvas.anchors.x(part)
                val y = canvas.anchors.y(part)
                assertTrue(x in 0f..1f && y in 0f..1f, "$label $ms $part ($x, $y)")
            }
            if (touchesClipPlane(mask, side)) clipped.putIfAbsent(label, "$ms ms")
        }

        for (actor in PixelStack.characters) {
            for (request in requests) {
                val track = MotionTrack(17)
                val duration = PixelStack.clipDurationMs(actor.body.action(request))
                for (i in 0..8) {
                    val ms = duration * i / 8
                    check(actor, request, track.sample(actor, request, ms, localMs = ms, context = MotionContext.LIST), ms)
                }
            }
            val scene = CompanionScene(actor.id, actor.id.hashCode())
            val seen = mutableSetOf<SceneAction>()
            val input = SceneInput()
            for (ms in 0L..27_000L step 50L) {
                val frame = scene.sample(actor, ms, input)
                if (ms % 500L != 0L) continue
                if (frame.intensity == 1f) seen += frame.action
                val base = PixelStack.pose("idle", ms)
                check(actor, frame.action.name, base.inScene(actor.id, frame), ms)
            }
            assertEquals(sceneProfile(actor.id).actions.toSet(), seen, actor.id)
        }
        assertTrue(clipped.isEmpty(), "触及画幅边界 $clipped")
    }
}

// 光栅器为描边保留两圈像素。最外两圈本来就不会写入主体遮罩。
internal fun touchesClipPlane(mask: BooleanArray, side: Int): Boolean {
    val end = side - 3
    for (i in 2..end) {
        if (mask[2 * side + i] || mask[end * side + i] ||
            mask[i * side + 2] || mask[i * side + end]) return true
    }
    return false
}
