package dev.ddgrcf.sidekick.motion.tools

import dev.ddgrcf.sidekick.motion.PixelStack
import dev.ddgrcf.sidekick.motion.RoomModels
import dev.ddgrcf.sidekick.motion.StackPose
import dev.ddgrcf.sidekick.motion.growth.Activity
import dev.ddgrcf.sidekick.motion.growth.Growth
import java.awt.Color
import java.awt.Font
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.imageio.ImageIO

/** 固定同一姿态和个体种子，每行一名伙伴。每个阶段的预览使用与手机一致的计算。 */
internal fun evolutionPreview(dir: File) {
    val n = PixelStack.RESOLUTION
    val rows = listOf(1, 9, 14, 20)
    val sheet = BufferedImage(n * 5, n * rows.size + 80, BufferedImage.TYPE_INT_RGB)
    val canvas = sheet.createGraphics()
    canvas.color = Color(0x101D30)
    canvas.fillRect(0, 0, sheet.width, sheet.height)
    canvas.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
    canvas.font = Font("SansSerif", Font.BOLD, 26)
    val names = if (canvas.font.canDisplay('幼')) listOf("幼生期", "成长期", "成熟期", "觉醒期", "神话期")
        else listOf("Young", "Growing", "Mature", "Awakened", "Mythic")
    for ((i, name) in names.withIndex()) {
        canvas.color = Color(if (i == 4) 0x83F2DA else 0xCFDFEE)
        canvas.drawString(name, n * i + (n - canvas.fontMetrics.stringWidth(name)) / 2, 51)
    }
    val strip = BufferedImage(n * 5, n, BufferedImage.TYPE_INT_ARGB)
    ZipOutputStream(File(dir, "evolution-$n.zip").outputStream().buffered()).use { zip ->
        for (slot in RoomModels.slots) {
            val row = rows.indexOf(slot)
            var g = Growth(101)
            repeat(30) { g = g.experience(Activity.entries[it % 3], task = true) }
            for (i in 0..4) {
                val actor = PixelStack.character(slot, g.preview(i))
                strip.setRGB(i * n, 0, n, n, PixelStack.renderFrame(actor, StackPose()), 0, n)
                if (row >= 0) {
                    canvas.color = Color(if ((row + i) % 2 == 0) 0x203148 else 0x273950)
                    canvas.fillRect(i * n + 1, 81 + row * n, n - 2, n - 2)
                }
            }
            if (row >= 0) canvas.drawImage(strip, 0, 80 + row * n, null)
            zip.putNextEntry(ZipEntry("${slot.toString().padStart(2,'0')}-${PixelStack.character(slot).id}.png"))
            check(ImageIO.write(strip, "png", zip))
            zip.closeEntry()
        }
    }
    canvas.dispose()
    check(ImageIO.write(sheet, "png", File(dir, "evolution-$n.png")))
}
