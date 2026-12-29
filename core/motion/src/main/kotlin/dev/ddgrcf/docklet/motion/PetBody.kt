package dev.ddgrcf.docklet.motion

import dev.ddgrcf.docklet.motion.FigurineDynamics.*
import dev.ddgrcf.docklet.motion.SculptCanvas.Canvas
import dev.ddgrcf.docklet.motion.SculptCanvas.mix
import kotlin.math.*

/** 以地面为共同支点，背线连接肩胛和骨盆。局部 +Z 为鼻尖方向。 */
internal object PetBody {
    private class Build(
        val length: Float, val ribs: Float, val rump: Float, val shoulder: Float,
        val ankle: Float, val head: Float, val neck: Float,
    )

    private val shapes = mapOf(
        // 半身长、胸宽、臀宽、肩线、爪宽、颅骨倍率、头部高度。脚底统一在 y = 52。
        PANDA to Build(22f, 24f, 26f, 11.5f, 9.7f, 0.905f, -13f),
        CAPYBARA to Build(25f, 23f, 24f, 14.5f, 7.8f, 0.846f, -10f),
        TIGER to Build(23f, 21f, 22f, 11f, 9f, 0.84f, -15f),
        LION to Build(23f, 22f, 22f, 10.5f, 9.2f, 0.744f, -16f),
        ROBOT to Build(22f, 19f, 18f, 9f, 7.4f, 0.73f, -14f),
        CAT to Build(20f, 18f, 20f, 11f, 7.8f, 0.836f, -14f),
        DOG to Build(21f, 21f, 22f, 12f, 8.6f, 0.84f, -14f),
        BUNNY to Build(17f, 19f, 23f, 15f, 7.1f, 0.807f, -8f),
        FOX to Build(22f, 19f, 20f, 9f, 7.5f, 0.785f, -15f),
    )

    fun draw(c: Canvas, ch: PixelCharacter, pose: StackPose, model: FigurineDynamics) {
        val shape = shapes.getValue(model)
        c.limb.prepare(ch, pose, model.ordinal, c.headRig)
        val data = c.limb.data
        if (pose.mood == "yuzu") data[27] = pose.elapsedSec
        data[47] = if (pose.clip == "tail_wag") pose.elapsedSec * 1000f / PixelStack.clipDurationMs("tail_wag") else 0f
        data[33] = shape.length; data[34] = shape.ribs; data[35] = shape.rump
        data[36] = shape.shoulder; data[37] = shape.ankle; data[38] = shape.head; data[39] = shape.neck
        val scene = pose.scene
        data[40] = scene?.facing ?: when (pose.mood) {
            "spin", "flip" -> 0f
            else -> pose.yaw
        }
        val pivoting = pose.travelPhase < 0f && pose.depth >= 0f
        data[41] = if (pivoting) scene?.turning ?: 0f else 0f
        data[53] = if (pivoting) scene?.postureTurn ?: 0f else 0f
        data[42] = scene?.turnTravel ?: 0f
        data[43] = scene?.intensity ?: 0f
        data[44] = when (scene?.action) {
            SceneAction.SNIFF, SceneAction.FORAGE -> 1f
            SceneAction.LOOKOUT, SceneAction.SCAN -> 2f
            SceneAction.STRETCH, SceneAction.PLAY -> 3f
            else -> 0f
        }
        data[45] = scene?.seconds ?: 0f
        data[46] = scene?.turnLag ?: 0f
        data[49] = pose.headLift; data[50] = pose.headNod
        data[51] = pose.tailSwing; data[52] = pose.chestDrop
        data[54] = pose.taskWeight
        NativeRig.solve(13, data)
        val y = data[0]
        val length = data[6]
        val breath = data[7]
        val pal = ch.paletteArgb
        with(c) {
            anchors.place(this, "body", 0f, y, 0f)
            anchors.place(this, "feet", 0f, 52f, 0f)
            if (model == ROBOT) polished {
                casing(0f, y + 3f, 0f, shape.ribs, 15f, length + 4f, pal[1], pal[2], pal[6])
                for (s in -1..1 step 2) {
                    relief(Relief.VENT, s * shape.ribs, y, 0f, 9f, 6f, 2f, pal[6], ch.eyeArgb, s)
                    line(s * 9f, y - 12f, -19f, s * 9f, y - 12f, 16f, 1.2f, 1.2f, ch.eyeArgb)
                }
                line(0f, y, -length, data[13], y - 13f, -length - 9f, 3f, 2f, pal[6])
                sph(data[13], y - 13f, -length - 9f, 3.2f, ch.eyeArgb)
            } else satin {
                torso(ch, model, shape, y, length, breath)
                tail(ch, pose, model, y)
            }
            for (s in -1..1 step 2) {
                leg(ch, model, s, false)
                leg(ch, model, s, true)
            }
        }
        val hx = data[1]; val hy = data[2]; val hz = data[3]
        val scruff = if (model == PANDA) pal[8] else pal[1]
        c.line(data[9], y + data[15], data[10], hx, hy, hz, shape.ribs * 0.84f, shape.ribs * 0.72f, scruff, pal[3])
        c.at(hx, hy, hz, data[4], data[5], data[8]) {
            SculptFigurines.head(this, ch, pose, model, 0f, true)
        }
    }

    /** 逐截面塑造臀部、腹线、胸腔和肩峰。熊猫的黑肩带绕背连接两条前腿。 */
    private fun Canvas.torso(ch: PixelCharacter, model: FigurineDynamics, shape: Build, y: Float, length: Float, breath: Float) {
        val p = ch.paletteArgb
        val hips = shape.rump + ch.form.softness * 2f
        val chest = shape.ribs + ch.form.strength * 2f + breath * 0.38f
        val coat = p[1]
        val flank = mix(coat, p[2], 0.2f)
        val shoulder = if (model == PANDA) p[8] else coat
        // 腰腹上提，背线不动。短腿宠物保留较圆的腹线。
        val tuck = when (model) {
            PANDA, CAPYBARA, BUNNY -> 1.7f
            CAT, FOX -> 3.1f
            else -> 2.4f
        }
        val field = limb.mesh
        field.start()
        fun band(z: Float, dy: Float, w: Float, h: Float, color: Int) =
            field.section(this, limb.data[9] * (z / length).coerceIn(-0.6f, 1f),
                y + dy + limb.data[15] * (z / length).coerceIn(0f, 1f), z, 0f, 0f, 1f, w, h, color, fur = true)
        band(-length - 17f, 3f, 0f, 0f, coat)
        band(-length - 15f, 3f, hips * 0.42f, hips * 0.47f, coat)
        band(-length - 11f, 3f, hips * 0.74f, hips * 0.80f, coat)
        band(-length - 5f, 4f, hips * 0.94f, hips, coat)
        band(-length + 4f, 4f, hips, hips * 1.09f, flank)
        band(-length * 0.48f, 4f - tuck * 0.6f, hips * 0.96f, hips * 1.05f - tuck * 0.6f, flank)
        band(0f, 4f - tuck, (hips + chest) * 0.47f, (hips + chest) * 0.52f - tuck, coat)
        band(length * 0.37f, 4f - tuck * 0.4f, chest, chest * 1.06f - tuck * 0.4f, coat)
        band(length * 0.56f, 3f, chest * 1.02f, chest * 1.07f, shoulder)
        band(length * 0.9f, 1f, chest, chest * 1.10f, shoulder)
        band(length + 4f, 0f, chest * 0.89f, chest, mix(shoulder, p[9], if (model == PANDA) 0.06f else 0.24f))
        band(length + 10f, -1f, chest * 0.58f, chest * 0.67f, p[9])
        band(length + 13f, -2f, 0f, 0f, p[9])
        if (model == TIGER || model == CAT) {
            for (s in -1..1 step 2) for (i in -2..2) {
                val z = i * length * 0.34f
                val w = when { i < 0 -> hips; i == 0 -> (hips + chest) * 0.47f; else -> chest }
                val stripe = mix(p[8], coat, if (model == TIGER) 0.29f else 0.48f)
                line(0f, y - w + 2f, z, s * w * 0.73f, y - w * 0.72f, z + 3f, 2.5f, 2.2f, stripe)
                line(s * w * 0.73f, y - w * 0.72f, z + 3f, s * w, y + (i % 2) * 6f, z, 2.2f, 0.36f, stripe)
            }
        }
    }

    private fun Canvas.tail(ch: PixelCharacter, p: StackPose, model: FigurineDynamics, y: Float) {
        val pal = ch.paletteArgb
        val root = limb.data[12]
        val tx = limb.data[13]
        when (model) {
            CAPYBARA -> return
            PANDA, BUNNY -> solidOval(0f, y + 3f, root - 5f, 7f, 7.5f, 8f, pal[9])
            LION -> {
                line(0f, y, root, -9f, y + 19f, root - 10f, 3.6f, 3.1f, pal[1])
                line(-9f, y + 19f, root - 10f, tx, y + 9f, root - 17f, 3.1f, 2.2f, pal[1])
                furLock(tx, y + 12f, root - 17f, tx - 2f, y - 5f, root - 17f,
                    -0.6f, 0f, 1f, 5.6f, pal[8], pal[7])
            }
            else -> {
                val bushy = model == DOG || model == FOX
                val thickness = when (model) { FOX -> 14f; DOG -> 10f; else -> 5.8f }
                val curl = when (model) { CAT -> -16f; TIGER -> -19f; DOG -> -10f; else -> -13f }
                SculptFur.tail(this, p, 0f, y, root, tx, limb.data[14], root - 13f,
                    curl, if (model == TIGER) 10f else -3f, thickness + ch.form.softness * 2f,
                    pal[1], if (bushy) pal[9] else pal[8], 0f, p.figurineTrail * 0.65f, striped = !bushy)
            }
        }
    }

    private fun Canvas.leg(ch: PixelCharacter, model: FigurineDynamics, side: Int, front: Boolean) {
        val palette = ch.paletteArgb
        val radius = limb.data[11]
        val leg = if (front) limb.arm(side) else limb.leg(side)
        val x = leg.rootX; val height = leg.rootY; val z = leg.rootZ
        val kx = leg.midX; val ky = leg.midY; val kz = leg.midZ
        val dx = leg.x; val dy = leg.y; val dz = leg.z
        if (model == ROBOT) polished {
            val steel = palette[6]
            // 肩壳收进机身，膝轴两端分别接上臂和踝套。
            solidOval(x - side * 2f, height, z, 9f, 10f, 10f, palette[2])
            line(x, height, z, kx, ky, kz, 8.2f, 5.5f, steel)
            line(kx, ky, kz, dx, dy - 2f, dz, 4.2f, 5.5f, palette[2])
            sph(kx, ky, kz, 6.4f, steel)
            sph(kx + side * 4f, ky, kz, 3.4f, ch.eyeArgb)
            bevel.draw(this, dx, dy, dz + 2f, radius, radius * 0.67f, 9.6f, steel, bevel = 2.4f)
            line(dx - 4f, dy, dz + 11.5f, dx + 4f, dy, dz + 11.5f, 0.9f, 0.9f, ch.eyeArgb, flat = true)
        } else satin {
            val base = if (model == PANDA) palette[8] else palette[1]
            val coat = when (model) {
                FOX, CAPYBARA, PANDA -> ch.pawArgb
                BUNNY, CAT, DOG -> palette[9]
                else -> base
            }
            val boot = if (front) coat else mix(coat, SculptCanvas.OUTLINE_ARGB, 0.12f)
            val mesh = limb.mesh
            // 从胸腔、骨盆内部向外展开，肩窄而纵长，后腿在膝上保留更宽的肌肉。
            val muscle = radius * when {
                front -> 1.25f
                model == BUNNY -> 1.68f
                model == CAPYBARA -> 1.52f
                else -> 1.39f
            }
            val inset = x - side * (if (front) 1.4f else 3.6f)
            val deep = inset - side * muscle * 0.5f
            val root = if (front) z else z + 2f
            mesh.start()
            val hip = if (front) base else palette[1]
            mesh.section(this, deep, height - muscle * 1.24f, root, 0f, 1f, 0f, 0f, 0f, hip)
            if (model == PANDA && !front) {
                // 白色后躯顺着臀峰包住腿根，黑色从大腿前缘斜向后方延伸到脚背。
                mesh.section(this, inset - side, height - 3.6f, root, 0f, 1f, 0.18f,
                    muscle * 0.94f, muscle * 1.06f, hip)
            } else {
                mesh.section(this, (inset + deep) * 0.5f, height - muscle * 0.62f, root,
                    0f, 1f, 0f, muscle * 0.86f, muscle, hip)
            }
            mesh.section(this, inset, height, root, 0f, 1f, 0f, muscle, muscle * 1.15f, base)
            mesh.section(this, (inset + kx) * 0.5f, (height + ky) * 0.5f, (root + kz) * 0.5f,
                kx - inset, max(radius, ky - height), kz - root, muscle * 0.94f, muscle * 1.06f, base)
            mesh.section(this, kx, ky, kz, dx - x, max(radius, dy - height), dz - z,
                radius * 1.04f, radius * (if (front) 1.08f else 1.2f), base, true)
            // 腕部和跗部收细，脚跟后弯。提爪时让弯曲逐渐随骨段展平。
            val upright = ((dy - ky) / radius).coerceIn(0f, 1f)
            val heel = radius * upright * (if (front) 0.08f else 0.27f)
            mesh.section(this, (kx + dx) * 0.5f, (ky + dy) * 0.5f, (kz + dz) * 0.5f - heel,
                dx - kx, max(radius, dy - ky), dz - kz, radius * 0.8f, radius * 0.9f, mix(base, boot, 0.54f))
            mesh.section(this, dx, dy, dz, 0f, 1f, 0f, radius * 0.89f, radius, boot)
            paw(model, front, dx, dy, dz, radius, boot, palette[9])
        }
        val left = side < 0
        val joint = if (front) { if (left) "elbowL" else "elbowR" } else if (left) "kneeL" else "kneeR"
        val tip = if (front) { if (left) "pawL" else "pawR" } else if (left) "footL" else "footR"
        anchors.place(this, joint, kx, ky, kz)
        anchors.place(this, tip, dx, dy, dz)
    }

    /** 掌背包住脚踝，趾端嵌进掌面。掌垫和趾尖共享落地高度。 */
    private fun Canvas.paw(
        model: FigurineDynamics, front: Boolean, x: Float, y: Float, z: Float,
        radius: Float, boot: Int, light: Int,
    ) {
        val reach = when {
            model == BUNNY && !front -> 1.64f
            model == CAPYBARA -> 1.29f
            else -> 1.15f
        }
        val width = radius * when (model) {
            TIGER, LION, DOG -> 1.1f
            CAPYBARA, FOX -> 0.96f
            else -> 1.04f
        }
        solidOval(x, y, z + radius * 0.12f, width, radius * 0.67f, radius * reach, boot)
        val toe = mix(boot, light, if (model == PANDA || model == FOX) 0.11f else 0.2f)
        val sideToe = mix(boot, SculptCanvas.OUTLINE_ARGB, if (front) 0.07f else 0.09f)
        for (i in -1..1) {
            val offset = abs(i) * 0.06f
            solidOval(x + i * width * 0.52f, y + radius * (0.17f + offset),
                z + radius * (reach - 0.18f - offset * 2f), width * (0.49f - offset),
                radius * (0.5f - offset), radius * 0.57f, if (i == 0) toe else sideToe)
        }
    }
}
