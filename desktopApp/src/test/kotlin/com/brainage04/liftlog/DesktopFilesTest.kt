package com.brainage04.liftlog

import com.brainage04.liftlog.app.DATA_FILE
import com.brainage04.liftlog.platform.FileAccessException
import java.io.IOException
import java.nio.file.Files
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DesktopFilesTest {
    @get:Rule val dir = TemporaryFolder()
    private val workbook = byteArrayOf(80, 75, 3, 4)

    @Test
    fun rejectsJournalEvenBeforeFirstSave() {
        val files = DesktopFiles(dir.root)
        assertThrows(FileAccessException::class.java) { files.writeWorkbook(dir.root.resolve(DATA_FILE), workbook) }
        assertEquals(0, dir.root.list()!!.size)
    }

    @Test
    fun exportsNeverReplaceJournalAliasesOrSyncCopies() {
        val files = DesktopFiles(dir.root)
        val journal = dir.newFile(DATA_FILE).apply { writeText("journal") }
        val hard = Files.createLink(dir.root.resolve("hard.xlsx").toPath(), journal.toPath()).toFile()
        val link = Files.createSymbolicLink(dir.root.resolve("link.xlsx").toPath(), journal.toPath()).toFile()
        val conflict = dir.newFile("liftlog.sync-conflict-20261225-075000-ABCDEFG.json").apply { writeText("remote") }
        for (file in listOf(journal, hard, link, conflict)) {
            assertThrows(FileAccessException::class.java) { files.writeWorkbook(file, workbook) }
        }
        assertEquals("journal", journal.readText())
        assertEquals("remote", conflict.readText())
    }

    @Test
    fun replacesOnlyTheChosenFileAndCleansUpAfterFailedMove() {
        val files = DesktopFiles(dir.root)
        val target = dir.newFile("export.xlsx").apply { writeText("old") }
        val old = Files.createLink(dir.root.resolve("old.xlsx").toPath(), target.toPath()).toFile()
        files.writeWorkbook(target, workbook)
        assertArrayEquals(workbook, target.readBytes())
        assertEquals("old", old.readText())
        val blocked = dir.newFolder("folder")
        assertThrows(IOException::class.java) { files.writeWorkbook(blocked, workbook) }
        assertEquals(setOf("old.xlsx", "export.xlsx", "folder"), dir.root.list()!!.toSet())
    }
}
