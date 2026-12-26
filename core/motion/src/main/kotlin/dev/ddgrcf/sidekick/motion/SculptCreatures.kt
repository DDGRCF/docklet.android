package dev.ddgrcf.sidekick.motion

import dev.ddgrcf.sidekick.motion.SculptCanvas.Basis3
import dev.ddgrcf.sidekick.motion.SculptCanvas.CREAM_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.Canvas
import dev.ddgrcf.sidekick.motion.SculptCanvas.GOLD_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.OUTLINE_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.PUPIL_DARK_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.SKY_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.Vec3
import dev.ddgrcf.sidekick.motion.SculptCanvas.WHITE_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.YELLOW_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.mix
import kotlin.math.*

/** 各物种共用投影和动作目标，关节随各自的游动、挥翼或步态运动。 */
internal object SculptCreatures {
    fun drawAzureDragon(c: Canvas, ch: PixelCharacter, pose: StackPose) =
        drawSerpentDragon(c, ch, pose, DragonFlight.AZURE)

    fun drawEmberDragon(c: Canvas, ch: PixelCharacter, pose: StackPose) =
        drawSerpentDragon(c, ch, pose, DragonFlight.EMBER)

    fun drawFrostDragon(c: Canvas, ch: PixelCharacter, pose: StackPose) =
        drawSerpentDragon(c, ch, pose, DragonFlight.FROST)

    fun drawStormDragon(c: Canvas, ch: PixelCharacter, pose: StackPose) =
        drawSerpentDragon(c, ch, pose, DragonFlight.STORM)

    private fun drawSerpentDragon(
        c: Canvas, ch: PixelCharacter, pose: StackPose,
        path: DragonFlight,
    ) {
        val pal = ch.paletteArgb
        val body = pal[1]
        val hi = pal[2]
        val belly = pal[9]
        val fin = pal[7]
        val horn = pal[5]
        val eye = ch.eyeArgb
        val t = pose.animSec
        val segs = path.joints
        val thick = path.thickness
        val speed = path.speed
        val roar = pose.surprisedMouth || pose.fxMark == "fire"
        val reach = maxOf(pose.depth, pose.reach)
        val recoil = maxOf(-pose.depth, pose.compress)
        val drive = reach - recoil
        val wave = t * speed * 4.6f
        val scene = pose.scene
        val cruise = if (scene?.action == SceneAction.GLIDE) scene.intensity else 0f
        val bank = if (scene?.action == SceneAction.BANK) scene.intensity else 0f
        val spine = c.dragon
        spine.solve(c, path, pose)
        val pts = spine.points
        val look = spine.look
        val turnIn = spine.turnIn
        // 从头颈向尾端传递腹向。切线只读取同一帧已经约束好长度的关节。
        val down = Vec3(0f, 1f, 0f)
        val forward = Vec3()
        val frames = Array(segs) { i ->
            val a = pts[maxOf(i - 1, 0)]
            val d = pts[minOf(i + 1, segs - 1)]
            forward.set(a.x - d.x, a.y - d.y, a.z - d.z)
            val b = Basis3.transport(pts[i], forward, down)
            down.set(b.dx, b.dy, b.dz)
            b
        }

        // 戏珠龙珠（太极/盘龙时位于路径中心发光）
        if (path == DragonFlight.FROST || path == DragonFlight.EMBER) {
            val pearlX = if (path == DragonFlight.EMBER) -14f else 0f
            val pearlY = sin(t * 2.2f) * 6f * pose.motionScale - (if (path == DragonFlight.EMBER) 8f else 0f)
            val pearlZ = 10f - 22f * (cruise + bank)
            val pearlCol = if (path == DragonFlight.EMBER) GOLD_ARGB else SKY_ARGB
            c.glowSph(pearlX, pearlY, pearlZ, 19f, pearlCol, 0.36f)
            c.sph(pearlX, pearlY, pearlZ, 8.2f, pearlCol, rimStrength = 0.55f)
            c.sph(pearlX - 2.6f, pearlY - 2.6f, pearlZ + 6f, 2.8f, WHITE_ARGB, flat = true)
        }

        // 1. 雷龙背周微弱电弧
        if (path == DragonFlight.STORM) {
            for (k in 2 until segs - 4 step 5) {
                val p0 = pts[k]; val p1 = pts[k + 2]
                val jitter = sin(t * 18f + k * 2.7f) * 10f * pose.motionScale
                c.line(p0.x, p0.y - 10f, p0.z, (p0.x + p1.x) * 0.5f + jitter, (p0.y + p1.y) * 0.5f - 18f, (p0.z + p1.z) * 0.5f, 1.4f, 0.9f, SKY_ARGB, WHITE_ARGB, flat = true)
            }
        }

        // 相邻横截面共享顶点，腹甲和背鳍随同一截面的法线转向。
        val radial = DragonSpine.radial
        val lateral = DragonSpine.lateral
        var prev = spine.ringA
        var curr = spine.ringB
        val form = ch.form
        val tip = mix(fin, if (path == DragonFlight.EMBER) YELLOW_ARGB else WHITE_ARGB, 0.56f)
        for (i in frames.indices.reversed()) {
            val s = i.toFloat() / (segs - 1)
            val r = (15.4f - 7f * s - 3.2f * s * s) * thick * (1f + 0.15f * form.strength)
            val b = frames[i]
            // 相邻环上的鳞排错开半格，脊线和腹缘固定。
            val stagger = if (i % 2 == 0) 0.08716f else -0.08716f
            for (j in curr.indices) {
                val shift = if (j in 4..8 || j in 10..14) stagger else 0f
                val x = if (j % 2 == 0) r * 0.063f else -r * 0.063f
                val y = (radial[j] - shift * lateral[j]) * r
                val z = (lateral[j] + shift * radial[j]) * r
                curr[j].set(b.wx(x, y, z), b.wy(x, y, z), b.wz(x, y, z))
            }
            if (i < frames.lastIndex) for (j in curr.indices) {
                val k = (j + 1) % curr.size
                val a = prev[j]
                val d = curr[k]
                val f = curr[j]
                val e = prev[k]
                if (j == 3 || j == 15) {
                    c.line(a.x, a.y, a.z, f.x, f.y, f.z, r * 0.062f, r * 0.069f, horn, tip)
                }
                val underside = j < 3 || j >= 15
                if (form.radiance > 0f && (j == 4 || j == 13) && i % 2 == 0) {
                    val pulse = 1f + 0.28f * sin(wave - s * 9f)
                    c.sph(f.x, f.y, f.z, r * 0.09f * form.radiance * pulse, eye, flat = true)
                    c.glowSph(f.x, f.y, f.z, r * 0.38f * form.radiance, eye, 0.43f)
                }
                if (underside) {
                    val shadow = mix(belly, horn, 0.32f)
                    c.quad(a.x, a.y, a.z, shadow, e.x, e.y, e.z, shadow,
                        d.x, d.y, d.z, belly, f.x, f.y, f.z, belly)
                    c.line(a.x, a.y, a.z, e.x, e.y, e.z, r * 0.029f, r * 0.029f,
                        mix(belly, body, 0.29f), flat = true)
                } else {
                    val base = mix(body, pal[8], 0.43f)
                    val edge = mix(body, hi, 0.63f + radial[j] * 0.24f)
                    val u = (radial[j] + radial[k]) * r * 0.043f
                    val v = (lateral[j] + lateral[k]) * r * 0.043f
                    val nx = b.dx * u + b.rx * v
                    val ny = b.dy * u + b.ry * v
                    val nz = b.dz * u + b.rz * v
                    val lip = if (j == 3 || j == 14) mix(fin, horn, 0.68f) else mix(hi, WHITE_ARGB, 0.41f)
                    // 背光侧被身体遮住，仍封住截面，急转露出的部分保留浅浮雕。
                    if (r < 8f || nx * c.m20 + ny * c.m21 + nz * c.m22 < -0.4f) {
                        c.scaleFacet(a, e, d, f, nx, ny, nz, edge, base, lip)
                    } else {
                        if (j in 7..10) c.polished { scalePlate(a, e, d, f, nx, ny, nz, base, edge, lip) }
                        else c.scalePlate(a, e, d, f, nx, ny, nz, base, edge, lip)
                    }
                }
            }
            val swap = prev
            prev = curr
            curr = swap

            if (i % 2 == 1 && i < segs - 2) {
                val ripple = sin(wave - s * 7f) * pose.resting(0.14f, 0.03f)
                val h = -r * (1.73f + form.reach * 0.56f + ripple - 0.40f * reach - 0.32f * pose.rest + 0.18f * recoil)
                val x = -r * (0.9f + 0.38f * reach)
                val z = r * (pose.balanceX * 0.36f + ripple)
                val a = prev[DragonSpine.SIDES / 2]
                val d = frames[i + 2]
                c.polished { crest(path, b, a, d, x, h, z, r, body, fin, tip) }
            }

            if (i == 5 || i == 14) for (side in -1..1 step 2) {
                val front = i == 5
                val lift = if (!front) 0f else if (side < 0) pose.pawL else pose.pawR
                val paddle = sin(wave - i * 0.37f + side) * pose.resting(3f, 0.6f)
                val extend = if (front) 17f * drive + 1.9f * lift else -4f * drive
                val elbow = -7f + 0.45f * extend
                val tuck = cruise + bank * 0.5f + side * turnIn * 0.5f
                val wrist = -13f + extend + paddle + side * pose.stride * 5f - 5f * tuck
                val y = r + 9f - lift * 2f - 3f * pose.rest - 4f * tuck
                val z = side * (r + 7f + lift + reach * 4f)
                c.localLine(b, 0f, r * 0.38f, side * r * 0.65f, elbow, y - 5f, z * 0.8f, r * 0.36f, r * 0.27f, body)
                c.localLine(b, elbow, y - 5f, z * 0.8f, wrist, y, z, r * 0.27f, r * 0.21f, hi)
                c.localSph(b, wrist, y, z, r * 0.28f, body)
                c.localLine(b, elbow, y - 5.5f, z * 0.8f, elbow - 5f, y - 9f, z * 0.82f,
                    r * 0.23f, 0.32f, fin, tip)
                for (claw in -1..2) {
                    val spread = (claw - 0.5f) * (3.2f + 1.2f * reach)
                    val knuckle = wrist + 4.1f - abs(spread) * 0.46f
                    c.localLine(b, wrist, y, z, knuckle, y + 2.6f, z + spread, 2.2f, 1.55f, hi, horn)
                    c.localLine(b, knuckle, y + 2.6f, z + spread, knuckle + 1.6f, y + 6.4f,
                        z + spread * 1.08f, 1.45f, 0.23f, horn, WHITE_ARGB)
                }
                if (front) c.anchors.place(c, if (side < 0) "pawL" else "pawR",
                    b.wx(wrist, y, z), b.wy(wrist, y, z), b.wz(wrist, y, z))
            }
        }

        // 3. 火焰凤尾状龙尾簇（复用末节连续平行输运标架向后舒展，零翻折）
        val tl = segs - 1
        val tb = frames[tl]
        c.localSph(tb, 0f, 0f, 0f, 5.2f * thick, body)
        val tailB = Basis3(tb.ox, tb.oy, tb.oz, -tb.fx, -tb.fy, -tb.fz, tb.dx, tb.dy, tb.dz, -tb.rx, -tb.ry, -tb.rz, 1f)
        for (k in -2..2) {
            val sway = sin(t * speed * 5.2f + k * 0.8f) * 5.5f
            val length = 24f - abs(k) * 4f + form.softness * (12f - 2f * abs(k))
            val fan = k * (6.5f + form.softness * 3.4f)
            val tx = tailB.wx(length, sway * 0.5f, fan)
            val ty = tailB.wy(length, sway * 0.5f, fan)
            val tz = tailB.wz(length, sway * 0.5f, fan)
            c.featherBlade(
                pts[tl].x, pts[tl].y, pts[tl].z, tx, ty, tz,
                width = 4.6f - abs(k) * 0.6f + form.softness * 2.1f,
                baseCol = if (k == 0) eye else fin,
                tipCol = mix(fin, WHITE_ARGB, 0.4f),
                alpha = 0.92f,
            )
        }

        val headB = Basis3.fromForward(pts[0], look, sc = 0.96f * thick,
            bankRad = 0.16f * pose.balanceX + 0.05f * sin(wave) + 0.18f * turnIn)
        DragonHead.draw(c, ch, headB, path, roar, pose)
        with(headB) {
            fun mark(name: String, x: Float, y: Float, z: Float) =
                c.anchors.place(c, name, wx(x, y, z), wy(x, y, z), wz(x, y, z))
            mark("head", 0f, -24f, 0f)
            mark("eyeL", 9.7f, -7.35f, 13.6f)
            mark("eyeR", 9.7f, -7.35f, -13.6f)
            mark("mouth", 34f, 9f, 0f)
            c.breath(pose, wx(34f, 9f, 0f), wy(34f, 9f, 0f), wz(34f, 9f, 0f),
                fx, fy, fz, cool = path == DragonFlight.AZURE)
        }
    }

    /** 棘鳍的折面从同一对脊椎长出。青龙如帆，赤龙向后卷，霜龙结晶，雷龙鳍缘折返。 */
    private fun Canvas.crest(
        path: DragonFlight, b: Basis3, base: Vec3, next: Basis3,
        x: Float, y: Float, z: Float, r: Float, body: Int, fin: Int, tip: Int,
    ) {
        val fire = path == DragonFlight.EMBER
        val crystal = path == DragonFlight.FROST
        val bolt = path == DragonFlight.STORM
        val length = if (fire) x * 1.36f else if (crystal) x * 0.60f else x
        val height = if (bolt) y * 1.06f else y
        val tx = b.wx(length, height, z)
        val ty = b.wy(length, height, z)
        val tz = b.wz(length, height, z)
        val ax = next.wx(0f, -r * 0.92f, 0f)
        val ay = next.wy(0f, -r * 0.92f, 0f)
        val az = next.wz(0f, -r * 0.92f, 0f)
        val deep = mix(body, fin, 0.26f)
        for (s in -1..1 step 2) {
            val lx = if (crystal) length else length * (if (bolt) 0.32f else 0.65f)
            val ly = height * 0.46f - r * 0.52f
            val lz = z * 0.5f + r * s * (if (crystal) 0.28f else 0.15f)
            val mx = b.wx(lx, ly, lz)
            val my = b.wy(lx, ly, lz)
            val mz = b.wz(lx, ly, lz)
            tri(base.x, base.y, base.z, deep, ax, ay, az, deep, mx, my, mz, fin)
            tri(base.x, base.y, base.z, fin, mx, my, mz, fin, tx, ty, tz, tip)
            if (bolt || fire) {
                val notch = if (bolt) 0.57f else 0.27f
                val nx = ax + (tx - ax) * notch + b.fx * r * 0.28f
                val ny = ay + (ty - ay) * notch + b.fy * r * 0.28f
                val nz = az + (tz - az) * notch + b.fz * r * 0.28f
                tri(mx, my, mz, tip, nx, ny, nz, fin, tx, ty, tz, tip)
                tri(ax, ay, az, deep, mx, my, mz, tip, nx, ny, nz, fin)
            } else {
                tri(mx, my, mz, tip, ax, ay, az, deep, tx, ty, tz, fin)
            }
        }
        localLine(b, 0f, -r * 0.9f, 0f, length, height, z, r * 0.14f, 0.34f, fin, tip)
    }

    // -------------------------------------------------------------------------
    // 2. 锦鲤（亚鲹科游动：稳头甩尾 + 透明蝴蝶扇鳍 + 红白墨三色花纹）
    // -------------------------------------------------------------------------
    fun drawKoi(c: Canvas, ch: PixelCharacter, pose: StackPose) =
        SculptKoi(c, ch, pose).draw()

    // -------------------------------------------------------------------------
    // 3. 赤凤（完全重塑：优雅 S 颈 + 三层羽翼非对称扇翅 + 孔雀焰尾丝带）
    // -------------------------------------------------------------------------
    fun drawPhoenix(c: Canvas, ch: PixelCharacter, pose: StackPose) =
        PhoenixRig(c, ch, pose).draw()

    // -------------------------------------------------------------------------
    // 4. 灵鹿
    // -------------------------------------------------------------------------
    fun drawSpiritDeer(c: Canvas, ch: PixelCharacter, pose: StackPose) =
        SculptSpiritDeer(c, ch, pose).draw()

    // -------------------------------------------------------------------------
    // 5. 九尾灵狐（完全重塑：优雅狐姿 + 真实三层错相 9 条丰盈火尖狐尾 + 绕体狐火）
    // -------------------------------------------------------------------------
    private val tailFan = arrayOf(
        // 尾尖位置、外弧偏移、毛束宽度。低处一对朝镜头前卷。
        floatArrayOf(72f, 40f, 23f, 5f, 20f, 12f),
        floatArrayOf(84f, 4f, -7f, 8f, 5f, 13f),
        floatArrayOf(73f, -37f, -20f, 8f, -8f, 13f),
        floatArrayOf(43f, -66f, -30f, 12f, -12f, 13f),
        floatArrayOf(0f, -77f, -40f, 0f, -4f, 14f),
    )

    /** 股骨从髋部向前折到膝，胫骨折回跗关节，脚掌前伸着地。 */
    private fun Canvas.foxHaunch(ch: PixelCharacter, pose: StackPose, breath: Float, s: Int) {
        val fur = ch.paletteArgb[1]
        val dark = mix(fur, ch.paletteArgb[4], 0.64f)
        val light = mix(fur, ch.paletteArgb[9], 0.68f)
        val x = s * (19.2f + ch.form.strength * 1.8f)
        val step = -s * pose.stride * 5f
        val lift = max(0f, -s * pose.stepLift) * 6f
        val knee = 9f + step * 0.56f
        var prev = FurRing(x * 0.6f, 29f + breath, -0.6f, 0f, 0f, dark)
        fun section(i: Int, cx: Float, y: Float, z: Float, w: Float, d: Float, color: Int) {
            val next = FurRing(cx, y, z, w, d, color, light)
            skin(FigurineDynamics.NINE_TAIL_FOX, FurRegion.LEG, i, prev, next)
            prev = next
        }
        section(0, x * 0.84f, 33f + breath, knee * 0.53f, 7.2f, 10.8f, fur)
        section(1, x, 39f - lift * 0.2f, knee, 9.1f, 13.1f, fur)
        section(2, x + s, 46f - lift * 0.48f, knee - 3.7f, 9.4f, 15.6f, fur)
        section(3, x, 52f - lift * 0.8f, step - 1.5f, 7.75f, 13.2f, dark)
        section(4, x, 56f - lift, step - 1f, 6.5f, 11.86f, dark)
        section(5, x, 59.5f - lift, step + 3.9f, 6.3f, 13.1f, light)
        section(6, x, 62f - lift, step + 4f, 3.7f, 11f, dark)
        section(7, x, 62f - lift, step + 4f, 0f, 0f, dark)
        for (toe in -1..1) solidOval(x + toe * 3.2f, 59.8f - lift, 15.7f + step - abs(toe),
            2.3f, 2.3f, 3.4f, mix(light, ch.paletteArgb[7], 0.67f))

        // 骶骨两侧的披毛向外下方散开，在九尾分岔处收尖。
        val width = 22f + ch.form.strength * 3f
        for (i in 0..7) {
            val u = (i + 0.5f) * 0.12f
            val v = sqrt(1f - u * u)
            val y = 38f + breath
            val root = s * width * u
            val depth = -23f * v
            furLock(root * 0.83f, y - 9f, depth * 0.79f, root * 1.14f, y + 4f + 3f * u,
                depth - 0.9f, s * u, -0.17f, -v, 2.9f, dark, fur, 11 + i)
            furLock(root, y, depth, root * 0.86f + 1.5f * s, y + 14.5f - 3f * u,
                depth * 0.76f, s * u, 0.26f, -v, 3.1f, fur, light, i)
        }
    }

    fun drawNineTailFox(c: Canvas, ch: PixelCharacter, pose: StackPose) {
        val body = ch.paletteArgb[1]
        val crimson = ch.paletteArgb[7]
        val peach = ch.paletteArgb[9]
        val glow = ch.eyeArgb
        val t = pose.animSec
        val breath = sin(t * 2.4f) * 2.2f
        val flare = ch.form.crest * (5f + ch.form.bond * 3f)
        val end = if (flare > 0f) Vec3() else null
        for (k in tailFan.indices.reversed()) {
            val spec = tailFan[k]
            // 上方的长尾收势最晚。低处的卷尾靠近前爪，减小扫动范围。
            val trail = pose.figurineTrail * (0.38f + k * 0.14f)
            for (s in -1..1 step 2) {
                if (k == 4 && s < 0) continue
                val phase = k * 1.4f + s * 0.65f
                val spread = pose.resting(1f, 0.66f) * (1f + ch.form.reach * 0.095f)
                val tx = s * spec[0] * spread + sin(t * 2.1f + phase) * 5f * pose.motionScale + pose.earLag * 3f
                val ty = pose.resting(spec[1], spec[1] * 0.41f + 31f) - ch.form.reach * (5f + k)
                val base = mix(body, peach, k * 0.105f)
                SculptFur.tail(c, pose, s * 4f, 40f, -7f, tx, ty, spec[2],
                    s * spec[3], spec[4], spec[5] * (1f + ch.form.softness * 0.22f), base, crimson, phase,
                    trail, end = end)
                if (end != null) {
                    c.glowSph(end.x, end.y, end.z, flare * 1.8f, crimson, 0.44f)
                    c.featherBlade(end.x, end.y + 3f, end.z, end.x + s * flare * 0.58f, end.y - flare * 1.7f,
                        end.z, flare * 0.54f, crimson, WHITE_ARGB)
                }
            }
        }
        SculptFur.body(c, ch, pose, breath * 0.5f)
        val bellX = pose.balanceX * 5f + sin(t * 2.8f) - pose.figurineTrail * 6f
        val bellY = 21f + breath * 0.6f
        for (s in -1..1 step 2) {
            c.foxHaunch(ch, pose, breath * 0.5f, s)
            // 领毛沿胸骨向外展开，上层短绒覆盖根部，长毫随胸廓起伏。
            for (i in 0..5) {
                val u = i / 5f
                val x = s * (2f + u * 13f)
                val y = 13f - 3f * u + breath
                val z = 25f - u * u * 7f
                c.furLock(x, y, z, x + s * (3f + 5f * u), y + 23f - u * 11f, z - 1f,
                    s * u, 0f, 1f, 4.5f, mix(body, crimson, 0.26f), body, i)
                c.furLock(x, y, z + 1f, x + s * (1f + 5f * u), y + 16f - u * 9f, z + 1f,
                    s * u, 0f, 1f, 3.5f, peach, WHITE_ARGB, 11 + i)
            }
            c.line(s * 15f, 14f + breath, 19f, bellX, bellY, 30f, 2.1f, 1.7f, crimson)
            val stride = s * pose.stride
            // 双爪一起伸展时留足支撑，只有前扑、腾空才允许一起举高。
            val shared = min(pose.pawL, pose.pawR) * pose.idleWeight * (1f - abs(pose.depth))
            val paw = (if (s < 0) pose.pawL else pose.pawR) - shared * if (s < 0) 1f else 0.62f
            val lift = paw * 3.7f + max(0f, s * pose.stepLift) * 8f
            val x = s * 13f - pose.balanceX * 3f
            val y = 59f - lift
            val z = 26f + stride * 7f + pose.reach * 8f
            val wristY = y - 4f
            val wristZ = z - 2f
            c.line(s * 12f, 26f, 18f, x, wristY, wristZ, 6.2f, 3.6f, body, peach)
            c.solidOval(x, wristY, wristZ, 4.3f, 2.2f, 4.6f, crimson)
            c.solidOval(x, wristY - 1f, wristZ, 4.36f, 0.91f, 4.9f, GOLD_ARGB)
            c.solidOval(x, y - 1f, z, 5.56f, 3.78f, 6.18f, peach)
            for (toe in -1..1) c.solidOval(x + toe * 3.18f, y + 0.9f, z + 3.3f - abs(toe),
                2.31f, 2.48f, 3.65f, crimson)
            c.anchors.place(c, if (s < 0) "pawL" else "pawR", x, y, z)
        }
        c.relief(Relief.LOTUS, bellX, bellY + 2.1f, 30f, 6.84f, 8.1f, 4f, GOLD_ARGB, glow)
        c.polished {
            solidOval(bellX, bellY + 10.1f, 31f, 1.6f, 2.85f, 1.6f, GOLD_ARGB)
            solidOval(bellX, bellY + 11.7f, 31.3f, 1.21f, 1.63f, 1.4f, glow)
        }

        val turn = pose.neck.coerceIn(-0.4f, 0.4f)
        c.turnHead(turn)
        val hy = -11f + breath * 0.8f + pose.rest * 4f
        val eye = hy + 1f
        c.anchors.face(c, 0f, eye, 35f, 10.5f, 0f, hy + 11f, 44f)
        SculptFur.face(c, ch, hy, scale = 0.64f, z = 15f)
        SculptFur.ears(c, ch, FigurineDynamics.NINE_TAIL_FOX, pose, hy)
        c.line(0f, hy + 6f, 30f, 0f, hy + 10f, 42f, 8f, 4f, body, CREAM_ARGB)
        c.solidOval(0f, hy + 9f, 46f, 3.1f, 2.24f, 2.4f, PUPIL_DARK_ARGB, flat = true)
        c.line(0f, hy + 9.5f, 46f, 0f, hy + 12.8f, 44f, 1.8f, 0.4f, OUTLINE_ARGB)
        c.jewel(0f, hy - 9f, 36f, 4.2f, 6.8f, crimson)
        c.sph(-1f, hy + 8f, 48.5f, 0.76f, WHITE_ARGB, flat = true)
        for (s in -1..1 step 2) {
            for (i in 0..4) {
                val x = s * (13f - i * 1.7f)
                val y = hy + 4f + i * 2.35f
                val z = 32f + i * 0.55f
                c.furLock(x, y, z, x + 17f * s, y - 6f + i * 2f, z - 10f,
                    s * 0.48f, 0.17f * i, 1f, 3.5f - i * 0.31f, peach, body, i)
                if (i < 2) c.line(4.6f * s, hy + 10.2f + i * 0.95f, 42f, (15f + 3f * i) * s,
                    hy + 8f + i * 6f, 38f - i, 0.38f, 0.16f, mix(peach, crimson, 0.36f),
                    peach, flat = true)
                val sweep = 1f + pose.gazeX * 2f + pose.earLag * 4f
                c.furLock(s * (i * 1.85f), hy - 13.8f + i * 0.56f, 30f, sweep + s * (5f + 1.7f * i),
                    hy - 24.6f + i * 1.56f, 19f - i, 0.05f, -0.74f, 1f, 3.1f, peach, body, 19 + i)
            }
            if (c.m22 + s * c.m20 * 0.46f < 0.18f) continue
            val x = s * 10.5f
            val lift = pose.focus + pose.balanceX * s
            if (pose.rest > 0.65f || pose.blink) {
                c.line(s * 6f, eye, 35f, x, eye + 2f, 35f, 1f, 1.5f, OUTLINE_ARGB, flat = true)
                c.line(x, eye + 2f, 35f, s * 16f, eye - 1f, 32f, 1.5f, 0.8f, OUTLINE_ARGB, flat = true)
            } else {
                val socket = Basis3(x, eye, 35f, 0.9f, -s * 0.19f, -0.39f * s,
                    0.175f * s, 0.98f, -0.078f, 0.4f * s, 0f, 0.9165f)
                c.creatureEye(socket, 6.2f, 4.65f - lift * 0.5f, glow, pose.gazeX, -pose.gazeZ, 0.322f)
                c.localLine(socket, 3.8f * s, -2f, 0.5f, 7.8f * s, -4.1f, -1.1f,
                    1.98f, 0.25f, OUTLINE_ARGB)
            }
            c.line(s * 14f, eye - 2f, 34f, s * 21f, eye - 7f - lift, 26f, 1.7f, 0.5f, crimson, flat = true)
            c.line(s * 13f, eye + 6f, 33f, s * 22f, eye + 4f, 27f, 1.4f, 0.5f, crimson, flat = true)
        }
        c.turnHead(-turn)

        // 狐火在前爪外侧划弧。靠近镜头时降低高度，远离时经过尾根。
        for (i in 0..2) {
            val a = t * 1.9f + i * 2.09f
            val fx = cos(a) * 58f
            val fy = 14f + sin(a * 1.5f) * 18f + sin(a) * 16f
            val fz = sin(a) * 28f + 16f
            c.glowSph(fx, fy, fz, 13f, glow, 0.36f)
            c.featherBlade(fx, fy + 4f, fz, fx + cos(a) * -4f, fy - 14f, fz, 5.2f, glow, WHITE_ARGB, alpha = 0.88f, outlineTag = false)
            c.sph(fx, fy + 2f, fz + 2f, 3.0f, WHITE_ARGB, flat = true)
        }
    }

    // -------------------------------------------------------------------------
    // 6. 星环水母
    // -------------------------------------------------------------------------
    fun drawStarJellyfish(c: Canvas, ch: PixelCharacter, pose: StackPose) =
        SculptJellyfish(c, ch, pose).draw()
}
