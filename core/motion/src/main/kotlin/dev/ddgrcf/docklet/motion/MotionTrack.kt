package dev.ddgrcf.docklet.motion

import dev.ddgrcf.docklet.motion.behavior.Feeling
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/** 每个可见角色一条时间线。身体节律只从帧间隔累加，表演片段另用局部时钟。 */
class MotionTrack(variationSeed: Int = Random.nextInt()) {
    private val variation = GestureVariation(Random(variationSeed))
    var feeling = Feeling.CALM
    private var lastMs = -1L
    private var startMs = 0L
    private var action = ""
    private var phaseMs = 0.0
    private var orbitMs = 0.0
    private var pace = 1f
    private var targetPace = 1f
    private var orbitRate = 1f
    private var orbitTarget = 1f
    private val spring = PixelStack.StackPoseSpring()

    fun sample(
        actor: PixelCharacter, request: String, nowMs: Long,
        interaction: StackInteraction = StackInteraction(), offsetMs: Long = 0L,
        localMs: Long? = null, reduced: Boolean = false, context: MotionContext = MotionContext.CHAT,
    ): StackPose {
        val body = actor.body
        val mode = body.mode
        val next = body.action(request)
        if (reduced) return PixelStack.pose(next, 0, reduced = true, character = actor)
        val now = maxOf(nowMs, lastMs)
        val first = lastMs < 0L
        val resumed = !first && now - lastMs > 600L
        val dt = if (lastMs < 0) 0f else (now - lastMs) * 0.001f
        val traits = actor.temperament
        val style = actor.style
        if (lastMs < 0) {
            phaseMs = (offsetMs + traits.offsetMs + PixelStack.phaseOffsetMs(actor.id)).toDouble()
            orbitMs = phaseMs
        }
        lastMs = now
        if (next != action) {
            action = next
            startMs = now
            variation.begin(next, now)
        }
        val target = when (action) {
            "stopped", "sleep_yawn" -> 0.45f
            "read", "thinking" -> 0.76f
            "working" -> 1.05f + interaction.streamRate.coerceIn(0f, 1f) * 0.44f
            "done", "celebrate", "soar", "swim", "run", "pounce", "jump", "salute", "hyper_hop" -> 1.45f
            else -> 0.94f + interaction.typingEnergy.coerceIn(0f, 1f) * 0.26f
        }
        val attitude = when (action) {
            "idle", "working", "read", "thinking" -> feeling
            else -> Feeling.CALM
        }
        val energy = when (attitude) {
            Feeling.TIRED -> 0.68f
            Feeling.WORRIED -> 0.86f
            Feeling.CURIOUS -> 1.09f
            Feeling.HAPPY -> 1.16f
            Feeling.CALM -> 1f
        }
        // 对指数变速曲线积分，低帧率打盹也按真实秒数推进，长时间离开后不补播中间帧。
        // 先走完上一状态的时间。刚醒时不能按工作速度走完整段打盹间隔。
        val paceDelta = targetPace - pace
        val change = paceDelta * (1f - exp(-dt * 5f))
        val tempo = 1000.0 * (0.84f + traits.energy * 0.32f)
        val elapsed = (targetPace * dt - change / 5f) * tempo
        pace += change
        phaseMs += elapsed
        // 盘旋轨道独立于脊柱行波。积分上一段速度，锁定目标时减速，释放后从当前位置恢复。
        val coils = body.slot in 9..12
        if (coils && dt > 0f && orbitRate != orbitTarget) {
            // 对两条指数速度曲线的乘积积分。交叉项的衰减率是 5 + 8，避免低帧率时漂移。
            val rateDelta = orbitRate - orbitTarget
            val decay = 1f - exp(-dt * 8f)
            val extra = targetPace * decay / 8f - paceDelta * (1f - exp(-dt * 13f)) / 13f
            orbitMs += elapsed * orbitTarget + rateDelta * extra * tempo
            orbitRate -= rateDelta * decay
        } else orbitMs += elapsed * orbitRate
        targetPace = target * energy
        val raw = PixelStack.pose(action, phaseMs.toLong(), interaction = style.respond(interaction),
            localElapsedMs = variation.timing(localMs ?: (now - startMs), traits), character = actor,
        ).headGesture(actor.id, action)
        orbitTarget = when {
            coils && raw.taskWeight > 0f -> 0.065f
            context == MotionContext.CHAT || context == MotionContext.LIST -> raw.sessionAmplitude
            else -> 1f
        }
        if (!coils || first || resumed) orbitRate = orbitTarget
        val base = if (action == "idle" || action == "thinking" || action == "working" || action == "read") {
            // 眼睛先看向目标，头部稍后跟随。慢呼吸和短暂探头不同步。
            val t = raw.animSec
            val curiosity = if (attitude == Feeling.CURIOUS) 1f else 0f
            val low = when (attitude) {
                Feeling.TIRED -> 1f
                Feeling.WORRIED -> 0.55f
                else -> 0f
            }
            val attention = 1f - kotlin.math.abs(interaction.lookX).coerceAtMost(1f)
            val floaty = mode != Locomotion.GROUND
            val idle = action == "idle"
            val breathing = if (floaty) 0.82f else 0f
            val head = body.build == BodyShape.HEAD
            raw.copy(
                gazeX = raw.gazeX + sin(t * 1.71f) * 0.18f * attention * (1f - interaction.gazePriority),
                pitch = raw.pitch + 0.13f * low - 0.07f * curiosity,
                rest = maxOf(raw.rest, low * 0.38f),
                focus = maxOf(raw.focus, 0.75f * curiosity),
                excitement = if (attitude == Feeling.HAPPY) maxOf(raw.excitement, 0.55f) else raw.excitement,
                roll = raw.roll + sin(t * 1.29f) * if (head) 0.046f else 0.027f,
                bobY = raw.bobY + low * 2f + sin(t * 2.02f) * energy * breathing,
                idleWeight = if (idle) context.attention * (1f - low) else 0f,
                earLag = raw.earLag + sin(t * 1.71f - 0.8f) * 0.13f,
            )
        } else raw
        val intensity = when {
            interaction.sleepy || interaction.dizzy || interaction.physicsScared ||
                interaction.tapProgress > 0f || interaction.sendProgress > 0f -> 0f
            action == "idle" -> if (attitude == Feeling.TIRED) 0.28f else 1f
            action == "thinking" -> 0.16f
            else -> 0f
        }
        // 正在跟手或找平衡时，减弱自主探头，避免随机动作抵消输入。
        val directed = maxOf(interaction.gazePriority, kotlin.math.abs(interaction.lookX), kotlin.math.abs(interaction.lookY),
            kotlin.math.abs(raw.balanceX), kotlin.math.abs(raw.balanceY),
            kotlin.math.abs(interaction.driftX), kotlin.math.abs(interaction.driftY),
            kotlin.math.abs(raw.depth), interaction.catchReach).coerceAtMost(1f)
        val targetPose = variation.pose(base, now, style, context, intensity * (1f - directed) * context.attention)
        val pose = body.orient(targetPose.withRetreat(body, interaction)).copy(orbitClock = (orbitMs * 0.001).toFloat())
        // 思考与工作切换时，性格动作可能和新目标同向叠加。按时间限制转头速度。
        val maxYawRate = when (action) {
            "thinking", "working", "read" -> kotlin.math.PI.toFloat()
            else -> Float.POSITIVE_INFINITY
        }
        if (resumed) spring.reset(pose)
        return spring.step(pose, dt, style.stiffness, maxYawRate)
    }
}
