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
import dev.ddgrcf.sidekick.motion.PixelStack
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** 单选输出直接对应动作，具体身体适配沿用 AvatarDirector 的 bodyAction。 */
internal val decisionClips = mapOf(
    "listen" to "peek", "ack" to "nod", "clarify" to "confused",
    "ponder" to "thinking", "search" to "search", "insight" to "surprised",
    "doubt" to "peek_right", "caution" to "scared", "wait" to "coffee",
    "apology" to "bow", "comfort" to "love", "encourage" to "clap",
    "retry" to "salute", "relief" to "stretch", "celebrate" to "celebrate",
    "thanks" to "shy", "welcome" to "wave", "rest" to "sleep_yawn",
    "refocus" to "read", "play" to "laugh", "challenge" to "proud",
    "invite" to "dance", "share" to "done",
)

/** 形象和性格来自现用的身体配置。自定义名称、工作站与会话 ID 都不传给模型。 */
internal fun decisionMember(tool: String, identity: AgentIdentity?, phase: String): DecisionMember {
    val avatar = PixelStack.character(identity?.portrait ?: PixelStack.defaultSlot(tool), identity?.motionGrowth)
    val nature = avatar.temperament
    val strongest = maxOf(nature.energy, nature.curiosity, nature.sociability)
    val personality = when {
        strongest < 0.55f -> "calm"
        strongest == nature.curiosity -> "curious"
        strongest == nature.energy -> "energetic"
        else -> "social"
    }
    return DecisionMember(tool, avatar.id, personality, if (phase.isAvatarWorking()) "working" else "idle")
}

/** 只做视线和动作的播放。目标按本次推理的成员顺序定位，不能转投另一位伙伴。 */
internal fun applyDecision(ctrl: AgentAvatarController, input: DecisionInput, choice: DecisionChoice) {
    val action = decisionClips[choice.intent] ?: return
    if (choice.target == null || choice.intensity !in 0.01f..1f) return
    val (x, y) = when (choice.target) {
        "user" -> 0f to 0.65f
        "self" -> 0f to -0.20f
        else -> when (input.peers.indexOfFirst { it.agent == choice.target }) {
            0 -> -0.95f to 0f
            1 -> 0.95f to 0f
            else -> return
        }
    }
    val duration = 750L + (1000 * choice.intensity).toLong()
    ctrl.director.enqueue(listOf(AvatarReactionStep(action, duration, lookX = x * choice.intensity,
        lookY = y * choice.intensity)), priority = AvatarPriority.DECISION, window = AvatarWindow.DIALOGUE)
    ctrl.touchWake()
}

/** 只在本页实际发送后接收一次最终回答。流式草稿、滚动加载和重进会话都不会触发旧动作。 */
internal class AvatarDecision(
    private val ctrl: AgentAvatarController,
    private val scope: CoroutineScope,
    private val member: () -> DecisionMember,
    private val visibleTurns: () -> List<ChatTurn> = { emptyList() },
    private val evaluate: suspend (DecisionInput) -> DecisionChoice?,
) {
    private var pending: Job? = null
    private var baseline: Long? = null
    // 只保留本次打开页面后实际发送的正文和对应的公开回复。退出、切换或锁屏时一起丢弃。
    private var history = emptyList<DecisionTurn>()

    fun cancel() {
        pending?.cancel()
        pending = null
        ctrl.director.clearDecision()
    }

    fun sent(text: String, turns: List<ChatTurn> = visibleTurns()) {
        cancel()
        baseline = null
        if (text.isBlank() || text.length > 4096) {
            history = emptyList()
            return
        }
        baseline = turns.lastOrNull()?.lastSeq ?: -1L
        submit(DecisionTurn("user", "user", text.trim()))
    }

    fun observe(turns: List<ChatTurn>, phase: String) {
        if (!AvatarWindow.DIALOGUE.allows(phase)) {
            cancel()
            return
        }
        val before = baseline ?: return
        if (phase != "idle") return
        val answer = turns.lastOrNull() as? ChatTurn.Assistant ?: return
        if (answer.lastSeq <= before || answer.timeline.lastOrNull() !is TurnWorkStep.Prose) return
        val user = turns.asReversed().firstOrNull { it is ChatTurn.User } as? ChatTurn.User ?: return
        if (user.seq <= before || user.groupInput != null) return
        // 引用会在正文前附加引文。别把排队期间别的客户端或群任务的回复当成本轮回答。
        val sent = history.last().text
        if (user.textParts.none { it.text.trimEnd().endsWith(sent) }) return
        baseline = null
        cancel()
        val text = (answer.timeline.last() as TurnWorkStep.Prose).text
        if (text.isNotBlank() && text.length <= 4096) submit(DecisionTurn("assistant", member().agent, text))
        else history = emptyList()
    }

    private fun submit(turn: DecisionTurn) {
        history = history.takeLast(7) + turn
        val snapshot = DecisionInput("direct", member(), emptyList(), history)
        pending = scope.launch {
            val result = evaluate(snapshot) ?: return@launch
            ensureActive()
            applyDecision(ctrl, snapshot, result)
        }
    }
}

@Composable
internal fun BindAvatarDecision(sessionId: String, ctrl: AgentAvatarController, turns: List<ChatTurn>,
                                phase: String, tool: String, identity: AgentIdentity) {
    val agent = when (val name = tool.trim().lowercase()) {
        "antigravity" -> "agy"
        "claude-code" -> "claude"
        "codex", "pi", "claude", "omp", "devin", "opencode", "grok", "agy" -> name
        else -> return
    }
    val model = DecisionModel.get(LocalContext.current)
    val enabled by remember(model) { model.state.map { it.automatic }.distinctUntilChanged() }
        .collectAsStateWithLifecycle(initialValue = model.state.value.automatic)
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    if (!enabled || lifecycle != Lifecycle.State.RESUMED || !LocalWindowInfo.current.isWindowFocused ||
        !ValueAnimator.areAnimatorsEnabled()) return
    val scope = rememberCoroutineScope()
    val latest by rememberUpdatedState(turns)
    val self by rememberUpdatedState(decisionMember(agent, identity, phase))
    val runner = remember(ctrl, sessionId, tool) {
        AvatarDecision(ctrl, scope, { self }, { latest }) { model.evaluate(it) }
    }
    DisposableEffect(runner) {
        ctrl.decision = runner
        onDispose {
            runner.cancel()
            if (ctrl.decision === runner) ctrl.decision = null
        }
    }
    LaunchedEffect(model) { model.warmUp() }
    LaunchedEffect(runner, phase, turns.lastOrNull()?.lastSeq) { runner.observe(latest, phase) }
}
