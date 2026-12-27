package dev.ddgrcf.sidekick.motion

import kotlin.math.*

/** 投影模型并收集一帧的图元。深度、材质、混合和描边统一交由 Rust 处理。 */
internal object SculptCanvas {
    // 取景和徽标使用固定设计坐标，投影时再换算为输出像素。
    const val DESIGN_SIZE = 256
    const val HALF = DESIGN_SIZE * 0.5f

    const val OUTLINE_ARGB = 0xFF1E2048.toInt()
    const val WARM_HI_ARGB = 0xFFFFF9E4.toInt()
    const val COOL_SH_ARGB = 0xFF242967.toInt()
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
        }
    }

    /** 每个线程按需创建各档画布。只画列表时不分配大图的深度、颜色和遮罩数组。 */
    class Buffer(
        val side: Int = PixelStack.RESOLUTION,
        val loadSprite: ((String) -> SpriteModel)? = null,
        private val createBatch: () -> RasterBatch = { error("当前平台未接入 Rust 头像库") },
        val createStage: (Int) -> StageBatch = { error("当前平台未接入 Rust 场景库") },
        val solveRig: (Int, FloatArray, Int) -> Unit = { _, _, _ -> error("当前平台未接入 Rust 骨架库") },
    ) {
        val jointMix = FloatArray(37)
        // 平台提供原生指令批次。各档位共用指令内存，独立预览器拥有自己的拾取数据。
        private val batch by lazy(LazyThreadSafetyMode.NONE) { acquireBuffer().createBatch() }
        private fun make(size: Int) = Canvas(Raster(size, batch))
        val canvas by lazy(LazyThreadSafetyMode.NONE) { make(side) }
        private val list by lazy(LazyThreadSafetyMode.NONE) { make(AvatarResolution.LIST.side) }
        private val thumbnail by lazy(LazyThreadSafetyMode.NONE) { make(AvatarResolution.THUMBNAIL.side) }
        val depth get() = canvas.buf.depth
        val mask get() = canvas.buf.mask
        val out get() = canvas.buf.out

        fun canvasFor(resolution: AvatarResolution) = when (resolution) {
            AvatarResolution.FULL -> canvas
            AvatarResolution.LIST -> list
            AvatarResolution.THUMBNAIL -> thumbnail
        }
    }

    class Raster(val side: Int, val batch: RasterBatch) {
        private val count = side * side
        val wx = FloatArray(8)
        val wy = FloatArray(8)
        val wz = FloatArray(8)
        val depth by lazy(LazyThreadSafetyMode.NONE) { FloatArray(count) }
        val mask by lazy(LazyThreadSafetyMode.NONE) { BooleanArray(count) }
        val out = IntArray(count)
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

    class Canvas(val buf: Raster) {
        val anchors = AvatarAnchors()
        val sequence = FloatArray(25)
        private val batch = buf.batch
        var inspection = false
        private val sideLength = buf.side
        val bevel = BeveledBox()
        val facets = FacetScratch()
        val sprite by lazy(LazyThreadSafetyMode.NONE) { SpriteModel.Scratch() }
        var detail = Facet.LENS
        val reliefPainter = ReliefPainter(this)
        var finishType = SurfaceFinish.MATTE
        val headRig = HeadRig()
        val dragon = DragonSpine()
        val furTail by lazy(LazyThreadSafetyMode.NONE) { FloatArray(SculptFur.FOX_SIZE) }
        val phoenix = PhoenixBuffer()
        val deer by lazy(LazyThreadSafetyMode.NONE) { DeerPivot() }
        val koi = SculptKoi.Scratch()
        val jellyfish = SculptJellyfish.Scratch()
        var view = ModelView.DEFAULT
        var contact = false
        var part: Byte = 0
        var parts: ByteArray? = null
        private var depthScale = 1f
        // 3×3 完整 3D 旋转矩阵（yaw → pitch → roll）
        val limb = Limb()
        var m00 = 1f; var m01 = 0f; var m02 = 0f
        var m10 = 0f; var m11 = 1f; var m12 = 0f
        var m20 = 0f; var m21 = 0f; var m22 = 1f
        var ox = HALF
        var oy = HALF
        var oz = 0f
        var sx = 1f
        var sy = 1f
        var sz = 1f
        // 临时输出：避免每像素 Pair 分配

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
            oz = 0f
            contact = false
            finishType = SurfaceFinish.MATTE
            part = 0
            batch.used = 0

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
        internal fun pzOf(x: Float, y: Float, z: Float) = oz + (m20 * x + m21 * y + m22 * z) * sz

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
            batch.begin(1, finishType, part)
            batch.put(cx); batch.put(cy); batch.put(cz); batch.put(sr)
            batch.put(col); batch.put(bellyCol ?: 0); batch.put(rimStrength); batch.flags(flat, outlineTag, bellyCol)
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
            batch.begin(2, finishType, part)
            batch.put(mx); batch.put(my); batch.put(mz); batch.put(width); batch.put(height)
            batch.put(ia); batch.put(ib); batch.put(ic); batch.put(tx); batch.put(ty); batch.put(span)
            batch.put(sx); batch.put(sy); batch.put(sz); batch.put(color); batch.flags(flat)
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
            batch.begin(3, finishType, part)
            batch.put(cx); batch.put(cy); batch.put(cz); batch.put(srx); batch.put(sry); batch.put(srz)
            batch.put(col); batch.put(bellyCol ?: 0); batch.put(rimStrength); batch.flags(flat, outlineTag, bellyCol)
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
            batch.begin(4, finishType, part)
            batch.put(cx); batch.put(cy); batch.put(cz); batch.put(srx); batch.put(sry); batch.put(srz)
            batch.put(cos(angleRad)); batch.put(sin(angleRad)); batch.put(col); batch.put(rimStrength); batch.flags(flat)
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
            batch.begin(5, finishType, part)
            batch.put(ax); batch.put(ay); batch.put(az); batch.put(dx); batch.put(dy); batch.put(dz)
            batch.put(ra); batch.put(rb); batch.put(a); batch.put(zBias * depthScale)
            batch.put(col); batch.put(colEnd); batch.put(bellyCol ?: 0); batch.flags(flat, true, bellyCol); batch.put(rimStrength)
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

            queueTriangle(ax, ay, az, c0, bx, by, bz, c1, cx, cy, cz, c2, flat, alpha, outlineTag)
        }

        internal fun queueTriangle(
            ax: Float, ay: Float, az: Float, c0: Int,
            bx: Float, by: Float, bz: Float, c1: Int,
            cx: Float, cy: Float, cz: Float, c2: Int,
            flat: Boolean, alpha: Float, outlineTag: Boolean,
        ) {
            batch.begin(0, finishType, part)
            batch.put(ax); batch.put(ay); batch.put(az); batch.put(c0)
            batch.put(bx); batch.put(by); batch.put(bz); batch.put(c1)
            batch.put(cx); batch.put(cy); batch.put(cz); batch.put(c2)
            batch.put(flat); batch.put(alpha); batch.put(outlineTag)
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
            queueTriangle(ax, ay, az, c0, pxOf(x1, y1, z1), pyOf(x1, y1, z1), pzOf(x1, y1, z1) + bias, c1,
                cx, cy, cz, c2, flat, alpha, outlineTag)
            queueTriangle(ax, ay, az, c0, cx, cy, cz, c2,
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
            batch.begin(6, finishType, part)
            batch.put(cx); batch.put(cy); batch.put(sr); batch.put(col); batch.put(alpha)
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
            batch.begin(7, finishType, part)
            batch.put(cx); batch.put(cy); batch.put(cz); batch.put(srx); batch.put(sry); batch.put(srz)
            batch.put(col); batch.put(rimCol); batch.put(alpha); batch.put(rimBoost)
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
        fun finish(dst: IntArray, outline: Boolean, maskScratch: BooleanArray? = null) {
            val bounds = batch.render(sideLength, dst, outline, contact, depthScale,
                if (inspection) buf.depth else null, maskScratch, parts)
            val left = bounds.toInt() and 65535
            val top = (bounds ushr 16).toInt() and 65535
            val right = (bounds ushr 32).toInt() and 65535
            val bottom = (bounds ushr 48).toInt()
            // 复用光栅化范围，预留外描边和一个像素的取整余量。
            val wide = sideLength > AvatarResolution.LIST.side
            val inset = if (!outline) 1 else if (wide) 3 else 2
            val unit = 1f / sideLength
            anchors.margins = AvatarMargins(
                max(0, left - inset) * unit, max(0, top - inset) * unit,
                max(0, sideLength - 1 - right - inset) * unit,
                max(0, sideLength - 1 - bottom - inset) * unit,
            )
        }
    }
}
