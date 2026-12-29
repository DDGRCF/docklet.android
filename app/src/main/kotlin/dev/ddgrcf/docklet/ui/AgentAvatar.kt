package dev.ddgrcf.docklet.ui

import android.animation.ValueAnimator
import android.graphics.Bitmap
import android.os.SystemClock
import android.util.LruCache
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.zIndex
import androidx.compose.ui.layout.onVisibilityChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import dev.ddgrcf.docklet.BuildConfig
import dev.ddgrcf.docklet.motion.TouchZone
import dev.ddgrcf.docklet.motion.AvatarAnchors
import dev.ddgrcf.docklet.motion.AvatarMargins
import dev.ddgrcf.docklet.motion.AvatarResolution
import dev.ddgrcf.docklet.motion.PixelCharacter
import dev.ddgrcf.docklet.motion.Cue
import dev.ddgrcf.docklet.motion.behavior.CompanionMind
import dev.ddgrcf.docklet.motion.behavior.Experience
import dev.ddgrcf.docklet.motion.MotionTrack
import dev.ddgrcf.docklet.motion.ModelPreview
import dev.ddgrcf.docklet.motion.ModelView
import dev.ddgrcf.docklet.motion.PixelStack
import dev.ddgrcf.docklet.motion.RoomModels
import dev.ddgrcf.docklet.motion.StackInteraction
import dev.ddgrcf.docklet.motion.StackPose
import dev.ddgrcf.docklet.motion.MotionContext
import dev.ddgrcf.docklet.motion.scaledMotion
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt

/** 轻量交互控制器：把输入框光标位置、按键节奏、发送事件、流式速率与点击连击传递给像素头像。 */
@Stable
internal class AgentAvatarController(
    mind: CompanionMind = CompanionMind(),
    private val preview: Boolean = false,
    private val greet: Boolean = true,
    val motionSeed: Int = kotlin.random.Random.nextInt(),
) {
    private var targetLookX = 0f
    private var targetLookY = 0f
    private var smoothLookX = 0f
    private var smoothLookY = 0f

    private var lastTypeMs = 0L
    private var lastDeleteMs = 0L
    private var lastIdeaMs = 0L
    private var lastSendMs = 0L
    private var lastTapMs = 0L
    private var comboCount = 0
    private val touch = AvatarTouch()
    val chatGaze = ChatGaze()
    private var focusWeight = 0f
    private var isDizzy = false

    private var lastStreamMs = 0L
    private var streamRate = 0f
    private var earLag = 0f
    private var lastLookMs = -1L
    private val enterMs = SystemClock.uptimeMillis()
    val birthMs: Long = enterMs

    /** 持久化挂在控制器上的会话事件游标，防止每次重进会话重新触发入场/重连/消息反应。 */
    val work = AvatarWork()
    val turn = AvatarTurn()
    var prevRunningState: Boolean = false
    var turnStartMs: Long = 0L
    var prevConnState: dev.ddgrcf.docklet.core.relay.ConnectionState? = null

    /** 渲染过渡与弹簧状态挂在控制器上，保证列表 <-> 详情页切换时 1 帧不跳。 */
    val timeline = AvatarTimeline(this)
    val director = AvatarDirector(mind)
    val response = AvatarResponse(motionSeed)
    val physics = AvatarPhysics(response.lean, response.tempo)
    var headerFrame by mutableStateOf<AvatarPicture?>(null)

    var wakeTick by mutableIntStateOf(0)
        private set

    init {
        if (preview) director.startPreview(enterMs) else if (greet) director.onEnter(enterMs)
    }

    fun globalElapsedMs(nowMs: Long = SystemClock.uptimeMillis()): Long =
        (nowMs - birthMs).coerceAtLeast(0L)

    fun onType(delta: Int, text: String, cursor: Int, lineCount: Int = 1, currentLine: Int = 0) {
        val now = SystemClock.uptimeMillis()
        director.touch(now)
        val safeCursor = cursor.coerceIn(0, text.length)
        val lineStart = text.lastIndexOf('\n', (safeCursor - 1).coerceAtLeast(0)).let { if (it < 0) 0 else it + 1 }
        val lineEnd = text.indexOf('\n', safeCursor).let { if (it < 0) text.length else it }
        val colLen = (lineEnd - lineStart).coerceAtLeast(1)
        val colPos = (safeCursor - lineStart).coerceIn(0, colLen)
        val normX = if (lineEnd - lineStart <= 2) -0.45f else ((colPos.toFloat() / colLen) * 2f - 1f).coerceIn(-1f, 1f)
        var lines = 1
        var curLine = 0
        for (i in text.indices) {
            if (text[i] == '\n') {
                lines++
                if (i < safeCursor) curLine++
            }
        }
        val normY = if (lines <= 1 && lineCount <= 1) {
            -0.15f
        } else {
            val total = maxOf(lines, lineCount)
            val idx = if (lineCount > 1) currentLine else curLine
            (0.45f - (idx.toFloat() / (total - 1).coerceAtLeast(1)) * 0.9f).coerceIn(-0.6f, 0.6f)
        }
        targetLookX = normX
        targetLookY = normY

        if (delta > 0) {
            lastTypeMs = now
            val ch = text.getOrNull(safeCursor - 1)
            if (ch == '@' || ch == '＠' || (ch == '/' && safeCursor == 1)) {
                lastIdeaMs = now
            }
        } else if (delta <= -3) {
            lastDeleteMs = now
            lastTypeMs = now
        } else if (delta < 0) {
            lastTypeMs = now
        }
        wakeTick++
    }

    var decision: AvatarDecision? = null
    var groupDecision: GroupAvatarDecision? = null

    fun onSend(prompt: String = "") {
        decision?.let { runner ->
            targetLookX = 0f
            targetLookY = 0.25f
            director.touch()
            runner.sent(prompt)
            wakeTick++
            return
        }
        onGroupSend(prompt)
    }

    // 群聊与普通会话可以共享控制器，不得把群消息传入普通会话的历史。
    fun onGroupSend(prompt: String) {
        work.prompt(prompt)
        val now = SystemClock.uptimeMillis()
        when (work.cue) {
            Cue.DISCOVERY -> director.mind.record(Experience.DISCOVER, now)
            Cue.SUCCESS -> director.mind.record(Experience.COMPANY, now)
            Cue.REST -> director.mind.record(Experience.BREAK, now)
            else -> Unit
        }
        lastSendMs = now
        targetLookX = 0f
        targetLookY = 0.25f
        director.touch(now)
        director.enqueue(
            listOf(
                AvatarReactionStep("dispatch", 750L, burst = "plane", burstCount = 1),
                AvatarReactionStep(when (work.cue) {
                    Cue.REST -> "sleep_yawn"
                    Cue.SUCCESS -> "love"
                    Cue.SETBACK -> "thinking"
                    Cue.DISCOVERY -> "search"
                    Cue.CHALLENGE -> "nod"
                    else -> "salute"
                }, 900L),
            ),
            priority = AvatarPriority.USER,
            nowMs = now,
            window = AvatarWindow.IDLE,
        )
        wakeTick++
    }

    fun onStreamChunk(deltaChars: Int) {
        if (deltaChars <= 0) return
        val now = SystemClock.uptimeMillis()
        val dt = (now - lastStreamMs).coerceIn(20L, 1200L)
        lastStreamMs = now
        val instant = ((deltaChars.toFloat() / dt) * 18f).coerceIn(0f, 1f)
        streamRate = (streamRate * 0.65f + instant * 0.35f).coerceIn(0f, 1f)
    }

    fun followTouch(x: Float, y: Float) {
        decision?.cancel()
        groupDecision?.cancel()
        touch.follow(x, y, SystemClock.uptimeMillis())
        touchWake()
    }

    fun tap(zone: TouchZone = touch.headerZone(SystemClock.uptimeMillis())): Boolean {
        val now = SystemClock.uptimeMillis()
        director.touch(now)
        decision?.cancel()
        groupDecision?.cancel()
        if (lastTapMs == 0L || now - lastTapMs > 3000L) director.mind.record(Experience.COMPANY, now)
        comboCount = if (now - lastTapMs <= 650L) comboCount + 1 else 1
        lastTapMs = now
        isDizzy = comboCount >= 3
        if (isDizzy) {
            comboCount = 0
            director.emitBurst("dizzy", 6, now)
        } else {
            val step = touch.reaction(zone, director.speciesId, director.traits, director.mind.feeling(now))
            director.enqueue(listOf(step), AvatarPriority.USER, now)
        }
        wakeTick++
        return isDizzy
    }

    fun doubleTap() {
        val now = SystemClock.uptimeMillis()
        comboCount = 0
        isDizzy = false
        decision?.cancel()
        groupDecision?.cancel()
        director.onDoubleTap(now)
        wakeTick++
    }

    fun touchWake() {
        wakeTick++
    }

    private fun gazeX(now: Long) = touch.lookX(now, chatGaze.focus?.x ?: director.decisionLookX ?: if (now - lastTypeMs > 1700L) 0f else targetLookX)
    private fun gazeY(now: Long) = touch.lookY(now, chatGaze.focus?.y ?: director.decisionLookY ?: if (now - lastTypeMs > 1700L) 0f else targetLookY)

    fun isActiveNow(nowMs: Long = SystemClock.uptimeMillis()): Boolean {
        val tapDur = if (isDizzy) 1350L else 680L
        return timeline.last?.pose?.settling == true || director.hasParticles() ||
            director.hasRunningSequence() ||
            (nowMs - enterMs < 560L) ||
            (nowMs - lastTapMs < tapDur) ||
            (nowMs - lastSendMs < 700L) ||
            (nowMs - lastTypeMs < 1700L) ||
            (nowMs - lastDeleteMs < 650L) ||
            (nowMs - lastIdeaMs < 1100L) ||
            (abs(earLag) > 0.03f) ||
            (abs(gazeX(nowMs) - smoothLookX) > 0.02f) ||
            (abs(gazeY(nowMs) - smoothLookY) > 0.02f)
    }

    fun sample(nowMs: Long = SystemClock.uptimeMillis()): StackInteraction {
        // 相同的滑动在标题与低频列表有相同的追视时间，不按渲染帧数递推。
        val gap = nowMs - lastLookMs
        val resume = lastLookMs < 0L || gap > 600L
        val dt = if (resume) 33f else gap.coerceAtLeast(0L).toFloat()
        lastLookMs = nowMs
        val follow = 1f - exp(-dt / 120f)
        if (resume) {
            smoothLookX = 0f
            smoothLookY = 0f
            focusWeight = 0f
        }
        val before = smoothLookX
        smoothLookX += (gazeX(nowMs) - smoothLookX) * follow
        smoothLookY += (gazeY(nowMs) - smoothLookY) * follow

        val weight = if (chatGaze.focus != null) 1f else 0f
        focusWeight += (weight - focusWeight) * follow
        if (focusWeight < 0.001f) focusWeight = 0f
        val decay = exp(-dt / 132f)
        earLag = if (resume) 0f else
            (earLag * decay - (smoothLookX - before) * 4f * (1f + decay) * 0.5f).coerceIn(-1f, 1f)

        val enterAge = nowMs - enterMs
        val enterProgress = if (greet && !preview && enterAge in 0 until 540L) enterAge.toFloat() / 540L else 1f

        val typingAge = nowMs - lastTypeMs
        val energy = if (lastTypeMs > 0L && typingAge < 1400L) (1f - typingAge / 1400f).coerceIn(0f, 1f) else 0f
        val surprised = lastDeleteMs > 0L && (nowMs - lastDeleteMs) < 550L
        val idea = lastIdeaMs > 0L && (nowMs - lastIdeaMs) < 1000L

        val tapDur = if (isDizzy) 1350L else 680L
        val tapAge = nowMs - lastTapMs
        val tapProgress = if (lastTapMs > 0L && tapAge in 0 until tapDur) {
            (tapAge.toFloat() / tapDur).coerceAtLeast(0.01f)
        } else 0f

        val sendAge = nowMs - lastSendMs
        val sendProgress = if (lastSendMs > 0L && sendAge in 0 until 650L) {
            (sendAge.toFloat() / 650L).coerceAtLeast(0.01f)
        } else 0f

        if (nowMs - lastStreamMs > 900L) streamRate *= 0.85f

        return StackInteraction(
            lookX = smoothLookX,
            lookY = smoothLookY,
            gazePriority = focusWeight,
            typingEnergy = energy,
            surprised = surprised,
            triggerIdea = idea,
            // 普通触摸的表情和形变由实际动作驱动，不再覆盖成同一套弹跳。
            tapProgress = if (isDizzy) tapProgress else 0f,
            dizzy = isDizzy && tapProgress > 0f,
            sendProgress = sendProgress,
            streamRate = streamRate,
            earLag = earLag,
            enterProgress = enterProgress,
        )
    }
}

/** 列表和详情共享同一对话的动作。只允许在确认转正时移动控制器。 */
internal object AgentAvatarHub {
    private const val MAX_ENTRIES = 64
    private val map = LinkedHashMap<String, AgentAvatarController>(16, 0.75f, true)
    val processEpochMs: Long = SystemClock.uptimeMillis()

    private fun key(bridgeId: String, sessionKey: String): String =
        "${bridgeId.length}:$bridgeId:conv:${sessionKey.length}:$sessionKey"

    @Synchronized
    fun peek(bridgeId: String, session: String): AgentAvatarController? =
        if (bridgeId.isBlank() || session.isBlank()) null else map[key(bridgeId, session)]

    @Synchronized
    fun controller(bridgeId: String, session: String, greet: Boolean = true): AgentAvatarController {
        if (bridgeId.isBlank() || session.isBlank()) return AgentAvatarController(greet = greet)
        val id = key(bridgeId, session)
        map[id]?.let { return it }
        // 快速滚动历史不能把仍显示在另一个窗口或页面的伙伴挤出缓存。
        while (map.size >= MAX_ENTRIES) {
            val oldest = map.entries.firstOrNull { !it.value.timeline.observed } ?: break
            map.remove(oldest.key)
        }
        return AgentAvatarController(greet = greet, motionSeed = id.hashCode()).also { map[id] = it }
    }

    @Synchronized
    fun promote(bridgeId: String, pending: String, target: String) {
        val controller = map.remove(key(bridgeId, pending)) ?: return
        map.getOrPut(key(bridgeId, target)) { controller }
    }

    @Synchronized
    fun forget(bridgeId: String, session: String) {
        map.remove(key(bridgeId, session))
    }

    @Synchronized
    fun clearForTest() {
        map.clear()
    }
}

internal val LocalAgentIdentities = compositionLocalOf<AgentIdentities?> { null }
internal val LocalAvatarBridgeId = compositionLocalOf { "" }
internal val LocalSessionAvatarKey = compositionLocalOf { "" }
internal val LocalAgentAvatarController = compositionLocalOf<AgentAvatarController?> { null }

@Composable
internal fun rememberAgentIdentities(bridge: String): AgentIdentities {
    val app = LocalContext.current.applicationContext
    var day by remember { mutableLongStateOf(java.time.LocalDate.now().toEpochDay()) }
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    LaunchedEffect(lifecycle) {
        if (!lifecycle.isAtLeast(Lifecycle.State.STARTED)) return@LaunchedEffect
        while (true) {
            val now = java.time.ZonedDateTime.now()
            day = now.toLocalDate().toEpochDay()
            val midnight = now.toLocalDate().plusDays(1).atStartOfDay(now.zone)
            delay(java.time.Duration.between(now, midnight).toMillis().coerceAtLeast(1000L))
        }
    }
    return remember(app, bridge, day) { AgentIdentities(app, bridge) }
}

internal enum class SessionAvatarSlot {
    /** 会话/历史列表行（42dp，LIST 动态 + 成长观察 + 工具角标 + 桌面角标）。 */
    LIST_ROW,
    /** 长按操作菜单图标槽（36dp，LIST 动态 + 紧凑幅度 + 工具角标 + 桌面角标）。 */
    MENU_TILE,
    /** 新建会话草稿预览（32dp，LIST 动态 + 紧凑幅度，无角标）。 */
    DRAFT,
    /** 会话空态/连接中/加载骨架（CHAT 动态，无角标）。 */
    STAGE,
    /** 单聊最新回复头像（镜像顶栏帧，无角标）。 */
    REPLY_LIVE,
    /** 单聊历史回复头像（静态帧，无角标）。 */
    REPLY_STILL,
    /** `@` 提及缩略图（LIST 静态缩略图，无角标）。 */
    MENTION,
}

/** 统一会话头像入口：按 [slot] 自动决定动态控制器、运动上下文、活动幅度、工具角标与默认矢量图标回退。 */
@Composable
internal fun SessionAvatar(
    tool: String,
    slot: SessionAvatarSlot,
    modifier: Modifier = Modifier,
    sessionKey: String = LocalSessionAvatarKey.current,
    identities: AgentIdentities? = LocalAgentIdentities.current,
    bridgeId: String = LocalAvatarBridgeId.current,
    identity: AgentIdentity? = null,
    phase: String = if (slot == SessionAvatarSlot.DRAFT) "idle" else "still",
    size: Dp? = null,
    defaultSize: Dp? = null,
    desktopLink: Boolean = false,
    contentDescription: String? = null,
) {
    val custom = identity ?: if (identities != null && sessionKey.isNotBlank() && tool.isNotBlank()) {
        identities.getOrNull(sessionKey, tool)
    } else null
    val avatarSize = size ?: when (slot) {
        SessionAvatarSlot.LIST_ROW -> 42.dp
        SessionAvatarSlot.MENU_TILE -> 36.dp
        SessionAvatarSlot.DRAFT -> 32.dp
        SessionAvatarSlot.STAGE -> 52.dp
        SessionAvatarSlot.REPLY_LIVE, SessionAvatarSlot.REPLY_STILL -> ReplyAvatarSize
        SessionAvatarSlot.MENTION -> 20.dp
    }
    val iconSize = defaultSize ?: when (slot) {
        SessionAvatarSlot.LIST_ROW, SessionAvatarSlot.MENU_TILE -> 22.dp
        SessionAvatarSlot.DRAFT -> 18.dp
        SessionAvatarSlot.STAGE -> 36.dp
        SessionAvatarSlot.REPLY_LIVE, SessionAvatarSlot.REPLY_STILL -> ReplyIconSize
        SessionAvatarSlot.MENTION -> (avatarSize - 2.dp).coerceAtLeast(14.dp)
    }
    fun Modifier.described(label: String?): Modifier =
        if (label != null) semantics { this.contentDescription = label } else this

    when (slot) {
        SessionAvatarSlot.LIST_ROW -> {
            Box(modifier) {
                if (custom != null) {
                    val sharedController = remember(bridgeId, sessionKey) {
                        AgentAvatarHub.controller(bridgeId, sessionKey, greet = false)
                    }
                    LaunchedEffect(sharedController, phase) {
                        sharedController.turn.observe(sharedController, phase)?.let {
                            identities?.learn(sessionKey, tool, it)
                        }
                    }
                    Box(Modifier.size(ProjectIconSlot), contentAlignment = Alignment.Center) {
                        AgentAvatar(
                            identity = custom,
                            badgeTool = tool,
                            size = avatarSize,
                            phase = phase,
                            motionContext = MotionContext.LIST,
                            controller = sharedController,
                            modifier = Modifier.described(custom.name),
                        )
                    }
                } else {
                    Box(
                        Modifier.size(ProjectIconSlot).background(
                            MaterialTheme.colorScheme.surfaceContainer,
                            ProjectTileShape,
                        ),
                        contentAlignment = Alignment.Center,
                    ) {
                        ToolIcon(tool = tool, size = iconSize, contentDescription = contentDescription)
                    }
                }
                if (desktopLink) {
                    DesktopBadge(Modifier.align(if (custom == null) Alignment.BottomEnd else Alignment.BottomStart))
                }
            }
        }

        SessionAvatarSlot.MENU_TILE -> {
            Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                if (custom != null) {
                    val sharedController = remember(bridgeId, sessionKey) {
                        AgentAvatarHub.controller(bridgeId, sessionKey, greet = false)
                    }
                    AgentAvatar(
                        identity = custom,
                        size = avatarSize,
                        phase = phase,
                        badgeTool = tool,
                        compactMotion = true,
                        motionContext = MotionContext.LIST,
                        controller = sharedController,
                    )
                } else {
                    AgentToolIcon(tool)
                }
                if (desktopLink) {
                    DesktopBadge(Modifier.align(if (custom == null) Alignment.BottomEnd else Alignment.BottomStart))
                }
            }
        }

        SessionAvatarSlot.DRAFT -> {
            if (custom != null) {
                val sharedController = remember(bridgeId, sessionKey) {
                    AgentAvatarHub.controller(bridgeId, sessionKey, greet = false)
                }
                AgentAvatar(
                    identity = custom,
                    size = avatarSize,
                    phase = phase,
                    compactMotion = true,
                    motionContext = MotionContext.LIST,
                    controller = sharedController,
                    modifier = modifier.described(contentDescription ?: custom.name),
                )
            } else {
                ToolIcon(tool = tool, size = iconSize, contentDescription = contentDescription, modifier = modifier)
            }
        }

        SessionAvatarSlot.REPLY_LIVE -> {
            val headerController = LocalAgentAvatarController.current
            when {
                custom != null && headerController != null -> {
                    MirroredAgentAvatar(
                        custom,
                        avatarSize,
                        headerController,
                        modifier = modifier.testTag("latest_reply_avatar"),
                    )
                }
                custom != null -> {
                    AgentAvatar(
                        identity = custom,
                        size = avatarSize,
                        phase = "still",
                        modifier = modifier.described(contentDescription),
                    )
                }
                else -> ToolIcon(tool = tool, size = iconSize, contentDescription = contentDescription, modifier = modifier)
            }
        }

        SessionAvatarSlot.REPLY_STILL, SessionAvatarSlot.STAGE -> {
            if (custom != null) {
                AgentAvatar(
                    identity = custom,
                    size = avatarSize,
                    phase = if (slot == SessionAvatarSlot.REPLY_STILL) "still" else phase,
                    modifier = modifier.described(contentDescription),
                )
            } else {
                ToolIcon(tool = tool, size = iconSize, contentDescription = contentDescription, modifier = modifier)
            }
        }

        SessionAvatarSlot.MENTION -> {
            if (custom != null) {
                AgentAvatar(
                    identity = custom,
                    size = avatarSize,
                    phase = "still",
                    controller = null,
                    thumbnail = true,
                    motionContext = MotionContext.LIST,
                    modifier = modifier.described(contentDescription),
                )
            } else {
                ToolIcon(tool = tool, size = iconSize, contentDescription = contentDescription, modifier = modifier)
            }
        }
    }
}

internal object PixelStackCache {
    class Still(val frame: AvatarTimeline.Frame, val image: ImageBitmap, val anchors: AvatarAnchors)
    private data class Key(val character: PixelCharacter, val phase: String, val resolution: AvatarResolution)
    private val stills = LruCache<Key, Still>(16)

    /** 首次显示精灵时在列表线程解码并绘制。换位、换成长阶段或换尺寸时立即丢弃旧图。 */
    @Composable
    fun thumbnail(character: PixelCharacter, resolution: AvatarResolution): Still? {
        val key = Key(character, "still", resolution)
        var frame by remember(key) { mutableStateOf<Still?>(stills.get(key)) }
        if (frame == null) LaunchedEffect(key) {
            frame = withContext(rowRenderer) { still(character, resolution = resolution) }
        }
        return frame
    }

    fun still(
        character: PixelCharacter, phase: String = "still", resolution: AvatarResolution = AvatarResolution.FULL,
    ): Still {
        val key = Key(character, phase, resolution)
        stills.get(key)?.let { return it }
        val n = resolution.side
        val frame = AvatarTimeline.Frame(PixelStack.pose(phase, 0L, reduced = true, character = character))
        val anchors = AvatarAnchors()
        val pixels = PixelStack.renderFrame(character, frame.pose, resolution, anchors)
        val bitmap = Bitmap.createBitmap(pixels, n, n, Bitmap.Config.ARGB_8888).asImageBitmap()
        // 阴影与头像共享一次姿态计算。键保留配色快照，避免外部修改数组后误用旧图。
        val snapshot = character.copy(paletteArgb = character.paletteArgb.copyOf())
        // 只锁定发布过程，主线程读取其他缓存时无需等待后台的蒙皮和光栅化。
        return synchronized(stills) {
            stills.get(key) ?: Still(frame, bitmap, anchors).also { stills.put(key.copy(character = snapshot), it) }
        }
    }
}

internal class PixelFrameBuffer(
    private val inspector: ModelPreview?, private val resolution: AvatarResolution = AvatarResolution.FULL,
) {
    // 检查器的像素、深度反投影和关节命中表共用同一边长。
    private val n = if (inspector == null) resolution.side else ModelPreview.SIZE
    val anchors = inspector?.anchors ?: AvatarAnchors()
    private val bitmap: Bitmap = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888)
    private var actor: PixelCharacter? = null
    private var palette: IntArray? = null
    private var lastPose: StackPose? = null
    private var lastImage: ImageBitmap? = null

    private fun sameActor(character: PixelCharacter) =
        character === actor && character.paletteArgb.contentEquals(palette)

    fun cached(character: PixelCharacter, pose: StackPose): ImageBitmap? =
        if (pose == lastPose && sameActor(character)) lastImage else null

    fun render(character: PixelCharacter, pose: StackPose, camera: ModelView): ImageBitmap {
        // 仅复用此缓冲最后写入的完整姿态，不跨缓冲借用仍会变化的位图或锚点。
        // 检查器的关节拖动与命中表独立于姿态，即使视角相同也必须重绘。
        val cacheable = inspector == null && camera == ModelView.DEFAULT
        if (cacheable) cached(character, pose)?.let { return it }
        // 手动转动时只展示模型，命中检测和拖动始终使用同一视角。
        val pixels = inspector?.render(character, if (camera == ModelView.DEFAULT) pose else pose.copy(scene = null), camera)
            ?: PixelStack.renderFrame(character, pose, resolution, anchors)
        bitmap.setPixels(pixels, 0, n, 0, 0, n, n)
        // 复用像素缓冲，用新的轻量引用通知 Canvas 更新这一帧。
        val image = bitmap.asImageBitmap()
        if (cacheable && !sameActor(character)) {
            actor = character
            palette = character.paletteArgb.copyOf()
        }
        lastPose = if (cacheable) pose else null
        lastImage = if (cacheable) image else null
        return image
    }
}

internal fun GravitySample.applyTo(input: StackInteraction, grip: AvatarPhysicsOutput? = null) = input.copy(
    tiltX = if (grip == null) tiltX else tiltX * 0.78f + grip.rollRad * 0.9f,
    tiltY = tiltY, driftX = driftX, driftY = driftY, depth = depth, catchReach = catchReach,
    clingPaws = grip?.clingPaws ?: 0,
    physicsSquash = grip?.squashMod ?: 1f,
    physicsScared = grip?.scared ?: false,
    physicsYawBoost = (grip?.yawRad ?: 0f) * 0.30f,
    physicsEarLag = grip?.earLagBoost ?: 0f,
)

private fun StackPose.withoutDuplicateBurst(controller: AgentAvatarController?) =
    if (controller?.director?.hasParticles() == true) copy(burstProgress = 0f) else this

// 列表和 Vulkan 标题共用先进先出的队列，每个头像最多占一项。空闲后释放线程和画布。
private val rowRenderer = ThreadPoolExecutor(
    0, 1, 10L, TimeUnit.SECONDS, LinkedBlockingQueue(),
    { task -> Thread(task, "AvatarRow").apply { isDaemon = true } },
).asCoroutineDispatcher()

private data class RowFrame(
    val frame: AvatarTimeline.Frame,
    val time: Long,
    val image: ImageBitmap,
    val anchors: AvatarAnchors,
)

/** 可见行各自最多有一帧待绘。绘制期间的新输入合并到下一帧，不为离屏行保存位图。 */
@Composable
private fun rememberRowFrame(
    controller: AgentAvatarController, actor: PixelCharacter, phase: String, offset: Long, sensorEnabled: Boolean,
    resolution: AvatarResolution, motionScale: Float = 1f,
): RowFrame? {
    var current by remember(controller, actor, resolution) { mutableStateOf<RowFrame?>(null) }
    val latestPhase by rememberUpdatedState(phase)
    val latestMotionScale by rememberUpdatedState(motionScale)
    LaunchedEffect(controller, actor, sensorEnabled, resolution) {
        var back = PixelFrameBuffer(null, resolution)
        var front: PixelFrameBuffer? = null
        while (true) {
            val now = SystemClock.uptimeMillis()
            val base = latestPhase
            val scale = latestMotionScale
            val motion = AvatarSensorHub.sessionSample
            val tick = controller.wakeTick
            val sensor = if (sensorEnabled) AvatarSensorHub.sample else AvatarSensorHub.neutral
            val sampled = controller.timeline.frame(actor, base, now, offset, MotionContext.LIST, sensor, sensorEnabled)
            val frame = if (scale < 0.99f) sampled.copy(pose = sampled.pose.scaledMotion(scale)) else sampled
            val pose = frame.pose.withoutDuplicateBurst(controller)
            val image = withContext(rowRenderer) { back.render(actor, pose, ModelView.DEFAULT) }
            if (base != latestPhase) continue
            current = RowFrame(frame, now, image, back.anchors)
            val old = front
            front = back
            back = old ?: PixelFrameBuffer(null, resolution)
            val interval = when {
                sensor.moving || controller.isActiveNow(now) -> 48L
                controller.director.activeAction == "stopped" -> 250L
                abs(pose.scene?.turning ?: 0f) > 0.02f -> 50L
                base == "idle" -> 112L
                else -> 72L
            }
            val remaining = now + interval - SystemClock.uptimeMillis()
            if (remaining > 0) withTimeoutOrNull(remaining) {
                snapshotFlow {
                    latestPhase != base || controller.wakeTick != tick ||
                        (sensorEnabled && AvatarSensorHub.sessionSample != motion)
                }.first { it }
            }
        }
    }
    return current
}

private data class HeaderRequest(
    val phase: String, val wake: Int, val frame: AvatarTimeline.Frame, val pose: StackPose,
    val time: Long, val response: AvatarResponse?,
) {
    fun picture(actor: PixelCharacter, buffer: PixelFrameBuffer, image: ImageBitmap) =
        AvatarPicture(actor, image, frame, buffer.anchors, time, response, shadow = true)

    fun render(actor: PixelCharacter, buffer: PixelFrameBuffer) =
        picture(actor, buffer, buffer.render(actor, pose, ModelView.DEFAULT))
}

/** 首帧直接显示。新图被 Compose 接收后才交还前一张图的位图和锚点。 */
@Composable
internal fun rememberHeaderPicture(
    actor: PixelCharacter, controller: AgentAvatarController, phase: String, frame: AvatarTimeline.Frame,
    time: Long, response: AvatarResponse?, renderer: CoroutineDispatcher = rowRenderer,
): AvatarPicture {
    // 动作、粒子、体感都在主线程采样。排队期间只保留最新的不可变姿态。
    val request = HeaderRequest(phase, controller.wakeTick, frame, frame.pose.withoutDuplicateBurst(controller), time, response)
    val latest by rememberUpdatedState(request)
    val buffers = remember(controller, actor) { arrayOf(PixelFrameBuffer(null), PixelFrameBuffer(null)) }
    var index by remember(buffers) { mutableIntStateOf(0) }
    var picture by remember(buffers) { mutableStateOf(request.render(actor, buffers[0])) }
    val front = buffers[index]
    val back = buffers[1 - index]
    LaunchedEffect(front, renderer) {
        while (true) {
            snapshotFlow { latest }.first { front.cached(actor, it.pose) == null }
            val (drawn, ready) = withContext(renderer) {
                val input = latest
                if (front.cached(actor, input.pose) != null) null else input to input.render(actor, back)
            } ?: continue
            // 切换动作或重新交互时丢弃过期结果。普通时钟推进仍展示最近完成的帧。
            if (drawn.phase != latest.phase || drawn.wake != latest.wake || front.cached(actor, latest.pose) != null) continue
            index = 1 - index
            picture = ready
            controller.headerFrame = ready
            break
        }
    }
    return front.cached(actor, request.pose)?.let { request.picture(actor, front, it) } ?: picture
}

// 小头像只保留四分之一的动作和体感位移，标题和消息仍读取原始帧。
internal const val CompactMotionScale = .25f

@Composable
internal fun AgentAvatar(
    identity: AgentIdentity,
    size: Dp,
    phase: String = "still",
    modifier: Modifier = Modifier,
    inspector: ModelPreview? = null,
    editingPose: Boolean = false,
    motionContext: MotionContext = if (inspector == null) MotionContext.CHAT else MotionContext.INSPECTOR,
    camera: ModelView = ModelView.DEFAULT,
    controller: AgentAvatarController? = null,
    badgeTool: String? = null,
    shareFrame: Boolean = false,
    thumbnail: Boolean = false,
    compactMotion: Boolean = false,
) {
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val reduced = lifecycle != Lifecycle.State.RESUMED || !ValueAnimator.areAnimatorsEnabled()
    val character = remember(identity.portrait, identity.motionGrowth) { PixelStack.character(identity.portrait, identity.motionGrowth) }
    val baseAction = remember(phase, character.id) {
        val raw = PixelStack.resolveAction(phase)
        if (raw == "signature") PixelStack.signatureAction(character.id) else raw
    }
    if (controller != null) {
        controller.director.speciesId = character.id
        controller.director.traits = character.temperament
        controller.director.speciesBodyColor = androidx.compose.ui.graphics.Color(character.bodyHiArgb)
        controller.director.speciesAccentColor = androidx.compose.ui.graphics.Color(character.paletteArgb.getOrElse(7) { 0xFFFFE56B.toInt() })
    }
    val wake = controller?.wakeTick ?: 0
    val inList = motionContext == MotionContext.LIST && inspector == null
    val resolution = when {
        inList -> AvatarResolution.LIST
        thumbnail && inspector == null && !shareFrame -> {
            val pixels = with(LocalDensity.current) { size.roundToPx() }
            when {
                pixels <= AvatarResolution.THUMBNAIL.side -> AvatarResolution.THUMBNAIL
                pixels <= AvatarResolution.LIST.side -> AvatarResolution.LIST
                else -> AvatarResolution.FULL
            }
        }
        else -> AvatarResolution.FULL
    }
    var visible by remember { mutableStateOf(false) }
    val visibility = if (inList) Modifier.onVisibilityChanged(minFractionVisible = 0.1f) { visible = it } else Modifier
    val visibleRow = inList && visible && LocalWindowInfo.current.isWindowFocused
    val still = !inList && inspector == null && baseAction == "still" && controller?.isActiveNow() != true
    val listening = rememberAvatarSensorEnabled(
        active = !still && (!inList || visibleRow) && camera == ModelView.DEFAULT,
    )
    val sensorActive = listening && !editingPose
    val staticOnly = inspector == null && (reduced || still || (inList && !visibleRow))
    DisposableEffect(controller, staticOnly) {
        val timeline = controller?.timeline?.takeUnless { staticOnly }
        timeline?.attach()
        onDispose { timeline?.detach() }
    }
    // 所有伙伴都感受重力和惯性。单独对一个伙伴做的摇晃手势不广播给整排会话。
    val interactive = sensorActive && !inList && controller?.director?.permitsEffects(baseAction) == true
    val shakeTick = if (interactive) AvatarSensorHub.shakeTick else 0
    val upsideDownTick = if (interactive) AvatarSensorHub.upsideDownTick else 0
    var lastHandledShake by remember(controller, interactive) { mutableIntStateOf(shakeTick) }
    var lastHandledUpside by remember(controller, interactive) { mutableIntStateOf(upsideDownTick) }
    LaunchedEffect(shakeTick, controller) {
        if (interactive && shakeTick != lastHandledShake) {
            lastHandledShake = shakeTick
            controller.director.onShake()
            controller.touchWake()
        }
    }
    LaunchedEffect(upsideDownTick, controller) {
        if (interactive && upsideDownTick != lastHandledUpside) {
            lastHandledUpside = upsideDownTick
            controller.director.onUpsideDown()
            controller.touchWake()
        }
    }
    val phaseOffset = remember(identity.tool) { PixelStack.phaseOffsetMs(identity.tool) }
    val motionScale = avatarMotionScale(size, compactMotion)
    val row = if (inList && !staticOnly && controller != null) {
        rememberRowFrame(controller, character, baseAction, phaseOffset, sensorActive, resolution, motionScale)
    } else null
    val sensor = if (!inList && sensorActive) AvatarSensorHub.sample else AvatarSensorHub.neutral
    var nowUptimeMs by remember(controller, character, baseAction, staticOnly, wake) {
        mutableLongStateOf(SystemClock.uptimeMillis())
    }
    if (!staticOnly && !reduced && !inList) {
        val trackingMotion by rememberUpdatedState(sensorActive)
        LaunchedEffect(controller, character, baseAction, wake) {
            while (true) {
                val intervalMs = when {
                    controller?.isActiveNow() == true || PixelStack.isPureCreature(character.id) ||
                        abs(controller?.timeline?.last?.pose?.scene?.turning ?: 0f) > 0.02f ||
                        inspector != null || (trackingMotion && AvatarSensorHub.sample.moving) -> 33L
                    baseAction == "idle" || baseAction == "stopped" -> 64L
                    else -> 40L
                }
                delay(intervalMs)
                nowUptimeMs = SystemClock.uptimeMillis()
            }
        }
    }
    val asyncHeader = BuildConfig.AVATAR_VULKAN && shareFrame && !staticOnly && !inList &&
        controller != null && inspector == null && camera == ModelView.DEFAULT
    val buffer = if (staticOnly || inList || asyncHeader) null else remember(inspector, resolution) {
        PixelFrameBuffer(inspector, resolution)
    }
    val fallback = when {
        row != null || buffer != null || asyncHeader -> null
        thumbnail && still && !shareFrame && controller == null && identity.portrait in RoomModels.sprites -> {
            val image = PixelStackCache.thumbnail(character, resolution)
            if (image == null) {
                Spacer(modifier.size(size))
                return
            }
            image
        }
        else -> PixelStackCache.still(character, baseAction, resolution)
    }
    val response = controller?.response ?: remember(character) { AvatarResponse(kotlin.random.Random.nextInt()) }
    val sampled = when {
        row != null -> row.frame
        fallback != null -> fallback.frame
        reduced -> remember(character, baseAction) {
            AvatarTimeline.Frame(PixelStack.pose(baseAction, 0L, reduced = true, character = character))
        }
        controller != null -> controller.timeline.frame(
            character, baseAction, nowUptimeMs, phaseOffset, motionContext, sensor, sensorActive,
        )
        else -> {
            val track = remember(character) { MotionTrack() }
            val motion = response.sample(sensor, nowUptimeMs)
            AvatarTimeline.Frame(track.sample(
                character, baseAction, (nowUptimeMs - AgentAvatarHub.processEpochMs).coerceAtLeast(0L),
                motion.applyTo(StackInteraction()), phaseOffset, context = motionContext,
            ), motion = motion)
        }
    }
    val frame = if (motionScale < 0.99f && (buffer != null || asyncHeader)) {
        sampled.copy(pose = sampled.pose.scaledMotion(motionScale))
    } else sampled
    // 合成时取最新位置，不等待可见行依次完成模型绘制。
    val follow = if (sensorActive && inspector == null && fallback == null) response else null
    val picture = if (asyncHeader) {
        rememberHeaderPicture(character, checkNotNull(controller), baseAction, frame, nowUptimeMs, follow)
    } else {
        val liveImage = row?.image ?: fallback?.image
            ?: checkNotNull(buffer).render(character, frame.pose.withoutDuplicateBurst(controller), camera)
        AvatarPicture(
            character, liveImage, frame, if (reduced) null else row?.anchors ?: buffer?.anchors ?: fallback?.anchors,
            row?.time ?: nowUptimeMs, follow, camera == ModelView.DEFAULT,
        )
    }
    if (shareFrame && controller != null) {
        // 只有标题发布。离开会话或进入搜索时立刻解除位图引用。
        DisposableEffect(controller) {
            onDispose { controller.headerFrame = null }
        }
        SideEffect { controller.headerFrame = picture }
    }
    AvatarPictureView(picture, controller, modifier.size(size).then(visibility), badgeTool, compactMotion, motionScale)
}

/** 标题和本轮回复共享像素、锚点、粒子时间和体感位移。回复不申请帧时钟或传感器。 */
internal class AvatarPicture(
    val actor: PixelCharacter,
    val image: ImageBitmap,
    val frame: AvatarTimeline.Frame,
    val anchors: AvatarAnchors?,
    val time: Long,
    val response: AvatarResponse?,
    val shadow: Boolean,
)

/** 最新回复仅展示伙伴。Agent 角标由会话标题和列表各自绘制。 */
@Composable
internal fun MirroredAgentAvatar(
    identity: AgentIdentity, size: Dp, controller: AgentAvatarController,
    modifier: Modifier = Modifier,
) {
    val picture = controller.headerFrame
    val actor = remember(identity.portrait, identity.motionGrowth) {
        PixelStack.character(identity.portrait, identity.motionGrowth)
    }
    if (picture != null && picture.actor == actor) {
        AvatarPictureView(
            picture = picture,
            controller = controller,
            modifier = modifier.size(size),
            badgeTool = null,
            motionScale = avatarMotionScale(size, compactMotion = false),
        )
    } else {
        AgentAvatar(identity, size, modifier = modifier)
    }
}

/** 按头像尺寸平滑收窄移动与动作幅度：40dp 及以上保持满幅，小尺寸按比例向紧凑幅度收敛。 */
internal fun avatarMotionScale(size: Dp, compactMotion: Boolean): Float {
    if (compactMotion) return CompactMotionScale
    if (size >= 40.dp) return 1f
    val t = ((size.value - 24f) / 16f).coerceIn(0f, 1f)
    return CompactMotionScale + (1f - CompactMotionScale) * t
}

internal fun AvatarMargins.projectShift(shift: DpOffset, compact: Boolean): Offset {
    // 物理位移基于 44dp 标题头像，先按当前姿态的安全边距限幅。
    val offset = Offset(horizontal(shift.x.value / 44f), vertical(shift.y.value / 44f))
    return if (compact) offset * CompactMotionScale else offset
}

@Composable
private fun AvatarPictureView(
    picture: AvatarPicture, controller: AgentAvatarController?, modifier: Modifier, badgeTool: String?,
    compactMotion: Boolean = false,
    motionScale: Float = if (compactMotion) CompactMotionScale else 1f,
) {
    val frame = picture.frame
    val renderPose = frame.pose
    val margins = picture.anchors?.margins
    fun displacement(): Offset {
        val response = picture.response ?: return Offset.Zero
        if (margins == null) return Offset.Zero
        val shift = if (frame.grip != null) frame.motion.sessionOffset(frame.grip)
            else response.liveOffset(AvatarSensorHub.sessionSample, frame.motion, null)
        return margins.projectShift(shift, compact = false) * motionScale
    }
    val shadowTint = if (MaterialTheme.colorScheme.background.red < 0.5f) {
        Color.Black.copy(alpha = 0.42f)
    } else {
        Color(0xFF21234E).copy(alpha = 0.20f)
    }
    val liftRatio = ((-renderPose.bobY) / 7f).coerceIn(0f, 0.65f)
    val shadowWidthScale = (1f - liftRatio * 0.42f).coerceIn(0.45f, 1.15f)
    val shadowAlphaScale = (1f - liftRatio * 0.55f).coerceIn(0.28f, 1f)

    // 姿态、跳跃和转身都由模型完成。外层只保留重力产生的整体平移。
    Box(
        modifier = modifier.zIndex(if (controller?.hasActiveFxSafe() == true) 30f else 4f),
        contentAlignment = Alignment.Center,
    ) {
        if (picture.shadow) Canvas(Modifier.fillMaxSize()) {
            val sw = this.size.width * 0.56f * shadowWidthScale * (1f + renderPose.depth * 0.06f)
            val sh = this.size.height * 0.11f * shadowWidthScale
            // 抓边悬空时阴影自然变淡；站立/打滑时随真实重心与重力偏移
            val clingFade = if (frame.grip?.state == AvatarPhysicsState.CLINGING) 0.22f else 1f
            val offset = displacement()
            val shiftX = offset.x * this.size.width * 0.72f
            val shiftY = offset.y * this.size.height * 0.42f + renderPose.depth * this.size.height / 16f
            val footY = this.size.height * 0.875f + shiftY
            drawOval(
                color = shadowTint.copy(alpha = shadowTint.alpha * shadowAlphaScale * clingFade),
                topLeft = androidx.compose.ui.geometry.Offset((this.size.width - sw) / 2f + shiftX, footY - sh * 0.5f),
                size = androidx.compose.ui.geometry.Size(sw, sh),
            )
        }
        val shift = Modifier.fillMaxSize().graphicsLayer {
            val offset = displacement()
            translationX = offset.x * this.size.width
            translationY = offset.y * this.size.height
        }
        Canvas(shift) {
            drawImage(
                image = picture.image,
                dstOffset = IntOffset.Zero,
                dstSize = IntSize(this.size.width.roundToInt(), this.size.height.roundToInt()),
                filterQuality = FilterQuality.None,
            )
        }
        val anchors = picture.anchors
        if (controller != null && anchors != null && controller.director.hasParticles()) {
            OverflowParticlesOverlay(controller.director, picture.time, anchors, shift)
        }
        // 固定在头像框上，独立于模型的旋转、平移和粒子。
        if (!badgeTool.isNullOrBlank()) {
            AgentBadge(badgeTool, Modifier.align(Alignment.BottomEnd).offset(2.dp, 2.dp))
        }
    }
}

@Composable
private fun AgentBadge(tool: String, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier.size(14.dp).background(colors.surface, CircleShape)
            .border(0.5.dp, colors.outlineVariant, CircleShape)
            .semantics { contentDescription = ToolVisuals.label(tool) },
        contentAlignment = Alignment.Center,
    ) {
        ToolIcon(tool, size = 10.dp, contentDescription = null)
    }
}

private fun AgentAvatarController.hasActiveFxSafe(): Boolean =
    director.hasParticles() || director.hasRunningSequence()
