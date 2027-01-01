package dev.ddgrcf.docklet.motion.tools

import dev.ddgrcf.docklet.motion.*
import java.awt.image.BufferedImage
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.imageio.ImageIO

fun main(args: Array<String>) {
    val n = PixelStack.RESOLUTION
    val characters = PixelStack.characters
    val sheet = BufferedImage(n * 6, n * ((characters.size + 5) / 6), BufferedImage.TYPE_INT_ARGB)
    val pixels = IntArray(n * n)
    characters.forEachIndexed { index, character ->
        PixelStack.render(character, PixelStack.pose("idle", index * 111L), pixels)
        sheet.setRGB(index % 6 * n, index / 6 * n, n, n, pixels, 0, n)
    }
    val file = File(args.single())
    ImageIO.write(sheet, "png", file)

    // 展柜只导出可选角色，单图和总览都用同一张默认姿态的透明帧。
    val catalog = BufferedImage(6 * n, ((RoomModels.slots.size + 5) / 6) * n, BufferedImage.TYPE_INT_ARGB)
    val tile = BufferedImage(n, n, BufferedImage.TYPE_INT_ARGB)
    val archive = File(file.parentFile, "portraits-$n.zip")
    ZipOutputStream(archive.outputStream().buffered()).use { zip ->
        RoomModels.slots.forEachIndexed { index, slot ->
            val actor = PixelStack.character(slot)
            val frame = PixelStack.renderFrame(actor, StackPose())
            catalog.setRGB(index % 6 * n, index / 6 * n, n, n, frame, 0, n)
            tile.setRGB(0, 0, n, n, frame, 0, n)
            zip.putNextEntry(ZipEntry("${slot.toString().padStart(2, '0')}-${actor.id}.png"))
            check(ImageIO.write(tile, "png", zip))
            zip.closeEntry()
        }
    }
    ImageIO.write(catalog, "png", File(file.parentFile, "catalog-$n.png"))
    evolutionPreview(file.parentFile)

    val preview = ModelPreview()
    val side = ModelPreview.SIZE
    val views = BufferedImage(side * 3, side, BufferedImage.TYPE_INT_ARGB)
    val model = PixelStack.character(23, dev.ddgrcf.docklet.motion.growth.Growth(101, 30, 550, 320, 600))
    val home = ModelView.DEFAULT
    listOf(home, home.orbit(0.09f, 0.12f), home.orbit(0.43f, -0.07f)).forEachIndexed { i, view ->
        val frame = preview.render(model, StackPose(), view)
        views.setRGB(i * side, 0, side, side, frame, 0, side)
    }
    ImageIO.write(views, "png", File(file.parentFile, "detail.png"))

    val heads = BufferedImage(side * 3, side * 2, BufferedImage.TYPE_INT_ARGB)
    val angles = listOf(home, home.orbit(0.095f, 0.11f), home.orbit(-0.105f, -0.045f))
    for ((row, slot) in listOf(27, 28).withIndex()) {
        for ((column, view) in angles.withIndex()) {
            val frame = preview.render(PixelStack.character(slot), StackPose(), view)
            heads.setRGB(column * side, row * side, side, side, frame, 0, side)
        }
    }
    ImageIO.write(heads, "png", File(file.parentFile, "heads.png"))
}
