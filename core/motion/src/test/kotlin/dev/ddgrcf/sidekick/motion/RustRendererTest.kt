package dev.ddgrcf.sidekick.motion

import java.io.File
import java.nio.file.Files
import java.util.concurrent.TimeUnit
import kotlin.test.*

class RustRendererTest {
    @Test fun inspectionPreservesEveryPortraitAtEveryTier() {
        val buffers = SculptCanvas.acquireBuffer()
        for (tier in AvatarResolution.entries) {
            val canvas = buffers.canvasFor(tier)
            val plain = IntArray(tier.side * tier.side)
            val ids = ByteArray(plain.size)
            val previousParts = canvas.parts
            val previousInspection = canvas.inspection
            try {
                for ((slot, actor) in PixelStack.characters.withIndex()) {
                    val action = PixelStack.signatureAction(actor.id)
                    val ms = PixelStack.clipDurationMs(action) * 43 / 100
                    val signature = MotionTrack(443 * slot + 17).sample(
                        actor, action, ms, localMs = ms, context = MotionContext.LIST,
                    )
                    for (pose in listOf(PixelStack.pose("idle", 800), signature)) {
                        val label = "${actor.id} $tier ${pose.mood}"
                        // 拾取编号占用额外空间，会改变指令在 JNI 缓冲区内的起始位置。
                        canvas.parts = null
                        canvas.inspection = false
                        HiResSculpt.render(actor, pose, plain, null, canvas)
                        val margins = canvas.anchors.margins
                        canvas.parts = ids
                        canvas.inspection = true
                        val buf = canvas.buf
                        HiResSculpt.render(actor, pose, buf.out, buf.mask, canvas)
                        assertContentEquals(plain, buf.out, label)
                        assertEquals(margins, canvas.anchors.margins, label)
                        assertTrue(buf.mask.any { it }, label)
                        assertTrue(buf.depth.any { it > -99999f }, label)
                        assertTrue(ids.indices.all { i ->
                            buf.depth[i].isFinite() && (ids[i].toInt() == 0 || (buf.depth[i] > -99999f && buf.out[i] != 0))
                        }, label)
                    }
                }
            } finally {
                canvas.parts = previousParts
                canvas.inspection = previousInspection
            }
        }
    }

    @Test fun transparentOverlayKeepsTheNearestSolidPickAndResetClearsTheFrame() {
        val buffers = SculptCanvas.Buffer()
        val red = 0xFFFF0000.toInt()
        val blue = 0xFF0000FF.toInt()
        for (tier in AvatarResolution.entries) with(buffers.canvasFor(tier)) {
            val center = tier.side / 2 * (tier.side + 1)
            val ids = ByteArray(tier.side * tier.side)
            parts = ids
            inspection = true
            reset(0f)
            part = -1
            sph(0f, 0f, 5f, 12f, red, flat = true)
            part = 1
            sph(0f, 0f, 0f, 8f, blue, flat = true)
            part = 2
            tri(-14f, -14f, 24f, blue, 14f, -14f, 24f, blue, 0f, 14f, 24f, blue,
                flat = true, alpha = 0.5f, outlineTag = false)
            finish(buf.out, outline = false, maskScratch = buf.mask)
            assertEquals(0xFF7F007F.toInt(), buf.out[center], tier.name)
            assertEquals(17f * tier.side / SculptCanvas.DESIGN_SIZE, buf.depth[center], 0.001f, tier.name)
            assertEquals((-1).toByte(), ids[center], tier.name)
            assertTrue(buf.mask[center], tier.name)

            reset(0f)
            finish(buf.out, outline = false, maskScratch = buf.mask)
            assertTrue(buf.out.all { it == 0 }, tier.name)
            assertTrue(buf.depth.all { it == -99999f }, tier.name)
            assertTrue(buf.mask.none { it }, tier.name)
            assertTrue(ids.all { it.toInt() == 0 }, tier.name)
        }
    }

    @Test fun missingNativeLibraryFailsOnFirstFrame() {
        // 在新 JVM 中验证，避免同一进程中已加载的动态库掩盖安装包缺库。
        val classpath = System.getProperty("docklet.avatar.testClasspath", System.getProperty("java.class.path"))
        val empty = Files.createTempDirectory("docklet-no-renderer-")
        try {
            val java = File(System.getProperty("java.home"), "bin/java")
            val child = ProcessBuilder(java.path, "-Djava.library.path=$empty", "-cp", classpath,
                MissingRendererProbe::class.java.name).redirectErrorStream(true).start()
            try {
                assertTrue(child.waitFor(10, TimeUnit.SECONDS), "缺库测试进程超时")
                val output = child.inputStream.bufferedReader().use { it.readText() }
                assertNotEquals(0, child.exitValue(), output)
                assertTrue("java.lang.UnsatisfiedLinkError" in output && "docklet_avatar" in output, output)
            } finally {
                if (child.isAlive) child.destroyForcibly()
            }
        } finally {
            Files.deleteIfExists(empty)
        }
    }
}

private object MissingRendererProbe {
    @JvmStatic fun main(args: Array<String>) {
        with(SculptCanvas.acquireBuffer().canvasFor(AvatarResolution.THUMBNAIL)) {
            reset(0f)
            sph(0f, 0f, 0f, 8f, SculptCanvas.WHITE_ARGB)
            finish(buf.out, outline = false)
        }
    }
}
