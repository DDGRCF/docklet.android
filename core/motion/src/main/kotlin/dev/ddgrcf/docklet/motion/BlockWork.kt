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
    // 合掌通道控制双手与面板之间的距离。只在操作时接触，等待用户时先移开手。
    val panel = when (beat.action) {
        "working" -> 1f
        "summarizing" -> 0.78f
        "read" -> 0.53f
        "search" -> 0.32f
        else -> 0f
    }
    val tap = when (beat.action) {
        "working" -> beat.stroke
        "summarizing" -> pulse * 0.58f
        else -> 0f
    }
    val left = tap.coerceAtLeast(0f)
    val right = (-tap).coerceAtLeast(0f)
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
        BlockDynamics.BOT, BlockDynamics.ASTRO -> {
            // 机甲双手交替按侧键。宇航服的左臂保持稳定姿势，右手操作，推进器反向补偿。
            val floating = this == BlockDynamics.ASTRO
            p.copy(
                pawL = signal + panel * (if (floating) 1.65f else 1.2f + left * 2.2f),
                pawR = when {
                    beat.action == "thinking" -> 2.2f + 0.3f * pulse
                    approval -> signal
                    floating -> panel * (1.2f + abs(tap) * 1.95f)
                    else -> panel * (1.2f + right * 2.2f)
                },
                pawIn = 2.8f * panel,
                earLeft = p.earLeft - listen * 0.6f, earRight = p.earRight + listen * 0.6f,
                earLag = p.earLag + if (floating) 0.18f * abs(tap) else 0f,
                compress = if (floating) 0f else 0.15f * abs(tap),
            )
        }
        // 机箱由天线调谐，抬手只用于示意。
        BlockDynamics.TV -> p.copy(
            pawL = signal, pawR = if (approval) signal else 0.2f,
            earLeft = p.earLeft + 0.38f * panel - listen,
            earRight = p.earRight + 0.38f * panel + listen,
        )
        // 骑士左手持盾，右手稳住剑柄。等待批准时亮出盾徽，查阅时视线落向盾牌。
        BlockDynamics.KNIGHT -> p.copy(
            pawL = if (approval) 3.2f else signal + panel * (1.4f + 0.7f * pulse),
            pawR = if (approval) 0.95f else 0.1f,
            reach = 0.42f * panel + if (approval) 0.6f else 0f,
            pawIn = panel * 1.8f,
            neck = p.neck - panel * beat.attention * 0.16f,
            gazeX = p.gazeX - panel * beat.attention * 0.40f,
        )
        BlockDynamics.ARCADE -> p.copy(
            pawL = 3.9f * left, pawR = 3.9f * right, reach = 0f,
            neck = p.neck + 0.18f * scan,
        )
        BlockDynamics.CAT -> p.copy(
            pawL = signal + 2.35f * left, pawR = if (approval) signal else 2.35f * right,
            earLeft = p.earLeft + 0.36f * left - listen, earRight = p.earRight + 0.36f * right + listen,
            reach = 0.44f * panel, pawIn = 0.62f * panel,
        )
        BlockDynamics.DINO -> p.copy(
            pawL = 0.55f * signal + left, pawR = 0.28f * signal + right,
            reach = panel * (0.22f + 0.28f * pulse), compress = 0.24f * panel * pulse,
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
            compress = if (beat.action == "summarizing") 0.8f else 0.46f * panel * pulse,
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
