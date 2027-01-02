package com.brainage04.liftlog.platform

import androidx.compose.ui.Modifier

actual fun Modifier.exposeTags(): Modifier = this

internal actual fun elapsedMillis(): Long = java.util.concurrent.TimeUnit.NANOSECONDS.toMillis(System.nanoTime())
