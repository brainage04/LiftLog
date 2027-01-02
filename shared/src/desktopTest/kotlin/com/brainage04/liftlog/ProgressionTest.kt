package com.brainage04.liftlog

import com.brainage04.liftlog.domain.Progression
import com.brainage04.liftlog.domain.RepRange
import com.brainage04.liftlog.domain.Reps
import com.brainage04.liftlog.domain.Trends
import com.brainage04.liftlog.model.LogRow
import com.brainage04.liftlog.model.Workout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ProgressionTest {
    private fun row(session: Int, step: Int, set: Int, weight: Double?, reps: String?, exercise: String = "Dumbbell floor press (or bench)", target: String = "8-12") =
        LogRow(session, null, Workout.UPPER_A, step, "A", exercise, set, target, weight, reps)

    @Test
    fun `a previous session earns ADD WEIGHT from its set numbers, not from how many rows it has`() {
        val next = listOf(row(2, 1, 1, null, null), row(2, 3, 2, null, null), row(2, 5, 3, null, null))
        val setOneThreeTimes = listOf(row(1, 1, 1, 20.0, "12"), row(1, 3, 1, 20.0, "12"), row(1, 5, 1, 20.0, "12"))
        assertFalse(Progression.prefill(setOneThreeTimes + next, next.first()).addWeight)
        val setTwoMissing = listOf(row(1, 1, 1, 20.0, "12"), row(1, 3, 3, 20.0, "12"), row(1, 5, 4, 20.0, "12"))
        assertFalse(Progression.prefill(setTwoMissing + next, next.first()).addWeight)
        val allThree = listOf(row(1, 1, 1, 20.0, "12"), row(1, 3, 2, 20.0, "12"), row(1, 5, 3, 20.0, "12"))
        assertTrue(Progression.prefill(allThree + next, next.first()).addWeight)
    }

    @Test
    fun `negatives never count as clean reps`() {
        assertTrue(Reps.isCleanOnly("12"))
        assertFalse(Reps.isCleanOnly("2+4"))
        assertFalse(Reps.isCleanOnly("0+6"))
        assertFalse(Reps.isCleanOnly(null))
        assertEquals(Reps(2, 4), Reps.parse("2+4"))
        assertEquals("2+4", Reps(2, 4).format())
        assertEquals("12", Reps(12, 0).format())
        assertNull(Reps.parse("a+b"))
        assertEquals(RepRange(8, 12), RepRange.parse("8-12"))
    }

    @Test
    fun `only a bare number at the top of the range says ADD WEIGHT`() {
        assertEquals("ADD WEIGHT", Progression.nextTarget(row(1, 1, 1, 20.0, "12")))
        assertEquals("Beat 11 reps", Progression.nextTarget(row(1, 1, 1, 20.0, "11")))
        assertEquals("Build clean reps", Progression.nextTarget(row(1, 1, 1, -20.0, "10+4", "Pull-up (banded)", "5-10")))
        assertEquals("Build clean reps", Progression.nextTarget(row(1, 1, 1, 20.0, "12+2")))
        assertEquals("", Progression.nextTarget(row(1, 1, 1, null, null)))
    }

    @Test
    fun `next target is blank for blank reps and prints a bare number without leading zeros`() {
        assertEquals("", Progression.nextTarget(row(1, 1, 1, 20.0, "")))
        assertEquals("Beat 11 reps", Progression.nextTarget(row(1, 1, 1, 20.0, "011")))
        assertEquals("ADD WEIGHT", Progression.nextTarget(row(1, 1, 1, 20.0, "012")))
        assertEquals("ADD WEIGHT", Progression.nextTarget(row(1, 1, 1, 20.0, "99999999999999999999")))
    }

    @Test
    fun `rep text is digits and a plus only`() {
        assertFalse(Reps.isCleanOnly("١٢"))
        assertNull(Reps.parse("١٢"))
        assertNull(Reps.parse("2+"))
        assertNull(Reps.parse("2+4+1"))
        assertNull(Reps.parse("2+-4"))
        assertEquals(Reps(2, 4), Reps.parse(" 2 + 4 "))
    }

    @Test
    fun `sets without a recorded weight never earn ADD WEIGHT`() {
        val last = listOf(row(1, 1, 1, null, "12"), row(1, 3, 2, null, "12"), row(1, 5, 3, null, "12"))
        val first = row(2, 1, 1, 20.0, "8")
        val later = row(2, 3, 2, null, null)
        val fill = Progression.prefill(last + first + later, later)
        assertFalse(fill.addWeight)
        assertEquals(20.0, fill.weightKg)
    }

    @Test
    fun `session 1 sets the baseline for the next Upper A`() {
        val data = withNewSession(Workout.UPPER_A, 4)
        val rows = data.session(4)
        fun fill(exercise: String, set: Int) = Progression.prefill(data.rows, rows.first { it.exercise == exercise && it.set == set })

        val press = fill("Dumbbell floor press (or bench)", 1)
        assertEquals(24.0, press.weightKg)
        assertEquals(10, press.reps)
        assertFalse(press.addWeight)

        val pullUp = fill("Pull-up (banded)", 1)
        assertEquals(-20.0, pullUp.weightKg)
        assertEquals(3, pullUp.reps)
        assertEquals(2, pullUp.negatives)

        val ohp = fill("Dumbbell overhead press", 1)
        assertEquals(16.0, ohp.weightKg)
        assertEquals(9, ohp.reps)

        val oneArmRow = row(4, 99, 1, null, null, "One-arm dumbbell row", "10-12")
        assertEquals(26.0, Progression.prefill(data.rows + oneArmRow, oneArmRow).weightKg)
    }

    @Test
    fun `a set after the first copies the weight just logged so nothing is swapped`() {
        val base = withNewSession(Workout.UPPER_A, 4)
        val first = base.session(4).first { it.exercise == "Dumbbell floor press (or bench)" && it.set == 1 }
        val logged = base.copy(rows = base.rows.map { if (it == first) it.copy(weight = 22.5, reps = "9") else it })
        val second = logged.session(4).first { it.exercise == "Dumbbell floor press (or bench)" && it.set == 2 }
        assertEquals(22.5, Progression.prefill(logged.rows, second).weightKg)
    }

    @Test
    fun `a later set copies the reps and negatives of the set just logged`() {
        val base = withNewSession(Workout.UPPER_A, 4)
        val pressFirst = base.session(4).first { it.exercise == "Dumbbell floor press (or bench)" && it.set == 1 }
        val pressSecond = base.session(4).first { it.exercise == "Dumbbell floor press (or bench)" && it.set == 2 }
        val afterPress = base.copy(rows = base.rows.map { if (it == pressFirst) it.copy(weight = 22.5, reps = "9") else it })
        val pressFill = Progression.prefill(afterPress.rows, pressSecond)
        assertEquals(22.5, pressFill.weightKg)
        assertEquals(9, pressFill.reps)
        val pullFirst = base.session(4).first { it.exercise == "Pull-up (banded)" && it.set == 1 }
        val pullSecond = base.session(4).first { it.exercise == "Pull-up (banded)" && it.set == 2 }
        val afterPull = base.copy(rows = base.rows.map { if (it == pullFirst) it.copy(weight = -20.0, reps = "4+3") else it })
        val pullFill = Progression.prefill(afterPull.rows, pullSecond)
        assertEquals(-20.0, pullFill.weightKg)
        assertEquals(4, pullFill.reps)
        assertEquals(3, pullFill.negatives)
    }

    @Test
    fun `all sets at the top of the range add 2_5 kg and reset the reps`() {
        val last = listOf(row(1, 1, 1, 20.0, "12"), row(1, 3, 2, 20.0, "12"), row(1, 5, 3, 20.0, "12"))
        val next = row(2, 1, 1, null, null)
        val fill = Progression.prefill(last + next, next)
        assertEquals(22.5, fill.weightKg)
        assertEquals(8, fill.reps)
        assertTrue(fill.addWeight)
        val laterSet = row(2, 3, 2, null, null)
        val afterFirst = last + next.copy(weight = 22.5, reps = "8") + laterSet
        assertTrue(Progression.prefill(afterFirst, laterSet).addWeight)
        assertEquals(22.5, Progression.prefill(afterFirst, laterSet).weightKg)
    }

    @Test
    fun `one short set or a skipped set blocks the increase`() {
        val shortSet = listOf(row(1, 1, 1, 20.0, "12"), row(1, 3, 2, 20.0, "11"), row(1, 5, 3, 20.0, "12"))
        val skipped = listOf(row(1, 1, 1, 20.0, "12"), row(1, 3, 2, 20.0, "12"), row(1, 5, 3, null, null))
        val mixed = listOf(row(1, 1, 1, 20.0, "12"), row(1, 3, 2, 20.0, "12"), row(1, 5, 3, 20.0, "12+1"))
        for (last in listOf(shortSet, skipped, mixed)) {
            val next = row(2, 1, 1, null, null)
            val fill = Progression.prefill(last + next, next)
            assertFalse(fill.addWeight)
            assertEquals(20.0, fill.weightKg)
        }
    }

    @Test
    fun `a banded lift at the top of its range drops the band`() {
        val pull = "Pull-up (banded)"
        val last = (1..3).map { row(1, it * 2, it, -20.0, "10", pull, "5-10") }
        val next = row(2, 2, 1, null, null, pull, "5-10")
        val fill = Progression.prefill(last + next, next)
        assertEquals(0.0, fill.weightKg)
        assertTrue(fill.addWeight)
    }

    @Test
    fun `an exercise with no history starts at the bar or the band`() {
        val barbell = row(2, 1, 1, null, null, "Barbell row", "8-12")
        assertEquals(20.0, Progression.prefill(listOf(barbell), barbell).weightKg)
        val band = row(2, 1, 1, null, null, "Chin-up (banded)", "5-10")
        assertEquals(-20.0, Progression.prefill(listOf(band), band).weightKg)
        val dumbbell = row(2, 1, 1, null, null, "Dumbbell lateral raise", "12-20")
        assertEquals(0.0, Progression.prefill(listOf(dumbbell), dumbbell).weightKg)
        assertEquals(12, Progression.prefill(listOf(dumbbell), dumbbell).reps)
    }

    @Test
    fun `estimated 1RM and volume ignore band and negative work`() {
        assertEquals(100 * (1 + 5 / 30.0), Progression.estimatedOneRepMax(100.0, 5))
        assertEquals(100.0, Progression.estimatedOneRepMax(100.0, 1))
        assertNull(Progression.estimatedOneRepMax(-20.0, 5))
        assertNull(Progression.estimatedOneRepMax(0.0, 0))
        assertEquals(0.0, Progression.volume(row(1, 1, 1, -20.0, "2+4")))
        assertEquals(200.0, Progression.volume(row(1, 1, 1, 20.0, "10")))
        assertEquals(40.0, Progression.volume(row(1, 1, 1, 20.0, "2+4")))
    }

    @Test
    fun `lift trend has one point per session with the best set`() {
        val points = Trends.forLift(SampleLog.sessionOne, "Dumbbell floor press (or bench)")
        assertEquals(1, points.size)
        val point = points.single()
        assertNotNull(point.bestOneRepMax)
        assertEquals("24 kg × 10", point.topSet)
        assertEquals(18.0 * 12 + 24.0 * 10 + 24.0 * 9, point.volumeKg)
    }

    @Test
    fun `a lift without a 1RM still picks its best rep set`() {
        val rows = listOf(
            row(1, 1, 1, 0.0, "8", "Feet-elevated push-up", "8-15"),
            row(1, 3, 2, 0.0, "15", "Feet-elevated push-up", "8-15"),
            row(1, 5, 3, 0.0, "12", "Feet-elevated push-up", "8-15"),
        ).reversed()
        val point = Trends.forLift(rows, "Feet-elevated push-up").single()
        assertNull(point.bestOneRepMax)
        assertEquals("0 kg × 15", point.topSet)
        assertEquals(0.0, point.volumeKg)
    }
}
