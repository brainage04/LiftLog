package com.brainage04.liftlog.platform

import com.brainage04.liftlog.xlsx.Sheet
import com.brainage04.liftlog.xlsx.XlsxReader
import com.brainage04.liftlog.xlsx.XlsxWriter
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// Compiled into both the Android and the desktop source set (see shared/build.gradle.kts), so the two targets cannot drift.

actual fun fileTextStore(directory: String, fileName: String): TextStore = object : TextStore {
    private val file = File(directory, fileName)

    override suspend fun read(): String? = withContext(Dispatchers.IO) {
        try {
            if (file.isFile) file.readText(Charsets.UTF_8) else null
        } catch (e: IOException) {
            throw FileAccessException("${file.path} cannot be read: ${e.message}", e)
        }
    }

    override suspend fun write(text: String) = withContext(Dispatchers.IO) {
        try {
            val parent = File(directory).absoluteFile
            parent.mkdirs()
            val temp = File(parent, "${file.name}.tmp")
            temp.writeText(text, Charsets.UTF_8)
            Files.move(temp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            Unit
        } catch (e: IOException) {
            throw FileAccessException("${file.path} cannot be written: ${e.message}", e)
        }
    }
}

actual fun readXlsx(bytes: ByteArray): List<Sheet> = XlsxReader.read(bytes)

actual fun writeXlsx(sheets: List<Sheet>): ByteArray = XlsxWriter.write(sheets)

actual fun todayIso(): String = LocalDate.now().toString()

actual fun nowMillis(): Long = System.currentTimeMillis()
