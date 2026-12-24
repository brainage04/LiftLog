package com.brainage04.liftlog.model

import kotlinx.serialization.Serializable

/** The rolling queue is Upper A, Upper B, Lower, then Upper A again. A session is never a mix of upper and lower. */
@Serializable
enum class Workout(val label: String) {
    UPPER_A("Upper A"),
    UPPER_B("Upper B"),
    LOWER("Lower");

    fun next(): Workout = entries[(ordinal + 1) % entries.size]

    companion object {
        fun fromLabel(label: String): Workout? = entries.firstOrNull { it.label.equals(label.trim(), ignoreCase = true) }
    }
}

enum class ExerciseKind {
    /** The 20 kg bar loaded from the plate inventory. */
    BARBELL,
    DUMBBELL,

    /** Pull-ups and chin-ups. A negative weight is the assistance band. */
    BAND,
    MACHINE,
    BODYWEIGHT;

    companion object {
        fun infer(exercise: String): ExerciseKind {
            val name = exercise.lowercase()
            return when {
                "dumbbell" in name || name.startsWith("db ") -> DUMBBELL
                "pull-up" in name || "chin-up" in name || "banded" in name -> BAND
                "barbell" in name || "squat" in name && "split" !in name && "goblet" !in name ||
                    "deadlift" in name || "bench press" in name -> BARBELL
                "machine" in name || "leg extension" in name || "leg curl" in name -> MACHINE
                else -> BODYWEIGHT
            }
        }
    }
}

@Serializable
data class InfoLine(val label: String, val text: String)

@Serializable
data class PlanExercise(
    val workout: Workout,
    val pair: String,
    val number: Int,
    val name: String,
    val muscle: String,
    val sets: Int,
    val repRange: String,
    val note: String,
)

@Serializable
data class Plan(val title: String, val info: List<InfoLine>, val exercises: List<PlanExercise>) {
    fun forWorkout(workout: Workout): List<PlanExercise> = exercises.filter { it.workout == workout }
}

/**
 * A Last Time or Next Target cell the file holds that this app would not write itself: hand-typed text, or a formula
 * that differs from the spreadsheet's own. [formula] is only valid on spreadsheet [line], because its references are relative.
 * A typed number keeps its exact value in [number]; [value] is its text.
 */
@Serializable
data class KeptCell(val value: String, val formula: String? = null, val line: Int? = null, val number: Double? = null)

/** One planned or logged set. [reps] is text so that `2+4` (clean reps plus negatives) survives a spreadsheet round trip. */
@Serializable
data class LogRow(
    val session: Int,
    val date: String?,
    val workout: Workout,
    val step: Int,
    val pair: String,
    val exercise: String,
    val set: Int,
    val target: String,
    val weight: Double?,
    val reps: String?,
    val notes: String = "",
    val lastTime: KeptCell? = null,
    val nextTarget: KeptCell? = null,
) {
    val logged: Boolean get() = reps != null
}

@Serializable
data class BodyEntry(
    val date: String,
    val weightKg: Double? = null,
    val waistCm: Double? = null,
    val shouldersCm: Double? = null,
    val chestCm: Double? = null,
    val armsCm: Double? = null,
    val notes: String = "",
)

@Serializable
data class AppData(
    val plan: Plan,
    val rows: List<LogRow>,
    val body: List<BodyEntry> = emptyList(),
    /** Sessions that count toward the rolling queue, even when some sets were skipped. */
    val finished: Set<Int> = emptySet(),
    val active: Int? = null,
)
