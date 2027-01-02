package com.brainage04.liftlog

import com.brainage04.liftlog.domain.BodyMetric
import com.brainage04.liftlog.domain.BodyWeeks
import com.brainage04.liftlog.domain.format1
import com.brainage04.liftlog.domain.formatSigned1
import com.brainage04.liftlog.model.BodyEntry
import kotlin.test.Test
import kotlin.test.assertEquals

class BodyWeeksTest {
    @Test
    fun `entries average per Monday-to-Sunday week and show the change to the week before`() {
        val weeks = BodyWeeks.summarise(
            listOf(
                BodyEntry("2026-12-14", weightKg = 76.0, waistCm = 86.0),
                BodyEntry("2026-12-21", weightKg = 75.0),
                BodyEntry("2026-12-27", weightKg = 74.0, waistCm = 85.0),
                BodyEntry("2026-12-28", weightKg = 73.5),
            ),
        )
        assertEquals(listOf("2026-12-28", "2026-12-21", "2026-12-14"), weeks.map { it.monday })
        val middle = weeks[1]
        assertEquals(74.5, middle.averages.getValue(BodyMetric.Weight))
        assertEquals(-1.5, middle.change.getValue(BodyMetric.Weight))
        assertEquals(85.0, middle.averages.getValue(BodyMetric.Waist))
        assertEquals(-1.0, middle.change.getValue(BodyMetric.Waist))
        assertEquals(-1.0, weeks[0].change.getValue(BodyMetric.Weight))
        assertEquals(null, weeks[2].change[BodyMetric.Weight])
    }

    @Test
    fun `numbers show one decimal without a trailing zero`() {
        assertEquals("75", format1(75.0))
        assertEquals("75.4", format1(75.35))
        assertEquals("+0.3", formatSigned1(0.3))
        assertEquals("-1.5", formatSigned1(-1.5))
    }

    @Test
    fun `negative numbers round half away from zero`() {
        assertEquals("-75.4", format1(-75.35))
        assertEquals("-0.3", format1(-0.25))
        assertEquals("-0.2", format1(-0.24))
        assertEquals("0", format1(-0.04))
    }
}
