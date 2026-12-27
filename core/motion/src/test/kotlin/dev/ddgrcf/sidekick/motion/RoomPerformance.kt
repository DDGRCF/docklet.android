package dev.ddgrcf.sidekick.motion

import dev.ddgrcf.sidekick.motion.behavior.Familiarity
import dev.ddgrcf.sidekick.motion.behavior.Feeling
import dev.ddgrcf.sidekick.motion.behavior.Visit
import kotlin.math.PI
import kotlin.math.sin

/** 位置来自本机当前座次，不能用外形、昵称或模型返回的字符串认人。 */
data class RoomSeat(
    val member: RoomMember,
    val character: PixelCharacter,
    val recent: List<String> = emptyList(),
    val busy: Boolean = false,
    val receptive: Boolean = true,
    /** 固定座次从左到右排列。会走动的小屋须对每个成员提供当前地面横坐标。 */
    val x: Float? = null,
)

/** 只在本机编排一轮互动。原 RoomSession 仍是养成、关系计分的唯一所有者。 */
class RoomPerformance private constructor(
    private val ids: List<String>, private val mode: Scene, private val revision: Long,
    val startsAt: Long, val first: Int, val second: Int,
    val opening: CompanionPerformance, val response: CompanionPerformance,
    val observer: CompanionPerformance?, private val moving: Boolean,
) {
    val replyAt = startsAt + opening.durationMs
    val endsAt = replyAt + maxOf(response.durationMs, observer?.durationMs ?: 0L)
    private var stopped = false

    fun cancel() { stopped = true }

    /** 席位、任务或模式改变时取消，跳过整段后不补演。基准姿势仍由原时间线负责。 */
    fun poses(
        now: Long, currentRevision: Long, currentMode: Scene, seats: List<RoomSeat>,
        base: List<StackPose>, reduced: Boolean = false, quiet: Boolean = false,
    ): List<StackPose> {
        if (stopped) return base
        if (quiet || reduced || now >= endsAt || revision != currentRevision || currentMode != mode ||
            seats.size != ids.size || base.size != ids.size || !positionsValid(seats, moving) ||
            seats.indices.any { seats[it].member.id != ids[it] } ||
            !ready(seats[first], now) || !ready(seats[second], now)) {
            cancel()
            return base
        }
        if (now < startsAt) return base
        val direction = facing(seats, first, second)
        return base.mapIndexed { index, pose ->
            when {
                now < replyAt && index == first -> opening.pose(pose, now, now - startsAt, direction)
                now >= replyAt && index == second -> response.pose(pose, now, now - replyAt, -direction)
                index == first || index == second -> {
                    val active = if (index == second) opening else response
                    val start = if (index == second) startsAt else replyAt
                    val u = ((now - start).toFloat() / active.durationMs).coerceIn(0f, 1f)
                    val glance = (if (index == first) direction else -direction) * sin(PI.toFloat() * u)
                    pose.copy(gazeX = pose.gazeX + 1.6f * glance, yaw = pose.yaw + 0.42f * glance)
                }
                now >= replyAt && observer != null && ready(seats[index], now) -> {
                    val target = if (opening.decision.intent == "share") first else second
                    observer.pose(pose, now, now - replyAt, facing(seats, index, target))
                }
                else -> pose
            }
        }
    }

    companion object {
        private fun positionsValid(seats: List<RoomSeat>, moving: Boolean) =
            seats.all { if (moving) it.x?.isFinite() == true else it.x == null }

        private fun facing(seats: List<RoomSeat>, from: Int, to: Int): Float {
            val x = seats[from].x ?: return if (from < to) 1f else -1f
            // 伙伴交错时视线经过正前方，避免瞬间从一侧跳到另一侧。
            return ((seats[to].x!! - x) / 32f).coerceIn(-1f, 1f)
        }

        private fun ready(seat: RoomSeat, now: Long) = seat.receptive && !seat.busy &&
            seat.member.mind.feeling(now) != Feeling.TIRED

        /** source、target 是触发事件已绑定的成员。三人场景没有明确对象时不猜测。 */
        fun plan(
            decision: ExpressionDecision, seats: List<RoomSeat>, source: String, target: String?,
            mode: Scene, visit: Visit, revision: Long, now: Long, safeAfter: Long = now,
            reduced: Boolean = false, quiet: Boolean = false,
        ): RoomPerformance? {
            if (quiet || reduced || mode == Scene.SOLO || decision.focus != "peer" ||
                seats.size !in 2..SharedRoom.CAPACITY) return null
            val moving = seats.first().x != null
            if (!positionsValid(seats, moving)) return null
            val ids = seats.map { it.member.id }
            if (ids.any { it.isBlank() } || ids.distinct().size != seats.size) return null
            val a = ids.indexOf(source)
            if (a < 0) return null
            val b = if (target == null && seats.size == 2) 1 - a else ids.indexOf(target ?: return null)
            if (b < 0 || a == b || !ready(seats[a], now) || !ready(seats[b], now)) return null
            val duel = decision.intent == "challenge"
            if (mode == Scene.CHAT && duel || mode == Scene.SPAR && !duel) return null
            val familiar = visit.bond(ids[a], ids[b]).level != Familiarity.NEW
            val worried = seats[b].member.mind.feeling(now) == Feeling.WORRIED
            if (duel && (worried || (!familiar && mode == Scene.AUTO))) return null
            val reply = when (decision.intent) {
                "invite" -> if (familiar) "welcome" else "ack"
                "share", "insight" -> "ponder"
                "comfort", "encourage", "apology" -> if (worried) "listen" else "thanks"
                "challenge" -> "challenge"
                "play" -> if (familiar) "play" else "listen"
                "welcome", "thanks" -> "ack"
                "celebrate" -> "encourage"
                "rest" -> "rest"
                else -> return null
            }
            val gentle = !familiar || worried || decision.strength == "soft"
            val strength = if (gentle) "soft" else "normal"
            fun build(i: Int, other: Int, request: ExpressionDecision) = CompanionPerformance.plan(
                seats[i].character, request, seats[i].recent, seats[i].member.mind.fatigue(now),
                peerDirection = if (facing(seats, i, other) >= 0) 1 else -1,
            )
            val opening = build(a, b, if (gentle && decision.strength in listOf("normal", "strong"))
                decision.copy(strength = "soft") else decision) ?: return null
            val response = build(b, a, ExpressionDecision(reply, "peer", strength, "after")) ?: return null
            val c = seats.indices.firstOrNull { it != a && it != b }
            val observer = if (c != null && ready(seats[c], now) && (duel || decision.intent in setOf("celebrate", "share"))) {
                if (decision.intent == "share") build(c, a, ExpressionDecision("listen", "peer", "soft", "after"))
                else build(c, b, ExpressionDecision("encourage", "peer", "soft", "after"))
            } else null
            val start = if (decision.timing == "after") maxOf(now, safeAfter) else now
            return RoomPerformance(ids, mode, revision, start, a, b, opening, response, observer, moving)
        }
    }
}
