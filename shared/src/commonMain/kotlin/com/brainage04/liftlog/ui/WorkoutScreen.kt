package com.brainage04.liftlog.ui

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.brainage04.liftlog.app.AppController
import com.brainage04.liftlog.app.SessionSummary
import com.brainage04.liftlog.app.WEIGHT_LARGE_STEP_KG
import com.brainage04.liftlog.app.WEIGHT_SMALL_STEP_KG
import com.brainage04.liftlog.domain.FIRST_PAIR
import com.brainage04.liftlog.domain.Journal
import com.brainage04.liftlog.domain.Plates
import com.brainage04.liftlog.domain.formatKg
import com.brainage04.liftlog.model.ExerciseKind
import com.brainage04.liftlog.model.LogRow

private const val MILLIS_PER_SECOND = 1000L
private const val SECONDS_PER_MINUTE = 60
private const val VALUE_COLUMN_WEIGHT = 1.3f
private const val STRIP_BUTTON_WIDTH_DP = 84
private const val VALUE_FONT_SP = 30
private const val VALUE_LINE_SP = 34

fun formatClock(ms: Long): String {
    val seconds = ((ms + MILLIS_PER_SECOND - 1) / MILLIS_PER_SECOND).toInt()
    return "${seconds / SECONDS_PER_MINUTE}:${(seconds % SECONDS_PER_MINUTE).toString().padStart(2, '0')}"
}

fun describeSet(row: LogRow): String =
    if (!row.logged) "–" else "${row.weight?.let(::formatKg) ?: "?"} kg × ${row.reps}"

@Composable
fun WorkoutScreen(app: AppController) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Box(Modifier.widthIn(max = Space.contentMaxWidth).fillMaxSize()) {
            val summary = app.summary
            when {
                app.data.active != null -> ActiveWorkout(app)
                summary != null -> SummaryView(app, summary)
                else -> UpNextView(app)
            }
        }
    }
}

// ---- up next ----

@Composable
private fun UpNextView(app: AppController) {
    val next = Journal.upNext(app.data)
    val existing = Journal.sessionRows(app.data, next.session)
    val rows = existing.ifEmpty { Journal.buildSession(app.data.plan, next.workout, next.session) }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(Space.gutter),
        verticalArrangement = Arrangement.spacedBy(Space.gap),
    ) {
        Text("Up next", style = MaterialTheme.typography.headlineSmall)
        QueueStrip(next.workout.ordinal)
        Panel(Modifier.fillMaxWidth().uiTag("panel", "up-next")) {
            Text("${next.workout.label} · Session ${next.session}", style = MaterialTheme.typography.titleLarge)
            Text("${rows.size} sets in ${rows.map { it.pair }.distinct().size} pairs", color = MaterialTheme.colorScheme.onSurfaceVariant)
            rows.map { it.pair }.distinct().forEach { pair ->
                val names = rows.filter { it.pair == pair }.map { it.exercise }.distinct()
                Row(horizontalArrangement = Arrangement.spacedBy(Space.gap)) {
                    Text(pair, Modifier.width(20.dp), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                    Text(names.joinToString("  +  "), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
        TapButton(
            "START WORKOUT", app::startWorkout, Modifier.fillMaxWidth(), tag = "start", kind = ButtonKind.Primary,
            description = "Start ${next.workout.label}", height = Space.primaryAction,
        )
    }
}

@Composable
fun QueueStrip(nextOrdinal: Int, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.tight), verticalAlignment = Alignment.CenterVertically) {
        com.brainage04.liftlog.model.Workout.entries.forEach { workout ->
            val isNext = workout.ordinal == nextOrdinal
            Surface(
                Modifier.weight(1f).heightIn(min = Space.control).uiTag("queue", workout.label),
                shape = PanelShape,
                color = if (isNext) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(if (isNext) 2.dp else 1.dp, if (isNext) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
            ) {
                Box(Modifier.padding(Space.tight), contentAlignment = Alignment.Center) {
                    Text(
                        if (isNext) "${workout.label} · NEXT" else workout.label,
                        style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center, maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

// ---- summary ----

@Composable
private fun SummaryView(app: AppController, summary: SessionSummary) {
    Column(Modifier.fillMaxSize().padding(Space.gutter), verticalArrangement = Arrangement.spacedBy(Space.gap)) {
        Text("Session ${summary.session} done", style = MaterialTheme.typography.headlineSmall)
        Panel(Modifier.fillMaxWidth().uiTag("panel", "summary")) {
            Text(summary.workoutLabel, style = MaterialTheme.typography.titleLarge)
            LabelValue("Sets logged", "${summary.setsLogged} of ${summary.setsPlanned}")
            LabelValue("Volume", "${formatKg(summary.volumeKg)} kg")
            LabelValue("Next in the queue", summary.nextLabel)
        }
        TapButton("DONE", app::dismissSummary, Modifier.fillMaxWidth(), tag = "summary-done", kind = ButtonKind.Primary, height = Space.primaryAction)
    }
}

// ---- active workout ----

@Composable
private fun ActiveWorkout(app: AppController) {
    val rows = app.activeRows
    val focus = app.focusRow
    Column(Modifier.fillMaxSize()) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = Space.gutter),
            verticalArrangement = Arrangement.spacedBy(Space.gap),
        ) {
            Spacer(Modifier.height(Space.tight))
            Header(app, rows)
            PairChips(app, rows, focus)
            StatusStrip(app, rows)
            focus?.let { PairTiles(app, rows, it) }
            focus?.let { FocusInfo(app, it) }
            LoggedList(app, rows, focus)
            TapButton("END WORKOUT", app::finishWorkout, Modifier.fillMaxWidth(), tag = "end-workout", kind = ButtonKind.Outlined)
            Spacer(Modifier.height(Space.tight))
        }
        if (focus != null) Controls(app, focus) else FinishBar(app)
    }
}

@Composable
private fun Header(app: AppController, rows: List<LogRow>) {
    val workout = rows.first().workout.label
    val pairADone = Journal.pairComplete(rows, FIRST_PAIR)
    val armed = app.finishAfterPairA
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.gap)) {
        Column(Modifier.weight(1f)) {
            Text(workout, style = MaterialTheme.typography.headlineSmall, maxLines = 1)
            Text("Session ${rows.first().session}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        TapButton(
            label = if (pairADone) "Finish now" else if (armed) "After Pair A: on" else "Finish after Pair A",
            onClick = app::toggleFinishAfterPairA,
            tag = "finish-after-pair-a",
            kind = if (armed) ButtonKind.Tonal else ButtonKind.Outlined,
            description = if (pairADone) "Finish the workout now" else "Finish the workout once Pair A is logged",
        )
    }
}

@Composable
private fun PairChips(app: AppController, rows: List<LogRow>, focus: LogRow?) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.tight)) {
        rows.map { it.pair }.distinct().forEach { pair ->
            val done = Journal.pairComplete(rows, pair)
            val selected = focus?.pair == pair
            Surface(
                onClick = { Journal.firstUnlogged(rows.filter { it.pair == pair })?.let { app.focus(it.step) } },
                modifier = Modifier.weight(1f).heightIn(min = Space.control).uiTag("pair", pair).described("Pair $pair${if (done) ", done" else ""}"),
                shape = PanelShape,
                color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(if (done) "Pair $pair ✓" else "Pair $pair", style = MaterialTheme.typography.labelLarge, maxLines = 1)
                }
            }
        }
    }
}

/** Fixed height, so the countdown replaces the progress line without moving anything below it. */
@Composable
private fun StatusStrip(app: AppController, rows: List<LogRow>) {
    val resting = app.rest != null
    Surface(
        Modifier.fillMaxWidth().height(Space.statusStrip),
        shape = PanelShape,
        color = if (resting) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, if (resting) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.outlineVariant),
    ) {
        Crossfade(app.rest, animationSpec = tween(Motion.FADE_MS, easing = Motion.EaseOut), label = "status") { timer ->
            Row(
                Modifier.fillMaxSize().padding(horizontal = Space.gap),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Space.tight),
            ) {
                if (timer == null) {
                    val logged = Journal.loggedCount(rows)
                    Column(Modifier.weight(1f).uiTag("progress"), verticalArrangement = Arrangement.spacedBy(Space.tight)) {
                        Text("$logged of ${rows.size} sets logged", style = MaterialTheme.typography.bodyMedium)
                        LinearProgressIndicator(
                            progress = { logged / rows.size.toFloat() }, Modifier.fillMaxWidth(),
                            color = MaterialTheme.colorScheme.primary, trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        )
                    }
                } else {
                    val remaining = timer.remainingMs(app.nowMs)
                    Column(Modifier.weight(1f).uiTag("rest-timer").described("Rest timer"), verticalArrangement = Arrangement.spacedBy(Space.hairline)) {
                        Text(
                            if (remaining == 0L) "REST OVER – GO" else "REST  ${formatClock(remaining)}",
                            style = MaterialTheme.typography.titleLarge.merge(NumericStyle), color = MaterialTheme.colorScheme.onSecondaryContainer, maxLines = 1,
                        )
                        LinearProgressIndicator(
                            progress = { (remaining / timer.totalMs.toFloat()).coerceIn(0f, 1f) }, Modifier.fillMaxWidth(),
                            color = MaterialTheme.colorScheme.secondary, trackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        )
                    }
                    TapButton("+15s", app::extendRest, Modifier.width(STRIP_BUTTON_WIDTH_DP.dp), tag = "rest-plus-15", description = "Add 15 seconds of rest")
                    TapButton("Skip", app::skipRest, Modifier.width(STRIP_BUTTON_WIDTH_DP.dp), tag = "rest-skip", description = "Skip the rest")
                }
            }
        }
    }
}

@Composable
private fun PairTiles(app: AppController, rows: List<LogRow>, focus: LogRow) {
    val inPair = rows.filter { it.pair == focus.pair }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.gap)) {
        inPair.map { it.exercise }.distinct().forEach { name ->
            val mine = inPair.filter { it.exercise == name }
            val active = name == focus.exercise
            val colors = MaterialTheme.colorScheme
            Surface(
                onClick = { Journal.firstUnlogged(mine)?.let { app.focus(it.step) } },
                modifier = Modifier.weight(1f).uiTag("tile", name).described("$name, ${mine.count { it.logged }} of ${mine.size} sets logged"),
                shape = PanelShape,
                color = if (active) colors.surfaceContainerHigh else colors.surfaceContainer,
                border = BorderStroke(if (active) 2.dp else 1.dp, if (active) colors.primary else colors.outlineVariant),
            ) {
                Column(Modifier.padding(Space.gap).heightIn(min = 88.dp), verticalArrangement = Arrangement.spacedBy(Space.hairline)) {
                    Text(name, style = MaterialTheme.typography.titleMedium, minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text("Set ${(mine.count { it.logged } + 1).coerceAtMost(mine.size)} of ${mine.size}", style = MaterialTheme.typography.bodySmall.merge(NumericStyle), color = colors.onSurfaceVariant)
                    Text(mine.lastOrNull { it.logged }?.let(::describeSet) ?: "–", style = MaterialTheme.typography.bodySmall.merge(NumericStyle))
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FocusInfo(app: AppController, row: LogRow) {
    val fill = app.prefill(row)
    val kind = ExerciseKind.infer(row.exercise)
    val colors = MaterialTheme.colorScheme
    val setsOfExercise = app.activeRows.count { it.exercise == row.exercise }
    Panel(Modifier.fillMaxWidth().uiTag("panel", "focus-info")) {
        Text(row.exercise, style = MaterialTheme.typography.titleLarge, maxLines = 2)
        Text("Set ${row.set} of $setsOfExercise · target ${row.target} reps", style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant)
        Text(
            fill.lastTime?.let { "Last time ${describeSet(it)}" } ?: "No earlier session for this set",
            Modifier.uiTag("last-time"), style = MaterialTheme.typography.bodyMedium.merge(NumericStyle),
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.tight), verticalArrangement = Arrangement.spacedBy(Space.tight)) {
            if (fill.addWeight) Badge("ADD WEIGHT ↑", colors.primaryContainer, colors.onPrimaryContainer, Modifier.uiTag("badge", "add-weight"))
            if (kind == ExerciseKind.BARBELL) Badge(Plates.badge(app.draft.weightKg), colors.tertiaryContainer, colors.onTertiaryContainer, Modifier.uiTag("badge", "plates"))
        }
    }
}

@Composable
private fun LoggedList(app: AppController, rows: List<LogRow>, focus: LogRow?) {
    val logged = rows.filter { it.logged }
    if (logged.isEmpty()) return
    Panel(Modifier.fillMaxWidth().uiTag("panel", "logged")) {
        Text("Logged · ${logged.size} of ${rows.size}", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        logged.forEach { row ->
            Surface(
                onClick = { app.focus(row.step) },
                modifier = Modifier.fillMaxWidth().heightIn(min = Space.control).uiTag("logged-set", row.step.toString()).described("Edit step ${row.step}, ${row.exercise}, ${describeSet(row)}"),
                shape = PanelShape,
                color = if (row.step == focus?.step) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surfaceContainer,
            ) {
                Row(Modifier.padding(horizontal = Space.tight), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.tight)) {
                    Text("${row.step}", Modifier.width(28.dp), style = MaterialTheme.typography.bodyMedium.merge(NumericStyle), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("${row.exercise} · set ${row.set}", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(describeSet(row), style = MaterialTheme.typography.bodyMedium.merge(NumericStyle), fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

// ---- pinned controls ----

@Composable
private fun Controls(app: AppController, row: LogRow) {
    val draft = app.draft
    val band = ExerciseKind.infer(row.exercise) == ExerciseKind.BAND
    Surface(Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surfaceContainerLow, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
        Column(Modifier.padding(horizontal = Space.gutter, vertical = Space.gap), verticalArrangement = Arrangement.spacedBy(Space.tight)) {
            StepperRow(
                left = listOf(
                    Step("-2.5", { app.adjustWeight(-WEIGHT_LARGE_STEP_KG) }, "weight-minus-2-5", "Weight minus 2.5 kilograms"),
                    Step("-1", { app.adjustWeight(-WEIGHT_SMALL_STEP_KG) }, "weight-minus-1", "Weight minus 1 kilogram"),
                ),
                value = formatKg(draft.weightKg), unit = "kg", valueTag = "weight-value",
                right = listOf(
                    Step("+1", { app.adjustWeight(WEIGHT_SMALL_STEP_KG) }, "weight-plus-1", "Weight plus 1 kilogram"),
                    Step("+2.5", { app.adjustWeight(WEIGHT_LARGE_STEP_KG) }, "weight-plus-2-5", "Weight plus 2.5 kilograms"),
                ),
            )
            StepperRow(
                left = listOf(null, Step("-1", { app.adjustReps(-1) }, "reps-minus-1", "Reps minus 1")),
                value = "${draft.reps}", unit = "reps", valueTag = "reps-value",
                right = listOf(Step("+1", { app.adjustReps(1) }, "reps-plus-1", "Reps plus 1"), null),
            )
            if (band) {
                StepperRow(
                    left = listOf(null, Step("-1", { app.adjustNegatives(-1) }, "negatives-minus-1", "Negatives minus 1")),
                    value = "${draft.negatives}", unit = "negatives", valueTag = "negatives-value",
                    right = listOf(Step("+1", { app.adjustNegatives(1) }, "negatives-plus-1", "Negatives plus 1"), null),
                )
            }
            TapButton(
                "LOG SET", app::logSet, Modifier.fillMaxWidth(), tag = "log-set", kind = ButtonKind.Primary,
                description = "Log set: ${formatKg(draft.weightKg)} kilograms, ${draft.reps} reps", height = Space.primaryAction,
            )
        }
    }
}

private class Step(val label: String, val onClick: () -> Unit, val tag: String, val description: String)

/** Two cells left of the value and two right of it. A null step leaves its cell empty so the value column lines up across rows. */
@Composable
private fun StepperRow(left: List<Step?>, value: String, unit: String, valueTag: String, right: List<Step?>) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.hairline), verticalAlignment = Alignment.CenterVertically) {
        left.forEach { StepCell(it, Modifier.weight(1f)) }
        Column(Modifier.weight(VALUE_COLUMN_WEIGHT).height(Space.field).uiTag("value", valueTag), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Text(value, style = MaterialTheme.typography.headlineSmall.merge(NumericStyle).copy(fontSize = VALUE_FONT_SP.sp, lineHeight = VALUE_LINE_SP.sp), maxLines = 1)
            Text(unit, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        right.forEach { StepCell(it, Modifier.weight(1f)) }
    }
}

@Composable
private fun StepCell(step: Step?, modifier: Modifier) {
    if (step == null) {
        Spacer(modifier.height(Space.field))
    } else {
        TapButton(step.label, step.onClick, modifier.height(Space.field), tag = step.tag, description = step.description, height = Space.field)
    }
}

@Composable
private fun FinishBar(app: AppController) {
    Surface(Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surfaceContainerLow, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
        Column(Modifier.padding(Space.gutter), verticalArrangement = Arrangement.spacedBy(Space.tight)) {
            Text("Every set is logged", style = MaterialTheme.typography.titleMedium)
            TapButton("FINISH WORKOUT", app::finishWorkout, Modifier.fillMaxWidth(), tag = "finish", kind = ButtonKind.Primary, height = Space.primaryAction)
        }
    }
}
