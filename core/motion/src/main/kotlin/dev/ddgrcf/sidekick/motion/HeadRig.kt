package dev.ddgrcf.sidekick.motion

import dev.ddgrcf.sidekick.motion.SculptCanvas.Canvas
import dev.ddgrcf.sidekick.motion.growth.Evolution

/** 平面连杆和方头附件使用同一套 Rust 双节求解。 */
internal class TwoLink {
    private val data = FloatArray(4)
    val elbowX get() = data[0]
    val elbowY get() = data[1]
    val tipX get() = data[2]
    val tipY get() = data[3]

    fun solve(length: Float, x: Float, up: Float, side: Int) {
        data[0] = length; data[1] = x; data[2] = up; data[3] = side.toFloat()
        NativeRig.solve(11, data)
    }
}

internal class HeadRig {
    enum class Part { ANTENNA, TV, CAT, DOG }

    val orientation = FloatArray(31)
    private val data = FloatArray(20)
    var side = 0
    var pullX = 0f
    var pullUp = 0f

    /** 先按当前姿态同时解算两侧，外壳和附件按原来的遮挡顺序分别绘制。 */
    fun prepare(part: Part, p: StackPose, bob: Float, form: Evolution) {
        data[0] = part.ordinal.toFloat(); data[1] = bob; data[2] = p.animSec; data[3] = p.rest
        data[4] = p.reach; data[5] = p.compress; data[6] = p.earLag; data[7] = p.gazeX
        data[8] = p.pawL; data[9] = p.pawR; data[10] = p.earLeft; data[11] = p.earRight
        data[12] = side.toFloat(); data[13] = pullX; data[14] = pullUp; data[15] = form.reach
        data[16] = if (p.clip == "antenna_signal") 1f else 0f
        NativeRig.solve(16, data)
    }

    fun antenna(c: Canvas, sd: Int, shaft: Int, light: Int, tv: Boolean, form: Evolution) {
        val i = if (sd < 0) 0 else 10
        val baseX = data[i]; val baseY = data[i + 1]
        val length = data[i + 2]; val tilt = data[i + 3]
        val x = data[i + 4]; val y = data[i + 5]
        val tipX = data[i + 6]; val tipY = data[i + 7]
        val radius = if (tv) 2.8f else 3.6f
        val lamp = (if (tv) 5.2f else 7.8f) + form.strength * 2.4f
        c.part = sd.toByte()
        c.anchors.place(c, if (sd < 0) "earL" else "earR", tipX, tipY, 0f)
        c.box(baseX, baseY, 0f, radius + 1.7f, 3.5f, radius + 1.7f, shaft)
        c.box((baseX + x) * 0.5f, (baseY + y) * 0.5f, 0f, radius, length * 0.25f + 1f,
            radius, shaft, rotZ = data[i + 8])
        c.box((x + tipX) * 0.5f, (y + tipY) * 0.5f, 0f, radius, length * 0.25f + 1f,
            radius, shaft, rotZ = data[i + 9])
        c.polished {
            c.box(baseX, baseY - 3.2f, 0f, radius + 2.4f, 1.4f, radius + 2.4f, light)
            val socketX = tipX - (tipX - x) * 0.48f
            val socketY = tipY - (tipY - y) * 0.48f
            c.box(socketX, socketY, 0f, radius + 1.4f, 1.2f, radius + 1.4f, light, rotZ = data[i + 9])
            c.bevel.draw(c, tipX, tipY, 0f, lamp, lamp, lamp, light, bevel = lamp * 0.39f)
            val glass = SculptCanvas.mix(light, SculptCanvas.WHITE_ARGB, 0.36f)
            if (tv) {
                c.bevel.draw(c, tipX, tipY, lamp * 0.91f, lamp * 0.62f, lamp * 0.62f, lamp * 0.19f,
                    glass, bevel = 0.85f)
            } else {
                // 保留方形灯罩和当前天线的拾取编号，透镜跟随末节的解算位置。
                c.facet(c.detail, tipX, tipY, lamp * 0.98f, lamp * 0.64f, lamp * 0.64f,
                    lamp * 0.13f, glass, SculptCanvas.WHITE_ARGB)
            }
        }
        c.faceRect(tipX - lamp * 0.28f, tipY - lamp * 0.28f, lamp * 1.12f,
            lamp * 0.25f, lamp * 0.25f, SculptCanvas.WHITE_ARGB)
        c.rivet(x, y, radius, radius * 1.15f, shaft)
        if (form.crest > 0f) {
            val k = form.crest
            c.box(tipX, tipY, 0f, lamp + 4f * k, 1.8f * k, lamp + 4f * k, shaft, rotZ = tilt)
            c.jewel(tipX, tipY, lamp + 0.6f, 3.8f * k, 4.8f * k, SculptCanvas.WHITE_ARGB)
        }
        if (!tv) c.glowSph(tipX, tipY, 4f, 14f, light, 0.36f)
        c.part = 0
    }

    fun ear(c: Canvas, sd: Int, body: Int, inner: Int, cat: Boolean, form: Evolution) {
        val i = if (sd < 0) 0 else 10
        val root = data[i]; val base = data[i + 1]
        val half = data[i + 2]; val tilt = data[i + 3]
        val tipX = data[i + 6]; val tipY = data[i + 7]
        c.part = sd.toByte()
        c.anchors.place(c, if (sd < 0) "earL" else "earR", tipX, tipY, 0f)
        c.foldedEar(root, base, sd, tilt, half, if (cat) 13f else 12f, if (cat) 13.5f else 13f, body, inner)
        if (form.crest > 0f) {
            val k = form.crest
            c.jewel(tipX, tipY, 10f, 4.2f * k, 5.4f * k, if (cat) inner else SculptCanvas.GOLD_ARGB)
        }
        c.part = 0
    }
}
