package dev.ddgrcf.sidekick.motion

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DeerSceneTest {
    private val deer = PixelStack.characters.first { it.id == "spirit_deer" }
    private val feet = listOf("footL", "footR", "pawL", "pawR")

    private fun render(
        action: SceneAction, seconds: Float, weight: Float = 1f, yaw: Float = -0.14f,
        pose: StackPose = StackPose(), release: SceneRelease? = null,
    ): AvatarAnchors {
        val frame = SceneFrame(
            action = action, seconds = seconds, intensity = weight, yaw = yaw, release = release,
            state = if (release == null) CompanionState.FREE else CompanionState.WAITING,
        )
        val anchors = AvatarAnchors()
        PixelStack.renderFrame(deer, pose.inScene(deer.id, frame), anchors)
        return anchors
    }

    @Test fun approvalInterruptsGrazingWithAHeadLiftAndFourPlantedHooves() {
        fun interrupted(weight: Float) = render(SceneAction.NONE, 0f, 0f,
            release = SceneRelease(action = SceneAction.GRAZE, seconds = 2f, intensity = weight))
        val down = render(SceneAction.GRAZE, 2f)
        val start = interrupted(1f)
        val between = interrupted(0.5f)
        val up = interrupted(0f)
        assertEquals(down.y("mouth"), start.y("mouth"), 0.0001f)
        assertTrue(start.y("mouth") > between.y("mouth") + 0.1f)
        assertTrue(between.y("mouth") > up.y("mouth") + 0.1f)
        for (foot in feet) assertEquals(down.y(foot), between.y(foot), 0.0001f, foot)
    }

    @Test fun eatClipReusesTheGrazingPoseAndReturnsUpright() {
        val duration = PixelStack.clipDurationMs("eat")
        fun sample(time: Long) = render(SceneAction.NONE, 0f, 0f, pose = PixelStack.pose("eat", time))
        val bite = sample(duration / 2)
        assertTrue(bite.y("feet") - bite.y("mouth") in 0.005f..0.06f)
        assertTrue(bite.y("mouth") > sample(0L).y("mouth") + 0.25f)
        assertTrue(bite.y("mouth") > sample(duration).y("mouth") + 0.25f)
    }

    @Test fun grazeLowersMuzzleToGrassAndRaisesItAgainWithoutSlidingFeet() {
        // 自由待机在 3.1 秒本会刨地，进食时四蹄都应着地。
        val pose = StackPose(animSec = 3.1f)
        val rest = render(SceneAction.NONE, 0f)
        val halfway = render(SceneAction.GRAZE, 0.5f, 0.5f, pose = pose)
        val down = render(SceneAction.GRAZE, 2f, pose = pose)
        val raised = render(SceneAction.GRAZE, 4f, 0f)
        assertTrue(halfway.y("mouth") > rest.y("mouth") + 0.1f)
        assertTrue(down.y("mouth") > halfway.y("mouth") + 0.1f)
        assertTrue(down.y("feet") - down.y("mouth") in 0.005f..0.06f)
        assertEquals(rest.y("mouth"), raised.y("mouth"), 0.0001f)
        for (foot in feet) {
            assertEquals(rest.x(foot), down.x(foot), 0.0001f, foot)
            assertEquals(down.y("feet"), down.y(foot), 0.0001f, foot)
        }
    }

    @Test fun jawAndEarsHaveTheirOwnRhythmWhileGrazing() {
        val a = render(SceneAction.GRAZE, 0f)
        val b = render(SceneAction.GRAZE, 0.33f)
        fun gap(points: AvatarAnchors) = points.y("mouth") - points.y("eyeL")
        assertTrue(abs(gap(a) - gap(b)) > 0.002f)
        assertTrue(abs(a.y("earL") - b.y("earL")) > 0.005f)
        assertEquals(a.y("feet"), b.y("feet"))
    }

    @Test fun lookoutTurnsTowardObserverAndForagingPawsAtLeaves() {
        val rest = render(SceneAction.NONE, 0f)
        val lookout = render(SceneAction.LOOKOUT, 0f, yaw = -0.60f)
        val hooves = feet.map { lookout.x(it) }.sorted()
        assertTrue(hooves.zipWithNext().all { (left, right) -> right - left > 0.05f })
        fun eyeSpan(points: AvatarAnchors) = abs(points.x("eyeL") - points.x("eyeR"))
        assertTrue(eyeSpan(lookout) > eyeSpan(rest))
        assertTrue(lookout.y("mouth") < rest.y("mouth") - 0.01f)
        val search = render(SceneAction.FORAGE, 1.35f)
        assertTrue(search.y("mouth") > rest.y("mouth") + 0.12f)
        assertTrue(search.y("mouth") < search.y("feet") - 0.06f)
        assertEquals(listOf("pawR"), feet.filter { search.y(it) < search.y("feet") - 0.02f })
        val settled = render(SceneAction.FORAGE, 2f)
        for (foot in feet) assertEquals(settled.y("feet"), settled.y(foot), 0.0001f)
    }
}
