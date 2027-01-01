package dev.ddgrcf.docklet.motion

import dev.ddgrcf.docklet.motion.SculptCanvas.Canvas

/** 与 avatar/src/pod/expression.rs 对应。任务使用原始片段名，轻触产生的笑脸不代表任务完成。 */
internal enum class PodSignal(val code: Int) {
    IDLE(0), WORK(1), APPROVAL(2), DONE(3), QUESTION(4), ERROR(5), OFFLINE(6),
    SLEEP(7), SMILE(8), THINK(9), CONNECT(10), PAUSE(11), WATCH(12), WINK(13),
    SURPRISE(14), ANGER(15), FEAR(16), SADNESS(17);

    companion object {
        fun of(p: StackPose): PodSignal = when (p.clip) {
            "approval" -> APPROVAL
            "question" -> QUESTION
            "disconnected" -> OFFLINE
            "connecting" -> CONNECT
            "interrupting" -> PAUSE
            "failed" -> ERROR
            // 工具出错时任务仍在工作中，具体反应应先于场景的默认表情。
            "surprised" -> SURPRISE
            "angry" -> ANGER
            "scared" -> FEAR
            "cry" -> SADNESS
            "confused" -> THINK
            "shy", "laugh", "love", "proud", "celebrate", "party", "dock" -> SMILE
            "monitoring" -> WATCH
            "working", "read", "search", "summarizing", "dispatch" -> WORK
            "thinking" -> THINK
            "stopped", "sleep_yawn" -> SLEEP
            "done" -> DONE
            else -> when (p.scene?.state) {
                CompanionState.WORKING -> WORK
                CompanionState.WAITING -> APPROVAL
                CompanionState.WATCHING -> WATCH
                CompanionState.UNAVAILABLE -> OFFLINE
                CompanionState.SLEEPING -> SLEEP
                else -> if (p.mood == "done" || p.loveEyes || p.blushBoost)
                    SMILE else IDLE
            }
        }
    }
}

private fun smoothStep(value: Float): Float {
    val x = value.coerceIn(0f, 1f)
    return x * x * (3f - 2f * x)
}

/** 眨眼也参与混合。提问在招牌动作途中到达时，半闭的眼睑从当时的位置睁开。 */
private inline fun CompanionBody.forExpressions(pose: StackPose, visit: (Int, Float) -> Unit) {
    val cue = PodSignal.of(pose)
    val wink = if (pose.faceMix.isEmpty() && pose.clip == signature && cue == PodSignal.SMILE) {
        val t = pose.elapsedSec * 1000f / PixelStack.clipDurationMs(signature)
        val center = (rig.dynamics as PodDynamics).winkPeak
        smoothStep((0.146f - kotlin.math.abs(t - center)) / 0.087f) * pose.motionScale.coerceIn(0f, 1f)
    } else 0f
    for (i in PodSignal.entries.indices) {
        visit(i, pose.faceMix.getOrNull(i) ?: when (i) {
            cue.code -> 1f - wink
            PodSignal.WINK.code -> wink
            else -> 0f
        })
    }
}

/** 稳态不分配内存。打断时沿用上一帧所有在场表情的权重。 */
internal fun CompanionBody.blendExpressions(from: StackPose, to: StackPose, fraction: Float): List<Float> {
    if (from.faceMix.isEmpty() && PodSignal.of(from) == PodSignal.of(to) &&
        from.clip != signature && to.clip != signature) return emptyList()
    val t = smoothStep(fraction)
    val mix = FloatArray(PodSignal.entries.size)
    forExpressions(from) { i, weight -> mix[i] = weight * (1f - t) }
    forExpressions(to) { i, weight -> mix[i] += weight * t }
    return mix.asList()
}

/** 30 号解算器输出 16 对锚点、40 个绘制参数和 6 个手势相机参数。 */
internal object SculptPods {
    const val CHEEK = 3
    private const val WEIGHTS = 41
    private const val PORTRAIT = 32
    private const val CAMERA = PORTRAIT + 40
    const val FRAME_SIZE = CAMERA + 6

    fun draw(c: Canvas, actor: PixelCharacter, p: StackPose) {
        val d = c.pod
        d[0] = actor.body.slot.toFloat()
        d[1] = p.animSec
        d[2] = p.motionScale
        d[3] = p.taskWeight
        d[4] = p.taskPulse
        d[5] = p.taskScan
        d[6] = p.neck
        d[7] = p.earLeft
        d[8] = p.earRight
        d[9] = p.earLag
        d[10] = p.reach
        d[11] = p.rest
        d[12] = p.excitement
        d[13] = p.pawL
        d[14] = p.pawR
        d[15] = actor.form.maturity
        d[16] = actor.form.bond
        d[17] = c.headRig.pullX
        d[18] = -c.headRig.pullUp
        d[19] = p.gazeX
        d[20] = p.gazeZ
        d[21] = p.compress
        d[22] = c.buf.side.toFloat()
        d[23] = c.ox
        d[24] = c.oy
        d[25] = c.oz
        d[26] = c.m00
        d[27] = c.m01
        d[28] = c.m02
        d[29] = c.m10
        d[30] = c.m11
        d[31] = c.m12
        d[32] = c.m20
        d[33] = c.m21
        d[34] = c.m22
        d[35] = c.sx
        d[36] = c.sy
        d[37] = c.sz
        d[38] = c.view.zoom
        d[39] = c.view.panX
        d[40] = c.view.panY
        actor.body.forExpressions(p) { i, weight -> d[WEIGHTS + i] = weight }
        NativeRig.solve(30, d)
        c.anchors.projection(d)
        // 点击区域随正脸移动。反投影使用叠加了头部动作的最终朝向。
        val basis = PORTRAIT + 4
        c.m00 = d[basis]
        c.m01 = d[basis + 1]
        c.m02 = d[basis + 2]
        c.m10 = d[basis + 3]
        c.m11 = d[basis + 4]
        c.m12 = d[basis + 5]
        c.m20 = d[basis + 6]
        c.m21 = d[basis + 7]
        c.m22 = d[basis + 8]
        c.ox = d[CAMERA]
        c.oy = d[CAMERA + 1]
        c.oz = d[CAMERA + 2]
        c.sx = d[CAMERA + 3]
        c.sy = d[CAMERA + 4]
        c.sz = d[CAMERA + 5]
        val colors = actor.paletteArgb
        with(c.buf.batch) {
            // 变形后的头部、五官和绒毛一次提交。着色与拾取使用完全相同的深度。
            begin(8, SurfaceFinish.MATTE, CHEEK.toByte(), size = 47)
            put(d[PORTRAIT].toInt())
            for (i in PORTRAIT + 1 until CAMERA) put(d[i])
            put(colors[3]) // 阴影
            put(colors[1]) // 主色
            put(colors[2]) // 高光
            put(colors[7]) // 绒毛配色
            put(actor.eyeArgb)
            put(colors[8]) // 面颊
        }
    }
}
