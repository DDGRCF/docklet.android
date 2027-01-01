package dev.ddgrcf.docklet.motion.tools

import dev.ddgrcf.docklet.motion.*
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.PI
import kotlin.math.sin

/** 30 帧每秒的透明序列，直接走正式关节、任务时间线、拾取和弹簧。仅在显式执行 podPreview 时导出。 */
object PodPreview {
    private val actors = RoomModels.pods.map { PixelStack.character(it) }
    private const val SIZE = PixelStack.RESOLUTION
    private const val RATE = 30

    @JvmStatic
    fun main(args: Array<String>) {
        val output = File(args.single()).apply { mkdirs() }
        for (resolution in AvatarResolution.entries) {
            for (phase in listOf("idle", "working", "approval", "question", "failed", "done", "disconnected", "stopped")) {
                val n = resolution.side
                val strip = BufferedImage(n * actors.size, n, BufferedImage.TYPE_INT_ARGB)
                actors.forEachIndexed { i, actor ->
                    val pose = PixelStack.pose(phase, 600L, character = actor)
                    strip.setRGB(n * i, 0, n, n, PixelStack.renderFrame(actor, pose, resolution), 0, n)
                }
                ImageIO.write(strip, "png", File(output, "$phase-$n.png"))
            }
        }

        // 独立实例避免九款共用上一帧惯性。状态中途插入提问和审批，检查收势与表情形变。
        val status = actors.map { CompanionMotion(it.id, it.id.hashCode()) }
        export(output, "task", RATE * 12) { i, frame, ms ->
            val (activity, phase) = when {
                frame < 54 -> CompanionState.FREE to "idle"
                frame < 102 -> CompanionState.WORKING to "thinking"
                frame < 148 -> CompanionState.WORKING to "working"
                frame < 196 -> CompanionState.WAITING to "approval"
                frame < 220 -> CompanionState.WORKING to "working"
                frame < 263 -> CompanionState.WAITING to "question"
                frame < 284 -> CompanionState.WORKING to "working"
                frame < 326 -> CompanionState.FREE to "done"
                else -> CompanionState.FREE to "idle"
            }
            val actor = actors[i]
            val pose = status[i].sample(actor, ms, CompanionInput(activity, phase), MotionContext.CHAT)
            PixelStack.renderFrame(actor, pose)
        }
        val actions = actors.map { CompanionMotion(it.id, it.id.hashCode()) }
        export(output, "signature", RATE * 3) { i, _, ms ->
            val actor = actors[i]
            val local = ms - 400L
            val input = if (local in 0L..PixelStack.clipDurationMs(actor.body.signature))
                CompanionInput(CompanionState.ENGAGED, "signature", localMs = local)
            else CompanionInput(CompanionState.FREE, "idle")
            val pose = actions[i].sample(actor, ms, input, MotionContext.INSPECTOR)
            PixelStack.renderFrame(actor, pose)
        }
        val viewers = actors.map { ModelPreview() }
        export(output, "turn", RATE * 5) { i, frame, ms ->
            val u = frame / (RATE * 5f)
            val view = ModelView.DEFAULT.orbit(u, (0.07 * sin(2 * PI * u)).toFloat())
            viewers[i].render(actors[i], StackPose(animSec = ms * 0.001f), view)
        }
        export(output, "drag", RATE * 3) { i, frame, ms ->
            val preview = viewers[i]
            if (frame == 12) {
                check(preview.beginDrag(preview.anchors.x("head"), preview.anchors.y("head"))) { actors[i].id }
            }
            if (frame in 12..44) {
                val dx = (0.008 * sin((frame - 12) * PI / 17)).toFloat()
                val dy = (-0.007 * sin((frame - 12) * PI / 33)).toFloat()
                preview.dragBy(dx, dy)
            }
            if (frame == 48) preview.endDrag()
            preview.render(actors[i], StackPose(animSec = ms * 0.001f), ModelView.DEFAULT)
        }
    }

    private fun export(
        home: File, name: String, frames: Int, sample: (Int, Int, Long) -> IntArray,
    ) {
        val directory = File(home, name).apply { mkdirs() }
        val sheet = BufferedImage(SIZE * 3, SIZE * 3, BufferedImage.TYPE_INT_ARGB)
        for (frame in 0 until frames) {
            actors.indices.forEach { i ->
                val pixels = sample(i, frame, frame * 1000L / RATE)
                sheet.setRGB(i % 3 * SIZE, i / 3 * SIZE, SIZE, SIZE, pixels, 0, SIZE)
            }
            ImageIO.write(sheet, "png", File(directory, "${frame.toString().padStart(3, '0')}.png"))
        }
        println("$name  $frames frames  $directory")
    }
}
