package com.brainage04.liftlog

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.res.Configuration
import android.media.AudioManager
import android.media.ToneGenerator
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.OpenableColumns
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import com.brainage04.liftlog.app.Tab
import com.brainage04.liftlog.platform.Alerter
import com.brainage04.liftlog.platform.FileAccessException
import com.brainage04.liftlog.platform.readAtMost
import com.brainage04.liftlog.xlsx.MAX_XLSX_BYTES
import java.io.IOException
import com.brainage04.liftlog.platform.FileGateway
import com.brainage04.liftlog.platform.PickedFile
import com.brainage04.liftlog.ui.AppEnvironment
import com.brainage04.liftlog.ui.LiftApp
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val XLSX_MIME = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
private const val ALERT_VIBRATION_MS = 400L
private const val ALERT_TONE_MS = 300
private const val ALERT_VOLUME = 80
private const val TONE_RELEASE_DELAY_MS = 600L

class MainActivity : ComponentActivity() {
    private var pendingUri: CompletableDeferred<Uri?>? = null
    private val openLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { pendingUri?.complete(it) }
    private val saveLauncher = registerForActivityResult(ActivityResultContracts.CreateDocument(XLSX_MIME)) { pendingUri?.complete(it) }

    private val files = object : FileGateway {
        override suspend fun pickWorkbook(): PickedFile? {
            val uri = awaitUri { openLauncher.launch(arrayOf("*/*")) } ?: return null
            return withContext(Dispatchers.IO) {
                try {
                    val bytes = contentResolver.openInputStream(uri)?.use { it.readAtMost(MAX_XLSX_BYTES) } ?: throw FileAccessException("Cannot open $uri")
                    PickedFile(displayName(uri), bytes)
                } catch (e: IOException) {
                    throw FileAccessException("Cannot read the file: ${e.message}", e)
                } catch (e: SecurityException) {
                    throw FileAccessException("Read access to the selected file was denied", e)
                }
            }
        }

        override suspend fun saveWorkbook(suggestedName: String, bytes: ByteArray): String? {
            val uri = awaitUri { saveLauncher.launch(suggestedName) } ?: return null
            return withContext(Dispatchers.IO) {
                try {
                    contentResolver.openOutputStream(uri, "wt")?.use { it.write(bytes) } ?: throw FileAccessException("Cannot open $uri")
                    displayName(uri)
                } catch (e: IOException) {
                    throw FileAccessException("Cannot write the file: ${e.message}", e)
                } catch (e: SecurityException) {
                    throw FileAccessException("Write access to the selected file was denied", e)
                }
            }
        }
    }

    private suspend fun awaitUri(launch: () -> Unit): Uri? {
        if (pendingUri != null) throw FileAccessException("Finish choosing the previous file first")
        val result = CompletableDeferred<Uri?>()
        pendingUri = result
        try {
            launch()
            return result.await()
        } catch (e: ActivityNotFoundException) {
            throw FileAccessException("No app on this phone can pick files", e)
        } finally {
            pendingUri = null
        }
    }

    private fun displayName(uri: Uri): String {
        val name = try {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                val column = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (column >= 0 && cursor.moveToFirst()) cursor.getString(column) else null
            }
        } catch (_: SecurityException) {
            // Write-only grants can still save a workbook.
            null
        }
        return name ?: uri.lastPathSegment.orEmpty()
    }

    private val alerter = Alerter {
        val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            getSystemService(Vibrator::class.java)
        }
        try {
            vibrator?.vibrate(VibrationEffect.createOneShot(ALERT_VIBRATION_MS, VibrationEffect.DEFAULT_AMPLITUDE))
        } catch (e: SecurityException) {
            Log.w("LiftLog", "Rest vibration unavailable", e)
        }
        val tone = try {
            ToneGenerator(AudioManager.STREAM_NOTIFICATION, ALERT_VOLUME)
        } catch (e: RuntimeException) {
            // Native ToneGenerator initialization can fail when no audio track is available.
            Log.w("LiftLog", "Rest tone unavailable", e)
            return@Alerter
        }
        tone.startTone(ToneGenerator.TONE_PROP_BEEP2, ALERT_TONE_MS)
        Handler(Looper.getMainLooper()).postDelayed({ tone.release() }, TONE_RELEASE_DELAY_MS)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val startTab = intent.getStringExtra("liftlog.tab")?.let { name -> Tab.entries.firstOrNull { it.name.equals(name, ignoreCase = true) } } ?: Tab.Workout
        val environment = AppEnvironment(filesDir.path, alerter, files, startTab)
        setContent { LiftApp(environment, onFullyDrawn = ::reportFullyDrawn) }
    }
}
