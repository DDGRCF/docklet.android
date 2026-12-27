package dev.ddgrcf.sidekick

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import dev.ddgrcf.sidekick.ui.MessageActionRow
import dev.ddgrcf.sidekick.ui.theme.SidekickTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [30], qualifiers = "zh-rCN-w360dp-h720dp")
class MessageActionLayoutTest {
    @get:Rule val composeRule = createComposeRule()

    @Test
    fun repeatedCopyKeepsButtonsInPlaceAtLargeFontScale() {
        var copies = 0
        composeRule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 2f)) {
                SidekickTheme(darkTheme = false) {
                    Box(Modifier.width(200.dp)) {
                        MessageActionRow(
                            shareText = "文本",
                            copyContentDescription = "复制回复",
                            quoteContentDescription = "引用回复",
                            onCopy = { copies++ },
                            onQuote = {},
                        )
                    }
                }
            }
        }
        fun bounds() = listOf("复制回复", "引用回复", "分享回复").map { label ->
            composeRule.onNodeWithContentDescription(label).assertIsDisplayed()
                .assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
                .fetchSemanticsNode().boundsInRoot
        }
        val initial = bounds()
        composeRule.mainClock.autoAdvance = false
        val copy = composeRule.onNodeWithContentDescription("复制回复")
        copy.performClick()
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeBy(80)
        assertEquals(initial, bounds())
        composeRule.mainClock.advanceTimeBy(920)
        copy.performClick()
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeBy(800)
        composeRule.onNodeWithText("已复制").assertIsDisplayed()
        composeRule.onNodeWithText("复制").assertDoesNotExist()
        assertEquals(2, copies)
        assertEquals(initial, bounds())
        composeRule.mainClock.advanceTimeBy(1000)
        composeRule.onNodeWithText("复制").assertIsDisplayed()
        composeRule.onNodeWithText("已复制").assertDoesNotExist()
        assertEquals(initial, bounds())
    }
}
