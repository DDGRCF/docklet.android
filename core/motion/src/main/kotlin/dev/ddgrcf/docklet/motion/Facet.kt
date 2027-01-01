package dev.ddgrcf.docklet.motion

import kotlin.math.cos
import kotlin.math.sin

/** 每档画布只保留一个可覆盖的顶点暂存区，所有角色和部件共用。 */
internal class FacetScratch {
    val xyz = FloatArray(Facet.entries.maxOf { it.coordinates })
    val colors = IntArray(4)
}

/** 将量化网格挂在当前关节的局部坐标系中。半径以角色设计单位给出。 */
internal fun SculptCanvas.Canvas.facet(
    mesh: Facet?, x: Float, y: Float, z: Float,
    rx: Float, ry: Float, rz: Float, base: Int, highlight: Int,
    frame: SculptCanvas.Basis3? = null, rotZ: Float = 0f,
) {
    requireNotNull(mesh) { "角色未配置切面部件" }
    if (rx <= 0f || ry <= 0f || rz <= 0f) return
    val scale = frame?.sc ?: 1f
    if (rx * sx * ry * sy * scale * scale < 6.25f) {
        solidOval(x, y, z, rx, ry, rz, highlight, frame, flat = true)
        return
    }
    val colors = facets.colors
    colors[0] = base
    colors[1] = SculptCanvas.mix(base, highlight, 0.21f)
    colors[2] = SculptCanvas.mix(base, highlight, 0.56f)
    colors[3] = highlight
    val data = mesh.data
    val xyz = facets.xyz
    val cs = cos(rotZ)
    val sn = sin(rotZ)
    var i = 0
    while (i < mesh.coordinates) {
        val dx = data[i + 1] * (rx / 127f)
        val dy = data[i + 2] * (ry / 127f)
        val u = x + dx * cs - dy * sn
        val v = y + dx * sn + dy * cs
        val w = z + data[i + 3] * (rz / 127f)
        val wx = frame?.wx(u, v, w) ?: u
        val wy = frame?.wy(u, v, w) ?: v
        val wz = frame?.wz(u, v, w) ?: w
        xyz[i++] = pxOf(wx, wy, wz)
        xyz[i++] = pyOf(wx, wy, wz)
        xyz[i++] = pzOf(wx, wy, wz)
    }
    // 一个顶点只投影一次。关节可镜像，沿用画布的双面深度测试。
    i++
    while (i < data.size) {
        val a = (data[i++].toInt() and 255) * 3
        val b = (data[i++].toInt() and 255) * 3
        val c = (data[i++].toInt() and 255) * 3
        val band = data[i++].toInt()
        val color = colors[band]
        queueTriangle(
            xyz[a], xyz[a + 1], xyz[a + 2], color,
            xyz[b], xyz[b + 1], xyz[b + 2], color,
            xyz[c], xyz[c + 1], xyz[c + 2], color,
            flat = band == 3, alpha = 1f, outlineTag = true,
        )
    }
}
