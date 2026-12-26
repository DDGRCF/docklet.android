package dev.ddgrcf.sidekick.motion

import dev.ddgrcf.sidekick.motion.FigurineDynamics.*
import dev.ddgrcf.sidekick.motion.SculptCanvas.Canvas
import dev.ddgrcf.sidekick.motion.SculptCanvas.DARK_MOUTH_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.GOLD_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.HEART_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.MINT_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.OUTLINE_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.SCREEN_BG_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.SKY_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.WHITE_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.YELLOW_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.mix
import kotlin.math.*

/** 九种玩偶共享四肢解算和表情，毛皮、鳞片和机壳各自塑形。 */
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
        val accent = pal[7]
        val stripe = pal[8]
        val belly = pal[9]
        val t = pose.animSec
        val isRobot = model == ROBOT
        val isBunny = model == BUNNY
        val furry = !isRobot && model != DINO && model != DRAGON
        val lag = pose.earLag * 12f

        // 站立时只让头颈随呼吸起伏。髋部跟随支撑腿受力，兔子腾空后再收腿。
        val gaitTilt = when (model) {
            DINO -> sin(t * 1.4f) * 0.05f
            DRAGON -> sin(t * 1.8f) * 0.06f
            ROBOT -> 0f
            else -> pose.resting(sin(t * (1f + ch.style.energy * 1.6f)) *
                (0.035f + ch.style.curiosity * 0.055f), if (model == CAT) 0.10f else 0f)
        }
        val crouch = max(pose.compress, if (model == CAT) pose.rest else 0f)
        val by = when (model) {
            DRAGON -> (sin(t * 3.6f) * 5.8f * pose.motionScale - 4f) * 0.55f
            DINO -> -abs(pose.stride) * 4.5f
            BUNNY -> -pose.airborne * 6f + crouch * 5f
            else -> crouch * 4f - abs(pose.stepLift) * (1.4f + ch.style.energy * 2f)
        }
        val pawL = pose.pawL * 4.8f
        val pawR = pose.pawR * 4.8f
        val pawIn = pose.pawIn * 4.2f

        // 1. 专属尾巴（自然S曲线与动态摆动）
        when (model) {
            DINO -> {
                val sw = sin(t * 2.8f) * 6f
                val my = 42f + by + sw * 0.3f
                val trail = pose.figurineTrail
                tailJoint(-10f, -14f, -24f, -6f, trail * 0.37f) { mx, mz ->
                    c.line(-10f, 34f + by, -14f, mx, my, mz, 15.5f, 10f, body, bellyCol = belly)
                    val x = (mx - 10f) * 0.5f
                    val z = (mz - 14f) * 0.5f + 1f
                    c.spur(x, 29f + by, z, x - 4f, 14f + by, z - 2f, 4.6f, accent, YELLOW_ARGB)
                    tailJoint(mx, mz, -20f, -4f, trail) { tx, tz ->
                        c.line(mx, my, mz, tx, 34f + by + sw, tz, 10f, 3.8f, body, bellyCol = belly)
                        c.spur(mx - 2f, 35f + by, mz, mx - 6f, 21f + by, mz - 2f, 4.4f, accent, YELLOW_ARGB)
                        c.spur((mx + tx) * 0.5f, my - 5f, (mz + tz) * 0.5f,
                            (mx + tx) * 0.5f - 4f, my - 15f, (mz + tz) * 0.5f, 3.28f, accent, YELLOW_ARGB)
                    }
                }
            }
            DRAGON -> {
                val sw = sin(t * 3.8f) * 7f
                val trail = pose.figurineTrail
                tailJoint(-8f, -14f, -30f, -8f, trail * 0.5f) { mx, mz ->
                    c.line(-8f, 34f + by, -14f, mx, 30f + by, mz, 10.5f, 5.5f, body, bellyCol = belly)
                    tailJoint(mx, mz, -16f, -2f, trail) { tx, tz ->
                        c.line(mx, 30f + by, mz, tx, 12f + by + sw, tz, 5.5f, 3.0f, body)
                        c.spur(tx + 2f, 14f + by + sw, tz, tx - 10f, -2f + by + sw, tz, 6.44f, accent, YELLOW_ARGB)
                        c.spur(tx + 2f, 14f + by + sw, tz, tx + 6f, 3f + by + sw, tz + 2f, 3.64f, accent, bodyHi)
                    }
                }
            }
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
        val breath = sin(t * (1.6f + ch.style.energy)) * (0.48f + ch.style.energy * 0.6f)
        val headY = -20f + by + breath + pose.focus * 3.8f - pose.excitement * 2.5f
        when {
            isRobot -> {
                // 倒梯形精致机甲躯干 + 发光声波胸屏
                c.polished { dollTorso(ch, by, model) }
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
                for (sd in -1..1 step 2) {
                    c.dollLeg(pose, sd, by, visor, model)
                }
            }
            model == DINO -> {
                c.dollTorso(ch, by, model)
                for (sd in -1..1 step 2) {
                    val x = sd * 16f
                    val y = 54f - max(0f, sd * pose.stepLift) * 7f
                    val z = 6f + sd * pose.stride * 8f
                    c.solidOval(x, y, z, 12f, 7.5f, 11f, bodyHi)
                    c.reptileClaws(x, y, z, bodyHi, foot = true)
                    c.anchors.place(c, if (sd < 0) "footL" else "footR", x, y, z)
                }
            }
            model == DRAGON -> {
                c.dollTorso(ch, by, model)
                for (sd in -1..1 step 2) {
                    c.solidOval(sd * 14f, 54f + by, 5f, 10f, 7f, 9.5f, bodyHi)
                    c.reptileClaws(sd * 14f, 54f + by, 5f, bodyHi, foot = true)
                }
            }
            else -> {
                c.satin {
                    mammalBody(ch, model, pose, by)
                    val boot = when (model) {
                        FOX -> stripe
                        DOG, CAT, BUNNY -> ch.pawArgb
                        else -> bodyHi
                    }
                    for (sd in -1..1 step 2) dollLeg(pose, sd, by, boot, model)
                }
                if (isBunny) c.droidChest(ch, by, bunny = true)
                // 精致颈饰：猫金铃铛 / 狗红领巾 / 狐绯红缎带 / 虎肩斑纹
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
                    TIGER -> {
                        for (sd in -1..1 step 2) {
                            c.line(sd * 20f, 22f + by, 14f, sd * 28f, 27f + by, 8f, 2.6f, 1.8f, stripe)
                            c.line(sd * 20f, 33f + by, 14f, sd * 28f, 38f + by, 8f, 2.6f, 1.8f, stripe)
                        }
                    }
                    else -> Unit
                }
            }
        }

        if (model == DRAGON) {
            // 沿肩轴旋转整张翼膜。内翼下压，外翼上扬，腕和翼指在同一坐标系内转动。
            val fl = sin(t * 7.2f) * (8f + 6f * pose.excitement) * pose.motionScale + pose.rest * 12f - 9f * pose.reach
            val bank = pose.figurineBank * 0.22f
            val cs = cos(bank)
            val sn = sin(bank)
            for (sd in -1..1 step 2) {
                val shx = sd * 18f; val shy = 6f + by; val shz = -18f
                fun px(x: Float, y: Float) = shx + x * cs - y * sn
                fun py(x: Float, y: Float) = shy + y * cs + x * sn
                val wx = sd * (28f + 8f * form.strength); val wy = -22f + fl - 14f * form.reach
                val x1 = sd * (44f + 17f * form.reach); val y1 = -10f - 12f * form.reach + fl * 0.8f
                val x2 = sd * (34f + 10f * form.softness); val y2 = 10f + 9f * form.softness + fl * 0.5f
                val x3 = sd * 14f; val y3 = 16f + 10f * form.softness + fl * 0.3f
                val wrx = px(wx, wy); val wry = py(wx, wy); val wrz = -24f
                val tx1 = px(x1, y1); val ty1 = py(x1, y1); val tz1 = -26f
                val tx2 = px(x2, y2); val ty2 = py(x2, y2); val tz2 = -22f
                val tx3 = px(x3, y3); val ty3 = py(x3, y3); val tz3 = -20f
                c.wingPanel(wrx, wry, wrz, tx1, ty1, tz1, tx2, ty2, tz2, bodyHi, accent, YELLOW_ARGB)
                c.wingPanel(wrx, wry, wrz, tx2, ty2, tz2, tx3, ty3, tz3, bodyHi, body, accent)
                c.wingPanel(wrx, wry, wrz, tx3, ty3, tz3, shx, shy, shz, bodyHi, body, belly)
                c.spur(wrx, wry, wrz, wrx + sd * 5.8f, wry - 6.5f, wrz, 3f, accent, WHITE_ARGB)
                c.line(shx, shy, shz, wrx, wry, wrz, 4.4f, 3.0f, bodyHi)
                c.line(wrx, wry, wrz, tx2, ty2, tz2, 1.8f, 0.7f, accent, YELLOW_ARGB)
                c.line(wrx, wry, wrz, tx3, ty3, tz3, 1.6f, 0.65f, bodyHi, accent)
                c.line(wrx, wry, wrz, tx1, ty1, tz1, 3f + form.strength, 1.4f, accent)
                if (form.crest > 0f) {
                    val k = form.crest
                    val x = wx + sd * k * 12f
                    val y = wy - k * 16f
                    c.featherBlade(wrx, wry, wrz, px(x, y), py(x, y), wrz,
                        k * 4.6f, accent, WHITE_ARGB)
                    c.jewel(wrx, wry, wrz + 3f, 4f * k, 6f * k, SKY_ARGB)
                }
            }
        }

        val neck = (pose.neck + if (furry) gaitTilt * 0.65f else 0f).coerceIn(-0.40f, 0.40f)
        c.turnHead(neck)
        if (model == LION) SculptFur.mane(c, ch, pose, headY)
        val surface = DollPortrait(c, model, headY)
        when {
            isRobot -> {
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
                for (sd in -1..1 step 2) c.dollAntenna(pose, sd, headY, visor)
            }
            furry -> c.satin {
                mammalHead(ch, model, headY)
                SculptFur.ruff(this, ch, model, pose, headY)
            }
            else -> {
                c.solidOval(0f, headY, 2f, 39f, if (model == DINO) 35f else 32f, 32f, body)
                c.crownScales(ch, headY, model == DRAGON)
            }
        }

        when (model) {
            DINO -> {
                for (i in -1..1) {
                    c.spur(
                        i * 12f, headY - 27f, -2f,
                        i * 15f + lag * 0.35f, headY - 46f + abs(i) * 5f - (17f - 5f * abs(i)) * form.reach, -4f,
                        width = 7.4f - abs(i) * 1.2f + form.strength * 2.2f,
                        root = accent, tip = YELLOW_ARGB,
                    )
                }
                for (i in 0..3) {
                    val a = 0.38f + i * 0.43f
                    val y = headY - 33f * cos(a)
                    val z = 2f - 29f * sin(a)
                    c.spur(0f, y, z, 0f, y - 12f * cos(a), z - 13f * sin(a), 6.4f - i * 0.67f, accent, YELLOW_ARGB)
                }
                c.solidOval(0f, headY + 14.5f, 26f, 20f, 11.5f, 10.5f, bodyHi)
                for (s in -1..1 step 2) {
                    c.line(s * 8.4f, headY - 10f, 31.4f, s * 16f, headY - 13.8f, 28.6f,
                        1.51f, 2.15f, bodyHi)
                    c.line(s * 16f, headY - 13.8f, 28.6f, s * 23f, headY - 12.6f, 24f,
                        2.15f, 0.62f, bodyHi, body)
                }
            }
            DRAGON -> {
                for (sd in -1..1 step 2) {
                    c.line(sd * 8f, headY - 11f, 31f, sd * 18f, headY - 14f, 27f,
                        1.5f, 2.4f, accent, YELLOW_ARGB)
                    c.line(sd * 18f, headY - 14f, 27f, sd * 27f, headY - 19f, 18f,
                        2.4f, 0.35f, YELLOW_ARGB, accent)
                    val ax = sd * (24f + 7f * form.reach) + lag * 0.6f
                    val ay = headY - 54f - 9f * form.reach
                    val tipX = ax + sd * (10f + form.reach * 5f)
                    val tipY = ay - 14f - form.reach * 4f
                    val radius = 5.4f + form.strength * 2.6f
                    val headX = sd * 16f
                    var px = headX
                    var py = headY - 24f
                    var pz = -3f
                    var prevR = radius
                    for (k in 1..7) {
                        val t0 = k / 7f
                        val hx = headX + (ax - headX) * t0 + sd * sin(t0 * PI.toFloat()) * 1.86f
                        val hy = headY - 24f + (ay - headY + 24f) * t0
                        val hz = -3f - t0 * 3f - sin(t0 * PI.toFloat()) * 2.78f
                        val r = radius * (1f - 0.58f * t0)
                        c.line(px, py, pz, hx, hy, hz, prevR, r, mix(accent, headBack, 0.28f), accent)
                        c.line(px - prevR * 0.32f, py, pz + prevR * 0.93f, hx - r * 0.32f, hy, hz + r * 0.93f,
                            0.52f, 0.38f, YELLOW_ARGB, WHITE_ARGB, flat = true)
                        if (k < 5) c.solidOval(hx, hy, hz, r + 0.46f, 1.3f, r + 0.4f,
                            mix(accent, headBack, 0.31f))
                        px = hx; py = hy; pz = hz; prevR = r
                    }
                    c.line(ax, ay, -6f, tipX, tipY, -4f, 2.5f + form.strength, 1.2f, YELLOW_ARGB)
                    c.line((sd * 16f + ax) * 0.5f, (headY - 24f + ay) * 0.5f, -4f,
                        sd * (33f + 10f * form.reach), headY - 44f - form.reach * 8f, -2f, 2.6f + form.strength, 1.2f, accent)
                    if (form.crest > 0f) {
                        val k = form.crest
                        c.line(ax, ay, -6f, ax - sd * 6f * k, ay - 16f * k, -4f, 3.4f * k, 0.5f * k, accent, WHITE_ARGB)
                        c.jewel(tipX, tipY, -3f, k * (2f + form.study * 3f), k * (4f + form.study * 4f), SKY_ARGB)
                        val curl = sin(t * 3.4f + sd) * 4f
                        c.line(sd * 16f, headY + 14f, 31f, sd * (16f + 18f * k), headY + 14f + curl * k,
                            33f, 1.4f * k, k, YELLOW_ARGB)
                        c.line(sd * (16f + 18f * k), headY + 14f + curl * k, 33f, sd * (16f + 32f * k),
                            headY + 14f - 9f * k, 26f, k, 0.24f * k, YELLOW_ARGB)
                    }
                }
                if (form.crest > 0f) {
                    val k = form.crest
                    for (s in -1..1 step 2) {
                        for (i in 0..2) {
                            val x = s * (9f + i * 5f)
                            val y = headY - 21f - i * 1.4f
                            val z = 28f - 3f * i
                            val size = k * (2.9f + 1.9f * form.train)
                            c.jewel(x, y, z, size, size * 1.46f, if (i == 1) GOLD_ARGB else bodyHi)
                        }
                        val tuft = k * (0.74f + form.bond * 0.74f)
                        for (i in 0..2) {
                            val y = headY - 14f + i * 6f
                            c.featherBlade(s * 31f, y, 4f, s * (33f + (21f - i * 3f) * tuft),
                                y - (21f - i * 4f) * tuft, 1f, 6f * tuft, bodyHi, WHITE_ARGB)
                        }
                        if (form.radiance > 0f) {
                            val size = form.radiance * (3f + form.study * 2f)
                            c.jewel(s * 13f, headY - 37f, 17f, size, size * 1.7f, SKY_ARGB)
                            c.glowSph(s * 13f, headY - 37f, 17f, size * 2.2f, SKY_ARGB)
                        }
                    }
                }
                c.jewel(0f, headY - 16f, 32f, 5.2f, 8.4f, GOLD_ARGB)
                c.jewel(0f, headY - 16f, 33.6f, 3.1f, 5f, SKY_ARGB)
                c.solidOval(0f, headY + 14.5f, 26f, 19f, 11f, 10f, bodyHi)
            }
            TIGER -> {
                for (sd in -1..1 step 2) {
                    c.part = sd.toByte()
                    val pin = max(pose.rest, max(pose.compress, pose.depth))
                    val x = sd * (29f + 3f * pin) + lag * 0.4f + c.headRig.bend(sd, pose) * 0.42f
                    val y = headY - 24f + sd * pose.balanceX * 3f + pin * 5f - c.headRig.lift(sd) * 0.46f
                    val z = -2f - pin * 6f
                    c.earBowl(ch, model, sd, x, y, z, 12.2f + 3f * form.softness)
                    c.anchors.place(c, if (sd < 0) "earL" else "earR", x, y, z + 7.5f)
                    c.part = 0
                }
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
            LION -> {
                for (sd in -1..1 step 2) {
                    c.part = sd.toByte()
                    val x = sd * 27f + c.headRig.bend(sd, pose) * 0.38f
                    val y = headY - 24f - c.headRig.lift(sd) * 0.42f + sd * pose.balanceX * 2f
                    c.earBowl(ch, model, sd, x, y, 8.5f, 10.5f)
                    c.anchors.place(c, if (sd < 0) "earL" else "earR", x, y, 10f)
                    c.part = 0
                }
                SculptFur.forelock(c, ch, pose, headY)
            }
            CAT, FOX, BUNNY -> {
                SculptFur.ears(c, ch, model, pose, headY)
                if (model == CAT) for (k in -1..1) {
                    c.tri(k * 10f - 3f, headY - 24f, 25f, stripe, k * 10f + 3f, headY - 24f, 25f, stripe,
                        k * 6f, headY - 10f - abs(k) * 3f, 33f, stripe, flat = true)
                }
            }
            DOG -> SculptFur.dogEars(c, ch, pose, headY)
            else -> Unit
        }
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
                    val count = if (model == LION || model == DRAGON) 3 else 2
                    for (i in 0 until count) {
                        val y = headY + 7f + i * 6f
                        val length = k * (17f + form.softness * 8f - i * 3f)
                        c.featherBlade(s * 31f, y, 12f, s * (31f + length), y + (i - 1) * k * 9f,
                            10f, k * (5f + form.strength), body, if (furry) belly else accent)
                    }
                }
            }
            if (k > 0f && furry) {
                c.jewel(0f, headY - 18f, 32f, 4.8f * k, 7f * k, GOLD_ARGB)
                c.jewel(0f, headY - 18f, 33.4f, 3f * k, 4.6f * k, if (form.bond > 0.5f) HEART_ARGB else SKY_ARGB)
            }
        }
        if (furry) SculptFur.brows(c, ch, model, pose, headY)

        surface.expression(ch, pose)
        c.turnHead(-neck)
        for (sd in -1..1 step 2) {
            if (isRobot || furry) {
                val sleeve = when (model) { ROBOT -> visor; FOX -> stripe; BUNNY -> headMain; else -> bodyHi }
                c.dollArm(ch, model, pose, sd, by, sleeve)
                continue
            }
            val lift = if (sd < 0) pawL else pawR
            val sx0 = sd * 24f; val sy0 = 18f + by
            val px = sd * (30f - pawIn); val py = 33f + by - lift
            c.anchors.place(c, if (sd < 0) "pawL" else "pawR", px, py, 17f)
            val arm = c.limb.mesh
            val dx = px - sx0
            val dy = py - sy0
            arm.start()
            arm.section(c, sx0 - sd * 8f, sy0 - 8f, 2f, dx, dy, 13f, 0f, 0f, body)
            arm.section(c, sx0 - sd * 3f, sy0 - 1f, 4f, dx, dy, 13f, 9.2f, 9.8f, bodyHi)
            arm.section(c, sx0 + dx * 0.44f + sd * 2.5f, sy0 + dy * 0.43f, 8f, dx, dy, 13f,
                8.92f, 8.48f, body)
            arm.section(c, px - dx * 0.19f, py - dy * 0.19f, 13.8f, dx, dy, 13f,
                7.5f, 7.5f, bodyHi)
            arm.section(c, px, py, 17f, dx, dy, 13f, 7.72f, 7.7f, ch.pawArgb)
            arm.section(c, px + dx * 0.12f, py + dy * 0.17f, 21f, dx, dy, 13f,
                6.84f, 6.35f, bodyHi)
            arm.section(c, px + dx * 0.12f, py + dy * 0.21f, 23f, dx, dy, 13f, 0f, 0f, bodyHi)
            c.reptileClaws(px, py, 17f, ch.pawArgb, foot = false)
        }

        if (pose.laptop) c.notebook(by, headBack)
    }
}
