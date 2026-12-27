package dev.ddgrcf.sidekick.motion

import dev.ddgrcf.sidekick.motion.growth.Growth
import kotlin.math.abs
import kotlin.test.*

class CharacterScenesTest {
    private fun plan(id: String) = (CompanionBody.requireBody(id).rig as BodyRig.Joints).dynamics.plan

    private fun StackPose.characterScene(id: String, frame: SceneFrame) =
        plan(id).animate(CompanionBody.requireBody(id), this, frame)

    private val slots = RoomModels.slots.filter { PixelStack.character(it).body.rig is BodyRig.Joints }

    @Test fun everyCharacterHasDistinctAnimatedClipsThatReachItsOwnRig() {
        val signatures = mutableMapOf<List<StackPose>, Pair<CharacterPlan, SceneAction>>()
        for (slot in slots) {
            val actor = PixelStack.character(slot)
            val profile = plan(actor.id).profile
            assertEquals(profile, sceneProfile(actor.id))
            assertTrue(profile.actions.distinct().size >= 2, actor.id)
            val base = StackPose()
            // 两个姿态用同一时钟和视角，只比较伙伴自身动作。
            val neutral = PixelStack.renderFrame(actor, base).copyOf()
            for (action in profile.actions) {
                val label = "${actor.id} $action"
                val clip = SceneFrame(action = action, intensity = 1f)
                val poses = listOf(0.9f, 1.75f, 2.6f).map { t ->
                    base.characterScene(actor.id, clip.copy(seconds = t))
                }
                val key = plan(actor.id) to action
                assertEquals(key, signatures.getOrPut(poses) { key }, "不同方案重复动作 $label")
                assertTrue(poses.distinct().size > 1, "姿态未更新 $label")
                assertTrue(poses.any { !PixelStack.renderFrame(actor, it).contentEquals(neutral) }, label)
                assertSame(base, base.characterScene(actor.id, clip.copy(intensity = 0f)))
            }
        }
    }

    @Test fun headAndEarsLeadTheBodyIntoATurn() {
        for (slot in slots) {
            val id = PixelStack.character(slot).id
            val action = plan(id).profile.actions.first()
            fun turn(rate: Float) = StackPose().inScene(id,
                SceneFrame(action, intensity = 1f, seconds = 0.65f, turning = rate, turnLag = 0.3f * rate))
            val left = turn(-1f)
            val right = turn(1f)
            assertTrue(left.gazeX < right.gazeX, id)
            assertTrue(left.earLag > right.earLag, id)
        }
    }

    @Test fun sceneCannotStealTheSessionOrOverrideItsInertia() {
        val base = StackPose(balanceX = 0.42f, balanceY = -0.37f, depth = -0.28f,
            pawL = 4.5f, reach = 0.97f, stride = -0.34f, stepLift = 0.7f, animSec = 44f)
        for (slot in slots) {
            val id = PixelStack.character(slot).id
            val profile = plan(id).profile
            for (action in SceneAction.entries) {
                val clip = SceneFrame(action = action, seconds = 1.2f, intensity = 1f)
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
        for (slot in RoomModels.dolls + RoomModels.pets) {
            val id = PixelStack.character(slot).id
            for (action in plan(id).profile.actions) {
                for (step in 0..60) {
                    for (camera in listOf(-0.38f, 0.38f)) {
                        val scene = SceneFrame(action, intensity = 1f, seconds = step * 0.1f, yaw = camera)
                        val pose = StackPose().characterScene(id, scene)
                        assertTrue(abs(pose.yaw + pose.neck + camera) <= 0.401f, "$id $action")
                    }
                }
            }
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
            for (action in plan(id).profile.actions) {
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
