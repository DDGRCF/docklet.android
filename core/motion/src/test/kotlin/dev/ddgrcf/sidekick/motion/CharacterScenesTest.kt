package dev.ddgrcf.sidekick.motion

import dev.ddgrcf.sidekick.motion.growth.Growth
import kotlin.math.abs
import kotlin.test.*

class CharacterScenesTest {
    // 人偶、九尾狐、方块、方头，以及存档里仍会出现的芽芽。
    private val slots = (0..8) + 16 + (18..36)

    @Test fun everyCharacterHasDistinctAnimatedClipsThatReachItsOwnRig() {
        val signatures = mutableSetOf<List<StackPose>>()
        for (slot in slots) {
            val actor = PixelStack.character(slot)
            val profile = characterProfile(actor.id)
            assertEquals(profile, sceneProfile(actor.id))
            assertTrue(profile.actions.distinct().size >= 2, actor.id)
            val base = StackPose()
            // 两个姿态用同一时钟和视角，场景背景不参与比较，以免环境动画掩盖静止角色。
            val neutral = PixelStack.renderFrame(actor, base).copyOf()
            for (action in profile.actions) {
                val label = "${actor.id} $action"
                val clip = SceneFrame(action = action, intensity = 1f, habitat = profile.habitat)
                val poses = listOf(0.9f, 1.75f, 2.6f).map { t ->
                    base.characterScene(actor.id, clip.copy(seconds = t))
                }
                assertTrue(signatures.add(poses), "重复动作 $label")
                assertTrue(poses.distinct().size > 1, "姿态未更新 $label")
                assertTrue(poses.any { !PixelStack.renderFrame(actor, it).contentEquals(neutral) }, label)
                assertSame(base, base.characterScene(actor.id, clip.copy(intensity = 0f)))
            }
        }
    }

    @Test fun eyesFollowTheDisplayedBallAndOrbitRatherThanAnIndependentOscillator() {
        for (slot in slots) {
            val id = PixelStack.character(slot).id
            for (action in characterProfile(id).actions) {
                if (action != SceneAction.PLAY && action != SceneAction.ORBIT && action != SceneAction.SCAN) continue
                for (step in 0..50) {
                    val clip = SceneFrame(action, intensity = 1f, seconds = step * 0.1f)
                    val x = clip.propX(id) - 96f
                    val y = 86f - clip.propY()
                    val pose = StackPose().characterScene(id, clip)
                    if (abs(x) > 19f) assertTrue(x * pose.gazeX > 0f, "$id $action x")
                    if (abs(y) > 20f) assertTrue(y * pose.gazeZ > 0f, "$id $action y")
                }
            }
        }
    }

    @Test fun sceneCannotStealTheSessionOrOverrideItsInertia() {
        val base = StackPose(balanceX = 0.42f, balanceY = -0.37f, depth = -0.28f,
            pawL = 4.5f, reach = 0.97f, stride = -0.34f, stepLift = 0.7f, animSec = 44f)
        for (slot in slots) {
            val id = PixelStack.character(slot).id
            val profile = characterProfile(id)
            for (action in SceneAction.entries) {
                val clip = SceneFrame(action = action, seconds = 1.2f, intensity = 1f, habitat = profile.habitat)
                if (action !in profile.actions) {
                    assertSame(base, base.characterScene(id, clip))
                    continue
                }
                for (state in CompanionState.entries) {
                    val frame = clip.copy(state = state)
                    val pose = base.inScene(id, frame)
                    assertEquals(frame, pose.scene)
                    if (state != CompanionState.FREE) {
                        assertEquals(base, pose.copy(scene = null), "$id $action $state")
                    }
                    assertEquals(base.balanceX, pose.balanceX)
                    assertEquals(base.balanceY, pose.balanceY)
                    assertEquals(base.depth, pose.depth)
                    assertEquals(base.pawL, pose.pawL)
                    assertEquals(base.reach, pose.reach)
                    assertEquals(base.stride, pose.stride)
                    assertEquals(base.stepLift, pose.stepLift)
                    assertEquals(base.animSec, pose.animSec)
                }
            }
        }
    }

    @Test fun autonomousTurnIncludesTheCameraAndKeepsDollEyesOnTheFace() {
        for (slot in 0..8) {
            val id = PixelStack.character(slot).id
            for (action in characterProfile(id).actions) {
                for (step in 0..60) {
                    for (camera in listOf(-0.38f, 0.38f)) {
                        val scene = SceneFrame(action, intensity = 1f, seconds = step * 0.1f, yaw = camera)
                        val pose = StackPose().characterScene(id, scene)
                        assertTrue(abs(pose.yaw + pose.neck + camera) <= 0.401f, "$id $action")
                    }
                }
            }
        }
        // 骑士和青蛙的瞭望目标在左侧，模型默认偏右，不能背对目标。
        for ((id, bias) in listOf("cube_knight" to 0.24f, "head_frog" to 0.22f)) {
            val scene = SceneFrame(SceneAction.LOOKOUT, intensity = 1f, seconds = 2f, yaw = 0.38f)
            val pose = StackPose().characterScene(id, scene)
            assertTrue((pose.yaw + pose.neck + scene.yaw + bias) * (scene.propX(id) - 96f) > 0f, id)
        }
    }

    @Test fun handlessGesturesFollowTheActualClipAndLeaveBalanceIntact() {
        val tilt = StackInteraction(tiltX = 0.31f, tiltY = -0.23f)
        for (action in listOf("wave", "clap", "salute", "stretch", "coffee")) {
            val raw = PixelStack.pose(action, 420L, interaction = tilt)
            assertSame(raw, raw.headGesture("cube_bot", action))
            val gestures = mutableSetOf<StackPose>()
            for (slot in 27..35) {
                val actor = PixelStack.character(slot)
                val id = actor.id
                val pose = raw.headGesture(id, action)
                assertTrue(gestures.add(pose), "$id $action")
                assertEquals(raw.balanceX, pose.balanceX)
                assertEquals(raw.balanceY, pose.balanceY)
                assertEquals(raw.pawL, pose.pawL)
                assertEquals(raw.pawR, pose.pawR)
                assertEquals(raw.mood, pose.mood)
                assertSame(raw, raw.headGesture(id, "done"))
                val before = PixelStack.renderFrame(actor, raw).copyOf()
                assertFalse(PixelStack.renderFrame(actor, pose).contentEquals(before), "$id $action")
                if (action != "coffee") {
                    val end = PixelStack.pose(action, PixelStack.clipDurationMs(action) + 50L)
                    assertSame(end, end.headGesture(id, action))
                }
            }
        }
    }

    @Test fun everySegmentStaysContinuousWithoutInventingJumpsOrLimbs() {
        for (slot in slots) {
            val actor = PixelStack.character(slot, Growth(slot).preview(4))
            val id = actor.id
            val neutral = PixelStack.renderFrame(actor, StackPose()).copyOf()
            for (action in characterProfile(id).actions) {
                val label = "$id $action"
                var previous: StackPose? = null
                for (step in 0..140) {
                    val clip = SceneFrame(action = action, seconds = step * 0.05f, intensity = 1f)
                    val pose = StackPose().characterScene(id, clip)
                    if (step == 27) assertFalse(PixelStack.renderFrame(actor, pose).contentEquals(neutral), label)
                    assertEquals(0f, pose.airborne, label)
                    assertEquals(0f, pose.stepLift, label)
                    assertTrue(abs(pose.neck) <= 0.4f && abs(pose.roll) <= 0.3f, label)
                    assertTrue(pose.reach in 0f..1f && pose.compress in 0f..1f, label)
                    if (HiResSculpt.isCubeHead(id)) {
                        assertEquals(0f, pose.pawL, label)
                        assertEquals(0f, pose.pawR, label)
                    }
                    previous?.let {
                        assertTrue(abs(pose.yaw - it.yaw) < 0.1f, label)
                        assertTrue(abs(pose.pitch - it.pitch) < 0.1f, label)
                        assertTrue(abs(pose.roll - it.roll) < 0.1f, label)
                    }
                    previous = pose
                }
            }
        }
    }
}
