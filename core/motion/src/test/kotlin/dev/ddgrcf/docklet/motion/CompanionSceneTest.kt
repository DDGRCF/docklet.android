package dev.ddgrcf.docklet.motion

import kotlin.math.abs
import kotlin.test.*

class CompanionSceneTest {
    @Test fun eachPartnerReachesEveryDeclaredClipWithoutSnappingTheCamera() {
        var count = 0
        for (actor in PixelStack.characters) {
            val id = actor.id
            val profile = sceneProfile(id)
            val scene = CompanionScene(id, actor.id.hashCode())
            val seen = mutableSetOf<SceneAction>()
            var last: SceneFrame? = null
            val clips = profile.actions
            assertEquals(clips.size, clips.toSet().size, id)
            assertTrue(clips.size >= 2 && clips.none { it == SceneAction.NONE || it == SceneAction.REST }, id)
            for (ms in 0L..27_000L step 50L) {
                val f = scene.sample(actor, ms, SceneInput())
                assertTrue(f.intensity in 0f..1f && f.action in clips, id)
                last?.let {
                    assertTrue(abs(it.yaw - f.yaw) < 0.16f && abs(it.pitch - f.pitch) < 0.10f, id)
                    if (it.action != f.action) {
                        assertTrue(it.intensity < 0.01f && f.intensity == 0f, id)
                        assertEquals(clips[(clips.indexOf(it.action) + 1) % clips.size], f.action, id)
                    }
                }
                if (f.intensity == 1f) seen += f.action
                last = f
            }
            assertEquals(clips.toSet(), seen, id)
            count += seen.size
        }
        assertEquals(PixelStack.characters.sumOf { it.body.profile.actions.size }, count)
    }

    @Test fun phoneStillMovesEveryStateWhileProtectedPhasesStopLeisure() {
        for (actor in PixelStack.characters) {
            val scene = CompanionScene(actor.id)
            var time = 0L
            for (state in CompanionState.entries) {
                val input = SceneInput(state)
                scene.sample(actor, time, input)
                val moved = scene.sample(actor, time + 1150, input)
                val pose = PixelStack.sessionProjection(actor, StackPose(),
                    StackInteraction(tiltX = 0.45f, tiltY = -0.45f)).inScene(actor.id, moved)
                assertTrue(pose.balanceX > 0f && pose.balanceY < 0f)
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
        val owl = PixelStack.character(25)
        val scene = CompanionScene(owl.id)
        val idle = SceneInput()
        scene.sample(owl, 0, idle)
        val first = scene.sample(owl, 1100, idle)
        val approval = idle.copy(state = CompanionState.WAITING)
        val stop = scene.sample(owl, 1150, approval)
        assertEquals(first.action, stop.release?.action)
        assertEquals(first.intensity, stop.release?.intensity)
        assertEquals(SceneAction.NONE, stop.action)
        assertEquals(0.5f, scene.sample(owl, 1310, approval).release!!.intensity, 0.001f)
        assertNull(scene.sample(owl, 1470, approval).release)
        val next = scene.sample(owl, 1600, idle)
        assertNotEquals(first.action, next.action)
        val back = scene.sample(owl, 98_000, idle)
        assertNotEquals(next.action, back.action)
        assertNull(back.release)
        assertEquals(0f, back.seconds)
        assertEquals(back, scene.sample(owl, 97_000, idle))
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

    @Test fun freeRoamingBodiesCanTurnAroundAndReturnOnApproval() {
        for (slot in RoomModels.blocks + RoomModels.heads) {
            val actor = PixelStack.character(slot)
            val scene = CompanionScene(actor.id, actor.id.hashCode())
            val samples = mutableListOf<Float>()
            var seenBack = false
            var ms = 0L
            while (ms < 95_000L) {
                val frame = scene.sample(actor, ms, SceneInput())
                if (abs(frame.seconds - 2.5f) < 0.001f) {
                    samples.add(abs(frame.facing))
                    if (abs(frame.facing) > 2.7f && !seenBack) {
                        val interrupted = scene.sample(actor, ms + 1, SceneInput(CompanionState.WAITING))
                        assertEquals(SceneAction.NONE, interrupted.action)
                        assertEquals(frame.yaw, interrupted.yaw, 0.01f)
                        for (delta in 50L..1150L step 50L) {
                            val returning = scene.sample(actor, ms + delta, SceneInput(CompanionState.WAITING))
                            if (delta == 1150L) assertEquals(0f, returning.facing, 0.01f)
                        }
                        ms += 1150
                        seenBack = true
                    }
                    if (samples.size == 10) break
                }
                ms += 50
            }
            assertEquals(10, samples.size, actor.id)
            assertEquals(5, samples.count { it < 0.3f }, actor.id)
            assertEquals(2, samples.count { it in 0.4f..0.9f }, actor.id)
            assertEquals(2, samples.count { it in 1.2f..1.65f }, actor.id)
            assertEquals(1, samples.count { it > 2.7f }, actor.id)
        }
    }

    @Test fun noBackgroundOrPropsAreAddedToTheBodyInAnyState() {
        for (actor in PixelStack.characters) {
            // 场景本身不应叠加图层。小泊随任务形变，逐像素对照同表情的独立姿态。
            val frame = SceneFrame(clock = 12f, facing = if (actor.id == "cube_cat") -frontYaw(actor.id) else 0f)
            val raw = PixelStack.renderFrame(actor, StackPose()).copyOf()
            for (state in CompanionState.entries) {
                val pose = StackPose().inScene(actor.id, frame.copy(state = state))
                val expected = if (actor.isPod) {
                    val clip = when (state) {
                        CompanionState.FREE, CompanionState.ENGAGED -> "idle"
                        CompanionState.WORKING -> "working"
                        CompanionState.WAITING -> "approval"
                        CompanionState.SLEEPING -> "stopped"
                        CompanionState.UNAVAILABLE -> "disconnected"
                        CompanionState.WATCHING -> "monitoring"
                    }
                    PixelStack.renderFrame(actor, StackPose(clip = clip)).copyOf()
                } else raw
                assertContentEquals(expected, PixelStack.renderFrame(actor, pose), "${actor.id} $state")
            }
        }
    }

    @Test fun allCommonRequestsRespectPhysicalTravelAndRemainFinite() {
        val actions = PixelStack.actions + PixelStack.observing + listOf("soar", "swim")
        for (actor in PixelStack.characters) {
            val id = actor.id
            val mode = Locomotion.of(id)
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
