package dev.ddgrcf.sidekick.motion

import dev.ddgrcf.sidekick.motion.SculptCanvas.Canvas

internal enum class SurfaceFinish { MATTE, POLISHED, SATIN }

/** 材质作用域只覆盖一个部件，嵌套绘制和提前返回均恢复外层材质。 */
private inline fun Canvas.material(finish: SurfaceFinish, draw: Canvas.() -> Unit) {
    val previous = finishType
    finishType = finish
    try {
        draw()
    } finally {
        finishType = previous
    }
}

internal inline fun Canvas.polished(draw: Canvas.() -> Unit) = material(SurfaceFinish.POLISHED, draw)
internal inline fun Canvas.satin(draw: Canvas.() -> Unit) = material(SurfaceFinish.SATIN, draw)
