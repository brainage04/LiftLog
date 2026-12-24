package com.brainage04.liftlog

import com.brainage04.liftlog.domain.Journal
import com.brainage04.liftlog.domain.Plates
import com.brainage04.liftlog.domain.Progression
import com.brainage04.liftlog.model.Workout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DemoDataTest {
    @Test
    fun `the demo history puts ADD WEIGHT and a plate loadout on the next bench press`() {
        val data = demoData()
        val next = Journal.upNext(data)
        assertEquals(5 to Workout.UPPER_B, next.session to next.workout)
        val started = Journal.start(data)
        val bench = started.session(5).first()
        val fill = Progression.prefill(started.rows, bench)
        assertEquals(22.5, fill.weightKg)
        assertTrue(fill.addWeight)
        assertEquals("1.25", Plates.describe(fill.weightKg))
        val chinUp = started.session(5).first { it.exercise == "Chin-up (banded)" }
        val chinFill = Progression.prefill(started.rows, chinUp)
        assertEquals(-20.0, chinFill.weightKg)
        assertEquals(4, chinFill.reps)
        assertEquals(3, chinFill.negatives)
        assertFalse(chinFill.addWeight)
    }
}
