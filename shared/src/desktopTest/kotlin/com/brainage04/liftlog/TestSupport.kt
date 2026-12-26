package com.brainage04.liftlog

import com.brainage04.liftlog.app.AppController
import com.brainage04.liftlog.app.LiftStore
import com.brainage04.liftlog.domain.Journal
import com.brainage04.liftlog.model.AppData
import com.brainage04.liftlog.model.LogRow
import com.brainage04.liftlog.model.Workout
import com.brainage04.liftlog.platform.Alerter
import com.brainage04.liftlog.platform.FileGateway
import com.brainage04.liftlog.platform.PickedFile
import com.brainage04.liftlog.platform.TextStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers

class MemoryStore(var text: String? = null) : TextStore {
    var writes = 0
    override suspend fun read() = text
    override suspend fun write(text: String) {
        this.text = text
        writes++
    }
}

class NoFiles : FileGateway {
    var picked: PickedFile? = null
    var saved: Pair<String, ByteArray>? = null
    override suspend fun pickWorkbook() = picked
    override suspend fun saveWorkbook(suggestedName: String, bytes: ByteArray): String? {
        saved = suggestedName to bytes
        return "memory/$suggestedName"
    }
}

class Clock(var nowMs: Long = 1_000_000L) : () -> Long {
    override fun invoke() = nowMs
}

class CountingAlerter : Alerter {
    var count = 0
    override fun restDone() {
        count++
    }
}

fun fixtureBytes(): ByteArray =
    object {}.javaClass.getResourceAsStream("/lifting-log.xlsx")?.use { it.readBytes() } ?: error("lifting-log.xlsx fixture is missing")

/** The seed plus an empty session [number] of [workout], built from the plan. */
fun withNewSession(workout: Workout, number: Int, base: AppData = SampleLog.initial()): AppData =
    base.copy(rows = base.rows + Journal.buildSession(base.plan, workout, number), finished = base.finished + (1 until number))

fun AppData.session(number: Int): List<LogRow> = Journal.sessionRows(this, number)

class ControllerFixture(initial: AppData = SampleLog.initial(), disk: TextStore? = null) {
    val file = MemoryStore()
    val clock = Clock()
    val alerter = CountingAlerter()
    val files = NoFiles()
    val app = AppController(
        scope = CoroutineScope(Dispatchers.Unconfined),
        store = LiftStore(disk ?: file),
        initial = initial,
        alerter = alerter,
        files = files,
        clock = clock,
        today = { "2026-12-23" },
    )
}
