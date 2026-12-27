package com.packatrack.app.security

import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.KeyEvent
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.packatrack.app.MainActivity
import com.packatrack.data.PrefsStore
import com.packatrack.data.security.AppLockKey
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import javax.inject.Inject
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** App Lock against the real Keystore and system prompt, on a device whose screen lock is a PIN. */
@HiltAndroidTest
class AppLockTest {

    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeTestRule = createEmptyComposeRule()

    @Inject
    lateinit var prefs: PrefsStore

    private val automation = InstrumentationRegistry.getInstrumentation().uiAutomation

    @Before
    fun setUp() {
        hiltRule.inject()
        shell("locksettings set-pin $PIN")
    }

    @After
    fun tearDown() {
        prefs.biometricLock = false
        shell("locksettings clear --old $PIN")
    }

    @Test
    fun devicePin_unlocksTheApp() {
        prefs.notificationPermissionRequested = true // Its dialog would cover the unlock prompt.
        prefs.biometricLock = true
        ActivityScenario.launch(MainActivity::class.java).use {
            composeTestRule.waitUntil(timeoutMillis = 10_000) { lockScreenShown() }
            enterPinInSystemPrompt()
            composeTestRule.waitUntil(timeoutMillis = 10_000) { !lockScreenShown() }
        }
    }

    @Test
    fun withoutAuthentication_unlockIsNotConfirmed() {
        val cipher = AppLockKey.begin()
        assertNotNull(cipher)
        assertFalse(AppLockKey.isConfirmed(cipher, cipher))
        assertFalse(AppLockKey.isConfirmed(cipher, null))
    }

    @Test
    fun replacedScreenLock_stillGivesAUsableKey() {
        assertNotNull(AppLockKey.begin())
        shell("locksettings clear --old $PIN")
        shell("locksettings set-pin $PIN")
        assertNotNull(AppLockKey.begin())
    }

    private fun lockScreenShown() =
        composeTestRule.onAllNodesWithText("Unlock").fetchSemanticsNodes().isNotEmpty()

    private fun enterPinInSystemPrompt() {
        val deadline = SystemClock.uptimeMillis() + 15_000
        while (automation.rootInActiveWindow?.packageName != "com.android.systemui") {
            assertTrue("The system unlock prompt did not appear", SystemClock.uptimeMillis() < deadline)
            SystemClock.sleep(200)
        }
        shell("input text $PIN")
        shell("input keyevent ${KeyEvent.KEYCODE_ENTER}")
    }

    /** Runs [command] as the shell user and waits for it to finish. */
    private fun shell(command: String) {
        val output = automation.executeShellCommand(command)
        ParcelFileDescriptor.AutoCloseInputStream(output).use { while (it.read() != -1) Unit }
    }

    private companion object {
        const val PIN = "1234"
    }
}
