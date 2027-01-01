package dev.ddgrcf.docklet

import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import dev.ddgrcf.docklet.i18n.tr
import dev.ddgrcf.docklet.motion.growth.Growth
import dev.ddgrcf.docklet.ui.*
import dev.ddgrcf.docklet.ui.theme.DockletTheme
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
            DockletTheme(darkTheme = false) {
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

    @Test fun restoresBlockOnANarrowScreen() {
        checkTab(23, R.string.agent_avatar_group_blocks, R.string.agent_avatar_cube_cat, R.string.agent_avatar_cube_core, 26)
    }

    @Test fun restoresPodOnANarrowScreen() {
        checkTab(55, R.string.agent_avatar_group_pods, R.string.agent_avatar_pod_plume, R.string.agent_avatar_pod_bud, 62)
    }

    @Test fun restoresHeadOnANarrowScreen() {
        checkTab(31, R.string.agent_avatar_group_heads, R.string.agent_avatar_head_frog, R.string.agent_avatar_head_king, 35)
    }

    private fun checkTab(initialSlot: Int, tab: Int, initial: Int, target: Int, targetSlot: Int) {
        compose.setContent {
            DockletTheme(darkTheme = false) {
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
