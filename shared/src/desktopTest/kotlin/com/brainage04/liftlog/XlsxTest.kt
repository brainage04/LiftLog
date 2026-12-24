package com.brainage04.liftlog

import com.brainage04.liftlog.data.DefaultData
import com.brainage04.liftlog.domain.Journal
import com.brainage04.liftlog.model.AppData
import com.brainage04.liftlog.model.BodyEntry
import com.brainage04.liftlog.model.LogRow
import com.brainage04.liftlog.model.Workout
import com.brainage04.liftlog.platform.readXlsx
import com.brainage04.liftlog.platform.writeXlsx
import com.brainage04.liftlog.xlsx.Cell
import com.brainage04.liftlog.xlsx.ImportException
import com.brainage04.liftlog.xlsx.LiftWorkbook
import com.brainage04.liftlog.xlsx.Sheet
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class XlsxTest {
    private val original = LiftWorkbook.import(readXlsx(fixtureBytes()))

    private fun roundTrip(data: AppData) = LiftWorkbook.import(readXlsx(writeXlsx(LiftWorkbook.export(data))))

    private fun appFromFile() = AppData(original.plan!!, original.rows, original.body, finished = setOf(1))

    private fun List<Cell>.trimmed() = dropLastWhile { it.isBlank }

    private fun sheetXml(bytes: ByteArray, name: String): String =
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            generateSequence { zip.nextEntry }.first { it.name == name }.let { String(zip.readBytes(), Charsets.UTF_8) }
        }

    private fun xmlEscape(text: String) = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    @Test
    fun `the test file imports with its plan, session 1 and 36 sessions of rows`() {
        assertEquals(624, original.rows.size)
        assertEquals(18, original.plan!!.exercises.size)
        assertEquals(36, original.rows.map { it.session }.distinct().size)
        assertEquals(9, original.rows.count { it.logged })
        assertEquals("3+2", original.rows.first { it.step == 2 && it.session == 1 }.reps)
        assertEquals(-20.0, original.rows.first { it.step == 2 && it.session == 1 }.weight)
        assertTrue(original.body.isEmpty())
    }

    @Test
    fun `the sample session 1 is the file's session 1 row for row`() {
        assertEquals(SampleLog.sessionOne, original.rows.filter { it.session == 1 })
    }

    @Test
    fun `export then import returns every row, the plan and the body entries unchanged`() {
        val data = appFromFile().copy(body = listOf(BodyEntry("2026-12-21", 75.4, 85.0, 120.5, 101.0, 36.5, "note")))
        val back = roundTrip(data)
        assertEquals(data.rows, back.rows)
        assertEquals(data.plan, back.plan)
        assertEquals(data.body, back.body)
    }

    @Test
    fun `every cell of the Plan and Log sheets survives except the two computed columns`() {
        val before = readXlsx(fixtureBytes())
        val after = readXlsx(writeXlsx(LiftWorkbook.export(appFromFile())))
        val planBefore = before.first { it.name == "Plan" }.rows
        val planAfter = after.first { it.name == "Plan" }.rows
        assertEquals(planBefore.map { it.trimmed() }.dropLastWhile { it.isEmpty() }, planAfter.map { it.trimmed() }.dropLastWhile { it.isEmpty() })
        val logBefore = before.first { it.name == "Log" }.rows
        val logAfter = after.first { it.name == "Log" }.rows
        assertEquals(logBefore.size, logAfter.size)
        val computed = setOf(8, 11)
        for (row in logBefore.indices) {
            for (column in 0 until 13) {
                if (column in computed) continue
                assertEquals(logBefore[row].getOrNull(column) ?: Cell.BLANK, logAfter[row].getOrNull(column) ?: Cell.BLANK, "Log row ${row + 1} column ${column + 1}")
            }
        }
    }

    @Test
    fun `the Last Time and Next Target formulas are the spreadsheet's own`() {
        val before = sheetXml(fixtureBytes(), "xl/worksheets/sheet2.xml")
        val after = sheetXml(writeXlsx(LiftWorkbook.export(appFromFile())), "xl/worksheets/sheet2.xml")
        fun formula(xml: String, ref: String) = Regex("<c r=\"$ref\"[^>]*><f[^>]*>(.*?)</f>").find(xml)!!.groupValues[1]
        for (ref in listOf("I3", "I61", "L2", "L4", "L61", "L624")) {
            assertEquals(formula(before, ref), formula(after, ref), ref)
        }
        assertTrue(xmlEscape("K2>=12") in after)
    }

    private fun logSheetOf(data: AppData) = LiftWorkbook.export(data).first { it.name == "Log" }

    private fun withCells(sheets: List<Sheet>, line: Int, lastTime: Cell, nextTarget: Cell) = sheets.map { sheet ->
        if (sheet.name != "Log") {
            sheet
        } else {
            val rows = sheet.rows.mapIndexed { index, row ->
                if (index != line - 1) row else row.toMutableList().also { it[LAST_TIME_COLUMN] = lastTime; it[NEXT_TARGET_COLUMN] = nextTarget }
            }
            Sheet(sheet.name, rows, sheet.columnWidths, sheet.frozenRows)
        }
    }

    @Test
    fun `a hand-typed Last Time and a changed Next Target formula survive an import and an export`() {
        val app = appFromFile()
        val lastTime = Cell.text("heavy last week")
        val nextTarget = Cell.formula("\"hold \"&K$EDITED_LINE", "hold 10")
        val file = LiftWorkbook.import(readXlsx(writeXlsx(withCells(LiftWorkbook.export(app), EDITED_LINE, lastTime, nextTarget))))
        val back = logSheetOf(LiftWorkbook.merge(app, file).data).rows
        assertEquals(lastTime, back[EDITED_LINE - 1][LAST_TIME_COLUMN])
        assertEquals(nextTarget, back[EDITED_LINE - 1][NEXT_TARGET_COLUMN])
        val untouched = logSheetOf(app).rows
        assertEquals(untouched[EDITED_LINE][LAST_TIME_COLUMN], back[EDITED_LINE][LAST_TIME_COLUMN])
        assertEquals(untouched[EDITED_LINE][NEXT_TARGET_COLUMN], back[EDITED_LINE][NEXT_TARGET_COLUMN])
    }

    @Test
    fun `typed numbers in Last Time and Next Target keep their exact value and type`() {
        val app = appFromFile()
        val lastTime = Cell.number(7.0)
        val nextTarget = Cell.number(12.125)
        val file = LiftWorkbook.import(readXlsx(writeXlsx(withCells(LiftWorkbook.export(app), EDITED_LINE, lastTime, nextTarget))))
        val back = logSheetOf(LiftWorkbook.merge(app, file).data).rows[EDITED_LINE - 1]
        assertEquals(lastTime, back[LAST_TIME_COLUMN])
        assertEquals(nextTarget, back[NEXT_TARGET_COLUMN])
    }

    @Test
    fun `a changed formula stays a formula only on the spreadsheet line it was written for`() {
        val later = AppData(DefaultData.plan, Journal.buildSession(DefaultData.plan, Workout.UPPER_A, 5))
        val custom = Cell.formula("\"custom\"", "custom")
        val file = LiftWorkbook.import(readXlsx(writeXlsx(withCells(LiftWorkbook.export(later), 2, Cell.BLANK, custom))))
        assertEquals(custom, logSheetOf(LiftWorkbook.merge(later, file).data).rows[1][NEXT_TARGET_COLUMN])
        val shifted = LiftWorkbook.merge(SampleLog.initial(), file).data
        assertEquals(Cell.text("custom"), logSheetOf(shifted).rows[1 + SampleLog.sessionOne.size][NEXT_TARGET_COLUMN])
    }

    @Test
    fun `cached Last Time shows the previous matching set`() {
        val data = appFromFile()
        val sheet = LiftWorkbook.export(data).first { it.name == "Log" }
        val sorted = data.rows.sortedWith(compareBy({ it.session }, { it.step }))
        val lastTimeColumn = 8
        val sessionFour = sorted.indexOfFirst { it.session == 4 && it.step == 1 }
        assertEquals("18kg x 12", sheet.rows[1 + sessionFour][lastTimeColumn].text)
        val pullUpFour = sorted.indexOfFirst { it.session == 4 && it.step == 2 }
        assertEquals("-20kg x 3+2", sheet.rows[1 + pullUpFour][lastTimeColumn].text)
        assertEquals("", sheet.rows[1][lastTimeColumn].text)
    }

    private companion object {
        const val LAST_TIME_COLUMN = 8
        const val NEXT_TARGET_COLUMN = 11
        const val EDITED_LINE = 41
    }

    @Test
    fun `reps with negatives stay text and plain reps become numbers`() {
        val sheet = LiftWorkbook.export(appFromFile()).first { it.name == "Log" }
        assertEquals("3+2", sheet.rows[2][10].text)
        assertEquals(12.0, sheet.rows[1][10].number)
        assertEquals(-20.0, sheet.rows[2][9].number)
    }

    @Test
    fun `a session logged on the phone exports and merges back without losing a set`() {
        var data = Journal.start(SampleLog.initial())
        for (step in 1..6) data = Journal.log(data, step, 20.0 + step, "${6 + step}", "note $step", "2026-12-23").data
        data = Journal.finish(data)
        val file = writeXlsx(LiftWorkbook.export(data))
        val merged = LiftWorkbook.merge(SampleLog.initial(), LiftWorkbook.import(readXlsx(file)))
        assertEquals(6, merged.added)
        assertEquals(0, merged.updated)
        assertEquals(data.session(2), merged.data.session(2))
        assertTrue(2 in merged.data.finished)
    }

    @Test
    fun `sets logged in the spreadsheet beat blank rows and the file wins a clash`() {
        val app = Journal.start(SampleLog.initial())
        val appRows = app.session(2)
        val spreadsheetRow = appRows[0].copy(date = "2026-12-23", weight = 40.0, reps = "8")
        val file = LiftWorkbook.import(readXlsx(writeXlsx(LiftWorkbook.export(app.copy(rows = app.rows.map { if (it == appRows[0]) spreadsheetRow else it })))))
        val merged = LiftWorkbook.merge(app, file)
        assertEquals(1, merged.updated)
        assertEquals("8", merged.data.session(2)[0].reps)
        assertEquals(0, merged.conflicts)
        assertTrue(2 !in merged.data.finished)

        val phone = merged.data
        val clashing = file.rows.map { if (it == spreadsheetRow) it.copy(weight = 42.5, reps = "9") else it }
        val again = LiftWorkbook.merge(phone, com.brainage04.liftlog.xlsx.ImportedWorkbook(file.plan, clashing, file.body))
        assertEquals(1, again.conflicts)
        assertEquals(42.5, again.data.session(2)[0].weight)
    }

    @Test
    fun `a blank row in the spreadsheet never erases a set logged in the app`() {
        var app = Journal.start(SampleLog.initial())
        app = Journal.log(app, 1, 40.0, "8", "", "2026-12-23").data
        val blankFile = LiftWorkbook.import(readXlsx(writeXlsx(LiftWorkbook.export(Journal.start(SampleLog.initial())))))
        val merged = LiftWorkbook.merge(app, blankFile)
        assertEquals("8", merged.data.session(2)[0].reps)
    }

    @Test
    fun `a body measurement merges by date`() {
        val app = SampleLog.initial().copy(body = listOf(BodyEntry("2026-12-14", 76.0), BodyEntry("2026-12-21", 75.0)))
        val file = LiftWorkbook.import(readXlsx(writeXlsx(LiftWorkbook.export(app.copy(body = listOf(BodyEntry("2026-12-21", 74.5), BodyEntry("2026-12-28", 74.0)))))))
        val merged = LiftWorkbook.merge(app, file).data.body
        assertEquals(listOf("2026-12-14", "2026-12-21", "2026-12-28"), merged.map { it.date })
        assertEquals(74.5, merged[1].weightKg)
    }

    @Test
    fun `a date stored as an Excel serial number reads as yyyy-MM-dd`() {
        val log = Sheet(
            "Log",
            listOf(LiftWorkbook.LOG_HEADER.map(Cell::text)) + listOf(
                listOf(
                    Cell.number(1.0), Cell.number(25569.0), Cell.text("Upper A"), Cell.number(1.0), Cell.text("A"), Cell.text("Barbell row"),
                    Cell.number(1.0), Cell.text("8-12"), Cell.BLANK, Cell.number(60.0), Cell.number(10.0), Cell.BLANK, Cell.BLANK,
                ),
            ),
        )
        assertEquals("1970-01-01", LiftWorkbook.import(listOf(log)).rows.single().date)
    }

    @Test
    fun `bad files are refused with a message that names the problem`() {
        assertTrue(assertFailsWith<ImportException> { readXlsx(byteArrayOf(1, 2, 3)) }.message!!.startsWith("Not an .xlsx file"))
        val noLog = writeXlsx(listOf(Sheet("Plan", listOf(listOf(Cell.text("x"))))))
        assertTrue(assertFailsWith<ImportException> { LiftWorkbook.import(readXlsx(noLog)) }.message!!.contains("no sheet named Log"))
        val badHeader = writeXlsx(listOf(Sheet("Log", listOf(listOf(Cell.text("Session #"), Cell.text("When"))))))
        assertEquals("Log column B is 'When', expected 'Date'", assertFailsWith<ImportException> { LiftWorkbook.import(readXlsx(badHeader)) }.message)
        val header = LiftWorkbook.LOG_HEADER.map(Cell::text)
        fun logWith(weight: Cell, workout: String = "Upper A") = writeXlsx(
            listOf(
                Sheet(
                    "Log",
                    listOf(
                        header,
                        listOf(
                            Cell.number(1.0), Cell.BLANK, Cell.text(workout), Cell.number(1.0), Cell.text("A"), Cell.text("Barbell row"),
                            Cell.number(1.0), Cell.text("8-12"), Cell.BLANK, weight, Cell.number(10.0), Cell.BLANK, Cell.BLANK,
                        ),
                    ),
                ),
            ),
        )
        assertEquals("Log row 2 Weight (kg) 'BW' is not a number", assertFailsWith<ImportException> { LiftWorkbook.import(readXlsx(logWith(Cell.text("BW")))) }.message)
        assertEquals("Log row 2: Workout 'Push' is not Upper A, Upper B or Lower", assertFailsWith<ImportException> { LiftWorkbook.import(readXlsx(logWith(Cell.number(60.0), "Push"))) }.message)
    }

    @Test
    fun `text with markup and control characters survives`() {
        val row = LogRow(5, "2026-12-23", Workout.LOWER, 1, "A", "Row <b> & \"quotes\"", 1, "8-12", 50.0, "10", "line1\nline2 & more")
        val back = roundTrip(AppData(DefaultData.plan, listOf(row))).rows.single()
        assertEquals(row, back)
    }
}
