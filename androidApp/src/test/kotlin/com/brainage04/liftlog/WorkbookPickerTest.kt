package com.brainage04.liftlog

import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp")
class WorkbookPickerTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test
    fun cancelledAndRevokedDocumentsLeaveTheNextImportUsable() {
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val activity = controller.get()
            val shadow = shadowOf(activity)
            val resolver = shadowOf(activity.contentResolver)
            val uri = Uri.parse("content://liftlog.test/workbook.xlsx")
            compose.waitUntil(20_000) { compose.onAllNodesWithTag("liftlog.shell.tab.plan").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithTag("liftlog.shell.tab.plan").performClick()

            fun choose(result: Int) {
                compose.onNodeWithTag("liftlog.plan.button.import").performClick()
                compose.runOnIdle {
                    val request = shadow.nextStartedActivityForResult
                    shadow.receiveResult(request.intent, result, Intent().setData(uri))
                }
            }
            fun expectStatus(message: String) {
                compose.waitUntil(20_000) { compose.onAllNodesWithText(message, substring = true).fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithTag("liftlog.plan.status").assertTextContains(message, substring = true)
            }

            choose(Activity.RESULT_CANCELED)
            resolver.registerInputStreamSupplier(uri) { throw SecurityException("grant revoked") }
            choose(Activity.RESULT_OK)
            expectStatus("Read access to the selected file was denied")
            resolver.registerInputStreamSupplier(uri) { "not a spreadsheet".byteInputStream() }
            choose(Activity.RESULT_OK)
            expectStatus("Import failed: Not an .xlsx file")
        }
    }
}
