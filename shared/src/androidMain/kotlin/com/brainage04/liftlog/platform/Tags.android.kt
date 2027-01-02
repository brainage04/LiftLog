package com.brainage04.liftlog.platform

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId

@OptIn(ExperimentalComposeUiApi::class)
actual fun Modifier.exposeTags(): Modifier = semantics { testTagsAsResourceId = true }

internal actual fun elapsedMillis(): Long = android.os.SystemClock.elapsedRealtime()
