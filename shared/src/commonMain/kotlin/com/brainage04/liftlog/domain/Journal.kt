package com.brainage04.liftlog.domain

import com.brainage04.liftlog.model.AppData
import com.brainage04.liftlog.model.LogRow
import com.brainage04.liftlog.model.Plan
import com.brainage04.liftlog.model.Workout

const val REST_STANDARD_SECONDS = 60
const val REST_HEAVY_SECONDS = 105
const val REST_EXTENSION_SECONDS = 15
const val FIRST_PAIR = "A"

data class UpNext(val session: Int, val workout: Workout)

/** The next session cannot be opened as it stands. The message says why and is shown to the user. */
class SessionException(message: String) : Exception(message)

/** What logging one set did to the session. */
data class LogOutcome(
    val data: AppData,
    /** Set when the set closed a round of the pair and a rest should start. */
    val restSeconds: Int?,
    /** The step the screen should focus next, or null when every set is logged. */
    val nextStep: Int?,
)

/** The superset state machine and the rolling queue, as pure functions on [AppData]. */
object Journal {
    fun sessionRows(data: AppData, session: Int): List<LogRow> =
        data.rows.filter { it.session == session }.sortedBy { it.step }

    fun sessionNumbers(data: AppData): List<Int> = data.rows.map { it.session }.distinct().sorted()

    /** The next session: the first one in the log that is not finished, otherwise a new one that follows the queue. */
    fun upNext(data: AppData): UpNext {
        val numbers = sessionNumbers(data)
        numbers.firstOrNull { it !in data.finished }?.let { number ->
            return UpNext(number, sessionRows(data, number).first().workout)
        }
        val last = numbers.lastOrNull()?.let { sessionRows(data, it).first().workout }
        return UpNext((numbers.lastOrNull() ?: 0) + 1, last?.next() ?: Workout.UPPER_A)
    }

    /** Log rows for a new session, interleaved in superset order: Pair A set 1 exercise 1, exercise 2, set 2 exercise 1, ... */
    fun buildSession(plan: Plan, workout: Workout, session: Int): List<LogRow> {
        val exercises = plan.forWorkout(workout)
        val rows = ArrayList<LogRow>()
        var step = 1
        for (pair in exercises.map { it.pair }.distinct()) {
            val inPair = exercises.filter { it.pair == pair }.sortedBy { it.number }
            for (set in 1..inPair.maxOf { it.sets }) {
                for (exercise in inPair.filter { set <= it.sets }) {
                    rows += LogRow(session, null, workout, step++, pair, exercise.name, set, exercise.repRange, null, null)
                }
            }
        }
        return rows
    }

    private fun identity(row: LogRow) = Triple(row.pair, row.exercise, row.set)

    private fun holdsTypedValues(row: LogRow) =
        row.weight != null || row.date != null || row.notes.isNotEmpty() || row.lastTime != null || row.nextTarget != null

    /** A set of the unlogged session [rows] that the plan does not have and that holds typed values, which starting the session would have to delete. */
    fun strayTypedSet(plan: Plan, rows: List<LogRow>): LogRow? {
        val first = rows.firstOrNull() ?: return null
        val plannedSets = buildSession(plan, first.workout, first.session).map(::identity).toSet()
        return rows.firstOrNull { identity(it) !in plannedSets && holdsTypedValues(it) }
    }

    /**
     * Opens the next session. A session with no logged set whose sets differ from the plan, such as one a trimmed file brought in,
     * is rebuilt from the plan first, keeping the typed values of every set the plan has, so a pair never loses its second exercise.
     * A set the plan does not have that holds typed values is refused instead of deleted.
     */
    fun start(data: AppData): AppData {
        val next = upNext(data)
        val existing = sessionRows(data, next.session)
        if (existing.any { it.logged }) return data.copy(active = next.session)
        val planned = buildSession(data.plan, next.workout, next.session)
        require(planned.isNotEmpty()) { "The plan has no exercises for ${next.workout.label}" }
        val plannedSets = planned.map(::identity).toSet()
        if (existing.isNotEmpty() && existing.map(::identity).toSet() == plannedSets) return data.copy(active = next.session)
        strayTypedSet(data.plan, existing)?.let {
            throw SessionException("Session ${next.session} has ${it.exercise} set ${it.set} with typed values, and the plan has no such set.")
        }
        val typed = existing.associateBy(::identity)
        val rows = planned.map { row -> typed[identity(row)]?.copy(step = row.step) ?: row }
        return data.copy(rows = data.rows.filter { it.session != next.session } + rows, active = next.session)
    }

    fun firstUnlogged(rows: List<LogRow>, after: Int = 0): LogRow? =
        rows.firstOrNull { !it.logged && it.step > after } ?: rows.firstOrNull { !it.logged }

    /** Rest in seconds after the round that contains [row]: the longest rest among its exercises. */
    fun restSeconds(round: List<LogRow>): Int =
        round.maxOf { if (isHeavy(it.exercise)) REST_HEAVY_SECONDS else REST_STANDARD_SECONDS }

    fun isHeavy(exercise: String): Boolean = exercise.lowercase().let { "squat" in it || "deadlift" in it }

    /** Writes weight and reps into [step] of the active session and reports the rest, if any, and the next step to focus. */
    fun log(data: AppData, step: Int, weightKg: Double, reps: String, notes: String, today: String): LogOutcome {
        val session = checkNotNull(data.active) { "No active session" }
        val rows = sessionRows(data, session)
        val row = rows.firstOrNull { it.step == step } ?: error("Session $session has no step $step")
        val round = rows.filter { it.pair == row.pair && it.set == row.set }
        val closesRound = !row.logged && round.maxOf { it.step } == row.step
        val updated = row.copy(date = today, weight = weightKg, reps = reps.trim().ifEmpty { null }, notes = notes, nextTarget = null)
        val newData = data.copy(rows = data.rows.map { if (it.session == session && it.step == step) updated else it })
        val after = sessionRows(newData, session)
        return LogOutcome(newData, if (closesRound) restSeconds(round) else null, firstUnlogged(after, step)?.step)
    }

    fun pairComplete(rows: List<LogRow>, pair: String): Boolean = rows.filter { it.pair == pair }.all { it.logged }

    fun loggedCount(rows: List<LogRow>): Int = rows.count { it.logged }

    /** Counts the session toward the queue. A session with no logged set is dropped and the queue stays put. */
    fun finish(data: AppData): AppData {
        val session = checkNotNull(data.active) { "No active session" }
        if (sessionRows(data, session).none { it.logged }) {
            return data.copy(rows = data.rows.filter { it.session != session }, active = null)
        }
        return data.copy(finished = data.finished + session, active = null)
    }
}
