package dev.ddgrcf.sidekick.motion

/** 同一块缓冲区按顺序存放输出、底图、各角色的最近一帧和本帧指令。偏移量以 Int 为单位。 */
internal interface StageBatch {
    fun put(offset: Int, pixels: IntArray)
    fun render(commands: IntArray, out: IntArray)
}

/** 只更新发生变化的模型帧。每次合成只需提交排序后的图层和球的运动参数。 */
internal class StagePixels(count: Int, private val side: Int, background: IntArray) {
    private val pixels = IntArray(AREA)
    private val commands = IntArray(HEADER + (count + 1) * LAYER)
    private val batch = SculptCanvas.acquireBuffer().createStage(2 * AREA + count * side * side + commands.size)

    init {
        commands[0] = Playroom.WIDTH
        commands[1] = Playroom.HEIGHT
        commands[2] = side
        batch.put(AREA, background)
    }

    fun update(index: Int, image: IntArray) {
        batch.put(2 * AREA + index * side * side, image)
    }

    fun actor(layer: Int, index: Int, actor: Playroom.Actor, signal: Int) {
        val at = HEADER + layer * LAYER
        commands[at] = index + 1
        commands[at + 1] = actor.x.toRawBits()
        commands[at + 2] = actor.y.toRawBits()
        commands[at + 3] = actor.size.toRawBits()
        commands[at + 4] = actor.jump.toRawBits()
        commands[at + 5] = signal
        commands[at + 6] = 0
    }

    fun ball(layer: Int, room: Playroom) {
        val at = HEADER + layer * LAYER
        commands[at] = 0
        commands[at + 1] = room.ballX.toRawBits()
        commands[at + 2] = room.ballY.toRawBits()
        commands[at + 3] = room.height.toRawBits()
        commands[at + 4] = room.flash.toRawBits()
        commands[at + 5] = room.sparkX.toRawBits()
        commands[at + 6] = room.sparkY.toRawBits()
    }

    fun render(): IntArray {
        batch.render(commands, pixels)
        return pixels
    }

    companion object {
        private const val AREA = Playroom.WIDTH * Playroom.HEIGHT
        private const val HEADER = 3
        private const val LAYER = 7

        fun platform(): IntArray {
            val commands = intArrayOf(Playroom.WIDTH, Playroom.HEIGHT,
                Playroom.CX.toRawBits(), Playroom.CY.toRawBits(), Playroom.RX.toRawBits(), Playroom.RY.toRawBits())
            val pixels = IntArray(AREA)
            SculptCanvas.acquireBuffer().createStage(AREA + commands.size).render(commands, pixels)
            return pixels
        }
    }
}
