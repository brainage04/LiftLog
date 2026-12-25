package com.brainage04.liftlog.ui

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.brainage04.liftlog.domain.BodyMetric

/** What is typed on the body screen. The app holds it above the narrow and wide layouts, which a rotation swaps. */
class BodyForm(
    val date: TextFieldState,
    val fields: Map<BodyMetric, TextFieldState>,
    shownDay: MutableState<String>,
    error: MutableState<String?>,
) {
    private var shownDay by shownDay
    var error by error

    /** Shows [today] unless the user edited the date, so a form restored the next day starts at that day. */
    fun startAt(today: String) {
        if (date.text.contentEquals(shownDay)) date.setTextAndPlaceCursorAtEnd(today)
        shownDay = today
    }
}

@Composable
fun rememberBodyForm(): BodyForm {
    val date = rememberTextFieldState()
    val fields = BodyMetric.entries.associateWith { rememberTextFieldState() }
    val shownDay = rememberSaveable { mutableStateOf("") }
    val error = rememberSaveable { mutableStateOf<String?>(null) }
    return remember { BodyForm(date, fields, shownDay, error) }
}
