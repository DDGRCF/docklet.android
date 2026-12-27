package dev.ddgrcf.sidekick.motion

import kotlin.test.*

class DollRigTest {
    private val dolls = RoomModels.dolls.map { PixelStack.character(it).id }
    private val pets = RoomModels.pets.map { PixelStack.character(it).id }
    private val paws = listOf("pawL", "pawR", "footL", "footR")
    private val preview = ModelPreview()
    private val points get() = preview.anchors
    private fun actor(id: String) = PixelStack.characters.first { it.id == id }

    @Test fun homePetsStandOnFourPawsAndRaiseTheDiagonalPairWhileWalking() {
        for (id in pets) {
            val model = actor(id)
            preview.render(model, StackPose(), ModelView.DEFAULT)
            val ground = paws.associateWith { points.y(it) }
            for (part in paws) {
                assertTrue(points.x(part) in 0.01f..0.99f, "$id $part")
                assertTrue(points.y(part) in (points.y("body") + 0.02f)..0.99f, "$id $part")
            }
            for (pair in listOf("paw", "foot", "ear")) {
                assertTrue(points.x(pair + "L") < points.x(pair + "R"), "$id $pair")
            }
            // 同一迈步相位仅改变提脚方向，支撑的两脚继续落在各自的地面高度。
            for (sign in listOf(-1f, 1f)) {
                val lifted = if (sign > 0f) listOf("footR", "pawL") else listOf("footL", "pawR")
                val step = StackPose(stride = sign * 0.42f, stepLift = sign * 0.9f)
                preview.render(model, step, ModelView.DEFAULT)
                for (part in paws) {
                    val delta = ground.getValue(part) - points.y(part)
                    val label = "$id stepLift=${step.stepLift} $part Δy=$delta"
                    if (part in lifted) assertTrue(delta > 0.015f, label)
                    else assertEquals(0f, delta, 0.003f, label)
                }
            }
        }
    }

    @Test fun sleepingLowersTheHeadAndTorsoWithoutLiftingThePaws() {
        for (id in pets) {
            val model = actor(id)
            preview.render(model, StackPose(), ModelView.DEFAULT)
            val head = points.y("head")
            val torso = points.y("body")
            val ground = paws.associateWith { points.y(it) }
            preview.render(model, StackPose(mood = "stopped", blink = true), ModelView.DEFAULT)
            assertTrue(points.y("head") > head + 0.02f, "$id head")
            assertTrue(points.y("body") > torso + 0.015f, "$id body")
            for (part in paws) {
                assertTrue(points.y(part) >= ground.getValue(part) - 0.01f, "$id $part")
            }
        }
    }

    @Test fun draggingDownFoldsOnlyTheEarUnderTheFinger() {
        val still = StackPose()
        for (id in dolls + pets) {
            val model = actor(id)
            preview.render(model, still, ModelView.DEFAULT)
            val x = points.x("earL")
            val y = points.y("earL")
            val opposite = points.y("earR")
            // 尖耳最顶端可能不到一像素，沿耳缘寻找实际命中点。
            val grabbed = (-4..4).any { dy ->
                (-4..4).any { dx -> preview.beginDrag(x + dx * 0.01f, y + dy * 0.01f) }
            }
            assertTrue(grabbed, id)
            preview.dragBy(0f, 0.12f)
            preview.render(model, still, ModelView.DEFAULT)
            assertTrue(points.y("earL") > y + 0.02f, id)
            assertEquals(opposite, points.y("earR"), id)
            preview.endDrag(false)
        }
    }

    @Test fun crouchingLowersTheTorsoAndKeepsBothFeetPlanted() {
        for (id in dolls) {
            preview.render(actor(id), StackPose(), ModelView.DEFAULT)
            val head = points.y("head")
            val ground = points.y("footL")
            preview.render(actor(id), StackPose(compress = 1f), ModelView.DEFAULT)
            assertTrue(points.y("head") > head + 0.01f, id)
            for (foot in listOf("footL", "footR")) assertEquals(ground, points.y(foot), 0.0001f, id)
        }
    }

    @Test fun advancingThrowsTheEarsBackAsTheHandsReachForward() {
        val profile = ModelView.DEFAULT.orbit(0.25f, 0f)
        for (id in listOf("dog", "cat", "bunny", "robot")) {
            val model = actor(id)
            preview.render(model, StackPose(depth = -0.7f), profile)
            val ear = points.x("earL")
            val paw = points.x("pawL")
            preview.render(model, StackPose(depth = 0.7f, reach = 1f, pawL = 4f, pawR = 4f), profile)
            assertTrue(points.x("earL") < ear - 0.03f, id)
            assertTrue(points.x("pawL") > paw + 0.04f, id)
        }
    }
}
