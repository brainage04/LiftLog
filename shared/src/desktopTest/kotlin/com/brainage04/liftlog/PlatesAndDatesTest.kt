package com.brainage04.liftlog

import com.brainage04.liftlog.domain.IsoDate
import com.brainage04.liftlog.domain.Plates
import com.brainage04.liftlog.platform.readXlsx
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PlatesAndDatesTest {
    @Test
    fun `inventory limits match the home gym`() {
        assertEquals(147.5, Plates.maxTotalKg)
        assertEquals(2.5, Plates.smallestJumpKg)
        assertEquals("bar only", Plates.describe(20.0))
    }

    @Test
    fun `every 2_5 kg step between the bar and the maximum can be loaded`() {
        var total = 20.0
        while (total <= 147.5) {
            assertNotNull(Plates.perSide(total), "$total kg")
            assertEquals(total, 20.0 + 2 * Plates.perSide(total)!!.sum(), "$total kg")
            total += 2.5
        }
    }

    @Test
    fun `weights outside the inventory are refused`() {
        assertNull(Plates.perSide(19.0))
        assertNull(Plates.perSide(21.0))
        assertNull(Plates.perSide(150.0))
        assertEquals("Not loadable. Nearest: 20 or 22.5", Plates.badge(21.0))
    }

    @Test
    fun `unloadable weights show the nearest plates and fractional weights are refused`() {
        assertNull(Plates.perSide(22.49))
        assertEquals("Not loadable. Nearest: 20 or 22.5", Plates.badge(22.49))
        assertEquals("Not loadable. Nearest: 20", Plates.badge(0.0))
        assertEquals("Not loadable. Nearest: 147.5", Plates.badge(160.0))
    }

    @Test
    fun `plate cheat sheet in the spreadsheet agrees with the calculator`() {
        val plan = readXlsx(fixtureBytes()).first { it.name == "Plan" }
        val cheatRows = plan.rows.dropWhile { it.firstOrNull()?.text?.startsWith("BARBELL PLATE") != true }.drop(1)
        assertEquals(4, cheatRows.size)
        var checked = 0
        for (row in cheatRows) {
            for (column in row.indices step 2) {
                val total = row[column].text!!.removeSuffix(" kg").toDouble()
                assertEquals(row[column + 1].text, Plates.describe(total), "$total kg")
                checked++
            }
        }
        assertEquals(16, checked)
    }

    @Test
    fun `dates convert in both directions`() {
        assertEquals("1970-01-01", IsoDate.fromEpochDay(0))
        assertEquals(0L, IsoDate.epochDay("1970-01-01"))
        assertEquals("2000-02-29", IsoDate.fromEpochDay(IsoDate.epochDay("2000-02-29")!!))
        assertNull(IsoDate.epochDay("2026-02-30"))
        assertNull(IsoDate.epochDay("12/21/2026"))
        assertEquals("1970-01-01", IsoDate.fromExcelSerial(25569.0))
        assertEquals("2026-12-21", IsoDate.mondayOf("2026-12-21"))
        assertEquals("2026-12-21", IsoDate.mondayOf("2026-12-27"))
        assertEquals("2026-12-28", IsoDate.mondayOf("2026-12-28"))
        assertTrue(IsoDate.epochDay("2026-12-22")!! - IsoDate.epochDay("2026-12-21")!! == 1L)
    }

    @Test
    fun `dates must be exactly yyyy-MM-dd`() {
        assertNull(IsoDate.epochDay("2026-1-1"))
        assertNull(IsoDate.epochDay("2026-01-1"))
        assertNull(IsoDate.epochDay("2026-01-01T00:00"))
        assertNull(IsoDate.mondayOf("2026-1-1"))
        assertEquals("1970-01-01", IsoDate.fromExcelSerial(25569.75))
    }
}
