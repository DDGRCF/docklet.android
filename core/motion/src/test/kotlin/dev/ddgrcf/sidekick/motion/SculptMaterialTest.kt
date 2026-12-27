package dev.ddgrcf.sidekick.motion

import dev.ddgrcf.sidekick.motion.SculptCanvas.Basis3
import dev.ddgrcf.sidekick.motion.SculptCanvas.GOLD_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.MINT_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.Vec3
import kotlin.math.PI
import kotlin.test.*

class SculptMaterialTest {
    private val buffer = SculptCanvas.Buffer(256)
    private val canvas = buffer.canvas
    private val center = 128 * 257

    @Test fun ellipsoidProjectsItsRealCrossSectionAndKeepsPickDepth() = with(canvas) {
        parts = ByteArray(256 * 256)
        fun sample(yaw: Float, basis: Basis3? = null) {
            reset(yaw)
            part = 5
            solidOval(0f, 0f, 0f, 20f, 12f, 5f, GOLD_ARGB, basis)
            finishForInspection()
            assertEquals(5.toByte(), parts!![center])
        }
        sample(0f)
        assertTrue(buffer.mask[center + 18])
        assertEquals(5f, buffer.depth[center], 0.001f)
        sample(PI.toFloat() / 2)
        assertFalse(buffer.mask[center + 6])
        assertTrue(buffer.mask[center + 4])
        assertEquals(20f, buffer.depth[center], 0.001f)
        val side = buffer.mask.copyOf()
        sample(0f, Basis3.fromForward(Vec3(), Vec3(0f, 0f, 1f)))
        assertContentEquals(side, buffer.mask)
        sample(PI.toFloat() / 4)
        assertTrue(buffer.depth[center] in 6.84f..6.88f)
        assertTrue(buffer.mask[center + 14])
        assertFalse(buffer.mask[center + 15])
    }

    @Test fun reliefKeepsThicknessAndUsesSameDepthAsSkin() = with(canvas) {
        val surfaces = mutableSetOf<Int>()
        for (design in Relief.entries) {
            reset(0f)
            relief(design, 0f, 0f, 0f, 28f, 25f, 5f, GOLD_ARGB, MINT_ARGB)
            finishForInspection()
            surfaces += buffer.out.contentHashCode()
            assertTrue(buffer.depth.max() >= 4.98f)
            assertTrue(buffer.depth.any { it in 0.5f..4.5f })
            val bound = buffer.mask.count { it }
            assertTrue(bound > 500)
            solidOval(0f, 0f, 7f, 52f, 50f, 1f, MINT_ARGB, flat = true)
            finishForInspection()
            assertEquals(MINT_ARGB, buffer.out[center])
            reset(PI.toFloat() / 2)
            relief(design, 0f, 0f, 0f, 28f, 25f, 5f, GOLD_ARGB, MINT_ARGB)
            finishForInspection()
            assertTrue(buffer.mask.count { it } in 30 until bound / 2, design.name)
        }
        assertEquals(Relief.entries.size, surfaces.size)
    }

    @Test fun componentFinishRestoresStateAndNeverRecolorsFlatDecals() = with(canvas) {
        reset(0.25f)
        polished {
            assertEquals(SurfaceFinish.POLISHED, finishType)
            satin {
                assertEquals(SurfaceFinish.SATIN, finishType)
                solidOval(0f, 0f, 0f, 12f, 7f, 3f, MINT_ARGB, flat = true)
            }
            assertEquals(SurfaceFinish.POLISHED, finishType)
        }
        assertEquals(SurfaceFinish.MATTE, finishType)
        finishForInspection()
        assertEquals(MINT_ARGB, buffer.out[center])
        assertFails { satin { error("stop") } }
        assertEquals(SurfaceFinish.MATTE, finishType)
    }

    @Test fun scanlineKeepsThinTrianglesAndSubpixelEdgesInEitherWinding() = with(canvas) {
        // GPU 可融合乘加。仅对归一深度允许舍入误差，两个方向的覆盖掩码仍须逐像素一致。
        val gpu = System.getProperty("docklet.avatar.backend") == "vulkan"
        val cases = listOf(
            floatArrayOf(-19.01f, -38.25f, 7.25f, 15.4f, 20.75f, 44.8f),
            floatArrayOf(-101.4f, 0f, 10.75f, -1.02f, 83.22f, 0.98f),
            floatArrayOf(0.04f, 0.03f, 91f, 0.03f, -52f, 59f),
            floatArrayOf(-94.5f, -31f, -94.5f, 69f, -28.625f, 8.75f),
        )
        for (p in cases) for (reverse in listOf(false, true)) {
            reset(0f)
            val i = if (reverse) 4 else 2
            val j = 6 - i
            tri(p[0], p[1], 0f, GOLD_ARGB, p[i], p[i + 1], 1f, MINT_ARGB,
                p[j], p[j + 1], 2f, GOLD_ARGB, flat = true)
            finishForInspection()
            val ax = 128f + p[0]; val ay = 128f + p[1]
            val ux = 128f + p[i] - ax; val uy = 128f + p[i + 1] - ay
            val vx = 128f + p[j] - ax; val vy = 128f + p[j + 1] - ay
            val inv = 1f / (ux * vy - vx * uy)
            for (y in 2..253) for (x in 2..253) {
                val b = ((x - ax) * vy - vx * (y - ay)) * inv
                val c = (ux * (y - ay) - (x - ax) * uy) * inv
                val inside = b >= -0.002f && c >= -0.002f && 1f - b - c >= -0.002f
                val at = y * 256 + x
                if (inside != buffer.mask[at]) fail("边界变化 ($x, $y)，反向=$reverse")
                if (!inside) continue
                val expected = b + 2f * c
                if (gpu) assertEquals(expected, buffer.depth[at], 0.00001f)
                else assertEquals(expected, buffer.depth[at])
            }
        }
    }
}
