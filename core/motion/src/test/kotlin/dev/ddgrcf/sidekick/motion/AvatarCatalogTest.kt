package dev.ddgrcf.sidekick.motion

import dev.ddgrcf.sidekick.motion.SceneAction.*
import kotlin.test.*

class AvatarCatalogTest {
    @Test fun savedSlotsKeepTheirIdentityAfterRegeneration() {
        // 这些槽位已写入用户配置。新增伙伴只允许追加。
        val saved = listOf(
            "panda", "capybara", "tiger", "lion", "robot", "cat", "dog", "bunny", "fox",
            "azure_dragon", "ember_dragon", "frost_dragon", "storm_dragon", "koi_fish",
            "phoenix", "spirit_deer", "nine_tail_fox", "star_jellyfish",
            "cube_bot", "cube_tv", "cube_knight", "cube_astro", "cube_arcade", "cube_cat",
            "cube_dino", "cube_owl", "cube_core", "head_bot", "head_kitty", "head_tv",
            "head_shiba", "head_frog", "head_panda", "head_dev", "head_slime", "head_king",
            "leiyi", "gaia", "cassius", "blake", "muse", "puni", "hamoret", "mika", "blazing_ape",
            "pet_panda", "pet_capybara", "pet_tiger", "pet_lion", "pet_robot",
            "pet_cat", "pet_dog", "pet_bunny", "pet_fox",
        )
        assertEquals(54, saved.size)
        assertEquals(saved, PixelStack.characters.map { it.id })
        assertEquals(saved.indices.toList(), RoomModels.slots)
        for (actor in PixelStack.characters) {
            assertEquals(actor.id, actor.accessory)
            assertEquals(11, actor.paletteArgb.size)
            assertEquals(0, actor.paletteArgb[0])
            assertTrue(actor.paletteArgb.drop(1).all { it ushr 24 == 255 })
            assertEquals(actor.paletteArgb[2], actor.bodyHiArgb)
            assertNotNull(PixelStack.fxSpriteRows(actor.body.burst), actor.id)
            assertNotEquals("still", PixelStack.resolveAction(actor.body.signature), actor.id)
        }
    }

    @Test fun petsAndDollsShareActionPlansButRenderDifferentBodies() {
        for ((dollSlot, petSlot) in RoomModels.dolls.zip(RoomModels.pets)) {
            val doll = PixelStack.character(dollSlot)
            val pet = PixelStack.character(petSlot)
            assertEquals("pet_" + doll.id, pet.id)
            val upright = assertIs<BodyRig.Joints>(doll.body.rig)
            val ground = assertIs<BodyRig.Joints>(pet.body.rig)
            assertSame(upright.dynamics, ground.dynamics)
            assertEquals(doll.body.signature, pet.body.signature)
            assertEquals(doll.body.burst, pet.body.burst)
            assertNotSame(doll.paletteArgb, pet.paletteArgb)
            val pose = StackPose()
            val a = PixelStack.renderFrame(doll, pose).copyOf()
            assertFalse(a.contentEquals(PixelStack.renderFrame(pet, pose)), pet.id)
        }
    }

    @Test fun homePetsUseLocalSignatureTimeAndKeepTheirActionDuringATap() {
        for ((slot, skill) in listOf(0 to "bamboo", 1 to "yuzu", 45 to "bamboo", 46 to "yuzu")) {
            val actor = PixelStack.character(slot)
            val body = actor.body
            assertEquals(Locomotion.GROUND, body.mode)
            assertTrue(body.supportsGrip)
            assertEquals(skill, body.action("signature"))
            assertEquals(2200L, PixelStack.clipDurationMs(skill))
            assertFalse(PixelStack.isLoopingAction(skill))
            val tap = StackInteraction(tapProgress = 0.4f)
            val tapped = MotionTrack(17).sample(actor, "signature", 9876L, tap)
            assertEquals(skill, tapped.mood)
            assertEquals("heart", tapped.fxMark)
            assertEquals(body.burst, tapped.fxMark)

            fun at(ms: Long) = PixelStack.pose(skill, 9876L, localElapsedMs = ms)
            val middle = at(1100)
            assertEquals(1.1f, middle.elapsedSec, 0.0001f)
            assertEquals(skill, middle.mood)
            for (pose in listOf(at(0), at(2200))) {
                assertEquals(0.28f, pose.pitch, 0.0001f, actor.id)
                assertEquals(0f, pose.gazeZ, 0.0001f, actor.id)
                assertEquals(0f, pose.compress, 0.0001f, actor.id)
                assertEquals(0f, pose.earLeft, 0.0001f, actor.id)
                assertEquals(0f, pose.earRight, 0.0001f, actor.id)
            }
            if (skill == "bamboo") {
                assertTrue(middle.gazeZ < 0f)
                assertNotEquals(at(950).pitch, middle.pitch)
            } else {
                assertTrue(middle.compress > 0f)
                assertNotEquals(middle.earLeft, middle.earRight)
            }
        }
        assertEquals("king_roar", PixelStack.character(3).body.signature)
    }

    @Test fun spriteSignaturesUseTheLocalSkillClockAndMoveTheMeshWithoutEffects() {
        val skills = listOf("瞬雷天闪", "石破天惊", "量子绝灭波", "夜魔之球", "瞳之神能",
            "圣灵魔闪光", "龙王灭碎阵", "光之惩戒", "绝命火焰")
        for ((index, skill) in skills.withIndex()) {
            val actor = PixelStack.character(36 + index)
            val body = actor.body
            assertNull(actor.detail, actor.id)
            assertIs<BodyRig.Anatomy>(body.rig)
            assertEquals(skill, body.action("signature"), actor.id)
            assertEquals(skill, PixelStack.resolveAction(skill), actor.id)
            assertEquals(2400L, PixelStack.clipDurationMs(skill), actor.id)
            assertFalse(PixelStack.isLoopingAction(skill), actor.id)
            val tap = StackInteraction(tapProgress = 0.4f)
            val pose = MotionTrack(17).sample(actor, "signature", 9876L, tap)
            assertEquals(skill, pose.mood, actor.id)
            assertEquals(body.burst, pose.fxMark, actor.id)
            val middle = PixelStack.pose(skill, 9876L, localElapsedMs = 1200L)
            assertEquals(1.2f, middle.elapsedSec, 0.0001f, actor.id)
            // 固定镜头、待机时钟和交互，只改变模型的技能时间。
            val plain = middle.copy(fxMark = null, badge = null)
            val start = PixelStack.renderFrame(actor, plain.copy(elapsedSec = 0f)).copyOf()
            val peak = PixelStack.renderFrame(actor, plain)
            assertFalse(start.contentEquals(peak), actor.id)
        }
    }

    @Test fun materialIndicesStayIndependentOfTheOrderOfJsonFields() {
        val panda = PixelStack.character(0)
        assertEquals(0xFFDBF6EB.toInt(), panda.bgArgb)
        assertEquals(0xFF171F2A.toInt(), panda.eyeArgb)
        assertEquals(0xFF303946.toInt(), panda.pawArgb)
        val materials = listOf(
            0xF3F0E5, 0xFFFDF3, 0xFCF9EF, 0xD5DAD6, 0xFFFFFF,
            0x333C48, 0x64BB55, 0x28313D, 0xFFFCF3, 0x1F2630,
        )
        assertEquals(materials, panda.paletteArgb.drop(1).map { it and 0xFFFFFF })
        assertFalse(panda.screenFace)
        assertTrue(PixelStack.character(4).screenFace)
    }

    @Test fun configuredActionOrderDrivesJointAndAnatomySolvers() {
        fun firstScene(slot: Int): SceneAction {
            val actor = PixelStack.character(slot)
            return CompanionScene(actor.id, 31).sample(actor, 0L, SceneInput()).action
        }
        assertEquals(FORAGE, firstScene(0))
        assertEquals(LOOKOUT, firstScene(1))
        assertEquals(GLIDE, firstScene(9))
        assertEquals(BANK, firstScene(10))
        assertEquals(TINKER, firstScene(18))
        assertEquals(SCAN, firstScene(27))

        val fox = PixelStack.character(16).body
        assertEquals(BodyShape.CREATURE, fox.build)
        assertSame(FigurineDynamics.NINE_TAIL_FOX, assertIs<BodyRig.Joints>(fox.rig).dynamics)
        val deer = PixelStack.character(15).body
        assertEquals(Footwork.HOOVES, deer.footwork)
        val views = assertIs<BodyRig.Anatomy>(deer.rig).views
        assertEquals(listOf(GRAZE, LOOKOUT, FORAGE), deer.profile.actions)
        assertEquals(-0.6f, views.getValue(LOOKOUT).yaw)
    }
}
