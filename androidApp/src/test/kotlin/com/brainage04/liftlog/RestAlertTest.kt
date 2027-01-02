package com.brainage04.liftlog

import android.os.Looper
import android.os.VibratorManager
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.brainage04.liftlog.app.DATA_FILE
import com.brainage04.liftlog.app.LiftStore
import com.brainage04.liftlog.platform.fileTextStore
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToneGenerator

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp")
class RestAlertTest {
    @get:Rule val compose = createEmptyComposeRule()
    private lateinit var activity: ActivityController<MainActivity>

    private fun waitFor(tag: String) {
        compose.waitUntil(20_000) { compose.onAllNodesWithTag(tag).fetchSemanticsNodes().size == 1 }
    }

    private fun tap(button: String) {
        val tag = "liftlog.workout.button.$button"
        waitFor(tag)
        compose.onNodeWithTag(tag).performClick()
    }

    private fun advance(seconds: Long) {
        shadowOf(Looper.getMainLooper()).idleFor(seconds, TimeUnit.SECONDS)
        compose.waitForIdle()
    }

    @Before
    fun startRest() {
        activity = Robolectric.buildActivity(MainActivity::class.java).setup()
        tap("start")
        repeat(2) { tap("log-set") }
        waitFor("liftlog.workout.rest-timer")
        val reader = LiftStore(fileTextStore(activity.get().filesDir.path, DATA_FILE))
        compose.waitUntil(20_000) { runBlocking { reader.load().rows.count { it.logged } == 2 } }
    }

    @After
    fun close() {
        activity.close()
    }

    @Test
    fun rotationKeepsOriginalDeadlineAndDoesNotRepeatTheAlert() {
        advance(30)
        activity.recreate()
        waitFor("liftlog.workout.rest-timer")
        compose.onNodeWithTag("liftlog.shell.tab.history").performClick()
        assertEquals(0, ShadowToneGenerator.getPlayedTones().size)
        advance(32)
        assertEquals(1, ShadowToneGenerator.getPlayedTones().size)
        val vibrator = activity.get().getSystemService(VibratorManager::class.java).defaultVibrator
        assertTrue(shadowOf(vibrator).milliseconds > 0)
        activity.recreate()
        waitFor("liftlog.shell.tab.history")
        advance(65)
        assertEquals(1, ShadowToneGenerator.getPlayedTones().size)
    }

    @Test
    fun extensionPostponesTheAlertAndSkipCancelsIt() {
        tap("rest-plus-15")
        advance(62)
        assertEquals(0, ShadowToneGenerator.getPlayedTones().size)
        tap("rest-skip")
        advance(20)
        assertEquals(0, ShadowToneGenerator.getPlayedTones().size)
    }
}
