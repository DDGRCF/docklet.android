package dev.ddgrcf.sidekick.motion

import kotlin.math.PI
import kotlin.test.*

class PetSceneTest {
    private val feet = listOf("footL", "footR", "pawL", "pawR")

    private fun sample(
        animal: PixelCharacter, angle: Float, steer: Float = 0f, travel: Float = 0f,
        action: SceneAction = SceneAction.NONE, amount: Float = 0f,
    ): AvatarAnchors {
        val scene = SceneFrame(action, amount, seconds = 1.4f, yaw = angle, facing = angle, turning = steer, turnTravel = travel)
        val anchors = AvatarAnchors()
        PixelStack.renderFrame(animal, StackPose().inScene(animal.id, scene), anchors)
        return anchors
    }

    @Test fun frontIsSymmetricAndBothProfilesTurnTheHeadWithTheChest() {
        for (slot in RoomModels.pets) {
            val animal = PixelStack.character(slot)
            assertEquals(Footwork.PAWS, animal.body.footwork)
            val front = sample(animal, 0f)
            val center = front.x("body")
            assertEquals(center, front.x("mouth"), 0.005f, animal.id)
            for (pair in listOf("paw", "foot", "eye")) {
                assertEquals(center, (front.x(pair + "L") + front.x(pair + "R")) / 2, 0.005f, animal.id)
            }
            val contacts = feet.map(front::x).sorted()
            assertTrue(contacts.zipWithNext().all { (x, y) -> y - x > 0.016f }, animal.id)
            for (s in listOf(-1f, 1f)) {
                val side = sample(animal, s * PI.toFloat() / 2)
                val chest = (side.x("pawL") + side.x("pawR")) / 2
                val hip = (side.x("footL") + side.x("footR")) / 2
                assertTrue((chest - hip) * s > 0.15f, animal.id)
                assertTrue((side.x("mouth") - chest) * s > 0.09f, animal.id)
                val back = sample(animal, s * 2.93f)
                assertTrue((back.x("mouth") - back.x("head")) * s > 0.055f, animal.id)
            }
        }
    }

    @Test fun plantedPawsStayPutWhileTheOtherDiagonalStepsAroundThem() {
        for (slot in RoomModels.pets) {
            val animal = PixelStack.character(slot)
            val ground = sample(animal, 0f)
            for (dir in listOf(-1f, 1f)) for (step in 1..2) {
                val planted = if (step == 1) listOf("footL", "pawR") else listOf("footR", "pawL")
                for (offset in listOf(-0.12f, 0f, 0.12f)) {
                    val a = sample(animal, dir * offset, dir, step * 0.36f + offset)
                    for (key in planted) {
                        assertEquals(ground.x(key), a.x(key), 0.0001f, "${animal.id} $key")
                        assertEquals(ground.y(key), a.y(key), 0.0001f, "${animal.id} $key")
                    }
                    if (offset == 0f) for (key in feet - planted) {
                        assertTrue(a.y(key) < ground.y(key) - 0.02f, "${animal.id} $key")
                    }
                }
            }
        }
    }

    @Test fun sniffingLowersTheMuzzleAndReleasesToAnUprightHead() {
        for (slot in RoomModels.pets) {
            val animal = PixelStack.character(slot)
            val search = animal.body.profile.actions.firstOrNull { it == SceneAction.SNIFF || it == SceneAction.FORAGE } ?: continue
            val up = sample(animal, 0f)
            val down = sample(animal, 0f, action = search, amount = 1f)
            assertTrue(down.y("mouth") > up.y("mouth") + 0.05f, animal.id)
            val near = sample(animal, 0f, action = search, amount = 0.5f)
            assertTrue(near.y("mouth") in up.y("mouth")..down.y("mouth"), animal.id)
        }
    }
}
