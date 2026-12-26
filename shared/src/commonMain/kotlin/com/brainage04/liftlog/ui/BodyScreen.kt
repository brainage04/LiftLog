package com.brainage04.liftlog.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import com.brainage04.liftlog.app.AppController
import com.brainage04.liftlog.domain.BodyMetric
import com.brainage04.liftlog.domain.BodyWeeks
import com.brainage04.liftlog.domain.IsoDate
import com.brainage04.liftlog.domain.WeekSummary
import com.brainage04.liftlog.domain.format1
import com.brainage04.liftlog.domain.formatSigned1
import com.brainage04.liftlog.domain.toFiniteDoubleOrNull
import com.brainage04.liftlog.model.BodyEntry
import com.brainage04.liftlog.platform.todayIso

@Composable
fun BodyScreen(app: AppController, form: BodyForm) {
    val weeks = remember(app.data.body) { BodyWeeks.summarise(app.data.body) }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier.widthIn(max = Space.contentMaxWidth).fillMaxSize().verticalScroll(rememberScrollState()).padding(Space.gutter),
            verticalArrangement = Arrangement.spacedBy(Space.gap),
        ) {
            Text("Body", style = MaterialTheme.typography.headlineSmall)
            EntryForm(app, form)
            if (weeks.isEmpty()) {
                Panel(Modifier.fillMaxWidth().uiTag("panel", "empty")) {
                    Text("No measurements yet. Save one above and the weekly changes show here.", style = MaterialTheme.typography.bodyLarge)
                }
            } else {
                weeks.forEach { WeekCard(it) }
            }
        }
    }
}

@Composable
private fun EntryForm(app: AppController, form: BodyForm) {
    val fields = form.fields
    LaunchedEffect(form) { form.startAt(todayIso()) }
    Panel(Modifier.fillMaxWidth().uiTag("panel", "entry")) {
        Text("New measurement", style = MaterialTheme.typography.titleLarge)
        OutlinedTextField(
            state = form.date, Modifier.fillMaxWidth().uiTag("field", "date"), label = { Text("Date (yyyy-MM-dd)") },
            lineLimits = TextFieldLineLimits.SingleLine,
        )
        BodyMetric.entries.chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.gap)) {
                pair.forEach { metric ->
                    OutlinedTextField(
                        state = fields.getValue(metric), Modifier.weight(1f).uiTag("field", metric.name),
                        label = { Text("${metric.label} (${metric.unit})", maxLines = 1) }, lineLimits = TextFieldLineLimits.SingleLine,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    )
                }
                if (pair.size == 1) Box(Modifier.weight(1f))
            }
        }
        form.error?.let { Text(it, Modifier.uiTag("error"), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
        TapButton(
            "Save measurement",
            onClick = {
                val date = form.date.text.trim().toString()
                val parsed = BodyMetric.entries.associateWith { metric -> fields.getValue(metric).text.trim().toString().let { it to it.replace(',', '.').toFiniteDoubleOrNull() } }
                val bad = parsed.entries.firstOrNull { (_, v) -> v.first.isNotEmpty() && v.second == null }
                form.error = when {
                    IsoDate.epochDay(date) == null -> "The date must look like 2026-12-21."
                    bad != null -> "${bad.key.label} must be a number."
                    parsed.values.all { it.first.isEmpty() } -> "Enter at least one measurement."
                    else -> null
                }
                if (form.error == null) {
                    fun value(metric: BodyMetric) = parsed.getValue(metric).second
                    app.saveBody(
                        BodyEntry(
                            date = date, weightKg = value(BodyMetric.Weight), waistCm = value(BodyMetric.Waist),
                            shouldersCm = value(BodyMetric.Shoulders), chestCm = value(BodyMetric.Chest), armsCm = value(BodyMetric.Arms),
                        ),
                    )
                    fields.values.forEach { it.clearText() }
                }
            },
            modifier = Modifier.fillMaxWidth(), tag = "save-body", kind = ButtonKind.Primary,
        )
    }
}

@Composable
private fun WeekCard(week: WeekSummary) {
    Panel(Modifier.fillMaxWidth().uiTag("week", week.monday)) {
        Text("Week of ${week.monday}", style = MaterialTheme.typography.titleMedium)
        BodyMetric.entries.forEach { metric ->
            val average = week.averages[metric] ?: return@forEach
            val change = week.change[metric]
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(metric.label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    "${format1(average)} ${metric.unit}${change?.let { "  (${formatSigned1(it)})" } ?: ""}",
                    style = MaterialTheme.typography.bodyMedium.merge(NumericStyle),
                )
            }
        }
    }
}
