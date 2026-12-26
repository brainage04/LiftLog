package com.brainage04.liftlog

import com.brainage04.liftlog.app.DATA_FILE
import com.brainage04.liftlog.app.LiftStore
import com.brainage04.liftlog.app.StorageException
import com.brainage04.liftlog.model.AppData
import com.brainage04.liftlog.platform.fileTextStore
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull

private const val SAVE_LIMIT_MS = 10_000L
private const val LOOK_AGAIN_MS = 10L

/** Runs the app on a real folder: what is on disk is what the next start of the app shows. */
class SavedFileTest {
    private val folder: File = Files.createTempDirectory("liftlog-test").toFile()
    private val file = File(folder, DATA_FILE)

    @AfterTest
    fun removeFolder() {
        folder.deleteRecursively()
    }

    private fun start(data: AppData = SampleLog.initial(), directory: File = folder) =
        ControllerFixture(data, fileTextStore(directory.path, DATA_FILE))

    private suspend fun nextStart(directory: File = folder): AppData = LiftStore(fileTextStore(directory.path, DATA_FILE)).load()

    /** Saving runs behind the screen, so the test looks until [reached] holds or the time is up. */
    private suspend fun waitUntil(what: String, reached: suspend () -> Boolean) =
        assertTrue(withTimeoutOrNull(SAVE_LIMIT_MS) { while (!reached()) delay(LOOK_AGAIN_MS); true } ?: false, what)

    @Test
    fun `sets logged before the app closes are there at the next start`() = runBlocking {
        val app = start().app
        app.startWorkout()
        app.adjustWeight(2.5)
        app.logSet()
        app.logSet()
        waitUntil("the second set is on disk") { nextStart().session(2).count { it.logged } == 2 }
        val saved = nextStart()
        assertEquals(22.5, saved.session(2).first().weight)
        assertEquals(3, start(saved).app.focusStep, "the workout goes on at its third set")
    }

    @Test
    fun `a set that could not be saved is reported and saved with the next one`() = runBlocking {
        val blocked = File(folder, "data").apply { writeText("a file where the app's folder belongs") }
        val app = start(directory = blocked).app
        app.startWorkout()
        app.logSet()
        waitUntil("the failure is on screen") { app.status.orEmpty().startsWith("Could not save") }

        blocked.delete()
        app.logSet()
        waitUntil("both sets are on disk") { nextStart(blocked).session(2).count { it.logged } == 2 }
    }

    @Test
    fun `a log that cannot be read is reported and stays as it is`() = runBlocking {
        val cutOff = """{"plan":{"exercises":["""
        file.writeText(cutOff)
        val error = assertFailsWith<StorageException> { nextStart() }
        assertTrue("was not changed" in error.message.orEmpty(), error.message)
        assertEquals(cutOff, file.readText())
    }
}
