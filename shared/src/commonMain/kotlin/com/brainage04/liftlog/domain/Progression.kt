package com.brainage04.liftlog.domain

import com.brainage04.liftlog.model.ExerciseKind
import com.brainage04.liftlog.model.LogRow

const val ADD_WEIGHT_STEP_KG = 2.5

/** The one assistance band of the program. */
const val BAND_ASSIST_KG = 20.0

/** What to put in the weight and reps fields before the next set. */
data class Prefill(
    val weightKg: Double,
    val reps: Int,
    /** Weight went up because every set hit the top of the range last time. */
    val addWeight: Boolean,
    /** The set to beat: last session's set at its working weight, preferring the same set number. Shown as `Last time`. */
    val lastTime: LogRow?,
    /** Negatives to repeat on a band lift, copied from the previous set today or else from `lastTime`. */
    val negatives: Int = 0,
)

object Progression {
    fun startingWeight(kind: ExerciseKind): Double = when (kind) {
        ExerciseKind.BARBELL -> Plates.BAR_KG
        ExerciseKind.BAND -> -BAND_ASSIST_KG
        else -> 0.0
    }

    /** The weight to try after every set hit the top of the range. Dropping the only band leaves bodyweight. */
    fun raised(kind: ExerciseKind, weightKg: Double): Double =
        if (kind == ExerciseKind.BAND && weightKg < 0) 0.0 else weightKg + ADD_WEIGHT_STEP_KG

    /** Rows of [exercise] in the latest session before [session] that has a logged set of it, in step order. */
    fun lastSessionRows(rows: List<LogRow>, exercise: String, session: Int): List<LogRow> {
        val previous = rows.filter { it.exercise == exercise && it.session < session }
        val latest = previous.filter { it.logged }.maxOfOrNull { it.session } ?: return emptyList()
        return previous.filter { it.session == latest }.sortedBy { it.step }
    }

    /**
     * The weight of the last set that had a real rep in it. A warm-up before it and a negatives-only set after it
     * (`0+6`) do not count as the working weight.
     */
    fun workingWeight(sessionRows: List<LogRow>): Double? =
        sessionRows.lastOrNull { row -> (Reps.parse(row.reps)?.clean ?: 0) > 0 && row.weight != null }?.weight

    /**
     * Every planned set number of the exercise has a row, and every row was logged as a bare number at or above the top
     * of the range. A set is identified by its number within the exercise, not by how many rows the session holds.
     */
    fun hitTopOnAllSets(sessionRows: List<LogRow>, plannedSets: Set<Int>): Boolean =
        plannedSets.isNotEmpty() && plannedSets.all { set -> sessionRows.any { it.set == set } } && sessionRows.all { row ->
            val top = RepRange.parse(row.target)?.high ?: return@all false
            val reps = if (Reps.isCleanOnly(row.reps)) row.reps!!.trim().toLongOrNull() ?: Long.MAX_VALUE else null
            reps != null && reps >= top.toLong()
        }

    /** Fields for [row], using everything logged before it. */
    fun prefill(rows: List<LogRow>, row: LogRow): Prefill {
        val kind = ExerciseKind.infer(row.exercise)
        val range = RepRange.parse(row.target)
        val low = range?.low ?: 0
        val earlierToday = rows.filter { it.session == row.session && it.exercise == row.exercise && it.step < row.step && it.logged }
        val lastSession = lastSessionRows(rows, row.exercise, row.session)
        val working = workingWeight(lastSession)
        val lastTime = working?.let { weight ->
            val atWorking = lastSession.filter { it.logged && it.weight == weight }
            atWorking.firstOrNull { it.set == row.set } ?: atWorking.firstOrNull()
        }
        val lastReps = Reps.parse(lastTime?.reps)
        val plannedSets = rows.filter { it.session == row.session && it.exercise == row.exercise }.map { it.set }.toSet()
        val hitTop = working != null && hitTopOnAllSets(lastSession, plannedSets)
        // A fixed weight across the sets of a pair means no plate swaps, so later sets copy the set before.
        earlierToday.maxByOrNull { it.step }?.let { prev ->
            val prevReps = Reps.parse(prev.reps)
            val reps = if (hitTop) low else prevReps?.clean ?: lastReps?.clean ?: low
            val negatives = if (hitTop) 0 else prevReps?.negatives ?: lastReps?.negatives ?: 0
            return Prefill(prev.weight ?: startingWeight(kind), reps, hitTop, lastTime, negatives)
        }
        if (working == null) return Prefill(startingWeight(kind), low, addWeight = false, lastTime = null)
        if (hitTop) return Prefill(raised(kind, working), low, addWeight = true, lastTime = lastTime)
        return Prefill(working, lastReps?.clean ?: low, addWeight = false, lastTime = lastTime, negatives = lastReps?.negatives ?: 0)
    }

    /** `ADD WEIGHT`, `Beat 11 reps` or `Build clean reps`: the same rule as the spreadsheet's Next Target column. */
    fun nextTarget(row: LogRow): String {
        val reps = row.reps?.trim()?.takeIf { it.isNotEmpty() } ?: return ""
        if (!Reps.isCleanOnly(reps)) return "Build clean reps"
        val count = reps.toLongOrNull() ?: Long.MAX_VALUE
        val top = RepRange.parse(row.target)?.high
        return if (top != null && count >= top.toLong()) "ADD WEIGHT" else "Beat ${if (count == Long.MAX_VALUE) reps else count.toString()} reps"
    }

    /** Epley estimate of a one-rep max, for sets with weight on the bar and at least one clean rep. */
    fun estimatedOneRepMax(weightKg: Double, cleanReps: Int): Double? = when {
        weightKg <= 0.0 || cleanReps < 1 -> null
        cleanReps == 1 -> weightKg
        else -> weightKg * (1 + cleanReps / 30.0)
    }

    fun volume(row: LogRow): Double {
        val weight = row.weight ?: return 0.0
        val reps = Reps.parse(row.reps)?.clean ?: return 0.0
        return if (weight > 0) weight * reps else 0.0
    }
}

/** One lift on one day, for the trend chart. */
data class LiftPoint(val session: Int, val date: String?, val bestOneRepMax: Double?, val volumeKg: Double, val topSet: String)

object Trends {
    fun exercises(rows: List<LogRow>): List<String> = rows.filter { it.logged }.map { it.exercise }.distinct()

    fun forLift(rows: List<LogRow>, exercise: String): List<LiftPoint> =
        rows.filter { it.exercise == exercise && it.logged }
            .groupBy { it.session }
            .toSortedMap()
            .map { (session, sets) ->
                val ordered = sets.sortedBy { it.step }
                fun estimate(row: LogRow) = Progression.estimatedOneRepMax(row.weight ?: 0.0, Reps.parse(row.reps)?.clean ?: 0)
                val best = ordered.maxWithOrNull(
                    compareBy<LogRow> { estimate(it) ?: -1.0 }
                        .thenBy { Reps.parse(it.reps)?.clean ?: 0 }
                        .thenBy { Reps.parse(it.reps)?.negatives ?: 0 },
                )
                LiftPoint(
                    session = session,
                    date = ordered.firstNotNullOfOrNull { it.date },
                    bestOneRepMax = best?.let { estimate(it) },
                    volumeKg = ordered.sumOf(Progression::volume),
                    topSet = best?.let { "${formatKg(it.weight ?: 0.0)} kg × ${it.reps}" } ?: "",
                )
            }
}
