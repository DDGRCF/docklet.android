package dev.ddgrcf.sidekick.motion.tools

import dev.ddgrcf.sidekick.motion.*
import java.lang.management.ManagementFactory
import kotlin.math.sin
import kotlin.random.Random

/** 固定输入，逐款比较会话头像的绘制开销。准备姿势、UI 合成和上传位图均在计时范围外。 */
object MotionBenchmark {
    private const val ROUNDS = 5
    private const val FRAMES = 48

    private fun replay(slot: Int, actor: PixelCharacter): Array<StackPose> {
        val seed = slot * 443 + 17
        val engine = CompanionMotion(actor.id, seed)
        return Array(FRAMES) { index ->
            val now = 250L * index
            val waiting = index in 27..40
            val state = if (waiting) CompanionState.WAITING else CompanionState.FREE
            val tilt = StackInteraction(tiltX = 0.45f * sin(index * 0.38f))
            val input = CompanionInput(state, if (waiting) "approval" else "idle", motion = tilt)
            engine.sample(actor, now, input, MotionContext.LIST)
        }
    }

    @JvmStatic
    fun main(args: Array<String>) {
        val actors = PixelStack.characters
        val poses = actors.mapIndexed(::replay)
        val bean = ManagementFactory.getThreadMXBean()
        val cpu = bean.isCurrentThreadCpuTimeSupported && bean.isThreadCpuTimeEnabled
        val meter = (bean as? com.sun.management.ThreadMXBean)?.takeIf { it.isThreadAllocatedMemoryEnabled }
        val tid = Thread.currentThread().threadId()
        fun time() = if (cpu) bean.currentThreadCpuTime else System.nanoTime()
        fun bytes() = meter?.getThreadAllocatedBytes(tid) ?: 0L

        val times = Array(actors.size) { LongArray(ROUNDS) }
        val allocations = LongArray(actors.size)
        for (round in -2 until ROUNDS) {
            for (slot in actors.indices.shuffled(Random(round))) {
                val actor = actors[slot]
                val frames = poses[slot]
                val start = time()
                val before = bytes()
                for (pose in frames) PixelStack.renderFrame(actor, pose)
                val allocated = bytes() - before
                val elapsed = time() - start
                if (round >= 0) {
                    times[slot][round] = elapsed
                    allocations[slot] += allocated
                }
            }
        }
        val source = if (cpu) "线程 CPU" else "实际"
        println("角色  $source 用时（微秒/帧，五轮均值的中位数）  临时分配（字节/帧，均值）")
        for (slot in actors.indices) {
            val median = times[slot].sorted()[ROUNDS / 2] / FRAMES / 1000
            val memory = if (meter == null) "未知" else (allocations[slot] / (ROUNDS * FRAMES)).toString()
            println("${actors[slot].id}  $median  $memory")
        }
    }
}
