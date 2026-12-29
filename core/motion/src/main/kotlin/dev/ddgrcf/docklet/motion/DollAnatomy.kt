package dev.ddgrcf.docklet.motion

import dev.ddgrcf.docklet.motion.FigurineDynamics.*
import dev.ddgrcf.docklet.motion.SculptCanvas.Canvas
import dev.ddgrcf.docklet.motion.SculptCanvas.OUTLINE_ARGB
import dev.ddgrcf.docklet.motion.SculptCanvas.WHITE_ARGB
import dev.ddgrcf.docklet.motion.SculptCanvas.mix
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
        val panda = Skull(floatArrayOf(0f, 15f, 27f, 34f, 38f, 40f, 41f, 39f, 32f, 21f, 0f),
            floatArrayOf(0f, 15f, 24f, 29f, 32f, 34f, 34f, 33f, 28f, 19f, 0f))
        val capybara = Skull(floatArrayOf(0f, 14f, 23f, 29f, 32f, 34f, 35f, 34f, 31f, 22f, 0f),
            floatArrayOf(0f, 12f, 20f, 27f, 30f, 33f, 36f, 37f, 34f, 25f, 0f))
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
    PANDA -> Skull.panda
    CAPYBARA -> Skull.capybara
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
        PANDA -> 14.8f
        CAPYBARA -> 23f
        LION, DOG -> 16f
        TIGER -> 14.6f
        FOX -> 11.4f
        CAT -> 11.5f
        else -> 13.8f
    }
    val snout = SculptFur.snoutDepth(model)
    if (model == CAPYBARA) {
        // 鼻梁从两眼之间向前延伸，宽吻下缘在下颌内收。
        val brown = pal[6]
        var previous = FurRing(0f, y - 7f, 28f, 6f, 5f, base)
        fun bridge(row: Int, dy: Float, w: Float, front: Float, color: Int) {
            val next = FurRing(0f, y + dy, 30f, w, front - 30f, color)
            skin(model, FurRegion.SNOUT, row, previous, next)
            previous = next
        }
        bridge(0, -3f, 12f, 42f, mix(base, brown, 0.42f))
        bridge(1, 4f, 18f, 49f, mix(brown, pal[2], 0.14f))
        bridge(2, 11f, width, 53f, brown)
        bridge(3, 18f, width, 52f, mix(brown, pal[8], 0.22f))
        bridge(4, 23f, 19f, 48f, pal[8])
        bridge(5, 27f, 11f, 39f, pal[6])
        bridge(6, 26f, 0f, 30f, pal[6])
        return
    }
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
        PANDA -> 27f; CAPYBARA -> 23f; LION -> 26f; TIGER -> 25f; DOG -> 24f; CAT -> 21f; FOX -> 20f; else -> 22f
    }
    val hips = 2.2f * ch.form.softness + when (model) {
        PANDA -> 29f; LION, TIGER -> 26f; DOG -> 25f; CAT -> 24f; FOX -> 22f; else -> 28f
    }
    val lean = limb.data[6]
    val hip = limb.data[5]
    val waist = lean * 0.52f + hip * 0.48f
    val mid = pose.balanceY * 2f
    val air = pose.resting(1.2f, 1.8f) * sin(pose.animSec * 2.4f)
    var ring = FurRing(lean, y - 10f, mid, 8f, 8f, low)
    fun row(i: Int, x: Float, offset: Float, z: Float, w: Float, d: Float, color: Int) {
        val next = FurRing(x, y + offset, z, w, d, color, light)
        skin(model, FurRegion.CHEST, i, ring, next)
        ring = next
    }
    row(0, lean, 4f, mid, rib * 0.73f, 15f, low)
    row(1, lean, 13f, mid, rib * 0.92f, 17.7f + air * 0.58f, if (model == PANDA) pal[8] else fur)
    row(2, lean, 22f, mid, rib, 21f + air, fur)
    // 从髋上收回腹线，腹底留在膝盖附近。屈腿时两侧大腿仍能包入腰身。
    row(3, waist, 31f, 0f, hips * 0.95f, 21.6f + air * 0.5f, fur)
    row(4, hip, 37f, -0.6f, hips * 0.88f, 19.1f, fur)
    row(5, hip, 42f, -1.4f, hips * 0.63f, 13.7f, low)
    row(6, hip, 45.5f, -2f, 0f, 0f, low)
    if (model == TIGER) {
        // 腰纹跟着胸廓和髋宽，避免转身时条纹浮在收窄后的腿外。
        for (s in -1..1 step 2) {
            line(lean + s * rib * 0.8f, y + 22f, mid + (21f + air) * 0.6f,
                waist + s * hips * 0.93f, y + 30f, 4.6f, 1.8f, 0.68f, pal[8])
            line(waist + s * hips * 0.81f, y + 31f, 11.4f,
                hip + s * hips * 0.86f, y + 37f, 3.4f, 1.6f, 0.54f, pal[8])
        }
    }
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
                x * 0.62f, y + 34f - i * 3f, 22.6f - i * 1.2f + lift * 0.4f,
                x * 0.037f, 0.08f, 1f, 4.2f, edge, soft, i + s * 3)
        }
    }
}

/** 耳背向后鼓起，耳缘翻向前方。下缘逐渐收回颅骨，拖动耳心时耳根保持贴合。 */
internal fun Canvas.earBowl(ch: PixelCharacter, model: FigurineDynamics, side: Int, r: Float) {
    part = side.toByte()
    val ear = limb.ear(side)
    val x = ear.x; val y = ear.y; val z = ear.z
    val pal = ch.paletteArgb
    val panda = model == PANDA
    val base = when (model) {
        PANDA, TIGER -> pal[8]
        LION -> pal[1]
        else -> pal[6]
    }
    val high = if (panda) 0xFF53576A.toInt() else mix(pal[2], WHITE_ARGB, 0.46f)
    val inner = if (panda) 0xFF896973.toInt() else mix(pal[3], 0xFFFFA89B.toInt(), 0.72f)
    val deep = mix(inner, pal[8], if (panda) 0.74f else 0.52f)
    val ry = r * when (model) { CAPYBARA -> 1.15f; TIGER -> 1.05f; else -> 0.97f }
    val turn = side * if (panda) 0.27f else 0.41f
    val inward = (ear.rootX - x) * 0.76f
    val down = (ear.rootY - y - ry * 0.52f).coerceIn(-0.32f * r, r * 0.68f)
    val back = (ear.rootZ - z) * 0.8f
    var radius = 0f
    var height = -r * 0.83f
    var old = base
    var oldRoot = base
    fun tone(top: Int, root: Int, i: Int) =
        if (top == root) top else mix(top, root, 0.5f + forward[i] * 0.5f)
    fun ring(w: Float, dz: Float, color: Int, root: Int = color) {
        val depth = r * dz
        fun tuck(v: Float) = max(0f, v + 0.2f).let { it * it * 0.7f }
        fun edgeX(u: Float, v: Float, h: Float) = x + u * r + tuck(v) * inward + h * turn
        fun edgeY(v: Float) = y + v * (ry + max(0f, v) * down)
        fun edgeZ(u: Float, v: Float, h: Float) = z + (h - u * r * turn) * (1f - 0.48f * tuck(v)) + tuck(v) * back
        var i = 0
        var inside = tone(old, oldRoot, i)
        var outside = tone(color, root, i)
        while (i < SIDES) {
            val j = (i + 2) % SIDES
            val u = horizontal[i] * radius; val v = forward[i] * radius
            val a = horizontal[j] * radius; val b = forward[j] * radius
            val p = horizontal[i] * w; val q = forward[i] * w
            val k = horizontal[j] * w; val l = forward[j] * w
            val nextInside = tone(old, oldRoot, j)
            val nextOutside = tone(color, root, j)
            quad(edgeX(u, v, height), edgeY(v), edgeZ(u, v, height), inside,
                edgeX(a, b, height), edgeY(b), edgeZ(a, b, height), nextInside,
                edgeX(k, l, depth), edgeY(l), edgeZ(k, l, depth), nextOutside,
                edgeX(p, q, depth), edgeY(q), edgeZ(p, q, depth), outside)
            inside = nextInside
            outside = nextOutside
            i += 2
        }
        radius = w
        height = depth
        old = color
        oldRoot = root
    }
    ring(0.56f, -0.71f, base)
    ring(0.87f, -0.44f, base)
    ring(1f, -0.06f, base)
    // 上耳缘迎光，折入耳窝后转暗，耳根留一层柔和的反光。
    val rim = if (panda) pal[6] else pal[1]
    ring(0.95f, 0.31f, rim)
    ring(0.79f, 0.58f, high, rim)
    ring(0.66f, 0.59f, mix(inner, high, 0.24f), inner)
    ring(0.52f, 0.33f, mix(inner, deep, 0.64f), mix(inner, WHITE_ARGB, 0.12f))
    ring(0.35f, 0.18f, deep, inner)
    ring(0f, 0.13f, deep)
    if (model == TIGER) solidOval(x - turn * r * 0.8f, y, z - r * 0.78f, r * 0.4f, r * 0.35f, r * 0.13f, pal[9])
    val cx = x + turn * r * 0.43f
    for (i in -1..1) {
        furLock(cx + i * r * 0.18f + inward * 0.5f, y + r * 0.55f, z + r * 0.49f + back * 0.5f,
            cx + i * r * 0.27f, y - r * (0.15f - abs(i) * 0.19f), z + r * (0.37f - i * turn * 0.26f),
            0f, 0f, 1f, r * 0.13f, inner, high, i + side * 4)
    }
    anchors.place(this, if (side < 0) "earL" else "earR", cx, y - ry * 0.34f, z + r * 0.37f)
    part = 0
}
