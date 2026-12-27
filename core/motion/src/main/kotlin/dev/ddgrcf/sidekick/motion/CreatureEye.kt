package dev.ddgrcf.sidekick.motion

import dev.ddgrcf.sidekick.motion.SculptCanvas.Basis3
import dev.ddgrcf.sidekick.motion.SculptCanvas.Canvas
import dev.ddgrcf.sidekick.motion.SculptCanvas.OUTLINE_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.PUPIL_DARK_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.WHITE_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.mix

/** 眼眶保留在颅骨上，虹膜、瞳孔、角膜反射分别在眼球弧面的不同深度。 */
internal fun Canvas.creatureEye(
    frame: Basis3, rx: Float, ry: Float, color: Int, gazeX: Float, gazeY: Float, slit: Float,
    glint: Facet? = null,
) {
    val depth = rx * 0.55f
    fun lens(x: Float, y: Float, height: Float, w: Float, h: Float, d: Float, tint: Int) {
        solidOval(x * rx, y * ry, height * depth, w * rx, h * ry, d * depth, tint, frame, flat = true)
    }
    val x = (gazeX * 0.18f).coerceIn(-0.24f, 0.24f)
    val y = (gazeY * 0.16f).coerceIn(-0.22f, 0.22f)
    val upper = mix(OUTLINE_ARGB, color, 0.48f)
    lens(0f, 0f, 0f, 1f, 1f, 1f, OUTLINE_ARGB)
    lens(x * 0.7f, y, 0.63f, 0.79f, 0.84f, 0.5f, upper)
    lens(x * 0.7f, y + 0.19f, 0.83f, 0.72f, 0.63f, 0.41f, color)
    lens(x, y - 0.09f, 1.04f, slit, 0.63f, 0.28f, PUPIL_DARK_ARGB)
    if (glint == null) {
        lens(x - 0.23f, y - 0.36f, 1.32f, 0.229f, 0.25f, 0.12f, WHITE_ARGB)
    } else {
        facet(glint, (x - 0.23f) * rx, (y - 0.36f) * ry, 1.32f * depth,
            0.28f * rx, 0.31f * ry, 0.16f * depth, mix(color, WHITE_ARGB, 0.8f), WHITE_ARGB, frame)
    }
    lens(x + 0.32f, y + 0.38f, 1.2f, 0.111f, 0.135f, 0.11f, mix(color, WHITE_ARGB, 0.67f))
}

/** 法线由头骨前向和从中心向外的径向合成，透视侧转时眼睑与眼球一起变窄。 */
internal fun Basis3.socket(x: Float, y: Float, z: Float, forward: Float): Basis3 {
    val radial = kotlin.math.sqrt(1f - forward * forward)
    val side = if (z < 0f) -radial else radial
    return Basis3(wx(x, y, z), wy(x, y, z), wz(x, y, z),
        fx * side - rx * forward, fy * side - ry * forward, fz * side - rz * forward,
        dx, dy, dz,
        fx * forward + rx * side, fy * forward + ry * side, fz * forward + rz * side, sc)
}
