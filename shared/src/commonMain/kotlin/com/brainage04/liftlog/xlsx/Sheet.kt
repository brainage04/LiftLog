package com.brainage04.liftlog.xlsx

/** One spreadsheet cell: text, a number, or a formula with its last computed value. Blank when everything is null. */
class Cell private constructor(val text: String?, val number: Double?, val formula: String?) {
    val isBlank: Boolean get() = text == null && number == null && formula == null

    /** The same cell as a plain value: a formula with no result reads as blank. */
    fun valueOnly(): Cell = when {
        formula == null -> this
        text.isNullOrEmpty() && number == null -> BLANK
        else -> Cell(text, number, null)
    }

    /** This value cell with the formula that produced it. */
    fun withFormula(formula: String): Cell = Cell(text, number, formula)

    override fun equals(other: Any?) = other is Cell && text == other.text && number == other.number && formula == other.formula
    override fun hashCode() = 31 * (31 * (text?.hashCode() ?: 0) + (number?.hashCode() ?: 0)) + (formula?.hashCode() ?: 0)
    override fun toString() = "Cell(${formula?.let { "=$it " } ?: ""}${text ?: number})"

    companion object {
        val BLANK = Cell(null, null, null)
        fun text(value: String?): Cell = if (value.isNullOrEmpty()) BLANK else Cell(value, null, null)
        fun number(value: Double?): Cell = if (value == null) BLANK else Cell(null, value, null)
        fun formula(formula: String, cachedText: String?): Cell = Cell(cachedText ?: "", null, formula)
    }
}

class Sheet(val name: String, val rows: List<List<Cell>>, val columnWidths: List<Double> = emptyList(), val frozenRows: Int = 0)

/** The workbook cannot be read as a LiftLog file. The message names the sheet, row and cell. */
class ImportException(message: String) : Exception(message)

/** Workbooks larger than this are refused. A year of this log is well under 1 MiB. */
const val MAX_XLSX_BYTES = 16 * 1024 * 1024
