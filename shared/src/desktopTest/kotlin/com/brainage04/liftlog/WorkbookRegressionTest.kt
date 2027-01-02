package com.brainage04.liftlog

import com.brainage04.liftlog.data.DefaultData
import com.brainage04.liftlog.domain.Journal
import com.brainage04.liftlog.model.AppData
import com.brainage04.liftlog.model.Workout
import com.brainage04.liftlog.xlsx.Cell
import com.brainage04.liftlog.xlsx.ImportException
import com.brainage04.liftlog.xlsx.ImportedWorkbook
import com.brainage04.liftlog.xlsx.LiftWorkbook
import com.brainage04.liftlog.xlsx.Sheet
import com.brainage04.liftlog.xlsx.XlsxReader
import com.brainage04.liftlog.xlsx.XlsxWriter
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class WorkbookRegressionTest {
    private fun zipOf(vararg parts: Pair<String, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            parts.forEach { (name, bytes) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private fun workbookWithSheet(name: String, sheetXml: String): ByteArray = zipOf(
        "xl/workbook.xml" to "<workbook xmlns:r=\"x\"><sheets><sheet name=\"$name\" r:id=\"rId1\"/></sheets></workbook>".toByteArray(),
        "xl/_rels/workbook.xml.rels" to "<Relationships><Relationship Id=\"rId1\" Target=\"worksheets/sheet1.xml\"/></Relationships>".toByteArray(),
        "xl/worksheets/sheet1.xml" to sheetXml.toByteArray(),
    )

    private fun inlineCell(ref: String, text: String, type: String = "inlineStr"): String =
        "<c r=\"$ref\" t=\"$type\"><is><t>$text</t></is></c>"

    private fun logSheet(vararg rows: List<Cell>) =
        Sheet("Log", listOf(LiftWorkbook.LOG_HEADER.map { Cell.text(it) }) + rows.toList())

    private fun logRowCells(
        session: Int = 1,
        workout: String = "Upper A",
        step: Int = 1,
        set: Int = 1,
        date: Cell = Cell.BLANK,
        weight: Cell = Cell.number(60.0),
        reps: Cell = Cell.number(10.0),
        notes: Cell = Cell.BLANK,
    ) = listOf(
        Cell.number(session.toDouble()), date, Cell.text(workout), Cell.number(step.toDouble()), Cell.text("A"),
        Cell.text("Barbell row"), Cell.number(set.toDouble()), Cell.text("8-12"), Cell.BLANK, weight, reps, Cell.BLANK, notes,
    )

    @Test
    fun `the reader places out of order rows and cells by their references`() {
        val book = workbookWithSheet(
            "S",
            "<worksheet><sheetData>" +
                "<row r=\"2\"><c r=\"B2\"><v>2</v></c><c r=\"A2\"><v>1</v></c></row>" +
                "<row r=\"1\"><c r=\"B1\"><v>4</v></c><c r=\"A1\"><v>3</v></c></row>" +
                "</sheetData></worksheet>",
        )
        val rows = XlsxReader.read(book).single().rows
        assertEquals(2, rows.size)
        assertEquals(listOf(Cell.number(3.0), Cell.number(4.0)), rows[0])
        assertEquals(listOf(Cell.number(1.0), Cell.number(2.0)), rows[1])
    }

    @Test
    fun `the reader refuses duplicate rows and cells instead of shifting later data`() {
        val duplicateCell = workbookWithSheet(
            "S",
            "<worksheet><sheetData><row r=\"1\"><c r=\"A1\"><v>1</v></c><c r=\"A1\"><v>2</v></c></row></sheetData></worksheet>",
        )
        assertTrue("appears twice" in assertFailsWith<ImportException> { XlsxReader.read(duplicateCell) }.message!!)

        val duplicateRow = workbookWithSheet(
            "S",
            "<worksheet><sheetData><row r=\"1\"><c r=\"A1\"><v>1</v></c></row><row r=\"1\"><c r=\"A1\"><v>2</v></c></row></sheetData></worksheet>",
        )
        assertTrue("more than one row" in assertFailsWith<ImportException> { XlsxReader.read(duplicateRow) }.message!!)

        val badRef = workbookWithSheet(
            "S",
            "<worksheet><sheetData><row r=\"1\"><c r=\"1\"><v>1</v></c></row></sheetData></worksheet>",
        )
        assertTrue("bad cell reference" in assertFailsWith<ImportException> { XlsxReader.read(badRef) }.message!!)
    }

    @Test
    fun `an ISO date cell imports as a date`() {
        val header = LiftWorkbook.LOG_HEADER.mapIndexed { index, text -> inlineCell("${'A' + index}1", text) }.joinToString("")
        val row = "<c r=\"A2\"><v>1</v></c><c r=\"B2\" t=\"d\"><v>2026-12-23T10:00:00Z</v></c>" +
            "<c r=\"C2\" t=\"inlineStr\"><is><t>Upper A</t></is></c><c r=\"D2\"><v>1</v></c>" +
            "<c r=\"E2\" t=\"inlineStr\"><is><t>A</t></is></c><c r=\"F2\" t=\"inlineStr\"><is><t>Barbell row</t></is></c>" +
            "<c r=\"G2\"><v>1</v></c><c r=\"H2\" t=\"inlineStr\"><is><t>8-12</t></is></c>" +
            "<c r=\"J2\"><v>60</v></c><c r=\"K2\"><v>10</v></c>"
        val book = workbookWithSheet("Log", "<worksheet><sheetData><row r=\"1\">$header</row><row r=\"2\">$row</row></sheetData></worksheet>")
        assertEquals("2026-12-23", LiftWorkbook.import(XlsxReader.read(book)).rows.single().date)
    }

    @Test
    fun `malformed and out of range date cells are refused`() {
        for (date in listOf(Cell.number(0.0), Cell.number(-1.0), Cell.number(3_000_000.0), Cell.number(60.0), Cell.number(Double.NaN), Cell.text("2026-02-30"))) {
            val error = assertFailsWith<ImportException> { LiftWorkbook.import(listOf(logSheet(logRowCells(date = date)))) }
            assertTrue("Log row 2 Date" in error.message!!, error.message)
        }
        val serialOne = LiftWorkbook.import(listOf(logSheet(logRowCells(date = Cell.number(1.0))))).rows.single().date
        assertEquals("1900-01-01", serialOne)
    }

    @Test
    fun `a Log row holding typed values but no identity is refused instead of silently skipped`() {
        for ((column, value) in listOf(9 to Cell.number(60.0), 10 to Cell.number(10.0), 12 to Cell.text("note"))) {
            val cells = List(13) { Cell.BLANK }.toMutableList().also { it[column] = value }
            val error = assertFailsWith<ImportException> { LiftWorkbook.import(listOf(Sheet("Log", listOf(LiftWorkbook.LOG_HEADER.map { Cell.text(it) }, cells)))) }
            assertTrue("Log row 2" in error.message!!, error.message)
        }
        val computed = List(13) { Cell.BLANK }.toMutableList().also {
            it[8] = Cell.formula("\"\"", "")
            it[11] = Cell.formula("\"\"", "")
        }
        assertTrue(LiftWorkbook.import(listOf(Sheet("Log", listOf(LiftWorkbook.LOG_HEADER.map { Cell.text(it) }, computed)))).rows.isEmpty())
    }

    @Test
    fun `a session that mixes workouts is refused by both import and merge`() {
        val sheet = logSheet(logRowCells(step = 1, set = 1), logRowCells(workout = "Lower", step = 2, set = 2))
        val error = assertFailsWith<ImportException> { LiftWorkbook.import(listOf(sheet)) }
        assertTrue("Upper A" in error.message!! && "Lower" in error.message!!, error.message)

        val app = AppData(DefaultData.plan, Journal.buildSession(DefaultData.plan, Workout.UPPER_A, 7))
        val first = app.rows.first()
        val second = first.copy(workout = Workout.LOWER, step = 2, exercise = "Leg curl")
        val mergeError = assertFailsWith<ImportException> { LiftWorkbook.merge(app, ImportedWorkbook(null, listOf(first, second), emptyList())) }
        assertTrue("Session 7" in mergeError.message!!, mergeError.message)
    }

    @Test
    fun `a non-positive or overflowing session, step or set number is refused`() {
        val huge = logRowCells().toMutableList().also { it[0] = Cell.text("1e20") }
        for (row in listOf(logRowCells(session = 0), huge, logRowCells(step = 0), logRowCells(set = 0))) {
            val error = assertFailsWith<ImportException> { LiftWorkbook.import(listOf(logSheet(row))) }
            assertTrue("Log row 2" in error.message!!, error.message)
        }
    }

    @Test
    fun `a Body sheet with the wrong header is refused and an empty Body sheet imports nothing`() {
        val log = Sheet("Log", listOf(LiftWorkbook.LOG_HEADER.map { Cell.text(it) }))
        val body = Sheet("Body", listOf(listOf(Cell.text("Date"), Cell.text("Weight"))))
        val error = assertFailsWith<ImportException> { LiftWorkbook.import(listOf(log, body)) }
        assertEquals("Body column B is 'Weight', expected 'Morning Weight (kg)'", error.message)
        assertTrue(LiftWorkbook.import(listOf(log, Sheet("Body", emptyList()))).body.isEmpty())
    }

    @Test
    fun `a Plan sheet whose header is its first row imports with no title or info`() {
        val app = AppData(DefaultData.plan, Journal.buildSession(DefaultData.plan, Workout.UPPER_A, 5))
        val sheets = LiftWorkbook.export(app)
        val plan = sheets.first { it.name == "Plan" }
        val headerIndex = plan.rows.indexOfFirst { it.firstOrNull()?.text == "Session" }
        val minimal = Sheet("Plan", plan.rows.drop(headerIndex), plan.columnWidths, plan.frozenRows)
        val imported = LiftWorkbook.import(listOf(minimal, sheets.first { it.name == "Log" })).plan!!
        assertEquals("", imported.title)
        assertTrue(imported.info.isEmpty())
        assertEquals(app.plan.exercises, imported.exercises)
    }

    @Test
    fun `a numeric formula result survives a workbook round trip and a merge`() {
        val formulaCell = Cell.number(3.0).withFormula("1+2")
        val roundTrip = XlsxReader.read(XlsxWriter.write(listOf(Sheet("S", listOf(listOf(formulaCell)))))).single().rows.single().single()
        assertEquals(formulaCell, roundTrip)

        val app = AppData(DefaultData.plan, Journal.buildSession(DefaultData.plan, Workout.UPPER_A, 5))
        val editedLast = Cell.number(7.25).withFormula("1+6.25")
        val editedNext = Cell.number(12.5).withFormula("K2*1.25")
        val sheets = LiftWorkbook.export(app).map { sheet ->
            if (sheet.name != "Log") {
                sheet
            } else {
                Sheet(
                    sheet.name,
                    sheet.rows.mapIndexed { index, row ->
                        if (index != 1) row else row.toMutableList().also { it[8] = editedLast; it[11] = editedNext }
                    },
                    sheet.columnWidths,
                    sheet.frozenRows,
                )
            }
        }
        val file = LiftWorkbook.import(XlsxReader.read(XlsxWriter.write(sheets)))
        val back = LiftWorkbook.export(LiftWorkbook.merge(app, file).data).first { it.name == "Log" }
        assertEquals(editedLast, back.rows[1][8])
        assertEquals(editedNext, back.rows[1][11])

        val moved = LiftWorkbook.export(LiftWorkbook.merge(SampleLog.initial(), file).data).first { it.name == "Log" }
        assertEquals(Cell.number(7.25), moved.rows[19][8])
        assertEquals(Cell.number(12.5), moved.rows[19][11])
    }

    @Test
    fun `merging marks every logged session as finished except the open session`() {
        val sessionTwo = Journal.buildSession(DefaultData.plan, Workout.UPPER_B, 2).first()
            .copy(weight = 40.0, reps = "8", date = "2026-12-23")
        val app = SampleLog.initial().copy(rows = SampleLog.initial().rows + sessionTwo)
        val merged = LiftWorkbook.merge(app, ImportedWorkbook(null, emptyList(), emptyList())).data
        assertEquals(setOf(1, 2), merged.finished)
        val open = LiftWorkbook.merge(app.copy(active = 2), ImportedWorkbook(null, emptyList(), emptyList())).data
        assertEquals(setOf(1), open.finished)
    }

    @Test
    fun `merging the same log file twice is idempotent and keeps the file's wins`() {
        var data = Journal.start(SampleLog.initial())
        data = Journal.log(data, 1, 40.0, "8", "note", "2026-12-23").data
        data = Journal.finish(data)
        val file = LiftWorkbook.import(XlsxReader.read(XlsxWriter.write(LiftWorkbook.export(data))))
        val first = LiftWorkbook.merge(SampleLog.initial(), file)
        assertEquals(1, first.added)
        val second = LiftWorkbook.merge(first.data, file)
        assertEquals(first.data, second.data)
        assertEquals(0, second.added)
        assertEquals(0, second.updated)
        assertEquals(0, second.conflicts)
    }
}
