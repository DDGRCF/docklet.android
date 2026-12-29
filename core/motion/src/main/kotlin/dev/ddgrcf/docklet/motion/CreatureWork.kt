package dev.ddgrcf.docklet.motion

import kotlin.math.sin

/** 把同一个任务节拍转为各骨架的局部目标。呼吸、盘旋和拍翼继续使用各自的连续时钟。 */
internal fun CompanionBody.creatureWork(p: StackPose, beat: WorkBeat): StackPose {
    val watch = beat.action == "monitoring"
    val listening = beat.action == "approval" || beat.action == "question"
    val search = beat.action == "search" || beat.action == "dispatch"
    val thinking = beat.action == "thinking"
    val look = p.taskScan
    val working = beat.action == "working"
    // 颈部跟随整段任务，鳍、腕和前爪分别响应水流、盘身和重心。
    val lean = when (beat.action) {
        "working" -> 0.32f - 0.82f * beat.elevation
        "summarizing" -> 0.22f + 0.36f * beat.pulse
        "read" -> 0.77f
        "search" -> 0.64f
        "dispatch" -> 0.30f + 0.65f * beat.pulse
        "thinking" -> 0.14f
        else -> 0f
    } * beat.attention
    val aim = when {
        watch || search -> look
        listening -> if (beat.action == "question") 0.65f * beat.attention else 0f
        thinking -> -0.46f * beat.attention
        else -> 0.40f * look
    }
    return when (slot) {
        in 9..12 -> {
            // 青龙两爪交替引导，火龙前送，霜龙收爪悬停，雷龙的短促脉冲传到腕部。
            val sweep = if (watch) 0f else when (slot) {
                9 -> if (working) 0.64f * sin(beat.time * 2.45f) * lean else 0f
                10 -> 0.30f * aim
                11 -> 0.38f * aim
                else -> if (working) 0.96f * beat.pulse * beat.pulse else 0f
            }
            val fold = if (watch) 0f else (if (slot == 11) 1.28f else 0.62f) + 0.50f * lean
            p.copy(
                neck = p.neck + 0.36f * aim,
                reach = if (slot == 10) 0.49f * lean else 0.24f * lean,
                pawL = (fold + sweep).coerceAtLeast(0f), pawR = (fold - sweep).coerceAtLeast(0f),
            )
        }
        13 -> {
            // 锦鲤斜向迎流，露出尾鳍；用两侧胸鳍不同的迎角刹停或转向。
            val trim = if (watch) 0f else 0.87f * aim + 0.28f * sin(beat.time * 2.1f) * lean
            val brake = if (watch) 0f else if (listening) 1.55f else 0.85f + 0.65f * lean
            p.copy(
                yaw = p.yaw + if (listening) 0f else 0.76f * beat.attention,
                neck = p.neck + 0.32f * aim, reach = 0.42f * lean,
                pawL = (brake - trim).coerceAtLeast(0f), pawR = (brake + trim).coerceAtLeast(0f),
            )
        }
        14 -> {
            // 凤凰留出对侧翼补偿转头，前探时展开腕羽。拍翼周期和手部节拍解耦。
            val trim = if (watch) 0f else 1.34f * aim
            p.copy(
                neck = p.neck + 0.32f * aim, reach = 0.50f * lean,
                pawL = maxOf(0f, -trim), pawR = trim.coerceAtLeast(0f),
            )
        }
        15 -> {
            // 灵鹿四蹄保持落地，长颈低下阅读。应答时耳轮立起，单侧短暂转向声源。
            val prick = if (listening || watch) -0.62f else 0.26f * lean
            val flick = sin(beat.time * 3.5f).coerceAtLeast(0f)
            val listen = 0.64f * aim + 0.24f * flick * flick * flick
            p.copy(
                pawL = 0f, pawR = 0f, reach = 0.61f * lean,
                // 鹿头朝局部 +X，正面时 +Z 指向屏幕左侧。
                neck = -p.neck - 0.52f * aim,
                earLeft = (prick + listen).coerceIn(-1f, 1f),
                earRight = (listen - prick).coerceIn(-1f, 1f),
            )
        }
        16 -> {
            // 九尾侧耳转头，最多抬一只前爪。肩颈与尾扇通过前探幅度联动。
            val paw = if (watch || listening) 0f else 0.48f * aim + if (working) 1.08f * beat.pulse else 0f
            p.copy(
                neck = (p.neck + 0.27f * aim).coerceIn(-0.4f, 0.4f), reach = 0.68f * lean,
                earLeft = -0.55f * aim, earRight = 0.55f * aim,
                pawL = maxOf(0f, -paw), pawR = paw.coerceAtLeast(0f),
            )
        }
        17 -> {
            // 水母用伞膜收缩推进。抬起迎向目标的一束触须，等待时自然垂下。
            val gather = if (watch || listening) 0f else 1.85f * lean
            val side = if (watch) 0f else aim
            p.copy(
                neck = p.neck + 0.23f * aim, reach = 0.48f * lean,
                pawL = (gather - side).coerceAtLeast(0f), pawR = (gather + side).coerceAtLeast(0f),
            )
        }
        else -> error("未绑定神兽骨架 $id")
    }
}
