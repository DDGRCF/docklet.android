package dev.ddgrcf.docklet.motion

import dev.ddgrcf.docklet.motion.FigurineDynamics.*
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sin

/** 同一物种的耳朵保留相同习惯，直立和四足的支撑与操作方式各自求解。 */
internal fun CompanionBody.figurineWork(p: StackPose, beat: WorkBeat): StackPose {
    val model = (rig as BodyRig.Joints).dynamics as FigurineDynamics
    val t = beat.time
    val listening = beat.action == "approval" || beat.action == "question"
    val perk = if (listening) 0.48f + beat.pulse * 0.28f else 0.08f
    val flick = max(0f, sin(t * 3.5f - 0.52f)).let { it * it * it }
    val follow = p.taskScan
    // 长耳错开回弹，兽耳向着目标短暂转动，机器的接收杆跟随左右信号。
    val ears = when (model) {
        PANDA -> 0.20f * flick + 0.18f * follow
        CAPYBARA -> 0.08f * sin(t * 2.1f) + 0.15f * follow
        TIGER -> 0.32f * flick + 0.34f * follow
        LION -> 0.21f * sin(t * 1.8f) + 0.16f * follow
        ROBOT -> 0.36f * follow + 0.13f * beat.pulse
        CAT -> 0.50f * flick + 0.24f * follow
        DOG -> 0.30f * sin(t * 2.9f) - 0.32f * follow
        BUNNY -> 0.24f * sin(t * 3.1f) + 0.33f * follow
        FOX -> 0.34f * flick + 0.46f * follow
        NINE_TAIL_FOX -> error("九尾灵狐使用神兽骨架")
    }
    val pose = p.copy(
        // 局部俯仰绕颈根完成。低头读写，检查时抬眼，触点接管后不再主动低头。
        headNod = beat.elevation * beat.attention * if (footwork == Footwork.PAWS) 0.29f else 0.23f,
        earLeft = (ears - perk).coerceIn(-1f, 1f),
        earRight = (ears + perk).coerceIn(-1f, 1f),
        earLag = (p.earLag + 0.16f * sin(t * 3.1f - 0.9f)).coerceIn(-1f, 1f),
    )
    return if (footwork == Footwork.PAWS) model.onPaws(pose, beat) else model.upright(pose, beat)
}

private fun FigurineDynamics.upright(p: StackPose, beat: WorkBeat): StackPose {
    val pulse = beat.pulse
    val scan = p.taskScan
    return when (beat.action) {
        "working" -> {
            // 接触、抬掌、回落。重掌少抬，机械腕迅速回位，惯用爪有略长的行程。
            val stroke = beat.keyStroke()
            val lift = when (this) {
                PANDA, LION -> 1.92f
                CAPYBARA -> 1.70f
                CAT, TIGER -> 2.48f
                ROBOT -> 2.25f * (1.4f - 0.4f * abs(stroke))
                BUNNY -> 2.58f
                else -> 2.18f
            }
            val bias = when (this) {
                FOX, TIGER -> 0.13f
                DOG, CAT -> -0.12f
                else -> 0f
            }
            // 停顿时两掌悬于键帽上方。交替过零先松键，下一掌才落下。
            fun tap(u: Float, height: Float) = 0.86f + max(u, 0f) * (height - 0.86f) + u.coerceAtMost(0f) * 0.82f
            p.copy(
                pawL = tap(stroke, lift * (1f + bias)),
                pawR = tap(-stroke, lift * (1f - bias)),
                reach = 0.28f - 0.30f * beat.elevation,
                neck = p.neck + 0.065f * scan,
                compress = 0.08f + 0.08f * abs(stroke),
            )
        }
        "summarizing" -> p.copy(
            pawL = 0.84f, pawR = 1.23f - 1.11f * pulse,
            reach = 0.37f - 0.24f * pulse, neck = p.neck + 0.15f * scan,
        )
        "thinking" -> p.copy(
            pawL = 0.28f, pawR = 2.25f + 0.83f * pulse, pawIn = 0.46f + 0.48f * pulse,
            neck = p.neck + 0.12f * scan,
        )
        "read" -> p.copy(
            pawL = 1.05f, pawR = 1.16f + 0.92f * pulse, pawIn = 1.30f,
            reach = 0.30f, neck = p.neck + 0.12f * scan,
        )
        "search" -> p.copy(
            pawL = 0.58f + max(0f, -scan), pawR = 0.58f + max(0f, scan),
            reach = 0.46f + 0.14f * pulse, neck = p.neck + 0.18f * scan,
        )
        "dispatch" -> p.copy(pawL = 0.22f, pawR = 0.45f + 2.1f * pulse, reach = 0.80f * pulse)
        "approval" -> p.copy(
            pawL = 1.36f, pawR = 1.36f, pawIn = 2.05f, reach = 0.22f + 0.12f * pulse,
        )
        "question" -> p.copy(pawL = 2.12f + 0.52f * pulse, pawR = 0.28f, reach = 0.22f)
        else -> p.copy(pawL = 0f, pawR = 0f)
    }
}

private fun FigurineDynamics.onPaws(p: StackPose, beat: WorkBeat): StackPose {
    val t = beat.time
    val scan = p.taskScan
    val pulse = beat.pulse
    // 四足每次只探出一只前爪。支撑交替间有短暂的双爪落地期，速度与键盘敲击无关。
    val step = when (beat.action) {
        "working" -> when (this) {
            CAT -> sin(5.25f * t) * 1.64f
            TIGER -> sin(3.15f * t) * 1.40f
            DOG -> max(0f, sin(3.78f * t)) * 1.72f
            PANDA -> sin(2.86f * t) * 1.03f
            FOX -> -max(0f, sin(3.36f * t)) * 1.55f
            LION -> max(0f, sin(2.72f * t)) * 0.96f
            else -> 0f
        }
        "question" -> if (this == BUNNY || this == CAPYBARA) 0f else 0.86f + 0.42f * pulse
        "dispatch" -> -1.46f * pulse
        else -> 0f
    }
    val paw = (abs(step) - 0.26f).coerceAtLeast(0f)
    val lean = when (beat.action) {
        "working" -> 0.41f - 0.28f * beat.elevation
        "read" -> 0.71f
        "search" -> 0.50f + 0.28f * pulse
        "thinking" -> 0.10f + 0.08f * pulse
        "summarizing" -> 0.44f - 0.31f * pulse
        "dispatch" -> 0.58f * pulse
        else -> 0f
    }
    val sniff = when (this) {
        BUNNY -> 0.13f * sin(9.2f * t)
        CAPYBARA -> 0.10f * sin(2.0f * t)
        ROBOT -> 0.15f * scan
        else -> 0f
    }
    val sensitivity = when (this) {
        ROBOT, FOX -> 0.34f
        LION, PANDA -> 0.15f
        else -> 0.24f
    }
    return p.copy(
        pawL = if (step > 0f) paw else 0f, pawR = if (step < 0f) paw else 0f,
        pawIn = 0f, reach = lean * (1f + sniff), compress = lean * 0.28f,
        neck = p.neck + scan * sensitivity, keyboard = 0f,
    )
}
