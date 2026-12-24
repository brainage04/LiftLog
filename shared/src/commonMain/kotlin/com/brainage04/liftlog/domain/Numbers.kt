package com.brainage04.liftlog.domain

/** Kotlin also reads "NaN" and "Infinity" as numbers, and the log's JSON cannot hold those. */
fun String.toFiniteDoubleOrNull(): Double? = toDoubleOrNull()?.takeIf { it.isFinite() }
