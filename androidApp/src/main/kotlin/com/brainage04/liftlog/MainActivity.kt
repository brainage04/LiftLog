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
                }
            }
        }

        override suspend fun saveWorkbook(suggestedName: String, bytes: ByteArray): String? {
            val uri = awaitUri { saveLauncher.launch(suggestedName) } ?: return null
            withContext(Dispatchers.IO) {
                try {
                    contentResolver.openOutputStream(uri, "wt")?.use { it.write(bytes) } ?: throw FileAccessException("Cannot open $uri")
                } catch (e: IOException) {
                    throw FileAccessException("Cannot write the file: ${e.message}", e)
                }
            }
            return displayName(uri)
        }
    }

    private suspend fun awaitUri(launch: () -> Unit): Uri? {
        val result = CompletableDeferred<Uri?>()
        pendingUri = result
        try {
            launch()
        } catch (e: ActivityNotFoundException) {
            throw FileAccessException("No app on this phone can pick files", e)
        }
        return result.await()
    }

    private fun displayName(uri: Uri): String =
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        } ?: uri.lastPathSegment.orEmpty()

    private val alerter = Alerter {
        val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            getSystemService(VibratorManager::class.java).defaultVibrator
        } else {
            getSystemService(Vibrator::class.java)
        }
        vibrator.vibrate(VibrationEffect.createOneShot(ALERT_VIBRATION_MS, VibrationEffect.DEFAULT_AMPLITUDE))
        val tone = ToneGenerator(AudioManager.STREAM_NOTIFICATION, ALERT_VOLUME)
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
