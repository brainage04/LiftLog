package com.brainage04.liftlog.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.setValue
import com.brainage04.liftlog.domain.BodyMetric

/** What is typed on the body screen. The app holds it above the narrow and wide layouts, which a rotation swaps. */
class BodyForm(typedDate: String? = null, error: String? = null, values: List<String> = BodyMetric.entries.map { "" }) {
    /** Null until the user edits the date, so a form restored the next day starts at that day. */
    var typedDate by mutableStateOf(typedDate)
    var error by mutableStateOf(error)
    val fields = BodyMetric.entries.zip(values.map { mutableStateOf(it) }).toMap()

    companion object {
        val Saver: Saver<BodyForm, Any> = listSaver(
            save = { form -> listOf(form.typedDate, form.error) + form.fields.values.map { it.value } },
            restore = { saved -> BodyForm(saved[0], saved[1], saved.drop(2).map { it.orEmpty() }) },
        )
    }
}
