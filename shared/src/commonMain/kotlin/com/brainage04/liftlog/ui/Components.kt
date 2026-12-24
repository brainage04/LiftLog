package com.brainage04.liftlog.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/** Name of the screen being composed. Tags read it, so `liftlog.<screen>.<role>[.<id>]` needs no per-call screen argument. */
val LocalScreen = compositionLocalOf { "shell" }

private val TAG_UNSAFE = Regex("[^a-z0-9_]+")

private fun slug(text: String) = text.lowercase().replace(TAG_UNSAFE, "-").trim('-')

/** Stable tag `liftlog.<screen>.<role>[.<id>]`, exposed to UIAutomator as the resource-id on Android. */
@Composable
fun Modifier.uiTag(role: String, id: String? = null): Modifier =
    testTag(listOfNotNull("liftlog", LocalScreen.current, role, id?.let(::slug)?.takeIf { it.isNotEmpty() }).joinToString("."))

fun Modifier.described(text: String): Modifier = semantics { contentDescription = text }

val PanelShape = RoundedCornerShape(12.dp)
private val BadgeShape = RoundedCornerShape(6.dp)

@Composable
fun Panel(modifier: Modifier = Modifier, borderColor: Color = MaterialTheme.colorScheme.outlineVariant, borderWidth: androidx.compose.ui.unit.Dp = 1.dp, content: @Composable ColumnScope.() -> Unit) {
    Surface(modifier, shape = PanelShape, color = MaterialTheme.colorScheme.surfaceContainer, border = BorderStroke(borderWidth, borderColor)) {
        Column(Modifier.padding(Space.gap), verticalArrangement = Arrangement.spacedBy(Space.tight), content = content)
    }
}

@Composable
fun Badge(text: String, container: Color, content: Color, modifier: Modifier = Modifier) {
    Box(modifier.clip(BadgeShape).background(container).padding(horizontal = Space.tight, vertical = Space.hairline)) {
        Text(text, color = content, style = MaterialTheme.typography.labelLarge)
    }
}

/** Presses shrink to 0.97 in 120 ms. */
@Composable
private fun Modifier.pressScale(source: MutableInteractionSource): Modifier {
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) Motion.PRESSED_SCALE else 1f, tween(Motion.PRESS_MS, easing = Motion.EaseOut), label = "press")
    return graphicsLayer { scaleX = scale; scaleY = scale }
}

enum class ButtonKind { Primary, Tonal, Outlined }

/** A 48 dp (or [height]) tap target with a stable tag and a spoken description. */
@Composable
fun TapButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tag: String,
    kind: ButtonKind = ButtonKind.Tonal,
    description: String = label,
    height: androidx.compose.ui.unit.Dp = Space.control,
    enabled: Boolean = true,
    contentPadding: PaddingValues = PaddingValues(horizontal = Space.tight),
) {
    val source = remember { MutableInteractionSource() }
    val shaped = modifier.heightIn(min = height).pressScale(source).uiTag("button", tag).described(description)
    val content: @Composable () -> Unit = {
        Text(label, maxLines = 1, style = MaterialTheme.typography.labelLarge)
    }
    when (kind) {
        ButtonKind.Primary -> Button(onClick, shaped, enabled, interactionSource = source, contentPadding = contentPadding, shape = PanelShape) { content() }
        ButtonKind.Tonal -> FilledTonalButton(
            onClick, shaped, enabled, interactionSource = source, contentPadding = contentPadding, shape = PanelShape,
            colors = ButtonDefaults.filledTonalButtonColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                contentColor = MaterialTheme.colorScheme.onSurface,
            ),
        ) { content() }
        ButtonKind.Outlined -> OutlinedButton(
            onClick, shaped, enabled, interactionSource = source, contentPadding = contentPadding, shape = PanelShape,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            colors = ButtonDefaults.outlinedButtonColors(),
        ) { content() }
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier.fillMaxWidth().padding(top = Space.gap), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
fun LabelValue(label: String, value: String, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        Text(value, style = MaterialTheme.typography.bodyMedium.merge(NumericStyle))
    }
}
