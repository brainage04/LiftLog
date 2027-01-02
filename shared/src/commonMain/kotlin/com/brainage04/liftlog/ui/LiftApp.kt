package com.brainage04.liftlog.ui

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.brainage04.liftlog.app.AppController
import com.brainage04.liftlog.app.DATA_FILE
import com.brainage04.liftlog.app.LiftStore
import com.brainage04.liftlog.app.RestTimer
import com.brainage04.liftlog.app.StorageException
import com.brainage04.liftlog.app.Tab
import com.brainage04.liftlog.model.AppData
import com.brainage04.liftlog.platform.Alerter
import com.brainage04.liftlog.platform.FileGateway
import com.brainage04.liftlog.platform.exposeTags
import com.brainage04.liftlog.platform.fileTextStore
import com.brainage04.liftlog.platform.elapsedMillis
import com.brainage04.liftlog.platform.todayIso
import kotlinx.coroutines.delay

private const val TIMER_TICK_MS = 100L

/** Width from which the navigation moves to a rail. */
private val WIDE_BREAKPOINT = 720.dp

/** [dataDirectory] holds `liftlog.json`. */
class AppEnvironment(val dataDirectory: String, val alerter: Alerter, val files: FileGateway, val startTab: Tab = Tab.Workout)

private sealed interface Loaded {
    data object Loading : Loaded
    class Ready(val data: AppData) : Loaded
    class Failed(val message: String) : Loaded
}

private fun Tab.icon(): ImageVector = when (this) {
    Tab.Workout -> Icons.Filled.PlayArrow
    Tab.History -> Icons.Filled.DateRange
    Tab.Plan -> Icons.AutoMirrored.Filled.List
    Tab.Body -> Icons.Filled.Person
}

/** [onFullyDrawn] fires once the first screen is composed; [onController] hands out the state holder. */
@Composable
fun LiftApp(environment: AppEnvironment, onFullyDrawn: () -> Unit = {}, onController: (AppController) -> Unit = {}) {
    LiftTheme {
        Surface(Modifier.fillMaxSize().exposeTags(), color = MaterialTheme.colorScheme.background, contentColor = MaterialTheme.colorScheme.onBackground) {
            val store = remember(environment) { LiftStore(fileTextStore(environment.dataDirectory, DATA_FILE)) }
            val loaded by produceState<Loaded>(Loaded.Loading, store) {
                value = try {
                    Loaded.Ready(store.load())
                } catch (e: StorageException) {
                    Loaded.Failed(e.message.orEmpty())
                }
            }
            when (val state = loaded) {
                Loaded.Loading -> Unit
                is Loaded.Failed -> Box(Modifier.fillMaxSize().padding(Space.gutter), contentAlignment = Alignment.Center) {
                    Text(state.message, Modifier.uiTag("error"), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyLarge)
                }
                is Loaded.Ready -> Shell(environment, store, state.data, onFullyDrawn, onController)
            }
        }
    }
}

@Composable
private fun Shell(environment: AppEnvironment, store: LiftStore, data: AppData, onFullyDrawn: () -> Unit, onController: (AppController) -> Unit) {
    val scope = rememberCoroutineScope()
    var tab by rememberSaveable { mutableStateOf(environment.startTab) }
    val bodyForm = rememberBodyForm()
    fun controller() = AppController(scope, store, data, environment.alerter, environment.files, ::elapsedMillis, ::todayIso, tab)
    // Recreate the controller from disk. Only the local countdown belongs in activity state.
    val app = rememberSaveable(data, saver = Saver<AppController, LongArray>(
        save = { app ->
            app.rest?.let { timer ->
                longArrayOf(checkNotNull(app.data.active).toLong(), timer.endsAtMs, timer.totalMs, if (timer.alerted) 1L else 0L)
            }
        },
        restore = { saved ->
            controller().apply { restoreRest(saved[0].toInt(), RestTimer(saved[1], saved[2], saved[3] == 1L)) }
        },
    )) { controller() }
    LaunchedEffect(app.tab) { tab = app.tab }
    LaunchedEffect(app) {
        onController(app)
        onFullyDrawn()
    }
    // The shell stays composed on every tab, so the zero alert fires wherever the user is.
    LaunchedEffect(app.rest) {
        while (app.rest?.alerted == false) {
            app.tick()
            delay(TIMER_TICK_MS)
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars).imePadding()) {
        if (maxWidth >= WIDE_BREAKPOINT) {
            Row(Modifier.fillMaxSize()) {
                NavigationRail(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                    Tab.entries.forEach { tab ->
                        NavigationRailItem(
                            selected = app.tab == tab,
                            onClick = { app.tab = tab },
                            icon = { Icon(tab.icon(), contentDescription = null) },
                            label = { Text(tab.label) },
                            modifier = Modifier.uiTag("tab", tab.name),
                            colors = NavigationRailItemDefaults.colors(
                                indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                selectedTextColor = MaterialTheme.colorScheme.primary,
                            ),
                        )
                    }
                }
                VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Column(Modifier.weight(1f)) {
                    StatusBanner(app)
                    Screens(app, bodyForm, Modifier.weight(1f))
                }
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                StatusBanner(app)
                Screens(app, bodyForm, Modifier.weight(1f))
                NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                    Tab.entries.forEach { tab ->
                        NavigationBarItem(
                            selected = app.tab == tab,
                            onClick = { app.tab = tab },
                            icon = { Icon(tab.icon(), contentDescription = null) },
                            label = { Text(tab.label) },
                            modifier = Modifier.uiTag("tab", tab.name),
                            colors = NavigationBarItemDefaults.colors(
                                indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                selectedTextColor = MaterialTheme.colorScheme.primary,
                            ),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusBanner(app: AppController) {
    val message = app.status ?: return
    if (app.tab == Tab.Plan) return
    Row(
        Modifier.fillMaxWidth().padding(horizontal = Space.gutter, vertical = Space.tight),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.tight),
    ) {
        Text(message, Modifier.weight(1f).uiTag("status"), color = MaterialTheme.colorScheme.secondary, style = MaterialTheme.typography.bodyMedium)
        TapButton("Dismiss", app::dismissStatus, tag = "dismiss-status")
    }
}

@Composable
private fun Screens(app: AppController, bodyForm: BodyForm, modifier: Modifier) {
    Crossfade(app.tab, modifier, animationSpec = tween(Motion.FADE_MS, easing = Motion.EaseOut), label = "tab") { tab ->
        CompositionLocalProvider(LocalScreen provides tab.name.lowercase()) {
            when (tab) {
                Tab.Workout -> WorkoutScreen(app)
                Tab.History -> HistoryScreen(app)
                Tab.Plan -> PlanScreen(app)
                Tab.Body -> BodyScreen(app, bodyForm)
            }
        }
    }
}
