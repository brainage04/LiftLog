package com.brainage04.liftlog

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.mutableStateOf
import com.brainage04.liftlog.ui.BodyForm
import kotlin.test.Test
import kotlin.test.assertEquals

class BodyFormTest {
    private val form = BodyForm(TextFieldState(), emptyMap(), mutableStateOf(""), mutableStateOf(null)).apply { startAt("2026-12-24") }

    @Test
    fun `an untouched date moves to the next day`() {
        form.startAt("2026-12-25")
        assertEquals("2026-12-25", form.date.text.toString())
    }

    @Test
    fun `an edited date stays`() {
        for (typed in listOf("2026-12-2", "")) {
            form.date.setTextAndPlaceCursorAtEnd(typed)
            form.startAt("2026-12-25")
            form.startAt("2026-12-26")
            assertEquals(typed, form.date.text.toString())
        }
    }
}
