package dev.ddgrcf.sidekick.motion

import kotlin.math.PI
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

class BlockDynamicsTest {
    private val right = SceneFrame(turning = 0.8f, turnBank = 0.65f, turnLag = 0.26f)
    private val left = SceneFrame(turning = -0.8f, turnBank = -0.65f, turnLag = -0.26f)

    @Test fun localJointsMirrorTheTurnAndLeaveActiveGesturesAlone() {
        val base = StackPose(
            balanceX = 0.32f, balanceY = -0.4f, depth = -0.26f, roll = 0.12f, yaw = 0.37f,
            stepLift = 0.32f, stride = -0.4f, pawL = 4.5f, pawR = 1.2f, reach = 0.76f, mood = "approval",
        )
        val asleep = base.copy(mood = "stopped", rest = 1f)
        for (model in BlockDynamics.entries) {
            assertSame(base, model.apply(base, SceneFrame()))
            assertSame(asleep, model.apply(asleep, right))
            val a = model.apply(base, left)
            val b = model.apply(base, right)
            assertTrue(a.gazeX < 0f && a.neck < 0f && a.earLag > 0f, model.name)
            assertEquals(-a.gazeX, b.gazeX, 0.0001f)
            assertEquals(-a.neck, b.neck, 0.0001f)
            assertEquals(-a.earLag, b.earLag, 0.0001f)
            assertEquals(a.earLeft, b.earRight, 0.0001f)
            assertEquals(a.earRight, b.earLeft, 0.0001f)
            assertEquals(base, b.copy(gazeX = 0f, neck = 0f, earLag = 0f, earLeft = 0f, earRight = 0f))
            val drowsy = model.apply(base.copy(rest = 0.5f), right)
            assertEquals(b.earLag * 0.5f, drowsy.earLag, 0.0001f)
        }
    }

    @Test fun residualLagReachesEveryModelWithoutMovingItsFaceOrRestartingAStep() {
        val base = StackPose(animSec = 0.45f)
        for (model in BlockDynamics.entries) {
            val actor = PixelStack.characters.single { it.id == "cube_${model.name.lowercase()}" }
            fun pose(lag: Float): StackPose {
                val f = SceneFrame(yaw = frontYaw(actor.id) + 0.46f, turnLag = lag, state = CompanionState.WAITING)
                val pose = base.inScene(actor.id, f)
                assertEquals(model.apply(base, f).copy(scene = f), pose, actor.id)
                assertEquals(0f, pose.stepLift, actor.id)
                return pose
            }
            // 只有附件在收势。固定镜头、时钟、关节输入，防止靠整体旋转通过像素检查。
            val a = AvatarAnchors()
            val b = AvatarAnchors()
            val before = PixelStack.renderFrame(actor, pose(-0.36f), a).copyOf()
            val after = PixelStack.renderFrame(actor, pose(0.36f), b)
            assertTrue(before.indices.count { before[it] != after[it] } > 24, actor.id)
            for (part in listOf("body", "eyeL", "eyeR", "mouth")) {
                assertEquals(a.x(part), b.x(part), 0.0001f, "${actor.id} $part")
                assertEquals(a.y(part), b.y(part), 0.0001f, "${actor.id} $part")
            }
        }
    }

    @Test fun opposingWingAndBootTravelAreIndependentOfTheJoystick() {
        fun anchors(id: String, yaw: Float, lag: Float): AvatarAnchors {
            val actor = PixelStack.characters.single { it.id == id }
            val frame = SceneFrame(yaw = frontYaw(id) + yaw, turnLag = lag)
            return AvatarAnchors().also { PixelStack.renderFrame(actor, StackPose().inScene(id, frame), it) }
        }
        val side = PI.toFloat() / 2f
        val astro = anchors("cube_astro", side, 0f)
        val drift = anchors("cube_astro", side, 0.4f)
        assertTrue(drift.x("footL") < astro.x("footL"))
        assertTrue(drift.x("footR") > astro.x("footR"))
        val owl = anchors("cube_owl", 0f, 0f)
        val wing = anchors("cube_owl", 0f, 0.4f)
        assertTrue(wing.y("pawL") < owl.y("pawL"))
        assertTrue(wing.y("pawR") > owl.y("pawR"))
        val arcade = anchors("cube_arcade", 0f, 0f)
        val stick = anchors("cube_arcade", 0f, 0.4f)
        assertTrue(stick.x("pawL") < arcade.x("pawL"))
        assertEquals(arcade.y("pawR"), stick.y("pawR"), 0.0001f)
    }
}
