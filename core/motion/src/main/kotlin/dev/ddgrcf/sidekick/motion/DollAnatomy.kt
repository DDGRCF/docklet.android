package dev.ddgrcf.sidekick.motion

import dev.ddgrcf.sidekick.motion.FigurineDynamics.*
import dev.ddgrcf.sidekick.motion.SculptCanvas.Canvas
import dev.ddgrcf.sidekick.motion.SculptCanvas.OUTLINE_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.WHITE_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.mix
import kotlin.math.*

/** 毛根和皮面共用的水平环。深度轴朝前，bib 是胸口或下巴的浅色。 */
internal data class FurRing(
    val x: Float, val y: Float, val z: Float,
    val width: Float, val depth: Float, val color: Int,
    val bib: Int = color,
)

internal enum class FurRegion { SKULL, SNOUT, CHEST, LEG }

/** 宽度和纵深分别刻画额骨、颧弓与下颌角。眼窝深度由同一条剖面求得。 */
private class Skull(val widths: FloatArray, val depths: FloatArray) {
    fun front(x: Float, y: Float): Float {
        var i = 1
        while (i < height.lastIndex && height[i] < y) i++
        val f = ((y - height[i - 1]) / (height[i] - height[i - 1])).coerceIn(0f, 1f)
        val width = widths[i - 1] + (widths[i] - widths[i - 1]) * f
        val depth = depths[i - 1] + (depths[i] - depths[i - 1]) * f
        return if (width < 0.01f) 2f else 2f + depth * sqrt(max(0f, 1f - x * x / (width * width)))
    }

    companion object {
        val height = floatArrayOf(-34f, -31f, -25f, -17f, -10f, -2f, 6f, 13f, 21f, 27f, 30f)
        val tiger = Skull(floatArrayOf(0f, 15f, 26f, 33f, 37f, 39f, 40f, 38f, 31f, 19f, 0f),
            floatArrayOf(0f, 12f, 21f, 26f, 30f, 32f, 33f, 32f, 28f, 19f, 0f))
        val lion = Skull(floatArrayOf(0f, 17f, 28f, 33f, 36f, 37f, 38f, 36f, 29f, 20f, 0f),
            floatArrayOf(0f, 13f, 22f, 26f, 30f, 32f, 33f, 33f, 28f, 21f, 0f))
        val cat = Skull(floatArrayOf(0f, 14f, 25f, 33f, 36f, 37f, 39f, 36f, 26f, 16f, 0f),
            floatArrayOf(0f, 13f, 21f, 27f, 30f, 32f, 33f, 31f, 26f, 16f, 0f))
        val dog = Skull(floatArrayOf(0f, 15f, 26f, 32f, 35f, 37f, 37f, 35f, 28f, 19f, 0f),
            floatArrayOf(0f, 13f, 21f, 27f, 30f, 32f, 32f, 30f, 27f, 20f, 0f))
        val fox = Skull(floatArrayOf(0f, 12f, 22f, 29f, 34f, 37f, 40f, 34f, 23f, 12f, 0f),
            floatArrayOf(0f, 11f, 20f, 25f, 29f, 32f, 33f, 31f, 26f, 15f, 0f))
        val rabbit = Skull(floatArrayOf(0f, 13f, 23f, 28f, 32f, 35f, 37f, 37.5f, 32f, 20f, 0f),
            floatArrayOf(0f, 12f, 20f, 26f, 29f, 30f, 32f, 32f, 28f, 18f, 0f))
    }
}

private val FigurineDynamics.skull get() = when (this) {
    TIGER -> Skull.tiger
    LION -> Skull.lion
    CAT -> Skull.cat
    DOG -> Skull.dog
    FOX -> Skull.fox
    BUNNY -> Skull.rabbit
    else -> error("无对应头骨 $this")
}

internal fun FigurineDynamics.browDepth(x: Float, y: Float) = skull.front(x, y)

private const val SIDES = 32
private val horizontal = FloatArray(SIDES) { sin(it * 2f * PI.toFloat() / SIDES) }
private val forward = FloatArray(SIDES) { cos(it * 2f * PI.toFloat() / SIDES) }

internal fun Canvas.skin(model: FigurineDynamics, part: FurRegion, row: Int, a: FurRing, b: FurRing) {
    val threshold = if (part == FurRegion.CHEST) 0.71f else 0.56f
    fun bandColor(r: FurRing, t: Float) = if (r.color == r.bib) r.color
        else mix(r.color, r.bib, (t - threshold) * 5f + 0.5f)
    for (i in 0 until SIDES) {
        val j = (i + 1) % SIDES
        val u = horizontal[i]; val v = forward[i]
        val x = horizontal[j]; val z = forward[j]
        quad(a.x + a.width * u, a.y, a.z + a.depth * v, bandColor(a, v),
            a.x + a.width * x, a.y, a.z + a.depth * z, bandColor(a, z),
            b.x + b.width * x, b.y, b.z + b.depth * z, bandColor(b, z),
            b.x + b.width * u, b.y, b.z + b.depth * v, bandColor(b, v))
    }
    coatBand(model, part, row, a, b)
}

/** 整个颅面的位置和朝向由颈部骨骼驱动。鼻梁起于眼眶内侧，鼻翼在口角处收回下颌。 */
internal fun Canvas.mammalHead(ch: PixelCharacter, model: FigurineDynamics, y: Float) {
    val skull = model.skull
    val pal = ch.paletteArgb
    val rabbit = model == BUNNY
    val base = if (rabbit) mix(WHITE_ARGB, pal[2], 0.17f) else pal[1]
    val cream = if (rabbit) WHITE_ARGB else pal[9]
    val high = mix(base, pal[2], if (rabbit) 0.08f else 0.26f)
    val jaw = mix(cream, pal[4], 0.16f)
    var ring = FurRing(0f, y + Skull.height.first(), 2f, 0f, 0f, high)
    for (i in 1..Skull.height.lastIndex) {
        val skin = when (i) {
            1, 2, 7 -> high
            8 -> mix(base, jaw, 0.62f)
            9, 10 -> jaw
            else -> base
        }
        val chin = when (i) {
            6 -> mix(base, cream, if (model == FOX) 0.48f else 0.14f)
            7, 8, 9 -> cream
            else -> skin
        }
        val next = FurRing(0f, y + Skull.height[i], 2f, skull.widths[i], skull.depths[i], skin, chin)
        skin(model, FurRegion.SKULL, i - 1, ring, next)
        ring = next
    }
    val width = when (model) {
        LION, DOG -> 16f
        TIGER -> 14.6f
        FOX -> 11.4f
        CAT -> 11.5f
        else -> 13.8f
    }
    val snout = SculptFur.snoutDepth(model)
    val top = if (model == DOG || model == CAT) cream else mix(base, cream, 0.5f)
    ring = FurRing(0f, y, 28f, width * 0.36f, 6f, top)
    fun row(i: Int, offset: Float, center: Float, w: Float, front: Float, color: Int) {
        val next = FurRing(0f, y + offset, center, w * width, front - center, color)
        skin(model, FurRegion.SNOUT, i, ring, next)
        ring = next
    }
    row(0, 5f, 29f, 0.48f, 35.5f, top)
    row(1, 9f, 30f, 0.81f, snout - 0.12f, cream)
    row(2, 13f, 30f, 1f, snout, cream)
    row(3, 18f, 29.5f, 0.94f, snout - 0.45f, cream)
    row(4, 21f, 28f, 0.7f, snout - 3f, jaw)
    row(5, 24.8f, 23f, 0.22f, 27f, jaw)
    if (model == DOG || model == CAT) {
        val topY = y - if (model == DOG) 23f else 8f
        var lastY = topY
        var lastW = 0.1f
        for (i in 1..6) {
            val u = i / 6f
            val yy = topY + (y + 8f - topY) * u
            val w = 7.2f * u * u + u
            val front = model.browDepth(w, yy - y) + 0.61f
            val back = model.browDepth(lastW, lastY - y) + 0.61f
            for (s in -1..1 step 2) {
                quad(0f, lastY, model.browDepth(0f, lastY - y) + 0.7f, cream,
                    s * lastW, lastY, back, cream, s * w, yy, front, cream,
                    0f, yy, model.browDepth(0f, yy - y) + 0.7f, cream)
            }
            lastY = yy
            lastW = w
        }
    }
}

/** 肩背、胸廓、腰线和后腿根部连续缝合，呼吸只改变胸廓体积，不带动脚底。 */
internal fun Canvas.mammalBody(ch: PixelCharacter, model: FigurineDynamics, pose: StackPose, y: Float) {
    val pal = ch.paletteArgb
    val rabbit = model == BUNNY
    val fur = if (rabbit) mix(WHITE_ARGB, pal[2], 0.19f) else pal[1]
    val light = if (rabbit) WHITE_ARGB else pal[9]
    val low = mix(fur, OUTLINE_ARGB, 0.12f)
    val rib = 2f * ch.form.strength + when (model) {
        LION -> 26f; TIGER -> 25f; DOG -> 24f; CAT -> 21f; FOX -> 20f; else -> 22f
    }
    val hips = 2.2f * ch.form.softness + when (model) {
        LION, TIGER -> 26f; DOG -> 25f; CAT -> 24f; FOX -> 22f; else -> 28f
    }
    val lean = pose.balanceX * 2f
    val mid = pose.balanceY * 2f
    val air = pose.resting(1.2f, 1.8f) * sin(pose.animSec * 2.4f)
    var ring = FurRing(lean, y - 10f, mid, 8f, 8f, low)
    fun row(i: Int, x: Float, offset: Float, z: Float, w: Float, d: Float, color: Int) {
        val next = FurRing(x, y + offset, z, w, d, color, light)
        skin(model, FurRegion.CHEST, i, ring, next)
        ring = next
    }
    row(0, lean, 4f, mid, rib * 0.73f, 15f, low)
    row(1, lean, 13f, mid, rib * 0.92f, 17.7f + air * 0.58f, fur)
    row(2, lean, 22f, mid, rib, 21f + air, fur)
    row(3, lean * 0.52f, 34f, 0f, hips * 0.98f, 22f + air * 0.5f, fur)
    row(4, 0f, 44f, -1f, hips * 0.97f, 20.2f, fur)
    row(5, 0f, 52f, -2f, hips * 0.72f, 13f, low)
    row(6, 0f, 55f, -2f, 0f, 0f, low)
    if (rabbit) return
    val soft = mix(light, WHITE_ARGB, 0.7f)
    val edge = mix(light, low, 0.42f)
    for (s in -1..1 step 2) {
        for (k in 0..1) {
            val u = (k * 6.7f + 3.4f) * s
            val dy = if (model == DOG || model == FOX) 7f else 0f
            furLock(lean + u, y + 14f + dy, 20.8f + mid + air - k * 1.4f,
                u * 0.22f, y + 29f + dy - k * 4f, 24.8f + mid + air,
                s * 0.32f, 0.15f, 1f, 3.65f, edge, soft, k + s * 11)
        }
        for (i in 0..2) {
            val x = s * (5.8f + 4.9f * i)
            val lift = air + mid
            val z = 19f + lift * 0.8f - i * i * 0.81f
            furLock(lean + x, y + 16f - i, z,
                x * 0.62f, y + 40f - i * 4f, 23.4f - i * 1.2f + lift * 0.4f,
                x * 0.037f, 0.08f, 1f, 4.2f, edge, soft, i + s * 3)
        }
    }
}

/** 猫科的耳根从颅顶倾斜长出，外轮廓、后壳和耳窝是同一个曲面。 */
internal fun Canvas.earBowl(ch: PixelCharacter, model: FigurineDynamics, side: Int,
                              x: Float, y: Float, z: Float, r: Float) {
    val pal = ch.paletteArgb
    val lion = model == LION
    val base = if (lion) pal[1] else mix(pal[8], pal[1], 0.16f)
    val high = mix(pal[2], WHITE_ARGB, 0.32f)
    val inner = mix(pal[7], 0xFFE17F78.toInt(), 0.5f)
    val deep = mix(inner, pal[8], 0.43f)
    val ry = r * 1.11f
    var radius = 0f
    var height = -r * 0.56f
    var old = base
    fun ring(w: Float, dz: Float, color: Int) {
        val depth = r * dz
        var i = 0
        while (i < SIDES) {
            val j = (i + 2) % SIDES
            val u = horizontal[i]; val v = forward[i]
            val a = horizontal[j]; val b = forward[j]
            quad(x + u * r * radius, y + v * ry * radius, z + height - u * side * r * radius * 0.22f, old,
                x + a * r * radius, y + b * ry * radius, z + height - a * side * r * radius * 0.22f, old,
                x + a * r * w, y + b * ry * w, z + depth - a * side * r * w * 0.22f, color,
                x + u * r * w, y + v * ry * w, z + depth - u * side * r * w * 0.22f, color)
            i += 2
        }
        radius = w
        height = depth
        old = color
    }
    ring(0.68f, -0.47f, base)
    ring(1f, 0.04f, base)
    ring(0.94f, 0.35f, pal[1])
    ring(0.78f, 0.57f, high)
    ring(0.67f, 0.5f, inner)
    ring(0.39f, 0.25f, deep)
    ring(0f, 0.21f, deep)
    if (!lion) solidOval(x, y, z - r * 0.5f, r * 0.43f, r * 0.38f, r * 0.11f, pal[9])
    for (i in -1..1) {
        furLock(x + i * r * 0.21f, y + r * 0.57f, z + r * 0.49f,
            x + i * r * 0.38f + side * 1.4f, y - r * (0.12f + i * 0.14f), z + r * 0.5f,
            0f, 0f, 1f, 1.64f, inner, high, i + side * 4)
    }
}
