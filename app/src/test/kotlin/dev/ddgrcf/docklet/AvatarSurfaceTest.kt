package dev.ddgrcf.docklet

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorManager
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.test.core.app.ApplicationProvider
import dev.ddgrcf.docklet.core.store.HistoryEntity
import dev.ddgrcf.docklet.core.store.SessionEntity
import dev.ddgrcf.docklet.i18n.tr
import dev.ddgrcf.docklet.motion.MotionContext
import dev.ddgrcf.docklet.motion.PixelStack
import dev.ddgrcf.docklet.motion.RoomModels
import dev.ddgrcf.docklet.proto.v1.ToolInfo
import dev.ddgrcf.docklet.proto.v1.Workspace
import dev.ddgrcf.docklet.ui.*
import dev.ddgrcf.docklet.ui.theme.DockletTheme
import java.io.File
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineDispatcher
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.SensorEventBuilder
import org.robolectric.shadows.SensorBuilder
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [30], qualifiers = "zh-rCN-w360dp-h720dp")
class AvatarSurfaceTest {
    @get:Rule val compose = createComposeRule()
    private val knight = AgentIdentity("pi", 20, "骑士")
    private val owl = AgentIdentity("codex", 25, "木枭")
    private val king = AgentIdentity("claude", 35, "国王")

    private val bridge = "avatar-entry"
    private val store by lazy { AgentIdentities(ApplicationProvider.getApplicationContext(), bridge) }
    private val live = mutableStateOf(SessionEntity(bridge, "active", "codex", "/demo", "当前任务", null, true, 1L, 1L))
    private val history = HistoryEntity(bridge, "past", "codex", "/demo", "早先任务", "", 1L, null)
    private val starts = mutableListOf<(String, String?) -> Unit>()

    @Before fun resetSessionControllers() = AgentAvatarHub.clearForTest()

    private fun workstation() {
        compose.setContent {
            DockletTheme(darkTheme = false) {
                CompositionLocalProvider(LocalAgentIdentities provides store, LocalAvatarBridgeId provides bridge) {
                    BridgeContent(
                        bridgeId = bridge, bridgeName = "Demo", sessions = listOf(live.value), history = listOf(history),
                        tools = listOf("codex", "claude").map { ToolInfo(name = it, installed = true) },
                        workspaces = listOf(Workspace(cwd = "/demo", name = "Demo")), error = null,
                        onBack = {}, onRefresh = {}, onClickSession = { error("不应进入会话") },
                        onClickHistory = { error("不应打开历史") }, onStartNew = { _, _, done -> starts += done },
                    )
                }
            }
        }
    }

    private fun expandGallery() {
        compose.onNodeWithTag("avatar_inspector").assertExists()
        compose.onNodeWithText(tr(R.string.avatar_more)).performScrollTo().performClick()
    }

    private fun pickArcade() {
        expandGallery()
        compose.onNodeWithContentDescription(tr(R.string.agent_avatar_cube_arcade)).performScrollTo().performClick().assertIsSelected()
    }

    @Test fun queuedHeaderDrawsOnlyTheLatestPoseAndReusesBothBuffers() {
        val pending = ConcurrentLinkedQueue<Runnable>()
        val queue = object : CoroutineDispatcher() {
            override fun dispatch(context: CoroutineContext, block: Runnable) { pending.add(block) }
        }
        val controller = AgentAvatarController(greet = false)
        val actor = PixelStack.character(23)
        val firstPose = PixelStack.pose("idle", 0L)
        val input = mutableStateOf(firstPose to 0L)
        val visible = mutableStateOf(true)
        lateinit var shown: AvatarPicture
        compose.setContent {
            if (visible.value) {
                val (pose, at) = input.value
                val image = rememberHeaderPicture(
                    actor, controller, "idle", AvatarTimeline.Frame(pose), at, null, queue,
                )
                SideEffect { shown = image }
            }
        }
        fun advance(time: Long, yaw: Float) {
            compose.runOnIdle { input.value = firstPose.copy(yaw = yaw) to time }
            compose.waitForIdle()
        }
        fun complete() {
            assertEquals(1, pending.size)
            pending.remove().run()
            compose.waitForIdle()
        }
        compose.waitForIdle()
        val first = shown
        val generation = first.image.asAndroidBitmap().generationId
        advance(10, firstPose.yaw)
        assertSame(first.image, shown.image)
        assertEquals(10L, shown.time)
        assertTrue(pending.isEmpty())

        advance(20, firstPose.yaw + .1f)
        advance(30, firstPose.yaw + .2f)
        assertSame(first.image, shown.image)
        complete()
        val second = shown
        assertEquals(30L, second.time)
        assertEquals(input.value.first, second.frame.pose)
        assertNotSame(first.image.asAndroidBitmap(), second.image.asAndroidBitmap())
        assertNotSame(first.anchors, second.anchors)
        assertSame(second.image, controller.headerFrame?.image)
        assertTrue(pending.isEmpty())

        advance(40, firstPose.yaw)
        complete()
        assertSame(first.image, shown.image)
        assertSame(first.anchors, shown.anchors)
        assertEquals(generation, shown.image.asAndroidBitmap().generationId)
        advance(50, firstPose.yaw + .3f)
        compose.runOnIdle { visible.value = false }
        compose.waitForIdle()
        complete()
        assertEquals(40L, controller.headerFrame?.time)
    }

    @Test fun currentReplyReusesTheHeaderPixelsAndReleasesThemWhenTheHeaderLeaves() {
        val ctrl = AgentAvatarController(greet = false, motionSeed = 17)
        val showHeader = mutableStateOf(true)
        compose.setContent {
            DockletTheme(darkTheme = false) {
                Surface(color = androidx.compose.ui.graphics.Color.White) {
                    Row(Modifier.testTag("shared_pair")) {
                        if (showHeader.value) AgentAvatar(owl, 60.dp, "approval", controller = ctrl, shareFrame = true)
                        MirroredAgentAvatar(owl, 60.dp, ctrl)
                    }
                }
            }
        }
        compose.mainClock.advanceTimeBy(320)
        if (BuildConfig.AVATAR_VULKAN) {
            // 后台绘制完成后仍需 Compose 处理回调和重组。逐帧推进，停在标题接收最新姿态的时刻。
            compose.mainClock.autoAdvance = false
            compose.waitUntil(5000) {
                compose.mainClock.advanceTimeByFrame()
                ctrl.headerFrame?.frame === ctrl.timeline.last && ctrl.timeline.last != null
            }
        }
        compose.runOnIdle {
            assertSame(ctrl.timeline.last, ctrl.headerFrame?.frame)
            assertEquals("approval", ctrl.director.activeAction)
        }
        // 一次截取两份等尺寸的头像。分别截图会跨过动画帧。
        val image = compose.onNodeWithTag("shared_pair").captureToImage().asAndroidBitmap()
        val half = image.width / 2
        val header = Bitmap.createBitmap(image, 0, 0, half, image.height)
        val reply = Bitmap.createBitmap(image, half, 0, half, image.height)
        assertTrue(header.sameAs(reply))
        compose.mainClock.autoAdvance = true
        compose.runOnIdle { showHeader.value = false }
        compose.runOnIdle {
            assertNull(ctrl.headerFrame)
            assertFalse(ctrl.timeline.observed)
        }
    }

    @Test fun flightInSmallRowsFollowsGentleTiltInBothDirections() {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val sensors = shadowOf(app.getSystemService(SensorManager::class.java))
        val gravity = SensorBuilder.newBuilder().setType(Sensor.TYPE_GRAVITY).build()
        sensors.addSensor(gravity)
        val actors = listOf(owl, owl.copy(portrait = 21, name = "宇航员"))
        val controllers = actors.mapIndexed { i, _ -> AgentAvatarController(greet = false, motionSeed = 41 + i) }
        compose.setContent {
            DockletTheme(darkTheme = false) {
                Surface(color = androidx.compose.ui.graphics.Color.White) {
                    Row {
                        actors.forEachIndexed { i, who ->
                            AgentAvatar(who, 42.dp, "approval", Modifier.testTag(who.name),
                                motionContext = dev.ddgrcf.docklet.motion.MotionContext.LIST, controller = controllers[i])
                        }
                    }
                }
            }
        }
        var ms = 0L
        fun tilt(x: Float) {
            compose.runOnIdle {
                repeat(18) {
                    ms += 20L
                    sensors.sendSensorEventToListeners(SensorEventBuilder.newBuilder(gravity, floatArrayOf(x, 9.5f, 0f))
                        .setTimestamp(ms * 1_000_000L).build(), gravity)
                }
            }
            compose.waitUntil(5000) {
                org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMillis(32))
                controllers.all { (it.timeline.last?.pose?.balanceX ?: 0f) * x < -0.9f }
            }
        }
        // 直接测 42 dp 成像的彩色像素重心。审批期间不允许打滑、抓边或播放特技。
        fun center(name: String): Float {
            val bitmap = compose.onNodeWithTag(name).captureToImage().asAndroidBitmap()
            var mass = 0
            var total = 0
            for (y in 0 until bitmap.height) for (x in 0 until bitmap.width) {
                val pixel = bitmap.getPixel(x, y)
                val r = android.graphics.Color.red(pixel)
                val g = android.graphics.Color.green(pixel)
                val b = android.graphics.Color.blue(pixel)
                if (maxOf(r, g, b) - minOf(r, g, b) > 30) { total += x; mass++ }
            }
            check(mass > 10)
            return total * 42f / (mass * bitmap.width)
        }
        tilt(2.5f)
        val left = actors.map { center(it.name) }
        tilt(-2.5f)
        actors.forEachIndexed { i, who ->
            compose.waitUntil(3000) { center(who.name) - left[i] >= 3f }
        }
    }

    @Test fun liveAndHistoricalRowsFollowThePhoneAndReleaseTheirSharedListener() {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val sensors = shadowOf(app.getSystemService(SensorManager::class.java))
        val gravity = SensorBuilder.newBuilder().setType(Sensor.TYPE_GRAVITY).build()
        val linear = SensorBuilder.newBuilder().setType(Sensor.TYPE_LINEAR_ACCELERATION).build()
        sensors.addSensor(gravity)
        sensors.addSensor(linear)
        val current = AvatarSession("codex", "", "active").key
        val past = AvatarSession("codex", "past", "").key
        store.save(current, owl)
        store.save(past, knight.copy(tool = "codex"))
        workstation()
        compose.mainClock.advanceTimeBy(500)
        fun sample(sensor: Sensor, ms: Long, x: Float, y: Float, z: Float) {
            sensors.sendSensorEventToListeners(SensorEventBuilder.newBuilder(sensor, floatArrayOf(x, y, z))
                .setTimestamp(ms * 1_000_000L).build(), sensor)
        }
        fun imageOf(name: String) = compose.onNodeWithContentDescription(name, useUnmergedTree = true)
            .assertIsDisplayed().captureToImage().asAndroidBitmap()
        compose.runOnIdle {
            assertTrue("当前会话应订阅重力", sensors.hasListener(AvatarSensorHub, gravity))
            sample(gravity, 100L, 0f, 9.81f, 0f)
        }
        // Compose 调度器和 Android 的 uptime 是两只时钟。逐帧推进仿真时间并等待后台位图交付。
        fun awaitFrame(ready: () -> Boolean) {
            compose.waitUntil(5000) {
                org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMillis(32))
                ready()
            }
        }
        fun visibleController(key: String): AgentAvatarController {
            awaitFrame { AgentAvatarHub.peek(bridge, key)?.timeline?.last != null }
            return checkNotNull(AgentAvatarHub.peek(bridge, key))
        }
        val currentCtrl = visibleController(current)
        compose.onNode(
            hasContentDescription(ToolVisuals.label(owl.tool)) and hasAnyAncestor(hasContentDescription(owl.name)),
            useUnmergedTree = true,
        ).assertIsDisplayed()
        val upright = imageOf(owl.name)
        val atRest = currentCtrl.timeline.last!!.pose.animSec
        awaitFrame { currentCtrl.timeline.last!!.pose.animSec > atRest + .15f }
        awaitFrame { !upright.sameAs(imageOf(owl.name)) }
        compose.runOnIdle {
            for (ms in 120L..400L step 20L) sample(gravity, ms, -4.9f, 8.5f, 0f)
        }
        awaitFrame { kotlin.math.abs(currentCtrl.timeline.last!!.pose.balanceX) > .1f }
        compose.runOnIdle {
            for (ms in 420L..960L step 20L) sample(gravity, ms, 0f, 9.81f, 0f)
        }
        awaitFrame { kotlin.math.abs(currentCtrl.timeline.last!!.pose.balanceX) < .05f }
        compose.onNodeWithText("全部历史 (1)").performClick()
        // 切换标签后，历史行完成组合并且首帧就绪，才能检查它独立的传感器响应。
        val pastCtrl = visibleController(past)
        val before = imageOf(knight.name)
        compose.runOnIdle {
            assertTrue("历史会话应订阅线性加速度", sensors.hasListener(AvatarSensorHub, linear))
            for (ms in 1000L..1120L step 20L) sample(linear, ms, 0f, 0f, -9f)
        }
        awaitFrame { pastCtrl.timeline.last!!.pose.depth < -.1f }
        awaitFrame { !before.sameAs(imageOf(knight.name)) }
        compose.runOnIdle {
            for (ms in 1140L..3000L step 20L) sample(linear, ms, 0f, 0f, 0f)
        }
        awaitFrame { kotlin.math.abs(pastCtrl.timeline.last!!.pose.depth) < .05f }
        compose.runOnIdle {
            assertSame(pastCtrl, AgentAvatarHub.controller(bridge, past))
            assertFalse(pastCtrl.director.hasParticles())
            store.clear(current)
            store.clear(past)
        }
        compose.runOnIdle { assertFalse(sensors.hasListener(AvatarSensorHub)) }
    }

    @Test fun longPressEditsLiveAndHistorySeparatelyEvenIfTheSessionGetsAnId() {
        workstation()
        compose.onNodeWithText("当前任务").performTouchInput { longClick() }
        preview("live-menu")
        compose.onNodeWithText("编辑头像").assertIsDisplayed().performClick()
        pickArcade()
        compose.runOnIdle { live.value = live.value.copy(convId = "confirmed") }
        compose.onNodeWithText("保存").performClick()
        val confirmed = AvatarSession("codex", "confirmed", "active")
        val past = AvatarSession("codex", "past", "").key
        compose.runOnIdle {
            assertEquals(22, store.getOrNull(confirmed.key)?.portrait)
            assertNull(store.getOrNull(confirmed.pending))
            assertNull(store.getOrNull(past))
        }
        compose.onNodeWithText("全部历史 (1)").performClick()
        compose.onNodeWithText("早先任务").performTouchInput { longClick() }
        preview("history-menu")
        compose.onNodeWithText("编辑头像").assertIsDisplayed().performClick()
        expandGallery()
        compose.onNodeWithContentDescription(tr(R.string.agent_avatar_cube_tv)).performScrollTo().performClick()
        compose.onNodeWithText("保存").performClick()
        compose.runOnIdle {
            assertEquals(19, store.getOrNull(past)?.portrait)
            assertEquals(22, store.getOrNull(confirmed.key)?.portrait)
        }
    }

    @Test fun startUsesOnlyTheChosenAgentsDraftAfterSuccess() {
        workstation()
        compose.onNodeWithContentDescription("新建会话").performClick()
        val entry = compose.onNodeWithTag("start_agent_avatar")
        entry.assertIsDisplayed()
        preview("start")
        entry.performClick()
        pickArcade()
        compose.onNodeWithText("保存").performClick()
        compose.onNodeWithText("claude").performClick()
        entry.performClick()
        expandGallery()
        compose.onNodeWithContentDescription(tr(R.string.agent_avatar_cube_arcade)).performScrollTo().assertIsNotSelected()
        compose.onNodeWithContentDescription("关闭").performClick()
        compose.onNodeWithText("codex").performClick()
        compose.onNodeWithText("启动会话").performClick()
        val target = AvatarSession("codex", "created", "sid")
        compose.runOnIdle {
            assertTrue(store.neighbors("").isEmpty())
            starts.single()("sid", "created")
            assertEquals(22, store.getOrNull(target.key)?.portrait)
            assertNull(store.getOrNull(target.pending))
            assertNull(store.getOrNull(AvatarSession("claude", "created", "sid").key))
        }
    }

    @Test fun dismissedEditsFailedStartsAndTerminalNeverSaveAnAgentAvatar() {
        workstation()
        fun start() = compose.onNodeWithContentDescription("新建会话").performClick()
        val entry = compose.onNodeWithTag("start_agent_avatar")
        start()
        entry.performClick()
        pickArcade()
        compose.onNodeWithContentDescription("关闭").performClick()
        entry.performClick()
        expandGallery()
        compose.onNodeWithContentDescription(tr(R.string.agent_avatar_cube_arcade)).performScrollTo().assertIsNotSelected().performClick()
        compose.onNodeWithText("保存").performClick()
        compose.onNodeWithText("启动会话").performClick()
        // 第一次没有成功回调。重新创建时应是干净的草稿。
        start()
        entry.performClick()
        expandGallery()
        compose.onNodeWithContentDescription(tr(R.string.agent_avatar_cube_arcade)).performScrollTo().assertIsNotSelected().performClick()
        compose.onNodeWithText("保存").performClick()
        compose.onNodeWithTag("start_shell_terminal_button").performClick()
        compose.runOnIdle {
            assertEquals(2, starts.size)
            starts.last()("shell", null)
            assertTrue(store.neighbors("").isEmpty())
        }
    }

    @Test fun eachCategoryOpensWithThreeChoicesAndCanRevealAllNine() {
        compose.setContent {
            DockletTheme(darkTheme = false) {
                AgentAvatarEditor(knight, true, {}, { _, _ -> }, {})
            }
        }
        val tabs = listOf("方块", "大头", "小泊").map {
            compose.onNodeWithText(it).fetchSemanticsNode()
        }
        for ((left, right) in tabs.zipWithNext()) {
            assertTrue(left.positionInRoot.x < right.positionInRoot.x)
            assertEquals(left.positionInRoot.y, right.positionInRoot.y, 1f)
            assertEquals(left.size.width, right.size.width)
        }
        val choices = compose.onAllNodes(SemanticsMatcher.expectValue(
            androidx.compose.ui.semantics.SemanticsProperties.Role, androidx.compose.ui.semantics.Role.RadioButton,
        ))
        for ((category, image) in listOf(
            R.string.agent_avatar_group_blocks to "blocks",
            R.string.agent_avatar_group_heads to "heads",
            R.string.agent_avatar_group_pods to "pods",
        )) {
            compose.onNodeWithText(tr(category)).performScrollTo().performClick()
            choices.assertCountEquals(3)
            preview("compact-$image")
            expandGallery()
            choices.assertCountEquals(9)
            compose.onNodeWithText(tr(R.string.avatar_fewer)).performScrollTo().performClick()
            choices.assertCountEquals(3)
        }
    }

    @Test fun livePreviewAndGroupPlayUseTheSelectedModel() {
        compose.setContent {
            DockletTheme(darkTheme = false) {
                AgentAvatarEditor(knight, true, {}, { _, _ -> }, {},
                    groupPeers = listOf("owl" to owl, "king" to king))
            }
        }
        compose.mainClock.advanceTimeBy(500)
        compose.onNodeWithTag("avatar_inspector").assertIsDisplayed()
        preview("editor")
        val selectedKnight = compose.onNodeWithContentDescription(tr(R.string.agent_avatar_cube_knight))
        selectedKnight.performScrollTo().assertIsDisplayed().assertIsSelected()
        val end = compose.onNodeWithContentDescription(tr(R.string.agent_avatar_cube_core))
        end.assertDoesNotExist()
        val more = compose.onNodeWithText(tr(R.string.avatar_more))
        more.performScrollTo().performClick()
        end.performScrollTo().assertIsDisplayed().performClick().assertIsSelected()
        compose.onNodeWithText(tr(R.string.avatar_fewer)).performScrollTo().performClick()
        end.performScrollTo().assertIsDisplayed().assertIsSelected()
        selectedKnight.performScrollTo().performClick().assertIsSelected()
        end.assertDoesNotExist()
        more.performScrollTo().performClick()
        preview("gallery")
        for ((category, last, name) in listOf(
            Triple(R.string.agent_avatar_group_blocks, R.string.agent_avatar_cube_core, "blocks"),
            Triple(R.string.agent_avatar_group_heads, R.string.agent_avatar_head_king, "heads"),
            Triple(R.string.agent_avatar_group_pods, R.string.agent_avatar_pod_bud, "pods"),
        )) {
            compose.onNodeWithText(tr(category)).performScrollTo().performClick()
            compose.onNodeWithContentDescription(tr(last)).performScrollTo().assertIsDisplayed().performClick().assertIsSelected()
            preview(name)
        }
        compose.onNodeWithText(tr(R.string.agent_avatar_group_blocks)).performScrollTo().performClick()
        selectedKnight.performScrollTo().performClick().assertIsSelected()
        compose.onNodeWithText(tr(R.string.avatar_care)).assertIsDisplayed().performClick()
        preview("care")
        compose.onNodeWithText(tr(R.string.avatar_room)).assertIsDisplayed().performClick()
        compose.waitUntil(6000) { compose.onAllNodesWithTag("room_playfield").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText(owl.name).assertExists()
        compose.onNodeWithText(king.name).assertExists()
        preview("stage")
    }

    @Test fun smallPortraitsRetainTheirSizesAndToolBadges() {
        val sizes = listOf(24, 34, 42, 44)
        compose.setContent {
            DockletTheme(darkTheme = true) {
                Dialog(onDismissRequest = {}) {
                    Surface {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            for (identity in listOf(owl, knight, king, AgentIdentity("pi", 30, "柴犬"))) {
                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    for (size in sizes) {
                                        AgentAvatar(identity, size.dp, badgeTool = identity.tool.takeIf { size >= 34 },
                                            modifier = Modifier.testTag("avatar_${identity.portrait}_$size"))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        for (size in sizes) compose.onNodeWithTag("avatar_20_$size")
            .assertWidthIsEqualTo(size.dp).assertHeightIsEqualTo(size.dp)
        preview("small")
    }

    @Test fun scrollingToTheLastPodKeepsTheWholeInspectorInView() {
        val night = mutableStateOf(false)
        compose.setContent {
            DockletTheme(darkTheme = night.value) {
                AgentAvatarEditor(AgentIdentity("codex", 54, "Mira"), true, {}, { _, _ -> }, {})
            }
        }
        compose.mainClock.advanceTimeBy(500)
        val inspector = compose.onNodeWithTag("avatar_inspector").assertIsDisplayed()
        val original = inspector.fetchSemanticsNode().boundsInRoot
        val last = compose.onNodeWithContentDescription(tr(R.string.agent_avatar_pod_bud))
        fun verifyVisible() {
            for (item in listOf(inspector, compose.onNodeWithText("Mira"), last,
                compose.onNodeWithText(tr(R.string.avatar_care)), compose.onNodeWithText(tr(R.string.avatar_room)))) {
                val node = item.assertIsDisplayed().fetchSemanticsNode()
                assertEquals(node.size.height.toFloat(), node.boundsInRoot.height, 1f)
            }
            last.assertIsSelected()
        }
        preview("pod-arc")
        val expand = compose.onNodeWithText(tr(R.string.avatar_more))
        val collapse = compose.onNodeWithText(tr(R.string.avatar_fewer))
        fun tile(label: Int) = compose.onNodeWithContentDescription(tr(label))
        tile(R.string.agent_avatar_pod_folio).assertIsDisplayed()
        expand.performScrollTo().performClick()
        tile(R.string.agent_avatar_pod_compass).performScrollTo().performClick()
        collapse.performScrollTo().performClick()
        tile(R.string.agent_avatar_pod_compass).assertIsSelected()
        tile(R.string.agent_avatar_pod_arc).assertIsDisplayed()
        tile(R.string.agent_avatar_pod_orbit).assertIsDisplayed()
        tile(R.string.agent_avatar_pod_folio).assertDoesNotExist()
        compose.onNodeWithText(tr(R.string.avatar_more)).performScrollTo().performClick()
        compose.onNodeWithContentDescription(tr(R.string.agent_avatar_pod_bud))
            .performScrollTo().performClick().assertIsSelected()
        inspector.assertIsDisplayed()
        val visible = inspector.fetchSemanticsNode().boundsInRoot
        assertEquals(original.height, visible.height, 1f)
        assertEquals(original.width, visible.width, 1f)
        verifyVisible()
        preview("pod-bud")
        compose.runOnIdle { night.value = true }
        val less = compose.onNodeWithText(tr(R.string.avatar_fewer)).performScrollTo()
        verifyVisible()
        preview("pod-bud-night")
        less.performClick()
        verifyVisible()
        compose.onNodeWithText(tr(R.string.avatar_more)).assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "zh-rCN-w320dp-h480dp")
    fun compactHeightAndLargeTextStillAllowSelectingAndSavingTheLastPod() = checkCompactEditor("pod-small")

    @Test
    @Config(qualifiers = "en-rUS-w320dp-h480dp")
    fun compactHeightWithLongLabelsKeepsTheEditorActionsReachable() = checkCompactEditor("pod-english")

    private fun checkCompactEditor(snapshot: String) {
        var saved: AgentIdentity? = null
        RuntimeEnvironment.setFontScale(1.65f)
        compose.setContent {
            DockletTheme(darkTheme = false) {
                AgentAvatarEditor(AgentIdentity("codex", 54, "Mira"), true, {}, { chosen, _ -> saved = chosen }, {})
            }
        }
        compose.mainClock.advanceTimeBy(500)
        preview(snapshot)
        val profile = compose.onNodeWithText("Mira").performScrollTo().assertIsDisplayed()
        profile.assertWidthIsAtLeast(64.dp)
        val care = compose.onNodeWithText(tr(R.string.avatar_care)).assertIsDisplayed()
        assertTrue(care.fetchSemanticsNode().boundsInRoot.top >= profile.fetchSemanticsNode().boundsInRoot.bottom)
        compose.onNodeWithText(tr(R.string.avatar_more)).performScrollTo().performClick()
        val bud = compose.onNodeWithContentDescription(tr(R.string.agent_avatar_pod_bud))
        bud.performScrollTo().assertIsDisplayed().performClick().assertIsSelected()
        preview("$snapshot-end")
        for (label in listOf(R.string.agent_avatar_group_blocks, R.string.agent_avatar_group_heads, R.string.agent_avatar_group_pods)) {
            val tab = compose.onNodeWithText(tr(label)).assertIsDisplayed().fetchSemanticsNode()
            assertEquals(tab.size.width.toFloat(), tab.boundsInRoot.width, 1f)
        }
        val title = compose.onNodeWithText(tr(R.string.agent_avatar_edit)).fetchSemanticsNode().boundsInRoot
        val save = compose.onNodeWithText(tr(R.string.agent_avatar_apply)).assertIsDisplayed()
        assertTrue("title overlaps Save", title.right + 8f <= save.fetchSemanticsNode().boundsInRoot.left)
        save.performClick()
        assertEquals(62, saved?.portrait)
    }

    @Test fun podSignalsFitSmallSurfacesAndToolBadges() {
        val sizes = listOf(20, 30, 32, 34, 46, 52)
        val phases = listOf("still", "working", "done", "approval", "question", "failed")
        val dark = mutableStateOf(false)
        compose.setContent {
            DockletTheme(darkTheme = dark.value) {
                Dialog(onDismissRequest = {}) {
                    Surface {
                        Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            for (slot in RoomModels.pods) {
                                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    sizes.forEachIndexed { index, size ->
                                        AgentAvatar(AgentIdentity("codex", slot, PixelStack.character(slot).id), size.dp,
                                            phases[index], Modifier.testTag("pod_${slot}_$size"),
                                            motionContext = MotionContext.LIST,
                                            badgeTool = if (size >= 34) "codex" else null)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        for (night in listOf(false, true)) {
            compose.runOnIdle { dark.value = night }
            for (slot in RoomModels.pods) {
                for (size in sizes) compose.onNodeWithTag("pod_${slot}_$size")
                    .assertIsDisplayed().assertWidthIsEqualTo(size.dp).assertHeightIsEqualTo(size.dp)
            }
            preview(if (night) "pods-dark" else "pods-light")
        }
    }

    private fun preview(name: String) {
        val folder = System.getenv("DOCKLET_GROUP_PREVIEW_DIR") ?: return
        compose.mainClock.advanceTimeBy(320)
        compose.runOnIdle {
            val view = checkNotNull(ShadowDialog.getLatestDialog().window).decorView
            val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bitmap))
            File(folder, "avatar-$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }
}
