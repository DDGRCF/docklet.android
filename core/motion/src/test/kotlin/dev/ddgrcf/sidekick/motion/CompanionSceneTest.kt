package dev.ddgrcf.sidekick.motion

import kotlin.math.abs
import kotlin.test.*

class CompanionSceneTest {
    @Test fun eachPartnerReachesEveryDeclaredClipWithoutChangingHabitatOrSnappingTheCamera() {
        val habitats = mutableSetOf<Habitat>()
        var count = 0
        for (actor in PixelStack.characters) {
            val id = actor.id
            val profile = sceneProfile(id)
            val scene = CompanionScene(id)
            val seen = mutableSetOf<SceneAction>()
            var last: SceneFrame? = null
            val clips = profile.actions
            assertEquals(clips.size, clips.toSet().size, id)
            assertTrue(clips.size >= 2 && clips.none { it == SceneAction.NONE || it == SceneAction.REST }, id)
            for (ms in 0L..27_000L step 50L) {
                val f = scene.sample(actor, ms, SceneInput())
                assertEquals(profile.habitat, f.habitat, id)
                assertTrue(f.intensity in 0f..1f && f.action in clips, id)
                last?.let {
                    assertTrue(abs(it.yaw - f.yaw) < 0.10f && abs(it.pitch - f.pitch) < 0.10f, id)
                    if (it.action != f.action) {
                        assertTrue(it.intensity < 0.01f && f.intensity == 0f, id)
                        assertEquals(clips[(clips.indexOf(it.action) + 1) % clips.size], f.action, id)
                    }
                }
                if (f.intensity == 1f) seen += f.action
                last = f
            }
            assertEquals(clips.toSet(), seen, id)
            habitats += profile.habitat
            count += seen.size
        }
        assertEquals(Habitat.entries.toSet(), habitats)
        assertEquals(73 + 2, count) // 36 款可选角色和旧存档的芽芽
    }

    @Test fun phoneStillMovesEveryStateWhileProtectedPhasesStopLeisure() {
        for (actor in PixelStack.characters) {
            val scene = CompanionScene(actor.id)
            var time = 0L
            for (state in CompanionState.entries) {
                val input = SceneInput(state, night = true)
                scene.sample(actor, time, input)
                val still = scene.sample(actor, time + 1100, input)
                val moved = scene.sample(actor, time + 1150, input.copy(tiltX = 0.45f, tiltY = -0.45f))
                assertTrue(moved.night && moved.parallax > still.parallax && moved.elevation < still.elevation)
                assertEquals(state, moved.state)
                when (state) {
                    CompanionState.FREE -> assertTrue(moved.action in sceneProfile(actor.id).actions)
                    CompanionState.SLEEPING -> assertEquals(SceneAction.REST, moved.action)
                    else -> {
                        assertEquals(SceneAction.NONE, moved.action)
                        assertEquals(0f, moved.intensity)
                        assertNull(moved.release)
                    }
                }
                time += 1200
            }
        }
    }

    @Test fun interruptionReleasesTheNeckAndLongAbsenceDoesNotReplayOrCatchUp() {
        val deer = PixelStack.character(15)
        val scene = CompanionScene(deer.id)
        val idle = SceneInput()
        scene.sample(deer, 0, idle)
        val first = scene.sample(deer, 1100, idle)
        val approval = idle.copy(state = CompanionState.WAITING)
        val stop = scene.sample(deer, 1150, approval)
        assertEquals(first.action, stop.release?.action)
        assertEquals(first.intensity, stop.release?.intensity)
        assertEquals(SceneAction.NONE, stop.action)
        assertEquals(0.5f, scene.sample(deer, 1310, approval).release!!.intensity, 0.001f)
        assertNull(scene.sample(deer, 1470, approval).release)
        val next = scene.sample(deer, 1600, idle)
        assertNotEquals(first.action, next.action)
        val back = scene.sample(deer, 98_000, idle)
        assertNotEquals(next.action, back.action)
        assertNull(back.release)
        assertEquals(0f, back.seconds)
        assertEquals(back, scene.sample(deer, 97_000, idle))
    }

    @Test fun rapidStateChangesFinishOneReleaseAndNeverReinstateProps() {
        for (actor in PixelStack.characters) {
            val scene = CompanionScene(actor.id)
            scene.sample(actor, 0, SceneInput())
            val before = scene.sample(actor, 1200, SceneInput())
            val approval = scene.sample(actor, 1220, SceneInput(CompanionState.WAITING))
            val working = scene.sample(actor, 1320, SceneInput(CompanionState.WORKING))
            val offline = scene.sample(actor, 1540, SceneInput(CompanionState.UNAVAILABLE))
            assertEquals(before.action, approval.joints().action)
            assertEquals(before.intensity, approval.joints().intensity)
            assertTrue(working.joints().intensity < approval.joints().intensity)
            for (f in listOf(approval, working, offline)) assertEquals(SceneAction.NONE, f.action)
            assertNull(offline.release)
        }
    }

    @Test fun blockDinoBendsAtTheNeckWithoutRollingTheFeet() {
        val actor = PixelStack.character(24)
        fun sample(action: SceneAction): AvatarAnchors {
            val frame = SceneFrame(action, intensity = 1f, seconds = 0.5f)
            val anchors = AvatarAnchors()
            PixelStack.renderFrame(actor, StackPose().inScene(actor.id, frame), anchors)
            return anchors
        }
        val still = sample(SceneAction.NONE)
        val bite = sample(SceneAction.FORAGE)
        fun slope(a: AvatarAnchors) = a.y("footL") - a.y("footR")
        assertEquals(slope(still), slope(bite), 0.012f)
        assertTrue(bite.y("mouth") > still.y("mouth") + 0.05f)
    }

    @Test fun underwaterLayersPreserveFinsAndTendrils() {
        for (slot in listOf(13, 17)) {
            val actor = PixelStack.character(slot)
            val body = StackPose(animSec = 1.25f)
            val bare = PixelStack.renderFrame(actor, body).copyOf()
            val scene = SceneFrame(habitat = sceneProfile(actor.id).habitat)
            val picture = PixelStack.renderFrame(actor, body.inScene(actor.id, scene))
            var partial = 0
            var background = 0
            for (i in bare.indices) {
                val alpha = bare[i] ushr 24
                val result = picture[i] ushr 24
                when (alpha) {
                    0 -> if (result > 0) background++
                    255 -> assertEquals(bare[i], picture[i])
                    else -> {
                        assertTrue(result >= alpha)
                        partial++
                    }
                }
            }
            assertTrue(partial > 100 && background > 1000, actor.id)
        }
    }

    @Test fun allCommonRequestsRespectPhysicalTravelAndRemainFinite() {
        val actions = PixelStack.actions + PixelStack.observing + listOf("soar", "swim")
        for (actor in PixelStack.characters) {
            val id = actor.id
            val mode = Locomotion.of(id)
            when (sceneProfile(id).habitat) {
                Habitat.SKY, Habitat.ORBIT -> assertEquals(Locomotion.FLIGHT, mode, id)
                Habitat.REEF -> assertEquals(Locomotion.WATER, mode, id)
                else -> Unit
            }
            for (action in actions) {
                val track = MotionTrack(17)
                val resolved = if (action == "signature") PixelStack.signatureAction(id) else action
                val duration = PixelStack.clipDurationMs(Locomotion.actionFor(id, resolved))
                for (t in listOf(0L, duration / 2, duration)) {
                    val pose = track.sample(actor, action, t, localMs = t)
                    assertTrue(pose.yaw.isFinite() && pose.pitch.isFinite() && pose.roll.isFinite(), "$id $action")
                    if (mode != Locomotion.GROUND && Locomotion.travels(resolved)) {
                        assertEquals(mode.clip, pose.mood, "$id $action")
                        assertEquals(0f, pose.airborne)
                        assertEquals(0f, pose.stride)
                        assertEquals(0f, pose.stepLift)
                    }
                }
            }
        }
    }
}
