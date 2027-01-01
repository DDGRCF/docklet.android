// 由 assets/avatars/catalog.py 生成。编辑同目录 catalog/*.json 后重新生成。
package dev.ddgrcf.docklet.motion

import dev.ddgrcf.docklet.motion.Locomotion.*
import dev.ddgrcf.docklet.motion.SceneAction.*

internal fun avatarDetail(id: String): Facet? = when (id) {
    "cube_bot", "head_bot", "head_frog", "head_slime" -> Facet.LENS
    "cube_tv", "cube_owl", "head_tv" -> Facet.DIAL
    "cube_knight" -> Facet.SHIELD
    "cube_astro", "head_dev" -> Facet.VENT
    "cube_arcade", "cube_dino", "head_shiba" -> Facet.PRISM
    "cube_cat", "head_panda" -> Facet.DROP
    "cube_core", "head_kitty", "head_king" -> Facet.GEM
    "pod_arc", "pod_plume", "pod_tide", "pod_orbit", "pod_folio", "pod_buoy", "pod_compass", "pod_loop", "pod_bud" -> null
    else -> error("未知角色 $id")
}

internal fun avatarActions(plan: String): List<SceneAction> = when (plan) {
    "CUBE_BOT" -> listOf(TINKER, SIGNAL)
    "CUBE_TV" -> listOf(SIGNAL, READ)
    "CUBE_KNIGHT" -> listOf(LOOKOUT, SIGNAL)
    "CUBE_ASTRO" -> listOf(ORBIT, SCAN)
    "CUBE_ARCADE" -> listOf(PLAY, SIGNAL)
    "CUBE_CAT", "HEAD_KITTY" -> listOf(PLAY, LOOKOUT)
    "CUBE_DINO", "HEAD_PANDA" -> listOf(FORAGE, STRETCH)
    "CUBE_OWL", "POD_PLUME" -> listOf(GLIDE, BANK)
    "CUBE_CORE", "HEAD_KING" -> listOf(ORBIT, SIGNAL)
    "HEAD_BOT", "HEAD_TV" -> listOf(SCAN, SIGNAL)
    "HEAD_SHIBA" -> listOf(SNIFF, PLAY)
    "HEAD_FROG" -> listOf(LOOKOUT, FORAGE)
    "HEAD_DEV" -> listOf(READ, SIGNAL)
    "HEAD_SLIME" -> listOf(SWIM, DIVE)
    "POD_ARC" -> listOf(LOOKOUT, TINKER)
    "POD_TIDE" -> listOf(SIGNAL, SCAN)
    "POD_ORBIT" -> listOf(ORBIT, LOOKOUT)
    "POD_FOLIO" -> listOf(READ, STRETCH)
    "POD_BUOY" -> listOf(SIGNAL, GLIDE)
    "POD_COMPASS" -> listOf(SCAN, ORBIT)
    "POD_LOOP" -> listOf(PLAY, BANK)
    "POD_BUD" -> listOf(STRETCH, PLAY)
    else -> error("未知动作方案 $plan")
}

internal fun avatarBodies(): List<CompanionBody> = listOf(
    CompanionBody(18, "cube_bot", block(BlockDynamics.BOT),
        GROUND, Framing(1.28f, 128f, 132f), "antenna_signal", "spark",
        true, Physique.STURDY, GrowthMargin.STUDY, Footwork.PIVOT, -0.24f),
    CompanionBody(19, "cube_tv", block(BlockDynamics.TV),
        GROUND, Framing(1.26f, 128f, 132f), "dance", "note",
        true, Physique.REGULAR, GrowthMargin.STUDY, Footwork.PIVOT, -0.24f),
    CompanionBody(20, "cube_knight", block(BlockDynamics.KNIGHT),
        GROUND, Framing(1.18f, 124f, 130f), "salute", "star",
        false, Physique.STURDY, GrowthMargin.NORMAL, Footwork.PIVOT, -0.24f),
    CompanionBody(21, "cube_astro", block(BlockDynamics.ASTRO),
        FLIGHT, Framing(1.24f, 128f, 126f), "soar", "mini_star",
        false, Physique.REGULAR, GrowthMargin.NORMAL, Footwork.NONE, -0.24f),
    CompanionBody(22, "cube_arcade", block(BlockDynamics.ARCADE),
        GROUND, Framing(1.46f, 128f, 126f), "party", "spark",
        false, Physique.LIVELY, GrowthMargin.NORMAL, Footwork.PIVOT, -0.24f),
    CompanionBody(23, "cube_cat", block(BlockDynamics.CAT),
        GROUND, Framing(1.34f, 125f, 130f), "purr_knead", "heart",
        true, Physique.REGULAR, GrowthMargin.NORMAL, Footwork.PIVOT, -0.24f),
    CompanionBody(24, "cube_dino", block(BlockDynamics.DINO),
        GROUND, Framing(1.42f, 138f, 126f), "roar", "fire",
        false, Physique.STURDY, GrowthMargin.NORMAL, Footwork.PIVOT, -0.24f),
    CompanionBody(25, "cube_owl", block(BlockDynamics.OWL),
        FLIGHT, Framing(1.42f, 128f, 128f), "spin", "star",
        false, Physique.ALERT, GrowthMargin.NORMAL, Footwork.NONE, -0.24f),
    CompanionBody(26, "cube_core", block(BlockDynamics.CORE),
        FLIGHT, Framing(1.14f, 128f, 124f), "spin", "bolt",
        false, Physique.REGULAR, GrowthMargin.NORMAL, Footwork.NONE, -0.24f),
    CompanionBody(27, "head_bot", head(HeadDynamics.BOT),
        GROUND, Framing(1.36f, 128f, 136f), "antenna_signal", "spark",
        false, Physique.REGULAR, GrowthMargin.NORMAL, Footwork.NONE, -0.22f),
    CompanionBody(28, "head_kitty", head(HeadDynamics.KITTY),
        GROUND, Framing(1.38f, 128f, 136f), "purr_knead", "heart",
        false, Physique.ALERT, GrowthMargin.NORMAL, Footwork.NONE, -0.22f),
    CompanionBody(29, "head_tv", head(HeadDynamics.TV),
        GROUND, Framing(1.34f, 128f, 138f), "dance", "note",
        false, Physique.REGULAR, GrowthMargin.NORMAL, Footwork.NONE, -0.22f),
    CompanionBody(30, "head_shiba", head(HeadDynamics.SHIBA),
        GROUND, Framing(1.36f, 128f, 136f), "tail_wag", "bone",
        false, Physique.LIVELY, GrowthMargin.NORMAL, Footwork.NONE, -0.22f),
    CompanionBody(31, "head_frog", head(HeadDynamics.FROG),
        GROUND, Framing(1.34f, 128f, 136f), "bounce", "spark",
        false, Physique.LIVELY, GrowthMargin.NORMAL, Footwork.NONE, -0.22f),
    CompanionBody(32, "head_panda", head(HeadDynamics.PANDA),
        GROUND, Framing(1.36f, 128f, 134f), "nod", "heart",
        false, Physique.REGULAR, GrowthMargin.NORMAL, Footwork.NONE, -0.22f),
    CompanionBody(33, "head_dev", head(HeadDynamics.DEV),
        GROUND, Framing(1.36f, 128f, 130f), "laser_scan", "bolt",
        false, Physique.REGULAR, GrowthMargin.NORMAL, Footwork.NONE, -0.22f),
    CompanionBody(34, "head_slime", head(HeadDynamics.SLIME),
        WATER, Framing(1.36f, 128f, 132f), "swim", "spark",
        false, Physique.LIVELY, GrowthMargin.NORMAL, Footwork.NONE, -0.22f),
    CompanionBody(35, "head_king", head(HeadDynamics.KING),
        FLIGHT, Framing(1.3f, 128f, 138f), "proud", "star",
        false, Physique.STURDY, GrowthMargin.NORMAL, Footwork.NONE, -0.22f),
    CompanionBody(54, "pod_arc", pod(PodDynamics.ARC),
        FLIGHT, Framing(0.93f, 128f, 128f), "dock", "spark",
        false, Physique.REGULAR, GrowthMargin.WIDE, Footwork.NONE, 0f),
    CompanionBody(55, "pod_plume", pod(PodDynamics.PLUME),
        FLIGHT, Framing(0.93f, 128f, 128f), "dock", "plane",
        false, Physique.LIVELY, GrowthMargin.NORMAL, Footwork.NONE, 0f),
    CompanionBody(56, "pod_tide", pod(PodDynamics.TIDE),
        FLIGHT, Framing(0.93f, 128f, 128f), "dock", "pixel",
        false, Physique.REGULAR, GrowthMargin.NORMAL, Footwork.NONE, 0f),
    CompanionBody(57, "pod_orbit", pod(PodDynamics.ORBIT),
        FLIGHT, Framing(0.93f, 128f, 128f), "dock", "star",
        false, Physique.ALERT, GrowthMargin.NORMAL, Footwork.NONE, 0f),
    CompanionBody(58, "pod_folio", pod(PodDynamics.FOLIO),
        FLIGHT, Framing(0.93f, 128f, 128f), "dock", "book",
        false, Physique.REGULAR, GrowthMargin.NORMAL, Footwork.NONE, 0f),
    CompanionBody(59, "pod_buoy", pod(PodDynamics.BUOY),
        FLIGHT, Framing(0.93f, 128f, 128f), "dock", "spark",
        false, Physique.STURDY, GrowthMargin.NORMAL, Footwork.NONE, 0f),
    CompanionBody(60, "pod_compass", pod(PodDynamics.COMPASS),
        FLIGHT, Framing(0.93f, 128f, 128f), "dock", "mini_star",
        false, Physique.ALERT, GrowthMargin.NORMAL, Footwork.NONE, 0f),
    CompanionBody(61, "pod_loop", pod(PodDynamics.LOOP),
        FLIGHT, Framing(0.93f, 128f, 128f), "dock", "note",
        false, Physique.REGULAR, GrowthMargin.NORMAL, Footwork.NONE, 0f),
    CompanionBody(62, "pod_bud", pod(PodDynamics.BUD),
        FLIGHT, Framing(0.93f, 128f, 128f), "dock", "heart",
        false, Physique.LIVELY, GrowthMargin.NORMAL, Footwork.NONE, 0f),
)

internal fun avatarCharacters(): List<PixelCharacter> = listOf(
    avatar("cube_bot", "robot", true, 0xFFDFE8FA.toInt(), 0xFF69F6DA.toInt(), 0xFFB4C4EA.toInt(),
        intArrayOf(0, 0xFF5C74B2.toInt(), 0xFF92AAE4.toInt(), 0xFFDCE6F8.toInt(), 0xFF8498C8.toInt(), 0xFFFEFEFA.toInt(), 0xFF242D54.toInt(), 0xFFFF7FA4.toInt(), 0xFF69F6DA.toInt(), 0xFF3A4672.toInt(), 0xFF242D54.toInt())),
    avatar("cube_tv", "robot", true, 0xFFFCEEE6.toInt(), 0xFF6EF4E4.toInt(), 0xFFE8DDD0.toInt(),
        intArrayOf(0, 0xFFD8705C.toInt(), 0xFFF29A82.toInt(), 0xFFE8DDD0.toInt(), 0xFFBFB0A0.toInt(), 0xFFFEFEFA.toInt(), 0xFF2C324E.toInt(), 0xFFFF6E5A.toInt(), 0xFF56D6C8.toInt(), 0xFFFFF4E4.toInt(), 0xFF2C324E.toInt())),
    avatar("cube_knight", "robot", true, 0xFFE4EAF6.toInt(), 0xFF70F2FF.toInt(), 0xFF8EA2C8.toInt(),
        intArrayOf(0, 0xFF5A6C90.toInt(), 0xFF8EA2C8.toInt(), 0xFF5A6C90.toInt(), 0xFF3E4C6A.toInt(), 0xFFF4C852.toInt(), 0xFF2C3854.toInt(), 0xFFF4C852.toInt(), 0xFFD64A58.toInt(), 0xFFD8E2F4.toInt(), 0xFF2C3854.toInt())),
    avatar("cube_astro", "robot", true, 0xFFE6ECFA.toInt(), 0xFF72F8FF.toInt(), 0xFFEEF2FA.toInt(),
        intArrayOf(0, 0xFFEEF2FA.toInt(), 0xFFFEFEFA.toInt(), 0xFFEEF2FA.toInt(), 0xFF8898C4.toInt(), 0xFFFEFEFA.toInt(), 0xFF3E4A74.toInt(), 0xFFFF9844.toInt(), 0xFFF6B846.toInt(), 0xFFDCE4F4.toInt(), 0xFF283254.toInt())),
    avatar("cube_arcade", "robot", true, 0xFFECE4FC.toInt(), 0xFF68F8E2.toInt(), 0xFF9674E4.toInt(),
        intArrayOf(0, 0xFF6848B8.toInt(), 0xFF9674E4.toInt(), 0xFF6848B8.toInt(), 0xFF463082.toInt(), 0xFFFFD85A.toInt(), 0xFF242040.toInt(), 0xFFFF6A94.toInt(), 0xFFFFE054.toInt(), 0xFF3B2D64.toInt(), 0xFF242040.toInt())),
    avatar("cube_cat", "cat", true, 0xFFF2E8FC.toInt(), 0xFF7CF4FF.toInt(), 0xFFFEFEFA.toInt(),
        intArrayOf(0, 0xFF9A88D4.toInt(), 0xFFC4B6EE.toInt(), 0xFF9A88D4.toInt(), 0xFF7260AE.toInt(), 0xFFFFA2C2.toInt(), 0xFF2A2648.toInt(), 0xFFFF7FA8.toInt(), 0xFF69F6DA.toInt(), 0xFFFEFEFA.toInt(), 0xFF2A2648.toInt())),
    avatar("cube_dino", "dino", true, 0xFFE0F4E4.toInt(), 0xFF7CFFE2.toInt(), 0xFF8AE0A8.toInt(),
        intArrayOf(0, 0xFF409E66.toInt(), 0xFF6EC88E.toInt(), 0xFF409E66.toInt(), 0xFF2A7448.toInt(), 0xFF8AE0A8.toInt(), 0xFF244A34.toInt(), 0xFFFF9A3C.toInt(), 0xFF2A7448.toInt(), 0xFFFCE898.toInt(), 0xFF244A34.toInt())),
    avatar("cube_owl", "robot", true, 0xFFF2EFE2.toInt(), 0xFFFFE45C.toInt(), 0xFFD8A84E.toInt(),
        intArrayOf(0, 0xFF728E78.toInt(), 0xFF9EBA9F.toInt(), 0xFF728E78.toInt(), 0xFF4F6654.toInt(), 0xFFD8A84E.toInt(), 0xFF363848.toInt(), 0xFFD8A84E.toInt(), 0xFFB47E30.toInt(), 0xFFF8F0D8.toInt(), 0xFF363848.toInt())),
    avatar("cube_core", "robot", true, 0xFFE2E8FA.toInt(), 0xFF6EF8FF.toInt(), 0xFF6874B8.toInt(),
        intArrayOf(0, 0xFF3A4278.toInt(), 0xFF6874B8.toInt(), 0xFF3A4278.toInt(), 0xFF242854.toInt(), 0xFFFF74B0.toInt(), 0xFF1E2242.toInt(), 0xFFFFD84E.toInt(), 0xFF6EF8FF.toInt(), 0xFF242854.toInt(), 0xFF1E2242.toInt())),
    avatar("head_bot", "robot", true, 0xFFDFE8FA.toInt(), 0xFF69F6DA.toInt(), 0xFFE2E8F8.toInt(),
        intArrayOf(0, 0xFFE2E8F8.toInt(), 0xFFFEFEFA.toInt(), 0xFFE2E8F8.toInt(), 0xFF889BC8.toInt(), 0xFFFEFEFA.toInt(), 0xFF2C3660.toInt(), 0xFFFF7FA4.toInt(), 0xFF69F6DA.toInt(), 0xFF3A4672.toInt(), 0xFF2C3660.toInt())),
    avatar("head_kitty", "cat", true, 0xFFFCECF4.toInt(), 0xFF7CF6FF.toInt(), 0xFFF4C8DE.toInt(),
        intArrayOf(0, 0xFFF4C8DE.toInt(), 0xFFFFE4F2.toInt(), 0xFFF4C8DE.toInt(), 0xFFDC9EBC.toInt(), 0xFFFF92B8.toInt(), 0xFF2A2648.toInt(), 0xFFFF749C.toInt(), 0xFFDC9EBC.toInt(), 0xFFFFF8FC.toInt(), 0xFFFF749C.toInt())),
    avatar("head_tv", "robot", true, 0xFFE0F4F0.toInt(), 0xFF74F8EC.toInt(), 0xFF7CC4B8.toInt(),
        intArrayOf(0, 0xFF7CC4B8.toInt(), 0xFFAEE2D8.toInt(), 0xFF7CC4B8.toInt(), 0xFF4F8E84.toInt(), 0xFFFEFEFA.toInt(), 0xFF2C364E.toInt(), 0xFFFF7462.toInt(), 0xFF4F8E84.toInt(), 0xFFF6EFE4.toInt(), 0xFF2C364E.toInt())),
    avatar("head_shiba", "dog", false, 0xFFFBEEDB.toInt(), 0xFF231B18.toInt(), 0xFFE49E52.toInt(),
        intArrayOf(0, 0xFFE49E52.toInt(), 0xFFF7BC74.toInt(), 0xFFE49E52.toInt(), 0xFFB8742E.toInt(), 0xFFFFF4E2.toInt(), 0xFF3A2820.toInt(), 0xFFFF8298.toInt(), 0xFF3A2820.toInt(), 0xFFFFF4E2.toInt(), 0xFF2C201C.toInt())),
    avatar("head_frog", "dino", false, 0xFFE2F4DF.toInt(), 0xFF1F2622.toInt(), 0xFF68B85C.toInt(),
        intArrayOf(0, 0xFF68B85C.toInt(), 0xFF92DA7E.toInt(), 0xFF68B85C.toInt(), 0xFF44863A.toInt(), 0xFFFEFEFA.toInt(), 0xFF2E5828.toInt(), 0xFFFF98AE.toInt(), 0xFF44863A.toInt(), 0xFFE8F4B8.toInt(), 0xFF2E5828.toInt())),
    avatar("head_panda", "cat", false, 0xFFEEF2EE.toInt(), 0xFF69F6DA.toInt(), 0xFFF6F6F4.toInt(),
        intArrayOf(0, 0xFFF6F6F4.toInt(), 0xFFFEFEFA.toInt(), 0xFFF6F6F4.toInt(), 0xFFC8CCC8.toInt(), 0xFF2B2B34.toInt(), 0xFF2B2B34.toInt(), 0xFF60B85A.toInt(), 0xFF2B2B34.toInt(), 0xFFFEFEFA.toInt(), 0xFF2B2B34.toInt())),
    avatar("head_dev", "robot", true, 0xFFE4EAF6.toInt(), 0xFF6CF8E8.toInt(), 0xFF485686.toInt(),
        intArrayOf(0, 0xFF485686.toInt(), 0xFF7484BC.toInt(), 0xFF485686.toInt(), 0xFF2E385C.toInt(), 0xFFFEFEFA.toInt(), 0xFF222848.toInt(), 0xFF1F243E.toInt(), 0xFF69F6DA.toInt(), 0xFF2A3256.toInt(), 0xFF222848.toInt())),
    avatar("head_slime", "jelly", true, 0xFFE6F2FF.toInt(), 0xFF8EF6FF.toInt(), 0xFF6CC2FF.toInt(),
        intArrayOf(0, 0xFF6CC2FF.toInt(), 0xFFB4E4FF.toInt(), 0xFF6CC2FF.toInt(), 0xFF4494E0.toInt(), 0xFFFEFEFA.toInt(), 0xFF285690.toInt(), 0xFFFF88C8.toInt(), 0xFF60F6DC.toInt(), 0xFFE0F6FF.toInt(), 0xFF285690.toInt())),
    avatar("head_king", "lion", true, 0xFFEFE8FA.toInt(), 0xFFFFE85E.toInt(), 0xFF5C489E.toInt(),
        intArrayOf(0, 0xFF5C489E.toInt(), 0xFF8C76CC.toInt(), 0xFF5C489E.toInt(), 0xFF3C2C72.toInt(), 0xFFFF6088.toInt(), 0xFF262044.toInt(), 0xFFFFC844.toInt(), 0xFFE0A422.toInt(), 0xFF382A66.toInt(), 0xFF262044.toInt())),
    avatar("pod_arc", "pod", false, 0xFFDBE6FF.toInt(), 0xFF429CFF.toInt(), 0xFF73D9FF.toInt(),
        intArrayOf(0, 0xFF265CFF.toInt(), 0xFF73D9FF.toInt(), 0xFF101B83.toInt(), 0xFF265CFF.toInt(), 0xFF73D9FF.toInt(), 0xFF101B83.toInt(), 0xFF89EBFF.toInt(), 0xFFFF7E95.toInt(), 0xFF101B83.toInt(), 0xFF101B83.toInt())),
    avatar("pod_plume", "pod", false, 0xFFFFE8DD.toInt(), 0xFFE86B59.toInt(), 0xFFFFFFF2.toInt(),
        intArrayOf(0, 0xFFFFE4CD.toInt(), 0xFFFFFFF2.toInt(), 0xFFC87867.toInt(), 0xFFFFE4CD.toInt(), 0xFFFFFFF2.toInt(), 0xFFC87867.toInt(), 0xFFFF8D91.toInt(), 0xFFFF794C.toInt(), 0xFFC87867.toInt(), 0xFFC87867.toInt())),
    avatar("pod_tide", "pod", false, 0xFFD2FAF9.toInt(), 0xFF2BB9E0.toInt(), 0xFFB7FFF3.toInt(),
        intArrayOf(0, 0xFF10D7DB.toInt(), 0xFFB7FFF3.toInt(), 0xFF025898.toInt(), 0xFF10D7DB.toInt(), 0xFFB7FFF3.toInt(), 0xFF025898.toInt(), 0xFFB8FFF3.toInt(), 0xFFFF9582.toInt(), 0xFF025898.toInt(), 0xFF025898.toInt())),
    avatar("pod_orbit", "pod", false, 0xFFFFF1D4.toInt(), 0xFFCF5707.toInt(), 0xFFFFF6AA.toInt(),
        intArrayOf(0, 0xFFFFB92F.toInt(), 0xFFFFF6AA.toInt(), 0xFFC56111.toInt(), 0xFFFFB92F.toInt(), 0xFFFFF6AA.toInt(), 0xFFC56111.toInt(), 0xFFFFC640.toInt(), 0xFFFF633F.toInt(), 0xFFC56111.toInt(), 0xFFC56111.toInt())),
    avatar("pod_folio", "pod", false, 0xFFFFE0ED.toInt(), 0xFFFF6968.toInt(), 0xFFFFA0C1.toInt(),
        intArrayOf(0, 0xFFFF3D88.toInt(), 0xFFFFA0C1.toInt(), 0xFF920A56.toInt(), 0xFFFF3D88.toInt(), 0xFFFFA0C1.toInt(), 0xFF920A56.toInt(), 0xFFFF306D.toInt(), 0xFFFF2752.toInt(), 0xFF920A56.toInt(), 0xFF920A56.toInt())),
    avatar("pod_buoy", "pod", false, 0xFFFFE2E2.toInt(), 0xFFFFA034.toInt(), 0xFFFF9970.toInt(),
        intArrayOf(0, 0xFFFF242C.toInt(), 0xFFFF9970.toInt(), 0xFF970027.toInt(), 0xFFFF242C.toInt(), 0xFFFF9970.toInt(), 0xFF970027.toInt(), 0xFFFF5834.toInt(), 0xFFFF6221.toInt(), 0xFF970027.toInt(), 0xFF970027.toInt())),
    avatar("pod_compass", "pod", false, 0xFFF2E6FF.toInt(), 0xFFAF70EF.toInt(), 0xFFFCD0FF.toInt(),
        intArrayOf(0, 0xFFAC77FF.toInt(), 0xFFFCD0FF.toInt(), 0xFF5424AB.toInt(), 0xFFAC77FF.toInt(), 0xFFFCD0FF.toInt(), 0xFF5424AB.toInt(), 0xFFF8C7FF.toInt(), 0xFFFA61A3.toInt(), 0xFF5424AB.toInt(), 0xFF5424AB.toInt())),
    avatar("pod_loop", "pod", false, 0xFFEAE6FF.toInt(), 0xFFFFC438.toInt(), 0xFF736F9E.toInt(),
        intArrayOf(0, 0xFF1C1A3D.toInt(), 0xFF736F9E.toInt(), 0xFF04061C.toInt(), 0xFF1C1A3D.toInt(), 0xFF736F9E.toInt(), 0xFF04061C.toInt(), 0xFFCDDFFF.toInt(), 0xFF947BCC.toInt(), 0xFF04061C.toInt(), 0xFF04061C.toInt())),
    avatar("pod_bud", "pod", false, 0xFFEEFFD1.toInt(), 0xFF308C52.toInt(), 0xFFFFF687.toInt(),
        intArrayOf(0, 0xFFB1E728.toInt(), 0xFFFFF687.toInt(), 0xFF207418.toInt(), 0xFFB1E728.toInt(), 0xFFFFF687.toInt(), 0xFF207418.toInt(), 0xFF009654.toInt(), 0xFFFF7D54.toInt(), 0xFF207418.toInt(), 0xFF207418.toInt())),
)
