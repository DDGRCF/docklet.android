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
        pose: StackPose = StackPose(), release: SceneRelease? = null, turning: Float = 0f,
        travel: Float = 0f,
    ): AvatarAnchors {
        val frame = SceneFrame(
            action = action, seconds = seconds, intensity = weight, yaw = yaw, release = release,
            facing = yaw - frontYaw(deer.id), turning = turning, clock = seconds, turnTravel = travel,
            state = if (release == null) CompanionState.FREE else CompanionState.WAITING,
        )
        val anchors = AvatarAnchors()
        PixelStack.renderFrame(deer, pose.inScene(deer.id, frame), anchors)
        return anchors
    }

    @Test fun frontAndBackKeepFourSeparateContactsAndTheMuzzleFacesForwardAtRest() {
        val front = frontYaw(deer.id)
        for (yaw in listOf(front, -front)) {
            val a = render(SceneAction.NONE, 0f, yaw = yaw)
            val hooves = feet.map(a::x).sorted()
            assertTrue(hooves.zipWithNext().all { (l, r) -> r - l > 0.036f })
            for (foot in feet) assertEquals(a.y("feet"), a.y(foot), foot)
            val center = (a.x("eyeL") + a.x("eyeR")) * 0.5f
            assertEquals(center, a.x("mouth"), 0.005f)
        }
    }

    @Test fun deerLooksOverEitherShoulderInsteadOfHidingBehindItsBack() {
        val front = frontYaw(deer.id)
        for (side in listOf(-1, 1)) {
            val back = front + side * 2.93f
            for (action in sceneProfile(deer.id).actions) {
                val pose = render(action, 1.6f, yaw = back)
                assertTrue((pose.x("mouth") - pose.x("head")) * side > 0.07f, "$side $action")
                assertTrue(pose.y("feet") - pose.y("mouth") > 0.3f)
            }
        }
    }

    @Test fun pivotFollowsTurnTravelAcrossClipChangesAndSettlesOnAllFour() {
        fun raised(travel: Float, turn: Float, seconds: Float = 0f): List<String> {
            val pose = render(SceneAction.NONE, seconds, yaw = frontYaw(deer.id), turning = turn, travel = travel)
            return feet.filter { pose.y(it) < pose.y("feet") - 0.02f }
        }
        for (turn in listOf(-1f, 1f)) {
            assertEquals(listOf("footL", "pawR"), raised(0f, turn))
            assertTrue(raised(DeerPivot.STEP * 0.5f, turn).isEmpty())
            assertEquals(listOf("footR", "pawL"), raised(DeerPivot.STEP, turn))
            assertEquals(raised(DeerPivot.STEP, turn), raised(DeerPivot.STEP, turn, 3.75f))
        }
        assertTrue(raised(DeerPivot.STEP, 0f).isEmpty())
    }

    @Test fun plantedHoovesStayInPlaceThroughTheTurnAndTorsoFollowsTheSupportingForeleg() {
        for (dir in listOf(-1f, 1f)) for (step in 1..2) {
            val planted = if (step == 1) listOf("footL", "pawR") else listOf("footR", "pawL")
            fun sample(offset: Float) = render(
                SceneAction.NONE, 0f, yaw = frontYaw(deer.id) + dir * offset,
                turning = dir, travel = step * DeerPivot.STEP + offset,
            )
            val mid = sample(0f)
            val shift = mid.x("body") - mid.x("feet")
            assertTrue(shift * (mid.x(planted[1]) - mid.x("feet")) > 0f)
            for (offset in listOf(-0.19f, -0.10f, 0.10f, 0.19f)) {
                val frame = sample(offset)
                for (hoof in planted) {
                    assertEquals(mid.x(hoof), frame.x(hoof), 0.0001f, hoof)
                    assertEquals(frame.y("feet"), frame.y(hoof), 0.0001f, hoof)
                }
            }
        }
    }

    @Test fun grazingWaitsForSupportAndWeightMovesForwardAsTheHeadDrops() {
        val profile = 0f
        fun sample(turn: Float) = render(SceneAction.GRAZE, 1.35f, yaw = profile, turning = turn)
        val down = sample(0f)
        val slowing = sample(0.5f)
        val turning = sample(1f)
        assertTrue(down.y("mouth") > slowing.y("mouth") && slowing.y("mouth") > turning.y("mouth"))
        assertTrue(down.x("body") > turning.x("body") + 0.005f)
        for (foot in feet) assertEquals(down.y("feet"), down.y(foot), 0.0001f)
        val searching = render(SceneAction.FORAGE, 1.35f, yaw = profile, turning = 0.8f, travel = DeerPivot.STEP)
        for (foot in listOf("footL", "pawR")) assertEquals(searching.y("feet"), searching.y(foot), 0.0001f)
    }

    @Test fun residualSwingMovesTheTailAndBellWithoutDisplacingTheMuzzleOrFeet() {
        val front = frontYaw(deer.id)
        fun sample(lag: Float, anchors: AvatarAnchors): IntArray {
            val frame = SceneFrame(yaw = front + 0.78f, facing = 0.78f, turnLag = lag)
            return PixelStack.renderFrame(deer, StackPose(scene = frame), anchors).copyOf()
        }
        val a = AvatarAnchors()
        val b = AvatarAnchors()
        assertTrue(!sample(-0.35f, a).contentEquals(sample(0.35f, b)))
        for (p in feet + "mouth") {
            assertEquals(a.x(p), b.x(p), p)
            assertEquals(a.y(p), b.y(p), p)
        }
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
