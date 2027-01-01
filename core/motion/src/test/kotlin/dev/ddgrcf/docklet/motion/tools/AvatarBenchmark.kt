package dev.ddgrcf.docklet.motion.tools

import dev.ddgrcf.docklet.motion.*
import java.io.File
import java.util.Locale
import kotlin.random.Random

/** 固定角色、姿势和尺寸，只统计 JVM 调用 Rust 绘制一帧的耗时。 */
object AvatarBenchmark {
    private const val WARMUP = 24
    private const val SAMPLES = 56
    private val scenes = listOf("idle", "signature")
    private val tiers = AvatarResolution.entries
    private val actors = PixelStack.characters

    private fun index(slot: Int, scene: Int, tier: AvatarResolution) =
        (slot * scenes.size + scene) * tiers.size + tier.ordinal

    private fun measure(): Array<LongArray> {
        val anchors = AvatarAnchors()
        val poses = actors.mapIndexed { slot, actor ->
            scenes.map { request ->
                val track = MotionTrack(443 * slot + 17)
                val duration = PixelStack.clipDurationMs(actor.body.action(request))
                Array(SAMPLES) { frame ->
                    val ms = duration * frame / SAMPLES
                    track.sample(actor, request, ms, localMs = ms, context = MotionContext.LIST)
                }
            }
        }
        val order = IntArray(actors.size * scenes.size * tiers.size) { it }
        val times = Array(order.size) { LongArray(SAMPLES) }
        val random = Random(17)
        for (round in -WARMUP until SAMPLES) {
            order.shuffle(random)
            // 各档位预热时也覆盖完整动作周期，正式统计只记录后续帧。
            val frame = if (round < 0) (round + WARMUP) * SAMPLES / WARMUP else round
            for (sample in order) {
                val tier = tiers[sample % tiers.size]
                val pair = sample / tiers.size
                val slot = pair / scenes.size
                val actor = actors[slot]
                val pose = poses[slot][pair % scenes.size][frame]
                val start = System.nanoTime()
                val pixels = PixelStack.renderFrame(actor, pose, tier, anchors)
                val elapsed = System.nanoTime() - start
                check(pixels.size == tier.side * tier.side)
                if (round >= 0) times[sample][round] = elapsed
            }
        }
        return times
    }

    @JvmStatic
    fun main(args: Array<String>) {
        val output = File(args.single())
        check(RoomModels.slots == actors.map { it.body.slot })
        val times = measure()
        val groups = linkedMapOf(
            "BLOCKS" to actors.indices.filter { actors[it].body.slot in RoomModels.blocks },
            "HEADS" to actors.indices.filter { actors[it].body.slot in RoomModels.heads },
            "PODS" to actors.indices.filter { actors[it].body.slot in RoomModels.pods },
            "ALL" to actors.indices.toList(),
        )
        actors.forEachIndexed { slot, actor -> groups[actor.id] = listOf(slot) }
        output.bufferedWriter().use { out ->
            out.appendLine("backend,tier,side,actor,scene,frames,median_us,p95_us")
            for (tier in tiers) for ((id, slots) in groups) for (s in -1..scenes.lastIndex) {
                val subset = if (s < 0) scenes.indices else s..s
                // 合并实际帧再统计，保留慢帧在整组中的真实占比。
                val values = LongArray(slots.size * subset.count() * SAMPLES)
                var at = 0
                for (slot in slots) for (scene in subset) {
                    times[index(slot, scene, tier)].copyInto(values, at)
                    at += SAMPLES
                }
                values.sort()
                val median = (values[(at - 1) / 2] + values[at / 2]) / 2000.0
                val p95 = values[(95 * at + 99) / 100 - 1] / 1000.0
                val scene = if (s < 0) "all" else scenes[s]
                val row = String.format(Locale.ROOT, "rust,%s,%d,%s,%s,%d,%.3f,%.3f",
                    tier, tier.side, id, scene, at, median, p95)
                out.appendLine(row)
                if (s < 0 && slots.size > 1) println(row)
            }
        }
        println("已写入 $output")
    }
}
