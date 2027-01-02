package com.brainage04.liftlog.domain

import com.brainage04.liftlog.model.BodyEntry
import kotlin.math.roundToInt

enum class BodyMetric(val label: String, val unit: String) {
    Weight("Weight", "kg"),
    Waist("Waist", "cm"),
    Shoulders("Shoulders", "cm"),
    Chest("Chest", "cm"),
    Arms("Arms flexed", "cm");

    fun of(entry: BodyEntry): Double? = when (this) {
        Weight -> entry.weightKg
        Waist -> entry.waistCm
        Shoulders -> entry.shouldersCm
        Chest -> entry.chestCm
        Arms -> entry.armsCm
    }
}

/** The average of each metric over one week (Monday to Sunday). [change] is the difference to the previous week that had the metric. */
class WeekSummary(val monday: String, val averages: Map<BodyMetric, Double>, val change: Map<BodyMetric, Double>)

object BodyWeeks {
    /** Newest week first. */
    fun summarise(entries: List<BodyEntry>): List<WeekSummary> {
        val byWeek = entries.groupBy { IsoDate.mondayOf(it.date) ?: it.date }.toSortedMap()
        val lastSeen = HashMap<BodyMetric, Double>()
        val weeks = byWeek.map { (monday, group) ->
            val averages = BodyMetric.entries.mapNotNull { metric ->
                group.mapNotNull(metric::of).takeIf { it.isNotEmpty() }?.let { values -> metric to values.average() }
            }.toMap()
            val change = averages.mapNotNull { (metric, value) -> lastSeen[metric]?.let { metric to value - it } }.toMap()
            lastSeen.putAll(averages)
            WeekSummary(monday, averages, change)
        }
        return weeks.reversed()
    }
}

/** One decimal place, no trailing `.0`. */
fun format1(value: Double): String {
    val scaled = value * 10
    val tenths = if (scaled < 0) -(-scaled).roundToInt() else scaled.roundToInt()
    return if (tenths % 10 == 0) (tenths / 10).toString() else "${tenths / 10.0}"
}

fun formatSigned1(value: Double): String = (if (value >= 0) "+" else "") + format1(value)
