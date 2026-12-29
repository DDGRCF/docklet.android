package dev.ddgrcf.docklet.motion

import dev.ddgrcf.docklet.motion.SculptCanvas.Canvas
import dev.ddgrcf.docklet.motion.SculptCanvas.HEART_ARGB
import dev.ddgrcf.docklet.motion.SculptCanvas.MINT_ARGB
import dev.ddgrcf.docklet.motion.SculptCanvas.OUTLINE_ARGB
import dev.ddgrcf.docklet.motion.SculptCanvas.PINK_PAD_ARGB
import dev.ddgrcf.docklet.motion.SculptCanvas.PUPIL_DARK_ARGB
import dev.ddgrcf.docklet.motion.SculptCanvas.SCREEN_BG_ARGB
import dev.ddgrcf.docklet.motion.SculptCanvas.TONGUE_ARGB
import dev.ddgrcf.docklet.motion.SculptCanvas.WHITE_ARGB
import dev.ddgrcf.docklet.motion.SculptCanvas.YELLOW_ARGB
import dev.ddgrcf.docklet.motion.SculptCanvas.mix
import kotlin.math.*

/**
 * 方头伙伴保留大块面和方形眼睛。在本地坐标中组装脸、耳朵、转轴和背部配件。
 */
internal object SculptCubeHeads {

    fun draw(c: Canvas, ch: PixelCharacter, pose: StackPose, model: HeadDynamics) {
        val t = pose.animSec
        c.turnBlockHead(pose, head = model, growth = ch.form.reach)
        // 打滑轨迹取转动后外壳的两个下角，俯仰时选择靠近画面下方的棱。
        if (pose.slipPhase != 0f) {
            val y = c.headRig.orientation[19] + if (model == HeadDynamics.KING) 44f else 42f
            val z = if (c.m12 < 0f) -32f else 32f
            c.anchors.place(c, "footL", -38f, y, z)
            c.anchors.place(c, "footR", 38f, y, z)
        }
        when (model) {
            HeadDynamics.BOT -> drawHeadBot(c, ch, pose, t)
            HeadDynamics.KITTY -> drawHeadKitty(c, ch, pose, t)
            HeadDynamics.TV -> drawHeadTv(c, ch, pose, t)
            HeadDynamics.SHIBA -> drawHeadShiba(c, ch, pose, t)
            HeadDynamics.FROG -> drawHeadFrog(c, ch, pose, t)
            HeadDynamics.PANDA -> drawHeadPanda(c, ch, pose, t)
            HeadDynamics.DEV -> drawHeadDev(c, ch, pose, t)
            HeadDynamics.SLIME -> drawHeadSlime(c, ch, pose, t)
            HeadDynamics.KING -> drawHeadKing(c, ch, pose, t)
        }
    }

    /** 竹叶和果冻芽从各自的头顶生长，叶柄与叶片始终相连。 */
    private fun drawSprig(c: Canvas, color: Int, ch: PixelCharacter, dew: Facet? = null) {
        val d = c.headRig.orientation
        val angle = d[23]; val length = d[24]; val baseY = d[25]
        val x = d[26]; val y = d[27]
        c.box(x * 0.5f, (baseY + y) * 0.5f, 0f, 2.8f, 1f + length * 0.5f, 2.8f, color, rotZ = angle)
        val k = ch.form.crest
        if (k > 0f) {
            c.box(x - 8f * k, y + 3f, 0f, 10f * k, 5f * k, 4f * k, color, rotZ = angle + 0.44f)
            c.jewel(x, y - 4f, 4f, 5f * k, 7f * k, HEART_ARGB)
        }
        val blade = -0.35f + angle * 0.75f
        c.foldedLeaf(x, y, blade, 20f, color)
        c.foldedLeaf(x, y + 2f, PI.toFloat() - blade * 0.56f, 12f, color)
        if (dew != null) {
            // 附着于长叶前侧中肋的隆起处，叶片摆动时露珠和中肋共享支点。
            val mid = 20f * 0.56f
            c.facet(dew, x + cos(blade) * mid, y + sin(blade) * mid, 4.3f, 2.48f, 3.64f, 1.83f,
                MINT_ARGB, WHITE_ARGB, rotZ = blade)
        }
    }

    // 1. 方头机宝（head_bot）
    private fun drawHeadBot(c: Canvas, ch: PixelCharacter, pose: StackPose, t: Float) {
        val head = ch.paletteArgb[1]; val hi = ch.paletteArgb[2]; val visor = ch.paletteArgb[6]
        val accent = ch.paletteArgb[7]; val eye = ch.eyeArgb
        val bob = c.headRig.orientation[19]

        c.casing(0f, 4f + bob, 0f, 44f, 38f, 38f, head, hi, visor, cut = 5f)
        c.relief(Relief.PORT, 0f, 28f + bob, -38f, 13f, 5.4f, 2.4f, visor, eye, 2)
        c.bevel.draw(c, 0f, bob - 26f, 38.2f, 11f, 2.7f, 1.2f, visor, bevel = 1f)
        for (i in -2..2) {
            val led = mix(if (i > 0) accent else eye, pose.panelLight(i, visor, eye), pose.taskWeight)
            c.faceRect(i * 3.7f, bob - 26f, 39.6f, 1.3f, 1.12f, led)
        }
        c.ventCover(4f + bob, -38f, head, eye)
        c.glass(0f, 5f + bob, 38.4f, 35f, 26f, 2.8f, SCREEN_BG_ARGB, bevel = 1.55f)
        for (s in -1..1 step 2) for (v in -1..1 step 2) {
            c.rivet(s * 38f, 4f + bob + 31f * v, 38f, 2.4f, hi)
        }
        // 厚重双侧耳罩
        for (sd in -1..1 step 2) {
            c.earphone(sd, sd * 49f, 6f + bob, 8.2f, 16f, 18f, visor, hi, eye)
            c.bevel.draw(c, sd * 33f, 23f + bob, 4f, 12f, 2.4f, 28f, head, bevel = 1.4f)
            c.box(sd * 40.5f, bob, 36.8f, 2.2f, 16.5f, 2.3f, visor)
            for (i in -1..1) c.faceRect(sd * 40.5f, bob + i * 5f, 39.2f, 0.9f, 1.4f, if (sd < 0) eye else accent)
        }
        // 双发光短天线
        c.headRig.prepare(HeadRig.Part.ANTENNA, pose, bob, ch.form)
        for (sd in -1..1 step 2) {
            c.headRig.antenna(c, sd, visor, if (sd < 0) eye else accent, tv = false, form = ch.form)
        }
        c.blockEyes(pose, 2f + bob, 42.2f, eye, spread = 16.5f, sz = 7.4f, blush = true)
        c.screenMouth(pose, pose.gazeX * 1.5f, 18f + bob, 42.2f, 9f, if (pose.surprisedMouth) YELLOW_ARGB else eye)
    }

    // 2. 方头猫猫（head_kitty）
    private fun drawHeadKitty(c: Canvas, ch: PixelCharacter, pose: StackPose, t: Float) {
        val body = ch.paletteArgb[1]; val hi = ch.paletteArgb[2]; val trim = ch.paletteArgb[5]
        val accent = ch.paletteArgb[7]; val eye = ch.eyeArgb
        val bob = c.headRig.orientation[19]

        c.casing(0f, 6f + bob, 0f, 44f, 36f, 36f, body, hi, trim, cut = 5.6f)
        c.relief(Relief.PAW, 0f, bob + 19f, -36f, 11f, 10f, 2.3f, hi, trim, 2)
        c.catStripes(bob - 25f, -36f, body, trim)
        c.glass(0f, 7f + bob, 36.4f, 34f, 24f, 2.4f, SCREEN_BG_ARGB, bevel = 1.55f)
        for (i in -1..1) c.faceRect(i * 6.4f, -24f + bob, 36.5f, 1.7f, 3.8f - kotlin.math.abs(i) * 1.4f, trim)
        // 阶梯厚重三角猫耳
        c.headRig.prepare(HeadRig.Part.CAT, pose, bob, ch.form)
        for (sd in -1..1 step 2) {
            c.headRig.ear(c, sd, body, trim, cat = true, form = ch.form)
            c.relief(Relief.PAW, sd * 44f, 6f + bob, 2f, 12f, 12f, 2.95f, hi, trim, sd)
            val whisker = 8f + bob - pose.handLift(sd) * 0.8f
            c.bevel.draw(c, sd * 43f, whisker + 4f, 26f, 4f, 8.5f, 4.5f, hi, bevel = 2f)
            c.facet(c.detail, sd * 40f, whisker + 4f, 36.25f, 2.8f, 5f, 1.62f,
                accent, mix(accent, WHITE_ARGB, 0.72f))
            val flare = 0.12f + pose.reach * 0.20f
            c.box(sd * 48f, whisker, 26f, 7f, 1.7f, 1.7f, OUTLINE_ARGB, rotZ = -sd * flare)
            c.box(sd * 48f, whisker + 8f, 26f, 7f, 1.7f, 1.7f, OUTLINE_ARGB, rotZ = sd * flare)
        }
        c.blockEyes(pose, 3f + bob, 40.2f, eye, spread = 16.5f, sz = 7.0f, blush = true)
        c.anchors.place(c, "mouth", 0f, 17f + bob, 40.2f)
        if (pose.surprisedMouth) {
            c.screenMouth(pose, 0f, 19f + bob, 40.2f, 7.5f, trim)
        } else {
            c.faceRect(-5f, 16.5f + bob, 40.2f, 3f, 2.6f, trim)
            c.faceRect(5f, 16.5f + bob, 40.2f, 3f, 2.6f, trim)
        }
        c.faceRect(0f, 12f + bob, 40.8f, 3.2f, 2.2f, accent)
        c.faceRect(0f, 14.5f + bob, 40.8f, 1.4f, 0.94f, trim)
        c.faceRect(-1.3f, 11.5f + bob, 41f, 0.96f, 0.72f, WHITE_ARGB)
    }

    // 3. 方头电视（head_tv）
    private fun drawHeadTv(c: Canvas, ch: PixelCharacter, pose: StackPose, t: Float) {
        val head = ch.paletteArgb[1]; val hi = ch.paletteArgb[2]; val visor = ch.paletteArgb[6]
        val accent = ch.paletteArgb[7]; val eye = ch.eyeArgb
        val bob = c.headRig.orientation[19]

        c.casing(0f, 6f + bob, 0f, 47f, 37f, 38f, head, hi, visor, cut = 4.6f)
        for (s in -1..1 step 2) c.relief(Relief.VENT, s * 47f, 6f + bob, 5f, 17f, 15f, 2f, hi, eye, s)
        c.ventCover(bob + 11f, -38f, head, accent)
        if (c.showBackDetails) for (i in -2..2) c.box(i * 9f, bob - 14f, -38f, 2.6f, 4.5f, 1f, visor)
        c.glass(-6f, 6f + bob, 38.4f, 31f, 25f, 2.8f, SCREEN_BG_ARGB, bevel = 1.55f)
        for (i in -1..1) c.faceRect(35f + i * 5f, -19f + bob, 38.4f, 1.4f, 1.4f, if (i == 1) eye else visor)
        for (s in -1..1 step 2) c.rivet(-41f, 6f + bob + s * 30f, 38f, 2.3f, hi)
        // 扫描线
        val scanY = 5f + bob + (((t * 32f) % 34f) - 17f) * (1f - pose.taskWeight) + 17f * pose.taskScan
        c.faceRect(-6f, scanY, 41.8f, 28f, 1.5f, mix(SCREEN_BG_ARGB, WHITE_ARGB, 0.24f + 0.22f * pose.taskPulse))
        // 右侧厚实旋钮
        c.tuner(pose, 35f, -5.6f + bob, 38.2f, 6.5f, accent, visor, eye)
        for (i in 0..3) c.faceRect(35f, 21f + bob + i * 3.4f, 39.6f, 7f, 0.92f, OUTLINE_ARGB)
        c.relief(Relief.PORT, -5f, 36.6f + bob, 38f, 13.4f, 3.25f, 2f, visor, eye)
        // V 型兔耳天线
        c.headRig.prepare(HeadRig.Part.TV, pose, bob, ch.form)
        for (sd in -1..1 step 2) {
            c.headRig.antenna(c, sd, visor, if (sd < 0) accent else YELLOW_ARGB, tv = true, form = ch.form)
        }
        c.blockEyes(pose, 3f + bob, 42.4f, eye, spread = 14f, sz = 6.8f, cx = -6f, cheek = 23.5f)
        c.screenMouth(pose, -6f + pose.gazeX, 18f + bob, 42.4f, 9f, eye)
    }

    // 4. 方头柴犬（head_shiba）
    private fun drawHeadShiba(c: Canvas, ch: PixelCharacter, pose: StackPose, t: Float) {
        val fur = ch.paletteArgb[1]; val hi = ch.paletteArgb[2]; val cream = ch.paletteArgb[9]
        val dark = ch.paletteArgb[8]; val eye = PUPIL_DARK_ARGB
        val bob = c.headRig.orientation[19]

        c.satin { c.bevel.draw(c, 0f, 6f + bob, 0f, 44f, 37f, 37f, fur, topCol = hi, bevel = 6.4f) }
        for (s in -1..1 step 2) {
            c.muzzleRuff(s, 17f + bob, 44f, 37f, fur, cream)
            c.cheekTuft(s, s * 44f, 3f + bob, 24f, 4.2f, 31f, -12f, hi)
            c.cheekTuft(s, s * 44f, 9f + bob, 10f, 4.8f, 36f, -8f, mix(hi, cream, 0.44f))
            c.cheekTuft(s, s * 44f, 17f + bob, 5f, 5.2f, 30f, -4.5f, cream)
            c.cheekTuft(s, s * 44f, -10f + bob, 9f, 3.3f, 21f, -6f, ch.paletteArgb[4])
            for (i in 0..1) {
                c.box(s * 36.6f, bob - 8f + 6f * i, 36.6f, 4.3f - i, 1.46f, 0.85f, hi, rotZ = -s * 0.38f)
            }
        }
        c.bevel.draw(c, 0f, 42f + bob, 0f, 38f, 4f, 30f, TONGUE_ARGB, bevel = 2f)
        c.bevel.draw(c, 0f, 44f + bob, 30.6f, 7.5f, 5.6f, 2.8f, SculptCanvas.GOLD_ARGB, bevel = 2.2f)
        c.facet(c.detail, 0f, 44f + bob, 33.54f, 5.45f, 3.64f, 1.88f, hi, cream)
        if (c.showBackDetails) {
            c.bevel.draw(c, 0f, 32f + bob, -37f, 32f, 5.5f, 1.3f, cream, bevel = 1f)
            for (s in -1..1 step 2) {
                for (i in -1..1) {
                    c.box(s * (16f - 3f * i), bob - 5f + i * 5f, -37f, 10f - i * 2f, 1.6f, 0.8f, hi, rotZ = s * 0.47f)
                }
            }
            for (s in -1..1 step 2) {
                c.box(s * 22f, 20f + bob, -37f, 11f, 6f, 0.7f, cream)
                c.box(s * 28f, 10f + bob, -37f, 5f, 4f, 0.7f, cream)
            }
        }
        // 下眼睑和眉豆之间留出视线上下移动的空间，腮红落在奶油面颊上。
        c.satin {
            c.bevel.draw(c, 0f, 23f + bob, 34f, 38f, 15f, 6f, cream, bevel = 4f)
            for (s in -1..1 step 2) {
                c.bevel.draw(c, s * 29f, bob + 12.8f, 38.2f, 9f, 6.4f, 2.2f, cream, bevel = 1.6f, rotZ = -s * 0.15f)
            }
        }
        val muzzle = 45f + pose.reach * 4f + pose.focus * 1.5f
        c.bevel.draw(c, 0f, 18f + bob, muzzle - 6f, 15f, 10f, 6f, cream, bevel = 2.3f)
        for (s in -1..1 step 2) for (i in 0..1) {
            c.faceRect(s * (7.5f + i * 3.6f), 18f + bob - i * 2f, muzzle + 0.4f, 0.84f, 0.84f, fur)
        }
        c.headRig.prepare(HeadRig.Part.DOG, pose, bob, ch.form)
        for (sd in -1..1 step 2) {
            c.headRig.ear(c, sd, fur, cream, cat = false, form = ch.form)
            val brow = -17f + bob - pose.handLift(sd) * 0.6f - pose.gazeZ
            c.bevel.draw(c, sd * 17f, brow, 37.4f, 6.5f, 3.35f, 1.96f, cream, bevel = 1.4f, rotZ = sd * 0.17f)
        }
        c.blockEyes(pose, bob - 4f, 38.6f, eye, spread = 17f, sz = 6.4f, blush = true,
            gazeLimit = 5f, cheek = 26f, cheekY = 14f + bob, cheekZ = 40.8f)
        c.bevel.draw(c, 0f, 13f + bob, muzzle, 6.6f, 4.7f, 3.5f, dark, bevel = 2.6f)
        c.faceRect(-1.8f, 11.4f + bob, muzzle + 3.7f, 2.1f, 0.72f, hi)
        c.faceRect(0f, 17.6f + bob, muzzle + 1f, 1f, 2f, dark)
        c.anchors.place(c, "mouth", 0f, 20f + bob, muzzle + 1f)
        c.faceRect(0f, 20f + bob, muzzle + 1f, 8.4f, 2.1f, dark)
        // 注意力转向任务时先收舌，口鼻前探和耳根动作仍然可见。
        val tongue = pose.resting(4.4f + sin(t * 6f) * 0.8f + pose.excitement * 1.8f + pose.reach * 1.2f, 0f) *
            (1f - pose.taskWeight)
        if (tongue > 0.2f) {
            c.bevel.draw(c, 0f, 20f + bob + tongue, muzzle + 1.8f, 5.2f, tongue, 1.6f, TONGUE_ARGB, bevel = 1.36f)
            c.faceRect(0f, 20f + bob + tongue * 0.7f, muzzle + 3.5f, 0.6f, tongue * 0.69f, SculptCanvas.DARK_MOUTH_ARGB)
        }
    }

    // 5. 方头青蛙（head_frog）：超强弹跳派 + 扁趴困觉
    private fun drawHeadFrog(c: Canvas, ch: PixelCharacter, pose: StackPose, t: Float) {
        val body = ch.paletteArgb[1]; val hi = ch.paletteArgb[2]; val belly = ch.paletteArgb[9]
        val eye = PUPIL_DARK_ARGB
        val bob = c.headRig.orientation[19]
        val height = pose.resting(32f, 26f)
        c.bevel.draw(c, 0f, 12f + bob, 0f, 48f, height, 38f, body, topCol = hi, bevel = 7f)
        for (s in -1..1 step 2) {
            val sy = 14f + bob
            c.solidOval(s * 47.6f, sy - 9f, 6f, 1.52f, 6.9f, 7.1f, ch.paletteArgb[8])
            c.solidOval(s * 48f, sy - 9f, 6f, 1.61f, 4.2f, 4.2f, hi)
            c.bevel.draw(c, s * 42f, sy + 3f, 23f, 9f, 10.2f + pose.excitement * 1.6f, 14f, hi, bevel = 5f)
            c.bevel.draw(c, s * 42f, sy + 12f, 6f, 7.3f, 6.2f, 22f, belly, bevel = 4f)
            for (i in 0..2) c.solidOval(s * 48f, sy - 8f + 5f * i, -6f - 6f * i,
                0.65f, 3.2f - 0.6f * i, 4.2f - i, if (i == 1) hi else ch.paletteArgb[8])
        }
        if (c.showBackDetails) {
            val spot = mix(body, OUTLINE_ARGB, 0.38f)
            c.box(-21f, bob + 17f, -38f, 7f, 6f, 0.65f, spot)
            c.box(-10f, bob + 6f, -38f, 3f, 3f, 0.65f, spot)
            c.box(15f, bob + 3f, -38f, 6f, 5f, 0.65f, hi)
            c.box(27f, bob + 9f, -38f, 3f, 3f, 0.65f, spot)
            c.relief(Relief.LOTUS, 0f, 21f + bob, -38f, 13.8f, 11.5f, 2.7f, hi, ch.paletteArgb[7], 2)
        }
        c.bevel.draw(c, 0f, pose.resting(28f, 24f) + bob, 36.2f, 38f, pose.resting(12f, 10f), 4.2f, belly)
        for (s in -1..1 step 2) c.bevel.draw(c, s * 31f, bob + 14.5f, 37f, 10f, 8f, 3f, hi, bevel = 2.4f)
        for (s in -1..1 step 2) for (i in 0..2) {
            c.faceRect(s * (30f + i * 5f), bob - 6f + (i % 2) * 6f, 38.5f, 2.2f, 2.2f, hi)
        }
        // 眼座向前探出时抬高，落地时收进头壳，两侧独立跟随侧倾。
        val gx = (pose.gazeX * 3f).coerceIn(-4.2f, 4.2f)
        val gz = (pose.gazeZ * 2.2f).coerceIn(-3.6f, 3.6f)
        val baseY = c.headRig.orientation[23]
        val baseZ = c.headRig.orientation[24]
        val slide = c.headRig.orientation[25]
        c.anchors.face(c, gx + slide, baseY - gz, baseZ + 19.2f, 25f, 0f, 14f + bob, 40.8f)
        for (sd in -1..1 step 2) {
            val y = c.headRig.orientation[if (sd < 0) 21 else 22]
            val x = sd * 25f + slide
            c.bevel.draw(c, x, y + 3.5f * ch.form.reach, baseZ, 16f + 2f * ch.form.softness,
                pose.resting(15f, 11f) + 3.5f * ch.form.reach, 16f, body, topCol = hi)
            if (ch.form.crest > 0f) {
                val k = ch.form.crest
                c.box(x + sd * 13f, y - 9f, baseZ, 4f * k, 10f * k, 5f * k, hi, rotZ = sd * 0.46f)
            }
            c.bevel.draw(c, x, y, baseZ + 15f, 13.5f, pose.resting(13.4f, 9.6f), 2.25f, ch.paletteArgb[8], bevel = 1.9f)
            c.bevel.draw(c, x, y, baseZ + 16.4f, 11.5f, pose.resting(11.5f, 8f), 2.2f, WHITE_ARGB, bevel = 1.8f)
            c.bevel.draw(c, x, y - pose.resting(13.2f, 8.2f), baseZ + 14.8f, 11.4f, 2.1f, 2.62f, hi, bevel = 1.6f)
            c.blockEye(pose, x + gx, y - gz, baseZ + 19.2f, 6.4f, eye, sd)
            c.anchors.place(c, if (sd < 0) "eyeL" else "eyeR", x + gx, y - gz, baseZ + 19.2f)
            c.faceRect(sd * 32f, 12f + bob, 40.6f, 7.5f, 4.2f, if (pose.blushBoost) HEART_ARGB else PINK_PAD_ARGB)
        }
        // 超治愈宽青蛙嘴 + 精致小鼻孔
        c.faceRect(-6f, 4f + bob, 40.8f, 2.0f, 1.8f, OUTLINE_ARGB)
        c.faceRect(6f, 4f + bob, 40.8f, 2.0f, 1.8f, OUTLINE_ARGB)
        val jaw = if (pose.surprisedMouth) 5.5f else pose.excitement * 3f + pose.airborne * 2f
        val width = pose.resting(18f, 11f) - jaw
        c.faceRect(0f, 14f + bob + jaw * 0.55f, 40.8f, width, 2.6f + jaw, OUTLINE_ARGB)
        c.facet(c.detail, 0f, bob + 22.5f + jaw * 0.46f, 40.55f, width * 0.65f, 2.2f, 0.62f,
            mix(hi, belly, 0.43f), mix(belly, WHITE_ARGB, 0.62f))
        if (jaw > 1f) c.faceRect(0f, 15f + bob + jaw, 41.2f, 6f, jaw * 0.54f, TONGUE_ARGB)
        for (sd in -1..1 step 2) c.faceRect(sd * width, 11f + bob, 40.8f, 3f, 3f, OUTLINE_ARGB)
    }

    // 6. 方头熊猫（head_panda）：安静瞌睡派（打盹点头斜靠！）
    private fun drawHeadPanda(c: Canvas, ch: PixelCharacter, pose: StackPose, t: Float) {
        val white = ch.paletteArgb[1]; val dark = ch.paletteArgb[8]; val leaf = ch.paletteArgb[7]
        val eye = ch.eyeArgb
        val bob = c.headRig.orientation[19]

        c.satin {
            c.bevel.draw(c, 0f, 6f + bob, 0f, 45f, 37f, 37f, white, topCol = WHITE_ARGB, bevel = 7.2f)
            for (s in -1..1 step 2) {
                c.muzzleRuff(s, 17f + bob, 45f, 37f, ch.paletteArgb[4], white)
                c.cheekTuft(s, s * 45f, 10f + bob, 13f, 3.8f, 30f, -8f, ch.paletteArgb[4])
                c.cheekTuft(s, s * 45f, 16f + bob, 9f, 4f, 34f, -9f, white)
                c.cheekTuft(s, s * 45f, 24f + bob, 6f, 5f, 30f, -6f, dark)
                c.bevel.draw(c, s * 6f, 17f + bob, 36f, 8.5f, 8f, 2.6f, white, bevel = 2.2f)
                c.bevel.draw(c, s * 39f, bob + 31f, -12f, 6.6f, 8f, 21f, dark, bevel = 4f)
            }
        }
        if (c.showBackDetails) {
            c.relief(Relief.LOTUS, 0f, 4f + bob, -37f, 16f, 14f, 1.8f, leaf, white, 2)
            c.box(0f, 33f + bob, -37f, 37f, 5f, 0.8f, dark)
            for (s in -1..1 step 2) c.box(s * 27f, 24f + bob, -37f, 10f, 4f, 0.8f, dark)
        }
        for (sd in -1..1 step 2) {
            val earY = c.headRig.orientation[if (sd < 0) 21 else 22]
            c.bevel.draw(c, sd * 34f, earY, 0f, 13.5f + ch.form.softness * 4f, 12f + ch.form.softness * 3f, 13f, dark, bevel = 4.5f,
                rotZ = sd * (0.16f + pose.reach * 0.24f))
            c.bevel.draw(c, sd * 34f, earY, 12f, 7.4f, 6f, 1.8f, mix(dark, HEART_ARGB, 0.54f),
                bevel = 1.7f, rotZ = sd * (0.16f + pose.reach * 0.24f))
            c.anchors.place(c, if (sd < 0) "earL" else "earR", sd * 34f, earY, 0f)
            c.bevel.draw(c, sd * 18f, bob, 37.4f, 13.8f, 12.4f, 2.8f, dark, bevel = 2.2f, rotZ = sd * 0.25f)
            c.bevel.draw(c, sd * 26f, bob + 6f, 37f, 6.6f, 7.4f, 2.7f, dark, bevel = 1.96f, rotZ = sd * 0.27f)
            c.box(sd * 19f, bob - 17.4f, 37f, 4.4f, 1.36f, 0.8f, dark, rotZ = sd * 0.21f)
        }
        drawSprig(c, leaf, ch, dew = c.detail)
        c.blockEyes(pose, bob, 41f, eye, spread = 18f, sz = 5.8f, blush = true, gazeLimit = 4f,
            cheek = 33f, cheekY = 15f + bob, cheekZ = 38f)
        c.bevel.draw(c, 0f, 14f + bob, 39.2f, 5.6f, 3.8f, 2.8f, dark, bevel = 2.1f)
        c.faceRect(-1.4f, 13f + bob, 42.4f, 1.45f, 0.72f, ch.paletteArgb[4])
        c.faceRect(0f, 18f + bob, 40f, 0.88f, 2.1f, dark)
        c.anchors.place(c, "mouth", 0f, 21f + bob, 39f)
        if (pose.surprisedMouth) c.faceRect(0f, 23f + bob, 39f, 4f, 4.5f, dark)
        for (sd in -1..1 step 2) {
            c.faceRect(sd * 4f, 21f + bob, 39f, 3.5f, 2.3f, dark)
            c.faceRect(sd * 8.4f, 19f + bob, 39f, 1.8f, 1.8f, dark)
        }
    }

    // 7. 方头极客（head_dev）
    private fun drawHeadDev(c: Canvas, ch: PixelCharacter, pose: StackPose, t: Float) {
        val body = ch.paletteArgb[1]; val hi = ch.paletteArgb[2]; val visor = ch.paletteArgb[6]
        val frame = ch.paletteArgb[7]; val eye = ch.eyeArgb
        val bob = c.headRig.orientation[19]

        c.casing(0f, 5f + bob, 0f, 44f, 37f, 36f, body, hi, visor)
        c.relief(Relief.PORT, 0f, 31f + bob, -36f, 14f, 5f, 3.4f, hi, eye, 2)
        if (c.showBackDetails) {
            c.box(0f, 6f + bob, -36f, 25f, 17f, 1.3f, visor)
            for (s in -1..1 step 2) for (i in -1..1 step 2) {
                c.box(s * 12f, 6f + bob + i * 4f, -37.4f, 6f, 1.8f, 0.6f, eye, sideCol = eye, rotZ = -s * i * 0.76f)
            }
            c.box(0f, 6f + bob, -37.4f, 1.8f, 9f, 0.6f, hi, rotZ = 0.26f)
        }
        c.glass(0f, 5f + bob, 36.4f, 34f, 25f, 2.4f, SCREEN_BG_ARGB, bevel = 1.55f)
        // 发光耳机罩
        for (sd in -1..1 step 2) {
            val earY = c.headRig.orientation[if (sd < 0) 21 else 22]
            c.box(sd * 44f, -20f + bob, 0f, 3.2f, 16f, 7f, visor)
            c.earphone(sd, sd * 49f, earY, 7.5f + ch.form.strength * 4f, 17f + 6f * ch.form.softness, 17f, visor, hi, eye)
            val mast = ch.form.reach * 14f
            if (mast > 0f) {
                c.box(sd * 40f, -34f + bob - mast * 0.5f, 0f, 2.6f, mast * 0.55f, 3f, visor)
                c.box(sd * 40f, -34f + bob - mast, 0f, 4f, 3f, 4f, eye)
            }
            c.facet(c.detail, sd * 49f, earY - 10f, 17.18f, 4.14f, 3.26f, 1.38f, hi, eye)
            c.anchors.place(c, if (sd < 0) "earL" else "earR", sd * 49f, earY, 0f)
        }
        c.bevel.draw(c, 0f, -35f + bob, 0f, 45f, 5.5f, 12f, visor, bevel = 2f)
        c.bevel.draw(c, 0f, -40f + bob, 0f, 32f, 2.2f, 10f, body, bevel = 1.7f)
        for (s in -1..1 step 2) for (i in 0..2) c.box(s * (16f + 4f * i), bob - 35f, 12f,
            1.12f, 2.8f, 0.45f, hi, rotZ = s * 0.45f)
        // 头梁中央小状态指示灯
        c.glowSph(0f, -35f + bob, 13f, 6.5f, MINT_ARGB, 0.45f + pose.taskPulse * 0.32f)
        c.faceRect(0f, -35f + bob, 13.4f, 6.5f, 2.4f, MINT_ARGB)
        // 镜框在专注时上推，困倦或前探时下滑，镜片与眼睛保持同一中心。
        val frameY = bob - pose.focus * 1.8f + pose.rest * 3.6f + pose.reach * 2.2f
        for (sd in -1..1 step 2) {
            c.bevel.draw(c, sd * 17f, frameY, 39.6f, 13.5f, 11.5f, 2.6f, frame, bevel = 1.8f)
            c.box(sd * 34f, frameY, 38.6f, 5.3f, 2.9f, 3.4f, frame)
            c.rivet(sd * 34f, frameY, 42.2f, 1.9f, hi)
            c.glass(sd * 17f, frameY, 42.6f, 10.4f, 8.8f, 1.4f, SCREEN_BG_ARGB, bevel = 1.2f)
        }
        c.box(0f, frameY - 1f, 40.2f, 5.5f, 3f, 2.2f, frame)
        c.blockEyes(pose, frameY, 44.6f, eye, spread = 17f, sz = 5.2f, gazeLimit = 3.5f, vertical = 1.7f)
        // 命令行光标在观察时闪烁，合眼时停下。
        val mouthY = 20f + bob
        if (pose.surprisedMouth || pose.mood == "done" || pose.mood == "stopped") {
            c.screenMouth(pose, 0f, mouthY, 40.2f, 8.4f, eye)
        } else {
            c.anchors.place(c, "mouth", 0f, mouthY, 40.2f)
            val idleCursor = if ((t * 2.4f).toInt() % 2 == 0) 1f else 0f
            val light = idleCursor * (1f - pose.taskWeight) + pose.taskWeight * (0.36f + 0.64f * pose.taskPulse)
            if (light > 0f) c.faceRect(6f + 5f * pose.taskWeight + 7f * pose.taskScan, mouthY + 1f,
                40.2f, 6f - 2.4f * pose.taskWeight, 2.1f, mix(SCREEN_BG_ARGB, MINT_ARGB, light))
            c.faceRect(-9f, mouthY - 3f, 40.2f, 2.6f, 1.8f, eye)
            c.faceRect(-5f, mouthY, 40.2f, 2.6f, 1.8f, eye)
            c.faceRect(-9f, mouthY + 3f, 40.2f, 2.6f, 1.8f, eye)
        }
    }

    // 8. 方头果冻（head_slime）：超弹力果冻方块，打盹时融化成软软小布丁！
    private fun drawHeadSlime(c: Canvas, ch: PixelCharacter, pose: StackPose, t: Float) {
        val jelly = ch.paletteArgb[1]; val glow = ch.eyeArgb
        val sq = c.headRig.orientation[20]
        val bob = c.headRig.orientation[19]

        // 内胆和表皮使用同一套压缩比例，透过圆润的外层仍能看到方形内胆。
        c.bevel.draw(c, 0f, 6f + bob, 0f, 41f * sq, 35f / sq, 35f, mix(jelly, glow, 0.25f),
            topCol = WHITE_ARGB, bevel = 8f)
        val caustic = mix(jelly, WHITE_ARGB, 0.63f)
        for (s in -1..1 step 2) {
            c.bevel.draw(c, s * 27f * sq, 6f + bob, 0f, 16.2f * sq, 31f / sq, 32f,
                mix(glow, jelly, 0.55f), topCol = caustic, bevel = 9.2f)
            for (i in 0..3) {
                val py = 6f + bob + 16f * sin(t * 1.4f + 1.84f * i) / sq
                c.solidOval(s * 43f * sq, py, 13f - i * 8f, 1.5f, 1.6f + i, 1.6f + i, caustic)
            }
        }
        val bottom = 6f + bob + 27f / sq
        c.bevel.draw(c, 0f, bottom, 0f, 42f * sq, 9.3f / sq, 35.4f,
            mix(jelly, glow, 0.68f), topCol = caustic, bevel = 6f)
        // 凝胶内的折射带沿内胆外缘转折，避免旋转时出现固定朝向镜头的圆形边缘。
        val seam = 6f + bob + 20.4f / sq
        val width = 34f * sq
        for (v in -1..1 step 2) {
            for (i in -1..1 step 2) {
                val z = v * 35.8f
                val u = width * i
                val up = seam - 2.4f / sq
                val down = seam + 2.6f / sq
                c.quad(0f, seam, z, caustic, u, up, z, WHITE_ARGB, u, seam, z, caustic,
                    0f, down, z, jelly, flat = true)
                c.box(u * 0.72f, down + 1.5f, z, 2f, 0.96f, 0.25f, caustic, sideCol = caustic)
            }
        }
        for (s in -1..1 step 2) {
            val side = s * 43.25f * sq
            val top = bob - 13.5f / sq
            c.solidOval(side, top, 6f, 1.25f, 1.8f, 9f, caustic)
            c.solidOval(side, top + 4.5f, 12f, 1.3f, 1.18f, 3f, caustic)
        }
        if (c.showBackDetails) {
            c.reverseScreen {
                val heart = mix(ch.paletteArgb[7], WHITE_ARGB, 0.40f)
                c.faceRect(0f, bob + 4f, 35.5f, 9f * sq, 3.4f / sq, heart)
                c.faceRect(0f, bob + 10f / sq, 35.5f, 5f * sq, 2.8f / sq, heart)
                c.faceRect(0f, bob + 14f / sq, 35.5f, 2.8f * sq, 1.5f / sq, heart)
                for (s in -1..1 step 2) c.faceRect(s * 5f * sq, bob - 1.8f / sq, 35.5f, 3.5f * sq, 3.6f / sq, heart)
            }
        }
        if (c.showBackDetails) for (i in 0..3) {
            val x = (if (i < 2) i * 7f - 22f else i * 7f + 2f) * sq
            val y = 6f + bob + sin(t * 1.6f + 2f * i) * 10f / sq
            val radius = 3f + i
            c.sph(x, y, -35f, radius, mix(glow, jelly, 0.4f))
            c.sph(x - 1f, y - 1f, -35f - radius, 1.4f, WHITE_ARGB)
        }
        c.glowSph(-22f, -12f + bob, 32f, 11f, WHITE_ARGB, 0.35f)
        for (i in 0..2) {
            val x = (23f + i * 5f) * sq
            val y = bob - (19f - i * 5f + sin(t * 2.5f + i)) / sq
            val r = 3.4f - i * 0.84f
            c.sph(x, y, 35f, r, mix(jelly, WHITE_ARGB, 0.52f))
            c.sph(x - r * 0.3f, y - r * 0.3f, 35f + r, r * 0.34f, WHITE_ARGB, flat = true)
        }
        val glintY = 6f + bob - 23f / sq
        val glintX = -18f * sq - pose.earLag * 4f
        c.facet(c.detail, glintX, glintY, 35.4f, 10.6f * sq, 2.85f / sq, 1.7f, caustic, WHITE_ARGB)
        c.solidOval(glintX - 8f, glintY + 5f, 35.4f, 2.3f, 1.45f, 0.7f, caustic)
        c.faceRect(glintX + 18f, glintY, 37.8f, 3.2f, 3.2f, WHITE_ARGB)
        val bubbleY = 6f + bob + 17f / sq + sin(t * 2.4f) * 1.4f
        c.faceRect(26f * sq, bubbleY, 37.8f, 3.7f, 3.7f, mix(jelly, WHITE_ARGB, 0.65f))
        c.faceRect(20f * sq, bubbleY + 5f, 37.8f, 2.6f, 2.6f, WHITE_ARGB)
        drawSprig(c, MINT_ARGB, ch)
        c.blockEyes(pose, 3f + bob, 38.6f, PUPIL_DARK_ARGB, spread = 16f * sq, sz = 6.8f, blush = true)
        c.screenMouth(pose, 0f, 18f + bob, 38.6f, 7.4f, OUTLINE_ARGB, TONGUE_ARGB)
    }

    // 9. 方头小王（head_king）：皇冠宝石方头 + 绕身金星块
    private fun drawHeadKing(c: Canvas, ch: PixelCharacter, pose: StackPose, t: Float) {
        val body = ch.paletteArgb[1]; val hi = ch.paletteArgb[2]; val crown = ch.paletteArgb[7]
        val gem = ch.paletteArgb[5]; val eye = ch.eyeArgb
        val bob = c.headRig.orientation[19]

        c.casing(0f, 8f + bob, 0f, 44f, 36f, 37f, body, hi, crown, cut = 5f)
        for (s in -1..1 step 2) {
            c.relief(Relief.BADGE, s * 44f, bob + 7f, 3f, 14f, 18f, 2.6f, crown, gem, s)
            c.box(s * 38f, 8f + bob, 36.2f, 1.45f, 26f, 1.4f, crown)
            c.jewel(s * 38f, 8f + bob, 37.6f, 3.8f, 6f, crown)
        }
        if (c.showBackDetails) {
            c.relief(Relief.CROWN, 0f, 7f + bob, -37f, 27f, 17f, 2.8f, crown, gem, 2)
        }
        c.glass(0f, 9f + bob, 37.4f, 34f, 24f, 2.6f, SCREEN_BG_ARGB, bevel = 1.55f)
        // 较高的中央冠齿与突出的红宝石在小尺寸下保留轮廓。
        val crownX = c.headRig.orientation[21]
        val crownY = c.headRig.orientation[22]
        c.polished {
            c.bevel.draw(c, crownX, crownY, 2f, 32f, 9.5f, 26f, crown, topCol = YELLOW_ARGB)
            c.bevel.draw(c, crownX, crownY + 6f, 2f, 34f, 2.4f, 27f, YELLOW_ARGB, bevel = 1.6f)
            c.bevel.draw(c, crownX, crownY - 7f, 2f, 33f, 2.1f, 26.4f, YELLOW_ARGB, bevel = 1.45f)
            for (s in -1..1 step 2) {
                c.relief(Relief.CROWN, crownX + s * 32f, crownY, 3f, 21f, 8f, 2.8f, crown, gem, s)
            }
        }
        for (i in -1..1) {
            val high = if (i == 0) 3.6f + ch.form.reach * 5f else ch.form.strength * 3f
            val k = ch.form.crest
            if (k > 0f) c.jewel(crownX + i * 23f, crownY - 18f - high, 12.4f,
                4.6f * k, 6f * k, gem)
            c.bevel.draw(c, crownX + i * 23f, crownY - 14f - high, 4f, 7.8f, 8.2f + high, 8.2f, crown, topCol = YELLOW_ARGB)
            c.bevel.draw(c, crownX + i * 23f, crownY - 17f - high, 4f, 4.7f, 5.4f + high, 8.6f,
                YELLOW_ARGB, bevel = 1.7f)
            c.jewel(crownX + i * 23f, crownY - 16f - high, 13.2f, 3.2f, 4.4f, if (i == 0) gem else eye)
            if (i == 0) {
                c.box(crownX, crownY - 1f, 28.6f, 5.6f, 5.6f, 1f, YELLOW_ARGB, rotZ = 0.785f)
                val reflection = mix(gem, WHITE_ARGB, 0.53f * pose.taskPulse)
                c.facet(c.detail, crownX, crownY - 1f, 29.8f, 6f, 6.6f, 3.15f, reflection, mix(reflection, WHITE_ARGB, 0.78f))
            } else {
                c.jewel(crownX + i * 22f, crownY, 28.4f, 3.8f, 4.6f, YELLOW_ARGB)
                c.box(crownX + i * 15f, crownY + 6f, 28.5f, 14.8f, 1f, 0.8f, YELLOW_ARGB)
            }
        }
        for (k in 0..1) {
            val d = c.headRig.orientation
            val at = 23 + k * 4
            val a = d[at + 3]
            c.satellite(d[at], d[at + 1], d[at + 2], 5.5f, YELLOW_ARGB, a, a * 1.2f)
        }
        c.blockEyes(pose, 6f + bob, 41.2f, eye, spread = 16.5f, sz = 7.0f, blush = true)
        c.screenMouth(pose, 0f, 21f + bob, 41.2f, 9f, YELLOW_ARGB)
    }
}
