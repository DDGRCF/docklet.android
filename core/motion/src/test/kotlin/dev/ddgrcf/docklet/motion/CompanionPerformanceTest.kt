package dev.ddgrcf.docklet.motion

import kotlinx.serialization.json.*
import kotlin.test.*

class CompanionPerformanceTest {
    private val success = ExpressionDecision("celebrate", "user", "strong", "now")
    private val actors = PixelStack.characters
    private val base = PixelStack.pose("idle", 1234L)

    @Test fun coversEveryLabelAndActor() {
        val schema = companionFixture("questions.json").jsonObject
        val intents = schema.getValue("intent").jsonObject.getValue("criteria").jsonObject.keys
        assertEquals(intents, CompanionPerformance.repertoire.keys + "quiet")
        for (actor in actors) {
            for (intent in intents - "quiet") {
                val plan = assertNotNull(CompanionPerformance.plan(actor, success.copy(intent = intent)))
                assertNotEquals("still", PixelStack.resolveAction(plan.action))
                assertEquals(base, plan.pose(base, 1234L, 0L))
                assertEquals(base, plan.pose(base, 1234L, plan.durationMs))
                for (ms in 20L until plan.durationMs step 100L) {
                    val pose = plan.pose(base, 1234L + ms, ms)
                    assertTrue(pose.squash > 0 && pose.pitch.isFinite() && pose.yaw.isFinite())
                }
            }
        }
    }

    @Test fun respectsQuietAndAbilityLimits() {
        val cat = actors.first { it.id == "cube_cat" }
        assertNull(CompanionPerformance.plan(cat, success.copy(intent = "quiet")))
        assertNull(CompanionPerformance.plan(cat, success.copy(timing = "skip")))
        assertNull(CompanionPerformance.plan(cat, success.copy(intent = "run_command")))
        assertNull(CompanionPerformance.plan(cat, success, reduced = true))
        assertEquals("purr_knead", CompanionPerformance.plan(cat, success)?.action)
        assertEquals("clap", CompanionPerformance.plan(cat, success, fatigue = 80f)?.action)
        assertNotEquals("purr_knead", CompanionPerformance.plan(cat, success, listOf("purr_knead"))?.action)
        val four = actors.filter { it.id in listOf("cube_bot", "head_shiba", "cube_cat", "cube_astro") }
        assertEquals(4, four.map { CompanionPerformance.plan(it, success)?.action }.toSet().size)
    }
}
