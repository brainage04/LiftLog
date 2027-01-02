package com.brainage04.liftlog.platform

import com.brainage04.liftlog.xlsx.Sheet

/** One small text file, replaced atomically on write. */
interface TextStore {
    /** Null when the file does not exist yet. */
    suspend fun read(): String?
    suspend fun write(text: String)
}

class PickedFile(val name: String, val bytes: ByteArray)

/** A file or document could not be read or written. The message says why and is shown to the user. */
class FileAccessException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** The platform's file dialogs. Each call returns null when the user cancels. */
interface FileGateway {
    suspend fun pickWorkbook(): PickedFile?

    /** Returns where the file went, for the status line. */
    suspend fun saveWorkbook(suggestedName: String, bytes: ByteArray): String?
}

/** Vibration and sound when the rest timer reaches zero. */
fun interface Alerter {
    fun restDone()
}

expect fun fileTextStore(directory: String, fileName: String): TextStore

/** Reads the cached values of every cell. Throws [com.brainage04.liftlog.xlsx.ImportException] when the bytes are not an .xlsx file. */
expect fun readXlsx(bytes: ByteArray): List<Sheet>

expect fun writeXlsx(sheets: List<Sheet>): ByteArray

/**
 * Whether the platform's XML parser accepts the JAXP security features (no DTDs, no external entities). The JDK's does.
 * Android's `DocumentBuilderFactory` throws `ParserConfigurationException` for every one of them (checked on Android 15),
 * so there the reader's refusal of any document type declaration is the guard.
 */
internal expect val xmlParserTakesSecurityFeatures: Boolean

/** Today's date in the device time zone, `yyyy-MM-dd`. */
expect fun todayIso(): String

/** Android: expose `testTag`s as UIAutomator resource-ids on this window root. Desktop: no-op. */
expect fun androidx.compose.ui.Modifier.exposeTags(): androidx.compose.ui.Modifier

/** Monotonic rest clock, independent of device date and time adjustments. */
internal expect fun elapsedMillis(): Long
