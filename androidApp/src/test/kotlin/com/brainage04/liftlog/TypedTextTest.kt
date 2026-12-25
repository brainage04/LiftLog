package com.brainage04.liftlog

import android.os.Bundle
import android.os.Parcel
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config

private const val LOAD_TIMEOUT_MS = 20_000L

/** Android closes an app in the background and starts it again, here on a phone turned sideways, with nothing but the state it saved. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp")
class TypedTextTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private lateinit var activity: ActivityController<MainActivity>

    @Before
    fun open() {
        activity = Robolectric.buildActivity(MainActivity::class.java).setup()
    }

    @After
    fun close() {
        activity.close()
    }

    private fun closeAndRestore() {
        val state = Bundle()
        activity.pause().stop().saveInstanceState(state).destroy()
        val parcel = Parcel.obtain()
        state.writeToParcel(parcel, 0)
        parcel.setDataPosition(0)
        val saved = parcel.readBundle(MainActivity::class.java.classLoader)
        parcel.recycle()
        RuntimeEnvironment.setQualifiers("w891dp-h411dp-land")
        activity = Robolectric.buildActivity(MainActivity::class.java).setup(saved)
    }

    private fun node(tag: String): SemanticsNodeInteraction {
        compose.waitUntil(LOAD_TIMEOUT_MS) { compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
        return compose.onNodeWithTag(tag)
    }

    @Test
    fun aHalfTypedMeasurementComesBackInItsOwnFields() {
        node("liftlog.shell.tab.body").performClick()
        node("liftlog.body.field.date").performTextReplacement("2026-12-2")
        node("liftlog.body.field.weight").performTextInput("82")
        node("liftlog.body.field.arms").performTextInput("36.5")
        node("liftlog.body.button.save-body").performScrollTo().performClick()
        node("liftlog.body.error").assertTextContains("The date must look like", substring = true)
        closeAndRestore()
        node("liftlog.body.error").assertTextContains("The date must look like", substring = true)
        assertEquals("", node("liftlog.body.field.waist").fetchSemanticsNode().config[SemanticsProperties.EditableText].text)
        node("liftlog.body.field.date").assertTextContains("2026-12-2")
        node("liftlog.body.field.weight").assertTextContains("82")
        node("liftlog.body.field.arms").assertTextContains("36.5")
    }
}
