package dev.ddgrcf.sidekick.motion

import kotlin.math.hypot
import kotlin.math.min

/** 室内场景按地面深度排序。投影、碰撞、点按都使用同一个坐标系。 */
class RoomRenderer(private val models: List<PixelCharacter>) {
    private val anchors = models.map { AvatarAnchors() }
    private val order = IntArray(models.size + 1) { it }
    private val clock = LongArray(models.size) { Long.MIN_VALUE }
    private val resolution = AvatarResolution.LIST
    private val frame = StagePixels(models.size, resolution.side, platform)

    private fun stageActor(layer: Int, room: Playroom, index: Int, now: Long, active: Boolean, reduced: Boolean) {
        val actor = room.actors[index]
        val model = models[index]
        // 位移随每帧更新，体素姿态单独限频。缓存每个角色最后一帧，避免静止时反复光栅化。
        val interval = if (actor.pace > 0.2f || actor.pop > 0 || actor.tap > 0 || room.catcher >= 0) 36 else 78
        if (reduced || clock[index] < 0 || now - clock[index] >= interval) {
            val pose = room.pose(index, model, now, active, reduced)
            frame.update(index, PixelStack.renderFrame(model, pose, resolution, anchors[index]))
            clock[index] = now
        }
        val signal = when {
            !active -> -1
            reduced -> 3
            else -> (now / 270L % 3).toInt()
        }
        frame.actor(layer, index, actor, signal)
    }

    /** 返回值在下次绘制时覆盖。调用方在交给显示线程前复制。 */
    fun render(room: Playroom, now: Long, working: Set<Int> = emptySet(), reduced: Boolean = false): IntArray {
        require(room.actors.size == models.size)
        fun depth(i: Int) = if (i == models.size) room.ballY + 12f else room.actors[i].y
        for (i in 1..order.lastIndex) {
            val item = order[i]
            var j = i
            while (j > 0 && depth(order[j-1]) > depth(item)) {
                order[j] = order[j-1]
                j--
            }
            order[j] = item
        }
        for ((layer, i) in order.withIndex()) {
            if (i == models.size) frame.ball(layer, room)
            else stageActor(layer, room, i, now, i in working, reduced)
        }
        return frame.render()
    }

    /** 使用头部、耳朵与眼睛的实际投影判断触摸侧。 */
    fun touch(room: Playroom, x: Float, y: Float): Int? {
        val i = room.hit(x,y) ?: return null
        val a = room.actors[i]
        val localX = (x - a.x) / a.size + 0.5f
        val localY = (y - a.y + a.jump) / a.size + 0.845f
        val points = anchors[i]
        fun distance(part: String) = if (points.x(part) == 0f) Float.POSITIVE_INFINITY
            else hypot(points.x(part) - localX, points.y(part) - localY)
        fun nearest(left: String, right: String): Int {
            val l = distance(left)
            val r = distance(right)
            return if (min(l, r) >= 0.14f) 0 else if (l <= r) -1 else 1
        }
        val ear = nearest("earL", "earR")
        val side = when {
            ear != 0 -> ear
            localY < 0.33f -> if (localX < 0.5f) -1 else 1
            else -> 0
        }
        val paw = nearest("pawL", "pawR")
        if (side == 0 && paw != 0) room.wave(i, paw) else room.poke(i, side)
        return i
    }

    companion object {
        val platform: IntArray by lazy { StagePixels.platform() }
    }
}
