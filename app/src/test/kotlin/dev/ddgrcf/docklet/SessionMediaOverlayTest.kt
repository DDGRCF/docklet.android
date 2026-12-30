package dev.ddgrcf.docklet.ui

import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import dev.ddgrcf.docklet.data.UiPart
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class SessionMediaOverlayTest {
    @get:Rule val compose = createComposeRule()

    @Test fun restoresOnlyTheSelectedOverlayAndClearsItForAnotherSession() {
        val restoration = StateRestorationTester(compose)
        val session = mutableStateOf("one")
        lateinit var current: MutableState<SessionMediaOverlay?>
        restoration.setContent { current = rememberSessionMediaOverlay(session.value) }
        val list = SessionMediaOverlay.Attachments("download-1")
        val preview = SessionMediaOverlay.Preview(UiPart.Media("a", "image", "image/png", "a.png"))
        compose.runOnIdle { current.value = list }
        restoration.emulateSavedInstanceStateRestore()
        compose.runOnIdle {
            assertEquals(list, current.value)
            current.value = preview
        }
        restoration.emulateSavedInstanceStateRestore()
        compose.runOnIdle {
            assertEquals(preview, current.value)
            session.value = "two"
        }
        compose.runOnIdle { assertNull(current.value) }
    }
}
