package dev.ddgrcf.sidekick

import android.content.Context
import androidx.compose.ui.test.*
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkManager
import dev.ddgrcf.sidekick.decision.DecisionModel
import dev.ddgrcf.sidekick.decision.decisionRelease
import dev.ddgrcf.sidekick.i18n.tr
import dev.ddgrcf.sidekick.ui.DecisionSettingsPage
import dev.ddgrcf.sidekick.ui.theme.SidekickTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "zh-rCN-w360dp-h800dp")
class DecisionSettingsTest {
    @get:Rule val compose = createComposeRule()

    @Test fun openingSettingsNeverDownloadsOrEnablesByItself() {
        val app = ApplicationProvider.getApplicationContext<Context>()
        if (runCatching { WorkManager.getInstance(app) }.isFailure) {
            WorkManager.initialize(app, Configuration.Builder().build())
        }
        val model = DecisionModel.get(app)
        compose.setContent { SidekickTheme(darkTheme = false) { DecisionSettingsPage() } }
        compose.waitUntil(5000) { model.state.value.ready }
        compose.onNode(isToggleable()).assertIsOff().assertIsNotEnabled()
        compose.onNodeWithText(tr(R.string.decision_source, decisionRelease.bytes / 1_000_000)).assertExists()
        compose.onNodeWithText(tr(R.string.decision_download)).assertIsEnabled()
        compose.onNodeWithText(tr(R.string.decision_import)).assertIsEnabled()
        compose.onNodeWithText(tr(R.string.decision_test)).assertDoesNotExist()
        compose.onNodeWithText(tr(R.string.decision_download)).performClick()
        compose.mainClock.advanceTimeBy(600)
        compose.onNodeWithText(tr(R.string.decision_start)).assertIsEnabled()
        val field = compose.onNode(hasSetTextAction())
        compose.onNodeWithText("HF-Mirror").performSemanticsAction(SemanticsActions.OnClick)
        field.assertTextContains(decisionRelease.mirror)
        compose.onNodeWithText(tr(R.string.decision_official)).performSemanticsAction(SemanticsActions.OnClick)
        field.assertTextContains(decisionRelease.url)
        field.performTextReplacement("http://example.org/social.litertlm")
        compose.onNodeWithText(tr(R.string.decision_start)).assertIsNotEnabled()
        field.performTextReplacement("https://example.org/social.litertlm")
        compose.onNodeWithText(tr(R.string.decision_start)).assertIsEnabled()
        compose.onNodeWithText(tr(R.string.docklet_cancel)).performSemanticsAction(SemanticsActions.OnClick)
        compose.onNodeWithText(tr(R.string.decision_install)).assertDoesNotExist()
        compose.onNode(isToggleable()).assertIsOff().assertIsNotEnabled()
    }
}
