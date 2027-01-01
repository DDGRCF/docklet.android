package dev.ddgrcf.docklet.motion

import kotlin.test.*

class AvatarFacetTest {
    @Test fun bodyActuallyProjectsItsConfiguredMesh() {
        val c = SculptCanvas.Buffer().canvas
        val failed = mutableListOf<String>()
        for (slot in RoomModels.slots) {
            val actor = PixelStack.character(slot)
            if (actor.body.build == BodyShape.POD) {
                assertNull(actor.detail, actor.id)
                continue
            }
            val configured = assertNotNull(actor.detail, actor.id)
            val body = actor.body
            val pose = body.orient(PixelStack.pose("idle", 800L, reduced = false))
            val f = body.framing
            fun draw(detail: Facet, angle: Float): IntArray {
                c.reset(pose.yaw + body.build.bias + angle, body.build.bias, ox = f.ox, oy = f.oy, scale = f.scale)
                c.detail = detail
                body.rig.draw(c, actor, pose)
                c.finishForInspection()
                return c.buf.out
            }
            // 切换为明显不同的切面，在三个观察角中至少有一个能看见差异。
            val other = if (configured == Facet.STAR) Facet.PRISM else Facet.STAR
            val visible = listOf(0f, -0.6f, 0.6f).any { yaw ->
                val pixels = draw(configured, yaw).copyOf()
                !pixels.contentEquals(draw(other, yaw))
            }
            if (!visible) failed.add(actor.id)
        }
        assertTrue(failed.isEmpty(), "以下角色未显示配置的切面 $failed")
    }

    @Test fun tiltedNeedlesAndGradientFacesHaveNoHoles() {
        val c = SculptCanvas.Buffer().canvas
        val white = SculptCanvas.WHITE_ARGB
        val blue = SculptCanvas.SKY_ARGB
        for (sx in listOf(-1f, 1f)) for (sy in listOf(-1f, 1f)) {
            c.reset(0f)
            c.line(-80f * sx, -40f * sy, 0f, 80f * sx, 40f * sy, 0f, 4f, 1f, white)
            c.finishForInspection()
            for (i in -60..60) assertTrue(c.buf.mask[(192 + i * sy.toInt()) * 384 + 192 + 2 * i * sx.toInt()])
            c.reset(0f)
            c.quad(-60f*sx, -50f*sy, 0f, white, 60f*sx, -50f*sy, 0f, blue,
                60f*sx, 50f*sy, 0f, white, -60f*sx, 50f*sy, 0f, blue)
            c.finishForInspection()
            for (y in 117..267) for (x in 102..282) assertTrue(c.buf.mask[y * 384 + x])
        }
    }
}
