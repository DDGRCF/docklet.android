package dev.ddgrcf.docklet.motion

/** 和当前帧一起保存的投影坐标，单位为画幅边长。不同尺寸的视图不共享粒子坐标。 */
class AvatarAnchors {
    private val points = FloatArray(32)
    var margins = AvatarMargins(0f, 0f, 0f, 0f)
        internal set

    private fun index(part: String) = when (part) {
        "head" -> 0
        "mouth" -> 2
        "eyeL" -> 4
        "eyeR" -> 6
        "pawL" -> 8
        "pawR" -> 10
        "feet" -> 12
        "elbowL" -> 16
        "elbowR" -> 18
        "kneeL" -> 20
        "kneeR" -> 22
        "footL" -> 24
        "footR" -> 26
        "earL" -> 28
        "earR" -> 30
        else -> 14
    }

    // 不同部位可能已切换局部坐标系，记录每个部位当时的相机矩阵再一次投影。
    private var pending: FloatArray? = null
    private var dirty = false

    internal fun projection(frame: FloatArray) {
        frame.copyInto(points, endIndex = points.size)
        dirty = false
    }

    private fun resolve() {
        if (!dirty) return
        val data = checkNotNull(pending)
        NativeRig.solve(2, data)
        projection(data)
    }

    fun x(part: String): Float { resolve(); return points[index(part)] }
    fun y(part: String): Float { resolve(); return points[index(part) + 1] }
    /** 按头、口、双眼、双手、脚底、躯干、双耳或天线灯头的顺序写入。打滑改传双脚。 */
    internal fun writeSignature(words: IntArray, offset: Int, sliding: Boolean = false) {
        resolve()
        for (i in 0 until 16) words[offset + i] = points[i].toRawBits()
        val tips = if (sliding) 24 else 28
        for (i in 0 until 4) words[offset + 16 + i] = points[tips + i].toRawBits()
    }

    internal fun copyFrom(other: AvatarAnchors) {
        other.resolve()
        dirty = false
        other.points.copyInto(points)
        margins = other.margins
    }

    internal fun place(c: SculptCanvas.Canvas, part: String, x: Float, y: Float, z: Float) {
        val q = checkNotNull(pending)
        val i = 33 + index(part) / 2 * 13
        q[i] = x
        q[i+1] = y
        q[i+2] = z
        q[i+3] = c.ox
        q[i+4] = c.oy
        q[i+5] = c.sx
        q[i+6] = c.sy
        q[i+7] = c.m00
        q[i+8] = c.m01
        q[i+9] = c.m02
        q[i+10] = c.m10
        q[i+11] = c.m11
        q[i+12] = c.m12
        dirty = true
    }

    internal fun reset(c: SculptCanvas.Canvas) {
        val data = pending ?: FloatArray(33 + 16 * 13).also { pending = it }
        data.fill(0f, 33 + 8 * 13)
        data[32] = c.buf.side.toFloat()
        place(c, "body", 0f, 0f, 0f)
        place(c, "feet", 0f, 56f, 0f)
        place(c, "pawL", -32f, 24f, 12f)
        place(c, "pawR", 32f, 24f, 12f)
        face(c, 0f, -10f, 30f, 14f)
    }

    internal fun face(
        c: SculptCanvas.Canvas, x: Float, y: Float, z: Float, spread: Float,
        mouthX: Float = x, mouthY: Float = y + 14f, mouthZ: Float = z,
    ) {
        place(c, "eyeL", x - spread, y, z)
        place(c, "eyeR", x + spread, y, z)
        place(c, "mouth", mouthX, mouthY, mouthZ)
        place(c, "head", x, y - 29f, z * 0.5f)
    }
}

/** 当前姿态四边可移动的距离，单位为画幅边长。只约束模型，粒子仍可溢出。 */
data class AvatarMargins(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    fun horizontal(delta: Float) = ease(delta, if (delta < 0f) left else right)
    fun vertical(delta: Float) = ease(delta, if (delta < 0f) top else bottom)

    // 前半程线性跟随，后半程保持斜率连续并渐近边界。回弹仍由惯性弹簧驱动。
    private fun ease(delta: Float, limit: Float): Float {
        if (limit <= 0f) return 0f
        val distance = kotlin.math.abs(delta)
        val half = limit * 0.5f
        if (distance <= half) return delta
        return kotlin.math.sign(delta) * (limit - half * half / distance)
    }
}
