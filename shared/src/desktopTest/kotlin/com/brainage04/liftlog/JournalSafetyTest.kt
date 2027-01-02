package com.brainage04.liftlog

import com.brainage04.liftlog.app.AppController
import com.brainage04.liftlog.app.DATA_FILE
import com.brainage04.liftlog.app.LiftStore
import com.brainage04.liftlog.app.StorageException
import com.brainage04.liftlog.data.DefaultData
import com.brainage04.liftlog.domain.Journal
import com.brainage04.liftlog.platform.FileAccessException
import com.brainage04.liftlog.platform.FileGateway
import com.brainage04.liftlog.platform.TextStore
import com.brainage04.liftlog.platform.fileTextStore
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest

class JournalSafetyTest {
    private val folder = Files.createTempDirectory("liftlog-sync").toFile()
    private val journal = folder.resolve(DATA_FILE)
    private fun store() = LiftStore(fileTextStore(folder.path, DATA_FILE))

    @AfterTest
    fun cleanUp() {
        folder.deleteRecursively()
    }

    @Test
    fun `two windows that opened an empty log cannot overwrite each other's sets`() = runBlocking {
        val first = store()
        val second = store()
        val initial = first.load()
        val stale = second.load()
        val logged = Journal.log(Journal.start(initial), 1, 15.0, "8", "", "2026-12-25").data
        first.save(logged)
        assertFailsWith<FileAccessException> { second.save(stale) }
        assertEquals(logged, store().load())
        assertEquals(listOf(DATA_FILE), folder.list()!!.toList())
    }

    @Test
    fun `external replacement and deletion are not undone by the next save`() = runBlocking {
        val local = store()
        val initial = local.load()
        local.save(initial)
        val remote = store()
        val changed = Journal.start(remote.load())
        remote.save(changed)
        assertFailsWith<FileAccessException> { local.save(initial) }
        assertEquals(changed, local.load())
        assertTrue(journal.delete())
        assertFailsWith<FileAccessException> { local.save(changed) }
        assertTrue(!journal.exists())
    }

    @Test
    fun `a Syncthing copy leaves both journals available and retry works after resolution`() = runBlocking {
        val local = store()
        val initial = local.load()
        local.save(initial)
        val conflict = folder.resolve("liftlog.sync-conflict-20261225-120000-ABCDEFG.json")
        conflict.writeText("phone copy")
        val active = Journal.start(initial)
        val failure = assertFailsWith<FileAccessException> { local.save(active) }
        assertTrue("Syncthing" in failure.message.orEmpty())
        assertEquals(initial, store().load())
        assertEquals("phone copy", conflict.readText())
        conflict.renameTo(folder.resolve("phone.json"))
        local.save(active)
        assertEquals(active, store().load())
    }

    @Test
    fun `valid JSON with a missing active session or an unusable plan fails without rewriting it`() = runBlocking {
        val data = DefaultData.initial()
        val local = store()
        for (bad in listOf(data.copy(active = 9), data.copy(plan = data.plan.copy(exercises = emptyList())))) {
            local.save(bad)
            val before = journal.readText()
            assertFailsWith<StorageException> { store().load() }
            assertEquals(before, journal.readText())
        }
    }

    @Test
    fun `non-files and damaged UTF-8 are not treated as a fresh install`() = runBlocking {
        assertTrue(journal.mkdir())
        assertFailsWith<StorageException> { store().load() }
        assertTrue(journal.delete())
        journal.writeBytes(byteArrayOf(0xC3.toByte(), 0x28))
        assertFailsWith<StorageException> { store().load() }
        assertEquals(2L, journal.length())
    }

    @Test
    fun `successful export cannot hide a failed save and a successful retry clears only the save error`() {
        var blocked = true
        val disk = object : TextStore {
            override suspend fun read(): String? = null
            override suspend fun write(text: String) {
                if (blocked) throw FileAccessException("disk full")
            }
        }
        val app = ControllerFixture(DefaultData.initial(), disk).app
        app.startWorkout()
        app.logSet()
        app.exportWorkbook()
        assertTrue(app.status.orEmpty().contains("disk full"))
        assertTrue(app.status.orEmpty().contains("Exported 1 logged sets"))
        blocked = false
        app.logSet()
        assertEquals("Exported 1 logged sets to memory/lifting-log.xlsx", app.status)
    }

    @Test
    fun `export counts the snapshot sent to the picker even when more sets are logged`() = runTest {
        val picker = CompletableDeferred<String>()
        val opened = CompletableDeferred<ByteArray>()
        val files = object : FileGateway {
            override suspend fun pickWorkbook() = null
            override suspend fun saveWorkbook(suggestedName: String, bytes: ByteArray): String {
                opened.complete(bytes)
                return picker.await()
            }
        }
        val store = LiftStore(MemoryStore())
        val app = AppController(backgroundScope, store, DefaultData.initial(), CountingAlerter(), files, Clock(), { "2026-12-25" })
        app.startWorkout()
        app.logSet()
        app.exportWorkbook()
        val snapshot = opened.await()
        app.logSet()
        picker.complete("saved.xlsx")
        testScheduler.runCurrent()
        assertEquals(1, store.importInto(DefaultData.initial(), snapshot).data.rows.count { it.logged })
        assertEquals("Exported 1 logged sets to saved.xlsx", app.status)
    }

    @Test
    fun `starting or extending a rest paints the new remaining time immediately`() {
        val f = ControllerFixture()
        f.app.startWorkout()
        f.clock.nowMs += 120_000
        repeat(2) { f.app.logSet() }
        assertEquals(60_000L, f.app.rest!!.remainingMs(f.app.nowMs))
        f.clock.nowMs += 61_000
        f.app.tick()
        assertEquals(1, f.alerter.count)
        f.clock.nowMs += 35_000
        f.app.extendRest()
        assertEquals(15_000L, f.app.rest!!.remainingMs(f.app.nowMs))
        f.app.finishWorkout()
        f.clock.nowMs += 15_000
        f.app.tick()
        assertNull(f.app.rest)
        assertEquals(1, f.alerter.count)
    }
}
