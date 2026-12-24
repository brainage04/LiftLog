package com.brainage04.liftlog.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.brainage04.liftlog.app.AppController
import com.brainage04.liftlog.domain.LiftPoint
import com.brainage04.liftlog.domain.Progression
import com.brainage04.liftlog.domain.Trends
import com.brainage04.liftlog.domain.format1
import com.brainage04.liftlog.domain.formatKg
import com.brainage04.liftlog.domain.formatSigned1
import com.brainage04.liftlog.model.LogRow

private const val TREND_ROWS_SHOWN = 8
private const val CHART_HEIGHT_DP = 96
private const val CHART_STROKE_DP = 3f
private const val CHART_DOT_DP = 5f

@Composable
fun HistoryScreen(app: AppController) {
    val rows = app.data.rows
    val lifts = remember(rows) { Trends.exercises(rows) }
    var chosen by rememberSaveable { mutableStateOf<String?>(null) }
    val selected = chosen?.takeIf { it in lifts } ?: lifts.firstOrNull()
    val sessions = remember(rows) { rows.groupBy { it.session }.filterValues { group -> group.any { it.logged } }.toSortedMap(reverseOrder()) }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier.widthIn(max = Space.contentMaxWidth).fillMaxSize().verticalScroll(rememberScrollState()).padding(Space.gutter),
            verticalArrangement = Arrangement.spacedBy(Space.gap),
        ) {
            Text("History", style = MaterialTheme.typography.headlineSmall)
            if (selected == null) {
                Panel(Modifier.fillMaxWidth().uiTag("panel", "empty")) {
                    Text("No sets logged yet. Log a workout and its lifts and sessions appear here.", style = MaterialTheme.typography.bodyLarge)
                }
            } else {
                SectionTitle("Lifts")
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Space.tight)) {
                    lifts.forEach { lift ->
                        val on = lift == selected
                        Surface(
                            onClick = { chosen = lift },
                            modifier = Modifier.heightIn(min = Space.control).uiTag("lift-chip", lift).described("Show $lift"),
                            shape = PanelShape,
                            color = if (on) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                            border = BorderStroke(if (on) 2.dp else 1.dp, if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
                        ) {
                            Box(Modifier.padding(horizontal = Space.gap), contentAlignment = Alignment.Center) {
                                Text(lift, style = MaterialTheme.typography.labelLarge, maxLines = 1)
                            }
                        }
                    }
                }
                LiftCard(selected, Trends.forLift(rows, selected))
                SectionTitle("Sessions")
                sessions.forEach { (number, group) -> SessionCard(number, group.sortedBy { it.step }, number in app.data.finished) }
            }
        }
    }
}

@Composable
private fun LiftCard(exercise: String, points: List<LiftPoint>) {
    Panel(Modifier.fillMaxWidth().uiTag("panel", "lift")) {
        Text(exercise, style = MaterialTheme.typography.titleLarge)
        val estimates = points.mapNotNull { it.bestOneRepMax }
        if (estimates.size >= 2) {
            val change = estimates.last() - estimates[estimates.size - 2]
            Text(
                "Estimated 1RM ${format1(estimates.last())} kg (${formatSigned1(change)} since the session before)",
                Modifier.uiTag("e1rm"), style = MaterialTheme.typography.bodyLarge.merge(NumericStyle),
            )
            TrendChart(estimates)
        } else if (estimates.size == 1) {
            Text("Estimated 1RM ${format1(estimates.single())} kg", Modifier.uiTag("e1rm"), style = MaterialTheme.typography.bodyLarge.merge(NumericStyle))
        } else {
            Text("Only bodyweight or negative reps so far, so there is no 1RM estimate.", Modifier.uiTag("e1rm"), style = MaterialTheme.typography.bodyLarge)
        }
        points.takeLast(TREND_ROWS_SHOWN).reversed().forEach { point ->
            Row(Modifier.fillMaxWidth().heightIn(min = 32.dp).uiTag("lift-row", point.session.toString()), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.tight)) {
                Text("S${point.session}", Modifier.widthIn(min = 32.dp), style = MaterialTheme.typography.bodyMedium.merge(NumericStyle), color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(point.topSet.ifEmpty { "–" }, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium.merge(NumericStyle))
                Text("${formatKg(point.volumeKg)} kg volume", style = MaterialTheme.typography.bodySmall.merge(NumericStyle), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun TrendChart(values: List<Double>) {
    val line = MaterialTheme.colorScheme.primary
    val grid = MaterialTheme.colorScheme.outlineVariant
    Canvas(Modifier.fillMaxWidth().height(CHART_HEIGHT_DP.dp).uiTag("trend-chart").described("Estimated 1RM trend")) {
        val low = values.min()
        val span = (values.max() - low).takeIf { it > 0 } ?: 1.0
        fun point(index: Int): Offset {
            val x = size.width * index / (values.size - 1)
            val y = size.height * (1 - ((values[index] - low) / span).toFloat())
            return Offset(x, y)
        }
        drawLine(grid, Offset(0f, size.height), Offset(size.width, size.height), strokeWidth = 1.dp.toPx())
        val path = Path()
        values.indices.forEach { i -> point(i).let { if (i == 0) path.moveTo(it.x, it.y) else path.lineTo(it.x, it.y) } }
        drawPath(path, line, style = Stroke(CHART_STROKE_DP.dp.toPx()))
        values.indices.forEach { drawCircle(line, CHART_DOT_DP.dp.toPx(), point(it)) }
    }
}

@Composable
private fun SessionCard(number: Int, rows: List<LogRow>, finished: Boolean) {
    var open by rememberSaveable(number) { mutableStateOf(false) }
    val logged = rows.filter { it.logged }
    val date = rows.firstNotNullOfOrNull { it.date } ?: "no date"
    Surface(
        onClick = { open = !open },
        modifier = Modifier.fillMaxWidth().uiTag("session", number.toString()).described("Session $number, ${rows.first().workout.label}, ${logged.size} of ${rows.size} sets"),
        shape = PanelShape,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(Space.gap), verticalArrangement = Arrangement.spacedBy(Space.tight)) {
            Row(Modifier.fillMaxWidth().heightIn(min = Space.control), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Session $number · ${rows.first().workout.label}", style = MaterialTheme.typography.titleMedium)
                    Text("$date${if (finished) "" else " · in progress"}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text("${logged.size} of ${rows.size} sets", style = MaterialTheme.typography.bodyMedium.merge(NumericStyle))
                    Text("${formatKg(logged.sumOf(Progression::volume))} kg", style = MaterialTheme.typography.bodySmall.merge(NumericStyle), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (open) {
                logged.groupBy { it.exercise }.forEach { (exercise, sets) ->
                    Column {
                        Text(exercise, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                        Text(sets.joinToString("   ") { "${it.weight?.let(::formatKg) ?: "?"} × ${it.reps}" }, style = MaterialTheme.typography.bodyMedium.merge(NumericStyle), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        sets.firstOrNull { it.notes.isNotBlank() }?.let { Text(it.notes, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                }
            }
        }
    }
}
