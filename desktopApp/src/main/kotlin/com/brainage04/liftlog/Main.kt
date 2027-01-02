package com.brainage04.liftlog

import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.res.loadImageBitmap
import androidx.compose.ui.res.useResource
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.brainage04.liftlog.app.AppController
import com.brainage04.liftlog.app.DATA_FILE
import com.brainage04.liftlog.app.LiftStore
import com.brainage04.liftlog.app.StorageException
import com.brainage04.liftlog.app.Tab
import com.brainage04.liftlog.xlsx.ImportException
import com.brainage04.liftlog.platform.FileAccessException
import com.brainage04.liftlog.platform.FileGateway
import com.brainage04.liftlog.platform.PickedFile
import com.brainage04.liftlog.platform.fileTextStore
import com.brainage04.liftlog.platform.readAtMost
import com.brainage04.liftlog.xlsx.MAX_XLSX_BYTES
import java.io.IOException
import com.brainage04.liftlog.ui.AppEnvironment
import com.brainage04.liftlog.ui.LiftApp
import java.awt.FileDialog
import java.awt.Frame
import java.awt.Toolkit
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlin.system.exitProcess

private const val TRAINING_RUN_PROPERTY = "compose.aot.training-run"
private const val DEFAULT_WIDTH = 1100
private const val DEFAULT_HEIGHT = 760
private const val TRAINING_STEP_MS = 300L

private const val USAGE = """Usage: LiftLog [options]
  --data-dir DIR      folder for liftlog.json (default: ${'$'}XDG_DATA_HOME/liftlog)
  --window WxH        window size in dp (default ${DEFAULT_WIDTH}x$DEFAULT_HEIGHT)
  --tab NAME          Workout, History, Plan or Body
  --export FILE.xlsx  write the log to FILE and exit without opening a window
  --import FILE.xlsx  merge FILE into the log and exit without opening a window"""

private class Args(val dataDir: File, val width: Int, val height: Int, val tab: Tab, val exportTo: File?, val importFrom: File?)

private fun parse(args: Array<String>): Args {
    val values = HashMap<String, String>()
    var i = 0
    while (i < args.size) {
        val key = args[i]
        when {
            key == "--help" -> {
                println(USAGE)
                exitProcess(0)
            }
            key.startsWith("--") && i + 1 < args.size -> values[key] = args[++i]
            else -> fail("unknown or incomplete argument '$key'")
        }
        i++
    }
    val unknown = values.keys - setOf("--data-dir", "--window", "--tab", "--export", "--import")
    if (unknown.isNotEmpty()) fail("unknown argument '${unknown.first()}'")
    val (width, height) = values["--window"]?.split('x')?.map { it.toIntOrNull() ?: fail("bad --window") }?.takeIf { it.size == 2 }
        ?: listOf(DEFAULT_WIDTH, DEFAULT_HEIGHT)
    val training = System.getProperty(TRAINING_RUN_PROPERTY).toBoolean()
    val dataDir = when {
        training -> Files.createTempDirectory("liftlog-training").toFile()
        values["--data-dir"] != null -> File(values.getValue("--data-dir"))
        else -> defaultDataDir()
    }
    val tab = values["--tab"]?.let { name -> Tab.entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: fail("unknown tab '$name'") } ?: Tab.Workout
    return Args(dataDir, width, height, tab, values["--export"]?.let(::File), values["--import"]?.let(::File))
}

private fun fail(message: String): Nothing {
    System.err.println("LiftLog: $message\n$USAGE")
    exitProcess(2)
}

private fun defaultDataDir(): File {
    val base = System.getenv("XDG_DATA_HOME")?.takeIf { it.isNotBlank() } ?: "${System.getProperty("user.home")}/.local/share"
    return File(base, "liftlog")
}

internal class DesktopFiles(dataDir: File) : FileGateway {
    private val journal = File(dataDir, DATA_FILE)

    fun checkDestination(file: File) {
        val path = file.canonicalFile
        if (path == journal.canonicalFile ||
            (journal.exists() && file.exists() && Files.isSameFile(file.toPath(), journal.toPath())) ||
            (path.parentFile == journal.canonicalFile.parentFile && path.name.startsWith("liftlog.sync-conflict-") && path.extension == "json")
        ) throw FileAccessException("Choose a workbook file, not the LiftLog journal or a conflict copy")
    }

    fun writeWorkbook(file: File, bytes: ByteArray) {
        checkDestination(file)
        val target = file.canonicalFile.toPath()
        val temp = Files.createTempFile(target.parent, ".liftlog-", ".tmp")
        try {
            Files.write(temp, bytes)
            Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } finally {
            Files.deleteIfExists(temp)
        }
    }
    override suspend fun pickWorkbook(): PickedFile? = withContext(Dispatchers.Default) {
        chooseFile("Import lifting-log.xlsx", FileDialog.LOAD, "")?.let { file ->
            try {
                PickedFile(file.name, file.inputStream().use { it.readAtMost(MAX_XLSX_BYTES) })
            } catch (e: IOException) {
                throw FileAccessException("Cannot read ${file.path}: ${e.message}", e)
            }
        }
    }

    override suspend fun saveWorkbook(suggestedName: String, bytes: ByteArray): String? = withContext(Dispatchers.Default) {
        chooseFile("Export lifting-log.xlsx", FileDialog.SAVE, suggestedName)?.let { file ->
            try {
                writeWorkbook(file, bytes)
            } catch (e: IOException) {
                throw FileAccessException("Cannot write ${file.path}: ${e.message}", e)
            }
            file.path
        }
    }

    private fun chooseFile(title: String, mode: Int, name: String): File? {
        val dialog = FileDialog(null as Frame?, title, mode)
        try {
            dialog.file = name.ifEmpty { "*.xlsx" }
            dialog.isVisible = true
            return dialog.file?.let { File(dialog.directory, it) }
        } finally {
            dialog.dispose()
        }
    }
}

/** `--export` and `--import` run without a window, for scripts and agents. */
private fun runHeadless(parsed: Args) = runBlocking {
    val store = LiftStore(fileTextStore(parsed.dataDir.path, DATA_FILE))
    val files = DesktopFiles(parsed.dataDir)
    parsed.exportTo?.let(files::checkDestination)
    val data = store.load()
    val current = parsed.importFrom?.let { file ->
        val result = store.importInto(data, file.inputStream().use { it.readAtMost(MAX_XLSX_BYTES) })
        store.save(result.data)
        println("Imported ${file.name}: ${result.added} new and ${result.updated} changed sets, ${result.conflicts} clashes")
        result.data
    } ?: data
    parsed.exportTo?.let { file ->
        files.writeWorkbook(file, store.exportBytes(current))
        println("Exported ${current.rows.count { it.logged }} logged sets to ${file.path}")
    }
}

private fun failHeadless(e: Exception): Nothing {
    System.err.println("LiftLog: ${e.message}")
    exitProcess(1)
}

fun main(args: Array<String>) {
    val parsed = parse(args)
    if (parsed.exportTo != null || parsed.importFrom != null) {
        try {
            runHeadless(parsed)
        } catch (e: ImportException) {
            failHeadless(e)
        } catch (e: StorageException) {
            failHeadless(e)
        } catch (e: FileAccessException) {
            failHeadless(e)
        } catch (e: IOException) {
            failHeadless(e)
        }
        return
    }
    val training = System.getProperty(TRAINING_RUN_PROPERTY).toBoolean()
    val environment = AppEnvironment(parsed.dataDir.path, alerter = { Toolkit.getDefaultToolkit().beep() }, files = DesktopFiles(parsed.dataDir), startTab = parsed.tab)
    application {
        val scope = rememberCoroutineScope()
        val icon = remember { BitmapPainter(useResource("icon.png", ::loadImageBitmap)) }
        Window(
            onCloseRequest = ::exitApplication,
            title = "LiftLog",
            icon = icon,
            state = rememberWindowState(position = WindowPosition(Alignment.Center), size = DpSize(parsed.width.dp, parsed.height.dp)),
        ) {
            LiftApp(environment, onController = { app -> if (training) scope.launch { trainingRun(app); exitApplication() } })
        }
    }
}

/** Exercises every screen once so the AOT cache records the classes a normal session loads. */
private suspend fun trainingRun(app: AppController) {
    delay(TRAINING_STEP_MS)
    app.startWorkout()
    repeat(2) {
        delay(TRAINING_STEP_MS)
        app.logSet()
    }
    Tab.entries.forEach {
        app.tab = it
        delay(TRAINING_STEP_MS)
    }
    app.tab = Tab.Workout
    app.finishWorkout()
    delay(TRAINING_STEP_MS)
}
