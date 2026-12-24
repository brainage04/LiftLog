package com.brainage04.liftlog

import com.brainage04.liftlog.data.DefaultData
import com.brainage04.liftlog.model.AppData
import com.brainage04.liftlog.model.LogRow
import com.brainage04.liftlog.model.Workout

/** A log with one session, for the tests and the demo data. */
object SampleLog {
    private const val SESSION_ONE_DATE = "2026-12-20"

    private fun s1(step: Int, pair: String, name: String, set: Int, target: String, weight: Double?, reps: String?, notes: String = "", date: String? = null) =
        LogRow(1, date, Workout.UPPER_A, step, pair, name, set, target, weight, reps, notes)

    private const val FLOOR_PRESS = "Dumbbell floor press (or bench)"
    private const val PULL_UP = "Pull-up (banded)"
    private const val OHP = "Dumbbell overhead press"
    private const val ONE_ARM_ROW = "One-arm dumbbell row"
    private const val LATERAL_RAISE = "Dumbbell lateral raise"
    private const val DB_CURL = "Dumbbell curl"

    /** An invented session 1, the same as in the test file lifting-log.xlsx: 9 sets logged, the other 9 left blank. */
    val sessionOne = listOf(
        s1(1, "A", FLOOR_PRESS, 1, "8-12", 18.0, "12", "Warm-up set", SESSION_ONE_DATE),
        s1(2, "A", PULL_UP, 1, "5-10", -20.0, "3+2", "3 clean + 2 negatives", SESSION_ONE_DATE),
        s1(3, "A", FLOOR_PRESS, 2, "8-12", 24.0, "10", "Working weight", SESSION_ONE_DATE),
        s1(4, "A", PULL_UP, 2, "5-10", 0.0, "0+5", "Without the band", SESSION_ONE_DATE),
        s1(5, "A", FLOOR_PRESS, 3, "8-12", 24.0, "9", "Last set", SESSION_ONE_DATE),
        s1(6, "A", PULL_UP, 3, "5-10", 0.0, "0+3", "Pair A done", SESSION_ONE_DATE),
        s1(7, "B", OHP, 1, "8-12", 12.0, "12"),
        s1(8, "B", ONE_ARM_ROW, 1, "10-12", 26.0, "12"),
        s1(9, "B", OHP, 2, "8-12", 16.0, "9"),
        s1(10, "B", ONE_ARM_ROW, 2, "10-12", null, null),
        s1(11, "B", OHP, 3, "8-12", null, null),
        s1(12, "B", ONE_ARM_ROW, 3, "10-12", null, null),
        s1(13, "C", LATERAL_RAISE, 1, "12-20", null, null),
        s1(14, "C", DB_CURL, 1, "10-15", null, null),
        s1(15, "C", LATERAL_RAISE, 2, "12-20", null, null),
        s1(16, "C", DB_CURL, 2, "10-15", null, null),
        s1(17, "C", LATERAL_RAISE, 3, "12-20", null, null),
        s1(18, "C", DB_CURL, 3, "10-15", null, null),
    )

    fun initial() = AppData(plan = DefaultData.plan, rows = sessionOne, finished = setOf(1))
}
