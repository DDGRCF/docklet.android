package dev.ddgrcf.sidekick

import androidx.compose.ui.geometry.Offset
import dev.ddgrcf.sidekick.motion.AvatarAnchors
import dev.ddgrcf.sidekick.motion.MotionContext
import dev.ddgrcf.sidekick.motion.PixelStack
import dev.ddgrcf.sidekick.ui.AgentAvatarController
import dev.ddgrcf.sidekick.ui.GravitySample
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AllAvatarGazeTest {
    @Test fun shortSwipeMovesProjectedEyesInBothAxesDuringEachLoop() {
        val imu = GravitySample(tiltX = 0.09f, tiltY = 0.08f)
        val targets = listOf(Offset(8f, 500f), Offset(395f, 500f), Offset(70f, 12f), Offset(70f, 785f))
        for (actor in PixelStack.characters) for (phase in listOf("idle", "working", "thinking", "summarizing")) {
            val label = "${actor.id} / $phase"
            fun AgentAvatarController.pose(ms: Int) =
                timeline.frame(actor, phase, birthMs + 4000L + ms, 0L, MotionContext.CHAT, imu, true).pose

            // 相同动作时钟、种子与体感。先进入循环，再模拟手指滑到四个不同终点。
            val controllers = targets.map {
                AgentAvatarController(preview = true, greet = false, motionSeed = 42).apply {
                    director.speciesId = actor.id
                    chatGaze.center = Offset(70f, 50f)
                    chatGaze.origin = Offset(0f, 100f)
                    for (ms in -400..0 step 40) pose(ms)
                    chatGaze.point(Offset(160f, 320f), 400, 800)
                }
            }
            var start = -1
            for (ms in 0..5000 step 40) {
                val poses = controllers.mapIndexed { i, ctrl ->
                    if (ms == 80) ctrl.chatGaze.point(targets[i], 400, 800)
                    if (ms == 240) ctrl.chatGaze.release(ctrl.birthMs + 4000L + ms)
                    ctrl.pose(ms)
                }
                if (start < 0 && controllers.first().chatGaze.focus != null) start = ms
                if (start < 0 || ms - start < 320) continue
                assertTrue(label, poses.all { it.balanceX > 0f })
                assertTrue(label, poses[1].gazeX > poses[0].gazeX && poses[2].gazeZ > poses[3].gazeZ)
                val eyes = poses.map { pose ->
                    val a = AvatarAnchors()
                    PixelStack.renderFrame(actor, pose, a)
                    Offset(a.x("eyeL") + a.x("eyeR"), a.y("eyeL") + a.y("eyeR")) * 0.5f
                }
                assertTrue("$label 左右", eyes[1].x > eyes[0].x)
                assertTrue("$label 上下", eyes[3].y > eyes[2].y)
                break
            }
            assertTrue("$label 未回看", start >= 180 && start <= 4680)
        }
    }
}
