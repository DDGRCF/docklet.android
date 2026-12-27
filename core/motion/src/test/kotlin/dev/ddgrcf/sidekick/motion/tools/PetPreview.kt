package dev.ddgrcf.sidekick.motion.tools

import dev.ddgrcf.sidekick.motion.*
import java.awt.Color
import java.awt.Font
import java.awt.Graphics2D
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.math.PI
import kotlin.math.roundToInt

/** 所有角色和动作都由共享引擎输出。分组排版，透明单图保留原始画幅。 */
object PetPreview {
    private const val CARD = 288
    private const val GAP = 16
    private const val WIDTH = 3 * CARD + 4 * GAP
    private val paper = Color(0xFFFDF7)
    private val ink = Color(0x374E4B)
    private val font = Font("Noto Sans CJK SC", Font.BOLD, 18).let {
        if (it.canDisplay('熊')) it else Font(Font.SANS_SERIF, Font.BOLD, 18)
    }

    private fun render(actor: PixelCharacter, pose: StackPose, tier: AvatarResolution): BufferedImage {
        val pixels = PixelStack.renderFrame(actor, pose, tier)
        val n = tier.side
        return BufferedImage(n, n, BufferedImage.TYPE_INT_ARGB).apply { setRGB(0, 0, n, n, pixels, 0, n) }
    }

    private fun BufferedImage.subject(): BufferedImage {
        var left = width
        var top = height
        var right = -1
        var bottom = -1
        for (y in 0 until height) for (x in 0 until width) {
            if (getRGB(x, y) ushr 24 == 0) continue
            left = minOf(left, x)
            top = minOf(top, y)
            right = maxOf(right, x)
            bottom = maxOf(bottom, y)
        }
        check(right >= left && bottom >= top) { "头像画面为空" }
        return getSubimage(left, top, right - left + 1, bottom - top + 1)
    }

    private fun BufferedImage.graphicsForSheet() = createGraphics().apply {
        setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
        setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC)
        color = Color(0xEAF1ED)
        fillRect(0, 0, width, height)
        font = PetPreview.font
    }

    private fun Graphics2D.label(text: String, cx: Int, baseline: Int) {
        color = ink
        drawString(text, cx - fontMetrics.stringWidth(text) / 2, baseline)
    }

    private fun Graphics2D.card(index: Int, name: String, image: BufferedImage) {
        val x = GAP + index % 3 * (CARD + GAP)
        val y = GAP + index / 3 * (CARD + GAP)
        val cx = x + CARD / 2
        color = paper
        fillRoundRect(x, y, CARD, CARD, 44, 44)
        val pet = image.subject()
        val scale = minOf(234.0 / pet.width, 194.0 / pet.height)
        val w = (pet.width * scale).roundToInt()
        val h = (pet.height * scale).roundToInt()
        val floor = y + 124 + h / 2
        for (i in 0..6) {
            val r = w * (38 - i * 3) / 100
            color = Color(48, 68, 63, 6)
            fillOval(cx - r, floor - 11 + i, r * 2, 26 - 2 * i)
        }
        drawImage(pet, cx - w / 2, floor - h, w, h, null)
        label(name, cx, y + 260)
    }

    @JvmStatic
    fun main(args: Array<String>) {
        val output = File(args[0])
        // 与手机选择器使用同一份中文名称，不单独维护预览用标签。
        val strings = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(File(args[1])).getElementsByTagName("string")
        val labels = (0 until strings.length).associate { i ->
            val item = strings.item(i)
            item.attributes.getNamedItem("name").nodeValue.removePrefix("agent_avatar_") to item.textContent
        }
        val portraits = output.resolve("portraits").apply { mkdirs() }
        val pets = RoomModels.pets
        val groups = mapOf("doll" to RoomModels.dolls, "pet" to pets, "sprite" to RoomModels.sprites)
        check(groups.values.all { it.size == 9 })
        val grids = groups.mapValues { BufferedImage(WIDTH, WIDTH, BufferedImage.TYPE_INT_RGB) }
        val cards = grids.mapValues { it.value.graphicsForSheet() }
        val sides = BufferedImage(WIDTH, 56 + pets.size * 268, BufferedImage.TYPE_INT_RGB)
        val rows = sides.graphicsForSheet()
        listOf("侧面迈步", "正面待机", "招牌动作").forEachIndexed { i, name ->
            rows.label(name, GAP + CARD / 2 + i * (CARD + GAP), 34)
        }
        val idle = PixelStack.pose("idle", 800)
        // 宠物的局部前轴与正面一致，侧面迈步使用四分之一圈。
        val walking = PixelStack.pose("run", PixelStack.clipDurationMs("run") * 9 / 16)
            .copy(yaw = (PI / 2).toFloat(), pitch = 0.28f, roll = 0f, oriented = true)
        for (slot in RoomModels.slots) {
            val actor = PixelStack.character(slot)
            val action = PixelStack.signatureAction(actor.id)
            // 周身旋转时取转回正面的瞬间，避免缩略图只看到后脑。
            val moment = when (action) {
                "spin" -> 81
                "foxfire" -> 50
                else -> 43
            }
            val ms = PixelStack.clipDurationMs(action) * moment / 100
            val skill = MotionTrack(443 * slot + 17).sample(actor, action, ms, localMs = ms, context = MotionContext.LIST)
            for (tier in AvatarResolution.entries) {
                val front = render(actor, idle, tier)
                val signature = render(actor, skill, tier)
                check(ImageIO.write(front, "png", portraits.resolve("$slot-0-${tier.side}.png")))
                check(ImageIO.write(signature, "png", portraits.resolve("$slot-1-${tier.side}.png")))
                if (tier != AvatarResolution.FULL) continue
                for ((key, slots) in groups) {
                    if (slot in slots) cards.getValue(key).card(slots.indexOf(slot), labels.getValue(actor.id), front)
                }
                val index = pets.indexOf(slot)
                if (index < 0) continue
                val y = 52 + index * 268
                rows.color = paper
                rows.fillRoundRect(GAP, y, WIDTH - GAP * 2, 256, 32, 32)
                // 对照图保持三个视角的原始比例和同一条基线，便于检查抬脚和取景。
                val poses = listOf(render(actor, walking, tier), front, signature)
                poses.forEachIndexed { i, image ->
                    rows.drawImage(image, GAP + i * (CARD + GAP) + 28, y, 232, 232, null)
                }
                rows.label(labels.getValue(actor.id), WIDTH / 2, y + 242)
            }
        }
        for ((key, grid) in grids) {
            cards.getValue(key).dispose()
            check(ImageIO.write(grid, "png", output.resolve("$key-preview.png")))
        }
        rows.dispose()
        check(ImageIO.write(sides, "png", output.resolve("pet-sides.png")))
    }
}
