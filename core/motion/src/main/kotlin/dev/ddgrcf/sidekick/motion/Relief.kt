package dev.ddgrcf.sidekick.motion

import dev.ddgrcf.sidekick.motion.SculptCanvas.Basis3
import dev.ddgrcf.sidekick.motion.SculptCanvas.Canvas
import dev.ddgrcf.sidekick.motion.SculptCanvas.mix
import dev.ddgrcf.sidekick.stack.QuadTarget
import dev.ddgrcf.sidekick.stack.Slices

/**
 * 从左沿到中线手绘半幅零件。每个符号同时指定色槽和实体高度，
 * 空隙能看见底壳，沟槽保留侧壁。编译时合并共面体素，轮廓只构建一次。
 */
internal enum class Relief(vararg rows: String) {
    VENT(
        "..-++++++++",
        ".+#========",
        "-=+--------",
        "+#:oooooooo",
        "+=:########",
        "+=:--------",
        "+=:oooooooo",
        "+=:========",
        "+=:--------",
        "+#-oooooooo",
        "-++----gggg",
        ".-===++*@@@",
        "..---------",
    ),
    COIL(
        ".....-+++",
        "...-+=##=",
        "..+#=---:",
        ".-#+:ogg*",
        ".+=:g*=#=",
        "-=::*=---",
        "+#og=-:g*",
        "+#g*#-g*@",
        "==**=-*@#",
        "+=g*+-g**",
        "++og=-:gg",
        "-+::++---",
        ".++:g*===",
        ".-++:ogg*",
        "..-==---:",
        "...-++==+",
        ".....----",
    ),
    PORT(
        ".-+++++++++",
        "+#========+",
        "==--:::---=",
        "+-:g****g:+",
        "+-g*oooo*g-",
        "+:g=oooo=g-",
        "+:g=oooo=g-",
        "+-g*oooo*g-",
        "=+:g****g:+",
        "+#++---+++=",
        "-+++===++--",
        ".----++----",
    ),
    BADGE(
        ".-..........",
        "-#++......-+",
        "+##=++..-+=#",
        "-==##=++=#**",
        ".-++=##+#*@#",
        ".##+--=#**@@",
        "..=##==#g***",
        "...-+#=+**gg",
        "...-+=#=+*g+",
        ".....-+#==++",
        ".......-+#==",
        ".........-+#",
        "...........-",
    ),
    PAW(
        "......++.",
        ".....=#=+",
        ".-++.=#=+",
        "+=#=++==-",
        "+=#=+.-+.",
        "-+=+...-+",
        ".--..-+**",
        "....-+*@#",
        "...-+*@@*",
        "..-+****g",
        "..+***ggg",
        "..+ggg+++",
        "...+++...",
    ),
    CROWN(
        "..........+",
        ".........=#",
        "-+......-#@",
        "+#=.....=#*",
        "+@#+...-#**",
        "-=*#-.-=#*g",
        ".=+*#=#=gg+",
        ".+#+*ggg+#=",
        ".-===++====",
        "..#+-*@@*--",
        "..+==+**+==",
        "..-++++++++",
    ),
    LOTUS(
        ".......+",
        "......-#",
        "......+#",
        ".-...+#@",
        ".=+.-=*#",
        ".+#=+#*@",
        ".+*#=#@@",
        "-+**=*@*",
        "=#=g+#**",
        "+==#+g**",
        ".+**#=gg",
        "..+gg#=+",
        "...-+=#=",
        ".....-+#",
        ".......+",
    );

    val width = rows.first().length * 2 - 1
    val height = rows.size
    val mesh = Slices(width, height, 6).apply {
        val levels = intArrayOf(0, 2, 3, 4, 5, 6, 3, 5, 6, 1)
        for ((row, pattern) in rows.withIndex()) {
            require(pattern.length * 2 - 1 == width)
            for (x in 0 until width) {
                val material = ".:-+=#g*@o".indexOf(pattern[minOf(x, width - 1 - x)])
                require(material >= 0)
                val layers = levels[material]
                for (z in 0 until layers) {
                    val color = when {
                        z == layers - 1 -> material
                        z == 0 -> 1
                        material in 6..8 -> 6
                        else -> 2
                    }
                    set(x, height - 1 - row, z, color)
                }
            }
        }
    }.compile()
}

/** 宽、高取半尺寸。原点位于零件和底壳的结合面。局部基随关节一起移动。 */
internal fun Canvas.relief(
    model: Relief, x: Float, y: Float, z: Float,
    w: Float, h: Float, d: Float, metal: Int, accent: Int,
    side: Int = 0, basis: Basis3? = null,
) {
    if (w <= 0f || h <= 0f || d <= 0f) return
    polished { reliefPainter.draw(model, x, y, z, w, h, d, metal, accent, side, basis) }
}

/** 每张画布复用一组基向量和色板，壳面、浮雕、表情共用深度缓冲与拾取编号。 */
internal class ReliefPainter(private val c: Canvas) : QuadTarget {
    private val palette = IntArray(10)
    private val right = SculptCanvas.Vec3()
    private val down = SculptCanvas.Vec3()
    private val normal = SculptCanvas.Vec3()
    private val origin = SculptCanvas.Vec3()

    fun draw(
        model: Relief, x: Float, y: Float, z: Float, w: Float, h: Float, d: Float,
        metal: Int, accent: Int, side: Int, basis: Basis3?,
    ) {
        val axis = when (side) {
            0 -> 1
            2 -> -1
            -1, 1, -2 -> 0
            else -> error("未知浮雕朝向 $side")
        }
        val nx = if (side == 1 || side == -1) side.toFloat() else 0f
        val ny = if (side == -2) -1f else 0f
        val nz = axis.toFloat()
        fun orient(v: SculptCanvas.Vec3, u: Float, t: Float, r: Float) {
            if (basis == null) v.set(u, t, r)
            else v.set(u * basis.fx + t * basis.dx + r * basis.rx,
                u * basis.fy + t * basis.dy + r * basis.ry,
                u * basis.fz + t * basis.dz + r * basis.rz)
        }
        orient(right, if (side == -2) 1f else nz, 0f, -nx)
        orient(down, 0f, if (side == -2) 0f else 1f, -ny)
        orient(normal, nx, ny, nz)
        fun eye(v: SculptCanvas.Vec3) = c.m20 * v.x + c.m21 * v.y + c.m22 * v.z
        val scale = basis?.sc ?: 1f
        if (scale <= 0f) return
        if (basis == null) origin.set(x, y, z)
        else origin.set(basis.wx(x, y, z), basis.wy(x, y, z), basis.wz(x, y, z))
        val ink = 0xFF101731.toInt()
        val snow = 0xFFFAFDFF.toInt()
        palette[1] = mix(metal, ink, 0.79f)
        palette[2] = mix(metal, ink, 0.55f)
        palette[3] = mix(metal, ink, 0.22f)
        palette[4] = metal
        palette[5] = mix(metal, snow, 0.72f)
        palette[6] = mix(accent, ink, 0.52f)
        palette[7] = accent
        palette[8] = mix(accent, snow, 0.68f)
        palette[9] = ink
        model.mesh.draw(this, palette, eye(right), eye(down), eye(normal),
            0f, 0f, d * scale * 0.5f, 2f * w * scale / model.width, 2f * h * scale / model.height, d * scale / 6f)
    }

    private fun x(a: Float, b: Float, d: Float) = origin.x + right.x * a + down.x * b + normal.x * d
    private fun y(a: Float, b: Float, d: Float) = origin.y + right.y * a + down.y * b + normal.y * d
    private fun z(a: Float, b: Float, d: Float) = origin.z + right.z * a + down.z * b + normal.z * d

    override fun face(
        ax: Float, ay: Float, az: Float, bx: Float, by: Float, bz: Float,
        cx: Float, cy: Float, cz: Float, dx: Float, dy: Float, dz: Float, color: Int,
    ) {
        c.quad(
            x(ax, ay, az), y(ax, ay, az), z(ax, ay, az), color,
            x(bx, by, bz), y(bx, by, bz), z(bx, by, bz), color,
            x(cx, cy, cz), y(cx, cy, cz), z(cx, cy, cz), color,
            x(dx, dy, dz), y(dx, dy, dz), z(dx, dy, dz), color,
        )
    }
}
