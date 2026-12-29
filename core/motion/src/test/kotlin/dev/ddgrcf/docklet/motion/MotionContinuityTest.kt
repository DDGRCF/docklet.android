package dev.ddgrcf.docklet.motion

import kotlin.math.abs
import kotlin.test.*

class MotionContinuityTest {
    @Test fun slowListWakeStartsTheSameTransitionAsOneVisibleFrame() {
        for (actor in PixelStack.characters) {
            val motion = MotionContinuity(actor.body)
            motion.step(StackPose(mood = "stopped", rest = 1f), 0)
            val wake = motion.step(StackPose(mood = "working"), 250)
            assertTrue(wake.settling, actor.id)
            assertTrue(wake.rest in 0.7f..0.99f, actor.id)
            val settled = motion.step(StackPose(mood = "working"), 540)
            assertFalse(settled.settling, actor.id)
            assertEquals(0f, settled.rest, actor.id)
        }
    }

    @Test fun legsCanChangeDirectionWithoutCancellingTheNeckRelease() {
        val frame = SceneFrame(turning = -0.78f, turnTravel = 1.2f,
            release = SceneRelease(SceneAction.SNIFF, 2f, 0.7f, turning = 0.08f))
        val joints = frame.joints()
        assertEquals(-0.78f, joints.turning)
        assertEquals(1.2f, joints.turnTravel)
        assertEquals(0.08f, joints.postureTurn)
        assertEquals(0.7f, joints.intensity)
    }

    @Test fun returningToWorkDoesNotSnapTheHeadUpOnTheSecondFrame() {
        // 对应吃草、嗅探和伏身中途转向的三个可重复时点。限制起步两帧，保留后续抬头幅度。
        for ((slot, at) in listOf(15 to 29_000L, 45 to 13_000L, 51 to 24_000L)) {
            val actor = PixelStack.character(slot)
            val motion = CompanionMotion(actor.id, slot * 443 + 17)
            val idle = CompanionInput(CompanionState.FREE, "idle", motion = StackInteraction())
            val work = idle.copy(activity = CompanionState.WORKING, action = "working")
            fun frame(t: Long) = motion.sample(actor, t, if (t <= at) idle else work, MotionContext.CHAT)
            for (t in 0L until at step 40L) frame(t)
            var last: AvatarAnchors? = null
            for (t in at..at + 80L step 40L) {
                val head = AvatarAnchors()
                PixelStack.renderFrame(actor, frame(t), head)
                last?.let {
                    val dx = head.x("head") - it.x("head")
                    val dy = head.y("head") - it.y("head")
                    assertTrue(kotlin.math.hypot(dx, dy) < 0.04f, "${actor.id} at $t")
                }
                last = head
            }
        }
    }

    @Test fun interruptedActionsKeepTheirLastPoseButReportNewWorkImmediately() {
        for (actor in PixelStack.characters) {
            val motion = CompanionMotion(actor.id, actor.id.hashCode())
            fun sample(now: Long, state: CompanionState, action: String) =
                motion.sample(actor, now, CompanionInput(state, action), MotionContext.CHAT)
            for (t in 0L..30_000L step 1000L) {
                for (i in 0..24) sample(t + 32 * i, CompanionState.FREE, "idle")
                val before = sample(t + 800, CompanionState.FREE, "idle")
                val at = sample(t + 801, CompanionState.WAITING, "approval")
                val label = actor.id + " " + t
                assertEquals(CompanionState.WAITING, at.scene?.state, label)
                assertEquals("approval", at.clip, label)
                assertTrue(at.settling && at.articulated, label)
                assertTrue(abs(at.neck - before.neck) < 0.01f, label)
                assertTrue(abs(at.pawL - before.pawL) < 0.05f, label)
                assertTrue(abs(at.headLift - before.headLift) < 0.02f, label)
                assertSame(at, actor.body.articulate(at, FloatArray(25)))
                val follow = sample(t + 820, CompanionState.WORKING, "working")
                assertEquals(CompanionState.WORKING, follow.scene?.state, label)
                assertTrue(follow.settling, label)
            }
            val settled = sample(31_200, CompanionState.WORKING, "working")
            assertFalse(settled.settling)
            assertEquals(0f, settled.headLift)
            assertEquals(0f, settled.chestDrop)
            assertFalse(sample(40_000, CompanionState.FREE, "idle").settling)
        }
    }

    @Test fun wristsRecoilIndependentlyAndGripOverridesRelease() {
        for (actor in PixelStack.characters.take(9)) {
            val track = MotionContinuity(actor.body)
            track.step(StackPose(), 0)
            val lifted = StackPose(pawL = 4f)
            val swing = track.step(lifted, 40)
            assertTrue(swing.wristL > 0f)
            assertEquals(0f, swing.wristR)
            val hold = track.step(lifted, 300)
            assertTrue(hold.wristL < 0.05f)
            assertTrue(track.step(StackPose(), 350).wristL < 0f)
            val grip = track.step(StackPose(gripping = true, pawL = 5.2f, pawR = 5.2f), 360)
            assertFalse(grip.settling)
            assertEquals(5.2f, grip.pawL)
            assertEquals(0f, grip.wristL)
            assertTrue(track.step(StackPose(), 375).pawL > 4f)
            assertEquals(0f, track.step(StackPose(), 2000).wristL)
        }
    }

    @Test fun shortArcAndLiveBalanceSurviveConsecutiveInterruptions() {
        val motion = MotionContinuity(PixelStack.character(0).body)
        motion.step(StackPose(yaw = 3.12f), 0)
        val work = StackPose(yaw = -3.12f, mood = "working", balanceX = 0.7f, depth = -0.2f)
        val blend = motion.step(work, 80)
        assertTrue(abs(blend.yaw) > 3f)
        assertEquals(0.7f, blend.balanceX)
        assertEquals(-0.2f, blend.depth)
        val now = motion.step(StackPose(mood = "approval"), 80)
        assertEquals(blend.yaw, now.yaw)
        assertEquals("approval", now.clip)
    }
}
