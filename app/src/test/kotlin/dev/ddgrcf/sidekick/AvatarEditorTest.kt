package dev.ddgrcf.sidekick

import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import dev.ddgrcf.sidekick.i18n.tr
import dev.ddgrcf.sidekick.motion.AvatarResolution
import dev.ddgrcf.sidekick.motion.PixelStack
import dev.ddgrcf.sidekick.motion.growth.Growth
import dev.ddgrcf.sidekick.ui.*
import dev.ddgrcf.sidekick.ui.theme.SidekickTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = "w360dp-h680dp")
class AvatarEditorTest {
    @get:Rule val compose = createComposeRule()
    private var saved: AgentIdentity? = null
    private var cleared = false

    private fun show() {
        compose.setContent {
            SidekickTheme(darkTheme = false) {
                AgentAvatarEditor(AgentIdentity("pi", 27, "Momo"), true, {},
                    { draft, _ -> saved = draft }, { cleared = true })
            }
        }
        compose.onNodeWithTag("avatar_inspector").assertExists()
        compose.mainClock.advanceTimeBy(500)
    }

    @Test fun careAndProfileKeepTheSelectedModelUntilSave() {
        show()
        val kitty = compose.onNodeWithContentDescription(tr(R.string.agent_avatar_head_kitty))
        kitty.performScrollTo().performClick()
        compose.onNodeWithText(tr(R.string.avatar_care)).performClick()
        kitty.assertDoesNotExist()
        compose.onNodeWithText(tr(R.string.avatar_looks)).performClick()
        kitty.assertIsSelected()
        compose.onNodeWithText("Momo").performClick()
        compose.onAllNodes(hasSetTextAction())[0].performTextReplacement("  Nori  ")
        compose.onNodeWithText(tr(R.string.avatar_profile_done)).performClick()
        compose.onNodeWithText("Nori").assertExists()
        assertNull(saved)
        compose.onNodeWithText(tr(R.string.agent_avatar_apply)).performClick()
        compose.runOnIdle {
            assertEquals(28, saved?.portrait)
            assertEquals("Nori", saved?.name)
            assertFalse(cleared)
        }
    }

    @Test fun fifthTabRestoresASpriteAndSavesTheChosenSlotOnANarrowScreen() {
        checkTab(43, R.string.agent_avatar_group_sprites, R.string.agent_avatar_mika,
            R.string.agent_avatar_blazing_ape, 44)
    }

    @Test fun sixthTabRestoresAPetAndSavesItsOwnFoxSlotOnANarrowScreen() {
        checkTab(52, R.string.agent_avatar_group_pets, R.string.agent_avatar_pet_bunny,
            R.string.agent_avatar_pet_fox, 53)
    }

    private fun checkTab(initialSlot: Int, tab: Int, initial: Int, target: Int, targetSlot: Int) {
        compose.setContent {
            SidekickTheme(darkTheme = false) {
                AgentAvatarEditor(AgentIdentity("pi", initialSlot, "Momo"), true, {},
                    { draft, _ -> saved = draft }, {})
            }
        }
        compose.mainClock.advanceTimeBy(500)
        compose.onNodeWithText(tr(tab)).performScrollTo().assertIsSelected()
        compose.onNodeWithContentDescription(tr(initial)).performScrollTo().assertIsSelected()
        compose.onNodeWithText(tr(R.string.avatar_more)).performScrollTo().performClick()
        compose.onNodeWithContentDescription(tr(target)).performScrollTo().performClick().assertIsSelected()
        compose.onNodeWithText(tr(R.string.avatar_fewer)).performScrollTo().performClick()
        compose.onNodeWithContentDescription(tr(target)).performScrollTo().assertIsSelected()
        compose.onNodeWithText(tr(R.string.agent_avatar_apply)).performClick()
        compose.runOnIdle { assertEquals(targetSlot, saved?.portrait) }
    }

    @Test fun spriteThumbnailResetsOnSlotChangeAndReusesTheWarmBitmapImmediately() {
        val slot = mutableIntStateOf(36)
        val size = AvatarResolution.THUMBNAIL
        val growth = Growth(738129)
        val frames = mutableListOf<Pair<Int, PixelStackCache.Still?>>()
        compose.setContent {
            val index = slot.intValue
            val image = PixelStackCache.thumbnail(PixelStack.character(index, growth), size)
            SideEffect { frames.add(index to image) }
        }
        fun loaded(index: Int): PixelStackCache.Still {
            // AvatarRow 在真实后台线程绘制。每轮让主线程处理状态提交和重组，再读取对应槽位的帧。
            compose.waitUntil(5000) {
                compose.runOnIdle { frames.lastOrNull()?.let { it.first == index && it.second != null } == true }
            }
            return compose.runOnIdle {
                val expected = PixelStackCache.still(PixelStack.character(index, growth), resolution = size)
                val shown = frames.filter { it.first == index }.map { it.second }
                assertNull(shown.first())
                assertTrue(shown.all { it == null || it === expected })
                expected
            }
        }
        val first = loaded(36)
        compose.runOnIdle { slot.intValue = 44 }
        assertNotSame(first, loaded(44))
        val mark = compose.runOnIdle { slot.intValue = 36; frames.size }
        compose.runOnIdle { assertSame(first, frames.drop(mark).first { it.first == 36 }.second) }
    }

    @Test fun previewNeverAdvancesRealAgeOrTaskCount() {
        show()
        compose.onNodeWithText(tr(R.string.avatar_care)).performClick()
        compose.onNodeWithText(tr(R.string.avatar_growth_study)).performScrollTo().performClick()
        compose.onNodeWithTag("growth_stage_4").performScrollTo().performClick().assertIsSelected()
        compose.onNodeWithText(tr(R.string.growth_preview, tr(R.string.growth_mythic))).assertExists()
        compose.onNodeWithText(tr(R.string.agent_avatar_apply)).performClick()
        compose.runOnIdle {
            val g = checkNotNull(saved?.growth)
            assertEquals(0, g.ageDays)
            assertEquals(0, g.tasks)
            assertEquals(1, g.studies)
            assertEquals(1, g.steps)
        }
    }

    @Test fun resetNeedsConfirmationAndCancelKeepsTheDraft() {
        show()
        compose.onNodeWithText("Momo").performClick()
        compose.onNodeWithText(tr(R.string.agent_avatar_reset)).performClick()
        compose.onNodeWithText(tr(R.string.avatar_reset_message)).assertExists()
        compose.onNodeWithText(tr(R.string.docklet_cancel)).performClick()
        compose.onNodeWithText(tr(R.string.avatar_profile_done)).assertExists()
        assertFalse(cleared)
        assertNull(saved)
    }
}
