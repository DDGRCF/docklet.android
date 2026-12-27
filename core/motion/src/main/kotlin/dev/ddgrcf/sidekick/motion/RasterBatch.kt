package dev.ddgrcf.sidekick.motion

/**
 * 单帧图元指令。每条以图元类型、材质序号和拾取编号开头，后续字为原始浮点或颜色。
 * 直接写入复用数组，避免每个三角形分配对象或单独跨平台调用。
 */
internal abstract class RasterBatch {
    var words = IntArray(4096)
        private set
    var used = 0

    fun begin(kind: Int, material: SurfaceFinish, part: Byte) {
        if (used + 17 > words.size) words = words.copyOf(words.size * 2)
        put(kind or (material.ordinal shl 8) or ((part.toInt() and 255) shl 16))
    }

    /** 首条指令 12 引用已注册的网格。帧内只传相机参数和当前姿态矩阵。 */
    fun skinned(
        skin: FloatArray, boneCount: Int, meshIndex: Int,
        ox: Float, oy: Float, sx: Float, sy: Float, sz: Float,
    ) {
        check(used == 0)
        require(boneCount in 1..128 && meshIndex in RoomModels.sprites.indices)
        put(12)
        put(meshIndex)
        put(boneCount)
        put(ox)
        put(oy)
        put(sx)
        put(sy)
        put(sz)
        for (i in 0 until boneCount * 12) put(skin[i])
    }

    /** 徽标和状态图案追加在几何指令之后，Rust 完成描边后再按整数倍率合成。 */
    fun overlay(sprite: Sprite, cx: Int, cy: Int, scale: Int) {
        val end = used + 6 + sprite.argb.size
        if (end > words.size) words = words.copyOf(maxOf(end, words.size * 2))
        put(9)
        put(cx)
        put(cy)
        put(sprite.width)
        put(sprite.height)
        put(scale)
        sprite.argb.copyInto(words, used)
        used = end
    }

    /** 11 为招牌，13 为打滑。局部进度和锚点属于同一帧，打滑用进度符号区分方向。 */
    fun signature(slot: Int, phase: Float, anchors: AvatarAnchors, sliding: Boolean = false) {
        val end = used + 3 + 20
        if (end > words.size) words = words.copyOf(maxOf(end, words.size * 2))
        put(if (sliding) 13 else 11)
        put(slot)
        put(phase)
        anchors.writeSignature(words, used, sliding)
        used = end
    }

    fun put(value: Int) { words[used++] = value }
    fun put(value: Float) = put(value.toRawBits())
    fun put(value: Boolean) = put(if (value) 1 else 0)
    fun flags(flat: Boolean, outline: Boolean = true, belly: Int? = null) =
        put((if (flat) 1 else 0) or (if (outline) 2 else 0) or (if (belly != null) 4 else 0))

    /** 返回左、上、右、下边界，各占 16 位。 */
    abstract fun render(
        side: Int, out: IntArray, outline: Boolean, contact: Boolean, scale: Float,
        depth: FloatArray?, mask: BooleanArray?, parts: ByteArray?,
    ): Long
}
