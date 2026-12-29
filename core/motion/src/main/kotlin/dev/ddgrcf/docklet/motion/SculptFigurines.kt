package dev.ddgrcf.docklet.motion

import dev.ddgrcf.docklet.motion.FigurineDynamics.*
import dev.ddgrcf.docklet.motion.SculptCanvas.Canvas
import dev.ddgrcf.docklet.motion.SculptCanvas.DARK_MOUTH_ARGB
import dev.ddgrcf.docklet.motion.SculptCanvas.GOLD_ARGB
import dev.ddgrcf.docklet.motion.SculptCanvas.HEART_ARGB
import dev.ddgrcf.docklet.motion.SculptCanvas.MINT_ARGB
import dev.ddgrcf.docklet.motion.SculptCanvas.OUTLINE_ARGB
import dev.ddgrcf.docklet.motion.SculptCanvas.SCREEN_BG_ARGB
import dev.ddgrcf.docklet.motion.SculptCanvas.SKY_ARGB
import dev.ddgrcf.docklet.motion.SculptCanvas.WHITE_ARGB
import dev.ddgrcf.docklet.motion.SculptCanvas.YELLOW_ARGB
import dev.ddgrcf.docklet.motion.SculptCanvas.mix
import kotlin.math.*

/** 人偶和四足宠物共享颅面表皮与耳根，躯干和步态由各自的骨架解算。 */
internal object SculptFigurines {
    private const val SIDES = 32
    private val radialX = FloatArray(SIDES) { cos(it * 2.0 * PI / SIDES).toFloat() }
    private val radialY = FloatArray(SIDES) { sin(it * 2.0 * PI / SIDES).toFloat() }

    // 壳、密封圈和显示面首尾相接。显示面以头部坐标 (0, 2) 为中心，向外弯曲。
    private fun Canvas.robotHead(y: Float, shell: Int, rim: Int) {
        var width = 0f
        var height = 0f
        var center = y
        var depth = -28f
        fun ring(w: Float, h: Float, cy: Float, z: Float, color: Int) {
            for (i in 0 until SIDES) {
                val j = (i + 1) % SIDES
                quad(width * radialX[i], center + height * radialY[i], depth, color,
                    width * radialX[j], center + height * radialY[j], depth, color,
                    w * radialX[j], cy + h * radialY[j], z, color,
                    w * radialX[i], cy + h * radialY[i], z, color)
            }
            width = w
            height = h
            center = cy
            depth = z
        }
        ring(17f, 14f, y, -25f, shell)
        ring(30f, 25f, y, -18f, shell)
        ring(38f, 31.5f, y, -9f, shell)
        ring(41f, 34f, y, 2f, shell)
        ring(39f, 32f, y, 13f, shell)
        ring(38.2f, 31.3f, y, 15f, rim)
        ring(37.8f, 30.9f, y, 15.9f, shell)
        ring(35f, 25f, y + 2f, 23f, shell)
        ring(34f, 24f, y + 2f, 26f, rim)
        ring(32f, 22f, y + 2f, 29f, rim)
        for (i in 5 downTo 0) {
            val r = i / 6f
            ring(32f * r, 22f * r, y + 2f, DollPortrait.screenDepth(32f * r, 0f), SCREEN_BG_ARGB)
        }
    }

    fun draw(c: Canvas, ch: PixelCharacter, pose: StackPose, model: FigurineDynamics) {
        val form = ch.form
        val pal = ch.paletteArgb
        val body = pal[1]
        val bodyHi = pal[2]
        val headMain = pal[3]
        val headBack = pal[4]
        val visor = pal[6]
        val stripe = pal[8]
        val belly = pal[9]
        val t = pose.animSec
        val isRobot = model == ROBOT
        val isBunny = model == BUNNY
        val furry = !isRobot

        c.limb.prepare(ch, pose, model.ordinal, c.headRig)
        c.limb.data[33] = pose.wristL
        c.limb.data[34] = pose.wristR
        c.limb.keyboard(model, pose.keyboard)
        NativeRig.solve(12, c.limb.data)
        val by = c.limb.data[0]
        val headY = c.limb.data[1]
        val neck = c.limb.data[2]
        // 1. 专属尾巴（自然S曲线与动态摆动）
        when (model) {
            PANDA -> c.solidOval(0f, 39f + by, -21f, 8.5f, 8.5f, 7f, belly)
            CAPYBARA -> Unit
            TIGER, CAT, DOG, FOX -> SculptFur.wag(c, ch, model, pose, by)
            LION -> SculptFur.lionTail(c, ch, pose, by)
            BUNNY -> {
                // 太空小背包 + 圆茸茸尾巴
                c.bevel.draw(c, 0f, 26f + by, -20f, 18f, 16f, 9f, headBack, bevel = 5f)
                for (sd in -1..1 step 2) {
                    c.bevel.draw(c, sd * 13f, 28f + by, -28f, 5f, 12f, 5f, bodyHi)
                    c.line(sd * 13f, 22f + by, -33f, sd * 13f, 33f + by, -33f, 1.7f, 1.7f, MINT_ARGB, flat = true)
                }
                c.satin {
                    solidOval(0f, 43f + by, -24f, 10f, 11f, 10f, WHITE_ARGB)
                    for (i in 0..7) {
                        val u = radialX[i * 4]
                        val v = radialY[i * 4]
                        furLock(u * 5f, 43f + by + v * 5f, -31f, u * 11f, 43f + by + v * 12f, -29f,
                            u, v, -1f, 2.7f, belly, WHITE_ARGB, i)
                    }
                }
            }
            ROBOT -> Unit
            NINE_TAIL_FOX -> error("此骨架应使用独立绘制器 $model")
        }

        // 2. 身体差异化轮廓 + 专属胸饰/领巾/铃铛/声波屏
        when {
            isRobot -> {
                // 倒梯形精致机甲躯干 + 发光声波胸屏
                c.polished { droidTorso(ch, by) }
                c.droidChest(ch, by, bunny = false)
                // 待机时低幅巡航，输入和伸手接物时放大胸屏脉冲。
                val pulse = maxOf(pose.focus, pose.excitement, pose.reach, abs(pose.depth))
                for (b in -2..2) {
                    val h = 1.8f + abs(sin(t * 6.5f + b * 1.1f)) * (2f + pulse * 5f)
                    val col = when {
                        b == 0 -> MINT_ARGB
                        abs(b) == 1 -> SKY_ARGB
                        else -> HEART_ARGB
                    }
                    c.line(b * 5.6f, 31.5f + by - h * 0.82f, 24.5f, b * 5.6f, 31.5f + by + h * 0.82f, 24.5f, 1.54f, 1.54f, col, flat = true)
                }
                for (sd in -1..1 step 2) c.dollLeg(sd, ch, model)
            }
            else -> {
                c.satin {
                    mammalBody(ch, model, pose, by)
                    for (sd in -1..1 step 2) dollLeg(sd, ch, model)
                }
                if (isBunny) c.droidChest(ch, by, bunny = true)
                // 颈饰随胸廓和尾端的惯性摆动。
                when (model) {
                    CAT -> {
                        // 铃铛绕领圈悬点摆动，装饰线和高光随铃铛一起移动。
                        val swing = -pose.figurineTrail * 1.24f
                        val x = 5f * sin(swing)
                        val y = 10f + by + 5f * cos(swing)
                        c.line(-18f, 10f + by, 16f, 18f, 10f + by, 16f, 3.2f, 3.2f, HEART_ARGB)
                        c.sph(x, y, 21f, 5.2f, GOLD_ARGB)
                        c.line(x - 4.6f, y, 24f, x + 4.6f, y, 24f, 0.9f, 0.9f, YELLOW_ARGB, zBias = 2f)
                        c.sph(x, y + 2.2f, 25.8f, 1.15f, DARK_MOUTH_ARGB, flat = true)
                        c.line(x, y + 2f, 26f, x, y + 5f, 24f, 0.6f, 0.5f, DARK_MOUTH_ARGB, flat = true)
                        c.sph(x - 1.5f, y - 1.5f, 24.5f, 1.6f, WHITE_ARGB, flat = true)
                    }
                    DOG -> {
                        val tip = -pose.figurineTrail * 12f
                        for (s in -1..1 step 2) {
                            c.tri(s * 21f, 10f + by, 17f, HEART_ARGB, 0f, 10f + by, 25f, 0xFFFF9682.toInt(),
                                tip, 30f + by, 28f, 0xFFAD2448.toInt())
                            c.line(s * 15f, 13f + by, 20f, tip * 0.85f, 27f + by, 28f,
                                0.65f, 0.55f, YELLOW_ARGB, flat = true)
                        }
                        c.sph(0f, 15f + by, 26f, 3.8f, GOLD_ARGB)
                    }
                    FOX -> {
                        c.jewel(0f, 13f + by, 26f, 4.8f, 5f, GOLD_ARGB)
                        c.line(-18f, 10f + by, 17f, 18f, 10f + by, 17f, 3.6f, 3.6f, 0xFFD94A4A.toInt())
                        for (s in -1..1 step 2) {
                            val x = s * 9f - pose.figurineTrail * 9f
                            val y = 26f + by + s * pose.figurineBank * 2f
                            c.featherBlade(0f, 12f + by, 21f, x, y, 23f, 3.8f, 0xFFD94A4A.toInt(), GOLD_ARGB)
                        }
                    }
                    else -> Unit
                }
            }
        }

        c.at(c.limb.data[6] * 0.65f, c.limb.data[4], 0f, neck, c.limb.data[3], pose.headNod) {
            head(c, ch, pose, model, headY, false)
            if (form.maturity > 0f) {
                val k = form.crest
                for (s in -1..1 step 2) {
                    if (isRobot || isBunny) {
                        val y = headY - 4f
                        val x = s * (if (isRobot) 42f else 36f)
                        c.featherBlade(x, y, 4f, x + s * 17f * form.reach, y - 22f * form.reach, 2f,
                            6f * form.strength, visor, MINT_ARGB)
                        if (k > 0f) c.jewel(x, headY + 2f, 15f, 4f * k, 8f * k, MINT_ARGB)
                    } else if (k > 0f) {
                        val count = if (model == LION) 3 else 2
                        for (i in 0 until count) {
                            val y = headY + 7f + i * 6f
                            val length = k * (17f + form.softness * 8f - i * 3f)
                            c.featherBlade(s * 31f, y, 12f, s * (31f + length), y + (i - 1) * k * 9f,
                                10f, k * (5f + form.strength), body, belly)
                        }
                    }
                }
                if (k > 0f && furry) {
                    c.jewel(0f, headY - 18f, 32f, 4.8f * k, 7f * k, GOLD_ARGB)
                    c.jewel(0f, headY - 18f, 33.4f, 3f * k, 4.6f * k, if (form.bond > 0.5f) HEART_ARGB else SKY_ARGB)
                }
            }
        }
        for (sd in -1..1 step 2) {
            val sleeve = when (model) {
                ROBOT -> visor
                PANDA, FOX -> stripe
                BUNNY -> headMain
                else -> bodyHi
            }
            c.dollArm(ch, model, sd, sleeve)
        }
        if (pose.keyboard > 0f) c.notebook(by, headBack, pose.keyboard)
    }

    fun head(c: Canvas, ch: PixelCharacter, pose: StackPose, model: FigurineDynamics, headY: Float, pet: Boolean) {
        val form = ch.form
        val pal = ch.paletteArgb
        val headMain = pal[3]
        val visor = pal[6]
        val stripe = pal[8]
        if (model == LION) SculptFur.mane(c, ch, pose, headY)
        val surface = DollPortrait(c, model, headY, pet)
        when (model) {
            ROBOT -> {
                c.polished { robotHead(headY, headMain, visor) }
                for (s in -1..1 step 2) for (i in 0..2) {
                    val x = s * (10f + i * 3.6f)
                    c.line(x, headY - 26f, 22f, x + s, headY - 23f, 23f, 0.9f, 0.9f, visor)
                }
                surface.spot(-19f, headY - 11f, 1.5f, 1.5f, WHITE_ARGB)
                surface.spot(-14.5f, headY - 12.5f, 1f, 1f, WHITE_ARGB)
                for (sd in -1..1 step 2) {
                    c.solidOval(sd * 42f, headY + 2f, 0f, 6.2f, 14.5f, 14f, visor)
                    c.sph(sd * 46.5f, headY + 2f, 4f, 4.2f, MINT_ARGB, flat = true)
                }
                c.droidCasing(ch, headY)
                for (sd in -1..1 step 2) c.dollAntenna(sd, visor)
            }
            else -> c.satin {
                mammalHead(ch, model, headY)
                if (model != PANDA && model != CAPYBARA) SculptFur.ruff(this, ch, model, pose, headY)
            }
        }
        if (model == PANDA || model == CAPYBARA || model == TIGER || model == LION) {
            val radius = when (model) {
                PANDA -> 13.5f
                CAPYBARA -> 8.7f
                TIGER -> 11.8f
                else -> 11.6f
            } + form.softness * 1.2f
            for (s in -1..1 step 2) c.earBowl(ch, model, s, radius)
        }
        when (model) {
            PANDA, CAPYBARA -> if (pose.mood == "bamboo" || pose.mood == "yuzu")
                c.snack(pose, pal, model == PANDA, headY)
            TIGER -> {
                // 额纹贴着眉弓向耳根后弯。
                for (k in 0..2) {
                    val y = headY - 22f + k * 6f
                    val z = 25.5f + 4.2f * k
                    for (sd in -1..1 step 2) {
                        c.line(0f, y, z, sd * (if (k == 1) 7f else 10f), y - 0.4f, z - 1.8f, 1.7f, 1.1f, stripe, flat = true)
                    }
                }
                c.line(0f, headY - 22f, 25.5f, 0f, headY - 10f, 33.8f, 1.8f, 1.5f, stripe, flat = true)
            }
            LION -> SculptFur.forelock(c, ch, pose, headY)
            CAT, FOX, BUNNY -> {
                SculptFur.ears(c, ch, model, pose, headY)
                if (model == CAT) for (k in -1..1) {
                    c.tri(k * 10f - 3f, headY - 24f, 25f, stripe, k * 10f + 3f, headY - 24f, 25f, stripe,
                        k * 6f, headY - 10f - abs(k) * 3f, 33f, stripe, flat = true)
                }
            }
            DOG -> SculptFur.dogEars(c, ch)
            else -> Unit
        }
        if (model != ROBOT && model != PANDA && model != CAPYBARA && (!pet || model == DOG))
            SculptFur.brows(c, ch, model, pose, headY)
        surface.expression(ch, pose)
    }

    private fun Canvas.snack(p: StackPose, colors: IntArray, panda: Boolean, headY: Float) {
        val time = p.elapsedSec.coerceIn(0f, 2.2f)
        val pulse = sin(time * (PI.toFloat() / 2.2f)).coerceAtLeast(0f)
        val amount = (pulse * 2.6f).coerceAtMost(1f)
        if (amount < 0.01f) return
        if (panda) {
            val y = headY + 18f + sin(time * 12f) * 1.5f
            val green = colors[7]
            val x = 40f * amount
            line(-x, y + x * 0.44f, 46f, x * 0.35f, y - x * 0.154f, 46f, 2.3f, 1.9f, 0xFF357947.toInt(), green)
            for (i in 1..3) {
                val k = x * 0.28f * i
                line(-k - 0.9f, y + k * 0.44f - 1.9f, 47.6f, -k + 0.9f, y + k * 0.44f + 1.9f, 47.6f,
                    0.64f, 0.7f, 0xFFB8DD75.toInt())
            }
            for (s in -1..1 step 2) {
                val h = y + x * 0.37f
                val leaf = 16f * amount
                tri(-x * 0.84f, h, 46f, green, -x, h + 5f * s, 51f, 0xFFAACF58.toInt(),
                    -x - leaf * 0.62f, h + leaf * s, 48f, green)
                tri(-x * 0.84f, h, 46f, green, -x - leaf * 0.62f, h + leaf * s, 48f, green,
                    -x * 0.78f, h + 10f * s, 47f, 0xFF2D7F40.toInt())
            }
        } else {
            val x = 4.8f * sin(time * 4.7f)
            val y = headY - 33f - 8f * amount
            solidOval(x, y, 2f, 11f * amount, 9.3f * amount, 10f * amount, colors[7])
            line(x, y - 7f * amount, 2f, x + 2f, y - 11f * amount, 2f, 1.2f, 0.7f, colors[8])
            foldedLeaf(x, y - 9f * amount, -0.47f, 12f * amount, 0xFF72AC44.toInt())
        }
    }
}
