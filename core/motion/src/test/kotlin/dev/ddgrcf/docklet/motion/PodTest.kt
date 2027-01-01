package dev.ddgrcf.docklet.motion

import dev.ddgrcf.docklet.motion.growth.Growth
import kotlin.math.abs
import kotlin.test.*

class PodTest {
    @Test fun autonomousGlancesKeepTheFaceVisibleAndSettleBeforeTheNextAction() {
        for (slot in RoomModels.pods) {
            val actor = PixelStack.character(slot)
            for (seed in listOf(17, -470, actor.id.hashCode())) {
                val scene = CompanionScene(actor.id, seed)
                var max = 0f
                for (ms in 0L..60_000L step 50L) {
                    val frame = scene.sample(actor, ms, SceneInput())
                    max = maxOf(max, abs(frame.facing))
                    assertTrue(abs(frame.yaw) < 0.45f, actor.id)
                }
                assertTrue(max in 0.05f..0.281f, actor.id)
                for (state in listOf(CompanionState.ENGAGED, CompanionState.WORKING, CompanionState.WAITING)) {
                    val start = 60_000L + state.ordinal * 3_000L
                    for (ms in 0L..900L step 30L) scene.sample(actor, start + ms, SceneInput(state))
                    for (ms in 930L..1350L step 30L) {
                        val settled = scene.sample(actor, start + ms, SceneInput())
                        assertEquals(0f, settled.facing, 0.001f, actor.id)
                        assertEquals(0f, settled.intensity, actor.id)
                    }
                    val interrupted = scene.sample(actor, start + 1360, SceneInput(CompanionState.WAITING))
                    assertEquals(SceneAction.NONE, interrupted.action)
                }
            }
        }
    }

    @Test fun signalsFollowTheRealActionEvenDuringTouchAndRepeatedInterruptions() {
        assertEquals(PodSignal.SMILE, PodSignal.of(StackPose(mood = "done", clip = "idle")))
        assertEquals(PodSignal.APPROVAL, PodSignal.of(StackPose(mood = "done", clip = "approval")))
        assertEquals(PodSignal.DONE, PodSignal.of(StackPose(mood = "done", clip = "done")))
        val cues = listOf(
            Triple(CompanionState.WORKING, "working", PodSignal.WORK),
            Triple(CompanionState.WAITING, "question", PodSignal.QUESTION),
            Triple(CompanionState.WORKING, "thinking", PodSignal.THINK),
            Triple(CompanionState.WAITING, "approval", PodSignal.APPROVAL),
            Triple(CompanionState.UNAVAILABLE, "disconnected", PodSignal.OFFLINE),
            Triple(CompanionState.SLEEPING, "stopped", PodSignal.SLEEP),
        )
        for (slot in RoomModels.pods) {
            val actor = PixelStack.character(slot)
            val motion = CompanionMotion(actor.id, slot * 41)
            var now = 0L
            fun sample(input: CompanionInput) = motion.sample(actor, now, input, MotionContext.CHAT)
            sample(CompanionInput(CompanionState.FREE, "idle"))
            for ((state, action, expected) in cues) {
                val input = CompanionInput(state, action)
                now += 33
                val start = sample(input)
                assertEquals(expected, PodSignal.of(start), actor.id)
                assertEquals(1f, start.faceMix.sum(), 0.00001f)
                assertTrue(start.faceMix[expected.code] in 0f..<1f)
                assertEquals(start, sample(input), actor.id)
                now += 64
                assertTrue(sample(input).faceMix[expected.code] > start.faceMix[expected.code])
            }
            now += 400
            val rest = sample(CompanionInput(CompanionState.SLEEPING, "stopped"))
            assertTrue(rest.faceMix.isEmpty())
        }
    }

    @Test fun toolReactionsTakePriorityWhileTheSessionIsStillWorking() {
        for (slot in RoomModels.pods) {
            val actor = PixelStack.character(slot)
            val motion = CompanionMotion(actor.id, 127 + slot)
            val reactions = listOf(
                "working" to PodSignal.WORK, "surprised" to PodSignal.SURPRISE,
                "angry" to PodSignal.ANGER, "scared" to PodSignal.FEAR,
                "cry" to PodSignal.SADNESS, "working" to PodSignal.WORK,
            )
            for ((index, reaction) in reactions.withIndex()) {
                val (action, expected) = reaction
                val input = CompanionInput(CompanionState.WORKING, action)
                val now = index * 480L
                motion.sample(actor, now, input, MotionContext.CHAT)
                val settled = motion.sample(actor, now + 310, input, MotionContext.CHAT)
                assertEquals(expected, PodSignal.of(settled), "${actor.id} $action")
                assertTrue(settled.faceMix.isEmpty())
                PixelStack.renderFrame(actor, settled)
            }
        }
    }

    @Test fun questionsCanInterruptAClosedEyelidWithoutFirstOpeningBothEyes() {
        for (slot in RoomModels.pods) {
            val actor = PixelStack.character(slot)
            val body = actor.body
            val peak = (body.rig.dynamics as PodDynamics).winkPeak
            val signature = StackPose(clip = body.signature,
                elapsedSec = PixelStack.clipDurationMs(body.signature) * peak / 1000f)
            val ask = StackPose(clip = "question")
            val start = body.blendExpressions(signature, ask, 0f)
            assertEquals(1f, start[PodSignal.WINK.code], 0.0001f)
            val midway = body.blendExpressions(signature, ask, 0.5f)
            assertEquals(0.5f, midway[PodSignal.WINK.code], 0.0001f)
            val approval = body.blendExpressions(ask.copy(faceMix = midway), StackPose(clip = "approval"), 0.5f)
            assertEquals(0.25f, approval[PodSignal.WINK.code], 0.0001f)
            assertEquals(0.25f, approval[PodSignal.QUESTION.code], 0.0001f)
            assertEquals(0.5f, approval[PodSignal.APPROVAL.code], 0.0001f)
        }
    }

    @Test fun automaticFramingProtectsEveryPartThroughoutAnActionAndAFullOrbit() {
        val viewer = ModelPreview()
        val side = ModelPreview.SIZE
        val inset = side * 3 / 100
        fun checkFrame(actor: PixelCharacter, pose: StackPose, view: ModelView) {
            val pixels = viewer.render(actor, pose, view)
            fun outside(i: Int) = i % side !in inset until side - inset ||
                i / side !in inset until side - inset
            val clipped = pixels.indices.firstOrNull { pixels[it] ushr 24 > 0 && outside(it) }
            assertNull(clipped, "${actor.id} ${pose.animSec} $view")
        }
        for (slot in RoomModels.pods) {
            val actor = PixelStack.character(slot)
            val timeline = CompanionMotion(actor.id, actor.id.hashCode())
            val duration = PixelStack.clipDurationMs(actor.body.signature)
            for (ms in 0L..duration + 1200L step 67L) {
                val elapsed = ms - 400L
                val input = if (elapsed in 0L..duration)
                    CompanionInput(CompanionState.ENGAGED, "signature", localMs = elapsed)
                else CompanionInput(CompanionState.FREE, "idle")
                val pose = timeline.sample(actor, ms, input, MotionContext.INSPECTOR)
                checkFrame(actor, pose, ModelView.DEFAULT)
            }
            for (step in 0 until 24) {
                val view = ModelView.DEFAULT.orbit(step / 24f, (step % 5 - 2) * 0.12f)
                checkFrame(actor, StackPose(animSec = step * 0.1f), view)
            }
        }
    }

    @Test fun manualZoomAndPanStillMoveTheFaceAroundTheGesturePoint() {
        val viewer = ModelPreview()
        for (slot in RoomModels.pods) {
            val actor = PixelStack.character(slot)
            val pose = StackPose(animSec = 1.4f)
            val view = ModelView.DEFAULT.orbit(-0.07f, 0.04f)
            viewer.render(actor, pose, view)
            val x = viewer.anchors.x("head")
            val y = viewer.anchors.y("head")
            viewer.render(actor, pose, view.transform(x, y, 1.6f, 0.05f, -0.04f))
            assertEquals(x + 0.05f, viewer.anchors.x("head"), 0.003f, actor.id)
            assertEquals(y - 0.04f, viewer.anchors.y("head"), 0.003f, actor.id)
        }
    }

    @Test fun reducedMotionRetainsTheSignalAndFitsTheCircularNotificationIconAtEveryStage() {
        val size = PixelStack.RESOLUTION
        val radius = size / 2f
        val cues = mapOf(
            "idle" to PodSignal.IDLE, "working" to PodSignal.WORK, "dispatch" to PodSignal.WORK,
            "approval" to PodSignal.APPROVAL, "question" to PodSignal.QUESTION, "done" to PodSignal.DONE,
            "failed" to PodSignal.ERROR, "disconnected" to PodSignal.OFFLINE, "stopped" to PodSignal.SLEEP,
            "thinking" to PodSignal.THINK, "monitoring" to PodSignal.WATCH,
            "connecting" to PodSignal.CONNECT, "interrupting" to PodSignal.PAUSE,
        )
        for (slot in RoomModels.pods) for (stage in 0..4) {
            val actor = PixelStack.character(slot, Growth(slot).preview(stage))
            for ((phase, signal) in cues) {
                val pose = PixelStack.pose(phase, 0L, reduced = true, character = actor)
                assertEquals(signal, PodSignal.of(pose), phase)
                val pixels = PixelStack.renderFrame(actor, pose)
                val clipped = pixels.indices.firstOrNull { i ->
                    val x = (i % size + 0.5f) - radius
                    val y = (i / size + 0.5f) - radius
                    pixels[i] ushr 24 > 0 && x * x + y * y >= radius * radius
                }
                assertNull(clipped, "${actor.id} $stage $phase")
            }
        }
    }

    @Test fun aTapOnTheFaceFollowsHeadRotationAndLoweredPoses() {
        val viewer = ModelPreview()
        val views = listOf(ModelView.DEFAULT, ModelView.DEFAULT.orbit(0.062f, 0.045f),
            ModelView.DEFAULT.orbit(-0.05f, -0.077f).transform(0.5f, 0.5f, 1.22f))
        for (slot in RoomModels.pods) {
            val actor = PixelStack.character(slot)
            for (phase in listOf("idle", "working", "question", "failed", "disconnected", "stopped")) {
                val pose = PixelStack.pose(phase, 600L, character = actor)
                for (view in views) {
                    viewer.render(actor, pose, view)
                    val x = viewer.anchors.x("head")
                    val y = viewer.anchors.y("head")
                    assertEquals(TouchZone.CENTER, viewer.hit(x, y), "${actor.id} $phase $view")
                }
            }
        }
    }

    @Test fun pullingToTheCornersMeetsSoftResistanceBeforeTheSilhouetteIsClipped() {
        val viewer = ModelPreview()
        val side = ModelPreview.SIZE
        val extremes = listOf(0f, 1f, -1f)
        for (slot in RoomModels.pods) {
            val actor = PixelStack.character(slot)
            for (view in listOf(ModelView.DEFAULT, ModelView.DEFAULT.orbit(-0.065f, 0.048f))) {
                for (dx in extremes) for (dy in extremes) {
                    if (dx == 0f && dy == 0f) continue
                    viewer.render(actor, StackPose(), view)
                    val x = viewer.anchors.x("head")
                    val y = viewer.anchors.y("head")
                    assertTrue(viewer.beginDrag(x, y), actor.id)
                    viewer.dragBy(dx, dy)
                    val pixels = viewer.render(actor, StackPose(), view)
                    val clipped = pixels.indices.firstOrNull { i ->
                        pixels[i] ushr 24 > 0 &&
                            (i % side !in 3 until side - 3 || i / side !in 3 until side - 3)
                    }
                    assertNull(clipped, "${actor.id} $view $dx $dy")
                    if (dx != 0f) assertTrue((viewer.anchors.x("head") - x) * dx > 0.01f)
                    if (dy != 0f) assertTrue((viewer.anchors.y("head") - y) * dy > 0.01f)
                    viewer.endDrag(false)
                }
            }
        }
    }

    @Test fun draggingTheCheeksUsesDepthAndSpringsBackOnRelease() {
        val viewer = ModelPreview()
        val views = listOf(
            ModelView.DEFAULT,
            ModelView.DEFAULT.orbit(0.04f, 0.015f),
            ModelView.DEFAULT.orbit(-0.07f, -0.053f).transform(0.5f, 0.5f, 1.25f),
        )
        for (slot in RoomModels.pods) for (view in views) {
            val actor = PixelStack.character(slot)
            assertTrue(ModelPreview.hasJoints(actor.id))
            viewer.render(actor, StackPose(), view)
            val x = viewer.anchors.x("head")
            val y = viewer.anchors.y("head")
            assertFalse(viewer.beginDrag(0.01f, 0.01f))
            assertTrue(viewer.beginDrag(x, y), actor.id)
            viewer.dragBy(0.035f, -0.09f)
            viewer.render(actor, StackPose(), view)
            assertEquals(x + 0.035f, viewer.anchors.x("head"), 0.003f, actor.id)
            assertEquals(y - 0.09f, viewer.anchors.y("head"), 0.003f, actor.id)
            viewer.endDrag()
            viewer.render(actor, StackPose(animSec = 0.65f), view)
            val normal = PixelStack.renderFrame(actor, StackPose(animSec = 0.65f)).copyOf()
            assertContentEquals(normal, viewer.render(actor, StackPose(animSec = 0.65f), ModelView.DEFAULT))
        }
    }
}
