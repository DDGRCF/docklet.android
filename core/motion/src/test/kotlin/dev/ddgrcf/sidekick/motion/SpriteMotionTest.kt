package dev.ddgrcf.sidekick.motion

import kotlin.math.abs
import kotlin.test.*

class SpriteMotionTest {
    // 与 assets/sprites/hd/glb.mjs 的导出时间轴一致，包含闭环终帧。
    private enum class Clip(val seconds: Float, val steps: Int) {
        IDLE(3.6f, 24), LOOK(3.2f, 24), SKILL(2.4f, 32)
    }

    private val parts = listOf("head", "eyeL", "eyeR", "mouth", "body", "pawL", "pawR", "feet")

    @Test fun spriteFramesOnlySendThePoseAndRejectInvalidMeshReferences() {
        val buf = SculptCanvas.acquireBuffer()
        val canvas = buf.canvasFor(AvatarResolution.LIST)
        for ((index, slot) in RoomModels.sprites.withIndex()) {
            val actor = PixelStack.character(slot)
            HiResSculpt.render(actor, StackPose(), canvas.buf.out, null, canvas)
            val batch = canvas.buf.batch
            assertEquals(12, batch.words[0])
            assertEquals(index, batch.words[1])
            val bones = batch.words[2]
            assertTrue(bones in 1..128)
            assertEquals(8 + bones * 12, batch.used, actor.id)
        }
        val backend = AndroidAvatar()
        val bytes = byteArrayOf(1, 0, 0)
        assertFalse(backend.bind(0, 1, bytes, -1))
        assertFalse(backend.bind(0, 1, bytes, bytes.size + 1))
        assertFalse(backend.bind(0, 1, bytes, 0))
        val invalid = intArrayOf(12, RoomModels.sprites.size, 1)
        assertEquals(-1L, backend.draw(invalid, invalid.size, 32, 0, 1f, IntArray(1024), null, null, null))
    }

    @Test fun releasingGraphicsTwiceAllowsTheSameRigToRenderAgain() {
        val actor = PixelStack.character(41)
        val anchors = AvatarAnchors()
        fun draw() = PixelStack.renderFrame(actor, StackPose(), AvatarResolution.LIST, anchors)
        val before = draw().copyOf()
        NativeAvatar.release()
        NativeAvatar.release()
        assertContentEquals(before, draw(), "释放设备后应按原姿势恢复谱尼及其眼纹")
    }

    @Test fun gesturesRaiseTheRequestedLimbAndLeaveTheAuthoredSkillIntact() {
        val anchors = AvatarAnchors()
        for (slot in RoomModels.sprites) {
            val actor = PixelStack.character(slot)
            fun draw(p: StackPose) = PixelStack.renderFrame(actor, p, AvatarResolution.LIST, anchors)
            draw(StackPose())
            val left = anchors.y("pawL")
            val right = anchors.y("pawR")
            for (side in listOf("L", "R")) {
                val pose = if (side == "L") StackPose(pawL = 3.2f) else StackPose(pawR = 3.2f)
                draw(pose)
                // 部分角色抬手时镜头稍微后退，两只手一起随之缩放。
                val deltaL = left - anchors.y("pawL")
                val deltaR = right - anchors.y("pawR")
                val lift = if (side == "L") deltaL - deltaR else deltaR - deltaL
                assertTrue(lift > 0.02f, "${actor.id} $side 手臂未独立抬起")
            }
            val skill = StackPose(mood = actor.body.action("signature"), elapsedSec = 1.1f)
            val expected = draw(skill).copyOf()
            assertContentEquals(expected, draw(skill.copy(pawR = 3.2f, pawIn = 1f)), actor.id)
        }
    }

    @Test fun everySpriteKeyframeStaysVisibleAndReturnsToItsStartingPose() {
        val canvas = SculptCanvas.acquireBuffer().canvasFor(AvatarResolution.LIST)
        val side = canvas.buf.side
        assertEquals(192, side)
        val mask = BooleanArray(side * side)
        val pixels = canvas.buf.out
        val firstPixels = IntArray(pixels.size)
        for (slot in 36..44) {
            val actor = PixelStack.characters[slot]
            val look = actor.body.profile.actions.first { it == SceneAction.LOOKOUT || it == SceneAction.BANK }
            val skill = actor.body.action("signature")
            for (clip in Clip.entries) {
                val name = "${actor.id} $clip"
                val frames = mutableSetOf<Int>()
                var initial = FloatArray(0)
                var moved = false
                for (i in 0..clip.steps) {
                    val time = clip.seconds * (i.toFloat() / clip.steps)
                    // 仅推进对应的一个时钟，避免镜头、徽标或喷火遮盖真实的蒙皮运动。
                    val pose = when (clip) {
                        Clip.IDLE -> StackPose(animSec = time)
                        Clip.LOOK -> StackPose(scene = SceneFrame(look, intensity = 1f, seconds = time))
                        Clip.SKILL -> StackPose(mood = skill, elapsedSec = time)
                    }
                    HiResSculpt.render(actor, pose, pixels, mask, canvas)
                    val label = "$name #$i"
                    checkFrame(canvas.anchors, mask, side, label)
                    frames.add(pixels.contentHashCode())
                    val world = canvas.sprite.worldMatrices()
                    assertTrue(world.all { it.isFinite() }, "$label 骨架矩阵异常")
                    if (i == 0) {
                        initial = world.copyOf()
                        pixels.copyInto(firstPixels)
                    }
                    val changed = initial.indices.any { abs(initial[it] - world[it]) > 0.00001f }
                    moved = moved || changed
                    if (i == clip.steps) {
                        assertFalse(changed, "$label 骨架未回到首帧")
                        assertContentEquals(firstPixels, pixels, "$label 画面未闭环")
                    }
                }
                assertTrue(moved, "$name 骨架静止")
                assertTrue(frames.size > 2, "$name 网格未随骨架运动")
            }
        }
    }

    @Test fun focusAndSkillJoinContinuousMotionWithoutSwitchingTheWholeRig() {
        val canvas = SculptCanvas.acquireBuffer().canvasFor(AvatarResolution.THUMBNAIL)
        for (slot in RoomModels.sprites) {
            val actor = PixelStack.character(slot)
            fun world(p: StackPose): FloatArray {
                HiResSculpt.render(actor, p, canvas.buf.out, null, canvas)
                return canvas.sprite.worldMatrices()
            }
            fun delta(a: FloatArray, b: FloatArray) = a.indices.maxOf { abs(a[it] - b[it]) }

            val idle = StackPose(animSec = 0.83f)
            val base = world(idle)
            val a = world(idle.copy(focus = 0.299f))
            val b = world(idle.copy(focus = 0.301f))
            assertTrue(delta(a, b) < 0.01f, "${actor.id} 观察过渡跳变")
            assertTrue(delta(base, a) > 0.001f, "${actor.id} 观察没有渐入")
            val focused = idle.copy(focus = 1f, orbitClock = 0.83f)
            val watching = SceneFrame(SceneAction.LOOKOUT, intensity = 0.1f, seconds = 1.25f)
            assertContentEquals(world(focused), world(focused.copy(scene = watching)), actor.id)
            val skill = StackPose(mood = actor.body.signature, animSec = idle.animSec)
            for (time in listOf(0f, 2.4f)) {
                assertContentEquals(base, world(skill.copy(elapsedSec = time)), "${actor.id} 技能首尾跳变")
            }
            assertTrue(delta(base, world(skill.copy(elapsedSec = 1.2f))) > 0.01f, actor.id)
            val lean = idle.copy(balanceX = 0.6f, earLag = 0.3f, compress = 0.35f)
            val right = world(lean)
            val left = world(lean.copy(balanceX = -0.6f, earLag = -0.3f))
            assertTrue(delta(left, right) > 0.02f, "${actor.id} 未响应倾斜")
            assertContentEquals(base, world(idle), "${actor.id} 其他片段残留")
        }
    }

    private fun checkFrame(anchors: AvatarAnchors, mask: BooleanArray, side: Int, label: String) {
        assertTrue(mask.count { it } > mask.size / 100, "$label 主体过小或缺失")
        assertFalse(touchesClipPlane(mask, side), "$label 模型触及画幅边界")
        for (part in parts) {
            val x = anchors.x(part)
            val y = anchors.y(part)
            assertTrue(x in 0f..1f && y in 0f..1f, "$label $part ($x, $y)")
        }
        assertTrue(anchors.x("eyeL") < anchors.x("eyeR"), "$label 双眼锚点错位")
    }
}
