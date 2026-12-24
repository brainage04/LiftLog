package com.brainage04.liftlog

import android.graphics.Color
import android.util.TypedValue
import android.view.ContextThemeWrapper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.luminance
import com.brainage04.liftlog.ui.LiftTheme
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private const val DARK_LUMINANCE = 0.2f
private const val LIGHT_LUMINANCE = 0.8f

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SystemDarkModeTest {
    private fun backgrounds(): Pair<Float, Float> {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        var scheme = Float.NaN
        activity.setContent { LiftTheme { scheme = MaterialTheme.colorScheme.background.luminance() } }
        val value = TypedValue()
        val themed = ContextThemeWrapper(activity, R.style.Theme_LiftLog)
        assertTrue(themed.theme.resolveAttribute(android.R.attr.windowBackground, value, true))
        return scheme to Color.luminance(value.data)
    }

    @Test
    @Config(qualifiers = "night")
    fun nightDeviceGetsDarkSchemeAndWindow() {
        val (scheme, window) = backgrounds()
        assertTrue(scheme < DARK_LUMINANCE)
        assertTrue(window < DARK_LUMINANCE)
    }

    @Test
    @Config(qualifiers = "notnight")
    fun dayDeviceGetsLightSchemeAndWindow() {
        val (scheme, window) = backgrounds()
        assertTrue(scheme > LIGHT_LUMINANCE)
        assertTrue(window > LIGHT_LUMINANCE)
    }
}
