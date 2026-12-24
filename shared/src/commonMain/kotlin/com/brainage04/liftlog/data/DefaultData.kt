package com.brainage04.liftlog.data

import com.brainage04.liftlog.model.AppData
import com.brainage04.liftlog.model.InfoLine
import com.brainage04.liftlog.model.Plan
import com.brainage04.liftlog.model.PlanExercise
import com.brainage04.liftlog.model.Workout

/**
 * The built-in program: 3 pairs per workout, every pair a zero-plate-swap superset. One pair of adjustable dumbbells,
 * one barbell and the pull-up bar with a 20 kg band means no pair holds two different dumbbell weights.
 *
 * This differs from the Plan sheet of the spreadsheet that the app replaced. That sheet pairs the dumbbell overhead press with
 * the one-arm dumbbell row, which needs a plate swap in the middle of a pair. Importing a spreadsheet replaces this plan with
 * the file's Plan sheet.
 */
object DefaultData {
    private fun ex(workout: Workout, pair: String, number: Int, name: String, muscle: String, sets: Int, reps: String, note: String) =
        PlanExercise(workout, pair, number, name, muscle, sets, reps, note)

    private val upperA = listOf(
        ex(Workout.UPPER_A, "A", 1, "Dumbbell floor press (or bench)", "Chest / Triceps", 3, "8-12", "Fixed dumbbell weight across all 3 sets"),
        ex(Workout.UPPER_A, "A", 2, "Pull-up (banded)", "Lats / Upper Back", 3, "5-10", "Keep the -20 kg band on all 3 sets until 3x8 clean reps"),
        ex(Workout.UPPER_A, "B", 1, "Dumbbell overhead press", "Front/Side Delts", 3, "8-12", "Fixed dumbbell weight across all 3 sets"),
        ex(Workout.UPPER_A, "B", 2, "Barbell row", "Upper/Mid Back", 3, "8-12", "Load the bar once for all 3 sets"),
        ex(Workout.UPPER_A, "C", 1, "Dumbbell lateral raise", "Side Delts (V-taper)", 3, "12-20", "Light dumbbells"),
        ex(Workout.UPPER_A, "C", 2, "Barbell curl", "Biceps", 3, "10-15", "Strict form, light bar"),
    )

    private val upperB = listOf(
        ex(Workout.UPPER_B, "A", 1, "Barbell bench press (or floor press)", "Chest / Triceps", 3, "6-10", "Load the bar once for all 3 sets"),
        ex(Workout.UPPER_B, "A", 2, "One-arm dumbbell row", "Lats / Mid-Back", 3, "10-12", "Reps per arm, one dumbbell weight"),
        ex(Workout.UPPER_B, "B", 1, "Feet-elevated push-up", "Upper Chest", 3, "8-15", "Zero plate setup"),
        ex(Workout.UPPER_B, "B", 2, "Chin-up (banded)", "Lats / Biceps", 3, "5-10", "Supinated grip, -20 kg band on all 3 sets"),
        ex(Workout.UPPER_B, "C", 1, "Dumbbell hammer curl", "Brachialis / Forearms", 3, "10-15", "Fixed dumbbell weight across all 3 sets"),
        ex(Workout.UPPER_B, "C", 2, "Barbell skull crusher", "Triceps (long head)", 3, "10-15", "Light bar"),
    )

    private val lower = listOf(
        ex(Workout.LOWER, "A", 1, "Barbell Romanian deadlift", "Hamstrings / Glutes", 3, "8-12", "Load the bar once for all 3 sets"),
        ex(Workout.LOWER, "A", 2, "Dumbbell Bulgarian split squat", "Quads / Glutes", 3, "8-12", "Reps per leg, one dumbbell weight"),
        ex(Workout.LOWER, "B", 1, "Dumbbell calf raise", "Calves", 3, "12-20", "Pause 1s at bottom and top"),
        ex(Workout.LOWER, "B", 2, "Hanging knee raise", "Abs / Hip Flexors", 3, "10-15", "Controlled, no swing"),
        ex(Workout.LOWER, "C", 1, "Leg curl", "Hamstrings", 2, "10-15", "Machine"),
        ex(Workout.LOWER, "C", 2, "Leg extension", "Quads", 2, "12-15", "Machine"),
    )

    val plan = Plan(
        title = "30-MIN ZERO-PLATE-SWAP PLAN: 3 PAIRS PER SESSION",
        info = listOf(
            InfoLine("Schedule", "Rolling queue: Upper A -> Upper B -> Lower -> repeat. Target 3-4 days/week. Missed days never break the queue."),
            InfoLine("Time & Volume", "18 sets Upper / 16 sets Lower (3 pairs, ~25-30 min). Every session is strictly Upper-only or Lower-only."),
            InfoLine("Zero Plate Swaps", "Every pair is barbell + dumbbell, band or bodyweight + dumbbell, or two lifts on one dumbbell weight. Keep ONE working weight across the 3 sets of a pair."),
            InfoLine("Exact Step Order", "Log rows are interleaved in exact order: Step 1 (Pair A Set 1 Ex 1) -> Step 2 (Pair A Set 1 Ex 2) -> rest -> repeat."),
            InfoLine("Progression", "When all sets hit the TOP of the rep range with clean reps (a bare number, not 2+4), add weight next session: +2.5 kg, or drop the band."),
            InfoLine("Home-Gym Gear", "Barbell (20 kg) + plates: 2x1.25, 2x2.5, 4x5, 2x10, 4x20 kg (max 147.5 kg) + adjustable dumbbells + pull-up bar + -20 kg band + leg ext/curl."),
            InfoLine("Anti-Quit Floor", "Cooked or low energy? Do Pair A ONLY (6 sets, ~10 min) and log it. That still counts as a completed session."),
        ),
        exercises = upperA + upperB + lower,
    )

    /** First launch: the built-in plan and an empty log, so the queue starts at session 1, Upper A. */
    fun initial() = AppData(plan = plan, rows = emptyList())
}
