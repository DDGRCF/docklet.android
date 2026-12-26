package dev.ddgrcf.sidekick.motion

import dev.ddgrcf.sidekick.motion.SculptCanvas.Canvas
import dev.ddgrcf.sidekick.motion.SculptCanvas.OUTLINE_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.WHITE_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.mix
import kotlin.math.sqrt

/** 毛根扎在表皮，沿切向分成主束和两侧针毛。每束的分缝随局部坐标运动。 */
internal fun Canvas.furLock(
    x: Float, y: Float, z: Float, tx: Float, ty: Float, tz: Float,
    nx: Float, ny: Float, nz: Float, width: Float, color: Int, tip: Int = color, seed: Int = 0,
) {
    val dx = tx - x
    val dy = ty - y
    val dz = tz - z
    val ux = ny * dz - nz * dy
    val uy = nz * dx - nx * dz
    val uz = nx * dy - ny * dx
    val cross = ux * ux + uy * uy + uz * uz
    if (width <= 0f || cross < 1e-6f) return
    val scale = width / sqrt(cross)
    val sx = ux * scale
    val sy = uy * scale
    val sz = uz * scale
    val height = width / sqrt(nx * nx + ny * ny + nz * nz)
    val hx = nx * height
    val hy = ny * height
    val hz = nz * height
    val shift = (((seed * 109 + 13) and 255) / 255f - 0.5f) * 0.52f
    val cx = x + dx * 0.46f + hx * 0.49f + sx * shift
    val cy = y + dy * 0.46f + hy * 0.49f + sy * shift
    val cz = z + dz * 0.46f + hz * 0.49f + sz * shift
    val shadow = mix(color, OUTLINE_ARGB, 0.19f)
    val middle = mix(color, tip, 0.47f)
    val ridge = mix(middle, WHITE_ARGB, 0.14f)
    for (side in -1..1 step 2) {
        val ax = x + sx * side
        val ay = y + sy * side
        val az = z + sz * side
        val step = side * 0.79f
        val bx = cx + sx * step - hx * 0.34f
        val by = cy + sy * step - hy * 0.34f
        val bz = cz + sz * step - hz * 0.34f
        quad(x, y, z, color, ax, ay, az, shadow, bx, by, bz, middle, cx, cy, cz, ridge)
        tri(bx, by, bz, middle, tx, ty, tz, tip, cx, cy, cz, ridge)
        val split = 0.87f + side * shift * 0.46f
        val off = side * (0.38f + shift * 0.28f)
        tri(bx, by, bz, middle,
            x + dx * split + sx * off + hx * 0.23f,
            y + dy * split + sy * off + hy * 0.23f,
            z + dz * split + sz * off + hz * 0.23f, tip,
            cx + sx * step * 0.51f, cy + sy * step * 0.51f, cz + sz * step * 0.51f, ridge)
    }
}
