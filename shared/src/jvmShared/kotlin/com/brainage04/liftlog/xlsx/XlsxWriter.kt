package com.brainage04.liftlog.xlsx

import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.abs
import kotlin.math.floor

/** Writes a plain .xlsx: shared strings, two cell styles (default and bold header), frozen header rows and column widths. */
object XlsxWriter {
    private const val MAIN_NS = "http://schemas.openxmlformats.org/spreadsheetml/2006/main"
    private const val REL_NS = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
    private const val HEADER_STYLE = 1
    private const val INTEGER_LIMIT = 1e15

    fun write(sheets: List<Sheet>): ByteArray {
        val strings = LinkedHashMap<String, Int>()
        val sheetXml = sheets.map { sheetXml(it, strings) }
        var stringCount = 0
        for (sheet in sheets) {
            for (row in sheet.rows) {
                for (cell in row) {
                    if (cell.formula == null && cell.number == null && !cell.isBlank) stringCount++
                }
            }
        }
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            fun entry(name: String, content: String) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(content.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
            entry("[Content_Types].xml", contentTypes(sheets.size))
            entry("_rels/.rels", rootRels())
            entry("xl/workbook.xml", workbook(sheets))
            entry("xl/_rels/workbook.xml.rels", workbookRels(sheets.size))
            entry("xl/styles.xml", STYLES)
            entry("xl/sharedStrings.xml", sharedStrings(strings, stringCount))
            sheetXml.forEachIndexed { index, xml -> entry("xl/worksheets/sheet${index + 1}.xml", xml) }
        }
        return out.toByteArray()
    }

    private fun sheetXml(sheet: Sheet, strings: MutableMap<String, Int>): String = buildString {
        append(XML_HEADER)
        append("<worksheet xmlns=\"$MAIN_NS\">")
        append("<sheetViews><sheetView workbookViewId=\"0\"")
        if (sheet.frozenRows > 0) {
            append("><pane ySplit=\"${sheet.frozenRows}\" topLeftCell=\"A${sheet.frozenRows + 1}\" activePane=\"bottomLeft\" state=\"frozen\"/></sheetView>")
        } else {
            append("/>")
        }
        append("</sheetViews><sheetFormatPr defaultRowHeight=\"15\"/>")
        if (sheet.columnWidths.isNotEmpty()) {
            append("<cols>")
            sheet.columnWidths.forEachIndexed { i, width -> append("<col min=\"${i + 1}\" max=\"${i + 1}\" width=\"$width\" customWidth=\"1\"/>") }
            append("</cols>")
        }
        append("<sheetData>")
        sheet.rows.forEachIndexed { rowIndex, row ->
            if (row.isEmpty()) return@forEachIndexed
            append("<row r=\"${rowIndex + 1}\">")
            val style = if (rowIndex < sheet.frozenRows) " s=\"$HEADER_STYLE\"" else ""
            row.forEachIndexed { column, cell ->
                if (cell.isBlank) return@forEachIndexed
                val ref = "${columnLetters(column)}${rowIndex + 1}"
                when {
                    cell.formula != null -> {
                        val formula = escape(cell.formula)
                        when {
                            cell.text != null -> append("<c r=\"$ref\" t=\"str\"$style><f>$formula</f><v>${escape(cell.text)}</v></c>")
                            cell.number != null -> append("<c r=\"$ref\"$style><f>$formula</f><v>${number(cell.number)}</v></c>")
                            else -> append("<c r=\"$ref\" t=\"str\"$style><f>$formula</f><v></v></c>")
                        }
                    }
                    cell.number != null -> append("<c r=\"$ref\"$style><v>${number(cell.number)}</v></c>")
                    else -> {
                        val index = strings.getOrPut(cell.text!!) { strings.size }
                        append("<c r=\"$ref\" t=\"s\"$style><v>$index</v></c>")
                    }
                }
            }
            append("</row>")
        }
        append("</sheetData></worksheet>")
    }

    private fun sharedStrings(strings: Map<String, Int>, count: Int) = buildString {
        append(XML_HEADER)
        append("<sst xmlns=\"$MAIN_NS\" count=\"$count\" uniqueCount=\"${strings.size}\">")
        strings.keys.forEach { append("<si><t xml:space=\"preserve\">${escape(it)}</t></si>") }
        append("</sst>")
    }

    private fun number(value: Double): String =
        if (value == floor(value) && abs(value) < INTEGER_LIMIT) value.toLong().toString() else value.toString()

    private fun columnLetters(index: Int): String {
        var n = index
        val letters = StringBuilder()
        do {
            letters.append('A' + n % 26)
            n = n / 26 - 1
        } while (n >= 0)
        return letters.reverse().toString()
    }

    /** Escapes markup and drops the control characters XML 1.0 cannot hold. */
    private fun escape(text: String): String = buildString(text.length) {
        for (ch in text) {
            when {
                ch == '&' -> append("&amp;")
                ch == '<' -> append("&lt;")
                ch == '>' -> append("&gt;")
                ch == '"' -> append("&quot;")
                ch < ' ' && ch != '\t' && ch != '\n' && ch != '\r' -> Unit
                else -> append(ch)
            }
        }
    }

    private fun contentTypes(sheetCount: Int) = buildString {
        append(XML_HEADER)
        append("<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">")
        append("<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>")
        append("<Default Extension=\"xml\" ContentType=\"application/xml\"/>")
        append("<Override PartName=\"/xl/workbook.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/>")
        append("<Override PartName=\"/xl/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml\"/>")
        append("<Override PartName=\"/xl/sharedStrings.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sharedStrings+xml\"/>")
        for (i in 1..sheetCount) {
            append("<Override PartName=\"/xl/worksheets/sheet$i.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>")
        }
        append("</Types>")
    }

    private fun rootRels() = XML_HEADER +
        "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
        "<Relationship Id=\"rId1\" Type=\"$REL_NS/officeDocument\" Target=\"xl/workbook.xml\"/></Relationships>"

    private fun workbook(sheets: List<Sheet>) = buildString {
        append(XML_HEADER)
        append("<workbook xmlns=\"$MAIN_NS\" xmlns:r=\"$REL_NS\"><sheets>")
        sheets.forEachIndexed { i, sheet -> append("<sheet name=\"${escape(sheet.name)}\" sheetId=\"${i + 1}\" r:id=\"rId${i + 1}\"/>") }
        append("</sheets></workbook>")
    }

    private fun workbookRels(sheetCount: Int) = buildString {
        append(XML_HEADER)
        append("<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">")
        for (i in 1..sheetCount) append("<Relationship Id=\"rId$i\" Type=\"$REL_NS/worksheet\" Target=\"worksheets/sheet$i.xml\"/>")
        append("<Relationship Id=\"rId${sheetCount + 1}\" Type=\"$REL_NS/styles\" Target=\"styles.xml\"/>")
        append("<Relationship Id=\"rId${sheetCount + 2}\" Type=\"$REL_NS/sharedStrings\" Target=\"sharedStrings.xml\"/>")
        append("</Relationships>")
    }

    private const val XML_HEADER = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n"

    private val STYLES = XML_HEADER +
        "<styleSheet xmlns=\"$MAIN_NS\">" +
        "<fonts count=\"2\"><font><sz val=\"11\"/><name val=\"Calibri\"/></font><font><b/><sz val=\"11\"/><name val=\"Calibri\"/></font></fonts>" +
        "<fills count=\"3\"><fill><patternFill patternType=\"none\"/></fill><fill><patternFill patternType=\"gray125\"/></fill>" +
        "<fill><patternFill patternType=\"solid\"><fgColor rgb=\"FFD9EAD3\"/><bgColor indexed=\"64\"/></patternFill></fill></fills>" +
        "<borders count=\"1\"><border><left/><right/><top/><bottom/><diagonal/></border></borders>" +
        "<cellStyleXfs count=\"1\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\"/></cellStyleXfs>" +
        "<cellXfs count=\"2\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\"/>" +
        "<xf numFmtId=\"0\" fontId=\"1\" fillId=\"2\" borderId=\"0\" xfId=\"0\" applyFont=\"1\" applyFill=\"1\"/></cellXfs>" +
        "<cellStyles count=\"1\"><cellStyle name=\"Normal\" xfId=\"0\" builtinId=\"0\"/></cellStyles></styleSheet>"
}
