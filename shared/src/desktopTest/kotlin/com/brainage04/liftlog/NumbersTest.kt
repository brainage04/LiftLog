package com.brainage04.liftlog

import com.brainage04.liftlog.domain.toFiniteDoubleOrNull
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class NumbersTest {
    @Test
    fun `only numbers the log can store are read`() {
        assertEquals(82.5, "82.5".toFiniteDoubleOrNull())
        assertEquals(-1.0, "-1".toFiniteDoubleOrNull())
        for (text in listOf("NaN", "Infinity", "-Infinity", "1e999", "", "abc")) assertNull(text.toFiniteDoubleOrNull(), text)
    }
}
