package dev.ddgrcf.sidekick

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
import dev.ddgrcf.sidekick.core.store.HistoryEntity
import dev.ddgrcf.sidekick.core.store.SessionEntity
import dev.ddgrcf.sidekick.i18n.tr
import dev.ddgrcf.sidekick.motion.PixelStack
import dev.ddgrcf.sidekick.proto.v1.ToolInfo
import dev.ddgrcf.sidekick.proto.v1.Workspace
import dev.ddgrcf.sidekick.ui.*
import dev.ddgrcf.sidekick.ui.theme.SidekickTheme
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
    private val deer = AgentIdentity("pi", 15, "小鹿")
    private val bird = AgentIdentity("codex", 14, "赤凤")
    private val lion = AgentIdentity("claude", 3, "小狮子")

    private val bridge = "avatar-entry"
    private val store by lazy { AgentIdentities(ApplicationProvider.getApplicationContext(), bridge) }
    private val live = mutableStateOf(SessionEntity(bridge, "active", "codex", "/demo", "当前任务", null, true, 1L, 1L))
    private val history = HistoryEntity(bridge, "past", "codex", "/demo", "早先任务", "", 1L, null)
    private val starts = mutableListOf<(String, String?) -> Unit>()

    @Before fun resetSessionControllers() = AgentAvatarHub.clearForTest()

    private fun workstation() {
        compose.setContent {
            SidekickTheme(darkTheme = false) {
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

    private fun pickFox() {
        expandGallery()
        compose.onNodeWithContentDescription("小狐狸").performScrollTo().performClick().assertIsSelected()
    }

    @Test fun queuedHeaderDrawsOnlyTheLatestPoseAndReusesBothBuffers() {
        val pending = ConcurrentLinkedQueue<Runnable>()
        val queue = object : CoroutineDispatcher() {
            override fun dispatch(context: CoroutineContext, block: Runnable) { pending.add(block) }
        }
        val controller = AgentAvatarController(greet = false)
        val actor = PixelStack.character(5)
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
            SidekickTheme(darkTheme = false) {
                Surface(color = androidx.compose.ui.graphics.Color.White) {
                    Row(Modifier.testTag("shared_pair")) {
                        if (showHeader.value) AgentAvatar(bird, 60.dp, "approval", controller = ctrl, shareFrame = true)
                        MirroredAgentAvatar(bird, 60.dp, ctrl)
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
        val actors = listOf(bird, bird.copy(portrait = 9, name = "青龙"))
        val controllers = actors.mapIndexed { i, _ -> AgentAvatarController(greet = false, motionSeed = 41 + i) }
        compose.setContent {
            SidekickTheme(darkTheme = false) {
                Surface(color = androidx.compose.ui.graphics.Color.White) {
                    Row {
                        actors.forEachIndexed { i, who ->
                            AgentAvatar(who, 42.dp, "approval", Modifier.testTag(who.name),
                                motionContext = dev.ddgrcf.sidekick.motion.MotionContext.LIST, controller = controllers[i])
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
        store.save(current, bird)
        store.save(past, deer.copy(tool = "codex"))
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
            hasContentDescription(ToolVisuals.label(bird.tool)) and hasAnyAncestor(hasContentDescription(bird.name)),
            useUnmergedTree = true,
        ).assertIsDisplayed()
        val upright = imageOf(bird.name)
        val atRest = currentCtrl.timeline.last!!.pose.animSec
        awaitFrame { currentCtrl.timeline.last!!.pose.animSec > atRest + .15f }
        awaitFrame { !upright.sameAs(imageOf(bird.name)) }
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
        val before = imageOf(deer.name)
        compose.runOnIdle {
            assertTrue("历史会话应订阅线性加速度", sensors.hasListener(AvatarSensorHub, linear))
            for (ms in 1000L..1120L step 20L) sample(linear, ms, 0f, 0f, -9f)
        }
        awaitFrame { pastCtrl.timeline.last!!.pose.depth < -.1f }
        awaitFrame { !before.sameAs(imageOf(deer.name)) }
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
        pickFox()
        compose.runOnIdle { live.value = live.value.copy(convId = "confirmed") }
        compose.onNodeWithText("保存").performClick()
        val confirmed = AvatarSession("codex", "confirmed", "active")
        val past = AvatarSession("codex", "past", "").key
        compose.runOnIdle {
            assertEquals(8, store.getOrNull(confirmed.key)?.portrait)
            assertNull(store.getOrNull(confirmed.pending))
            assertNull(store.getOrNull(past))
        }
        compose.onNodeWithText("全部历史 (1)").performClick()
        compose.onNodeWithText("早先任务").performTouchInput { longClick() }
        preview("history-menu")
        compose.onNodeWithText("编辑头像").assertIsDisplayed().performClick()
        expandGallery()
        compose.onNodeWithContentDescription("小垂耳狗").performScrollTo().performClick()
        compose.onNodeWithText("保存").performClick()
        compose.runOnIdle {
            assertEquals(6, store.getOrNull(past)?.portrait)
            assertEquals(8, store.getOrNull(confirmed.key)?.portrait)
        }
    }

    @Test fun startUsesOnlyTheChosenAgentsDraftAfterSuccess() {
        workstation()
        compose.onNodeWithContentDescription("新建会话").performClick()
        val entry = compose.onNodeWithTag("start_agent_avatar")
        entry.assertIsDisplayed()
        preview("start")
        entry.performClick()
        pickFox()
        compose.onNodeWithText("保存").performClick()
        compose.onNodeWithText("claude").performClick()
        entry.performClick()
        expandGallery()
        compose.onNodeWithContentDescription("小狐狸").performScrollTo().assertIsNotSelected()
        compose.onNodeWithContentDescription("关闭").performClick()
        compose.onNodeWithText("codex").performClick()
        compose.onNodeWithText("启动会话").performClick()
        val target = AvatarSession("codex", "created", "sid")
        compose.runOnIdle {
            assertTrue(store.neighbors("").isEmpty())
            starts.single()("sid", "created")
            assertEquals(8, store.getOrNull(target.key)?.portrait)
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
        pickFox()
        compose.onNodeWithContentDescription("关闭").performClick()
        entry.performClick()
        expandGallery()
        compose.onNodeWithContentDescription("小狐狸").performScrollTo().assertIsNotSelected().performClick()
        compose.onNodeWithText("保存").performClick()
        compose.onNodeWithText("启动会话").performClick()
        // 第一次没有成功回调。重新创建时应是干净的草稿。
        start()
        entry.performClick()
        expandGallery()
        compose.onNodeWithContentDescription("小狐狸").performScrollTo().assertIsNotSelected().performClick()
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
            SidekickTheme(darkTheme = false) {
                AgentAvatarEditor(deer, true, {}, { _, _ -> }, {})
            }
        }
        val tabs = listOf("人偶", "神兽", "方块", "大头", "精灵", "宠物").map {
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
            R.string.agent_avatar_group_creatures to "animals",
            R.string.agent_avatar_group_figurines to "dolls",
            R.string.agent_avatar_group_blocks to "blocks",
            R.string.agent_avatar_group_heads to "heads",
            R.string.agent_avatar_group_sprites to "sprites",
            R.string.agent_avatar_group_pets to "pets",
        )) {
            compose.onNodeWithText(tr(category)).performScrollTo().performClick()
            choices.assertCountEquals(3)
            if (category == R.string.agent_avatar_group_figurines) {
                compose.onNodeWithContentDescription(tr(R.string.agent_avatar_lion)).assertExists()
                compose.onNodeWithContentDescription(tr(R.string.agent_avatar_robot)).assertExists()
                compose.onNodeWithContentDescription(tr(R.string.agent_avatar_cat)).assertExists()
            } else if (category == R.string.agent_avatar_group_pets) {
                compose.onNodeWithContentDescription(tr(R.string.agent_avatar_pet_panda)).assertExists()
                compose.onNodeWithContentDescription(tr(R.string.agent_avatar_pet_capybara)).assertExists()
                compose.onNodeWithContentDescription(tr(R.string.agent_avatar_pet_lion)).assertExists()
            }
            preview("compact-$image")
            expandGallery()
            choices.assertCountEquals(9)
            if (category == R.string.agent_avatar_group_figurines) {
                compose.onNodeWithContentDescription(tr(R.string.agent_avatar_panda)).assertExists()
                compose.onNodeWithContentDescription(tr(R.string.agent_avatar_capybara)).assertExists()
                compose.onNodeWithContentDescription(tr(R.string.agent_avatar_bunny)).assertExists()
            } else if (category == R.string.agent_avatar_group_pets) {
                compose.onNodeWithContentDescription(tr(R.string.agent_avatar_pet_robot)).assertExists()
                compose.onNodeWithContentDescription(tr(R.string.agent_avatar_pet_bunny)).assertExists()
                compose.onNodeWithContentDescription(tr(R.string.agent_avatar_robot)).assertDoesNotExist()
            }
            compose.onNodeWithText(tr(R.string.avatar_fewer)).performScrollTo().performClick()
            choices.assertCountEquals(3)
        }
    }

    @Test fun livePreviewAndGroupPlayUseTheSelectedAnimal() {
        compose.setContent {
            SidekickTheme(darkTheme = false) {
                AgentAvatarEditor(deer, true, {}, { _, _ -> }, {},
                    groupPeers = listOf("bird" to bird, "lion" to lion))
            }
        }
        compose.mainClock.advanceTimeBy(500)
        compose.onNodeWithTag("avatar_inspector").assertIsDisplayed()
        preview("editor")
        val selectedDeer = compose.onNodeWithContentDescription(tr(R.string.agent_avatar_spirit_deer))
        selectedDeer.performScrollTo().assertIsDisplayed().assertIsSelected()
        val end = compose.onNodeWithContentDescription(tr(R.string.agent_avatar_star_jellyfish))
        end.assertDoesNotExist()
        val more = compose.onNodeWithText(tr(R.string.avatar_more))
        more.performScrollTo().performClick()
        end.performScrollTo().assertIsDisplayed().performClick().assertIsSelected()
        compose.onNodeWithText(tr(R.string.avatar_fewer)).performScrollTo().performClick()
        end.performScrollTo().assertIsDisplayed().assertIsSelected()
        selectedDeer.performScrollTo().performClick().assertIsSelected()
        end.assertDoesNotExist()
        more.performScrollTo().performClick()
        preview("gallery")
        for ((category, last, name) in listOf(
            Triple(R.string.agent_avatar_group_figurines, R.string.agent_avatar_fox, "dolls"),
            Triple(R.string.agent_avatar_group_blocks, R.string.agent_avatar_cube_core, "blocks"),
            Triple(R.string.agent_avatar_group_heads, R.string.agent_avatar_head_king, "heads"),
            Triple(R.string.agent_avatar_group_sprites, R.string.agent_avatar_blazing_ape, "sprites"),
            Triple(R.string.agent_avatar_group_pets, R.string.agent_avatar_pet_fox, "pets"),
        )) {
            compose.onNodeWithText(tr(category)).performScrollTo().performClick()
            compose.onNodeWithContentDescription(tr(last)).performScrollTo().assertIsDisplayed().performClick().assertIsSelected()
            preview(name)
        }
        compose.onNodeWithText(tr(R.string.agent_avatar_group_creatures)).performScrollTo().performClick()
        selectedDeer.performScrollTo().performClick().assertIsSelected()
        compose.onNodeWithText(tr(R.string.avatar_care)).performScrollTo().performClick()
        preview("care")
        compose.onNodeWithText(tr(R.string.avatar_room)).performScrollTo().performClick()
        compose.waitUntil(6000) { compose.onAllNodesWithTag("room_playfield").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText(bird.name).assertExists()
        compose.onNodeWithText(lion.name).assertExists()
        preview("stage")
    }

    @Test fun smallPortraitsRetainTheirSizesAndToolBadges() {
        val sizes = listOf(24, 34, 42, 44)
        compose.setContent {
            SidekickTheme(darkTheme = true) {
                Dialog(onDismissRequest = {}) {
                    Surface {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            for (identity in listOf(bird, deer, lion, AgentIdentity("pi", 16, "九尾"))) {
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
        for (size in sizes) compose.onNodeWithTag("avatar_15_$size")
            .assertWidthIsEqualTo(size.dp).assertHeightIsEqualTo(size.dp)
        preview("small")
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
