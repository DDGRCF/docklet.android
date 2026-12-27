package dev.ddgrcf.sidekick.motion

import dev.ddgrcf.sidekick.motion.behavior.Feeling
import dev.ddgrcf.sidekick.motion.growth.Growth
import kotlin.test.*

class CompanionMotionTest {
    @Test fun everyModelBindsExactlyOneRigAndItsOwnClips() {
        val ids = PixelStack.characters.map { it.id }
        assertEquals(ids.toSet(), bodies.keys)
        assertEquals(ids.size, bodies.size)
        val jointPlans = mutableSetOf<CharacterPlan>()
        val expectedGrip = setOf("panda", "capybara", "tiger", "lion", "robot", "cat", "dog", "bunny", "fox",
            "cube_bot", "cube_tv", "cube_cat") + RoomModels.pets.map { PixelStack.character(it).id }
        for (actor in PixelStack.characters) {
            val body = actor.body
            assertSame(body, CompanionBody.find(actor.id))
            assertSame(body, actor.copy(growth = Growth(53)).body)
            assertEquals(actor.id in expectedGrip, body.supportsGrip, actor.id)
            assertEquals(body.mode, Locomotion.of(actor.id))
            assertEquals(body.signature, PixelStack.signatureAction(actor.id))
            assertEquals(body.burst, PixelStack.signatureBurst(actor.id))
            assertEquals(body.action(body.signature), body.action("signature"))
            assertEquals(body.action("jump"), Locomotion.actionFor(actor.id, "jump"))
            assertSame(body.profile, sceneProfile(actor.id))
            when (val rig = body.rig) {
                is BodyRig.Joints -> {
                    val plan = rig.dynamics.plan
                    // 四足宠物由同种人偶的控制器驱动，独立的绘制器处理四足与双足。
                    val isPet = actor.id.startsWith("pet_")
                    assertEquals(!isPet, jointPlans.add(plan), actor.id)
                    assertEquals(actor.id.removePrefix("pet_"), plan.name.lowercase())
                }
                is BodyRig.Anatomy -> assertEquals(body.profile.actions.toSet(), rig.views.keys)
            }
        }
        assertEquals(CharacterPlan.entries.toSet(), jointPlans)
        assertNull(CompanionBody.find("unknown"))
        assertEquals(Locomotion.GROUND, Locomotion.of("unknown"))
    }

    @Test fun touchSleepAndGripOnlyTakeOverDuringFreeTime() {
        val tap = StackInteraction(tapProgress = 0.5f, typingEnergy = 0.8f)
        val grip = StackInteraction(clingPaws = 1)
        for (state in CompanionState.entries) {
            val input = CompanionInput(state, "idle", gesture = tap, motion = grip)
            if (state != CompanionState.FREE) {
                assertEquals(state, input.state)
                assertEquals(state, input.copy(action = "stopped").state)
                continue
            }
            assertEquals(CompanionState.ENGAGED, input.state)
            assertEquals(CompanionState.SLEEPING, input.copy(action = "stopped").state)
            assertEquals(CompanionState.ENGAGED, input.copy(gesture = StackInteraction()).state)
            assertEquals(CompanionState.FREE, CompanionInput(state, "idle", motion = StackInteraction(tiltX = 1f)).state)
        }
    }

    @Test fun allBodiesReplayTheSameSensorAndActivitySequenceAcrossChatAndList() {
        val events = listOf(
            CompanionState.FREE to "idle", CompanionState.WAITING to "approval",
            CompanionState.WORKING to "thinking", CompanionState.WATCHING to "monitoring",
            CompanionState.UNAVAILABLE to "disconnected", CompanionState.SLEEPING to "stopped",
            CompanionState.ENGAGED to "wave", CompanionState.FREE to "idle",
        )
        for (actor in PixelStack.characters) {
            val row = CompanionMotion(actor.id, 29)
            val header = CompanionMotion(actor.id, 29)
            var t = 0L
            for ((state, action) in events) {
                for (step in 0..6) {
                    val sensor = when (step) {
                        0 -> null
                        1 -> StackInteraction()
                        else -> StackInteraction(tiltX = 0.5f, tiltY = -0.3f)
                    }
                    val input = CompanionInput(state, action, motion = sensor, feeling = Feeling.CURIOUS)
                    val a = row.sample(actor, t, input, MotionContext.LIST)
                    val b = header.sample(actor, t, input, MotionContext.CHAT)
                    assertEquals(a, b, "${actor.id} $action $step")
                    val frame = assertNotNull(a.scene)
                    assertEquals(state, frame.state)
                    if (state != CompanionState.FREE && state != CompanionState.SLEEPING)
                        assertEquals(SceneAction.NONE, frame.action)
                    if (step >= 2) assertTrue(a.balanceX > 0f && a.balanceY < 0f, actor.id)
                    if (step == 6) assertNull(frame.release)
                    t += 100L
                }
            }
            val back = row.sample(actor, t + 10_000L,
                CompanionInput(CompanionState.WAITING, "approval", motion = StackInteraction(tiltX = -0.6f)),
                MotionContext.CHAT)
            val frame = assertNotNull(back.scene)
            assertEquals(0f, frame.turnLag)
            assertEquals(0f, frame.turnTravel)
            assertTrue(back.balanceX < 0f)
        }
    }

    @Test fun twoSessionsUsingTheSameModelNeverShareMemory() {
        val cat = PixelStack.character(5)
        val first = CompanionMotion(cat.id, 1)
        val second = CompanionMotion(cat.id, 2)
        val reference = CompanionMotion(cat.id, 1)
        for (ms in 0L..8000L step 120L) {
            val free = CompanionInput(CompanionState.FREE, "idle")
            val waiting = CompanionInput(CompanionState.WAITING, "approval", motion = StackInteraction(tiltX = 0.8f))
            val pose = first.sample(cat, ms, free, MotionContext.CHAT)
            assertEquals(CompanionState.WAITING, second.sample(cat, ms, waiting, MotionContext.CHAT).scene?.state)
            assertEquals(pose, reference.sample(cat, ms, free, MotionContext.LIST))
        }
        assertFailsWith<IllegalArgumentException> {
            first.sample(PixelStack.character(14), 9000L, CompanionInput(CompanionState.FREE, "idle"), MotionContext.LIST)
        }
    }
}
