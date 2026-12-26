package dev.ddgrcf.sidekick.motion

import dev.ddgrcf.sidekick.motion.SceneAction.*
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** 一个角色的环境、可选片段与关节控制放在一起，避免排到骨架不支持的动作。 */
private class CharacterPlan(habitat: Habitat, vararg clips: Pair<SceneAction, Gesture.() -> Unit>) {
    val profile = SceneProfile(habitat, clips.map { it.first })
    val gestures = clips.toMap()
}

private operator fun SceneAction.invoke(draw: Gesture.() -> Unit) = this to draw

/** 时间由会话提供。每次采样只计算相对姿态，不跨帧累计关节位移。 */
private class Gesture(val t: Float) {
    var gaze = 0f
    var up = 0f
    var turn = 0f
    var neck = 0f
    var pitch = 0f
    var bank = 0f
    var rise = 0f
    var left = 0f
    var right = 0f
    var close = 0f
    var earL = 0f
    var earR = 0f
    var lag = 0f
    var reach = 0f
    var crouch = 0f
    var focus = 0f
    var energy = 0f

    /** 短促的啄、按、弹耳，收势后留出停顿。 */
    fun beat(rate: Float, delay: Float = 0f): Float {
        val s = sin((t - delay) * rate).coerceAtLeast(0f)
        return s * s
    }

    /** 视线先到，颈部跟进，身体最后才转。 */
    fun follow(rate: Float, extent: Float = 1f) {
        gaze = sin(t * rate) * extent
        neck = sin((t - 0.13f) * rate) * extent * 0.25f
        turn = sin((t - 0.27f) * rate) * extent * 0.29f
    }

    fun lower(amount: Float) {
        up = -amount
        pitch = -0.13f * amount
        focus = 0.72f * amount
    }

    /** 道具先吸引目光；头颈只跟随部分行程，保留各自的嗅探、侧耳与扑按。 */
    fun trackProp(id: String, scene: SceneFrame, viewYaw: Float) {
        val attention = when (scene.action) {
            PLAY, ORBIT, SCAN -> 0.88f
            LOOKOUT, SNIFF, FORAGE -> 0.81f
            TINKER, SIGNAL -> 0.5f
            else -> return
        }
        val x = (scene.propX(id) - 96f) / 50f
        val y = (86f - scene.propY()) / 68f
        gaze += (x - gaze) * attention
        up += (y - up) * attention
        neck += (x * 0.25f - neck) * attention * 0.72f
        // 道具在屏幕坐标系，先减去镜头和模型的固定偏角，保留手机及拖拽的增量。
        turn += (x * 0.24f - viewYaw - turn) * attention
    }

    fun applyTo(base: StackPose, weight: Float, facing: Float, turnLimit: Float): StackPose {
        // 取景、默认机身偏角和手机姿态占用一部分可见转角。只收敛同方向的自主转动。
        val delta = weight * (turn + neck)
        val remaining = if (delta > 0f) turnLimit - facing else turnLimit + facing
        val turnWeight = weight * (remaining / abs(delta).coerceAtLeast(0.001f)).coerceIn(0f, 1f)

        // 保留伸爪和急停已有的受力。耳、颈和视线只使用剩余活动范围。
        fun add(from: Float, delta: Float, limit: Float = 1f) =
            from + (weight * delta).coerceIn(minOf(0f, -limit - from), maxOf(0f, limit - from))
        fun raise(from: Float, target: Float) = if (target > 0f) maxOf(from, weight * target) else from
        return base.copy(
            yaw = base.yaw + turnWeight * turn,
            roll = base.roll + weight * bank,
            pitch = 0.28f + add(base.pitch - 0.28f, pitch, 0.24f),
            bobY = base.bobY - weight * rise,
            gazeX = add(base.gazeX, gaze, 1.4f),
            gazeZ = add(base.gazeZ, up, 1.4f),
            neck = (base.neck + turnWeight * neck).coerceIn(minOf(-0.4f, base.neck), maxOf(0.4f, base.neck)),
            earLeft = add(base.earLeft, earL),
            earRight = add(base.earRight, earR),
            earLag = add(base.earLag, lag),
            pawL = raise(base.pawL, left),
            pawR = raise(base.pawR, right),
            pawIn = raise(base.pawIn, close),
            reach = raise(base.reach, reach),
            compress = raise(base.compress, crouch),
            focus = raise(base.focus, focus),
            excitement = raise(base.excitement, energy),
        )
    }
}

// 每段都用本地时间驱动。抬爪、翅展、天线、尾摆等交给原模型的关节解算。
private val plans = mapOf(
    "dino" to CharacterPlan(Habitat.MEADOW,
        FORAGE {
            follow(1.65f, 0.78f)
            lower(0.65f + 0.33f * beat(4f))
            left = 2.6f * beat(3.3f, 0.15f)
            reach = left * 0.23f
            lag = -neck
        },
        STRETCH {
            val lift = 0.58f + 0.42f * sin(1.6f * t)
            up = lift
            pitch = 0.16f * lift
            left = 3.1f * lift
            right = 1.9f + 1.3f * sin(1.6f * t - 0.52f)
            lag = 0.25f * cos(1.6f * t)
        }),
    "dragon" to CharacterPlan(Habitat.SKY,
        GLIDE {
            follow(1.25f, 0.67f)
            reach = 0.72f + 0.18f * cos(2.2f * t)
            rise = 1.7f * sin(2.2f * t)
            bank = 0.12f * sin(1.25f * t)
            energy = 0.35f
        },
        BANK {
            follow(1.68f)
            bank = 0.28f * cos(1.68f * t)
            rise = 1.2f * sin(3.36f * t)
            reach = 0.55f * beat(3.36f)
            energy = 0.78f
        }),
    "tiger" to CharacterPlan(Habitat.FOREST,
        LOOKOUT {
            follow(1.3f)
            crouch = 0.5f * beat(2.6f)
            earL = -0.55f * beat(4.5f)
            earR = 0.48f * beat(4.5f, 0.23f)
            focus = 0.8f
        },
        PLAY {
            follow(2.1f)
            val swat = beat(4.2f, 0.19f)
            left = 3.6f * swat
            reach = 0.8f * swat
            crouch = 0.62f * beat(4.2f, -0.3f)
            lag = -neck
        }),
    "lion" to CharacterPlan(Habitat.MEADOW,
        LOOKOUT {
            follow(0.96f, 1.08f)
            pitch = 0.1f
            up = 0.42f
            lag = 0.48f * cos(t)
            earR = 0.6f * beat(3.7f)
        },
        STRETCH {
            val stretch = beat(1.6f)
            lower(0.78f * stretch)
            crouch = 0.74f * stretch
            reach = 0.92f * stretch
            left = 1.7f * stretch
            right = 1.7f * beat(1.6f, 0.14f)
            lag = 0.31f * sin(2.9f * t)
        }),
    "robot" to CharacterPlan(Habitat.WORKSHOP,
        SCAN {
            follow(1.75f)
            up = 0.7f * sin(3.5f * t)
            earL = 0.55f * beat(5f)
            earR = 0.55f * beat(5f, 0.42f)
            focus = 0.82f
        },
        TINKER {
            lower(0.92f)
            gaze = 0.45f * sin(4.4f * t)
            left = 2.2f
            right = 1.2f + 2f * beat(6.5f)
            close = 1.9f
            reach = 0.52f * beat(6.5f, 0.24f)
        }),
    "cat" to CharacterPlan(Habitat.STUDY,
        // 左右爪轮流按下，手腕的前后差由 DollRig 解算。
        PLAY {
            val press = sin(5f * t)
            lower(0.68f)
            left = 2.3f + 1.35f * press
            right = 2.3f - 1.35f * press
            bank = 0.07f * press
            close = 0.75f
            earR = 0.54f * beat(4f)
        },
        STRETCH {
            val arch = 0.52f + 0.42f * sin(t * 1.58f)
            crouch = arch
            reach = arch
            lower(arch)
            earL = -0.55f * arch
            earR = 0.55f * arch
            turn = 0.2f * cos(1.58f * t)
        }),
    "dog" to CharacterPlan(Habitat.MEADOW,
        SNIFF {
            follow(2.24f, 0.78f)
            lower(0.72f + 0.26f * beat(9.2f))
            crouch = 0.38f
            reach = 0.45f
            lag = 0.35f * cos(t * 2.25f)
        },
        PLAY {
            follow(2.5f)
            up = 0.78f * cos(2.5f * t)
            right = 3.5f * beat(2.5f, 0.3f)
            left = 3.1f * beat(2.5f, 1.54f)
            bank = -0.15f * gaze
            energy = 0.92f
        }),
    "bunny" to CharacterPlan(Habitat.MEADOW,
        FORAGE {
            lower(0.7f + 0.2f * beat(7.2f))
            left = 2.4f
            right = 2.4f
            close = 2.1f
            earL = -0.46f * beat(5.8f)
            earR = 0.37f * beat(5.8f, 0.23f)
        },
        LOOKOUT {
            follow(1.8f)
            earL = -0.74f * beat(3.6f)
            earR = 0.74f * beat(3.6f, 0.33f)
            bank = 0.13f * gaze
            up = 0.41f
        }),
    "fox" to CharacterPlan(Habitat.FOREST,
        SNIFF {
            follow(1.42f)
            up = 0.64f + 0.24f * sin(t * 7.8f)
            pitch = 0.12f
            earL = 0.5f * gaze
            earR = 0.45f * gaze
            lag = -0.4f * gaze
        },
        LOOKOUT {
            follow(1.09f, 1.23f)
            bank = 0.13f * cos(2.18f * t)
            earR = 0.6f * beat(4.35f)
            energy = 0.54f
        }),
    "nine_tail_fox" to CharacterPlan(Habitat.FOREST,
        LOOKOUT {
            follow(1.2f, 1.12f)
            up = 0.48f * cos(t * 2.4f)
            lag = -0.72f * sin(1.2f * t - 0.5f)
            focus = 0.62f
        },
        PLAY {
            follow(2.4f)
            right = 2.9f * beat(2.4f, 0.25f)
            left = 2.9f * beat(2.4f, 1.56f)
            reach = 0.56f * beat(4.8f)
            lag = -0.7f * sin(t * 2.4f - 0.8f)
        }),
    "cube_bot" to CharacterPlan(Habitat.WORKSHOP,
        TINKER {
            lower(0.84f)
            left = 1.6f + 1.4f * sin(5f * t)
            right = 1.6f - 1.4f * sin(5f * t)
            close = 1.45f
            neck = 0.18f * sin(5f * t + 0.7f)
            crouch = 0.36f * beat(5f)
        },
        SIGNAL {
            up = 0.55f
            right = 2.9f + 1.2f * cos(6.2f * t)
            turn = 0.22f * sin(2f * t)
            earR = 0.55f * beat(6.2f, 0.16f)
            earL = -0.3f * beat(3.1f)
        }),
    "cube_tv" to CharacterPlan(Habitat.STUDY,
        SIGNAL {
            follow(1.76f, 0.73f)
            earL = 0.75f * beat(4.9f)
            earR = 0.75f * beat(4.9f, 0.49f)
            bank = 0.18f * cos(t * 1.76f)
        },
        READ {
            lower(0.76f)
            gaze = 0.91f * sin(3.6f * t)
            neck = 0.14f * sin(3.6f * t - 0.65f)
            right = 1.45f + 1.6f * beat(2.2f)
            left = 1.7f
            close = 1.1f
        }),
    "cube_knight" to CharacterPlan(Habitat.FOREST,
        LOOKOUT {
            follow(1.14f)
            left = 2.9f
            close = 0.55f
            reach = 0.53f + 0.3f * sin(2.28f * t)
        },
        // 右手只举剑致意，保持左盾受力，不触发攻击片段。
        SIGNAL {
            val salute = beat(1.82f)
            right = 4.2f * salute
            left = 1.4f
            pitch = -0.13f * salute
            up = -0.6f * salute
            turn = 0.16f * cos(1.82f * t)
        }),
    "cube_astro" to CharacterPlan(Habitat.ORBIT,
        ORBIT {
            follow(1.56f)
            bank = -0.18f * gaze
            rise = 2.2f * cos(1.56f * t)
            reach = 0.52f + 0.29f * sin(3.12f * t)
            right = 2.1f
        },
        SCAN {
            follow(1.05f, 1.1f)
            up = 0.9f * cos(2.1f * t)
            pitch = 0.12f * up
            left = 2f + 1.75f * sin(2.1f * t)
            reach = 0.46f * beat(2.1f)
        }),
    "cube_arcade" to CharacterPlan(Habitat.WORKSHOP,
        // 目光先追踪，摇杆和按钮随后响应。
        PLAY {
            follow(3.1f, 0.86f)
            neck = 0.4f * sin(3.1f * t - 0.55f)
            left = 3.9f * beat(8.2f)
            right = 3.9f * beat(8.2f, 0.28f)
            crouch = 0.23f * beat(4.1f)
        },
        SIGNAL {
            val flash = beat(3.2f)
            up = 0.55f * flash
            left = 4f * flash
            right = left
            bank = 0.16f * cos(1.6f * t)
        }),
    "cube_cat" to CharacterPlan(Habitat.STUDY,
        PLAY {
            follow(2.65f)
            right = 3.72f * beat(2.65f, 0.19f)
            reach = right * 0.22f
            earL = 0.54f * beat(5.3f)
            lag = -0.35f * gaze
        },
        LOOKOUT {
            follow(1.54f)
            earL = 0.53f + 0.31f * sin(3.08f * t)
            earR = 0.5f - 0.3f * sin(3.08f * t)
            bank = 0.14f * gaze
        }),
    "cube_dino" to CharacterPlan(Habitat.MEADOW,
        FORAGE {
            follow(1.55f, 0.68f)
            lower(0.84f)
            // 长吻沿模型的横轴伸出，觅食时要顺着吻部的方向探低，尾巴反向抬起。
            val bite = beat(3.1f)
            crouch = 0.68f * bite
            reach = 0.56f + 0.27f * bite
            energy = 0.74f * beat(6.2f, 0.18f)
            lag = -0.48f * gaze
        },
        STRETCH {
            val yawn = beat(1.48f)
            up = 0.8f * yawn
            pitch = 0.18f * yawn
            energy = yawn
            left = 2.6f * yawn
            right = 2.6f * yawn
            lag = 0.7f * cos(1.48f * t)
        }),
    "cube_owl" to CharacterPlan(Habitat.SKY,
        GLIDE {
            follow(1.54f)
            up = -0.65f
            reach = 0.76f + 0.12f * cos(t * 2.4f)
            rise = 1.5f * sin(2.4f * t)
            earL = 0.55f * beat(3.08f)
            earR = 0.55f * beat(3.08f, 0.35f)
        },
        BANK {
            follow(1.85f)
            bank = 0.22f * sin(t * 1.85f)
            left = 1.52f + 1.4f * gaze
            right = 1.52f - 1.4f * gaze
            reach = 0.57f
            rise = 0.86f * cos(3.7f * t)
        }),
    "cube_core" to CharacterPlan(Habitat.ORBIT,
        ORBIT {
            turn = 0.46f * sin(1.14f * t)
            pitch = 0.13f * cos(1.14f * t)
            bank = 0.17f * sin(1.14f * t - 0.6f)
            reach = 0.47f + 0.33f * cos(2.28f * t)
            lag = -turn
        },
        SIGNAL {
            val expand = beat(4.18f)
            reach = 0.85f * expand
            energy = expand
            rise = 1.8f * expand
            gaze = sin(2.09f * t)
        }),
    "head_bot" to CharacterPlan(Habitat.WORKSHOP,
        SCAN {
            follow(2.16f)
            up = 0.75f * cos(4.32f * t)
            lag = -0.38f * gaze
        },
        SIGNAL {
            earL = 0.56f * beat(6.3f)
            earR = 0.56f * beat(6.3f, 0.38f)
            lag = 0.55f * cos(3.15f * t)
            bank = 0.14f * sin(3.15f * t)
        }),
    "head_kitty" to CharacterPlan(Habitat.STUDY,
        PLAY {
            follow(2.71f)
            up = 0.69f * cos(2.71f * t)
            reach = 0.63f * beat(5.42f)
            bank = 0.17f * gaze
        },
        LOOKOUT {
            follow(1.36f)
            earL = 0.58f * beat(4f)
            earR = 0.58f * beat(4f, 0.31f)
            lag = 0.34f * cos(t * 1.36f)
        }),
    "head_tv" to CharacterPlan(Habitat.WORKSHOP,
        SCAN {
            follow(2.8f, 1.14f)
            neck = 0.34f * sin(2.8f * t - 0.25f)
            earR = 0.62f * beat(5.6f)
        },
        SIGNAL {
            earL = 0.7f * beat(4.48f)
            earR = -0.45f * beat(4.48f, 0.34f)
            neck = 0.28f * cos(2.24f * t)
            reach = 0.54f * beat(2.24f)
        }),
    "head_shiba" to CharacterPlan(Habitat.MEADOW,
        SNIFF {
            follow(1.68f, 0.83f)
            lower(0.63f)
            reach = 0.45f + 0.4f * beat(9f)
            lag = -0.4f * gaze
        },
        PLAY {
            follow(2.42f)
            bank = 0.22f * cos(2.42f * t)
            up = 0.6f
            energy = 0.76f + 0.22f * sin(5.9f * t)
        }),
    "head_frog" to CharacterPlan(Habitat.POND,
        LOOKOUT {
            follow(2.05f, 1.26f)
            crouch = 0.52f * beat(2.05f)
            up = 0.79f * sin(4.1f * t)
        },
        FORAGE {
            follow(2.35f)
            val snap = beat(4.7f, 0.31f)
            reach = 0.88f * snap
            energy = 0.93f * snap
            crouch = 0.64f * beat(4.7f)
        }),
    "head_panda" to CharacterPlan(Habitat.FOREST,
        FORAGE {
            lower(0.58f)
            neck = 0.22f * sin(1.72f * t)
            reach = 0.46f * beat(6.88f)
            earL = 0.58f * beat(3.44f)
        },
        STRETCH {
            pitch = 0.15f * sin(1.52f * t)
            bank = 0.2f * cos(1.52f * t)
            earL = -0.5f * cos(1.52f * t)
            earR = -earL
        }),
    "head_dev" to CharacterPlan(Habitat.STUDY,
        READ {
            lower(0.89f)
            gaze = 1.11f * sin(4.2f * t)
            neck = 0.18f * sin(4.2f * t - 0.83f)
            reach = 0.43f * beat(2.1f)
        },
        SIGNAL {
            follow(1.7f, 0.65f)
            earL = 0.6f * beat(6.8f)
            earR = 0.6f * beat(6.8f, 0.27f)
            pitch = 0.14f * sin(3.4f * t)
        }),
    "head_slime" to CharacterPlan(Habitat.REEF,
        SWIM {
            follow(1.52f, 0.82f)
            rise = 2f * cos(t * 2f)
            lag = 0.46f * sin(t * 2f - 0.42f)
            crouch = 0.61f * beat(4f)
        },
        DIVE {
            val dip = beat(1.39f)
            lower(dip)
            rise = -2.6f * dip
            crouch = 0.86f * beat(1.39f, -0.34f)
            lag = 0.49f * cos(t * 1.39f)
        }),
    "head_king" to CharacterPlan(Habitat.ORBIT,
        ORBIT {
            follow(1.24f, 1.1f)
            bank = 0.11f * cos(1.24f * t)
            reach = 0.55f * beat(2.48f)
            lag = -0.34f * gaze
        },
        SIGNAL {
            val nod = beat(2.1f)
            lower(nod)
            crouch = 0.59f * nod
            lag = 0.58f * sin(2.1f * t - 0.47f)
        }),
    // 旧头像仍可在历史会话出现。
    "sprout" to CharacterPlan(Habitat.MEADOW,
        STRETCH {
            up = 0.72f
            left = 2.6f + 1.1f * sin(1.72f * t)
            right = 2.6f + 1.1f * sin(1.72f * t - 0.26f)
            lag = 0.56f * cos(t * 1.72f)
        },
        PLAY {
            follow(2.55f)
            left = 3.5f * beat(2.55f)
            right = 3.5f * beat(2.55f, 1.22f)
            lag = -0.52f * gaze
        }),
)

internal fun characterProfile(id: String): SceneProfile = plans[id]?.profile ?: error(id)

/** 不分配目标片段的状态（含工作、睡眠）与不属于当前角色的动作一律原样通过。 */
internal fun StackPose.characterScene(id: String, scene: SceneFrame): StackPose {
    val move = plans[id]?.gestures?.get(scene.action) ?: return this
    val weight = scene.intensity.coerceIn(0f, 1f)
    if (weight == 0f) return this
    val bias = when {
        HiResSculpt.isCubeHead(id) -> 0.22f
        HiResSculpt.isBlockChar(id) -> 0.24f
        id == "sprout" -> 0.16f
        else -> 0f
    }
    // 人偶的眼睛贴在弧面上，过大的转角会把远侧眼睛推到轮廓外。
    val limit = when {
        bias != 0f -> 0.88f
        id == "nine_tail_fox" -> 1.0f
        else -> 0.40f
    }
    val motion = Gesture(scene.seconds).apply(move)
    val viewYaw = scene.yaw + bias
    motion.trackProp(id, scene, viewYaw)
    return motion.applyTo(this, weight, yaw + neck + viewYaw, limit)
}

/** 纯方头没有手臂。用原片段的节拍驱动耳、天线、眼座或头饰，不从共用的笑脸猜动作。 */
internal fun StackPose.headGesture(id: String, action: String): StackPose {
    if (!HiResSculpt.isCubeHead(id)) return this
    val t = elapsedSec
    val beat = when (action) {
        "wave" -> sin(t * 12f)
        "clap" -> (pawIn / 2.8f).coerceIn(0f, 1f)
        "salute" -> 1f
        "stretch" -> sin(t * 1000f * kotlin.math.PI.toFloat() / PixelStack.clipDurationMs(action))
        "coffee" -> 0.5f + 0.5f * sin(t * 2.2f)
        else -> return this
    }
    val weight = if (action == "coffee") 1f else {
        val progress = t * 1000f / PixelStack.clipDurationMs(action)
        val fade = (minOf(progress, 1f - progress) * 6f).coerceIn(0f, 1f)
        fade * fade * (3f - 2f * fade)
    }
    if (weight == 0f) return this
    val gesture = Gesture(t).apply {
        when (action) {
            "wave" -> {
                bank = 0.19f * beat
                gaze = 0.7f * beat
                neck = 0.14f * sin(t * 12f - 0.5f)
            }
            "clap" -> {
                pitch = 0.095f - 0.25f * beat
                rise = 0.85f - 1.8f * beat
                crouch = 0.55f * beat
            }
            "salute" -> {
                bank = -0.18f
                pitch = 0.16f
                up = 0.92f
                focus = 0.94f
            }
            "stretch" -> {
                pitch = 0.23f * beat
                up = 0.86f * beat
                rise = 1.2f * beat
            }
            "coffee" -> {
                lower(0.84f * beat)
                neck = 0.26f * beat
                reach = 0.58f * beat
            }
        }
        val paired = action != "salute" && action != "wave"
        when (id) {
            "head_bot" -> { // 平行灯杆向两边亮相
                earR = 0.91f * beat
                earL = if (paired) earR else -0.30f * beat
                lag = 0.52f * beat
            }
            "head_kitty" -> {
                earR = 0.86f * beat
                earL = if (paired) earR else -0.48f * beat
                reach = maxOf(reach, 0.4f * abs(beat))
            }
            "head_tv" -> { // V 形天线内收，右侧旋钮随视线转动
                earR = 0.86f * beat
                earL = if (paired) earR else 0f
                gaze += 0.72f * beat
            }
            "head_shiba" -> {
                earR = 0.82f * beat
                earL = -0.51f * beat
                energy = abs(beat)
                lag = -0.46f * beat
            }
            "head_frog" -> {
                reach = 0.90f * abs(beat)
                crouch = 0.78f * abs(beat)
                up += 0.47f * beat
            }
            "head_panda" -> {
                earR = 0.75f * beat
                earL = if (paired) earR else -earR
                lag = -0.82f * beat
            }
            "head_dev" -> {
                earR = 0.92f * beat
                earL = if (paired) earR else 0f
                focus = abs(beat)
                gaze += 0.52f * beat
            }
            "head_slime" -> {
                crouch = 0.91f * abs(beat)
                lag = 0.78f * beat
                bank += 0.09f * beat
            }
            "head_king" -> {
                lag = -0.72f * beat
                reach = 0.86f * abs(beat)
                pitch -= 0.12f * beat
            }
        }
    }
    return gesture.applyTo(this, weight, yaw + neck + 0.22f, 0.88f)
}
