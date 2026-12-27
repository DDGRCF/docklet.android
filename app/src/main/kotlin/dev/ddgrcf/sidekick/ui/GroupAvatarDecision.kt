package dev.ddgrcf.sidekick.ui

import android.animation.ValueAnimator
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.currentStateAsState
import dev.ddgrcf.sidekick.decision.*
import dev.ddgrcf.sidekick.proto.v1.AgentGroup
import dev.ddgrcf.sidekick.proto.v1.AgentGroupPost
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** 群聊使用本页发送的请求号和公开问题序号。与原会话共用形象时也独立维护上下文。 */
internal class GroupAvatarDecision(
    private val roomId: String,
    private val member: String,
    private val scope: CoroutineScope,
    private val evaluate: suspend (DecisionInput) -> DecisionChoice?,
    private val play: (DecisionInput, DecisionChoice) -> Unit,
    private val clear: () -> Unit,
) {
    private data class Submission(val id: String, val after: Long, val roster: List<String>, val listening: Boolean)
    private var submission: Submission? = null
    private var request = ""
    private var roster = emptyList<String>()
    var topic by mutableLongStateOf(0L)
        private set
    private var cursor = 0L
    private var history = emptyList<DecisionTurn>()
    private var pending: Job? = null

    /** 用户手势只撤销尚未展示的结果，不丢弃本轮已经公开的上下文。 */
    fun cancel() {
        if (pending == null) return
        pending?.cancel()
        pending = null
        clear()
    }

    fun close() {
        cancel()
        submission = null
        request = ""
        topic = 0L
        roster = emptyList()
        history = emptyList()
    }

    /** 仅记住本页本次提交的身份，不保留草稿。快照确认之后才向模型提供公开消息。 */
    fun submitting(room: AgentGroup, requestId: String, listening: Boolean) {
        if (room.id != roomId || requestId == request || requestId.isBlank()) return
        if (room.posts.any { it.kind == "question" && it.request_id == requestId }) return
        cancel()
        submission = Submission(requestId, room.posts.lastOrNull()?.seq ?: 0L, room.members, listening)
    }

    fun observe(room: AgentGroup, members: List<DecisionMember>, blocked: Boolean) {
        if (room.id != roomId) return
        submission?.let { sent ->
            if (room.members != sent.roster) {
                close()
                return
            }
            // RPC 回执丢失时，轮询到同一问题同样可以确认。切页会清除 submission。
            val question = room.posts.firstOrNull {
                it.seq > sent.after && it.kind == "question" && it.author == "human" && it.request_id == sent.id
            }
            if (question != null) {
                submission = null
                if (roster != room.members) close()
                cancel()
                roster = room.members
                request = if (sent.listening) sent.id else ""
                topic = 0L
                cursor = maxOf(cursor, question.seq - 1L)
            }
        }
        if (request.isBlank()) return
        if (room.stage == "stopped" || room.stage == "interrupted" || room.members != roster || member !in roster) {
            close()
            return
        }
        val self = members.firstOrNull { it.agent == member } ?: return
        if (blocked) cancel()
        var changed = false
        // 一个快照可包含多条新帖。按序加入上下文，只有最新一条触发推理。
        for (post in room.posts) {
            if (post.seq <= cursor) continue
            cursor = post.seq
            if (post.request_id != request) {
                if (post.kind == "question") {
                    close()
                    return
                }
                continue
            }
            val turn = if (post.kind == "question" && post.author == "human" && post.topic_seq == post.seq) {
                topic = post.seq
                DecisionTurn("user", "user", post.text.trim(), post.mentions.filter { it in room.members })
            } else {
                if (topic == 0L || post.topic_seq != topic || post.author !in room.members) continue
                val text = post.replyBody() ?: continue
                DecisionTurn(if (post.author == member) "assistant" else "peer", post.author, text)
            }
            if (turn.text.isEmpty() || turn.text.length > 4096) {
                cancel()
                history = emptyList()
                changed = false
                continue
            }
            history = history.takeLast(7) + turn
            changed = true
        }
        if (!changed || blocked) return
        cancel()
        val input = DecisionInput("group", self, members.filterNot { it.agent == member }, history)
        pending = scope.launch {
            val choice = evaluate(input) ?: return@launch
            ensureActive()
            play(input, choice)
        }
    }

    /** 仅过滤协议保留的资料首行与静默标记。 */
    private fun AgentGroupPost.replyBody(): String? {
        if (kind != "answer" && kind != "review" && kind != "summary") return null
        val raw = text.trim()
        val header = raw.substringBefore('\n').removePrefix("{").trimStart()
        val body = if (raw.startsWith('{') && header.startsWith("\"group_self\"") &&
            header.removePrefix("\"group_self\"").trimStart().startsWith(':')) {
            raw.substringAfter('\n', "").trim()
        } else raw
        return body.takeUnless { it.isEmpty() || it == "NO_REPLY" || it == "NO_REPLY_END" }
    }
}

internal enum class GroupReactionMode { INACTIVE, AUTOMATIC, MODEL }

@Composable
internal fun groupReactionMode(): GroupReactionMode {
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    if (lifecycle != Lifecycle.State.RESUMED || !LocalWindowInfo.current.isWindowFocused ||
        !ValueAnimator.areAnimatorsEnabled()) return GroupReactionMode.INACTIVE
    val model = DecisionModel.get(LocalContext.current)
    fun modeFor(state: DecisionState) = when {
        state.powerPaused -> GroupReactionMode.INACTIVE
        state.enabled -> GroupReactionMode.MODEL
        else -> GroupReactionMode.AUTOMATIC
    }
    val mode by remember(model) { model.state.map { modeFor(it) }.distinctUntilChanged() }
        .collectAsStateWithLifecycle(initialValue = modeFor(model.state.value))
    return mode
}

/** 群页面每名已配置形象的成员持有独立任务，所有人共用进程中的单份权重。 */
@Composable
internal fun BindGroupDecisions(
    room: AgentGroup,
    active: Set<String>,
    states: Map<String, String>,
    decisions: MutableMap<String, GroupAvatarDecision>,
    identity: (String) -> AgentIdentity?,
    controller: (String) -> AgentAvatarController,
) {
    val model = DecisionModel.get(LocalContext.current)
    val identities = room.members.associateWith(identity)
    if (identities.values.none { it != null }) return
    val members = room.members.map { tool ->
        decisionMember(tool, identities[tool], if (tool in active) "working" else "idle")
    }
    LaunchedEffect(model) { model.warmUp() }
    for (tool in room.members) {
        if (identities[tool] == null) continue
        key(room.id, tool) {
            val ctrl = controller(tool)
            val scope = rememberCoroutineScope()
            val runner = remember(ctrl, model) {
                GroupAvatarDecision(room.id, tool, scope, evaluate = { model.evaluate(it) },
                    play = { input, choice -> if (ctrl.decision == null) applyDecision(ctrl, input, choice) },
                    clear = { if (ctrl.decision == null) ctrl.director.clearDecision() })
            }
            DisposableEffect(runner) {
                decisions[tool] = runner
                ctrl.groupDecision?.close()
                ctrl.groupDecision = runner
                onDispose {
                    runner.close()
                    if (ctrl.groupDecision === runner) ctrl.groupDecision = null
                    if (decisions[tool] === runner) decisions.remove(tool)
                }
            }
            val blocked = states[tool] == "approval" || states[tool] == "input"
            LaunchedEffect(runner, room, members, blocked) {
                runner.observe(room, members, blocked)
            }
        }
    }
}
