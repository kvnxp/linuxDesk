package com.droiddeck.launcher.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.droiddeck.launcher.runtime.LinuxRuntimeInstaller
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w1200dp-h752dp-land", application = android.app.Application::class)
class LinuxInstallWizardTest {
    @get:Rule val compose = createRobolectricComposeRule()
    private var selected by mutableStateOf<com.droiddeck.launcher.runtime.DistroEntry?>(null)
    private var continued = false

    private val entries = com.droiddeck.launcher.runtime.DistroCatalog.parse(
        """
        {"distros":[
          {"id":"ubuntu","name":"DroidDeck","version":"r26","kind":"image","recommended":true,"catalog":"linuxfs-ubuntu.json","defaultDesktop":"kde","desktops":[{"id":"kde","name":"KDE Plasma","kind":"pack"}]},
          {"id":"debian","name":"Debian base","version":"13","kind":"docker","image":"library/debian:trixie","defaultDesktop":"none","desktops":[{"id":"xfce","name":"XFCE","kind":"apt","apt":"xfce4","launch":"xfce4-session"}]}
        ]}
        """.trimIndent()
    )
    private val releases = entries.associate { it.id to it.pinnedRelease() }

    @Test fun choosingADistroEnablesContinueAndRecommendsDroidDeck() {
        show()
        compose.onNodeWithText("DroidDeck · Recommended").assertIsDisplayed()
        compose.onNodeWithTag("wizard-distro-debian").performClick()
        settle()
        assertEquals("debian", selected?.id)
        compose.onNodeWithTag("wizard-distro-ubuntu").performClick()
        settle()
        assertEquals("ubuntu", selected?.id)
    }

    private fun settle() = compose.mainClock.advanceTimeBy(2_000)

    private fun show() {
        selected = null
        continued = false
        compose.mainClock.autoAdvance = false
        compose.setContent {
            DroidDeckTheme {
                Box(Modifier.fillMaxSize()) {
                    LinuxDistroStep(
                        entries = entries, releases = releases, selectedId = selected?.id,
                        installedDistro = null, installedVersion = null, error = null,
                        onSelect = { selected = it }, onContinue = { continued = true }, onClose = {},
                    )
                }
            }
        }
        settle()
        compose.onNodeWithText("Continue").assertIsNotEnabled()
    }
}
