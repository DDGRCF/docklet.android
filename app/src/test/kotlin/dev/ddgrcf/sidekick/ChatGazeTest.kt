package dev.ddgrcf.sidekick

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import dev.ddgrcf.sidekick.motion.MotionContext
import dev.ddgrcf.sidekick.motion.PixelStack
import dev.ddgrcf.sidekick.ui.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

class ChatGazeTest {
    private val gaze = ChatGaze().apply {
        center = Offset(100f, 50f)
        origin = Offset(0f, 100f)
        point(Offset(350f, 500f), 400, 700)
    }

    @Test fun waitsForWorkLoopThenTracksLatestPointAndReturnsWhileStillWorking() {
        fun frame(ms: Long) = gaze.advance(ms, "working", false, ms / 1000f)
        frame(1000)
        frame(1900)
        assertNull(gaze.focus)
        frame(2010)
        frame(2100)
        assertNull(gaze.focus)
        frame(2230)
        assertTrue(gaze.focus!!.x > 0f && gaze.focus!!.y < 0f)
        gaze.point(Offset(20f, 160f), 400, 700)
        assertTrue(gaze.focus!!.x < 0f)
        frame(3150)
        assertNull(gaze.focus)
        frame(3800)
        assertNull(gaze.focus)
    }

    @Test fun oneShotMustFinishAndOldTouchesExpire() {
        gaze.advance(100, "thinking", true, 2.3f)
        gaze.advance(400, "thinking", true, 2.6f)
        assertNull(gaze.focus)
        gaze.advance(500, "thinking", false, 2.7f)
        assertNull(gaze.focus)
        gaze.advance(700, "thinking", false, 2.9f)
        assertNotNull(gaze.focus)
        gaze.release(710)
        gaze.advance(1200, "thinking", false, 3.4f)
        assertNull(gaze.focus)
        gaze.point(Offset(350f, 500f), 400, 700)
        gaze.release(1250)
        gaze.advance(3000, "idle", false, 5f)
        gaze.advance(3500, "idle", false, 5.5f)
        assertNull(gaze.focus)
    }
}

@RunWith(RobolectricTestRunner::class)
class ChatGazeUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun observingTouchDoesNotStealScrollOrLongPress() {
        val source = ChatGaze().apply { center = Offset.Zero }
        var scrolled = 0
        var held = false
        compose.setContent {
            val scroll = rememberScrollState()
            scrolled = scroll.value
            Box(Modifier.size(200.dp).testTag("chat").observeChatGaze(source).verticalScroll(scroll)) {
                Box(Modifier.size(200.dp, 800.dp).combinedClickable(onLongClick = { held = true }, onClick = {}))
            }
        }
        val chat = compose.onNodeWithTag("chat")
        chat.performTouchInput { swipeUp() }
        compose.runOnIdle {
            assertTrue(scrolled > 0)
            source.advance(0, "idle", false, 0f)
            source.advance(220, "idle", false, 0.22f)
            assertNotNull(source.focus)
        }
        chat.performTouchInput { longClick() }
        compose.runOnIdle { assertTrue(held) }
    }

    @Test fun ongoingWorkCanGlanceWithoutChangingTaskOrLosingImu() {
        val ctrl = AgentAvatarController(greet = false, motionSeed = 42)
        val actor = PixelStack.character(1)
        val start = ctrl.birthMs + 4000L
        ctrl.chatGaze.center = Offset.Zero
        ctrl.chatGaze.point(Offset(300f, 600f), 400, 700)
        var glanced = false
        for (ms in 0L..5000L step 40L) {
            val frame = ctrl.timeline.frame(actor, "working", start + ms, 0, MotionContext.CHAT,
                GravitySample(tiltX = 0.25f), true)
            if (ctrl.chatGaze.focus != null && frame.pose.gazeX > 0.6f && frame.pose.gazeZ < -0.4f) {
                assertEquals("working", ctrl.director.activeAction)
                assertTrue(frame.pose.balanceX > 0f)
                glanced = true
                break
            }
        }
        assertTrue(glanced)
        ctrl.timeline.frame(actor, "approval", start + 5100, 0, MotionContext.CHAT, GravitySample(), true)
        assertNull(ctrl.chatGaze.focus)
    }
}
