package dev.ddgrcf.docklet.motion

import dev.ddgrcf.docklet.motion.SculptCanvas.Canvas

/** 与 avatar/src/pod/screen.rs 对应。任务使用原始片段名，轻触产生的笑脸不代表任务完成。 */
internal enum class PodSignal(val code: Int) {
    PROMPT(0), WORK(1), APPROVAL(2), DONE(3), QUESTION(4), ERROR(5), OFFLINE(6),
    SLEEP(7), SMILE(8), THINK(9), CONNECT(10), PAUSE(11), WATCH(12);

    companion object {
        fun of(p: StackPose): PodSignal = when (p.clip) {
            "approval" -> APPROVAL
            "question" -> QUESTION
            "disconnected" -> OFFLINE
            "connecting" -> CONNECT
            "interrupting" -> PAUSE
            "failed" -> ERROR
            "monitoring" -> WATCH
            "working", "read", "search", "summarizing", "dispatch" -> WORK
            "thinking" -> THINK
            "stopped", "sleep_yawn" -> SLEEP
            "done" -> DONE
            else -> when (p.scene?.state) {
                CompanionState.WORKING -> WORK
                CompanionState.WAITING -> APPROVAL
                CompanionState.WATCHING -> WATCH
                CompanionState.UNAVAILABLE -> OFFLINE
                CompanionState.SLEEPING -> SLEEP
                else -> if (p.mood == "done" || p.loveEyes || p.blushBoost || p.clip == "dock")
                    SMILE else PROMPT
            }
        }
    }
}

/**
 * 与 30 号骨架约定的缓冲布局。前 32 个投影坐标用于交互与特效，后接部件数，
 * 每件按模型号、原点、三行旋转矩阵和三轴像素倍率传递。最后一个是可拾取机芯。
 */
internal object SculptPods {
    const val CORE = 3
    private const val START = 33
    private const val STRIDE = 16
    private const val CAMERA = START + STRIDE * 5
    const val FRAME_SIZE = CAMERA + 6

    fun draw(c: Canvas, actor: PixelCharacter, p: StackPose) {
        val d = c.pod
        val clock = if (p.orbitClock >= 0f) p.orbitClock else p.animSec
        d[0] = actor.body.slot.toFloat()
        d[1] = clock
        d[2] = p.motionScale
        d[3] = p.taskWeight
        d[4] = p.taskPulse
        d[5] = p.taskScan
        d[6] = p.neck
        d[7] = p.earLeft
        d[8] = p.earRight
        d[9] = p.earLag
        d[10] = p.reach
        d[11] = p.rest
        d[12] = p.excitement
        d[13] = p.pawL
        d[14] = p.pawR
        d[15] = actor.form.maturity
        d[16] = actor.form.bond
        d[17] = c.headRig.pullX
        d[18] = -c.headRig.pullUp
        d[19] = p.gazeX
        d[20] = p.gazeZ
        d[21] = p.compress
        d[22] = c.buf.side.toFloat()
        d[23] = c.ox
        d[24] = c.oy
        d[25] = c.oz
        d[26] = c.m00
        d[27] = c.m01
        d[28] = c.m02
        d[29] = c.m10
        d[30] = c.m11
        d[31] = c.m12
        d[32] = c.m20
        d[33] = c.m21
        d[34] = c.m22
        d[35] = c.sx
        d[36] = c.sy
        d[37] = c.sz
        d[38] = c.view.zoom
        d[39] = c.view.panX
        d[40] = c.view.panY
        NativeRig.solve(30, d)
        c.anchors.projection(d)
        // 逆投影和拖动也使用安全取景后的相机。
        c.ox = d[CAMERA]
        c.oy = d[CAMERA + 1]
        c.oz = d[CAMERA + 2]
        c.sx = d[CAMERA + 3]
        c.sy = d[CAMERA + 4]
        c.sz = d[CAMERA + 5]
        val count = d[32].toInt()
        val core = START + (count - 1) * STRIDE
        val colors = actor.paletteArgb
        val signal = PodSignal.of(p).code
        with(c.buf.batch) {
            repeat(count) { i ->
                val at = START + i * STRIDE
                val part = if (at == core) CORE else 0
                begin(8, SurfaceFinish.MATTE, part.toByte(), size = 30)
                put(d[at].toInt())
                for (j in 1 until STRIDE) put(d[at + j])
                put(colors[3])
                put(colors[1])
                put(colors[2])
                put(colors[8])
                put(signal)
                put(clock)
                put(p.gazeX)
                put(p.gazeZ)
                for (j in 1..3) put(d[core + j])
                put(if (p.panelSource < 0) signal else p.panelSource)
                put(p.panelBlend)
            }
        }
    }
}
