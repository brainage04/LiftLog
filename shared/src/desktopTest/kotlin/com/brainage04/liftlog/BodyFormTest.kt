package com.brainage04.liftlog

import androidx.compose.runtime.saveable.SaverScope
import com.brainage04.liftlog.domain.BodyMetric
import com.brainage04.liftlog.ui.BodyForm
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class BodyFormTest {
    private fun restored(form: BodyForm): BodyForm {
        val saved = with(BodyForm.Saver) { SaverScope { true }.save(form) }
        return BodyForm.Saver.restore(saved!!)!!
    }

    @Test
    fun `typed text comes back in its own fields`() {
        val form = BodyForm()
        form.fields.getValue(BodyMetric.Waist).value = "80"
        form.typedDate = ""
        form.error = "The date must look like 2026-12-21."
        val back = restored(form)
        assertEquals("80", back.fields.getValue(BodyMetric.Waist).value)
        assertEquals("", back.fields.getValue(BodyMetric.Weight).value)
        assertEquals("", back.typedDate)
        assertEquals(form.error, back.error)
    }

    @Test
    fun `an untouched date is not kept`() = assertNull(restored(BodyForm()).typedDate)
}
