package dev.ddgrcf.docklet.motion

import java.util.ServiceLoader

/** 头像模型只依赖批量绘制接口。Android 在 app 中注册唯一的实现。 */
interface AvatarBackend {
    fun draw(
        words: IntArray, used: Int, side: Int, flags: Int, scale: Float,
        pixels: IntArray, depth: FloatArray?, mask: BooleanArray?, parts: ByteArray?,
    ): Long
    fun solve(op: Int, data: FloatArray, count: Int): Boolean
    fun stage(source: IntArray, count: Int, pixels: IntArray): Boolean
}

internal object RenderPlatform {
    private val engine by lazy {
        val type = AvatarBackend::class.java
        ServiceLoader.load(type, type.classLoader).single()
    }
    private val local = ThreadLocal.withInitial {
        SculptCanvas.Buffer(
            createBatch = ::Batch,
            createStage = ::Stage,
            solveRig = { op, data, count ->
                check(engine.solve(op, data, count)) { "Rust 骨架参数错误，类型 $op，长度 $count" }
            },
        )
    }

    fun buffer(): SculptCanvas.Buffer = local.get()!!
    fun table(): String = checkNotNull(BotMotion::class.java.getResourceAsStream("/docklet/bot_motion.json"))
        .bufferedReader().use { it.readText() }

    private class Batch : RasterBatch() {
        override fun render(
            side: Int, out: IntArray, outline: Boolean, contact: Boolean, scale: Float,
            depth: FloatArray?, mask: BooleanArray?, parts: ByteArray?,
        ): Long {
            val flags = (if (outline) 1 else 0) or (if (contact) 2 else 0)
            val bounds = engine.draw(words, used, side, flags, scale, out, depth, mask, parts)
            check(bounds >= 0) { "头像绘制指令与 Rust 渲染器不兼容" }
            return bounds
        }
    }

    private class Stage(size: Int) : StageBatch {
        private val data = IntArray(size)
        override fun put(offset: Int, pixels: IntArray) { pixels.copyInto(data, offset) }
        override fun render(commands: IntArray, out: IntArray) {
            put(data.size - commands.size, commands)
            check(engine.stage(data, commands.size, out)) { "互动场景指令与 Rust 渲染器不兼容" }
        }
    }
}
