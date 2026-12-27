package dev.ddgrcf.sidekick.motion

/** 每个进程只加载这一份原生库。缺库或 ABI 不匹配时直接报告链接错误。 */
internal object NativeAvatar {
    init {
        System.loadLibrary("docklet_avatar")
        // 独立 JVM 正常退出时，先于驱动清理设备。主动停止绘制的宿主也可提前释放。
        Runtime.getRuntime().addShutdownHook(Thread({ release() }, "AvatarRelease"))
    }

    external fun release()

    external fun bind(index: Int, bones: Int, bytes: ByteArray, offset: Int): Boolean
    external fun draw(
        words: IntArray, used: Int, side: Int, flags: Int, scale: Float,
        pixels: IntArray, depth: FloatArray?, mask: BooleanArray?, parts: ByteArray?,
    ): Long
    external fun solve(op: Int, data: FloatArray, count: Int): Boolean
    external fun stage(source: IntArray, count: Int, pixels: IntArray): Boolean
}

/** App 提供的唯一适配。JNI 入口仅收基本类型，便于测试进程在类加载器间共享。 */
class AndroidAvatar : AvatarBackend {
    override fun bind(index: Int, bones: Int, bytes: ByteArray, offset: Int) =
        NativeAvatar.bind(index, bones, bytes, offset)

    override fun draw(
        words: IntArray, used: Int, side: Int, flags: Int, scale: Float,
        pixels: IntArray, depth: FloatArray?, mask: BooleanArray?, parts: ByteArray?,
    ) = NativeAvatar.draw(words, used, side, flags, scale, pixels, depth, mask, parts)

    override fun solve(op: Int, data: FloatArray, count: Int) = NativeAvatar.solve(op, data, count)
    override fun stage(source: IntArray, count: Int, pixels: IntArray) = NativeAvatar.stage(source, count, pixels)
}
