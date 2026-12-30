package dev.ddgrcf.docklet

import android.content.Context
import androidx.compose.material3.Surface
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkManager
import dev.ddgrcf.docklet.decision.DecisionModel
import dev.ddgrcf.docklet.decision.decisionRelease
import dev.ddgrcf.docklet.i18n.tr
import dev.ddgrcf.docklet.ui.DecisionActions
import dev.ddgrcf.docklet.ui.DecisionDownloadSheet
import dev.ddgrcf.docklet.ui.DecisionSettingsPage
import dev.ddgrcf.docklet.ui.formatByteSize
import dev.ddgrcf.docklet.ui.theme.DockletTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "zh-rCN-w360dp-h800dp")
class DecisionSettingsTest {
    @get:Rule val compose = createComposeRule()

    @Test fun largeTextStacksTheInstalledActionsAndKeepsManagementAvailable() {
        compose.setContent {
            DockletTheme(darkTheme = true) {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1.4f)) {
                    Surface(Modifier.width(256.dp)) {
                        DecisionActions(
                            first = tr(R.string.decision_test), firstIcon = Icons.Rounded.Speed,
                            firstEnabled = false, onFirst = {},
                            second = tr(R.string.decision_manage), secondIcon = Icons.Rounded.Tune, onSecond = {},
                        )
                    }
                }
            }
        }
        val test = compose.onNodeWithText(tr(R.string.decision_test)).assertIsNotEnabled()
        val manage = compose.onNodeWithText(tr(R.string.decision_manage)).assertIsEnabled()
        test.assertHeightIsAtLeast(48.dp)
        manage.assertHeightIsAtLeast(48.dp)
        check(test.getUnclippedBoundsInRoot().bottom < manage.getUnclippedBoundsInRoot().top)
    }

    @Test fun defaultDownloadUsesThePinnedHuggingFaceModel() {
        val requests = mutableListOf<String>()
        compose.setContent {
            DockletTheme(darkTheme = false) {
                DecisionDownloadSheet(dismiss = {}, install = { requests.add(it) })
            }
        }
        compose.mainClock.advanceTimeBy(600)
        compose.onNodeWithText(tr(R.string.decision_official)).assertIsSelected()
        check(requests.isEmpty())
        compose.onNodeWithText(tr(R.string.decision_start)).performClick()
        compose.runOnIdle { check(requests == listOf(decisionRelease.url)) }
    }

    @Test fun downloadOnlyStartsAfterConfirmingTheChosenSource() {
        val requests = mutableListOf<String>()
        compose.setContent {
            DockletTheme(darkTheme = true) {
                DecisionDownloadSheet(dismiss = {}, install = { requests.add(it) })
            }
        }
        compose.mainClock.advanceTimeBy(600)
        compose.onNodeWithText("HF-Mirror").performClick()
        compose.onNodeWithText("HF-Mirror").assertIsSelected()
        check(requests.isEmpty())
        compose.onNodeWithText(tr(R.string.decision_start)).assertIsDisplayed().performClick()
        compose.runOnIdle { check(requests == listOf(decisionRelease.mirror)) }
    }

    @Test fun openingSettingsNeverDownloadsOrEnablesByItself() {
        val app = ApplicationProvider.getApplicationContext<Context>()
        if (runCatching { WorkManager.getInstance(app) }.isFailure) {
            WorkManager.initialize(app, Configuration.Builder().build())
        }
        val model = DecisionModel.get(app)
        compose.setContent { DockletTheme(darkTheme = false) { DecisionSettingsPage() } }
        compose.waitUntil(5000) { model.state.value.ready }
        compose.onAllNodes(isToggleable())[0].assertIsOff().assertIsNotEnabled()
        compose.onNodeWithText(tr(R.string.decision_source, formatByteSize(decisionRelease.bytes))).assertExists()
        compose.onNodeWithText(tr(R.string.docklet_automatic)).assertIsSelected()
        compose.onNodeWithText("GPU").performClick()
        compose.waitUntil(5000) { model.state.value.backend.name == "GPU" }
        compose.onNodeWithText("GPU").assertIsSelected()
        compose.onNodeWithText("CPU").performClick()
        compose.waitUntil(5000) { model.state.value.backend.name == "CPU" }
        compose.onNodeWithText("CPU").assertIsSelected()
        compose.onNodeWithText(tr(R.string.docklet_automatic)).performClick()
        compose.waitUntil(5000) { model.state.value.backend.name == "AUTO" }
        val download = compose.onNodeWithText(tr(R.string.decision_download)).assertIsEnabled()
        val local = compose.onNodeWithText(tr(R.string.decision_import))
        check(download.getUnclippedBoundsInRoot().right < local.getUnclippedBoundsInRoot().left)
        download.assertHeightIsAtLeast(48.dp)
        compose.onNodeWithText(tr(R.string.decision_import)).assertIsEnabled()
        compose.onNodeWithText(tr(R.string.decision_test)).assertDoesNotExist()
        compose.onNodeWithText(tr(R.string.decision_download)).performClick()
        compose.mainClock.advanceTimeBy(600)
        compose.onNodeWithText(tr(R.string.decision_start)).assertIsEnabled()
        compose.onNode(hasSetTextAction()).assertDoesNotExist()
        compose.onNodeWithText("huggingface.co", substring = true).assertExists()
        compose.onNodeWithText("HF-Mirror").performSemanticsAction(SemanticsActions.OnClick)
        compose.onNodeWithText("hf-mirror.com", substring = true).assertExists()
        compose.onNodeWithText(tr(R.string.decision_custom)).performSemanticsAction(SemanticsActions.OnClick)
        val field = compose.onNode(hasSetTextAction())
        field.assertTextContains(decisionRelease.mirror)
        field.performTextReplacement("http://example.org/d3.litertlm")
        compose.onNodeWithText(tr(R.string.decision_start)).assertIsNotEnabled()
        field.performTextReplacement("https://example.org/d3.litertlm")
        compose.onNodeWithText(tr(R.string.decision_start)).assertIsEnabled()
        compose.onNodeWithText(tr(R.string.decision_official)).performSemanticsAction(SemanticsActions.OnClick)
        field.assertDoesNotExist()
        compose.onNodeWithText(tr(R.string.decision_custom)).performSemanticsAction(SemanticsActions.OnClick)
        field.assertTextContains("https://example.org/d3.litertlm")
        compose.onNodeWithText(tr(R.string.docklet_cancel)).performSemanticsAction(SemanticsActions.OnClick)
        compose.onNodeWithText(tr(R.string.decision_install)).assertDoesNotExist()
        compose.onAllNodes(isToggleable())[0].assertIsOff().assertIsNotEnabled()
        compose.onNodeWithText(tr(R.string.decision_name)).performClick()
        compose.onNodeWithText(decisionRelease.sha256, substring = true).assertExists()
        compose.onNodeWithText(tr(R.string.decision_delete)).assertDoesNotExist()
    }

    @Test fun powerAndIdleSettingsDoNotRequireDownloadingTheModel() {
        val app = ApplicationProvider.getApplicationContext<Context>()
        if (runCatching { WorkManager.getInstance(app) }.isFailure) {
            WorkManager.initialize(app, Configuration.Builder().build())
        }
        val model = DecisionModel.get(app)
        compose.setContent { DockletTheme(darkTheme = true) { DecisionSettingsPage() } }
        compose.waitUntil(5000) { model.state.value.ready }
        compose.onNodeWithText(tr(R.string.decision_minutes, 2)).performScrollTo().assertIsSelected()
        compose.onNodeWithText(tr(R.string.decision_immediate)).performClick()
        compose.waitUntil(5000) { model.state.value.idleUnloadSec == 0 }
        compose.onNodeWithText(tr(R.string.decision_power)).performScrollTo().performClick()
        compose.waitUntil(5000) { !model.state.value.pauseLowBattery }
        check(!model.state.value.enabled && !model.state.value.loaded)
    }

    @Test fun hidesLowerOptionsUntilEngineIsInstalled() {
        compose.setContent {
            DockletTheme(darkTheme = false) { DecisionSettingsPage(engineAvailableOverride = false) }
        }
        compose.onNodeWithText(tr(R.string.decision_engine_section)).assertIsDisplayed()
        compose.onNodeWithText(tr(R.string.decision_engine)).assertIsDisplayed()
        compose.onNodeWithText(tr(R.string.decision_general)).assertDoesNotExist()
        compose.onNodeWithText(tr(R.string.decision_backend)).assertDoesNotExist()
        compose.onNodeWithText(tr(R.string.decision_model)).assertDoesNotExist()
        compose.onNodeWithText(tr(R.string.decision_resources)).assertDoesNotExist()
        compose.onNodeWithText(tr(R.string.decision_download)).assertDoesNotExist()
    }
}
