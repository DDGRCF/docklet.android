package dev.ddgrcf.sidekick.motion

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** 384 像素透明场景。只写景物覆盖的部分，复用模型帧。保留实体轮廓，前景不参与关节命中。 */
internal class HabitatArt private constructor(
    private val pixels: IntArray,
    private val subject: IntArray,
    private val anchors: AvatarAnchors,
    private val actor: PixelCharacter,
    private val scene: SceneFrame,
) {
    companion object {
        private const val N = PixelStack.RESOLUTION
        private const val UNIT = N / 192
        fun draw(out: IntArray, canvas: SculptCanvas.Canvas, actor: PixelCharacter, frame: SceneFrame) {
            if (frame.visibility <= 0f) return
            // 描边完成后材质缓冲可复用。以未叠景的模型透明度合成，保留薄鳍、羽片和触须。
            val subject = canvas.buf.raw
            out.copyInto(subject, endIndex = N * N)
            HabitatArt(out, subject, canvas.anchors, actor, frame).paint()
        }
    }

    private val t = scene.clock
    private val a = scene.intensity
    private val wind = scene.parallax
    private val dusk = scene.night || scene.action == SceneAction.REST
    private val horizon = 153f + scene.elevation * 3f
    private val side = if ((actor.id.hashCode() and 1) == 0) 1f else -1f
    private var foreground = false

    // 远景在模型之后，近景只在指定区域叠加。
    private fun span(x0: Int, x1: Int, y: Int, color: Int, opacity: Float) {
        if (y !in 0 until N) return
        val start = y * N + x0.coerceIn(0, N)
        val end = y * N + x1.coerceIn(0, N)
        val alpha = (254f * opacity * scene.visibility).roundToInt().coerceIn(0, 254)
        if (alpha == 0) return
        val value = (alpha shl 24) or (color and 0xffffff)
        for (i in start until end) {
            val base = subject[i]
            val coverage = base ushr 24
            pixels[i] = when {
                foreground && coverage > 0 -> SculptCanvas.blendOver(base, value, alpha / 255f)
                coverage == 0 -> value
                coverage == 255 -> base
                else -> SculptCanvas.blendOver(value, base, coverage / 255f)
            }
        }
    }

    private fun oval(x: Float, y: Float, rx: Float, ry: Float, color: Int, opacity: Float = 1f) {
        if (rx <= 0f || ry <= 0f) return
        val cy = y * UNIT
        val h = ry * UNIT
        for (j in (cy - h).toInt()..(cy + h).toInt()) {
            val v = (j - cy) / h
            val width = rx * sqrt((1f - v * v).coerceAtLeast(0f))
            span(((x - width) * UNIT).roundToInt(), ((x + width) * UNIT).roundToInt(), j, color, opacity)
        }
    }

    /** 从顶端到基底的渐宽笔触，适用于草叶、山峰、光束和枝梢。 */
    private fun blade(x: Float, y: Float, tipX: Float, tipY: Float, width: Float, color: Int, opacity: Float = 1f) {
        val top = (tipY * UNIT).roundToInt()
        val base = (y * UNIT).roundToInt()
        if (top == base) return
        for (j in minOf(top, base)..maxOf(top, base)) {
            val f = (j - top).toFloat() / (base - top)
            val mid = tipX + (x - tipX) * f
            span(((mid - width * f) * UNIT).toInt(), ((mid + width * f) * UNIT).toInt() + 1, j, color, opacity)
        }
    }

    private fun light(x: Float, y: Float, r: Float, color: Int, opacity: Float = 1f) {
        oval(x, y, r, r * 0.24f, color, opacity)
        oval(x, y, r * 0.24f, r, color, opacity)
        oval(x, y, r * 0.36f, r * 0.36f, 0xfff8cd, opacity)
    }

    private fun paint() {
        when (scene.habitat) {
            Habitat.MEADOW, Habitat.FOREST -> clearing(scene.habitat == Habitat.FOREST)
            Habitat.SKY -> clouds()
            Habitat.POND, Habitat.REEF -> water(scene.habitat == Habitat.REEF)
            Habitat.WORKSHOP, Habitat.STUDY -> desk(scene.habitat == Habitat.WORKSHOP)
            Habitat.ORBIT -> stars()
        }
        if (a > 0f && scene.state == CompanionState.FREE) prop()
    }

    private fun clearing(forest: Boolean) {
        val far = if (dusk) 0x6c80aa else 0x95c5b2
        val green = if (dusk) 0x487480 else 0x489878
        val dx = wind * 6f
        oval(48f - dx, 60f, 15f, 15f, if (dusk) 0xf6e6ad else 0xffce79, 0.84f)
        for (i in 0..2) {
            val x = (if (i == 2) 145f else 39f + 20f * i) - dx
            val canopy = when {
                forest -> 1f
                scene.action == SceneAction.LOOKOUT || scene.action == SceneAction.FORAGE -> a
                else -> 0f
            }
            val h = (39f - i * 4f) * (1f + canopy)
            blade(x, horizon - 10, x - 5, horizon - h, 22f, far, 0.52f)
            if (canopy > 0f) {
                blade(x, horizon - 18, x, horizon - h, 13f, green, 0.78f * canopy)
                blade(x, horizon - 8, x, horizon - h * 0.66f, 17f, green, 0.82f * canopy)
            }
        }
        oval(94f - dx, horizon - 5, 77f, 17f, green, 0.8f)
        oval(94f, horizon + 3, 73f, 16f, if (dusk) 0x5a9290 else 0x9ccc75)
        oval(92f, horizon + 4, 45f, 6f, green, 0.52f)
        val grazing = scene.action == SceneAction.GRAZE
        val mouthX = anchors.x("mouth") * 192f
        val mouthY = anchors.y("mouth") * 192f
        for (i in 0..14) {
            val x = 26f + i * 9.5f + sin(3f * i) * 4f - wind * 2f
            val y = horizon + 6f + sin(i * 1.7f) * 5f
            val h = 8f + 5f * cos(i * 3.4f) + if (i < 3 || i > 11) 9f else 0f
            val lean = 2f * sin(t * 1.8f + i) - wind * 3f
            for (s in -1..1) blade(x, y, x + s * 6f + lean, y - h + abs(s) * 3f, 2.2f,
                if (s == 0) green else 0x69ac5d)
            if (i == 1 || i == 12 || i == 3) {
                val color = if (i == 3) 0xff9a94 else 0xffec9d
                oval(x + lean, y - h, 4f, 2f, color)
                oval(x + lean, y - h, 2f, 4f, color)
                oval(x + lean, y - h, 1.7f, 1.7f, 0xe28c36)
            }
        }
        if (grazing && mouthY > 119f) {
            // 嘴靠近草尖时压弯这束草，前后蹄保持可见。
            foreground = true
            val x = mouthX.coerceIn(100f, 163f)
            for (i in -2..2) {
                blade(x + i * 2, horizon + 11, x + i * 4 + 1.8f * sin(6f * t),
                    maxOf(horizon - 14, mouthY + abs(i) * 2f), 2.2f, if (i % 2 == 0) 0x378157 else 0x73b54d)
            }
            foreground = false
        }
    }

    private fun cloud(x: Float, y: Float, size: Float, shade: Int, top: Int, opacity: Float) {
        oval(x, y + 3f, size, size * 0.26f, shade, opacity)
        oval(x, y, size, size * 0.21f, top, opacity)
        oval(x - size * 0.18f, y - size * 0.16f, size * 0.39f, size * 0.35f, top, opacity)
        oval(x + size * 0.36f, y - size * 0.10f, size * 0.31f, size * 0.26f, top, opacity)
    }

    private fun clouds() {
        val ice = actor.id == "frost_dragon"
        val rain = actor.id == "storm_dragon"
        val warm = actor.id == "ember_dragon" || actor.id == "phoenix"
        val night = ice || dusk || actor.id == "cube_owl"
        val shade = when { rain -> 0x596692; night -> 0x819acd; warm -> 0xeb917b; else -> 0x81b4dc }
        val top = when { rain -> 0xa6b1d3; night -> 0xc8dcfa; warm -> 0xffdfb0; else -> 0xd2edf9 }
        val sunX = 96f + 42f * side - wind * 3f
        val sunY = 50f + scene.elevation * 3f
        if (!rain) {
            oval(sunX, sunY, 22f, 22f, if (night) 0xa6b9f2 else 0xffdaa4, 0.36f)
            oval(sunX, sunY, 16f, 16f, if (night) 0xffedc8 else 0xffb74f)
            if (night) oval(sunX + 6, sunY - 5, 13f, 13f, 0x8898c6)
        }
        for (i in 0..2) {
            val x = 42f + i * 48f - wind * 5f
            blade(x, 139f, x + 3, 108f - 15f * sin(i + 1f), 26f, shade, 0.57f)
        }
        val bank = if (scene.action == SceneAction.BANK) a else 0f
        val drift = sin(0.58f * t) * 12f - wind * 8f + bank * 11f
        if (bank > 0f) {
            cloud(137f - drift, 43f - bank * 9f, 28f, shade, top, 0.72f * bank)
            cloud(52f - drift, 127f - bank * 20f, 30f, shade, top, 0.84f * bank)
        }
        cloud(46f + drift, 76f + scene.elevation * 4, 28f, shade, top, 0.85f)
        cloud(143f + drift, 103f, 27f, shade, top, 0.92f)
        cloud(91f - wind * 7f, 143f, 68f, shade, top, 0.88f)
        if (rain || ice || night) for (i in 0..10) {
            val p = (t * (if (rain) 0.72f else 0.2f) + i * 0.31f) % 1f
            val x = 29f + i * 13f - p * (8 + wind * 6)
            if (ice || !rain) light(x, 28f + p * 100, 3.4f, 0x7eafdf)
            else blade(x, 44f + p * 90f, x + 4, 31f + p * 90f, 1f, 0x6b9dcf)
        }
        foreground = true
        val front = 96f + 42f * sin(t * 0.88f) - wind * 14f
        val pass = if (scene.action == SceneAction.GLIDE) a * 11f else 0f
        cloud(front, 155f - pass + scene.elevation * 6f, 38f, shade, top, if (actor.id == "phoenix") 0.24f else 0.62f)
        foreground = false
    }

    private fun water(reef: Boolean) {
        val dx = wind * 7f
        val tint = if (reef || dusk) 0x647cb9 else 0x409fab
        val dive = if (scene.action == SceneAction.DIVE) a else 0f
        oval(95f, 113f - dive * 11f, 77f, 44f, if (reef) 0x86b2ee else 0x89dfdf, 0.33f)
        oval(95f, 147f - dive * 5f, 73f, 13f, tint, 0.48f)
        for (i in 0..2) {
            val x = 45f + i * 46f - dx
            if (reef) {
                for (j in -1..1) blade(x, 156f, x + j * 13f + 3 * sin(t + i),
                    110f + abs(j) * 16f, 4f, if (i == 1) 0x9dc9bd else 0x877bd0)
            } else {
                oval(x, 139f + i * 6, 22f, 7f, 0x489875)
                oval(x - 3, 137f + i * 6, 18f, 4f, 0x9ad877)
                if (i == 2) for (j in -1..1) oval(x + j * 6, 145f - 4f * (1 - abs(j)), 4f, 7f, 0xffb4c5)
            }
        }
        for (i in 0..8) {
            val p = (t * 0.26f + i * 0.21f) % 1f
            val x = (if (i % 2 == 0) 35f else 143f) + sin(i + t * 1.4f) * 13f - dx
            val y = 145f - 110f * p
            val r = 2.2f + i % 4
            oval(x, y, r, r, tint, 0.85f)
            oval(x, y, r - 1, r - 1, 0xb1ecf5, 0.7f)
            oval(x - 1, y - 1, 1f, 1f, 0xffffff)
        }
        if (dive > 0f) for (i in 0..3) {
            val x = 31f + i * 45f + dx
            blade(x, 62f, x - 23f, 131f, 13f, 0x95e9ec, 0.32f * dive)
        }
        oval(88f + dx, 159f, 42f, 2f, 0x66bcd5, 0.82f)
    }

    private fun desk(machine: Boolean) {
        val dark = if (machine) 0x496b94 else 0x996345
        val trim = if (machine) 0x7da4c3 else 0xe9ac71
        val shift = 8f * wind
        for (i in 0..3) {
            val x = 30f + 10 * i - shift
            val h = 25 + (i * 11) % 20
            val ink = when (i) { 1 -> 0x60acac; 2 -> 0xe38a70; else -> trim }
            for (j in (148 - h) * UNIT..148 * UNIT) {
                val stripe = j / UNIT - (148 - h)
                span((x * UNIT).toInt(), ((x + 9) * UNIT).toInt(), j,
                    if (stripe in 4..5 || stripe in 19..20) 0xffe6b6 else ink, 0.95f)
            }
        }
        val lamp = 145f - shift
        blade(lamp, 148f, lamp + 5, 82f, 4f, dark)
        oval(lamp + 5, 97f, 15f, 14f, 0xffdb7c, 0.45f)
        oval(lamp + 5, 97f, 8f, 8f, 0xffd879)
        blade(lamp + 5, 94f, lamp + 6, 76f, 16f, trim)
        oval(lamp + 5, 94f, 16f, 3f, dark)
        oval(96f, 154f, 74f, 12f, dark)
        oval(96f, 149f, 74f, 12f, trim)
        if (machine) for (i in 0..4) light(38f + 28 * i, 159f, 3f, 0xa3ffdb)
    }

    private fun stars() {
        val x = 96f + 49f * side - wind * 6
        oval(x, 63f, 19f, 19f, 0x8787d1)
        oval(x, 61f, 18f, 16f, 0xb4b3ff)
        oval(x, 66f, 28f, 4f, 0xffbe76)
        for (i in 0..9) {
            val p = i * PI.toFloat() / 5f + 0.11f * t
            light(96f + 72f * cos(p) - wind * 9, 94f + 67f * sin(p), 3.8f + sin(2f * t + i),
                if (i % 2 == 0) 0x9e8fff else 0xefab63)
        }
    }

    private fun prop() {
        val s = scene.seconds
        val x = scene.propX(actor.id)
        val y = scene.propY()
        foreground = true
        when (scene.action) {
            SceneAction.PLAY -> {
                oval(x, y, 9f, 9f, 0xca543c, a)
                oval(x, y - 2, 8f, 7f, 0xff9451, a)
                oval(x - 3, y - 4, 3f, 2f, 0xffedc3, a)
            }
            SceneAction.SNIFF, SceneAction.FORAGE, SceneAction.LOOKOUT -> {
                val tip = x + 10f + 3f * sin(s * 3)
                blade(x, y + 1f, tip + 1f, y - 14, 5.5f, 0x99582c, a)
                blade(x, y, tip, y - 13, 4f, 0xd89044, a)
                oval(x - 4, y - 4, 7f, 4f, 0x99582c, a)
                oval(x - 4, y - 4, 6f, 3f, 0xf8bd52, a)
            }
            SceneAction.READ, SceneAction.TINKER -> {
                if (scene.action == SceneAction.READ) {
                    // 展开的两页有一条共同书脊，中缝低于两侧书页。
                    for (i in -35..35) {
                        val u = abs(i) / 35f
                        val top = 143f - 6f * sin(2.6f * u)
                        val left = (x.toInt() + i) * UNIT
                        for (j in 0..19 * UNIT) {
                            val line = j / UNIT
                            val ink = when {
                                line >= 16 || abs(i) >= 34 -> 0xad5346
                                abs(i) <= 1 -> 0xc99b63
                                u in 0.18f..0.84f && line in 4..11 && line % 3 == 1 -> 0xc6a27a
                                else -> 0xffedbf
                            }
                            span(left, left + UNIT, (top * UNIT).toInt() + j, ink, a)
                        }
                    }
                } else {
                    for (j in 0..16 * UNIT) {
                        val ink = when (j / UNIT) {
                            0, 1 -> 0x84efe2
                            in 2..10 -> 0x357e94
                            else -> 0x304961
                        }
                        span(61 * UNIT, 131 * UNIT, 144 * UNIT + j, ink, a)
                    }
                    for (i in 0..4) oval(68f + 14 * i, 150f, 2f, 2f, if (i == 2) 0xffca4e else 0x92f9dc, a)
                    light(x, y, 5f, 0xffc448, a)
                }
            }
            SceneAction.SCAN, SceneAction.SIGNAL, SceneAction.ORBIT -> {
                light(x, y, 6f + 2f * sin(s * 4.95f), 0x34cdd5, a)
            }
            else -> Unit
        }
    }
}
