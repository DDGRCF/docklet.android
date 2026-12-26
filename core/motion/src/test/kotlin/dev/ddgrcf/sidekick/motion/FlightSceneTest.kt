package dev.ddgrcf.sidekick.motion

import kotlin.math.PI
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** 固定镜头及全局动作时钟，通过部件相对位置检查动作，排除角色整体平移。 */
class FlightSceneTest {
    private val preview = ModelPreview()
    private val profile = ModelView.DEFAULT.orbit(0.25f, 0f)

    private fun render(
        id: String, action: SceneAction, seconds: Float, view: ModelView = ModelView.DEFAULT,
        weight: Float = 1f, pose: StackPose = StackPose(animSec = 0.25f),
    ): AvatarAnchors {
        val actor = PixelStack.characters.first { it.id == id }
        val frame = SceneFrame(action = action, intensity = weight, seconds = seconds)
        preview.render(actor, pose.copy(scene = frame), view)
        return preview.anchors
    }

    @Test fun phoenixFacesForwardWithTwoEyesAndOccludesBothFromBehind() {
        val phoenix = PixelStack.characters.first { it.id == "phoenix" }
        fun sample(yaw: Float): Int {
            val pose = StackPose(animSec = 0.2f, outline = false, ao = false, scene = SceneFrame(yaw = yaw, facing = yaw))
            return preview.render(phoenix, pose, ModelView.DEFAULT).count { it == SculptCanvas.PUPIL_DARK_ARGB }
        }
        val front = sample(0f)
        val a = preview.anchors
        assertTrue(front > 24, "正面眼部像素 $front")
        assertTrue(a.x("eyeR") - a.x("eyeL") > 0.06f)
        assertTrue(a.x("mouth") in a.x("eyeL")..a.x("eyeR"))
        val back = sample(PI.toFloat())
        assertEquals(0, back)
        assertTrue(a.x("eyeL") - a.x("eyeR") > 0.06f)
    }

    @Test fun steeringChangesTheLeadingAndTrailingJointsBeforeTheViewTurns() {
        fun relativeX(id: String, part: String, steering: Float): Float {
            val actor = PixelStack.characters.first { it.id == id }
            val frame = SceneFrame(yaw = frontYaw(id), turning = steering)
            preview.render(actor, StackPose(animSec = 0.2f, scene = frame), ModelView.DEFAULT)
            return preview.anchors.x(part) - preview.anchors.x("body")
        }
        for (id in listOf("phoenix", "azure_dragon", "ember_dragon", "frost_dragon", "storm_dragon", "koi_fish")) {
            assertTrue(relativeX(id, "mouth", 0.8f) > relativeX(id, "mouth", -0.8f) + 0.04f, id)
        }
        assertTrue(relativeX("star_jellyfish", "pawL", 0.8f) <
            relativeX("star_jellyfish", "pawL", -0.8f) - 0.04f)
    }

    @Test fun dragonHeadPassesThroughDepthDuringCruiseAndClawsBank() {
        for (id in listOf("azure_dragon", "ember_dragon", "frost_dragon", "storm_dragon")) {
            // 从侧面看，模型的世界纵深就是画面横坐标。
            val near = render(id, SceneAction.GLIDE, 0f, profile).x("head")
            val far = listOf(1.5f, 2f, 2.5f).minOf { render(id, SceneAction.GLIDE, it, profile).x("head") }
            assertTrue(near - far > 0.07f, id)
            val before = render(id, SceneAction.NONE, 1f)
            val x = before.x("pawL")
            val y = before.y("pawL")
            val after = render(id, SceneAction.BANK, 1f)
            assertTrue(abs(after.x("pawL") - x) + abs(after.y("pawL") - y) > 0.005f, id)
        }
    }

    @Test fun phoenixBanksWithOpposingWingsAndTucksFeetWhileGliding() {
        fun wingHeight(seconds: Float): Float {
            val a = render("phoenix", SceneAction.BANK, seconds)
            return a.y("pawR") - a.y("pawL")
        }
        assertTrue(wingHeight(1.1f) < -0.04f)
        assertTrue(wingHeight(3.4f) > 0.04f)
        fun foot(action: SceneAction): Float {
            val a = render("phoenix", action, 1.1f, profile)
            return a.x("footR") - a.x("body")
        }
        assertTrue(foot(SceneAction.GLIDE) < foot(SceneAction.NONE) - 0.015f)
    }

    @Test fun jellyfishKeepsItsTendrilsWhenViewedEdgeOn() {
        val actor = PixelStack.characters.first { it.id == "star_jellyfish" }
        fun coverage(angle: Float): Int {
            val pose = StackPose(animSec = 0.4f, outline = false, scene = SceneFrame(yaw = angle, facing = angle))
            val pixels = preview.render(actor, pose, ModelView.DEFAULT)
            var count = 0
            // 取伞缘下方，避开星核和伞膜的高光。
            for (i in pixels.size * 3 / 5 until pixels.size) if (pixels[i] ushr 24 > 128) count++
            return count
        }
        val face = coverage(0f)
        assertTrue(face > 200)
        assertTrue(coverage(PI.toFloat() / 2f) > face / 2)
        assertTrue(coverage(-PI.toFloat() / 2f) > face / 2)
    }

    @Test fun koiDipsItsMuzzleAndJellyfishRetractsTendrils() {
        fun relativeY(id: String, part: String, action: SceneAction): Float {
            val a = render(id, action, 1f)
            return a.y(part) - a.y("body")
        }
        assertTrue(relativeY("koi_fish", "mouth", SceneAction.DIVE) >
            relativeY("koi_fish", "mouth", SceneAction.SWIM) + 0.05f)
        assertTrue(relativeY("star_jellyfish", "pawL", SceneAction.DIVE) <
            relativeY("star_jellyfish", "pawL", SceneAction.SWIM) - 0.04f)
    }

    @Test fun swimmingAndGlidingStillAllowIndependentLimbInput() {
        for (id in listOf("phoenix", "koi_fish", "star_jellyfish")) {
            val action = sceneProfile(id).actions.first()
            val before = render(id, action, 1f)
            val hand = before.y("pawR")
            val after = render(id, action, 1f, pose = StackPose(animSec = 0.25f, pawR = 4f))
            assertTrue(after.y("pawR") < hand - 0.02f, id)
        }
    }

    @Test fun zeroWeightLeavesAnchorsUnchangedIncludingImuAndHandInput() {
        val pose = StackPose(animSec = 1.2f, pawR = 3f, balanceX = 0.5f, depth = -0.24f)
        for (id in listOf("azure_dragon", "ember_dragon", "frost_dragon", "storm_dragon",
            "phoenix", "koi_fish", "star_jellyfish")) {
            val actor = PixelStack.characters.first { it.id == id }
            preview.render(actor, pose, ModelView.DEFAULT)
            val hand = preview.anchors.y("pawR")
            val head = preview.anchors.x("head")
            for (action in sceneProfile(id).actions) {
                val result = render(id, action, 2f, weight = 0f, pose = pose)
                assertEquals(hand, result.y("pawR"), 0.00001f, id)
                assertEquals(head, result.x("head"), 0.00001f, id)
            }
        }
    }
}
