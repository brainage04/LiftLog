package com.brainage04.liftlog

import com.brainage04.liftlog.domain.Journal
import com.brainage04.liftlog.domain.SessionException
import com.brainage04.liftlog.model.KeptCell
import com.brainage04.liftlog.xlsx.ImportException
import com.brainage04.liftlog.xlsx.ImportedWorkbook
import com.brainage04.liftlog.xlsx.LiftWorkbook
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class KeptCellsTest {
    private val hand = KeptCell("my own target")

    @Test
    fun `logging a set again drops a kept Next Target and keeps a kept Last Time`() {
        val started = Journal.start(SampleLog.initial())
        val keeping = started.copy(rows = started.rows.map { if (it.session == 2 && it.step == 1) it.copy(lastTime = hand, nextTarget = hand) else it })
        val logged = Journal.log(keeping, 1, 40.0, "8", "", "2026-12-23").data.session(2).first()
        assertNull(logged.nextTarget)
        assertEquals(hand, logged.lastTime)
    }

    @Test
    fun `starting a trimmed session keeps the kept cells of the sets the plan has`() {
        val app = SampleLog.initial()
        val planned = Journal.buildSession(app.plan, com.brainage04.liftlog.model.Workout.UPPER_B, 2)
        val trimmed = planned.take(1).map { it.copy(lastTime = hand, nextTarget = hand) }
        val started = Journal.start(LiftWorkbook.merge(app, ImportedWorkbook(null, trimmed, emptyList())).data)
        assertEquals(planned.size, started.session(2).size)
        assertEquals(hand, started.session(2).first().lastTime)
        assertEquals(hand, started.session(2).first().nextTarget)
    }

    @Test
    fun `an import with a typed value on a set the plan lacks is refused, and the corrected file imports and starts`() {
        val app = SampleLog.initial()
        val planned = Journal.buildSession(app.plan, com.brainage04.liftlog.model.Workout.UPPER_B, 2)
        val extra = planned.last().copy(pair = "D", exercise = "Face pull", set = 1, step = planned.size + 1, weight = 10.0)
        val error = assertFailsWith<ImportException> { LiftWorkbook.merge(app, ImportedWorkbook(null, planned + extra, emptyList())) }
        assertTrue("Nothing was imported" in error.message!!, error.message)
        val corrected = LiftWorkbook.merge(app, ImportedWorkbook(null, planned, emptyList())).data
        assertEquals(planned.size, Journal.start(corrected).session(2).size)
    }

    @Test
    fun `an import whose plan drops an exercise with typed values in a session only the app has is refused`() {
        val initial = SampleLog.initial()
        val planned = Journal.buildSession(initial.plan, com.brainage04.liftlog.model.Workout.UPPER_B, 2)
        val extra = planned.last().copy(pair = "D", exercise = "Face pull", set = 1, step = planned.size + 1, weight = 10.0)
        val app = initial.copy(rows = initial.rows + planned + extra)
        val error = assertFailsWith<ImportException> { LiftWorkbook.merge(app, ImportedWorkbook(initial.plan, emptyList(), emptyList())) }
        assertTrue("Face pull" in error.message!!, error.message)
        assertEquals(app.rows.size, LiftWorkbook.merge(app, ImportedWorkbook(null, emptyList(), emptyList())).data.rows.size)
    }

    @Test
    fun `starting a session with a typed value on a set the plan lacks is refused and nothing is deleted`() {
        val app = SampleLog.initial()
        val planned = Journal.buildSession(app.plan, com.brainage04.liftlog.model.Workout.UPPER_B, 2)
        val extra = planned.last().copy(pair = "D", exercise = "Face pull", set = 1, step = planned.size + 1, weight = 10.0)
        val merged = app.copy(rows = app.rows + planned + extra)
        assertFailsWith<SessionException> { Journal.start(merged) }
        val f = ControllerFixture(merged)
        f.app.startWorkout()
        assertNull(f.app.data.active)
        assertTrue("Face pull" in f.app.status!!, f.app.status)
        assertEquals(merged.session(2), f.app.data.session(2))
    }

    @Test
    fun `a file whose set only differs in a kept cell is neither an update nor a conflict`() {
        var app = Journal.start(SampleLog.initial())
        app = Journal.log(app, 1, 40.0, "8", "", "2026-12-23").data
        val logged = app.session(2).first()
        val file = ImportedWorkbook(null, listOf(logged.copy(nextTarget = hand)), emptyList())
        val merged = LiftWorkbook.merge(app, file)
        assertEquals(0, merged.conflicts)
        assertEquals(0, merged.updated)
        assertNotNull(merged.data.session(2).first().nextTarget)
    }
}
