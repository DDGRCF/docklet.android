package dev.ddgrcf.sidekick.motion

import dev.ddgrcf.sidekick.motion.SculptCanvas.Canvas
import dev.ddgrcf.sidekick.motion.SculptCanvas.GOLD_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.MINT_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.OUTLINE_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.SCREEN_BG_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.SKY_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.WHITE_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.mix
import kotlin.math.*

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
            line(x, y + 7f, 13f, x * 0.57f, y + 12f, 15f, 1.42f, 0.89f, rim)
            line(x, y + 6.7f, 14f, x * 0.57f, y + 11.2f, 16.8f, 0.76f, 0.48f, alloy)
            rivet(x * 0.6f, y + 11.3f, 17.3f, 1.1f, alloy)
        }
    }
}

/** 用连续截面围合机身与胸甲。 */
internal fun Canvas.droidTorso(ch: PixelCharacter, y: Float) {
    val width = 25f
    val depth = 20f
    val pal = ch.paletteArgb
    val gasket = pal[6]
    val plate = pal[1]
    val edge = mix(plate, gasket, 0.61f)
    var w = 0f
    var h = y - 6f
    var d = 0f
    var skin = gasket
    fun section(dy: Float, rw: Float, rd: Float, body: Int) {
        val ww = width * rw; val dd = depth * rd
        val yy = y + dy
        for (i in 0 until 32) {
            val j = (i + 1) % 32
            val a = torsoX[i]; val b = torsoZ[i]
            val u = torsoX[j]; val v = torsoZ[j]
            quad(a * w, h, b * d, skin, u * w, h, v * d, skin,
                u * ww, yy, v * dd, body, a * ww, yy, b * dd, body)
        }
        w = ww; h = yy; d = dd; skin = body
    }
    section(5f, 0.49f, 0.52f, gasket)
    section(9f, 0.58f, 0.59f, pal[2])
    section(11f, 0.62f, 0.63f, gasket)
    section(14f, 0.94f, 0.88f, pal[3])
    section(17f, 1.08f, 0.97f, pal[2])
    section(23f, 1.07f, 1f, edge)
    section(24f, 1.04f, 1f, gasket)
    section(26f, 1.03f, 1.09f, pal[2])
    section(38f, 0.91f, 0.98f, pal[1])
    section(40f, 0.8f, 0.88f, pal[2])
    section(41f, 0.74f, 0.78f, gasket)
    section(43.5f, 0.66f, 0.66f, pal[1])
    section(45f, 0f, 0f, gasket)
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
