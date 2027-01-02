package com.brainage04.liftlog

import com.brainage04.liftlog.data.DefaultData
import com.brainage04.liftlog.domain.ADD_WEIGHT_STEP_KG
import com.brainage04.liftlog.domain.Journal
import com.brainage04.liftlog.model.ExerciseKind
import com.brainage04.liftlog.model.Workout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class JournalTest {
    private val plan = DefaultData.plan

    @Test
    fun `every default pair avoids two different dumbbell weights`() {
        for (workout in Workout.entries) {
            val exercises = plan.forWorkout(workout)
            for (pair in exercises.map { it.pair }.distinct()) {
                val kinds = exercises.filter { it.pair == pair }.map { ExerciseKind.infer(it.name) }
                assertEquals(2, kinds.size, "$workout pair $pair")
                assertTrue(kinds.count { it == ExerciseKind.DUMBBELL } <= 1, "$workout pair $pair pairs two dumbbell lifts")
            }
        }
    }

    @Test
    fun `sessions have 18 18 and 16 sets and keep upper and lower apart`() {
        assertEquals(18, Journal.buildSession(plan, Workout.UPPER_A, 2).size)
        assertEquals(18, Journal.buildSession(plan, Workout.UPPER_B, 3).size)
        assertEquals(16, Journal.buildSession(plan, Workout.LOWER, 4).size)
        val lower = plan.forWorkout(Workout.LOWER).map { it.name }
        assertTrue(plan.forWorkout(Workout.UPPER_A).none { it.name in lower })
    }

    @Test
    fun `steps interleave the two exercises of a pair set by set`() {
        val rows = Journal.buildSession(plan, Workout.UPPER_A, 2)
        assertEquals((1..18).toList(), rows.map { it.step })
        val firstPair = rows.take(6)
        assertEquals(listOf("A"), firstPair.map { it.pair }.distinct())
        assertEquals(
            listOf(
                "Dumbbell floor press (or bench)" to 1, "Pull-up (banded)" to 1,
                "Dumbbell floor press (or bench)" to 2, "Pull-up (banded)" to 2,
                "Dumbbell floor press (or bench)" to 3, "Pull-up (banded)" to 3,
            ),
            firstPair.map { it.exercise to it.set },
        )
        assertEquals(listOf("B", "B", "B", "B", "B", "B", "C", "C", "C", "C", "C", "C"), rows.drop(6).map { it.pair })
    }

    @Test
    fun `a pair with two sets stops after two rounds`() {
        val rows = Journal.buildSession(plan, Workout.LOWER, 4)
        val pairC = rows.filter { it.pair == "C" }
        assertEquals(4, pairC.size)
        assertEquals(listOf(1, 1, 2, 2), pairC.map { it.set })
        assertEquals((13..16).toList(), pairC.map { it.step })
    }

    @Test
    fun `logging the first exercise flips focus and logging the second starts the rest`() {
        var data = Journal.start(withNewSession(Workout.UPPER_B, 2))
        assertEquals(2, data.active)
        val first = Journal.log(data, 1, 40.0, "8", "", "2026-12-23")
        assertNull(first.restSeconds)
        assertEquals(2, first.nextStep)
        data = first.data
        val second = Journal.log(data, 2, 25.0, "12", "", "2026-12-23")
        assertEquals(60, second.restSeconds)
        assertEquals(3, second.nextStep)
        assertEquals("2026-12-23", second.data.session(2)[1].date)
    }

    @Test
    fun `a round that only one exercise of the pair reaches starts its rest after that exercise`() {
        val uneven = DefaultData.plan.copy(exercises = DefaultData.plan.exercises.map { if (it.name == "Leg extension") it.copy(sets = 1) else it })
        var data = Journal.start(withNewSession(Workout.LOWER, 4, SampleLog.initial().copy(plan = uneven)))
        val pairC = data.session(4).filter { it.pair == "C" }
        assertEquals(listOf("Leg curl", "Leg extension", "Leg curl"), pairC.map { it.exercise })
        data = Journal.log(data, pairC[0].step, 40.0, "12", "", "2026-12-23").data
        val secondSet = Journal.log(data, pairC[1].step, 40.0, "12", "", "2026-12-23")
        assertEquals(60, secondSet.restSeconds)
        assertEquals(60, Journal.log(secondSet.data, pairC[2].step, 40.0, "12", "", "2026-12-23").restSeconds)
    }

    @Test
    fun `squat and deadlift pairs rest 105 seconds and the rest of the workout 60`() {
        val data = Journal.start(withNewSession(Workout.LOWER, 4))
        val afterFirst = Journal.log(data, 1, 60.0, "8", "", "2026-12-23")
        assertNull(afterFirst.restSeconds)
        assertEquals(105, Journal.log(afterFirst.data, 2, 12.0, "10", "", "2026-12-23").restSeconds)
        assertTrue(Journal.isHeavy("Back squat"))
        assertTrue(Journal.isHeavy("Barbell Romanian deadlift"))
        assertFalse(Journal.isHeavy("Barbell row"))
        val late = Journal.log(Journal.log(data, 7, 10.0, "12", "", "2026-12-23").data, 8, 0.0, "10", "", "2026-12-23")
        assertEquals(60, late.restSeconds)
    }

    @Test
    fun `fixing an already logged set does not start another rest`() {
        var data = Journal.start(withNewSession(Workout.UPPER_B, 2))
        data = Journal.log(data, 1, 40.0, "8", "", "2026-12-23").data
        data = Journal.log(data, 2, 25.0, "12", "", "2026-12-23").data
        val fix = Journal.log(data, 2, 25.0, "11", "", "2026-12-23")
        assertNull(fix.restSeconds)
        assertEquals("11", fix.data.session(2)[1].reps)
    }

    @Test
    fun `a round only rests once every exercise in it is logged even out of order`() {
        val data = Journal.start(withNewSession(Workout.UPPER_B, 2))
        val secondFirst = Journal.log(data, 2, 25.0, "12", "", "2026-12-23")
        assertNull(secondFirst.restSeconds)
        val editedSecond = Journal.log(secondFirst.data, 2, 26.0, "13", "", "2026-12-23")
        assertNull(editedSecond.restSeconds)
        val first = Journal.log(editedSecond.data, 1, 40.0, "8", "", "2026-12-23")
        assertEquals(60, first.restSeconds)
        val fixedSecond = Journal.log(first.data, 2, 26.0, "12", "", "2026-12-23")
        assertNull(fixedSecond.restSeconds)
        val fixedFirst = Journal.log(first.data, 1, 41.0, "8", "", "2026-12-23")
        assertNull(fixedFirst.restSeconds)
    }

    @Test
    fun `starting an unlogged session rebuilds plan order and targets and keeps typed values`() {
        val base = SampleLog.initial()
        val planned = Journal.buildSession(base.plan, Workout.UPPER_B, 2)
        val first = planned.first()
        val reordered = planned.reversed().mapIndexed { index, row ->
            val typed = row.exercise == first.exercise && row.set == first.set
            row.copy(step = index + 1, weight = if (typed) 42.0 else null, notes = if (typed) "keep" else "")
        }
        val changedPlan = base.plan.copy(exercises = base.plan.exercises.map {
            if (it.workout == Workout.UPPER_B && it.name == first.exercise) it.copy(repRange = "5-8") else it
        })
        val started = Journal.start(base.copy(plan = changedPlan, rows = base.rows + reordered))
        val rebuilt = started.session(2)
        assertEquals(planned.map { it.step to (it.exercise to it.set) }, rebuilt.map { it.step to (it.exercise to it.set) })
        val kept = rebuilt.first { it.exercise == first.exercise && it.set == first.set }
        assertEquals("5-8", kept.target)
        assertEquals(42.0, kept.weight)
        assertEquals("keep", kept.notes)
    }

    @Test
    fun `an empty pair is not complete`() {
        assertFalse(Journal.pairComplete(emptyList(), "A"))
    }

    @Test
    fun `after the last set nothing is left to focus`() {
        var data = Journal.start(withNewSession(Workout.UPPER_B, 2))
        var next: Int? = 1
        while (next != null) {
            val outcome = Journal.log(data, next, 10.0, "10", "", "2026-12-23")
            data = outcome.data
            next = outcome.nextStep
        }
        assertEquals(18, Journal.loggedCount(data.session(2)))
    }

    @Test
    fun `the queue starts at session 2 Upper B and rolls through Lower to Upper A`() {
        var data = SampleLog.initial()
        assertEquals(2 to Workout.UPPER_B, Journal.upNext(data).let { it.session to it.workout })
        val order = ArrayList<Workout>()
        repeat(4) { i ->
            data = Journal.start(data)
            val next = Journal.upNext(data)
            order += next.workout
            data = Journal.log(data, 1, 10.0, "10", "", "2026-12-2${i + 3}").data
            data = Journal.finish(data)
        }
        assertEquals(listOf(Workout.UPPER_B, Workout.LOWER, Workout.UPPER_A, Workout.UPPER_B), order)
        assertEquals(setOf(1, 2, 3, 4, 5), data.finished)
    }

    @Test
    fun `finishing after Pair A counts the session and the unlogged rows stay blank`() {
        var data = Journal.start(SampleLog.initial())
        for (step in 1..6) data = Journal.log(data, step, 10.0, "8", "", "2026-12-23").data
        assertTrue(Journal.pairComplete(data.session(2), "A"))
        assertFalse(Journal.pairComplete(data.session(2), "B"))
        data = Journal.finish(data)
        assertEquals(Workout.LOWER, Journal.upNext(data).workout)
        assertEquals(12, data.session(2).count { !it.logged })
        assertNull(data.active)
    }

    @Test
    fun `finishing a session with no logged set leaves the queue where it was`() {
        val started = Journal.start(SampleLog.initial())
        val finished = Journal.finish(started)
        assertEquals(Workout.UPPER_B, Journal.upNext(finished).workout)
        assertEquals(2, Journal.upNext(finished).session)
        assertTrue(finished.session(2).isEmpty())
    }

    @Test
    fun `step size for adding weight is the smallest barbell jump`() {
        assertEquals(com.brainage04.liftlog.domain.Plates.smallestJumpKg, ADD_WEIGHT_STEP_KG)
    }
}
