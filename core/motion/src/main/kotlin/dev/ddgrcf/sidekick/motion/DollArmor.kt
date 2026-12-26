package dev.ddgrcf.sidekick.motion

import dev.ddgrcf.sidekick.motion.SculptCanvas.Canvas
import dev.ddgrcf.sidekick.motion.SculptCanvas.CREAM_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.GOLD_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.MINT_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.OUTLINE_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.SCREEN_BG_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.SKY_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.Vec3
import dev.ddgrcf.sidekick.motion.SculptCanvas.WHITE_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.mix
import kotlin.math.*

/** 只缓存相对头骨的顶点和法向。各画布使用自己的高度和视角。 */
private class CrownPoint(val x: Float, val dy: Float, val z: Float) {
    fun place(out: Vec3, y: Float) = out.set(x, y + dy, z)
}

private class CrownScale(
    val a: CrownPoint, val b: CrownPoint, val c: CrownPoint, val d: CrownPoint,
    val nx: Float, val ny: Float, val nz: Float, val highlight: Boolean,
)

private fun crownPattern(winged: Boolean): Array<CrownScale> {
    val h = if (winged) 32f else 35f
    val scales = ArrayList<CrownScale>()
    fun sample(angle: Float, height: Float): CrownPoint {
        val ring = cos(height)
        return CrownPoint(39.6f * ring * sin(angle), (h + 0.6f) * sin(height), 2f + 32.6f * ring * cos(angle))
    }
    val stride = PI.toFloat() / 12f
    for (row in 0..5) {
        val lat = -0.98f + row * 0.228f
        val sinLat = sin(lat)
        val cosLat = cos(lat)
        val length = when (row) { 0 -> 0.16f; 5 -> 0.115f; else -> 0.19f }
        for (i in -12..11) {
            val a0 = (i + (row % 2) * 0.5f) * stride
            val start = when (row) {
                0 -> if (winged) 0.28f else 0f
                1 -> if (winged) 0.58f else 0.27f
                2 -> 0.83f
                3 -> 1.02f
                4 -> 1.24f
                else -> 1.60f
            }
            if (abs(a0) < start) continue
            val nx = sin(a0) * cosLat
            val nz = cos(a0) * cosLat
            val width = stride * (if (row == 5) 0.34f else 0.48f)
            scales.add(CrownScale(
                sample(a0, lat - length), sample(a0 + width, lat),
                sample(a0, lat + length * 0.94f), sample(a0 - width, lat),
                nx, sinLat, nz, row == 0 || row == 3,
            ))
        }
    }
    return scales.toTypedArray()
}

private object CrownPatterns {
    val dragon = crownPattern(true)
    val dino = crownPattern(false)
}

/** 按椭球经纬放置鳞甲。鳞根嵌进头骨，鳞缘随颅骨旋转，不向眼窝延伸。 */
internal fun Canvas.crownScales(ch: PixelCharacter, y: Float, winged: Boolean) {
    val pal = ch.paletteArgb
    val base = pal[1]
    val dark = mix(base, if (winged) OUTLINE_ARGB else pal[8], 0.36f)
    val peak = mix(pal[2], if (winged) SKY_ARGB else pal[9], 0.34f)
    val lift = (if (winged) 1.72f else 1.04f) + ch.form.strength * 0.52f
    val a = Vec3(); val b = Vec3(); val c = Vec3(); val d = Vec3()
    val scales = if (winged) CrownPatterns.dragon else CrownPatterns.dino
    for (scale in scales) {
        if (scale.nx * m20 + scale.ny * m21 + scale.nz * m22 < -0.46f) continue
        scale.a.place(a, y)
        scale.b.place(b, y)
        scale.c.place(c, y)
        scale.d.place(d, y)
        val facet = if (scale.highlight) peak else pal[2]
        scaleFacet(a, b, c, d, scale.nx * lift, scale.ny * lift, scale.nz * lift, dark, base, facet)
    }
    for (s in -1..1 step 2) {
        // 颞侧嵌一列短棘，和额冠、翼角共色。
        for (i in 0..2) {
            val x = s * (33.4f + i * 0.64f)
            val yy = y - 10f + i * 7.2f
            val z = -8f - i * 2.5f
            val extent = if (winged) 14f - i * 2.2f else 8f - i * 1.4f
            val px = x + s * extent
            val py = yy - extent * (if (winged) 0.86f else 0.36f)
            val color = if (winged) pal[2] else pal[7]
            featherBlade(x, yy, z, px, py, z - 8f, 4.1f, color, peak)
            line(x, yy, z + 0.8f, px, py, z - 8f, 1.16f, 0.18f, base, color)
        }
    }
}

internal fun Canvas.reptileMuzzle(p: StackPose, ch: PixelCharacter, x: Float, y: Float, z: Float) {
    val ink = ch.paletteArgb[10]
    val bright = mix(ch.paletteArgb[2], CREAM_ARGB, 0.52f)
    val col = mix(ch.paletteArgb[1], ch.paletteArgb[4], 0.4f)
    val smile = if (ch.id == "dino") 9f else 7.5f
    val gape = p.surprisedMouth || p.mood == "roar"
    if (gape) {
        breath(p, x, y, z, -0.52f, 0.28f, 1f, bias = 4f)
        solidOval(x, y, z, 6.3f, 4.9f, 1.4f, SculptCanvas.DARK_MOUTH_ARGB, flat = true)
        solidOval(x, y + 2.4f, z + 1f, 4f, 1.9f, 0.7f, SculptCanvas.TONGUE_ARGB)
    }
    for (s in -1..1 step 2) {
        val nostril = x + s * 5.2f
        solidOval(nostril, y - 6.5f, z - 1.85f, 2.85f, 3.05f, 1.85f, col)
        solidOval(nostril, y - 6.3f, z - 0.38f, 1.42f, 1.75f, 0.54f, ink, flat = true)
        line(nostril - 1.4f, y - 8.6f, z - 0.7f, nostril + 0.6f, y - 9f, z - 0.95f,
            0.55f, 0.23f, bright, flat = true)
        if (!gape) {
            line(x, y - 0.5f, z, x + s * 3f, y + 0.8f, z, 0.88f, 1.04f, ink, flat = true)
            line(x + s * 3f, y + 0.8f, z, x + s * smile, y - 1.3f, z - 1.3f,
                1.04f, 0.43f, ink, flat = true)
        }
        val tx = x + s * (if (gape) 3.8f else 6.3f)
        val ty = y - if (gape) 2.6f else 0.12f
        val tz = z + if (gape) 1.9f else 0.12f
        line(tx, ty, tz, tx - s * 0.4f, ty + 2.65f, tz - 0.16f, 1.02f, 0.16f, WHITE_ARGB, CREAM_ARGB)
        for (i in 0..2) {
            val u = 10.5f + i * 1.8f
            val v = -3f + (i % 2) * 1.8f
            val depth = 26f + 10.6f * sqrt(1f - u * u / 361f - v * v / 121f)
            sph(x + s * u, y + v - 3f, depth, 0.59f, bright, flat = true)
        }
    }
}

/** 沿指节排布成三指。趾甲根部接到掌面，末端向下收尖。 */
internal fun Canvas.reptileClaws(x: Float, y: Float, z: Float, color: Int, foot: Boolean) {
    for (i in -1..1) {
        val px = x + i * if (foot) 5.1f else 3.84f
        val py = y + 1.45f + if (foot) abs(i) * 0.48f else -abs(i) * 0.74f
        val pz = z + (if (foot) 7.8f else 6.2f) - abs(i) * 1.04f
        sph(px, py, pz, if (foot) 3.52f else 2.75f, color)
        line(px, py + 0.5f, pz + 2.6f, px + i * 0.68f, py + 3.18f, pz + 4.2f,
            if (foot) 1.64f else 1.28f, 0.18f, mix(CREAM_ARGB, GOLD_ARGB, 0.38f), WHITE_ARGB)
    }
}

internal fun Canvas.droidCasing(ch: PixelCharacter, y: Float) {
    val shell = ch.paletteArgb[3]
    val rim = ch.paletteArgb[6]
    val steel = mix(shell, SKY_ARGB, 0.32f)
    val light = MINT_ARGB
    val backZ = -26f
    polished {
        // 后枕检修口下缘压住排线，侧面的圆形耳罩各自包含一个嵌套镜组。
        bevel.draw(this, 0f, y, backZ + 0.8f, 19f, 12f, 2.3f, rim, bevel = 1.8f)
        relief(Relief.VENT, 0f, y, backZ - 1.5f, 15.7f, 8.45f, 2.5f, steel, light, 2)
        relief(Relief.PORT, 0f, y + 16.8f, backZ + 5f,
            10f, 3.6f, 3.5f, steel, light, 2)
        for (s in -1..1 step 2) {
            val rx = s * 47.2f
            val ry = y + 2f
            relief(Relief.COIL, rx, ry, 0f, 8.6f, 8.6f, 3.9f, steel, light, s)
            val x = s * 35.3f
            val z = 19f
            for (row in -1..1 step 2) {
                val py = y + 1.8f + row * 12f
                rivet(x, py, z, 1.62f, steel)
                line(x, py + row * 2f, z - 1f, x - s * 4f, py + row * 8f, z - 1f,
                    0.66f, 0.45f, rim, flat = true)
            }
            line(x + s * 1.18f, ry - 4.2f, z + 0.46f, x + s * 1.18f, ry + 4.2f, z + 0.46f,
                1.15f, 1.15f, rim)
            line(x + s * 1.18f, ry - 3.4f, z + 1.16f, x + s * 1.18f, ry + 3.4f, z + 1.16f,
                0.57f, 0.57f, light, flat = true)
        }
    }
}

internal fun Canvas.droidChest(ch: PixelCharacter, by: Float, bunny: Boolean) {
    val shell = ch.paletteArgb[3]
    val alloy = mix(shell, SKY_ARGB, 0.25f)
    val rim = mix(SCREEN_BG_ARGB, shell, 0.19f)
    val y = by + 29f
    polished {
        if (bunny) {
            relief(Relief.PORT, 0f, y - 3f, -28.8f, 9f, 5.5f, 3f, shell, MINT_ARGB, 2)
            relief(Relief.BADGE, 0f, y - 8f, 21.6f, 7.8f, 8f, 2.6f, ch.paletteArgb[1], MINT_ARGB)
            for (s in -1..1 step 2) {
                val purple = ch.paletteArgb[1]
                line(s * 16f, by + 17f, -22f, s * 17f, by + 9f, 4f, 3.5f, 4.8f, purple)
                line(s * 17f, by + 9f, 4f, s * 12f, by + 15f, 17f, 4.8f, 3.6f, purple)
                line(s * 12f, by + 15f, 17f, s * 3f, by + 18f, 22f, 3.6f, 2.8f, purple)
                line(s * 12f, by + 13f, 19.7f, s * 3f, by + 16f, 23f, 0.86f, 0.68f, MINT_ARGB)
            }
        } else {
            relief(Relief.COIL, 0f, y, -20.5f, 12f, 12f, 2.5f, alloy, MINT_ARGB, 2)
            bevel.draw(this, 0f, y + 2.5f, 21f, 17f, 8.3f, 2.4f, alloy, bevel = 1.7f)
            bevel.draw(this, 0f, y + 2.5f, 22.2f, 15.6f, 7f, 1.7f, SCREEN_BG_ARGB)
        }
        for (s in -1..1 step 2) {
            val x = s * (if (bunny) 14f else 19f)
            line(x, y + 8f, 13f, x * 0.57f, y + 15f, 15f, 1.42f, 0.89f, rim)
            line(x, y + 7.7f, 14f, x * 0.57f, y + 14.2f, 16.8f, 0.76f, 0.48f, alloy)
            rivet(x * 0.6f, y + 14.3f, 17.3f, 1.1f, alloy)
        }
    }
}

/** 角根、受力棱、背棱和尖端构成闭合楔体。转至正侧面仍保留完整的厚度。 */
internal fun Canvas.spur(x: Float, y: Float, z: Float, tx: Float, ty: Float, tz: Float,
                         width: Float, root: Int, tip: Int) {
    val mx = x * 0.53f + tx * 0.47f
    val my = y * 0.53f + ty * 0.47f
    val mz = z * 0.53f + tz * 0.47f
    val shade = mix(root, OUTLINE_ARGB, 0.25f)
    val high = mix(tip, WHITE_ARGB, 0.47f)
    val warm = mix(root, tip, 0.67f)
    // 延伸至后脑的棘背绕 x 轴翻转，横截面必须与棘的轴线垂直。
    val norm = hypot(ty - y, tz - z).coerceAtLeast(0.001f)
    val ny = (tz - z) / norm
    val nz = (y - ty) / norm
    for (s in -1..1 step 2) {
        val a = width * s
        val edge = if (s < 0) warm else root
        for (f in -1..1 step 2) {
            val d = width * f
            val glint = if (f > 0) high else warm
            quad(x + a, y, z, shade, x, y + d * ny * 0.8f, z + d * nz * 0.8f, root,
                mx, my + d * ny * 0.56f, mz + d * nz * 0.56f, glint, mx + a * 0.76f, my, mz, edge)
            tri(mx, my + d * ny * 0.56f, mz + d * nz * 0.56f, glint, mx + a * 0.76f, my, mz, edge, tx, ty, tz, tip)
        }
    }
}

/** 沿两条翼指间建立弧面。膜根接腕点，向翼缘渐薄，并在指间收出弧缺。 */
internal fun Canvas.wingPanel(
    x: Float, y: Float, z: Float,
    ax: Float, ay: Float, az: Float, bx: Float, by: Float, bz: Float,
    root: Int, vein: Int, membrane: Int,
) {
    val light = mix(membrane, WHITE_ARGB, 0.36f)
    val dark = mix(root, OUTLINE_ARGB, 0.28f)
    var u = ax
    var v = ay
    var w = az
    var mx = (ax + x) * 0.5f
    var my = (ay + y) * 0.5f
    var mz = (az + z) * 0.5f
    for (i in 1..6) {
        val t = i / 6f
        val bell = t * (1f - t) * 4f
        val r = 1f - bell * 0.18f
        val a = x + (ax - x + (bx - ax) * t) * r
        val b = y + (ay - y + (by - ay) * t) * r
        val d = z + (az - z + (bz - az) * t) * r
        val hx = (a + x) * 0.5f
        val hy = (b + y) * 0.5f
        val hz = (d + z) * 0.5f - bell * 2.6f
        tri(x, y, z, root, mx, my, mz, membrane, hx, hy, hz, membrane)
        quad(mx, my, mz, membrane, hx, hy, hz, membrane, a, b, d, light, u, v, w, light)
        line(u, v, w, a, b, d, 0.79f, 0.79f, vein)
        if (i % 2 == 0 && i < 6) {
            line(x, y, z, hx, hy, hz, 0.93f, 0.61f, dark, vein)
            line(hx, hy, hz, a, b, d, 0.61f, 0.22f, vein, light)
        }
        u = a; v = b; w = d
        mx = hx; my = hy; mz = hz
    }
}

/** 胸骨、腹甲和外壳用独立截面控制体积，腹甲沿前半截面收至侧腹。 */
internal fun Canvas.dollTorso(ch: PixelCharacter, y: Float, model: FigurineDynamics) {
    val robot = model == FigurineDynamics.ROBOT
    val winged = model == FigurineDynamics.DRAGON
    val width = if (robot) 25f else if (winged) 28f else 31f
    val depth = if (robot) 20f else if (winged) 22f else 24f
    val pal = ch.paletteArgb
    val gasket = if (robot) pal[6] else pal[4]
    val plate = if (robot) pal[1] else pal[9]
    val edge = mix(plate, gasket, if (robot) 0.61f else 0.44f)
    val high = mix(plate, WHITE_ARGB, 0.49f)
    val color = pal[1]
    var w = 0f
    var h = y - 6f
    var d = 0f
    var skin = gasket
    var front = edge
    fun section(dy: Float, rw: Float, rd: Float, body: Int, bib: Int) {
        val ww = width * rw; val dd = depth * rd
        val yy = y + dy
        for (i in 0 until 32) {
            val j = (i + 1) % 32
            val a = torsoX[i]; val b = torsoZ[i]
            val u = torsoX[j]; val v = torsoZ[j]
            val belly = !robot && b + v > 1.46f
            val ca = if (belly) front else skin
            val cb = if (belly) bib else body
            quad(a * w, h, b * d, ca, u * w, h, v * d, ca,
                u * ww, yy, v * dd, cb, a * ww, yy, b * dd, cb)
        }
        w = ww; h = yy; d = dd; skin = body; front = bib
    }
    if (robot) {
        section(5f, 0.49f, 0.52f, gasket, plate)
        section(9f, 0.58f, 0.59f, pal[2], plate)
        section(11f, 0.62f, 0.63f, gasket, plate)
        section(14f, 0.94f, 0.88f, pal[3], plate)
        section(17f, 1.08f, 0.97f, pal[2], plate)
        section(23f, 1.07f, 1f, edge, plate)
        section(24f, 1.04f, 1f, gasket, plate)
        section(26f, 1.03f, 1.09f, pal[2], plate)
        section(39f, 0.91f, 0.98f, pal[1], plate)
        section(43f, 0.8f, 0.83f, pal[2], plate)
        section(45f, 0.74f, 0.76f, gasket, plate)
        section(48f, 0.68f, 0.71f, pal[1], plate)
        section(50f, 0f, 0f, gasket, plate)
    } else {
        section(5f, 0.48f, 0.61f, gasket, edge)
        section(11f, 0.64f, 0.72f, color, plate)
        for (i in 0..4) {
            val arch = 1f - (i - 2f) * (i - 2f) * 0.058f
            val y0 = 15f + 7.5f * i
            section(y0, arch, arch + 0.04f, color, edge)
            section(y0 + 1.6f, arch + 0.01f, arch + 0.095f, pal[1], high)
            section(y0 + 4.7f, arch - i * 0.027f + 0.048f, arch + 0.065f, color, plate)
        }
        section(53f, 0.5f, 0.56f, gasket, edge)
        section(55f, 0f, 0f, gasket, edge)
    }
}

private val torsoX = FloatArray(32) { sin(it * PI / 16.0).toFloat() }
private val torsoZ = FloatArray(32) { cos(it * PI / 16.0).toFloat() }

/** 合页靠近机身后沿，键盘朝上，窄副屏朝外。各面共用伙伴深度缓冲。 */
internal fun Canvas.notebook(y: Float, trim: Int) {
    val shell = mix(trim, SCREEN_BG_ARGB, 0.62f)
    val silver = mix(shell, WHITE_ARGB, 0.57f)
    polished {
        bevel.draw(this, 0f, y + 45f, 29f, 26.5f, 1.76f, 11f, shell, bevel = 1.46f)
        bevel.draw(this, 0f, y + 43.4f, 29f, 25.6f, 0.54f, 10.2f, silver, bevel = 0.4f)
        for (s in -1..1 step 2) {
            line(s * 13f, y + 43.1f, 38f, s * 22.8f, y + 43.1f, 38f, 1.45f, 1.45f, silver)
        }
        bevel.draw(this, 0f, y + 33.6f, 38f, 24.4f, 10.3f, 1.45f, shell, bevel = 1.2f)
        bevel.draw(this, 0f, y + 33f, 39.4f, 19.6f, 6.4f, 0.4f, SCREEN_BG_ARGB, bevel = 0.3f)
        for (i in 0..1) {
            val row = y + 31.2f + i * 3.7f
            line(-14.5f, row, 39.9f, 12f - 6.2f * i, row, 39.9f, 0.68f, 0.68f,
                if (i == 0) MINT_ARGB else GOLD_ARGB, flat = true)
        }
        for (i in -4..4) for (j in 0..1) {
            bevel.draw(this, i * 4.8f, y + 42.5f, 28f + 4.1f * j,
                1.9f, 0.57f, 1.5f, SCREEN_BG_ARGB, bevel = 0.41f)
        }
    }
}
