package com.brainage04.liftlog

import com.brainage04.liftlog.app.RestTimer
import com.brainage04.liftlog.domain.Journal
import com.brainage04.liftlog.domain.Progression
import com.brainage04.liftlog.model.BodyEntry
import com.brainage04.liftlog.model.LogRow
import com.brainage04.liftlog.model.Workout
import com.brainage04.liftlog.platform.readXlsx
import com.brainage04.liftlog.platform.writeXlsx
import com.brainage04.liftlog.xlsx.Cell
import com.brainage04.liftlog.xlsx.ImportException
import com.brainage04.liftlog.xlsx.ImportedWorkbook
import com.brainage04.liftlog.xlsx.LiftWorkbook
import com.brainage04.liftlog.xlsx.MAX_XLSX_BYTES
import com.brainage04.liftlog.xlsx.Sheet
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.charset.Charset
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ImportSafetyTest {
    private val fixture = LiftWorkbook.import(readXlsx(fixtureBytes()))

    private fun zipOf(vararg parts: Pair<String, String>): ByteArray = zipOfBytes(*parts.map { (name, text) -> name to text.toByteArray() }.toTypedArray())

    private fun zipOfBytes(vararg parts: Pair<String, ByteArray>): ByteArray {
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

    private val mainNs = "http://schemas.openxmlformats.org/spreadsheetml/2006/main"

    /** A workbook whose sheets are named in [sheetXml] order, each a `<worksheet>` with the given XML. */
    private fun workbookOf(vararg sheetXml: String, extra: Array<Pair<String, ByteArray>> = emptyArray()): ByteArray {
        val sheets = sheetXml.indices.joinToString("") { "<sheet name=\"S$it\" r:id=\"rId$it\"/>" }
        val rels = sheetXml.indices.joinToString("") { "<Relationship Id=\"rId$it\" Target=\"worksheets/sheet$it.xml\"/>" }
        return zipOfBytes(
            "xl/workbook.xml" to "<workbook xmlns:r=\"x\"><sheets>$sheets</sheets></workbook>".toByteArray(),
            "xl/_rels/workbook.xml.rels" to "<Relationships>$rels</Relationships>".toByteArray(),
            *sheetXml.mapIndexed { i, xml -> "xl/worksheets/sheet$i.xml" to xml.toByteArray() }.toTypedArray(),
            *extra,
        )
    }

    private fun logHeaderAnd(vararg rows: List<Cell>) = Sheet("Log", listOf(LiftWorkbook.LOG_HEADER.map(Cell::text)) + rows.toList())

    private fun logRowCells(step: Int, set: Int) = listOf(
        Cell.number(1.0), Cell.BLANK, Cell.text("Upper A"), Cell.number(step.toDouble()), Cell.text("A"), Cell.text("Barbell row"),
        Cell.number(set.toDouble()), Cell.text("8-12"), Cell.BLANK, Cell.number(60.0), Cell.number(10.0), Cell.BLANK, Cell.BLANK,
    )

    private fun workbookZip(workbookXml: String) = zipOf(
        "xl/workbook.xml" to workbookXml,
        "xl/_rels/workbook.xml.rels" to "<Relationships/>",
    )

    @Test
    fun `NaN and Infinity in a file are refused instead of breaking the log`() {
        for (value in listOf("NaN", "Infinity", "-Infinity")) {
            val book = workbookOf("<worksheet><sheetData><row r=\"1\"><c r=\"A1\"><v>$value</v></c></row></sheetData></worksheet>")
            assertTrue("'$value' is not a number" in assertFailsWith<ImportException> { readXlsx(book) }.message!!)
            val row = logRowCells(1, 1).toMutableList().also { it[9] = Cell.text(value) }
            assertTrue("'$value' is not a number" in assertFailsWith<ImportException> { LiftWorkbook.import(listOf(logHeaderAnd(row))) }.message!!)
        }
    }

    @Test
    fun `a file that plans different exercises never overwrites a logged session`() {
        var app = Journal.start(SampleLog.initial())
        app = Journal.log(app, 1, 40.0, "8", "", "2026-12-23").data
        val before = app.session(2)
        // The test file's session 2 is Chin-up and push-up at steps 1 and 2, all blank.
        val blankFile = LiftWorkbook.merge(app, fixture)
        assertEquals(before, blankFile.data.session(2))
        assertEquals(0, blankFile.conflicts)

        val loggedElsewhere = fixture.rows.map { if (it.session == 2 && it.step == 1) it.copy(weight = 0.0, reps = "5") else it }
        val error = assertFailsWith<ImportException> { LiftWorkbook.merge(app, ImportedWorkbook(fixture.plan, loggedElsewhere, emptyList())) }
        assertTrue(error.message!!.startsWith("Session 2 has different exercises"), error.message)
        assertTrue("Nothing was imported" in error.message!!)
    }

    @Test
    fun `a blank set in the file never erases the logged one of a finished session`() {
        val open = Journal.log(Journal.start(SampleLog.initial()), 1, 40.0, "8", "", "2026-12-23").data
        val app = Journal.finish(open)
        val blank = app.session(2).map { it.copy(date = null, weight = null, reps = null) }
        val merged = LiftWorkbook.merge(app, ImportedWorkbook(null, blank, emptyList()))
        assertEquals(app.session(2), merged.data.session(2))
        assertEquals(0, merged.conflicts)
    }

    @Test
    fun `a file trimmed to the sets performed adds its extra set to the matching session`() {
        var app = Journal.start(SampleLog.initial())
        app = Journal.log(app, 1, 40.0, "8", "", "2026-12-23").data
        val second = app.session(2)[1].copy(date = "2026-12-23", weight = 25.0, reps = "11")
        val trimmed = ImportedWorkbook(null, listOf(app.session(2)[0], second), emptyList())
        val merged = LiftWorkbook.merge(app, trimmed)
        assertEquals(1, merged.added + merged.updated)
        assertEquals("11", merged.data.session(2)[1].reps)
        assertEquals(18, merged.data.session(2).size)
        assertEquals("8", merged.data.session(2)[0].reps)
    }

    @Test
    fun `blank extra rows never change the open session and another workout is never mixed in`() {
        var app = Journal.start(SampleLog.initial())
        app = Journal.log(app, 1, 40.0, "8", "", "2026-12-23").data
        val extra = app.session(2).last().copy(step = 19, set = 4)
        val withBlankStep = ImportedWorkbook(null, app.session(2) + extra, emptyList())
        assertEquals(18, LiftWorkbook.merge(app, withBlankStep).data.session(2).size)
        val lowerStep = app.session(2)[3].copy(workout = Workout.LOWER, date = "2026-12-23", weight = 10.0, reps = "9")
        val error = assertFailsWith<ImportException> { LiftWorkbook.merge(app, ImportedWorkbook(null, listOf(lowerStep), emptyList())) }
        assertTrue(error.message!!.startsWith("Session 2 has different exercises"), error.message)
    }

    @Test
    fun `an untouched session is replaced by the file's version of it`() {
        val app = withNewSession(Workout.UPPER_B, 2)
        val merged = LiftWorkbook.merge(app, fixture).data
        assertEquals(fixture.rows.filter { it.session == 2 }, merged.session(2))
    }

    @Test
    fun `two measurements on one date survive an import and an export`() {
        val body = listOf(BodyEntry("2026-12-21", 75.0, notes = "morning"), BodyEntry("2026-12-21", 75.6, notes = "evening"))
        val file = ImportedWorkbook(null, emptyList(), body)
        val merged = LiftWorkbook.merge(SampleLog.initial(), file).data
        assertEquals(body, merged.body)
        val back = LiftWorkbook.import(readXlsx(writeXlsx(LiftWorkbook.export(merged))))
        assertEquals(body, back.body)
    }

    @Test
    fun `saving one more measurement on a date keeps the ones already saved`() {
        val f = ControllerFixture(SampleLog.initial().copy(body = listOf(BodyEntry("2026-12-23", weightKg = 75.4, notes = "note"))))
        f.app.saveBody(BodyEntry("2026-12-23", waistCm = 85.0))
        val entry = f.app.data.body.single()
        assertEquals(75.4, entry.weightKg)
        assertEquals(85.0, entry.waistCm)
        assertEquals("note", entry.notes)
        f.app.saveBody(BodyEntry("2026-12-23", weightKg = 75.1))
        assertEquals(75.1, f.app.data.body.single().weightKg)
        assertEquals(85.0, f.app.data.body.single().waistCm)
    }

    @Test
    fun `a Plan that stops after a blank row is refused`() {
        val sheets = LiftWorkbook.export(SampleLog.initial())
        val plan = sheets.first { it.name == "Plan" }
        val header = plan.rows.indexOfFirst { it.firstOrNull()?.text == "Session" }
        val cut = header + 1 + 6
        val split = plan.rows.take(cut) + listOf(emptyList<Cell>()) + plan.rows.drop(cut)
        val error = assertFailsWith<ImportException> { LiftWorkbook.import(listOf(Sheet("Plan", split)) + sheets.filter { it.name != "Plan" }) }
        assertTrue("continue after a blank row" in error.message!!, error.message)
    }

    @Test
    fun `a Plan without a whole session or with a bad rep range is refused`() {
        val sheets = LiftWorkbook.export(SampleLog.initial())
        val plan = sheets.first { it.name == "Plan" }
        val others = sheets.filter { it.name != "Plan" }
        val noLower = Sheet("Plan", plan.rows.filterNot { it.firstOrNull()?.text == "Lower" })
        assertEquals("The Plan sheet lists no exercises for Lower", assertFailsWith<ImportException> { LiftWorkbook.import(listOf(noLower) + others) }.message)
        val badRange = Sheet("Plan", plan.rows.map { row -> if (row.getOrNull(6)?.text == "8-12" && row[0].text == "Upper A") row.toMutableList().also { it[6] = Cell.text("many") } else row })
        assertTrue("Rep Range 'many'" in assertFailsWith<ImportException> { LiftWorkbook.import(listOf(badRange) + others) }.message!!)
        val noSets = Sheet("Plan", plan.rows.map { row -> if (row.getOrNull(3)?.text == "Leg curl") row.toMutableList().also { it[5] = Cell.number(0.0) } else row })
        assertTrue("Sets must be at least 1" in assertFailsWith<ImportException> { LiftWorkbook.import(listOf(noSets) + others) }.message!!)
    }

    @Test
    fun `an exercise with a missing set never earns ADD WEIGHT`() {
        val name = "Dumbbell floor press (or bench)"
        fun row(session: Int, step: Int, set: Int, reps: String?) = LogRow(session, null, Workout.UPPER_A, step, "A", name, set, "8-12", 20.0, reps)
        val onlyOneSetLogged = listOf(row(1, 1, 1, "12"))
        val next = listOf(row(2, 1, 1, null), row(2, 3, 2, null), row(2, 5, 3, null))
        val fill = Progression.prefill(onlyOneSetLogged + next, next.first())
        assertFalse(fill.addWeight)
        assertEquals(20.0, fill.weightKg)
    }

    @Test
    fun `extending a rest that already ended starts a fresh 15 seconds`() {
        val ended = RestTimer(endsAtMs = 60_000, totalMs = 60_000, alerted = true)
        val extended = ended.extended(15, nowMs = 75_000)
        assertEquals(15_000L, extended.remainingMs(75_000))
        assertFalse(extended.alerted)
        val running = RestTimer(endsAtMs = 60_000, totalMs = 60_000)
        assertEquals(35_000L, running.extended(15, nowMs = 40_000).remainingMs(40_000))
    }

    @Test
    fun `a workbook with a document type declaration is refused`() {
        val xml = "<?xml version=\"1.0\"?><!DOCTYPE workbook [<!ENTITY x SYSTEM \"file:///etc/passwd\">]><workbook><sheets/></workbook>"
        assertTrue("document type" in assertFailsWith<ImportException> { readXlsx(workbookZip(xml)) }.message!!)
    }

    @Test
    fun `a workbook in an encoding that hides its DOCTYPE is refused before the parser can read a file into a cell`() {
        val secret = File.createTempFile("liftlog-secret", ".txt").apply {
            writeText(SECRET)
            deleteOnExit()
        }
        val ebcdic = Charset.forName("IBM037")
        val strings = "<?xml version=\"1.0\" encoding=\"IBM037\"?><!DOCTYPE sst [<!ENTITY leak SYSTEM \"${secret.toURI()}\">]>" +
            "<sst xmlns=\"$mainNs\"><si><t>&leak;</t></si></sst>"
        val sheet = "<worksheet xmlns=\"$mainNs\"><sheetData><row r=\"1\"><c r=\"A1\" t=\"s\"><v>0</v></c></row></sheetData></worksheet>"
        val book = workbookOf(sheet, extra = arrayOf("xl/sharedStrings.xml" to strings.toByteArray(ebcdic)))
        val error = assertFailsWith<ImportException> { readXlsx(book) }
        assertFalse(SECRET in error.message!!, error.message)
    }

    @Test
    fun `a workbook that declares an encoding other than UTF-8 is refused`() {
        val xml = "<?xml version=\"1.0\" encoding=\"ISO-8859-1\"?><workbook xmlns=\"$mainNs\"><sheets/></workbook>"
        assertTrue("UTF-8" in assertFailsWith<ImportException> { readXlsx(workbookZip(xml)) }.message!!)
        val bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + "<?xml version=\"1.0\" encoding=\"utf-8\"?><workbook xmlns=\"$mainNs\"><sheets/></workbook>".toByteArray()
        val book = zipOfBytes("xl/workbook.xml" to bom, "xl/_rels/workbook.xml.rels" to "<Relationships/>".toByteArray())
        assertEquals(emptyList(), readXlsx(book))
    }

    @Test
    fun `an encoding declared beyond the first 256 bytes is still refused`() {
        val xml = "<?xml version=\"1.0\"${" ".repeat(DECLARATION_PADDING)}encoding=\"ISO-8859-1\"?><workbook xmlns=\"$mainNs\"><sheets/></workbook>"
        assertTrue("UTF-8" in assertFailsWith<ImportException> { readXlsx(workbookZip(xml)) }.message!!)
    }

    @Test
    fun `a trimmed session from a Log-only file is completed from the plan before it starts`() {
        val app = SampleLog.initial()
        val firstExercise = Journal.buildSession(app.plan, Workout.UPPER_B, 2).first().exercise
        val trimmed = Journal.buildSession(app.plan, Workout.UPPER_B, 2).filter { it.exercise == firstExercise }
            .map { if (it.set == 1) it.copy(notes = "bring the red band") else it }
        val merged = LiftWorkbook.merge(app, ImportedWorkbook(null, trimmed, emptyList())).data
        var data = Journal.start(merged)
        assertEquals(18, data.session(2).size)
        assertEquals("bring the red band", data.session(2).first { it.exercise == firstExercise && it.set == 1 }.notes)
        val first = Journal.log(data, 1, 40.0, "8", "", "2026-12-23")
        assertEquals(null, first.restSeconds)
        data = first.data
        assertEquals(60, Journal.log(data, 2, 25.0, "12", "", "2026-12-23").restSeconds)
    }

    @Test
    fun `a file that puts an existing set under another step is refused instead of duplicating the set`() {
        val app = Journal.start(SampleLog.initial())
        val moved = app.session(2).first().copy(step = MOVED_STEP, date = "2026-12-23", weight = 40.0, reps = "8")
        val error = assertFailsWith<ImportException> { LiftWorkbook.merge(app, ImportedWorkbook(null, listOf(moved), emptyList())) }
        assertTrue(error.message!!.startsWith("Session 2 has different exercises"), error.message)
    }

    @Test
    fun `a session that holds every planned set plus an extra pair is rebuilt without the extra pair`() {
        val app = SampleLog.initial()
        val planned = Journal.buildSession(app.plan, Workout.UPPER_B, 2)
        val extra = planned.last().copy(pair = "D", exercise = "Face pull", set = 1, step = planned.size + 1)
        val merged = LiftWorkbook.merge(app, ImportedWorkbook(null, planned + extra, emptyList())).data
        assertEquals(19, merged.session(2).size)
        val started = Journal.start(merged)
        assertEquals(planned.size, started.session(2).size)
        assertTrue(started.session(2).none { it.pair == "D" })
    }

    @Test
    fun `a set outside the plan is not added to the open session by a logged row`() {
        val app = Journal.start(SampleLog.initial())
        val extra = app.session(2).last().copy(pair = "D", exercise = "Face pull", set = 1, step = 19, date = "2026-12-23", weight = 10.0, reps = "12")
        val error = assertFailsWith<ImportException> { LiftWorkbook.merge(app, ImportedWorkbook(null, listOf(extra), emptyList())) }
        assertTrue(error.message!!.startsWith("Session 2 has different exercises"), error.message)
    }

    @Test
    fun `entries the reader skips still count against the archive's expanded size`() {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            repeat(SKIPPED_ENTRIES) { index ->
                zip.putNextEntry(ZipEntry("docProps/padding$index.bin"))
                val chunk = ByteArray(1024 * 1024)
                repeat(SKIPPED_ENTRY_MIB) { zip.write(chunk) }
                zip.closeEntry()
            }
        }
        assertTrue("archive expands" in assertFailsWith<ImportException> { readXlsx(out.toByteArray()) }.message!!)
    }

    @Test
    fun `the cell limit covers the whole workbook, not each sheet`() {
        // Two sheets of 110 000 cells each are under the 200 000 cell limit one by one and over it together.
        val rows = CELLS_PER_SHEET / CELLS_PER_ROW
        val sheet = "<worksheet xmlns=\"$mainNs\"><sheetData>" + "<row>${"<c><v>1</v></c>".repeat(CELLS_PER_ROW)}</row>".repeat(rows) + "</sheetData></worksheet>"
        assertTrue("more than" in assertFailsWith<ImportException> { readXlsx(workbookOf(sheet, sheet)) }.message!!)
    }

    @Test
    fun `a Log that repeats a set number for one exercise is refused`() {
        val log = logHeaderAnd(logRowCells(step = 1, set = 1), logRowCells(step = 3, set = 1))
        val error = assertFailsWith<ImportException> { LiftWorkbook.import(listOf(log)) }
        assertEquals("Log row 3: Session 1 lists Barbell row set 1 twice", error.message)
    }

    @Test
    fun `a Plan with a one-exercise pair is refused`() {
        val sheets = LiftWorkbook.export(SampleLog.initial())
        val plan = sheets.first { it.name == "Plan" }
        val others = sheets.filter { it.name != "Plan" }
        val lonely = Sheet("Plan", plan.rows.filterNot { it.getOrNull(3)?.text == "Leg curl" })
        val error = assertFailsWith<ImportException> { LiftWorkbook.import(listOf(lonely) + others) }
        assertEquals("The Plan sheet has 1 exercise(s) in Lower Pair C. A pair is 2 exercises done as a superset.", error.message)
    }

    @Test
    fun `a workbook in the 1904 date system is refused`() {
        val xml = "<workbook xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\"><workbookPr date1904=\"1\"/><sheets/></workbook>"
        assertTrue("1904" in assertFailsWith<ImportException> { readXlsx(workbookZip(xml)) }.message!!)
    }

    @Test
    fun `an oversized file or part is refused before it is expanded`() {
        assertTrue("larger than" in assertFailsWith<ImportException> { readXlsx(ByteArray(MAX_XLSX_BYTES + 1)) }.message!!)
        val bomb = zipOf("xl/workbook.xml" to " ".repeat(33 * 1024 * 1024))
        assertTrue("expands to more than" in assertFailsWith<ImportException> { readXlsx(bomb) }.message!!)
    }

    @Test
    fun `a sheet that claims a row far outside the log is refused`() {
        val sheet = "<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\"><sheetData><row r=\"4000000\"><c r=\"A4000000\"><v>1</v></c></row></sheetData></worksheet>"
        val book = zipOf(
            "xl/workbook.xml" to "<workbook xmlns:r=\"x\"><sheets><sheet name=\"Log\" r:id=\"rId1\"/></sheets></workbook>",
            "xl/_rels/workbook.xml.rels" to "<Relationships><Relationship Id=\"rId1\" Target=\"worksheets/sheet1.xml\"/></Relationships>",
            "xl/worksheets/sheet1.xml" to sheet,
        )
        assertTrue("beyond row" in assertFailsWith<ImportException> { readXlsx(book) }.message!!)
    }

    private companion object {
        const val SECRET = "TOP-SECRET-FILE-CONTENT"
        const val SKIPPED_ENTRIES = 3
        const val SKIPPED_ENTRY_MIB = 30
        const val CELLS_PER_SHEET = 110_000
        const val CELLS_PER_ROW = 50
        const val DECLARATION_PADDING = 300
        const val MOVED_STEP = 99
    }
}
