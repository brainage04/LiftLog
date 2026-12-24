package com.brainage04.liftlog.app

import com.brainage04.liftlog.data.DefaultData
import com.brainage04.liftlog.model.AppData
import com.brainage04.liftlog.platform.FileAccessException
import com.brainage04.liftlog.platform.TextStore
import com.brainage04.liftlog.platform.readXlsx
import com.brainage04.liftlog.platform.writeXlsx
import com.brainage04.liftlog.xlsx.LiftWorkbook
import com.brainage04.liftlog.xlsx.MergeResult
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

const val DATA_FILE = "liftlog.json"
const val EXPORT_FILE_NAME = "lifting-log.xlsx"

/** The data file could not be read. The file is left as it is so nothing is overwritten. */
class StorageException(message: String) : Exception(message)

/** The one place that reads and writes the data file and converts spreadsheets. */
class LiftStore(private val file: TextStore) {
    private val json = Json { ignoreUnknownKeys = true }

    /** The saved data, or the built-in plan with an empty log on first launch. */
    suspend fun load(): AppData {
        val text = try {
            file.read()
        } catch (e: FileAccessException) {
            throw StorageException("${e.message}. The file was not changed.")
        } ?: return DefaultData.initial()
        return try {
            json.decodeFromString<AppData>(text)
        } catch (e: SerializationException) {
            throw StorageException("$DATA_FILE cannot be read (${e.message}). The file was not changed.")
        }
    }

    suspend fun save(data: AppData) = file.write(json.encodeToString(AppData.serializer(), data))

    fun exportBytes(data: AppData): ByteArray = writeXlsx(LiftWorkbook.export(data))

    fun importInto(data: AppData, bytes: ByteArray): MergeResult = LiftWorkbook.merge(data, LiftWorkbook.import(readXlsx(bytes)))
}
