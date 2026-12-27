package dev.ddgrcf.sidekick.motion

import kotlin.math.*

/**
 * 384×384 原生 3D 精雕像素软栅格基础画布（纯 Kotlin，零每像素堆分配）。
 *
 * 相比旧版只支持平面圆球与单一 yaw 旋转的简易画布，本引擎支持：
 * - 完整 3D 欧拉旋转（yaw / pitch / roll）与局部 3D 正交基 [Basis3]，
 *   使龙头、鸟翼、鹿颈、鱼尾等都能严格沿运动切线方向朝向，零瞬间翻转；
 * - 7 阶冷暖 Cel 着色 + 迎光轮廓边缘高光（Rim Light）；
 * - 独立半透明混合通道（alpha-blended pass），让鱼鳍、水母伞膜、凤羽焰尾、狐火通透灵动；
 * - 3D 三角面 / 渐变丝带 / 扇形鳍片 / 密采样平滑曲线管道，彻底消除"圆球拼接感"；
 * - 选择性 1.5–2px `#1E2048` 受光彩色外描边与深度内描边。
 */
internal object SculptCanvas {
    // 取景和徽标使用固定设计坐标，投影时再换算为输出像素。
    const val DESIGN_SIZE = 256
    const val HALF = DESIGN_SIZE * 0.5f

    const val OUTLINE_ARGB = 0xFF1E2048.toInt()
    const val WARM_HI_ARGB = 0xFFFFF6D6.toInt()
    const val COOL_SH_ARGB = 0xFF28225A.toInt()
    const val RIM_WARM_ARGB = 0xFFFFFBE8.toInt()
    const val WHITE_ARGB = 0xFFFEFEFA.toInt()
    const val CREAM_ARGB = 0xFFFFF4E0.toInt()
    const val BLUSH_ARGB = 0xFFFF88AA.toInt()
    const val PINK_PAD_ARGB = 0xFFFF9EBC.toInt()
    const val DARK_MOUTH_ARGB = 0xFF721C2C.toInt()
    const val TONGUE_ARGB = 0xFFE8525C.toInt()
    const val PUPIL_DARK_ARGB = 0xFF161226.toInt()
    const val SCREEN_BG_ARGB = 0xFF1F234A.toInt()
    const val MINT_ARGB = 0xFF69F6DA.toInt()
    const val YELLOW_ARGB = 0xFFFFE56B.toInt()
    const val GOLD_ARGB = 0xFFFFC848.toInt()
    const val SKY_ARGB = 0xFF7CEBFF.toInt()
    const val HEART_ARGB = 0xFFFF6B9D.toInt()

    // 光照向量（归一化：左前上方暖主光）
    private const val LX = -0.40f
    private const val LY = -0.54f
    private const val LZ = 0.74f

    fun mix(a: Int, b: Int, t: Float): Int {
        return mixBounded(a, b, t.coerceIn(0f, 1f))
    }

    private fun mixBounded(a: Int, b: Int, c: Float): Int {
        val ar = (a ushr 16) and 0xFF
        val ag = (a ushr 8) and 0xFF
        val ab = a and 0xFF
        val br = (b ushr 16) and 0xFF
        val bg = (b ushr 8) and 0xFF
        val bb = b and 0xFF
        // c 已经限制在两端之间，通道插值也必然落在 0..255。
        val r = (ar + (br - ar) * c).toInt()
        val g = (ag + (bg - ag) * c).toInt()
        val bl = (ab + (bb - ab) * c).toInt()
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or bl
    }

    fun shade(a: Int, f: Float): Int {
        val r = (((a ushr 16) and 0xFF) * f).toInt().coerceIn(0, 255)
        val g = (((a ushr 8) and 0xFF) * f).toInt().coerceIn(0, 255)
        val b = ((a and 0xFF) * f).toInt().coerceIn(0, 255)
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    fun blendOver(dst: Int, src: Int, alpha: Float): Int {
        val a = alpha.coerceIn(0f, 1f)
        val dr = (dst ushr 16) and 0xFF
        val dg = (dst ushr 8) and 0xFF
        val db = dst and 0xFF
        val da = ((dst ushr 24) and 0xFF) / 255f
        val sr = (src ushr 16) and 0xFF
        val sg = (src ushr 8) and 0xFF
        val sb = src and 0xFF
        val outA = a + da * (1f - a)
        if (outA <= 0.001f) return 0
        val r = ((sr * a + dr * da * (1f - a)) / outA).toInt().coerceIn(0, 255)
        val g = ((sg * a + dg * da * (1f - a)) / outA).toInt().coerceIn(0, 255)
        val b = ((sb * a + db * da * (1f - a)) / outA).toInt().coerceIn(0, 255)
        return ((outA * 255f).toInt().coerceIn(0, 255) shl 24) or (r shl 16) or (g shl 8) or b
    }

    /** 轻量 3D 向量（仅用于帧头/骨骼构造，不进入每像素热循环）。 */
    class Vec3(var x: Float = 0f, var y: Float = 0f, var z: Float = 0f) {
        fun set(nx: Float, ny: Float, nz: Float): Vec3 {
            x = nx; y = ny; z = nz; return this
        }
        fun len(): Float = sqrt(x * x + y * y + z * z)
        fun normalized(): Vec3 {
            val l = len()
            return if (l > 1e-5f) Vec3(x / l, y / l, z / l) else Vec3(1f, 0f, 0f)
        }
        operator fun plus(o: Vec3) = Vec3(x + o.x, y + o.y, z + o.z)
        operator fun minus(o: Vec3) = Vec3(x - o.x, y - o.y, z - o.z)
        operator fun times(s: Float) = Vec3(x * s, y * s, z * s)
        fun dot(o: Vec3) = x * o.x + y * o.y + z * o.z
        fun cross(o: Vec3) = Vec3(y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x)
    }

    /** 局部 3D 正交标架：把局部 (lx=前, ly=下, lz=右) 变换到世界坐标。 */
    class Basis3(
        val ox: Float, val oy: Float, val oz: Float,
        val fx: Float, val fy: Float, val fz: Float,
        val dx: Float, val dy: Float, val dz: Float,
        val rx: Float, val ry: Float, val rz: Float,
        val sc: Float = 1f,
    ) {
        fun wx(lx: Float, ly: Float, lz: Float) = ox + (lx * fx + ly * dx + lz * rx) * sc
        fun wy(lx: Float, ly: Float, lz: Float) = oy + (lx * fy + ly * dy + lz * ry) * sc
        fun wz(lx: Float, ly: Float, lz: Float) = oz + (lx * fz + ly * dz + lz * rz) * sc
        fun rad(v: Float) = v * sc

        companion object {
            /** 以原点与前向切线构造稳定 3D 标架（避免竖直奇异）。 */
            fun fromForward(origin: Vec3, forward: Vec3, worldUpHint: Vec3 = Vec3(0f, -1f, 0f), sc: Float = 1f, bankRad: Float = 0f): Basis3 {
                val f = forward.normalized()
                var up = worldUpHint
                if (abs(f.dot(up)) > 0.94f) {
                    up = Vec3(0f, 0f, 1f)
                }
                // down 方向（与世界 +Y 同向：向下）
                var right = f.cross(up * -1f)
                if (right.len() < 1e-4f) right = Vec3(0f, 0f, 1f) else right = right.normalized()
                var down = right.cross(f).normalized()
                if (bankRad != 0f) {
                    val cb = cos(bankRad)
                    val sb = sin(bankRad)
                    val r2 = right * cb + down * sb
                    val d2 = down * cb - right * sb
                    right = r2; down = d2
                }
                return Basis3(
                    origin.x, origin.y, origin.z,
                    f.x, f.y, f.z,
                    down.x, down.y, down.z,
                    right.x, right.y, right.z,
                    sc,
                )
            }

            /**
             * 连续平行输运标架（Bishop Frame）：
             * 将上一节的腹向参考向量 `prevDown` 正交投影到当前切线平面，并温和向世界向下 `(0, 1, 0)` 阻尼回正，
             * 彻底消除 `abs(f.dot(up)) > 0.94` 硬切阈值导致的龙头/背鳍/龙爪 90°~180° 瞬间翻转！
             */
            fun transport(origin: Vec3, forward: Vec3, prevDown: Vec3, sc: Float = 1f): Basis3 {
                val f = forward.normalized()
                // 连续温和世界重力偏置：防止长时间飞行扭转积累，同时绝无硬跳变阈值
                val worldDown = Vec3(0f, 1f, 0f)
                val blended = prevDown * 0.88f + worldDown * 0.12f
                // Gram-Schmidt 正交化到垂直于 f 的平面
                var down = blended - f * blended.dot(f)
                if (down.len() < 1e-4f) {
                    down = prevDown - f * prevDown.dot(f)
                }
                if (down.len() < 1e-4f) {
                    down = Vec3(0f, 0f, 1f) - f * f.z
                }
                down = down.normalized()
                val right = f.cross(down).normalized()
                val orthoDown = right.cross(f).normalized()
                return Basis3(
                    origin.x, origin.y, origin.z,
                    f.x, f.y, f.z,
                    orthoDown.x, orthoDown.y, orthoDown.z,
                    right.x, right.y, right.z,
                    sc,
                )
            }
        }
    }

    // 光照色均为不透明 ARGB。透明零值标记缎面反射取回片元自身底色。
    private const val SOURCE_COLOR = 0

    /** 复用一个三角面的漫反射、反光带、高光和轮廓光。每像素只插值和混色。 */
    private class FaceLight {
        private val targets = IntArray(4)
        private val weights = FloatArray(4)
        var size = 0

        fun tint(color: Int, weight: Float) {
            targets[size] = color
            weights[size++] = weight.coerceIn(0f, 1f)
        }

        fun apply(base: Int): Int {
            var color = base
            for (i in 0 until size) {
                val target = targets[i]
                color = mixBounded(color, if (target == SOURCE_COLOR) base else target, weights[i])
            }
            return color
        }
    }

    /** 软栅格线程本地缓冲（零 GC）。 */
    class Buffer(val side: Int = PixelStack.RESOLUTION) {
        private val count = side * side
        val wx = FloatArray(8)
        val wy = FloatArray(8)
        val wz = FloatArray(8)
        val depth = FloatArray(count)
        val raw = IntArray(count)
        val lit = ByteArray(count)
        val mask = BooleanArray(count)
        val out = IntArray(count)
        val canvas = Canvas(this)
    }

    fun acquireBuffer(): Buffer = RenderPlatform.buffer()

    private val faces = arrayOf(
        intArrayOf(0, 1, 2, 3), // 前 (+Z)
        intArrayOf(5, 4, 7, 6), // 后 (-Z)
        intArrayOf(4, 0, 3, 7), // 左 (-X)
        intArrayOf(1, 5, 6, 2), // 右 (+X)
        intArrayOf(4, 5, 1, 0), // 顶 (-Y)
        intArrayOf(3, 2, 6, 7), // 底 (+Y)
    )

    class Canvas(val buf: Buffer) {
        val anchors = AvatarAnchors()
        private val sideLength = buf.side
        val bevel = BeveledBox()
        val reliefPainter = ReliefPainter(this)
        var finishType = SurfaceFinish.MATTE
        val headRig = HeadRig()
        val dragon = DragonSpine()
        val phoenix = PhoenixBuffer()
        val koi = SculptKoi.Scratch()
        val jellyfish = SculptJellyfish.Scratch()
        var view = ModelView.DEFAULT
        var contact = false
        var part: Byte = 0
        var parts: ByteArray? = null
        private var depthScale = 1f
        private var left = sideLength
        private var top = sideLength
        private var right = 0
        private var bottom = 0

        // 按图元的投影包围盒限制描边扫描范围，避免逐像素遍历透明背景。
        private fun includeBounds(x0: Int, y0: Int, x1: Int, y1: Int) {
            left = min(left, x0)
            top = min(top, y0)
            right = max(right, x1)
            bottom = max(bottom, y1)
        }

        // 3×3 完整 3D 旋转矩阵（yaw → pitch → roll）
        val limb = Limb()
        var m00 = 1f; var m01 = 0f; var m02 = 0f
        var m10 = 0f; var m11 = 1f; var m12 = 0f
        var m20 = 0f; var m21 = 0f; var m22 = 1f
        var ox = HALF
        var oy = HALF
        var sx = 1f
        var sy = 1f
        var sz = 1f
        // 临时输出：避免每像素 Pair 分配
        private var lastLit: Byte = 1

        fun reset(
            yaw: Float,
            pitch: Float = 0f,
            roll: Float = 0f,
            squash: Float = 1f,
            shakeX: Float = 0f,
            bobY: Float = 0f,
            ox: Float = HALF,
            oy: Float = HALF,
            scale: Float = 1f,
        ) {
            left = sideLength
            top = sideLength
            right = 0
            bottom = 0
            contact = false
            finishType = SurfaceFinish.MATTE
            part = 0
            parts?.fill(0)
            buf.depth.fill(-99999f)
            buf.mask.fill(false)
            buf.out.fill(0)
            // raw 只在 mask 为真时读取，每个写入遮罩的图元都会同时覆盖对应底色。
            // lit 同样只在 mask 有效时读取，所有实体写入都会更新它。

            val cy = cos(yaw + view.yaw); val sy0 = sin(yaw + view.yaw)
            val cp = cos(pitch + view.pitch); val sp = sin(pitch + view.pitch)
            val cr = cos(roll); val sr = sin(roll)
            // R = Rz(roll) * Rx(pitch) * Ry(yaw)
            val a00 = cy; val a01 = 0f; val a02 = sy0
            val a10 = sp * sy0; val a11 = cp; val a12 = -sp * cy
            val a20 = -cp * sy0; val a21 = sp; val a22 = cp * cy
            m00 = cr * a00 - sr * a10; m01 = cr * a01 - sr * a11; m02 = cr * a02 - sr * a12
            m10 = sr * a00 + cr * a10; m11 = sr * a01 + cr * a11; m12 = sr * a02 + cr * a12
            m20 = a20; m21 = a21; m22 = a22

            val sq = squash.coerceIn(0.72f, 1.28f)
            val ratio = sideLength.toFloat() / DESIGN_SIZE * view.zoom
            depthScale = ratio
            sz = scale * ratio
            sx = sz / sqrt(sq)
            sy = sz * sq
            this.ox = (ox + shakeX * 3.2f - HALF) * ratio + sideLength * (0.5f + view.panX)
            this.oy = (oy + bobY * 3.2f - HALF) * ratio + sideLength * (0.5f + view.panY)
            anchors.reset(this)
        }

        fun pxOf(x: Float, y: Float, z: Float) = ox + (m00 * x + m01 * y + m02 * z) * sx
        fun pyOf(x: Float, y: Float, z: Float) = oy + (m10 * x + m11 * y + m12 * z) * sy
        private fun pzOf(x: Float, y: Float, z: Float) = (m20 * x + m21 * y + m22 * z) * sz

        private fun celColor(base: Int, nx: Float, ny: Float, nz: Float, flat: Boolean, rimStrength: Float = 0.28f): Int {
            var color = base
            lighting(nx, ny, nz, flat, rimStrength) { target, weight ->
                color = mix(color, if (target == SOURCE_COLOR) base else target, weight)
            }
            return color
        }

        // 同一着色规则用于逐像素法线和整面法线，保持每一步混色的整数截断顺序。
        private inline fun lighting(
            nx: Float, ny: Float, nz: Float, flat: Boolean, rimStrength: Float,
            tint: (Int, Float) -> Unit,
        ) {
            if (flat) {
                lastLit = 1
                return
            }
            val ndl = nx * LX + ny * LY + nz * LZ
            // 漫反射保留色阶，亮面向奶油色收敛，避免白毛与金属亮部一起溢出。
            lastLit = when { ndl > 0.60f -> 2; ndl < 0.06f -> 0; else -> 1 }
            when {
                ndl > 0.88f -> tint(WARM_HI_ARGB, 0.26f)
                ndl > 0.68f -> tint(WARM_HI_ARGB, 0.13f)
                ndl > 0.49f -> Unit
                ndl > 0.26f -> tint(COOL_SH_ARGB, 0.09f)
                ndl > 0.03f -> tint(COOL_SH_ARGB, 0.19f)
                ndl > -0.20f -> tint(COOL_SH_ARGB, 0.31f)
                else -> tint(COOL_SH_ARGB, 0.45f)
            }
            // 光泽由局部零件指定，同一颜色也能区分毛面、烤漆与金属。
            if (finishType == SurfaceFinish.POLISHED) {
                val spec = ndl + nz
                val reflection = 2f * ny * nz
                val band = (1f - abs(reflection + 0.31f) * 5.2f).coerceAtLeast(0f)
                when {
                    reflection > 0.30f -> tint(0xFF22244A.toInt(), 0.23f)
                    band > 0f -> tint(0xFFD3F5FF.toInt(), band * 0.41f)
                }
                if (spec > 1.805f) tint(WHITE_ARGB, (spec - 1.805f) * 12f)
                if (nz < 0.34f) tint(0xFFB4F5FF.toInt(), (0.34f - nz) * 1.48f)
            } else if (finishType == SurfaceFinish.SATIN) {
                val glow = (0.78f - nz).coerceAtLeast(0f)
                if (glow > 0f) {
                    val sheen = if (ndl > 0f) WARM_HI_ARGB else 0xFFB6CDFE.toInt()
                    tint(sheen, glow * glow * (0.29f + rimStrength))
                }
                if (ndl > 0.58f) tint(SOURCE_COLOR, (ndl - 0.58f) * 0.74f)
            } else if (rimStrength > 0f) {
                val spec = ndl + nz
                if (spec > 1.79f) {
                    tint(WHITE_ARGB, (spec - 1.79f) * 13f * rimStrength)
                } else if (nz < 0.48f) {
                    tint(if (ndl < 0.04f) 0xFF9ACDF7.toInt() else RIM_WARM_ARGB,
                        (0.48f - nz) * 2.5f * rimStrength)
                }
            }
        }

        private val faceLight = FaceLight()

        fun sph(
            x: Float, y: Float, z: Float, r: Float,
            col: Int, bellyCol: Int? = null, flat: Boolean = false,
            rimStrength: Float = 0.26f, outlineTag: Boolean = true,
            zBias: Float = 0f,
        ) {
            val sr = r * (sx + sy) * 0.5f
            if (sr < 0.35f) return
            val cx = pxOf(x, y, z)
            val cy = pyOf(x, y, z)
            val cz = pzOf(x, y, z) + zBias * depthScale
            val x0 = max(2, floor(cx - sr).toInt())
            val x1 = min(sideLength - 3, ceil(cx + sr).toInt())
            val y0 = max(2, floor(cy - sr).toInt())
            val y1 = min(sideLength - 3, ceil(cy + sr).toInt())
            if (x0 > x1 || y0 > y1) return
            includeBounds(x0, y0, x1, y1)
            val r2 = sr * sr
            val d = buf.depth; val m = buf.mask; val raw = buf.raw; val lit = buf.lit; val out = buf.out
            for (py in y0..y1) {
                val dy = py - cy
                val row = py * sideLength
                val dy2 = dy * dy
                for (px in x0..x1) {
                    val dx = px - cx
                    val d2 = dx * dx + dy2
                    if (d2 > r2) continue
                    val dz = sqrt(r2 - d2)
                    val pz = cz + dz
                    val i = row + px
                    if (pz <= d[i]) continue
                    d[i] = pz
                    parts?.set(i, part)
                    m[i] = outlineTag
                    val invR = 1f / sr
                    val nx = dx * invR
                    val ny = dy * invR
                    val nz = dz * invR
                    val base = if (bellyCol != null && ny > 0.30f && nz > 0.04f) bellyCol else col
                    raw[i] = base
                    out[i] = celColor(base, nx, ny, nz, flat, rimStrength)
                    lit[i] = lastLit
                }
            }
        }

        /**
         * 实体椭球。投影矩阵的三个行向量分别表示单位球对屏幕 X、Y、深度的贡献。
         * 先求投影椭圆，再逐像素解前交点。遮挡、拾取、光照都使用同一曲面。
         */
        fun solidOval(
            x: Float, y: Float, z: Float, rx: Float, ry: Float, rz: Float, color: Int,
            basis: Basis3? = null, flat: Boolean = false,
        ) {
            if (rx <= 0f || ry <= 0f || rz <= 0f) return
            val cx = basis?.wx(x, y, z) ?: x
            val cy = basis?.wy(x, y, z) ?: y
            val cz = basis?.wz(x, y, z) ?: z
            val scale = basis?.sc ?: 1f
            val a = rx * scale
            val b = ry * scale
            val c = rz * scale
            val ux = a * (basis?.let { m00 * it.fx + m01 * it.fy + m02 * it.fz } ?: m00)
            val uy = a * (basis?.let { m10 * it.fx + m11 * it.fy + m12 * it.fz } ?: m10)
            val uz = a * (basis?.let { m20 * it.fx + m21 * it.fy + m22 * it.fz } ?: m20)
            val vx = b * (basis?.let { m00 * it.dx + m01 * it.dy + m02 * it.dz } ?: m01)
            val vy = b * (basis?.let { m10 * it.dx + m11 * it.dy + m12 * it.dz } ?: m11)
            val vz = b * (basis?.let { m20 * it.dx + m21 * it.dy + m22 * it.dz } ?: m21)
            val wx = c * (basis?.let { m00 * it.rx + m01 * it.ry + m02 * it.rz } ?: m02)
            val wy = c * (basis?.let { m10 * it.rx + m11 * it.ry + m12 * it.rz } ?: m12)
            val wz = c * (basis?.let { m20 * it.rx + m21 * it.ry + m22 * it.rz } ?: m22)
            val xx = ux * ux + vx * vx + wx * wx
            val yy = uy * uy + vy * vy + wy * wy
            val xy = ux * uy + vx * vy + wx * wy
            val xz = ux * uz + vx * vz + wx * wz
            val yz = uy * uz + vy * vz + wy * wz
            val zz = uz * uz + vz * vz + wz * wz
            val det = xx * yy - xy * xy
            if (det < 1e-8f) return
            val ia = yy / det
            val ib = -xy / det
            val ic = xx / det
            val tx = ia * xz + ib * yz
            val ty = ib * xz + ic * yz
            val span = sqrt(max(0f, zz - tx * xz - ty * yz))
            val mx = pxOf(cx, cy, cz)
            val my = pyOf(cx, cy, cz)
            val mz = pzOf(cx, cy, cz)
            val width = sx * sqrt(xx)
            val height = sy * sqrt(yy)
            val x0 = max(2, ceil(mx - width).toInt())
            val x1 = min(sideLength - 3, floor(mx + width).toInt())
            val y0 = max(2, ceil(my - height).toInt())
            val y1 = min(sideLength - 3, floor(my + height).toInt())
            if (x0 > x1 || y0 > y1) return
            includeBounds(x0, y0, x1, y1)
            val dx = 1f / sx
            val dy = 1f / sy
            val depth = buf.depth
            for (py in y0..y1) {
                val v = (py - my) * dy
                val row = py * sideLength
                for (px in x0..x1) {
                    val u = (px - mx) * dx
                    val hu = ia * u + ib * v
                    val hv = ib * u + ic * v
                    val q = 1f - u * hu - v * hv
                    if (q < 0f) continue
                    val root = sqrt(q)
                    val pz = mz + sz * (tx * u + ty * v + span * root)
                    val i = row + px
                    if (pz <= depth[i]) continue
                    val nx = span * hu - tx * root
                    val ny = span * hv - ty * root
                    val norm = 1f / sqrt(nx * nx + ny * ny + q)
                    depth[i] = pz
                    parts?.set(i, part)
                    buf.mask[i] = true
                    buf.raw[i] = color
                    buf.out[i] = celColor(color, nx * norm, ny * norm, root * norm, flat)
                    buf.lit[i] = lastLit
                }
            }
        }

        /** 世界方向对齐的 3D 椭球（支持沿局部 Basis3 任意倾斜朝向）。 */
        fun ellip(
            x: Float, y: Float, z: Float,
            erx: Float, ery: Float, erz: Float,
            col: Int, bellyCol: Int? = null, flat: Boolean = false,
            rimStrength: Float = 0.24f, outlineTag: Boolean = true,
            zBias: Float = 0f,
        ) {
            val srx = (erx * sx).coerceAtLeast(0.45f)
            val sry = (ery * sy).coerceAtLeast(0.45f)
            val srz = (erz * sz).coerceAtLeast(0.45f)
            val cx = pxOf(x, y, z)
            val cy = pyOf(x, y, z)
            val cz = pzOf(x, y, z) + zBias * depthScale
            val x0 = max(2, floor(cx - srx).toInt())
            val x1 = min(sideLength - 3, ceil(cx + srx).toInt())
            val y0 = max(2, floor(cy - sry).toInt())
            val y1 = min(sideLength - 3, ceil(cy + sry).toInt())
            if (x0 > x1 || y0 > y1) return
            includeBounds(x0, y0, x1, y1)
            val d = buf.depth; val m = buf.mask; val raw = buf.raw; val lit = buf.lit; val out = buf.out
            val invRx = 1f / srx; val invRy = 1f / sry
            for (py in y0..y1) {
                val ny = (py - cy) * invRy
                val ny2 = ny * ny
                val row = py * sideLength
                for (px in x0..x1) {
                    val nx = (px - cx) * invRx
                    val xy = nx * nx + ny2
                    if (xy > 1f) continue
                    val nz = sqrt(1f - xy)
                    val pz = cz + nz * srz
                    val i = row + px
                    if (pz <= d[i]) continue
                    d[i] = pz
                    parts?.set(i, part)
                    m[i] = outlineTag
                    val base = if (bellyCol != null && ny > 0.30f && nz > 0.04f) bellyCol else col
                    raw[i] = base
                    out[i] = celColor(base, nx, ny, nz, flat, rimStrength)
                    lit[i] = lastLit
                }
            }
        }

        /** 沿指定平面方向旋转的 2D/3D 椭圆（用于斜耳、眼睛、羽斑、泪滴焰尖）。 */
        fun tiltedEllip(
            x: Float, y: Float, z: Float,
            erx: Float, ery: Float, erz: Float,
            angleRad: Float,
            col: Int, flat: Boolean = false, rimStrength: Float = 0.22f,
        ) {
            val srx = (erx * sx).coerceAtLeast(0.45f)
            val sry = (ery * sy).coerceAtLeast(0.45f)
            val srz = (erz * sz).coerceAtLeast(0.45f)
            val cx = pxOf(x, y, z)
            val cy = pyOf(x, y, z)
            val cz = pzOf(x, y, z)
            val bound = max(srx, sry)
            val x0 = max(2, floor(cx - bound).toInt())
            val x1 = min(sideLength - 3, ceil(cx + bound).toInt())
            val y0 = max(2, floor(cy - bound).toInt())
            val y1 = min(sideLength - 3, ceil(cy + bound).toInt())
            if (x0 > x1 || y0 > y1) return
            includeBounds(x0, y0, x1, y1)
            val ca = cos(angleRad); val sa = sin(angleRad)
            val invRx = 1f / srx; val invRy = 1f / sry
            val d = buf.depth; val m = buf.mask; val raw = buf.raw; val lit = buf.lit; val out = buf.out
            for (py in y0..y1) {
                val dy = py - cy
                val row = py * sideLength
                for (px in x0..x1) {
                    val dx = px - cx
                    val ux = (dx * ca + dy * sa) * invRx
                    val uy = (-dx * sa + dy * ca) * invRy
                    val xy = ux * ux + uy * uy
                    if (xy > 1f) continue
                    val nz = sqrt(1f - xy)
                    val pz = cz + nz * srz
                    val i = row + px
                    if (pz <= d[i]) continue
                    d[i] = pz
                    parts?.set(i, part)
                    m[i] = true
                    val nx = (ux * ca - uy * sa)
                    val ny = (ux * sa + uy * ca)
                    raw[i] = col
                    out[i] = celColor(col, nx, ny, nz, flat, rimStrength)
                    lit[i] = lastLit
                }
            }
        }

        /** 在指定局部 Basis3 里画 3D 球（龙头等沿切线朝向的器官专用）。 */
        fun localSph(
            b: Basis3, lx: Float, ly: Float, lz: Float, r: Float,
            col: Int, bellyCol: Int? = null, flat: Boolean = false, rimStrength: Float = 0.24f,
        ) {
            sph(b.wx(lx, ly, lz), b.wy(lx, ly, lz), b.wz(lx, ly, lz), b.rad(r), col, bellyCol, flat, rimStrength)
        }

        /** 在局部 Basis3 里沿局部两点画平滑渐变胶囊管（龙吻、角、爪、须、颈部）。 */
        fun localLine(
            b: Basis3,
            x0: Float, y0: Float, z0: Float,
            x1: Float, y1: Float, z1: Float,
            r0: Float, r1: Float, col: Int, colEnd: Int = col, bellyCol: Int? = null,
        ) {
            line(
                b.wx(x0, y0, z0), b.wy(x0, y0, z0), b.wz(x0, y0, z0),
                b.wx(x1, y1, z1), b.wy(x1, y1, z1), b.wz(x1, y1, z1),
                b.rad(r0), b.rad(r1), col, colEnd, bellyCol,
            )
        }

        /** 渐变半径的胶囊。求连续球包络的最前交点，长杆和毛发不会出现一串球形高光。 */
        fun line(
            x0: Float, y0: Float, z0: Float,
            x1: Float, y1: Float, z1: Float,
            r0: Float, r1: Float,
            col: Int, colEnd: Int = col, bellyCol: Int? = null,
            flat: Boolean = false, rimStrength: Float = 0.24f,
            zBias: Float = 0f,
        ) {
            val ax = pxOf(x0, y0, z0)
            val ay = pyOf(x0, y0, z0)
            val az = pzOf(x0, y0, z0)
            val dx = pxOf(x1, y1, z1) - ax
            val dy = pyOf(x1, y1, z1) - ay
            val dz = pzOf(x1, y1, z1) - az
            val ra = r0 * (sx + sy) * 0.5f
            val rb = r1 * (sx + sy) * 0.5f
            val dr = rb - ra
            val a = dx * dx + dy * dy - dr * dr
            // 端面投影几乎互相包含时，退回短距离采样，避免除以接近零的系数。
            if (a < 0.5f) {
                val count = ceil(abs(dz) / min(ra, rb).coerceAtLeast(1f)).toInt().coerceIn(2, 24)
                for (i in 0..count) {
                    val t = i.toFloat() / count
                    sph(x0 + (x1 - x0) * t, y0 + (y1 - y0) * t, z0 + (z1 - z0) * t,
                        r0 + (r1 - r0) * t, if (col == colEnd) col else mix(col, colEnd, t),
                        bellyCol, flat, rimStrength, zBias = zBias)
                }
                return
            }
            val xMin = max(2, floor(ax + min(-ra, dx - rb)).toInt())
            val xMax = min(sideLength - 3, ceil(ax + max(ra, dx + rb)).toInt())
            val yMin = max(2, floor(ay + min(-ra, dy - rb)).toInt())
            val yMax = min(sideLength - 3, ceil(ay + max(ra, dy + rb)).toInt())
            if (xMin > xMax || yMin > yMax) return
            includeBounds(xMin, yMin, xMax, yMax)
            val inv = 1f / a
            val shift = dz / sqrt(a * (a + dz * dz))
            for (py in yMin..yMax) {
                val y = py - ay
                val row = py * sideLength
                for (px in xMin..xMax) {
                    val x = px - ax
                    // 沿轴线 t 的剩余半弦长平方为 q - a(t-center)²。
                    val dot = x * dx + y * dy + ra * dr
                    val center = dot * inv
                    val q = ra * ra - x * x - y * y + dot * center
                    if (q < 0f) continue
                    val t = (center + shift * sqrt(q)).coerceIn(0f, 1f)
                    val r = ra + t * dr
                    val vx = x - t * dx
                    val vy = y - t * dy
                    val zz = r * r - vx * vx - vy * vy
                    if (zz < 0f || r < 0.35f) continue
                    val vz = sqrt(zz)
                    val depth = az + dz * t + vz + zBias * depthScale
                    val i = row + px
                    if (depth <= buf.depth[i]) continue
                    val base = when {
                        bellyCol != null && vy > 0.30f * r && vz > 0.04f * r -> bellyCol
                        col == colEnd -> col
                        else -> mix(col, colEnd, t)
                    }
                    buf.depth[i] = depth
                    parts?.set(i, part)
                    buf.mask[i] = true
                    buf.raw[i] = base
                    buf.out[i] = celColor(base, vx / r, vy / r, vz / r, flat, rimStrength)
                    buf.lit[i] = lastLit
                }
            }
        }

        /** 光滑渐变 3D 三角面（羽毛、耳片、翅膜、鳍片），带 Z-buffer 与双面法线光照。 */
        fun tri(
            x0: Float, y0: Float, z0: Float, c0: Int,
            x1: Float, y1: Float, z1: Float, c1: Int,
            x2: Float, y2: Float, z2: Float, c2: Int,
            flat: Boolean = false, alpha: Float = 1f, outlineTag: Boolean = true,
            zBias: Float = 0f,
        ) {
            val ax = pxOf(x0, y0, z0); val ay = pyOf(x0, y0, z0); val az = pzOf(x0, y0, z0) + zBias * depthScale
            val bx = pxOf(x1, y1, z1); val by = pyOf(x1, y1, z1); val bz = pzOf(x1, y1, z1) + zBias * depthScale
            val cx = pxOf(x2, y2, z2); val cy = pyOf(x2, y2, z2); val cz = pzOf(x2, y2, z2) + zBias * depthScale

            rasterize(ax, ay, az, c0, bx, by, bz, c1, cx, cy, cz, c2, flat, alpha, outlineTag)
        }

        private fun rasterize(
            ax: Float, ay: Float, az: Float, c0: Int,
            bx: Float, by: Float, bz: Float, c1: Int,
            cx: Float, cy: Float, cz: Float, c2: Int,
            flat: Boolean, alpha: Float, outlineTag: Boolean,
        ) {
            val area = (bx - ax) * (cy - ay) - (cx - ax) * (by - ay)
            if (abs(area) < 0.25f) return

            // 重心坐标容差允许最多两个权重为 -0.002。小三角面按跨度向外
            // 预留两倍容差和舍入余量，大跨度仍保留完整的向外取整范围。
            val x0 = min(ax, min(bx, cx)); val x1 = max(ax, max(bx, cx))
            val y0 = min(ay, min(by, cy)); val y1 = max(ay, max(by, cy))
            val padX = 0.005f * (x1 - x0) + 0.002f
            val padY = 0.005f * (y1 - y0) + 0.002f
            val minX = max(2, max(floor(x0).toInt(), ceil(x0 - padX).toInt()))
            val maxX = min(sideLength - 3, min(ceil(x1).toInt(), floor(x1 + padX).toInt()))
            val minY = max(2, max(floor(y0).toInt(), ceil(y0 - padY).toInt()))
            val maxY = min(sideLength - 3, min(ceil(y1).toInt(), floor(y1 + padY).toInt()))
            if (minX > maxX || minY > maxY) return
            includeBounds(minX, minY, maxX, maxY)

            // 双面屏幕空间法线（面向镜头 Z>0）
            val ux = bx - ax; val uy = by - ay; val uz = bz - az
            val vx = cx - ax; val vy = cy - ay; val vz = cz - az
            var nx = uy * vz - uz * vy
            var ny = uz * vx - ux * vz
            var nz = ux * vy - uy * vx
            val nl = sqrt(nx * nx + ny * ny + nz * nz)
            if (nl < 1e-4f) {
                nx = 0f; ny = -0.2f; nz = 0.98f
            } else {
                nx /= nl; ny /= nl; nz /= nl
                if (nz < 0f) { nx = -nx; ny = -ny; nz = -nz }
            }

            val invA = 1f / area
            val opaque = alpha >= 0.99f
            val solid = c0 == c1 && c1 == c2 && opaque
            val light = faceLight
            light.size = 0
            lighting(nx, ny, nz, flat, if (opaque) 0.22f else 0.30f) { color, weight -> light.tint(color, weight) }
            val solidColor = if (solid) light.apply(c0) else 0
            val faceLit = lastLit
            val ids = parts
            val r0 = (c0 ushr 16) and 0xFF; val g0 = (c0 ushr 8) and 0xFF; val b0 = c0 and 0xFF
            val r1 = (c1 ushr 16) and 0xFF; val g1 = (c1 ushr 8) and 0xFF; val b1 = c1 and 0xFF
            val r2 = (c2 ushr 16) and 0xFF; val g2 = (c2 ushr 8) and 0xFF; val b2 = c2 and 0xFF
            val d = buf.depth; val m = buf.mask; val raw = buf.raw; val lit = buf.lit; val out = buf.out

            // 重心权重沿扫描线单调变化。某一项已经低于边界且还在减小，
            // 后面就没有覆盖点。第三项由两项相减得到，继续逐点判定以保留舍入行为。
            val rightOfAC = vy * invA <= 0f
            val rightOfAB = uy * invA >= 0f
            for (py in minY..maxY) {
                val fy = py.toFloat()
                val row = py * sideLength
                val offset1 = vx * (fy - ay)
                val offset2 = ux * (fy - ay)
                for (px in minX..maxX) {
                    val fx = px.toFloat()
                    val w1 = ((fx - ax) * vy - offset1) * invA
                    if (w1 < -0.002f) {
                        if (rightOfAC) break
                        continue
                    }
                    val w2 = (offset2 - (fx - ax) * uy) * invA
                    if (w2 < -0.002f) {
                        if (rightOfAB) break
                        continue
                    }
                    val w0 = 1f - w1 - w2
                    if (w0 < -0.002f) continue
                    val pz = w0 * az + w1 * bz + w2 * cz
                    val i = row + px
                    if (opaque) {
                        if (pz <= d[i]) continue
                        d[i] = pz
                        m[i] = outlineTag
                        if (ids != null) ids[i] = part
                        if (solid) {
                            raw[i] = c0
                            out[i] = solidColor
                            lit[i] = faceLit
                            continue
                        }
                    } else if (pz < d[i] - 3.5f) continue
                    val r = (r0 * w0 + r1 * w1 + r2 * w2).toInt()
                    val g = (g0 * w0 + g1 * w1 + g2 * w2).toInt()
                    val b = (b0 * w0 + b1 * w1 + b2 * w2).toInt()
                    // 边缘容差允许轻微外插，只有超出通道范围才需要截断。
                    val base = if ((r or g or b) ushr 8 == 0) {
                        (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                    } else {
                        (0xFF shl 24) or (r.coerceIn(0, 255) shl 16) or (g.coerceIn(0, 255) shl 8) or b.coerceIn(0, 255)
                    }
                    val shaded = light.apply(base)
                    if (opaque) {
                        raw[i] = base
                        out[i] = shaded
                        lit[i] = faceLit
                    } else {
                        if (out[i] == 0) {
                            out[i] = ((alpha * 255f).toInt().coerceIn(0, 255) shl 24) or (shaded and 0x00FFFFFF)
                            raw[i] = base
                        } else {
                            out[i] = blendOver(out[i], shaded, alpha)
                        }
                    }
                }
            }
        }

        /** 光滑四边形（由两个三角面拼接），常用于羽毛、翅片、耳片、披风丝带。 */
        fun quad(
            x0: Float, y0: Float, z0: Float, c0: Int,
            x1: Float, y1: Float, z1: Float, c1: Int,
            x2: Float, y2: Float, z2: Float, c2: Int,
            x3: Float, y3: Float, z3: Float, c3: Int,
            flat: Boolean = false, alpha: Float = 1f, outlineTag: Boolean = true,
            zBias: Float = 0f,
        ) {
            // 对角线上的两个顶点只投影一次，两面保持原有提交顺序。
            val bias = zBias * depthScale
            val ax = pxOf(x0, y0, z0); val ay = pyOf(x0, y0, z0); val az = pzOf(x0, y0, z0) + bias
            val cx = pxOf(x2, y2, z2); val cy = pyOf(x2, y2, z2); val cz = pzOf(x2, y2, z2) + bias
            rasterize(ax, ay, az, c0, pxOf(x1, y1, z1), pyOf(x1, y1, z1), pzOf(x1, y1, z1) + bias, c1,
                cx, cy, cz, c2, flat, alpha, outlineTag)
            rasterize(ax, ay, az, c0, cx, cy, cz, c2,
                pxOf(x3, y3, z3), pyOf(x3, y3, z3), pzOf(x3, y3, z3) + bias, c3, flat, alpha, outlineTag)
        }

        /** 四角直接复用身体截面的顶点，只抬高鳞心，弯曲时相邻鳞片不会开缝。 */
        fun scaleFacet(
            a: Vec3, b: Vec3, c: Vec3, d: Vec3, dx: Float, dy: Float, dz: Float,
            edge: Int, base: Int, sheen: Int, flat: Boolean = false,
        ) {
            // 鳞峰偏向后缘，用一条窄的暗面表现相邻鳞片的搭接。
            val x = (a.x + b.x) * 0.33f + (c.x + d.x) * 0.17f + dx
            val y = (a.y + b.y) * 0.33f + (c.y + d.y) * 0.17f + dy
            val z = (a.z + b.z) * 0.33f + (c.z + d.z) * 0.17f + dz
            val seam = shade(base, if (flat) 0.84f else 0.72f)
            tri(a.x, a.y, a.z, seam, b.x, b.y, b.z, seam, x, y, z, sheen, flat)
            tri(b.x, b.y, b.z, edge, c.x, c.y, c.z, base, x, y, z, sheen, flat)
            tri(c.x, c.y, c.z, base, d.x, d.y, d.z, base, x, y, z, sheen, flat)
            tri(d.x, d.y, d.z, base, a.x, a.y, a.z, edge, x, y, z, sheen, flat)
        }

        /** 半透明柔光球（狐火、星光微粒、水母内发光核、光晕）。 */
        fun glowSph(x: Float, y: Float, z: Float, r: Float, col: Int, alpha: Float = 0.45f) {
            val sr = r * (sx + sy) * 0.5f
            if (sr < 0.5f) return
            val cx = pxOf(x, y, z)
            val cy = pyOf(x, y, z)
            val x0 = max(2, floor(cx - sr).toInt())
            val x1 = min(sideLength - 3, ceil(cx + sr).toInt())
            val y0 = max(2, floor(cy - sr).toInt())
            val y1 = min(sideLength - 3, ceil(cy + sr).toInt())
            if (x0 > x1 || y0 > y1) return
            includeBounds(x0, y0, x1, y1)
            val invR = 1f / sr
            val out = buf.out
            val rgb = col and 0x00FFFFFF
            for (py in y0..y1) {
                val dy = py - cy
                val row = py * sideLength
                for (px in x0..x1) {
                    val dx = px - cx
                    val rr = sqrt(dx * dx + dy * dy) * invR
                    if (rr >= 1f) continue
                    val falloff = (1f - rr) * (1f - rr)
                    val a = (falloff * alpha).coerceIn(0f, 1f)
                    if (a < 0.015f) continue
                    val i = row + px
                    if (out[i] == 0) {
                        out[i] = ((a * 255f).toInt().coerceIn(0, 255) shl 24) or rgb
                    } else {
                        out[i] = blendOver(out[i], col, a)
                    }
                }
            }
        }

        /** 半透明椭球（用于水母通透伞膜、鱼鳍底膜），不覆盖实心内核深度。 */
        fun alphaEllip(
            x: Float, y: Float, z: Float,
            erx: Float, ery: Float, erz: Float,
            col: Int, rimCol: Int = col, alpha: Float = 0.58f,
            rimBoost: Float = 0.35f,
        ) {
            val srx = (erx * sx).coerceAtLeast(0.5f)
            val sry = (ery * sy).coerceAtLeast(0.5f)
            val srz = (erz * sz).coerceAtLeast(0.5f)
            val cx = pxOf(x, y, z)
            val cy = pyOf(x, y, z)
            val cz = pzOf(x, y, z)
            val x0 = max(2, floor(cx - srx).toInt())
            val x1 = min(sideLength - 3, ceil(cx + srx).toInt())
            val y0 = max(2, floor(cy - sry).toInt())
            val y1 = min(sideLength - 3, ceil(cy + sry).toInt())
            if (x0 > x1 || y0 > y1) return
            includeBounds(x0, y0, x1, y1)
            val invRx = 1f / srx; val invRy = 1f / sry
            val d = buf.depth; val out = buf.out; val m = buf.mask; val raw = buf.raw
            for (py in y0..y1) {
                val ny = (py - cy) * invRy
                val ny2 = ny * ny
                val row = py * sideLength
                for (px in x0..x1) {
                    val nx = (px - cx) * invRx
                    val xy = nx * nx + ny2
                    if (xy > 1f) continue
                    val nz = sqrt(1f - xy)
                    val pz = cz + nz * srz
                    val i = row + px
                    if (pz < d[i] - 3f) continue
                    val rim = (1f - nz).pow(1.6f)
                    val c = mix(col, rimCol, rim * 0.85f)
                    val litC = celColor(c, nx, ny, nz, flat = false, rimStrength = 0.38f)
                    val a = (alpha + rim * rimBoost).coerceIn(0f, 0.96f)
                    if (out[i] == 0) {
                        out[i] = ((a * 255f).toInt().coerceIn(0, 255) shl 24) or (litC and 0x00FFFFFF)
                        raw[i] = c
                        m[i] = a > 0.32f
                    } else {
                        out[i] = blendOver(out[i], litC, a)
                        if (a > 0.5f) {
                            m[i] = true
                            raw[i] = c
                        }
                    }
                }
            }
        }

        /** 优雅的 2D/3D 泪滴/羽尖形状（凤尾眼斑、狐尾绒尖、花瓣）。 */
        fun featherBlade(
            bx: Float, by: Float, bz: Float,
            tx: Float, ty: Float, tz: Float,
            width: Float,
            baseCol: Int, tipCol: Int,
            alpha: Float = 1f, flat: Boolean = false,
            outlineTag: Boolean = true,
        ) {
            val dx = tx - bx; val dy = ty - by; val dz = tz - bz
            val len = sqrt(dx * dx + dy * dy + dz * dz).coerceAtLeast(1f)
            // 垂直于羽轴且偏向 XY 展面的宽度向量
            var px = -dy / len
            var py = dx / len
            val pl = sqrt(px * px + py * py)
            if (pl < 0.05f) { px = 1f; py = 0f } else { px /= pl; py /= pl }
            val mx = bx + dx * 0.42f; val my = by + dy * 0.42f; val mz = bz + dz * 0.42f
            val midCol = mix(baseCol, tipCol, 0.46f)
            val lx = mx + px * width; val ly = my + py * width
            val rx = mx - px * width; val ry = my - py * width
            tri(bx, by, bz, baseCol, lx, ly, mz, midCol, tx, ty, tz, tipCol, flat, alpha, outlineTag)
            tri(bx, by, bz, baseCol, tx, ty, tz, tipCol, rx, ry, mz, midCol, flat, alpha, outlineTag)
        }

        /** 绘制带渐变宽度与颜色的平滑 3D 丝带（凤尾飘带、水母触手、锦鲤鳍丝、胡须）。 */
        fun ribbon(
            xs: FloatArray, ys: FloatArray, zs: FloatArray,
            count: Int,
            w0: Float, w1: Float,
            col0: Int, col1: Int,
            alpha: Float = 1f, outlineTag: Boolean = true,
            widthCurve: (Float) -> Float = { 1f },
        ) {
            if (count < 2) return
            var prevLx = 0f; var prevLy = 0f; var prevRx = 0f; var prevRy = 0f
            var prevZ = 0f; var prevCol = col0
            for (i in 0 until count) {
                val u = i.toFloat() / (count - 1)
                val tx: Float; val ty: Float
                when (i) {
                    0 -> { tx = xs[1] - xs[0]; ty = ys[1] - ys[0] }
                    count - 1 -> { tx = xs[i] - xs[i - 1]; ty = ys[i] - ys[i - 1] }
                    else -> { tx = xs[i + 1] - xs[i - 1]; ty = ys[i + 1] - ys[i - 1] }
                }
                val tl = sqrt(tx * tx + ty * ty).coerceAtLeast(0.01f)
                val nx = -ty / tl; val ny = tx / tl
                val w = (w0 + (w1 - w0) * u) * widthCurve(u)
                val lx = xs[i] + nx * w; val ly = ys[i] + ny * w
                val rx = xs[i] - nx * w; val ry = ys[i] - ny * w
                val col = mix(col0, col1, u)
                if (i > 0) {
                    quad(
                        prevLx, prevLy, prevZ, prevCol,
                        prevRx, prevRy, prevZ, prevCol,
                        rx, ry, zs[i], col,
                        lx, ly, zs[i], col,
                        flat = false, alpha = alpha, outlineTag = outlineTag,
                    )
                }
                prevLx = lx; prevLy = ly; prevRx = rx; prevRy = ry
                prevZ = zs[i]; prevCol = col
            }
        }

        /**
         * 锐利 3D 方块/体素长方体（方块机甲/动物专用）：
         * 6 个面采用独立真实面法线与平面 Cel 着色（顶面暖亮、正面明净、侧面冷暗），
         * 配合背面剔除与棱边微亮描边，呈现出极其干脆利落的方块体积感！
         */
        fun box(
            cx: Float, cy: Float, cz: Float,
            hx: Float, hy: Float, hz: Float,
            col: Int,
            topCol: Int = mix(col, WARM_HI_ARGB, 0.24f),
            sideCol: Int = shade(mix(col, COOL_SH_ARGB, 0.30f), 0.78f),
            frontCol: Int = col,
            flat: Boolean = false,
            rotX: Float = 0f,
            rotY: Float = 0f,
            rotZ: Float = 0f,
            outlineTag: Boolean = true,
            edgeHighlight: Boolean = true,
        ) {
            // 8 个局部角点
            val cx0 = cos(rotX); val sx0 = sin(rotX)
            val cy0 = cos(rotY); val sy0 = sin(rotY)
            val cz0 = cos(rotZ); val sz0 = sin(rotZ)

            val wx = buf.wx; val wy = buf.wy; val wz = buf.wz
            for (i in 0 until 8) {
                var x = if (i % 4 == 1 || i % 4 == 2) hx else -hx
                var y = if (i % 4 >= 2) hy else -hy
                var z = if (i < 4) hz else -hz
                if (rotX != 0f) {
                    val y1 = y * cx0 - z * sx0; val z1 = y * sx0 + z * cx0
                    y = y1; z = z1
                }
                if (rotY != 0f) {
                    val x1 = x * cy0 + z * sy0; val z1 = -x * sy0 + z * cy0
                    x = x1; z = z1
                }
                if (rotZ != 0f) {
                    val x1 = x * cz0 - y * sz0; val y1 = x * sz0 + y * cz0
                    x = x1; y = y1
                }
                wx[i] = cx + x; wy[i] = cy + y; wz[i] = cz + z
            }

            // 6 个面的顶点索引（CCW 朝外）与配色
            for (fi in 0 until 6) {
                val f = faces[fi]
                val a = f[0]; val b = f[1]; val cIdx = f[2]; val dIdx = f[3]
                val ax = pxOf(wx[a], wy[a], wz[a]); val ay = pyOf(wx[a], wy[a], wz[a])
                val bx = pxOf(wx[b], wy[b], wz[b]); val by = pyOf(wx[b], wy[b], wz[b])
                val cxx = pxOf(wx[cIdx], wy[cIdx], wz[cIdx]); val cyy = pyOf(wx[cIdx], wy[cIdx], wz[cIdx])
                // 屏幕空间叉积背面剔除（Y 向下，朝向镜头面满足 > 0 或反向测试）
                val crossZ = (bx - ax) * (cyy - ay) - (cxx - ax) * (by - ay)
                if (crossZ < 0.25f) continue
                val fc = when (fi) {
                    0 -> frontCol
                    4 -> topCol
                    5 -> shade(sideCol, 0.78f)
                    else -> sideCol
                }
                // 厚重块体渐变：顶面暖亮倒角，前/侧面底部略沉暗（模拟实心铸铁/厚胶玩具重力感）
                val topTint = if (edgeHighlight && fi == 4) mix(fc, WHITE_ARGB, 0.14f) else if (edgeHighlight && fi == 0) mix(fc, WARM_HI_ARGB, 0.08f) else fc
                val botTint = if (edgeHighlight) shade(mix(fc, COOL_SH_ARGB, 0.20f), 0.84f) else fc
                quad(
                    wx[a], wy[a], wz[a], topTint,
                    wx[b], wy[b], wz[b], topTint,
                    wx[cIdx], wy[cIdx], wz[cIdx], botTint,
                    wx[dIdx], wy[dIdx], wz[dIdx], botTint,
                    flat = flat, alpha = 1f, outlineTag = outlineTag,
                )
            }
            // 厚重棱线倒角高光：在正面顶棱压一道极细受光边，增强实心厚重感
            if (edgeHighlight && !flat) {
                val tx0 = wx[0]; val ty0 = wy[0]; val tz0 = wz[0]
                val tx1 = wx[1]; val ty1 = wy[1]; val tz1 = wz[1]
                val edgeCol = mix(frontCol, WHITE_ARGB, 0.34f)
                quad(
                    tx0, ty0, tz0, edgeCol,
                    tx1, ty1, tz1, edgeCol,
                    tx1, ty1 + 1.6f, tz1, topCol,
                    tx0, ty0 + 1.6f, tz0, topCol,
                    flat = true, alpha = 0.65f, outlineTag = false, zBias = 1.0f,
                )
            }
        }

        /** 在方块正前方表面绘发光像素点/矩形（LED 屏幕眼睛、微笑、按键、指示灯）。 */
        fun faceRect(
            cx: Float, cy: Float, z: Float,
            hw: Float, hh: Float,
            col: Int, flat: Boolean = true,
        ) {
            quad(
                cx - hw, cy - hh, z, col,
                cx + hw, cy - hh, z, col,
                cx + hw, cy + hh, z, col,
                cx - hw, cy + hh, z, col,
                flat = flat, alpha = 1f, outlineTag = false, zBias = 1.2f,
            )
        }

        /** 输出最终 ARGB 像素并添加受光彩色外描边 + 深度内描边。 */
        fun finish(dst: IntArray, outline: Boolean) {
            val out = buf.out
            val m = buf.mask
            val raw = buf.raw
            val lit = buf.lit
            val d = buf.depth
            // 复用光栅化范围，预留外描边和一个像素的取整余量。
            val inset = if (outline) 3 else 1
            val unit = 1f / sideLength
            anchors.margins = AvatarMargins(
                max(0, left - inset) * unit, max(0, top - inset) * unit,
                max(0, sideLength - 1 - right - inset) * unit,
                max(0, sideLength - 1 - bottom - inset) * unit,
            )
            if (dst !== out) out.copyInto(dst)
            if (!outline) return
            val n2 = sideLength * 2
            val radius = (3.4f * depthScale).roundToInt().coerceIn(2, 10)
            val stride = radius * sideLength
            val contactDepth = 4.5f * depthScale
            val limit = sideLength - radius
            val x0 = max(2, left - 2)
            val x1 = min(sideLength - 3, right + 2)
            for (y in max(2, top - 2)..min(sideLength - 3, bottom + 2)) {
                val row = y * sideLength
                for (x in x0..x1) {
                    val i = row + x
                    if (!m[i]) {
                        // 仅在完全透明区域画外描边，绝不盖住半透明鱼鳍/光晕
                        if (((dst[i] ushr 24) and 0xFF) > 120) continue
                        val ni = when {
                            m[i + sideLength] -> i + sideLength
                            m[i - 1] -> i - 1
                            m[i + 1] -> i + 1
                            m[i - sideLength] -> i - sideLength
                            m[i + n2] -> i + n2
                            m[i - 2] -> i - 2
                            m[i + 2] -> i + 2
                            m[i - n2] -> i - n2
                            else -> -1
                        }
                        if (ni != -1) {
                            val bc = raw[ni]
                            val top = (m[i + sideLength] && lit[i + sideLength].toInt() == 2) ||
                                (m[i + n2] && lit[i + n2].toInt() == 2)
                            val oc = if (top) shade(mix(bc, OUTLINE_ARGB, 0.52f), 0.72f)
                            else shade(mix(bc, OUTLINE_ARGB, 0.74f), 0.52f)
                            dst[i] = oc
                        }
                        continue
                    }
                    val z0 = d[i]
                    if (contact) {
                        // 近邻保留清晰接缝，远邻只投一层柔和阴影。近似相反的采样方向
                        // 成对相加，倾斜平面的线性深度变化相互抵消。
                        val dz = maxOf(maxOf(d[i - 1], d[i + 1]), maxOf(d[i - sideLength], d[i + sideLength])) - z0
                        if (dz > contactDepth) {
                            dst[i] = shade(out[i], if (dz > 11.5f * depthScale) 0.58f else 0.79f)
                        } else if (x >= radius && x < limit && y >= radius && y < limit) {
                            val across = if (m[i - radius] && m[i + radius]) d[i - radius] + d[i + radius] - 2f * z0 else 0f
                            val along = if (m[i - stride] && m[i + stride]) d[i - stride] + d[i + stride] - 2f * z0 else 0f
                            val occlusion = maxOf(across, along)
                            if (occlusion > contactDepth) {
                                val weight = minOf(0.19f, (occlusion - contactDepth) * 0.014f / depthScale)
                                dst[i] = mix(out[i], COOL_SH_ARGB, weight)
                            }
                        }
                    } else if ((m[i + 1] && z0 - d[i + 1] < -11.5f * depthScale) ||
                        (m[i + sideLength] && z0 - d[i + sideLength] < -11.5f * depthScale)
                    ) {
                        dst[i] = shade(mix(raw[i], OUTLINE_ARGB, 0.62f), 0.68f)
                    }
                }
            }
        }
    }
}
