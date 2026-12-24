package com.brainage04.liftlog.domain

/** Calendar dates as `yyyy-MM-dd` strings, converted through days since 1970-01-01 (Howard Hinnant's civil-date algorithms). */
object IsoDate {
    private const val EXCEL_SERIAL_OF_EPOCH = 25569

    fun epochDay(iso: String): Long? {
        val parts = iso.trim().split('-')
        if (parts.size != 3) return null
        val year = parts[0].toIntOrNull() ?: return null
        val month = parts[1].toIntOrNull() ?: return null
        val day = parts[2].toIntOrNull() ?: return null
        if (month !in 1..12 || day !in 1..daysInMonth(year, month)) return null
        val y = if (month <= 2) year - 1 else year
        val era = y.floorDiv(400)
        val yoe = y - era * 400
        val mp = (month + 9) % 12
        val doy = (153 * mp + 2) / 5 + day - 1
        val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
        return era.toLong() * 146097 + doe - 719468
    }

    fun fromEpochDay(epochDay: Long): String {
        val z = epochDay + 719468
        val era = z.floorDiv(146097L)
        val doe = (z - era * 146097).toInt()
        val yoe = (doe - doe / 1460 + doe / 36524 - doe / 146096) / 365
        val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
        val mp = (5 * doy + 2) / 153
        val day = doy - (153 * mp + 2) / 5 + 1
        val month = if (mp < 10) mp + 3 else mp - 9
        val year = yoe + era * 400 + if (month <= 2) 1 else 0
        return "${year.toString().padStart(4, '0')}-${month.toString().padStart(2, '0')}-${day.toString().padStart(2, '0')}"
    }

    /** A date cell in a spreadsheet is the number of days since 1899-12-30. */
    fun fromExcelSerial(serial: Double): String = fromEpochDay(serial.toLong() - EXCEL_SERIAL_OF_EPOCH)

    /** The Monday on or before [iso]; 1970-01-01 was a Thursday. */
    fun mondayOf(iso: String): String? {
        val day = epochDay(iso) ?: return null
        return fromEpochDay(day - (day + 3).mod(7L))
    }

    private fun daysInMonth(year: Int, month: Int): Int = when (month) {
        2 -> if (year % 4 == 0 && (year % 100 != 0 || year % 400 == 0)) 29 else 28
        4, 6, 9, 11 -> 30
        else -> 31
    }
}
