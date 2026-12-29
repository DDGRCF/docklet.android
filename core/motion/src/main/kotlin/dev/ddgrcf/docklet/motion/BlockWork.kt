package dev.ddgrcf.docklet.motion

import kotlin.math.abs

/** 将同一段任务节奏交给实际可动的部件。姿势随后经过弹簧，绘制时不再推进节拍。 */
internal fun CompanionBody.blockWork(p: StackPose, beat: WorkBeat): StackPose =
    when (val model = (rig as BodyRig.Joints).dynamics) {
        is BlockDynamics -> model.operate(p, beat)
        is HeadDynamics -> model.attend(p, beat)
        else -> error("方块伙伴缺少对应骨架 $id")
    }

private fun BlockDynamics.operate(p: StackPose, beat: WorkBeat): StackPose {
    val scan = beat.scan * beat.attention
    val pulse = beat.pulse
    val approval = beat.action == "approval"
    val focus = when (beat.action) {
        "working" -> 1f
        "summarizing" -> 0.78f
        "read" -> 0.53f
        "search" -> 0.32f
        else -> 0f
    }
    val signal = when (beat.action) {
        "approval" -> 2.5f
        "question" -> 1.7f
        "dispatch" -> 1.4f + pulse * 1.6f
        else -> 0f
    }
    val listen = when (beat.action) {
        "question" -> 0.66f
        "approval" -> -0.36f
        "thinking" -> -0.42f
        else -> 0.48f * scan
    }
    return when (this) {
        // 机甲在体内计算。两臂自然悬垂，只有托腮、递出信号和请求回应才抬手。
        BlockDynamics.BOT -> {
            val think = beat.action == "thinking"
            val send = if (beat.action == "dispatch") pulse else 0f
            val ask = beat.action == "question"
            p.copy(
                pawL = when { approval -> 2.5f; ask -> 1.8f; else -> 0f },
                pawR = when { think -> 4.2f; approval -> 2.5f; else -> 3.8f * send },
                pawIn = if (think) 1f else 0f, reach = send,
                earLeft = p.earLeft - listen + 0.22f * focus * pulse,
                earRight = p.earRight + listen - 0.22f * focus * pulse,
                compress = 0.14f * focus * pulse,
            )
        }
        // 宇航服的胸口是气路接口。转向时伸出对侧手臂，喷口差动补偿。
        BlockDynamics.ASTRO -> {
            val trim = 0.58f * scan
            val glide = focus * (1.04f + 0.27f * pulse)
            p.copy(
                pawL = signal + glide - trim * focus,
                pawR = when {
                    beat.action == "thinking" -> 1.8f
                    approval -> signal
                    else -> glide + trim * focus
                },
                pawIn = 0f, reach = focus * (0.12f + 0.18f * pulse),
                earLeft = p.earLeft - listen * 0.6f, earRight = p.earRight + listen * 0.6f,
                earLag = p.earLag - trim * focus,
            )
        }
        // 机箱由天线调谐，抬手只用于示意。
        BlockDynamics.TV -> p.copy(
            pawL = signal, pawR = if (approval) signal else 0.2f,
            earLeft = p.earLeft + 0.38f * focus - listen,
            earRight = p.earRight + 0.38f * focus + listen,
        )
        // 骑士左手持盾，右手稳住剑柄。等待批准时亮出盾徽，查阅时视线落向盾牌。
        BlockDynamics.KNIGHT -> p.copy(
            pawL = if (approval) 3.2f else signal + focus * (1.4f + 0.7f * pulse),
            pawR = if (approval) 0.95f else 0.1f,
            reach = 0.42f * focus + if (approval) 0.6f else 0f,
            pawIn = focus * 1.8f,
            neck = p.neck - focus * beat.attention * 0.16f,
            gazeX = p.gazeX - focus * beat.attention * 0.40f,
        )
        BlockDynamics.ARCADE -> {
            // 街机的两个按键有独立键程，整理时单独确认一次。
            val key = if (beat.action == "summarizing") 0.58f * pulse else beat.keyStroke()
            p.copy(
                pawL = 3.9f * key.coerceAtLeast(0f), pawR = 3.9f * (-key).coerceAtLeast(0f),
                reach = 0f, neck = p.neck + 0.18f * scan,
            )
        }
        BlockDynamics.CAT -> p.copy(
            pawL = signal, pawR = if (approval) signal else 0f, pawIn = 0f,
            earLeft = p.earLeft + 0.42f * focus * pulse - listen,
            earRight = p.earRight - 0.24f * focus * pulse + listen,
            reach = focus * (0.28f + 0.35f * pulse), earLag = p.earLag + 0.42f * scan,
        )
        BlockDynamics.DINO -> p.copy(
            pawL = 0.55f * signal, pawR = 0.28f * signal,
            reach = focus * (0.22f + 0.28f * pulse), compress = 0.24f * focus * pulse,
            earLag = p.earLag - 0.33f * scan,
        )
        // 木枭通过转颈搜寻，双翼只作小幅反向配平。
        BlockDynamics.OWL -> p.copy(
            pawL = 0.78f + 0.46f * signal + 0.56f * scan,
            pawR = 0.78f + (if (approval) 0.46f * signal else 0f) - 0.56f * scan,
            reach = 0.09f * pulse, neck = p.neck + 0.22f * scan,
            earLeft = p.earLeft - listen, earRight = p.earRight + listen,
        )
        // 保持环绕相位，整理时收拢轨道，发送和审批时展开。
        BlockDynamics.CORE -> p.copy(
            pawL = 0f, pawR = 0f,
            compress = if (beat.action == "summarizing") 0.8f else 0.46f * focus * pulse,
            reach = 0.23f * signal, earLag = p.earLag + 0.34f * scan,
        )
    }
}

private fun HeadDynamics.attend(p: StackPose, beat: WorkBeat): StackPose {
    val scan = beat.scan * beat.attention
    val pulse = beat.pulse
    // 同侧耳朵先响应，另一侧跟随。听取提问时抬单耳，审批时双耳立起等候。
    val lift = when (beat.action) {
        "approval" -> 0.74f
        "question" -> 0.28f
        "thinking" -> -0.25f
        "working" -> 0.20f + 0.31f * pulse
        "summarizing" -> -0.42f * pulse
        "dispatch" -> 0.64f * pulse
        else -> 0.14f
    }
    val side = when (beat.action) {
        "question" -> 0.64f
        "thinking" -> -0.38f
        "approval" -> 0f
        else -> scan * 0.55f
    }
    val left = (lift - side).coerceIn(-1f, 1f)
    val right = (lift + side).coerceIn(-1f, 1f)
    val settle = when (beat.action) {
        "summarizing" -> 0.68f
        "working" -> 0.46f
        "read" -> 0.28f
        else -> 0f
    }
    return when (this) {
        // 两种天线的展开方向相反。
        HeadDynamics.BOT -> p.copy(
            pawL = 0f, pawR = 0f, earLeft = p.earLeft - 0.62f * left, earRight = p.earRight - 0.62f * right,
        )
        HeadDynamics.TV -> p.copy(
            pawL = 0f, pawR = 0f, earLeft = p.earLeft + left, earRight = p.earRight + right,
            earLag = p.earLag + 0.30f * scan,
        )
        HeadDynamics.KITTY -> p.copy(
            pawL = 2f * (1f + left), pawR = 2f * (1f + right),
            earLeft = p.earLeft + left, earRight = p.earRight + right, reach = 0.55f * settle,
        )
        HeadDynamics.SHIBA -> p.copy(
            pawL = 2.2f * (1f + left), pawR = 2.2f * (1f + right),
            earLeft = p.earLeft + left * 0.8f, earRight = p.earRight + right * 0.8f,
            reach = 0.36f * pulse + if (beat.action == "question") 0.45f else 0f,
        )
        HeadDynamics.FROG -> p.copy(
            earLeft = p.earLeft + left, earRight = p.earRight + right,
            reach = 0.16f + 0.65f * abs(scan), compress = settle * pulse,
            gazeX = p.gazeX + 0.42f * scan,
        )
        HeadDynamics.PANDA -> p.copy(
            earLeft = p.earLeft + 0.76f * left, earRight = p.earRight + 0.76f * right,
            earLag = p.earLag + 0.34f * side, reach = 0.28f * settle,
        )
        HeadDynamics.DEV -> p.copy(
            earLeft = p.earLeft + 0.64f * left, earRight = p.earRight + 0.64f * right,
            reach = 0.35f * (1f - pulse), gazeX = p.gazeX + 0.32f * scan,
        )
        // 果冻压缩后头顶嫩芽拖尾。皇冠的重量落在底座，摇晃幅度更小。
        HeadDynamics.SLIME -> p.copy(
            compress = settle * (0.14f + 0.86f * pulse), earLag = p.earLag + 0.46f * side,
            reach = 0.25f * abs(scan),
        )
        HeadDynamics.KING -> p.copy(
            compress = 0.85f * settle * pulse, earLag = p.earLag + 0.22f * side,
            reach = if (beat.action == "approval") 0.92f else 0.44f * pulse,
            neck = p.neck + 0.06f * scan,
        )
    }
}
