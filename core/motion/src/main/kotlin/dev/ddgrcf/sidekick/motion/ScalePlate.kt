package dev.ddgrcf.sidekick.motion

import dev.ddgrcf.sidekick.motion.SculptCanvas.Canvas
import dev.ddgrcf.sidekick.motion.SculptCanvas.Vec3
import dev.ddgrcf.sidekick.motion.SculptCanvas.mix
import dev.ddgrcf.sidekick.motion.SculptCanvas.shade

/**
 * a、b 为朝尾部的后缘，d、e 为朝头部的根。鳞甲在后缘形成一枚弧尖，覆盖后一排的鳞根。
 * 两个斜面汇入脊线，暗面回接原截面。外翻、收缩时不需要在屏幕上猜测鳞缝的位置。
 */
internal fun Canvas.scalePlate(
    a: Vec3, b: Vec3, d: Vec3, e: Vec3, nx: Float, ny: Float, nz: Float,
    root: Int, enamel: Int, lip: Int, pearl: Boolean = false,
) {
    val ax = (a.x + b.x) * 0.5f
    val ay = (a.y + b.y) * 0.5f
    val az = (a.z + b.z) * 0.5f
    val dx = (d.x + e.x) * 0.5f - ax
    val dy = (d.y + e.y) * 0.5f - ay
    val dz = (d.z + e.z) * 0.5f - az
    val x = ax + dx * 0.36f + nx
    val y = ay + dy * 0.36f + ny
    val z = az + dz * 0.36f + nz
    val tx = ax - dx * 0.27f + nx * 0.81f
    val ty = ay - dy * 0.27f + ny * 0.81f
    val tz = az - dz * 0.27f + nz * 0.81f
    val rim = mix(root, enamel, 0.52f)
    val seam = shade(root, if (pearl) 0.8f else 0.69f)
    tri(a.x, a.y, a.z, seam, b.x, b.y, b.z, seam, tx, ty, tz, rim, flat = pearl)
    tri(a.x, a.y, a.z, rim, tx, ty, tz, lip, x, y, z, enamel, flat = pearl)
    tri(tx, ty, tz, rim, b.x, b.y, b.z, root, x, y, z, enamel, flat = pearl)
    tri(b.x, b.y, b.z, root, d.x, d.y, d.z, root, x, y, z, enamel, flat = pearl)
    tri(d.x, d.y, d.z, root, e.x, e.y, e.z, root, x, y, z, enamel, flat = pearl)
    tri(e.x, e.y, e.z, root, a.x, a.y, a.z, rim, x, y, z, enamel, flat = pearl)
}
