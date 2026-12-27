package dev.ddgrcf.sidekick.motion

import dev.ddgrcf.sidekick.motion.SceneAction.*
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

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

    fun applyTo(base: StackPose, weight: Float, facing: Float, turnLimit: Float): StackPose {
        val d = SculptCanvas.acquireBuffer().jointMix
        d[0] = base.yaw
        d[1] = base.roll
        d[2] = base.pitch
        d[3] = base.bobY
        d[4] = base.gazeX
        d[5] = base.gazeZ
        d[6] = base.neck
        d[7] = base.earLeft
        d[8] = base.earRight
        d[9] = base.earLag
        d[10] = base.pawL
        d[11] = base.pawR
        d[12] = base.pawIn
        d[13] = base.reach
        d[14] = base.compress
        d[15] = base.focus
        d[16] = base.excitement
        d[17] = turn
        d[18] = bank
        d[19] = pitch
        d[20] = rise
        d[21] = gaze
        d[22] = up
        d[23] = neck
        d[24] = earL
        d[25] = earR
        d[26] = lag
        d[27] = left
        d[28] = right
        d[29] = close
        d[30] = reach
        d[31] = crouch
        d[32] = focus
        d[33] = energy
        d[34] = weight
        d[35] = facing
        d[36] = turnLimit
        NativeRig.solve(6, d)
        return base.copy(
            yaw = d[0],
            roll = d[1],
            pitch = d[2],
            bobY = d[3],
            gazeX = d[4],
            gazeZ = d[5],
            neck = d[6],
            earLeft = d[7],
            earRight = d[8],
            earLag = d[9],
            pawL = d[10],
            pawR = d[11],
            pawIn = d[12],
            reach = d[13],
            compress = d[14],
            focus = d[15],
            excitement = d[16],
        )
    }
}

// 每段都用本地时间驱动。抬爪、翅展、天线、尾摆等交给原模型的关节解算。
internal enum class CharacterPlan(vararg clips: Pair<SceneAction, Gesture.() -> Unit>) {
    PANDA(
        FORAGE {
            // 探头寻找竹笋，一爪拨叶，另一爪稍后收拢。
            follow(1.35f, 0.74f)
            val brush = beat(2.7f, 0.15f)
            val gather = beat(2.7f, 0.53f)
            lower(0.52f + 0.43f * brush)
            left = 2.8f * brush
            right = 2.1f * gather
            close = 1.8f * gather
            reach = 0.65f * brush
            crouch = 0.35f * brush
            earL = -0.32f * beat(5.4f)
            earR = 0.34f * beat(5.4f, 0.21f)
        },
        STRETCH {
            val lift = 0.5f - 0.5f * cos(1.42f * t)
            up = lift
            pitch = 0.13f * lift
            rise = 1.6f * lift
            left = 3.5f * lift
            right = 3.5f * (0.5f - 0.5f * cos(1.42f * t - 0.35f))
            earL = -0.46f * lift
            earR = 0.46f * lift
            lag = 0.2f * sin(1.42f * t)
        }),
    CAPYBARA(
        LOOKOUT {
            // 耳尖先动，抬鼻探听，再缓缓转身。
            follow(0.94f, 0.86f)
            val sniff = beat(3.76f, 0.22f)
            pitch = 0.08f + 0.035f * sniff
            up = 0.22f + 0.32f * sniff
            earL = -0.42f * beat(3.76f)
            earR = 0.46f * beat(3.76f, 0.11f)
            lag = -0.3f * neck
        },
        STRETCH {
            val stretch = beat(1.12f)
            lower(0.66f * stretch)
            crouch = 0.58f * stretch
            reach = 0.76f * stretch
            left = 1.6f * stretch
            right = 1.6f * beat(1.12f, 0.16f)
            earL = 0.32f * stretch
            earR = -0.32f * stretch
        }),
    TIGER(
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
    LION(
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
    ROBOT(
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
    CAT(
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
    DOG(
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
    BUNNY(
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
    FOX(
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
    NINE_TAIL_FOX(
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
    CUBE_BOT(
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
    CUBE_TV(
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
    CUBE_KNIGHT(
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
    CUBE_ASTRO(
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
    CUBE_ARCADE(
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
    CUBE_CAT(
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
    CUBE_DINO(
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
    CUBE_OWL(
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
    CUBE_CORE(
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
    HEAD_BOT(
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
    HEAD_KITTY(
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
    HEAD_TV(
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
    HEAD_SHIBA(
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
    HEAD_FROG(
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
    HEAD_PANDA(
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
    HEAD_DEV(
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
    HEAD_SLIME(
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
    HEAD_KING(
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
        });

    val profile = SceneProfile(avatarActions(name))
    private val gestures = clips.toMap()

    fun animate(body: CompanionBody, pose: StackPose, frame: SceneFrame): StackPose {
        val move = gestures[frame.action] ?: return pose
        val weight = frame.intensity.coerceIn(0f, 1f)
        if (weight == 0f) return pose
        val gesture = Gesture(frame.seconds).apply(move)
        val facing = pose.yaw + pose.neck + (frame.yaw + body.build.bias)
        return gesture.applyTo(pose, weight, facing, body.turnLimit)
    }
}

/** 纯方头没有手臂。用原片段的节拍驱动耳、天线、眼座或头饰，不从共用的笑脸猜动作。 */
internal fun StackPose.headGesture(id: String, action: String): StackPose {
    val body = CompanionBody.requireBody(id)
    val model = (body.rig as? BodyRig.Joints)?.dynamics as? HeadDynamics ?: return this
    val t = elapsedSec
    val progress = when (action) {
        body.signature, "wave", "clap", "salute", "stretch" -> t * 1000f / PixelStack.clipDurationMs(action)
        "coffee" -> 0.5f
        else -> return this
    }
    val fade = (minOf(progress, 1f - progress) * 6f).coerceIn(0f, 1f)
    if (fade == 0f) return this
    val weight = fade * fade * (3f - 2f * fade)
    val gesture = Gesture(t).apply {
        if (action == body.signature) {
            // 原片段已有转头和升降，只补头部附件的节拍。触摸和体感仍由关节混合器限幅。
            val phase = progress * (2f * kotlin.math.PI.toFloat())
            when (model) {
                HeadDynamics.BOT -> {
                    // 起势与两次发射由主片段驱动，方头只补左右灯头的先后差。
                    earR = 0.12f * sin(phase)
                    earL = -earR
                    lag = 0.16f * sin(phase)
                }
                HeadDynamics.KITTY -> {
                    val press = sin(t * 10f)
                    earL = -0.86f * press
                    earR = -earL
                    lower(0.47f * abs(press))
                }
                HeadDynamics.TV -> {
                    earL = 0.78f * sin(phase * 2f)
                    earR = 0.78f * sin(phase * 2f - 0.84f)
                    gaze = 0.72f * cos(phase * 2f)
                }
                HeadDynamics.SHIBA -> {
                    earL = 0.85f * sin(phase * 4f - 0.65f)
                    earR = -earL
                    lag = -0.48f * cos(phase * 4f)
                }
                HeadDynamics.FROG -> {
                    // 着地时眼座下沉，升空时向外展开。
                    crouch = 0.74f * (1f - airborne)
                    reach = 0.87f * airborne
                    up = 0.65f * airborne
                }
                HeadDynamics.PANDA -> {
                    earL = 0.74f * cos(phase * 2f - 0.4f)
                    earR = earL
                    lag = 0.56f * sin(phase * 2f)
                    up = -0.6f * abs(sin(phase))
                }
                HeadDynamics.DEV -> {
                    earL = 0.86f * sin(phase)
                    earR = -earL
                    up = 0.48f * cos(phase * 2f)
                }
                HeadDynamics.SLIME -> {
                    // 游动时让叶片和表面高光随水流摆动，不触发落地压缩。
                    lag = -0.82f * sin(phase)
                    gaze = 0.56f * cos(phase)
                }
                HeadDynamics.KING -> {
                    reach = 0.92f * sin(phase * 0.5f)
                    up = 0.72f * reach
                    lag = -0.8f * sin(phase)
                }
            }
            return@apply
        }
        val beat = when (action) {
            "wave" -> sin(t * 12f)
            "clap" -> (pawIn / 2.8f).coerceIn(0f, 1f)
            "salute" -> 1f
            "stretch" -> sin(progress * kotlin.math.PI.toFloat())
            else -> 0.5f + 0.5f * sin(t * 2.2f)
        }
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
        when (model) {
            HeadDynamics.BOT -> { // 平行灯杆向两边亮相
                earR = 0.91f * beat
                earL = if (paired) earR else -0.30f * beat
                lag = 0.52f * beat
            }
            HeadDynamics.KITTY -> {
                earR = 0.86f * beat
                earL = if (paired) earR else -0.48f * beat
                reach = maxOf(reach, 0.4f * abs(beat))
            }
            HeadDynamics.TV -> { // V 形天线内收，右侧旋钮随视线转动
                earR = 0.86f * beat
                earL = if (paired) earR else 0f
                gaze += 0.72f * beat
            }
            HeadDynamics.SHIBA -> {
                earR = 0.82f * beat
                earL = -0.51f * beat
                energy = abs(beat)
                lag = -0.46f * beat
            }
            HeadDynamics.FROG -> {
                reach = 0.90f * abs(beat)
                crouch = 0.78f * abs(beat)
                up += 0.47f * beat
            }
            HeadDynamics.PANDA -> {
                earR = 0.75f * beat
                earL = if (paired) earR else -earR
                lag = -0.82f * beat
            }
            HeadDynamics.DEV -> {
                earR = 0.92f * beat
                earL = if (paired) earR else 0f
                focus = abs(beat)
                gaze += 0.52f * beat
            }
            HeadDynamics.SLIME -> {
                crouch = 0.91f * abs(beat)
                lag = 0.78f * beat
                bank += 0.09f * beat
            }
            HeadDynamics.KING -> {
                lag = -0.72f * beat
                reach = 0.86f * abs(beat)
                pitch -= 0.12f * beat
            }
        }
    }
    return gesture.applyTo(this, weight, yaw + neck + body.build.bias, body.turnLimit)
}
