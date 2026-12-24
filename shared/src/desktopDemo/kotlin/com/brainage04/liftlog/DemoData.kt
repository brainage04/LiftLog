package com.brainage04.liftlog

import com.brainage04.liftlog.app.DATA_FILE
import com.brainage04.liftlog.app.LiftStore
import com.brainage04.liftlog.domain.Journal
import com.brainage04.liftlog.model.AppData
import com.brainage04.liftlog.model.BodyEntry
import com.brainage04.liftlog.model.Workout
import com.brainage04.liftlog.platform.fileTextStore
import kotlinx.coroutines.runBlocking

/** Sessions 2 to 4 for screenshots: every Upper A set at the top of its range, so the next Upper B shows ADD WEIGHT on the bench press. */
fun demoData(): AppData {
    // weight and reps per set, by exercise name
    val sets = mapOf(
        "Barbell bench press (or floor press)" to (20.0 to listOf("10", "10", "10")),
        "One-arm dumbbell row" to (25.0 to listOf("11", "11", "10")),
        "Feet-elevated push-up" to (0.0 to listOf("12", "11", "10")),
        "Chin-up (banded)" to (-20.0 to listOf("4+3", "3+3", "3+2")),
        "Dumbbell hammer curl" to (10.0 to listOf("15", "14", "12")),
        "Barbell skull crusher" to (20.0 to listOf("12", "11", "10")),
        "Barbell Romanian deadlift" to (60.0 to listOf("10", "10", "9")),
        "Dumbbell Bulgarian split squat" to (14.0 to listOf("10", "10", "9")),
        "Dumbbell calf raise" to (14.0 to listOf("16", "15", "14")),
        "Hanging knee raise" to (0.0 to listOf("12", "12", "10")),
        "Leg curl" to (40.0 to listOf("12", "12")),
        "Leg extension" to (45.0 to listOf("14", "13")),
        "Dumbbell floor press (or bench)" to (20.0 to listOf("12", "12", "12")),
        "Pull-up (banded)" to (-20.0 to listOf("3+4", "2+4", "2+3")),
        "Dumbbell overhead press" to (14.0 to listOf("10", "9", "8")),
        "Barbell row" to (30.0 to listOf("10", "10", "9")),
        "Dumbbell lateral raise" to (6.0 to listOf("15", "14", "14")),
        "Barbell curl" to (20.0 to listOf("12", "12", "10")),
    )
    val base = SampleLog.initial()
    val rows = listOf(Triple(2, Workout.UPPER_B, "2026-12-22"), Triple(3, Workout.LOWER, "2026-12-24"), Triple(4, Workout.UPPER_A, "2026-12-26"))
        .flatMap { (session, workout, date) ->
            Journal.buildSession(base.plan, workout, session).map { row ->
                val (weight, reps) = sets.getValue(row.exercise)
                row.copy(date = date, weight = weight, reps = reps[row.set - 1])
            }
        }
    val body = listOf(
        BodyEntry("2026-12-07", 78.4, 86.5, 117.5, 100.0, 35.5),
        BodyEntry("2026-12-14", 77.9, 86.0, 118.0, 100.5, 36.0),
    )
    return base.copy(rows = base.rows + rows, finished = setOf(1, 2, 3, 4), body = body)
}

/** Writes the demo data file into the given directory, for scripts/capture-apksim.sh to mount into the app. */
fun main(args: Array<String>) {
    val out = requireNotNull(args.singleOrNull()) { "usage: ./gradlew :shared:writeDemoData -Pliftlog.demoOut=DIR" }
    runBlocking { LiftStore(fileTextStore(out, DATA_FILE)).save(demoData()) }
}
