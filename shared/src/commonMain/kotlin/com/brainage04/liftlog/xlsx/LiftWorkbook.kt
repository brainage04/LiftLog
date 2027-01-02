package com.brainage04.liftlog.xlsx

import com.brainage04.liftlog.domain.FIRST_PAIR
import com.brainage04.liftlog.domain.IsoDate
import com.brainage04.liftlog.domain.Journal
import com.brainage04.liftlog.domain.Plates
import com.brainage04.liftlog.domain.Progression
import com.brainage04.liftlog.domain.RepRange
import com.brainage04.liftlog.domain.Reps
import com.brainage04.liftlog.domain.formatKg
import com.brainage04.liftlog.domain.toFiniteDoubleOrNull
import com.brainage04.liftlog.model.AppData
import com.brainage04.liftlog.model.BodyEntry
import com.brainage04.liftlog.model.InfoLine
import com.brainage04.liftlog.model.KeptCell
import com.brainage04.liftlog.model.LogRow
import com.brainage04.liftlog.model.Plan
import com.brainage04.liftlog.model.PlanExercise
import com.brainage04.liftlog.model.Workout
import kotlin.math.abs
import kotlin.math.floor

/** What a workbook holds. [plan] is null when the file has no Plan sheet. */
class ImportedWorkbook(val plan: Plan?, val rows: List<LogRow>, val body: List<BodyEntry>)

/** [added] and [updated] count logged sets only; blank planned rows come along without being counted. */
class MergeResult(val data: AppData, val added: Int, val updated: Int, val conflicts: Int)

/** Maps [AppData] to and from the `Plan`, `Log` and `Body` sheets of lifting-log.xlsx. */
object LiftWorkbook {
    const val PLAN_SHEET = "Plan"
    const val LOG_SHEET = "Log"
    const val BODY_SHEET = "Body"

    val LOG_HEADER = listOf(
        "Session #", "Date", "Workout", "Step", "Pair", "Exercise", "Set", "Target",
        "Last Time", "Weight (kg)", "Reps", "Next Target", "Notes",
    )
    private val PLAN_HEADER = listOf("Session", "Pair", "Ex #", "Exercise", "Target Muscle", "Sets", "Rep Range", "Rest / Setup Notes")
    private val BODY_HEADER = listOf("Date", "Morning Weight (kg)", "Waist (cm)", "Shoulders (cm)", "Chest (cm)", "Arms Flexed (cm)", "Notes")

    private val CHEAT_SHEET_TITLE =
        "BARBELL PLATE CHEAT SHEET (20 kg bar; plates PER SIDE from your 2x1.25, 2x2.5, 4x5, 2x10, 4x20 kg set; +1.25/side for +2.5 kg)"
    private val CHEAT_SHEET_TOTALS = listOf(40, 45, 50, 55, 60, 65, 70, 75, 80, 85, 90, 95, 100, 105, 110, 120)
    private const val CHEAT_SHEET_COLUMNS = 4
    private const val PAIR_SIZE = 2
    private const val EMPTY_FORMULA_TEXT = "\"\""
    private const val EXACT_INTEGER_LIMIT = 1e15
    private const val LAST_TIME_COLUMN = 8
    private const val NEXT_TARGET_COLUMN = 11
    private const val EXCEL_SERIAL_OF_EPOCH = 25569
    private const val EXCEL_FAKE_LEAP_DAY = 60L
    private const val EXCEL_SERIAL_LIMIT = 2958466.0

    fun export(data: AppData): List<Sheet> = listOf(planSheet(data.plan), logSheet(data.rows), bodySheet(data.body))

    private fun planSheet(plan: Plan): Sheet {
        val rows = ArrayList<List<Cell>>()
        rows += listOf(Cell.text(plan.title))
        plan.info.forEach { rows += listOf(Cell.text(it.label), Cell.text(it.text)) }
        rows += emptyList<Cell>()
        rows += PLAN_HEADER.map(Cell::text)
        plan.exercises.forEach {
            rows += listOf(
                Cell.text(it.workout.label), Cell.text(it.pair), Cell.text(it.number.toString()), Cell.text(it.name),
                Cell.text(it.muscle), Cell.number(it.sets.toDouble()), Cell.text(it.repRange), Cell.text(it.note),
            )
        }
        rows += emptyList<Cell>()
        rows += listOf(Cell.text(CHEAT_SHEET_TITLE))
        val perColumn = CHEAT_SHEET_TOTALS.size / CHEAT_SHEET_COLUMNS
        for (line in 0 until perColumn) {
            rows += (0 until CHEAT_SHEET_COLUMNS).flatMap { column ->
                val total = CHEAT_SHEET_TOTALS[column * perColumn + line].toDouble()
                listOf(Cell.text("${formatKg(total)} kg"), Cell.text(Plates.describe(total)))
            }
        }
        return Sheet(PLAN_SHEET, rows, listOf(18.0, 8.0, 8.0, 44.0, 24.0, 8.0, 12.0, 60.0))
    }

    private fun logSheet(rows: List<LogRow>): Sheet {
        val sorted = rows.sortedWith(compareBy({ it.session }, { it.step }))
        val cells = ArrayList<List<Cell>>()
        cells += LOG_HEADER.map(Cell::text)
        sorted.forEachIndexed { index, row ->
            val line = index + 2
            val earlier = sorted.subList(0, index).lastOrNull { it.exercise == row.exercise && it.set == row.set && it.logged }
            val lastTime = earlier?.let { "${it.weight?.let(::formatKg) ?: ""}kg x ${it.reps}" } ?: ""
            cells += listOf(
                Cell.number(row.session.toDouble()), Cell.text(row.date), Cell.text(row.workout.label), Cell.number(row.step.toDouble()),
                Cell.text(row.pair), Cell.text(row.exercise), Cell.number(row.set.toDouble()), Cell.text(row.target),
                keptOrStandard(row.lastTime, line, lastTimeFormula(line, lastTime)), Cell.number(row.weight), repsCell(row.reps),
                keptOrStandard(row.nextTarget, line, Cell.formula(nextTargetFormula(line, row.target), Progression.nextTarget(row))),
                Cell.text(row.notes),
            )
        }
        return Sheet(LOG_SHEET, cells, listOf(10.0, 12.0, 11.0, 7.0, 6.0, 44.0, 6.0, 9.0, 16.0, 12.0, 8.0, 18.0, 44.0), frozenRows = 1)
    }

    /**
     * A kept cell goes back as the file had it. Hand-typed text that equals what the formula would show is written as the
     * formula again, and a kept formula that has moved to another spreadsheet line is written as its value.
     */
    private fun keptOrStandard(kept: KeptCell?, line: Int, standard: Cell): Cell = when {
        kept == null -> standard
        kept.formula != null && kept.number != null ->
            if (kept.line == line) Cell.number(kept.number).withFormula(kept.formula) else Cell.number(kept.number)
        kept.number != null -> Cell.number(kept.number)
        kept.formula == null -> if (kept.value == standard.text) standard else Cell.text(kept.value)
        kept.line == line -> Cell.formula(kept.formula, kept.value)
        else -> Cell.text(kept.value)
    }

    private fun repsCell(reps: String?): Cell =
        if (Reps.isCleanOnly(reps)) Cell.number(reps!!.trim().toDouble()) else Cell.text(reps)

    private fun lastTimeFormula(line: Int, cached: String): Cell {
        if (line == 2) return Cell.formula("\"\"", "")
        val above = line - 1
        val match = "(\$F\$2:F$above=F$line)*(\$G\$2:G$above=G$line)*(\$K\$2:K$above<>\"\")"
        return Cell.formula(
            "IFERROR(LOOKUP(2,1/($match),\$J\$2:J$above)&\"kg x \"&LOOKUP(2,1/($match),\$K\$2:K$above),\"\")",
            cached,
        )
    }

    private fun nextTargetFormula(line: Int, target: String): String {
        val reps = "K$line"
        val fallback = "IF(ISNUMBER($reps),\"Beat \"&$reps&\" reps\",\"Build clean reps\")"
        val top = RepRange.parse(target)?.high
        val body = if (top == null) fallback else "IF(AND(ISNUMBER($reps),$reps>=$top),\"ADD WEIGHT\",$fallback)"
        return "IF($reps=\"\",\"\",$body)"
    }

    private fun bodySheet(entries: List<BodyEntry>): Sheet {
        val rows = ArrayList<List<Cell>>()
        rows += BODY_HEADER.map(Cell::text)
        entries.sortedBy { it.date }.forEach {
            rows += listOf(
                Cell.text(it.date), Cell.number(it.weightKg), Cell.number(it.waistCm), Cell.number(it.shouldersCm),
                Cell.number(it.chestCm), Cell.number(it.armsCm), Cell.text(it.notes),
            )
        }
        return Sheet(BODY_SHEET, rows, listOf(12.0, 20.0, 12.0, 15.0, 12.0, 17.0, 40.0), frozenRows = 1)
    }

    // ---- import ----

    fun import(sheets: List<Sheet>): ImportedWorkbook {
        fun find(name: String) = sheets.firstOrNull { it.name.equals(name, ignoreCase = true) }
        val log = find(LOG_SHEET) ?: throw ImportException("The workbook has no sheet named $LOG_SHEET. Found: ${sheets.joinToString { it.name }}")
        return ImportedWorkbook(find(PLAN_SHEET)?.let(::readPlan), readLog(log), find(BODY_SHEET)?.let(::readBody) ?: emptyList())
    }

    private fun readPlan(sheet: Sheet): Plan {
        val headerIndex = sheet.rows.indexOfFirst { row ->
            row.size >= PLAN_HEADER.size && PLAN_HEADER.indices.all { normalise(row[it].asText()) == normalise(PLAN_HEADER[it]) }
        }
        if (headerIndex < 0) throw ImportException("The $PLAN_SHEET sheet has no header row ${PLAN_HEADER.joinToString(", ")}")
        val title = if (headerIndex > 0) sheet.rows.firstOrNull()?.firstOrNull()?.asText().orEmpty() else ""
        val info = if (headerIndex > 1) {
            sheet.rows.subList(1, headerIndex)
                .filter { row -> row.firstOrNull()?.asText()?.isNotBlank() == true }
                .map { row -> InfoLine(row[0].asText(), row.getOrNull(1)?.asText().orEmpty()) }
        } else {
            emptyList()
        }
        val exercises = ArrayList<PlanExercise>()
        var end = sheet.rows.size
        for (index in headerIndex + 1 until sheet.rows.size) {
            val row = sheet.rows[index]
            val label = row.cellAt(0).asText()
            if (label.isBlank()) {
                end = index
                break
            }
            val line = index + 1
            val workout = Workout.fromLabel(label) ?: throw ImportException("$PLAN_SHEET row $line: Session '$label' is not Upper A, Upper B or Lower")
            exercises += PlanExercise(
                workout = workout,
                pair = row.cellAt(1).asText().trim(),
                number = row.cellAt(2).asInt("$PLAN_SHEET row $line Ex #"),
                name = row.cellAt(3).asText().trim(),
                muscle = row.cellAt(4).asText(),
                sets = row.cellAt(5).asInt("$PLAN_SHEET row $line Sets"),
                repRange = row.cellAt(6).asText().trim(),
                note = row.cellAt(7).asText(),
            )
        }
        for (index in end until sheet.rows.size) {
            if (Workout.fromLabel(sheet.rows[index].cellAt(0).asText()) != null) {
                throw ImportException("$PLAN_SHEET row ${index + 1}: exercise rows continue after a blank row")
            }
        }
        exercises.forEachIndexed { index, exercise ->
            val where = "$PLAN_SHEET row ${headerIndex + 2 + index}"
            if (exercise.name.isEmpty()) throw ImportException("$where: Exercise is blank")
            if (exercise.pair.isEmpty()) throw ImportException("$where: Pair is blank")
            if (exercise.sets < 1) throw ImportException("$where: Sets must be at least 1")
            if (RepRange.parse(exercise.repRange) == null) throw ImportException("$where: Rep Range '${exercise.repRange}' is not like 8-12")
        }
        Workout.entries.firstOrNull { workout -> exercises.none { it.workout == workout } }?.let {
            throw ImportException("The $PLAN_SHEET sheet lists no exercises for ${it.label}")
        }
        Workout.entries.firstOrNull { workout -> exercises.none { it.workout == workout && it.pair == FIRST_PAIR } }?.let {
            throw ImportException("The $PLAN_SHEET sheet has no Pair $FIRST_PAIR for ${it.label}")
        }
        for ((key, inPair) in exercises.groupBy { it.workout to it.pair }) {
            if (inPair.size != PAIR_SIZE) {
                throw ImportException("The $PLAN_SHEET sheet has ${inPair.size} exercise(s) in ${key.first.label} Pair ${key.second}. A pair is $PAIR_SIZE exercises done as a superset.")
            }
        }
        return Plan(title, info, exercises)
    }

    private fun readLog(sheet: Sheet): List<LogRow> {
        val header = sheet.rows.firstOrNull() ?: throw ImportException("The $LOG_SHEET sheet is empty")
        for (column in LOG_HEADER.indices) {
            val found = header.cellAt(column).asText()
            if (normalise(found) != normalise(LOG_HEADER[column])) {
                throw ImportException("$LOG_SHEET column ${columnName(column)} is '$found', expected '${LOG_HEADER[column]}'")
            }
        }
        val rows = ArrayList<LogRow>()
        val seen = HashSet<Pair<Int, Int>>()
        val sets = HashSet<Triple<Int, String, Int>>()
        val sessionWorkouts = HashMap<Int, Workout>()
        for (index in 1 until sheet.rows.size) {
            val row = sheet.rows[index]
            // Computed columns (Last Time and Next Target) carry formulas in empty rows too; any typed data in the row is not empty.
            if ((0..7).all { row.cellAt(it).isBlank } && row.cellAt(9).isBlank && row.cellAt(10).isBlank && row.cellAt(12).isBlank) continue
            val line = index + 1
            val where = "$LOG_SHEET row $line"
            val workoutText = row.cellAt(2).asText()
            val workout = Workout.fromLabel(workoutText) ?: throw ImportException("$where: Workout '$workoutText' is not Upper A, Upper B or Lower")
            val session = row.cellAt(0).asInt("$where Session #")
            if (session < 1) throw ImportException("$where: Session # must be at least 1")
            sessionWorkouts[session]?.let { previous ->
                if (previous != workout) throw ImportException("$where: Session $session is ${previous.label} on an earlier row and ${workout.label} here")
            }
            sessionWorkouts[session] = workout
            val step = row.cellAt(3).asInt("$where Step")
            if (step < 1) throw ImportException("$where: Step must be at least 1")
            if (!seen.add(session to step)) throw ImportException("$where: Session $session step $step appears twice")
            val exercise = row.cellAt(5).asText().trim().also { if (it.isEmpty()) throw ImportException("$where: Exercise is blank") }
            val set = row.cellAt(6).asInt("$where Set")
            if (set < 1) throw ImportException("$where: Set must be at least 1")
            if (!sets.add(Triple(session, exercise, set))) throw ImportException("$where: Session $session lists $exercise set $set twice")
            val target = row.cellAt(7).asText().trim()
            rows += LogRow(
                session = session,
                date = row.cellAt(1).asDate("$where Date"),
                workout = workout,
                step = step,
                pair = row.cellAt(4).asText().trim(),
                exercise = exercise,
                set = set,
                target = target,
                weight = row.cellAt(9).takeUnless { it.isBlank }?.asDouble("$where Weight (kg)"),
                reps = row.cellAt(10).asReps("$where Reps"),
                notes = row.cellAt(12).asText(),
                lastTime = keptCell(row.getOrNull(LAST_TIME_COLUMN), lastTimeFormula(line, "").formula!!, line),
                nextTarget = keptCell(row.getOrNull(NEXT_TARGET_COLUMN), nextTargetFormula(line, target), line),
            )
        }
        return rows
    }

    /**
     * Null when the cell is empty or holds the formula this app writes for [line]; otherwise what the file has there.
     * Text that is just `""` is the first Last Time formula (`=""`) pasted as text, as in the test file lifting-log.xlsx, not a hand-typed value.
     */
    private fun keptCell(cell: Cell?, standardFormula: String, line: Int): KeptCell? = when {
        cell == null || cell.isBlank -> null
        cell.formula == null && cell.text == EMPTY_FORMULA_TEXT -> null
        cell.formula == null -> KeptCell(exactText(cell), number = cell.number)
        cell.formula.trim().removePrefix("=") == standardFormula -> null
        else -> KeptCell(exactText(cell), cell.formula, line, number = cell.number)
    }

    /** The cell as text without the kilogram rounding of [asText]. */
    private fun exactText(cell: Cell): String =
        cell.text ?: cell.number?.let { if (it == floor(it) && abs(it) < EXACT_INTEGER_LIMIT) it.toLong().toString() else it.toString() } ?: ""

    private fun readBody(sheet: Sheet): List<BodyEntry> {
        val header = sheet.rows.firstOrNull() ?: return emptyList()
        if (sheet.rows.all { row -> (0..6).all { row.cellAt(it).isBlank } }) return emptyList()
        for (column in BODY_HEADER.indices) {
            val found = header.cellAt(column).asText()
            if (normalise(found) != normalise(BODY_HEADER[column])) {
                throw ImportException("$BODY_SHEET column ${columnName(column)} is '$found', expected '${BODY_HEADER[column]}'")
            }
        }
        val entries = ArrayList<BodyEntry>()
        for (index in 1 until sheet.rows.size) {
            val row = sheet.rows[index]
            if ((0..6).all { row.cellAt(it).isBlank }) continue
            val where = "$BODY_SHEET row ${index + 1}"
            val date = row.cellAt(0).asDate("$where Date") ?: throw ImportException("$where: Date is blank")
            fun number(column: Int, name: String) = row.cellAt(column).takeUnless { it.isBlank }?.asDouble("$where $name")
            entries += BodyEntry(
                date = date,
                weightKg = number(1, "Morning Weight (kg)"),
                waistCm = number(2, "Waist (cm)"),
                shouldersCm = number(3, "Shoulders (cm)"),
                chestCm = number(4, "Chest (cm)"),
                armsCm = number(5, "Arms Flexed (cm)"),
                notes = row.cellAt(6).asText(),
            )
        }
        return entries
    }

    // ---- merge ----

    /**
     * Brings a workbook into the app. A logged set beats a blank one on either side, and the file wins a clash of two logged sets.
     * The session being logged on the phone right now only takes logged sets from the file.
     */
    fun merge(app: AppData, imported: ImportedWorkbook): MergeResult {
        val sessions = LinkedHashMap<Int, List<LogRow>>()
        app.rows.groupBy { it.session }.forEach { (session, rows) -> sessions[session] = rows.sortedBy { it.step } }
        var added = 0
        var updated = 0
        var conflicts = 0
        for ((session, fileRows) in imported.rows.groupBy { it.session }) {
            validateFileSession(session, fileRows)
            val mine = sessions[session].orEmpty()
            val sortedFile = fileRows.sortedBy { it.step }
            val mismatch = firstMismatch(mine, sortedFile, openSession = session == app.active)
            when {
                mine.isEmpty() -> {
                    sessions[session] = sortedFile
                    added += sortedFile.count { it.logged }
                }
                mismatch == null -> {
                    val byStep = mine.associateBy { it.step }.toMutableMap()
                    for (row in sortedFile) {
                        val current = byStep[row.step]
                        when {
                            !row.logged && session == app.active -> Unit
                            current == null -> {
                                byStep[row.step] = row
                                if (row.logged) added++
                            }
                            current == row -> Unit
                            !row.logged && (current.logged || session == app.active) -> Unit
                            sameSet(current, row) -> byStep[row.step] = row
                            else -> {
                                if (current.logged) conflicts++
                                if (row.logged) updated++
                                byStep[row.step] = row
                            }
                        }
                    }
                    sessions[session] = byStep.values.sortedBy { it.step }
                }
                mine.none { it.logged } && session != app.active -> {
                    sessions[session] = sortedFile
                    added += sortedFile.count { it.logged }
                }
                sortedFile.none { it.logged } -> Unit
                else -> throw ImportException(
                    "Session $session has different exercises in the file and in the app ($mismatch). Nothing was imported. " +
                        "Finish or end the open session first, or fix the Log sheet.",
                )
            }
        }
        val plan = imported.plan ?: app.plan
        val fileSessions = imported.rows.map { it.session }.toSet()
        for ((session, rows) in sessions) {
            if (imported.plan == null && session !in fileSessions) continue
            if (session == app.active || rows.any { it.logged }) continue
            Journal.strayTypedSet(plan, rows)?.let {
                throw ImportException(
                    "Session $session has ${it.exercise} set ${it.set} with typed values, and the plan has no such set. " +
                        "Nothing was imported. Add the exercise to the Plan sheet" +
                        if (session in fileSessions) " or remove the row from the Log sheet." else ".",
                )
            }
        }
        val loggedSessions = sessions.filterValues { rows -> rows.any { it.logged } }.keys
        val importedDates = imported.body.map { it.date }.toSet()
        val body = (app.body.filter { it.date !in importedDates } + imported.body).sortedBy { it.date }
        val data = app.copy(
            plan = plan,
            rows = sessions.toSortedMap().values.flatten(),
            body = body,
            finished = app.finished + (loggedSessions - setOfNotNull(app.active)),
        )
        return MergeResult(data, added, updated, conflicts)
    }

    private fun validateFileSession(session: Int, rows: List<LogRow>) {
        if (session < 1) throw ImportException("Session $session is not a valid session number")
        val workouts = rows.map { it.workout }.distinct()
        if (workouts.size > 1) {
            throw ImportException("Session $session lists different workouts in the file: ${workouts.joinToString { it.label }}")
        }
        val steps = HashSet<Int>()
        val sets = HashSet<Pair<String, Int>>()
        for (row in rows) {
            if (row.step < 1) throw ImportException("Session $session step ${row.step} is not a positive step")
            if (row.set < 1) throw ImportException("Session $session lists ${row.exercise} set ${row.set}, which is not a positive set")
            if (!steps.add(row.step)) throw ImportException("Session $session lists step ${row.step} twice")
            if (!sets.add(row.exercise to row.set)) throw ImportException("Session $session lists ${row.exercise} set ${row.set} twice")
        }
    }

    private fun identity(row: LogRow) = listOf(row.workout, row.pair, row.exercise, row.set)

    /** The same logged values, whatever the two computed columns hold. */
    private fun sameSet(a: LogRow, b: LogRow) = a.copy(lastTime = null, nextTarget = null) == b.copy(lastTime = null, nextTarget = null)

    private fun firstMismatch(app: List<LogRow>, file: List<LogRow>, openSession: Boolean): String? {
        val workouts = (app + file).map { it.workout }.distinct()
        if (workouts.size > 1) return "app has ${app.firstOrNull()?.workout?.label}, file has ${file.firstOrNull()?.workout?.label}"
        val mine = app.associateBy { it.step }
        val stepOfSet = app.associate { (it.exercise to it.set) to it.step }
        for (theirs in file) {
            val setStep = stepOfSet[theirs.exercise to theirs.set]
            if (setStep != null && setStep != theirs.step) {
                return "${theirs.exercise} set ${theirs.set} is step $setStep in the app and step ${theirs.step} in the file"
            }
            val own = mine[theirs.step]
            if (own == null) {
                if (openSession && theirs.logged) return "${theirs.exercise} set ${theirs.set} is not in the open session"
                continue
            }
            if (identity(own) != identity(theirs)) {
                fun describe(row: LogRow) = "${row.exercise} set ${row.set}"
                return "step ${theirs.step}: app has ${describe(own)}, file has ${describe(theirs)}"
            }
        }
        return null
    }

    // ---- cell reading ----

    private fun normalise(text: String) = text.trim().lowercase().replace(Regex("\\s+"), " ")

    private fun columnName(index: Int) = ('A' + index).toString()

    private fun List<Cell>.cellAt(index: Int): Cell = (getOrNull(index) ?: Cell.BLANK).valueOnly()

    private fun Cell.asText(): String = text ?: number?.let(::formatKg) ?: ""

    private fun Cell.asDouble(where: String): Double {
        val value = number ?: text?.trim()?.toFiniteDoubleOrNull() ?: throw ImportException("$where '${asText()}' is not a number")
        if (!value.isFinite()) throw ImportException("$where '${exactText(this)}' is not a number")
        return value
    }

    private fun Cell.asInt(where: String): Int {
        val value = asDouble(where)
        if (value != floor(value) || value < Int.MIN_VALUE.toDouble() || value > Int.MAX_VALUE.toDouble()) {
            throw ImportException("$where '${exactText(this)}' is not a whole number")
        }
        return value.toInt()
    }

    private fun Cell.asDate(where: String): String? = when {
        isBlank -> null
        number != null -> excelDate(this, number, where)
        else -> text!!.trim().also { if (IsoDate.epochDay(it) == null) throw ImportException("$where '$it' is not a yyyy-MM-dd date") }
    }

    /** Excel's 1900 date system counts 1900-01-01 as 1 and includes a fictitious 1900-02-29 at 60. */
    private fun excelDate(cell: Cell, serial: Double, where: String): String {
        if (!serial.isFinite() || serial < 1.0 || serial >= EXCEL_SERIAL_LIMIT) {
            throw ImportException("$where '${exactText(cell)}' is not a yyyy-MM-dd date")
        }
        val day = floor(serial).toLong()
        if (day == EXCEL_FAKE_LEAP_DAY) throw ImportException("$where '${exactText(cell)}' is not a yyyy-MM-dd date")
        val offset = if (day < EXCEL_FAKE_LEAP_DAY) EXCEL_SERIAL_OF_EPOCH - 1 else EXCEL_SERIAL_OF_EPOCH
        return IsoDate.fromEpochDay(day - offset)
    }

    private fun Cell.asReps(where: String): String? {
        val value = asText().trim()
        if (value.isEmpty()) return null
        if (number != null && number != floor(number)) throw ImportException("$where '$value' is not a whole number")
        return value
    }
}
