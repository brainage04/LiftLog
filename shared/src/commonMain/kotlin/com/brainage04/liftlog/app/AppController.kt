package com.brainage04.liftlog.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.brainage04.liftlog.domain.FIRST_PAIR
import com.brainage04.liftlog.domain.Journal
import com.brainage04.liftlog.domain.Prefill
import com.brainage04.liftlog.domain.Progression
import com.brainage04.liftlog.domain.REST_EXTENSION_SECONDS
import com.brainage04.liftlog.domain.SessionException
import com.brainage04.liftlog.domain.Reps
import com.brainage04.liftlog.model.AppData
import com.brainage04.liftlog.model.BodyEntry
import com.brainage04.liftlog.model.ExerciseKind
import com.brainage04.liftlog.model.LogRow
import com.brainage04.liftlog.platform.Alerter
import com.brainage04.liftlog.platform.FileGateway
import com.brainage04.liftlog.xlsx.ImportException
import com.brainage04.liftlog.platform.FileAccessException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch

enum class Tab(val label: String) { Workout("Workout"), History("History"), Plan("Plan"), Body("Body") }

const val WEIGHT_SMALL_STEP_KG = 1.0
const val WEIGHT_LARGE_STEP_KG = 2.5
private const val MILLIS = 1000L

/** A rest that ends at [endsAtMs]. [alerted] flips once the zero alert has fired. */
class RestTimer(val endsAtMs: Long, val totalMs: Long, val alerted: Boolean = false) {
    fun remainingMs(nowMs: Long): Long = (endsAtMs - nowMs).coerceAtLeast(0)
    /** Adds [seconds] to a running rest. A rest that already ended starts a new one of [seconds] from [nowMs]. */
    fun extended(seconds: Int, nowMs: Long): RestTimer =
        if (remainingMs(nowMs) == 0L) RestTimer(nowMs + seconds * MILLIS, seconds * MILLIS)
        else RestTimer(endsAtMs + seconds * MILLIS, totalMs + seconds * MILLIS)
    fun withAlert() = RestTimer(endsAtMs, totalMs, alerted = true)
}

/** What a finished session did, shown once on the Workout tab. */
class SessionSummary(val session: Int, val workoutLabel: String, val setsLogged: Int, val setsPlanned: Int, val volumeKg: Double, val nextLabel: String)

/** The weight and rep fields for the focused set. [negatives] only applies to band lifts such as pull-ups. */
class Draft(val weightKg: Double, val reps: Int, val negatives: Int)

class AppController(
    private val scope: CoroutineScope,
    private val store: LiftStore,
    initial: AppData,
    private val alerter: Alerter,
    private val files: FileGateway,
    private val clock: () -> Long,
    private val today: () -> String,
    startTab: Tab = Tab.Workout,
) {
    var data by mutableStateOf(initial)
        private set
    var tab by mutableStateOf(startTab)
    var focusStep by mutableStateOf<Int?>(null)
        private set
    var draft by mutableStateOf(Draft(0.0, 0, 0))
        private set
    var rest by mutableStateOf<RestTimer?>(null)
        private set
    var nowMs by mutableStateOf(clock())
        private set
    var finishAfterPairA by mutableStateOf(false)
        private set
    var summary by mutableStateOf<SessionSummary?>(null)
        private set
    private var notice by mutableStateOf<String?>(null)
    private var saveError by mutableStateOf<String?>(null)
    val status: String?
        get() = saveError?.let { error -> notice?.let { "$error\n$it" } ?: error } ?: notice

    private val saves = Channel<AppData>(Channel.CONFLATED)

    init {
        scope.launch {
            for (snapshot in saves) {
                try {
                    store.save(snapshot)
                    saveError = null
                } catch (e: FileAccessException) {
                    saveError = "Could not save: ${e.message}. The next change tries again."
                }
            }
        }
        if (initial.active != null) focusFirstUnlogged()
    }

    val activeRows: List<LogRow> get() = data.active?.let { Journal.sessionRows(data, it) }.orEmpty()
    val focusRow: LogRow? get() = activeRows.firstOrNull { it.step == focusStep }

    private fun update(newData: AppData) {
        data = newData
        saves.trySend(newData)
    }

    // ---- workout ----

    fun startWorkout() {
        summary = null
        try {
            update(Journal.start(data))
        } catch (e: SessionException) {
            notice = e.message
            return
        }
        finishAfterPairA = false
        focusFirstUnlogged()
    }

    private fun focusFirstUnlogged(after: Int = 0) = focus(Journal.firstUnlogged(activeRows, after)?.step)

    fun focus(step: Int?) {
        focusStep = step
        val row = focusRow
        draft = if (row == null) Draft(0.0, 0, 0) else prefillFor(row)
    }

    private fun prefillFor(row: LogRow): Draft {
        val fill: Prefill = Progression.prefill(data.rows, row)
        val existing = Reps.parse(row.reps)
        // Re-opening a logged set shows what was logged, not the suggestion.
        return if (row.logged && existing != null) Draft(row.weight ?: fill.weightKg, existing.clean, existing.negatives)
        else Draft(fill.weightKg, fill.reps, fill.negatives)
    }

    fun prefill(row: LogRow): Prefill = Progression.prefill(data.rows, row)

    fun adjustWeight(delta: Double) {
        draft = Draft(draft.weightKg + delta, draft.reps, draft.negatives)
    }

    fun adjustReps(delta: Int) {
        draft = Draft(draft.weightKg, (draft.reps + delta).coerceAtLeast(0), draft.negatives)
    }

    fun adjustNegatives(delta: Int) {
        draft = Draft(draft.weightKg, draft.reps, (draft.negatives + delta).coerceAtLeast(0))
    }

    fun logSet() {
        val row = focusRow ?: return
        val reps = Reps(draft.reps, if (ExerciseKind.infer(row.exercise) == ExerciseKind.BAND) draft.negatives else 0).format()
        val outcome = Journal.log(data, row.step, draft.weightKg, reps, row.notes, today())
        update(outcome.data)
        outcome.restSeconds?.let { seconds ->
            nowMs = clock()
            rest = RestTimer(nowMs + seconds * MILLIS, seconds * MILLIS)
        }
        val rows = activeRows
        if (finishAfterPairA && Journal.pairComplete(rows, FIRST_PAIR)) {
            finishWorkout()
            return
        }
        focus(outcome.nextStep)
    }

    fun toggleFinishAfterPairA() {
        if (Journal.pairComplete(activeRows, FIRST_PAIR)) finishWorkout() else finishAfterPairA = !finishAfterPairA
    }

    fun finishWorkout() {
        val session = data.active ?: return
        val rows = activeRows
        val logged = rows.filter { it.logged }
        val workoutLabel = rows.firstOrNull()?.workout?.label.orEmpty()
        val finished = Journal.finish(data)
        update(finished)
        finishAfterPairA = false
        rest = null
        focus(null)
        if (logged.isNotEmpty()) {
            summary = SessionSummary(
                session, workoutLabel, logged.size, rows.size, logged.sumOf(Progression::volume),
                Journal.upNext(finished).workout.label,
            )
        }
    }

    fun dismissSummary() {
        summary = null
    }

    // ---- rest timer ----

    internal fun restoreRest(session: Int, timer: RestTimer) {
        if (session == data.active && timer.remainingMs(nowMs) <= timer.totalMs) rest = timer
    }

    fun skipRest() {
        rest = null
    }

    fun extendRest() {
        nowMs = clock()
        rest = rest?.extended(REST_EXTENSION_SECONDS, nowMs)
    }

    /** Called a few times a second while the rest card is on screen. Fires the zero alert once. */
    fun tick() {
        nowMs = clock()
        val timer = rest ?: return
        if (!timer.alerted && timer.remainingMs(nowMs) == 0L) {
            rest = timer.withAlert()
            alerter.restDone()
        }
    }

    // ---- body ----

    fun saveBody(entry: BodyEntry) {
        val earlier = data.body.lastOrNull { it.date == entry.date }
        val merged = if (earlier == null) entry else BodyEntry(
            date = entry.date,
            weightKg = entry.weightKg ?: earlier.weightKg,
            waistCm = entry.waistCm ?: earlier.waistCm,
            shouldersCm = entry.shouldersCm ?: earlier.shouldersCm,
            chestCm = entry.chestCm ?: earlier.chestCm,
            armsCm = entry.armsCm ?: earlier.armsCm,
            notes = entry.notes.ifEmpty { earlier.notes },
        )
        val index = data.body.indexOfLast { it.date == entry.date }
        update(data.copy(body = if (index < 0) (data.body + merged).sortedBy { it.date } else data.body.toMutableList().also { it[index] = merged }))
    }

    // ---- spreadsheet ----

    fun importWorkbook() {
        scope.launch {
            notice = try {
                val picked = files.pickWorkbook() ?: return@launch
                val result = store.importInto(data, picked.bytes)
                update(result.data)
                if (data.active != null) focusFirstUnlogged()
                val clash = if (result.conflicts > 0) ", ${result.conflicts} clashing sets took the file's values" else ""
                "Imported ${picked.name}: ${result.added} new and ${result.updated} changed sets$clash"
            } catch (e: ImportException) {
                "Import failed: ${e.message}"
            } catch (e: FileAccessException) {
                "Import failed: ${e.message}"
            }
        }
    }

    fun exportWorkbook() {
        scope.launch {
            notice = try {
                val snapshot = data
                val where = files.saveWorkbook(EXPORT_FILE_NAME, store.exportBytes(snapshot)) ?: return@launch
                "Exported ${snapshot.rows.count { it.logged }} logged sets to $where"
            } catch (e: FileAccessException) {
                "Export failed: ${e.message}"
            }
        }
    }

    fun dismissStatus() {
        notice = null
        saveError = null
    }
}
