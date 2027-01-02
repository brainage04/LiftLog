package com.brainage04.liftlog.domain

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt

/** The barbell: a 20 kg bar and its plates (2x1.25, 2x2.5, 4x5, 2x10, 4x20 kg, so half of each per side). */
object Plates {
    const val BAR_KG = 20.0

    /** Plate weight and how many of them fit on one side. Heaviest first. */
    private val perSideStock = listOf(20.0 to 2, 10.0 to 1, 5.0 to 2, 2.5 to 1, 1.25 to 1)

    val minTotalKg: Double = BAR_KG
    val maxTotalKg: Double = BAR_KG + 2 * perSideStock.sumOf { (kg, count) -> kg * count }

    /** Smallest barbell jump: 1.25 kg on each side. */
    val smallestJumpKg: Double = 2 * perSideStock.last().first

    private val loadouts: Map<Int, List<Double>> = buildMap {
        // Fewest plates wins; every loadout lists plates from the heaviest down.
        fun walk(index: Int, chosen: List<Double>) {
            if (index == perSideStock.size) {
                val key = key(chosen.sum())
                val best = get(key)
                if (best == null || chosen.size < best.size) put(key, chosen)
                return
            }
            val (kg, max) = perSideStock[index]
            for (count in 0..max) walk(index + 1, chosen + List(count) { kg })
        }
        walk(0, emptyList())
    }

    private fun key(perSideKg: Double) = (perSideKg * 100).roundToInt()

    /** Plates for one side, heaviest first, or null when [totalKg] cannot be built from the inventory. */
    fun perSide(totalKg: Double): List<Double>? {
        if (!totalKg.isFinite() || totalKg < BAR_KG) return null
        val perSideKg = (totalKg - BAR_KG) / 2
        val hundredths = key(perSideKg)
        if (abs(perSideKg - hundredths / 100.0) > 1e-9) return null
        return loadouts[hundredths]
    }

    /** `bar only`, `20 + 10 + 2.5`, or null. */
    fun describe(totalKg: Double): String? {
        val plates = perSide(totalKg) ?: return null
        return if (plates.isEmpty()) "bar only" else plates.joinToString(" + ") { formatKg(it) }
    }

    /** Loadable totals just below and just above [totalKg]. */
    fun neighbours(totalKg: Double): Pair<Double?, Double?> {
        val totals = loadouts.keys.map { BAR_KG + 2 * it / 100.0 }.sorted()
        val below = totals.lastOrNull { it < totalKg }
        val above = totals.firstOrNull { it > totalKg }
        return below to above
    }

    /** Badge text for the log screen: the per-side loadout, or the nearest loadable weights. */
    fun badge(totalKg: Double): String {
        describe(totalKg)?.let { return if (it == "bar only") "Bar only" else "Per side: $it" }
        val (below, above) = neighbours(totalKg)
        val options = listOfNotNull(below, above)
        return "Not loadable. Nearest: " + options.joinToString(" or ") { formatKg(it) }.ifEmpty { "none" }
    }
}

/** `20`, `17.5`, `-20`: no trailing `.0`. */
fun formatKg(kg: Double): String {
    val rounded = (kg * 100).roundToInt() / 100.0
    return if (rounded == floor(rounded)) rounded.toLong().toString() else rounded.toString()
}
