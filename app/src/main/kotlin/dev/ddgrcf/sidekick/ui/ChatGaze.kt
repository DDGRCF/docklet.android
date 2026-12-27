package dev.ddgrcf.sidekick.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import dev.ddgrcf.sidekick.motion.PixelStack
import kotlin.math.abs

/** 只保留本次手势的最新方向。由头像帧钟取样，移动事件不触发重组。 */
internal class ChatGaze {
    var center = Offset.Unspecified
    var origin = Offset.Zero
    private var target: Offset? = null
    private var released = Long.MAX_VALUE
    private var ready = Long.MAX_VALUE
    private var until = Long.MAX_VALUE
    private var previous = ""
    private var cycle = -1L
    val focus: Offset? get() = if (until == Long.MAX_VALUE) null else target

    fun point(position: Offset, width: Int, height: Int) {
        if (center == Offset.Unspecified || width <= 0 || height <= 0) return
        val d = origin + position - center
        fun axis(v: Float, span: Int) = (v / (span * 0.34f + abs(v) * 0.68f)).coerceIn(-1f, 1f)
        target = Offset(axis(d.x, width), axis(-d.y, height))
        released = Long.MAX_VALUE
    }

    fun release(now: Long) { released = now }

    fun clear() {
        target = null
        previous = ""
        ready = Long.MAX_VALUE
        until = Long.MAX_VALUE
    }

    fun advance(now: Long, phase: String, busy: Boolean, animationSec: Float) {
        if (target == null) return
        val working = phase.isAvatarWorking()
        // 短滑松手后保留到本轮收尾。慢速思考的一个循环可能超过三秒。
        val lifetime = when {
            focus != null -> 360L
            working && !busy && previous == phase -> 3600L
            else -> 1600L
        }
        if ((!working && phase != "idle") || (released != Long.MAX_VALUE && now - released >= lifetime)) {
            clear()
            return
        }
        // 非循环片段等导演播完。工作循环按实际动画时钟判断收尾，包含角色的节奏和相位差。
        val next = if (busy) "busy" else phase
        val lap = (animationSec * 1000f).toLong() / PixelStack.clipDurationMs(phase)
        val boundary = previous.isNotEmpty() && (next != previous || lap != cycle)
        previous = next
        cycle = lap
        if (busy || now >= until) {
            if (released != Long.MAX_VALUE && until != Long.MAX_VALUE) clear()
            ready = Long.MAX_VALUE
            until = Long.MAX_VALUE
            return
        }
        if (until != Long.MAX_VALUE) return
        if (ready == Long.MAX_VALUE && (!working || boundary)) ready = now + 180L
        if (now >= ready) {
            if (released != Long.MAX_VALUE) released = now
            until = now + if (working) 820L else 1800L
        }
    }
}

/** Initial 只旁听，不消费按下、滚动、长按或文本选择事件。 */
internal fun Modifier.observeChatGaze(source: ChatGaze?): Modifier {
    if (source == null) return this
    return onGloballyPositioned { source.origin = it.positionInWindow() }.pointerInput(source) {
        try {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                if (down.type != PointerType.Touch && down.type != PointerType.Stylus) return@awaitEachGesture
                source.point(down.position, size.width, size.height)
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == down.id }
                    if (change == null || event.changes.size > 1) {
                        source.clear()
                        break
                    }
                    source.point(change.position, size.width, size.height)
                    if (!change.pressed) {
                        source.release(change.uptimeMillis)
                        break
                    }
                }
            }
        } finally {
            source.clear()
        }
    }
}
