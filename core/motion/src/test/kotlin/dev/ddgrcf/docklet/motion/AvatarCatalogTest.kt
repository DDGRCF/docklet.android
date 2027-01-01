package dev.ddgrcf.docklet.motion

import kotlin.test.*

class AvatarCatalogTest {
    @Test fun savedSlotsKeepTheirIdentityAfterRegeneration() {
        // 这些槽位已写入用户配置。新增伙伴只允许追加。
        val saved = listOf(
            "cube_bot", "cube_tv", "cube_knight", "cube_astro", "cube_arcade", "cube_cat",
            "cube_dino", "cube_owl", "cube_core", "head_bot", "head_kitty", "head_tv",
            "head_shiba", "head_frog", "head_panda", "head_dev", "head_slime", "head_king",
            "pod_arc", "pod_plume", "pod_tide", "pod_orbit", "pod_folio", "pod_buoy",
            "pod_compass", "pod_loop", "pod_bud",
        )
        assertEquals(27, saved.size)
        assertEquals(saved, PixelStack.characters.map { it.id })
        assertEquals((18..35).toList() + (54..62), RoomModels.slots)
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
}
