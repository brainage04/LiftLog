package com.brainage04.liftlog.platform

import com.brainage04.liftlog.xlsx.Sheet
import com.brainage04.liftlog.xlsx.XlsxReader
import com.brainage04.liftlog.xlsx.XlsxWriter
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.StandardCopyOption
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// Compiled into both the Android and the desktop source set (see shared/build.gradle.kts), so the two targets cannot drift.

// A second window must not pass the same compare-and-replace check as the first.
private val journalLock = Any()

actual fun fileTextStore(directory: String, fileName: String): TextStore = object : TextStore {
    private val file = File(directory, fileName).absoluteFile
    private val parent = file.parentFile!!
    private var expected: String? = null

    private fun current(): String? {
        val path = file.toPath()
        if (Files.notExists(path, LinkOption.NOFOLLOW_LINKS)) return null
        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) throw IOException("Not a regular file")
        return file.readBytes().decodeToString(throwOnInvalidSequence = true)
    }

    override suspend fun read(): String? = withContext(Dispatchers.IO) {
        try {
            synchronized(journalLock) { current().also { expected = it } }
        } catch (e: IOException) {
            throw FileAccessException("${file.path} cannot be read: ${e.message}", e)
        }
    }

    override suspend fun write(text: String) = withContext(Dispatchers.IO) {
        try {
            Files.createDirectories(parent.toPath())
            val temp = Files.createTempFile(parent.toPath(), ".$fileName.", ".tmp")
            try {
                Files.write(temp, text.toByteArray())
                synchronized(journalLock) {
                    val conflicts = "${file.nameWithoutExtension}.sync-conflict-*.${file.extension}"
                    Files.newDirectoryStream(parent.toPath(), conflicts).use {
                        if (it.iterator().hasNext()) throw IOException("Resolve the Syncthing conflict copies of $fileName first")
                    }
                    if (current() != expected) {
                        throw IOException("$fileName changed outside LiftLog. Export your current sets before reopening")
                    }
                    Files.move(temp, file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
                    expected = text
                }
            } finally {
                Files.deleteIfExists(temp)
            }
            Unit
        } catch (e: IOException) {
            throw FileAccessException("${file.path} cannot be written: ${e.message}", e)
        }
    }
}

actual fun readXlsx(bytes: ByteArray): List<Sheet> = XlsxReader.read(bytes)

actual fun writeXlsx(sheets: List<Sheet>): ByteArray = XlsxWriter.write(sheets)

actual fun todayIso(): String = LocalDate.now().toString()
