package com.brainage04.liftlog.domain

/** A rep range such as `8-12`. A lone number is a range of one. */
data class RepRange(val low: Int, val high: Int) {
    override fun toString() = if (low == high) "$low" else "$low-$high"

    companion object {
        fun parse(text: String): RepRange? {
            val parts = text.trim().split('-', '–', '—').map { it.trim() }
            val numbers = parts.map { it.toIntOrNull() ?: return null }
            return when (numbers.size) {
                1 -> RepRange(numbers[0], numbers[0])
                2 -> if (numbers[0] <= numbers[1]) RepRange(numbers[0], numbers[1]) else null
                else -> null
            }
        }
    }
}

/**
 * Logged reps: `12` is twelve clean reps, `2+4` is two clean reps and four negatives. Only a bare whole number counts
 * as clean for progression, so `2+4` never triggers ADD WEIGHT.
 */
data class Reps(val clean: Int, val negatives: Int) {
    val isClean: Boolean get() = negatives == 0

    fun format(): String = if (negatives == 0) "$clean" else "$clean+$negatives"

    companion object {
        fun parse(text: String?): Reps? {
            if (text == null) return null
            val parts = text.trim().split('+')
            if (parts.size !in 1..2) return null
            fun count(part: String): Int? =
                part.trim().takeIf { it.isNotEmpty() && it.all { ch -> ch in '0'..'9' } }?.toIntOrNull()
            val clean = count(parts[0]) ?: return null
            val negatives = if (parts.size == 2) count(parts[1]) ?: return null else 0
            return Reps(clean, negatives)
        }

        /** True for a bare whole number: the only kind that counts toward ADD WEIGHT. */
        fun isCleanOnly(text: String?): Boolean = text != null && text.trim().let { it.isNotEmpty() && it.all { ch -> ch in '0'..'9' } }
    }
}
