package dev.ddgrcf.sidekick.motion

import kotlin.math.PI
import kotlin.math.sin

/** 模型只提供表现建议。调用者决定是否接纳，after 从当前动作安全结束时起计时。 */
data class ExpressionDecision(val intent: String, val focus: String, val strength: String, val timing: String)

/** 在角色原有姿势上添加视线、预备动作、主体动作和收势，不占用手势或物理事件的优先级。 */
class CompanionPerformance private constructor(
    private val character: PixelCharacter,
    val decision: ExpressionDecision,
    val action: String,
    private val amplitude: Float,
    internal val direction: Float,
) {
    private val traits = character.temperament
    private val lead = (520 - 190 * traits.curiosity).toLong()
    private val main = if (PixelStack.isLoopingAction(action)) 1250L else PixelStack.clipDurationMs(action)
    val durationMs = lead + main + 670L
    private val floating = Locomotion.of(character.id) != Locomotion.GROUND ||
        character.id == "cube_core" || character.id == "cube_astro"
    private val mechanical = character.screenFace || character.id in setOf("robot", "cube_bot", "head_bot")
    private val head = character.id.startsWith("head_")

    /** t 是本段时间，now 是单调时钟。角色原有的呼吸和游动时钟始终连续。 */
    fun pose(base: StackPose, now: Long, t: Long): StackPose = pose(base, now, t, direction)

    internal fun pose(base: StackPose, now: Long, t: Long, direction: Float): StackPose {
        if (t <= 0 || t >= durationMs) return base
        val local = t - lead
        val u = (local.toFloat() / main).coerceIn(0f, 1f)
        val eyes = window(t, 0, 120, lead + main, durationMs - 280)
        val body = window(t, 90, lead, lead + main, durationMs)
        val weight = window(t, lead, lead + 190, lead + main - 160, lead + main + 110)
        val tilt = window(t, 100, lead, lead + 70, lead + 350)
        val tail = window(t, lead + main - 120, lead + main + 200, durationMs - 220, durationMs)
        val arc = sin(PI.toFloat() * u)
        val wave = sin(2f * PI.toFloat() * u)
        val target = PixelStack.pose(action, now, localElapsedMs = local.coerceIn(0L, main))
        val raw = if (weight > 0f) PixelStack.lerpPose(base, target, weight * amplitude) else base
        // 先看再转头。犹豫时回看任务，安慰时靠近并保持，松气时缓慢卸力。
        val turn = when (decision.intent) {
            "doubt", "clarify" -> direction * body - 1.4f * wave * arc
            "listen", "comfort" -> direction * body * 0.7f
            "share", "invite" -> direction * (body - 1.7f * tilt)
            else -> direction * body
        }
        val dip = when (decision.intent) {
            "relief" -> -0.65f * tilt + 1.3f * arc + 0.5f * tail
            "encourage" -> 0.7f * tilt + tail
            "apology", "comfort", "listen" -> tilt + 0.75f * body
            "insight", "caution", "celebrate", "challenge" -> tilt - arc
            else -> tilt * 0.6f
        }
        val sway = when {
            floating -> 0.50f * wave + 0.35f * turn
            mechanical -> 0.4f * (tilt - tail)
            head -> 0.9f * tilt - 0.6f * tail
            else -> 0.7f * tilt + 0.5f * wave - tail
        }
        val lift = if (floating) -2f * wave * arc else 4f * dip
        val paw = if (head || floating) 0f else when (decision.intent) {
            "comfort", "listen" -> 2.8f * body * traits.sociability
            "share", "invite", "encourage" -> 3f * tail + 1.4f * tilt
            else -> 0f
        }
        val posture = raw.copy(
            gazeX = raw.gazeX + (direction * eyes + turn * 0.6f) * amplitude,
            gazeZ = raw.gazeZ - dip * amplitude,
            yaw = raw.yaw + turn * (if (mechanical) 0.54f else 0.38f) * amplitude,
            pitch = raw.pitch + 0.21f * dip * amplitude,
            roll = raw.roll + 0.27f * sway * amplitude,
            shakeX = raw.shakeX + 8f * turn * amplitude,
            bobY = raw.bobY + lift * amplitude,
            squash = if (floating) raw.squash else raw.squash * (1f - 0.055f * dip * amplitude),
            earLag = raw.earLag + (eyes - body + sway) * amplitude,
            pawR = raw.pawR + paw * amplitude,
        )
        // 同一意图按身体结构分解成不同动作。所有附加位移都在段末归零。
        val accent = amplitude * when (decision.intent) {
            "encourage", "celebrate" -> 1f
            "doubt" -> 0.65f
            else -> return posture
        }
        val beat = sin(4f * PI.toFloat() * u) * arc * accent
        val hold = arc * accent
        val check = decision.intent == "doubt"
        return when (character.id) {
            "cat", "cube_cat" -> posture.copy(
                // 两爪交替探出，歪头时收回一只爪子。
                pawL = posture.pawL + if (check) 0f else 1.8f * (hold - beat),
                pawR = posture.pawR + 1.8f * (hold + beat),
                roll = posture.roll + if (check) 0.6f * hold else 0.23f * beat,
                earLag = posture.earLag + 0.7f * beat,
            )
            "robot", "cube_bot" -> posture.copy(
                // 先扫视，再分两拍点头，收势时手落下。
                yaw = posture.yaw + if (check) 0.36f * beat else 0f,
                pitch = posture.pitch + 0.3f * beat,
                pawR = posture.pawR + 2.6f * tilt * accent,
                focus = maxOf(posture.focus, hold),
            )
            "dragon", "azure_dragon", "ember_dragon", "storm_dragon", "frost_dragon" -> posture.copy(
                // 侧身抬首，身体弯曲量沿行波传到尾端。
                roll = posture.roll - 0.44f * hold,
                reach = maxOf(posture.reach, 0.68f * hold),
                earLag = posture.earLag + 1.3f * wave * hold,
            )
            else -> posture
        }
    }

    private fun window(t: Long, start: Long, up: Long, down: Long, end: Long): Float {
        val x = minOf((t - start).toFloat() / (up - start), (end - t).toFloat() / (end - down))
            .coerceIn(0f, 1f)
        return x * x * (3f - 2f * x)
    }

    companion object {
        // 第一项偏克制，后两项偏活跃。招牌动作由角色的骨骼和物种决定。
        internal val repertoire = mapOf(
            "listen" to listOf("idle", "peek", "nod"),
            "ack" to listOf("nod", "salute", "bow"),
            "clarify" to listOf("peek", "confused", "peek_right"),
            "ponder" to listOf("thinking", "read", "peek"),
            "search" to listOf("read", "search", "peek_right"),
            "insight" to listOf("peek", "surprised", "proud"),
            "doubt" to listOf("thinking", "confused", "peek_right"),
            "caution" to listOf("peek", "surprised", "scared"),
            "wait" to listOf("idle", "peek_right", "coffee"),
            "apology" to listOf("bow", "shy", "nod"),
            "comfort" to listOf("love", "nod", "shy"),
            "encourage" to listOf("nod", "clap", "salute"),
            "retry" to listOf("nod", "stretch", "salute"),
            "relief" to listOf("stretch", "coffee", "laugh"),
            "celebrate" to listOf("clap", "celebrate", "party"),
            "thanks" to listOf("bow", "love", "shy"),
            "welcome" to listOf("nod", "wave", "peek"),
            "rest" to listOf("sleep_yawn", "stretch", "coffee"),
            "refocus" to listOf("read", "thinking", "working"),
            "play" to listOf("shy", "dance", "laugh"),
            "challenge" to listOf("proud", "salute", "signature"),
            "invite" to listOf("peek", "wave", "nod"),
            "share" to listOf("read", "proud", "wave"),
        )

        fun plan(
            actor: PixelCharacter, decision: ExpressionDecision,
            recent: List<String> = emptyList(), fatigue: Float = 0f, reduced: Boolean = false,
            peerDirection: Int = 0,
        ): CompanionPerformance? {
            if (reduced || !fatigue.isFinite() || decision.timing !in listOf("now", "after")) return null
            val choices = repertoire[decision.intent] ?: return null
            val direction = when (decision.focus) {
                "user" -> 0f
                "peer" -> if (peerDirection == -1 || peerDirection == 1) peerDirection.toFloat() else return null
                "task" -> -0.85f
                "self" -> 0.28f
                else -> return null
            }
            val tired = fatigue >= 65f
            val strength = when (decision.strength) {
                "soft" -> 0.58f
                "normal" -> 0.84f
                "strong" -> 1f
                else -> return null
            }
            val restrained = tired || strength < 0.7f
            val order = when {
                restrained -> listOf(choices.first(), "nod", "idle")
                decision.intent == "celebrate" && strength == 1f ->
                    listOf(when (actor.id) {
                        "robot", "cube_bot", "head_bot" -> "salute"
                        "cat", "dog", "dragon", "azure_dragon", "cube_cat" -> "signature"
                        else -> "celebrate"
                    }) + choices.reversed()
                // 好动的伙伴也不应对陌生同伴突然发动招牌动作。
                actor.temperament.energy > 0.6f && decision.strength == "strong" -> choices.reversed()
                else -> listOf(choices[1], choices[0], choices[2])
            }
            val mode = Locomotion.of(actor.id)
            val candidates = order.map { mode.action(if (it == "signature") PixelStack.signatureAction(actor.id) else it) }
            val action = candidates.firstOrNull { it !in recent.takeLast(2) } ?: candidates.first()
            val amplitude = if (tired) 0.44f else strength * (0.90f + 0.10f * actor.temperament.energy)
            return CompanionPerformance(actor, decision, action, amplitude, direction)
        }
    }
}
