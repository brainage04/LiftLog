package com.brainage04.liftlog.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.brainage04.liftlog.app.AppController
import com.brainage04.liftlog.domain.Journal
import com.brainage04.liftlog.domain.Plates
import com.brainage04.liftlog.domain.formatKg
import com.brainage04.liftlog.model.Workout

private val CHEAT_SHEET_TOTALS = listOf(40, 60, 80, 100, 45, 65, 85, 105, 50, 70, 90, 110, 55, 75, 95, 120)
private const val CHEAT_SHEET_COLUMNS = 4

@Composable
fun PlanScreen(app: AppController) {
    val next = Journal.upNext(app.data)
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier.widthIn(max = Space.contentMaxWidth).fillMaxSize().verticalScroll(rememberScrollState()).padding(Space.gutter),
            verticalArrangement = Arrangement.spacedBy(Space.gap),
        ) {
            Text("Plan", style = MaterialTheme.typography.headlineSmall)
            QueueStrip(next.workout.ordinal)
            Panel(Modifier.fillMaxWidth().uiTag("panel", "spreadsheet")) {
                Text("Spreadsheet", style = MaterialTheme.typography.titleLarge)
                Text("lifting-log.xlsx with the Plan, Log and Body sheets.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(Space.gap)) {
                    TapButton("Export .xlsx", app::exportWorkbook, Modifier.weight(1f), tag = "export", kind = ButtonKind.Primary, description = "Export the log as an xlsx file")
                    TapButton("Import .xlsx", app::importWorkbook, Modifier.weight(1f), tag = "import", description = "Import an xlsx file")
                }
                app.status?.let { Text(it, Modifier.uiTag("status"), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.secondary) }
            }
            Workout.entries.forEach { workout -> WorkoutPlan(app, workout) }
            PlateCard()
            Panel(Modifier.fillMaxWidth().uiTag("panel", "notes")) {
                app.data.plan.info.forEach { LabelRowText(it.label, it.text) }
            }
        }
    }
}

@Composable
private fun WorkoutPlan(app: AppController, workout: Workout) {
    val exercises = app.data.plan.forWorkout(workout)
    Panel(Modifier.fillMaxWidth().uiTag("panel", workout.label)) {
        Text("${workout.label} · ${exercises.sumOf { it.sets }} sets", style = MaterialTheme.typography.titleLarge)
        exercises.map { it.pair }.distinct().forEach { pair ->
            exercises.filter { it.pair == pair }.sortedBy { it.number }.forEach { exercise ->
                Row(horizontalArrangement = Arrangement.spacedBy(Space.gap), verticalAlignment = Alignment.Top) {
                    Text(if (exercise.number == 1) pair else "", Modifier.width(20.dp), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                    Text(exercise.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                    Text("${exercise.sets} × ${exercise.repRange}", style = MaterialTheme.typography.bodyMedium.merge(NumericStyle), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun PlateCard() {
    Panel(Modifier.fillMaxWidth().uiTag("panel", "plates")) {
        Text("Barbell plates per side", style = MaterialTheme.typography.titleLarge)
        Text("20 kg bar, up to ${formatKg(Plates.maxTotalKg)} kg, jumps of ${formatKg(Plates.smallestJumpKg)} kg.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        CHEAT_SHEET_TOTALS.chunked(CHEAT_SHEET_COLUMNS).forEach { line ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.tight)) {
                line.forEach { total ->
                    Column(Modifier.weight(1f)) {
                        Text("$total kg", style = MaterialTheme.typography.bodyMedium.merge(NumericStyle), fontWeight = FontWeight.SemiBold)
                        Text(Plates.describe(total.toDouble()) ?: "–", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun LabelRowText(label: String, text: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}
