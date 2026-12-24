package com.brainage04.liftlog

import com.brainage04.liftlog.app.LiftStore
import com.brainage04.liftlog.app.Tab
import com.brainage04.liftlog.data.DefaultData
import com.brainage04.liftlog.domain.Journal
import com.brainage04.liftlog.model.Workout
import com.brainage04.liftlog.platform.PickedFile
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

class ControllerTest {
    @Test
    fun `starting a workout focuses step 1 with the prefilled weight`() {
        val f = ControllerFixture()
        f.app.startWorkout()
        assertEquals(2, f.app.data.active)
        assertEquals(1, f.app.focusStep)
        assertEquals("Barbell bench press (or floor press)", f.app.focusRow?.exercise)
        assertEquals(20.0, f.app.draft.weightKg)
    }

    @Test
    fun `logging both exercises of a pair flips focus and starts a 60 second rest`() {
        val f = ControllerFixture()
        f.app.startWorkout()
        f.app.logSet()
        assertEquals(2, f.app.focusStep)
        assertNull(f.app.rest)
        f.app.logSet()
        assertEquals(3, f.app.focusStep)
        val rest = assertNotNull(f.app.rest)
        assertEquals(60_000L, rest.totalMs)
        f.clock.nowMs += 30_000
        f.app.tick()
        assertEquals(0, f.alerter.count)
        f.app.extendRest()
        f.clock.nowMs += 44_000
        f.app.tick()
        assertEquals(0, f.alerter.count)
        f.clock.nowMs += 1_000
        f.app.tick()
        assertEquals(1, f.alerter.count)
        f.app.tick()
        assertEquals(1, f.alerter.count)
        f.app.skipRest()
        assertNull(f.app.rest)
    }

    @Test
    fun `steppers move the weight by 2_5 and 1 kg and the reps by 1`() {
        val f = ControllerFixture()
        f.app.startWorkout()
        f.app.adjustWeight(2.5)
        f.app.adjustWeight(2.5)
        f.app.adjustWeight(-1.0)
        f.app.adjustReps(2)
        f.app.adjustReps(-1)
        assertEquals(24.0, f.app.draft.weightKg)
        assertEquals(7, f.app.draft.reps)
        f.app.logSet()
        assertEquals(24.0, f.app.data.session(2).first().weight)
        assertEquals("7", f.app.data.session(2).first().reps)
    }

    @Test
    fun `a banded set logs clean reps and negatives as one value`() {
        val f = ControllerFixture(Journal.start(withNewSession(Workout.UPPER_A, 4)))
        f.app.focus(2)
        assertEquals("Pull-up (banded)", f.app.focusRow?.exercise)
        assertEquals(-20.0, f.app.draft.weightKg)
        assertEquals(3, f.app.draft.reps)
        assertEquals(2, f.app.draft.negatives)
        f.app.adjustReps(1)
        f.app.logSet()
        assertEquals("4+2", f.app.data.session(4).first { it.step == 2 }.reps)
    }

    @Test
    fun `finish after Pair A ends the workout when the sixth set is logged`() {
        val f = ControllerFixture()
        f.app.startWorkout()
        f.app.toggleFinishAfterPairA()
        assertTrue(f.app.finishAfterPairA)
        repeat(5) { f.app.logSet() }
        assertNotNull(f.app.data.active)
        f.app.logSet()
        assertNull(f.app.data.active)
        assertEquals(2, f.app.summary?.session)
        assertEquals(6, f.app.summary?.setsLogged)
        assertEquals(18, f.app.summary?.setsPlanned)
        assertEquals("Lower", f.app.summary?.nextLabel)
        assertTrue(2 in f.app.data.finished)
        assertFalse(f.app.finishAfterPairA)
        assertNull(f.app.rest)
    }

    @Test
    fun `tapping finish after Pair A once Pair A is done finishes at once`() {
        val f = ControllerFixture()
        f.app.startWorkout()
        repeat(6) { f.app.logSet() }
        assertNotNull(f.app.data.active)
        f.app.toggleFinishAfterPairA()
        assertNull(f.app.data.active)
        assertEquals(Workout.LOWER, Journal.upNext(f.app.data).workout)
    }

    @Test
    fun `a first launch has an empty log and opens session 1, Upper A`() = runTest {
        val first = LiftStore(MemoryStore()).load()
        assertTrue(first.rows.isEmpty())
        val f = ControllerFixture(first)
        f.app.startWorkout()
        assertEquals(1, f.app.data.active)
        assertEquals("Dumbbell floor press (or bench)", f.app.focusRow?.exercise)
        assertEquals(0.0, f.app.draft.weightKg)
    }

    @Test
    fun `every logged set is saved`() = runTest {
        val f = ControllerFixture()
        f.app.startWorkout()
        f.app.logSet()
        val saved = LiftStore(f.file).load()
        assertEquals(1, saved.session(2).count { it.logged })
        assertEquals(2, saved.active)
    }

    @Test
    fun `a saved session in progress resumes on its first unlogged set`() = runTest {
        val first = ControllerFixture()
        first.app.startWorkout()
        first.app.logSet()
        first.app.logSet()
        val resumed = ControllerFixture(LiftStore(first.file).load())
        assertEquals(3, resumed.app.focusStep)
    }

    @Test
    fun `importing a file merges its sets and reports what changed`() = runTest {
        val f = ControllerFixture()
        f.files.picked = PickedFile("lifting-log.xlsx", fixtureBytes())
        f.app.importWorkbook()
        assertEquals("Imported lifting-log.xlsx: 0 new and 0 changed sets", f.app.status)
        f.files.picked = PickedFile("broken.xlsx", byteArrayOf(1, 2, 3))
        f.app.importWorkbook()
        assertTrue(f.app.status.orEmpty().startsWith("Import failed: Not an .xlsx file"))
    }

    @Test
    fun `export hands the platform a workbook that imports back`() = runTest {
        val f = ControllerFixture()
        f.app.exportWorkbook()
        val (name, bytes) = assertNotNull(f.files.saved)
        assertEquals("lifting-log.xlsx", name)
        assertTrue(bytes.size > 1000)
        assertEquals("Exported 9 logged sets to memory/lifting-log.xlsx", f.app.status)
    }

    @Test
    fun `tabs switch without touching the workout`() {
        val f = ControllerFixture()
        f.app.startWorkout()
        f.app.tab = Tab.Body
        assertEquals(1, f.app.focusStep)
        assertEquals(DefaultData.plan.exercises.size, f.app.data.plan.exercises.size)
    }
}
