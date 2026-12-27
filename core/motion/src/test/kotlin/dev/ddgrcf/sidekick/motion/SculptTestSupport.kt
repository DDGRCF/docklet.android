package dev.ddgrcf.sidekick.motion

/** 将当前批次提交给 Rust，取回可用于逐像素断言的颜色、深度和轮廓遮罩。 */
internal fun SculptCanvas.Canvas.finishForInspection() {
    inspection = true
    finish(buf.out, outline = false, maskScratch = buf.mask)
}
