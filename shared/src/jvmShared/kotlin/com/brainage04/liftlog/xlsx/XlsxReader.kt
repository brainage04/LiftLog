package com.brainage04.liftlog.xlsx

import com.brainage04.liftlog.domain.toFiniteDoubleOrNull
import com.brainage04.liftlog.platform.discardAtMost
import com.brainage04.liftlog.platform.readAtMost
import com.brainage04.liftlog.platform.xmlParserTakesSecurityFeatures
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.StringReader
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.util.zip.ZipException
import java.util.zip.ZipInputStream
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilder
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element
import org.w3c.dom.Node
import org.xml.sax.InputSource
import org.xml.sax.SAXException

private const val BYTES_PER_MIB = 1024 * 1024
private const val MAX_PART_BYTES = 32 * BYTES_PER_MIB
private const val MAX_TOTAL_BYTES = 64L * BYTES_PER_MIB
private const val MAX_PART_DEPTH = 3
private const val MAX_ROWS = 100_000
private const val MAX_COLUMNS = 64
private const val MAX_ENTRIES = 256
private const val MAX_SHEETS = 16
private const val MAX_CELLS = 200_000
private val TRUE_VALUES = setOf("1", "true")
private const val BYTE_ORDER_MARK = '\uFEFF'
private val ENCODING_DECLARATION = Regex("encoding\\s*=\\s*[\"']([^\"']*)[\"']")

/** Cells read so far in the whole workbook, so many small sheets cannot add up to more than one large one. */
private class CellBudget {
    var used = 0
}

/** Reads the cached value and the formula text, if any, of every cell in every sheet of an .xlsx file. Formulas are not evaluated. */
object XlsxReader {
    fun read(bytes: ByteArray): List<Sheet> {
        if (bytes.size > MAX_XLSX_BYTES) throw ImportException("The file is larger than ${MAX_XLSX_BYTES / BYTES_PER_MIB} MiB, which is too big for a workout log")
        val parts = unzip(bytes)
        val workbook = parse(parts["xl/workbook.xml"] ?: throw ImportException("Not an .xlsx file: xl/workbook.xml is missing"))
        if (elements(workbook, "workbookPr").any { it.getAttribute("date1904").trim().lowercase() in TRUE_VALUES }) {
            throw ImportException("The workbook uses the 1904 date system. Save it with the 1900 date system (Excel: File > Options > Advanced).")
        }
        val rels = parse(parts["xl/_rels/workbook.xml.rels"] ?: throw ImportException("Not an .xlsx file: xl/_rels/workbook.xml.rels is missing"))
        val targets = elements(rels, "Relationship").associate { it.getAttribute("Id") to it.getAttribute("Target") }
        val strings = parts["xl/sharedStrings.xml"]?.let { sharedStrings(parse(it)) } ?: emptyList()
        val cells = CellBudget()
        val sheetElements = elements(workbook, "sheet")
        if (sheetElements.size > MAX_SHEETS) throw ImportException("The workbook has more than $MAX_SHEETS sheets")
        return sheetElements.map { sheet ->
            val name = sheet.getAttribute("name")
            val relId = sheet.getAttribute("r:id")
            val target = targets[relId] ?: throw ImportException("Sheet '$name' has no relationship $relId")
            val path = if (target.startsWith("/")) target.removePrefix("/") else "xl/$target"
            val xml = parts[path] ?: throw ImportException("Sheet '$name' points at $path, which is not in the file")
            Sheet(name, rows(parse(xml), strings, name, cells))
        }
    }

    private fun unzip(bytes: ByteArray): Map<String, ByteArray> {
        val parts = HashMap<String, ByteArray>()
        var total = 0L
        var entries = 0
        try {
            ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    if (++entries > MAX_ENTRIES) throw ImportException("Not a workout log: the archive holds more than $MAX_ENTRIES parts")
                    val wanted = entry.name.startsWith("xl/") && entry.name.count { it == '/' } <= MAX_PART_DEPTH
                    // An entry that is not read is still inflated to reach the next one, so it counts against the same limits.
                    val content = if (wanted) zip.readAtMost(MAX_PART_BYTES) else null
                    val size = content?.size?.toLong() ?: zip.discardAtMost(MAX_PART_BYTES)
                    total += size
                    if (size > MAX_PART_BYTES) {
                        throw ImportException("Not a workout log: ${entry.name} expands to more than ${MAX_PART_BYTES / BYTES_PER_MIB} MiB")
                    }
                    if (total > MAX_TOTAL_BYTES) {
                        throw ImportException("Not a workout log: the archive expands to more than ${MAX_TOTAL_BYTES / BYTES_PER_MIB} MiB")
                    }
                    if (content != null) parts[entry.name] = content
                }
            }
        } catch (e: ZipException) {
            throw ImportException("Not an .xlsx file: ${e.message}")
        } catch (e: IOException) {
            throw ImportException("Not an .xlsx file: ${e.message}")
        }
        if (parts.isEmpty()) throw ImportException("Not an .xlsx file: the zip archive is empty")
        return parts
    }

    private fun parse(bytes: ByteArray): Element {
        val text = decodeUtf8(bytes)
        // Excel never writes a DOCTYPE. Refusing one keeps entity declarations out on Android, whose parser cannot be configured.
        // Where it can, the builder refuses them too.
        if (text.contains("<!DOCTYPE", ignoreCase = true)) {
            throw ImportException("Unreadable XML in the .xlsx file: a document type declaration is not allowed")
        }
        return parseDocument(text)
    }

    /**
     * Excel writes UTF-8. The bytes are decoded strictly once, here, and the parser reads those characters, so no encoding
     * (UTF-16, UTF-32, EBCDIC) can hide a DOCTYPE from the scan and no declaration can switch the parser to another one.
     * A declared encoding other than UTF-8 is refused rather than ignored.
     */
    private fun decodeUtf8(bytes: ByteArray): String {
        val decoder = Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
        val text = try {
            decoder.decode(ByteBuffer.wrap(bytes)).toString().removePrefix(BYTE_ORDER_MARK.toString())
        } catch (e: CharacterCodingException) {
            throw ImportException("Unreadable XML in the .xlsx file: only UTF-8 text is accepted")
        }
        val declaration = if (text.startsWith("<?xml")) text.substring(0, text.indexOf("?>").takeIf { it >= 0 } ?: text.length) else ""
        val declared = ENCODING_DECLARATION.find(declaration)?.groupValues?.get(1)
        if ('\u0000' in text || (declared != null && !declared.equals("UTF-8", ignoreCase = true))) {
            throw ImportException("Unreadable XML in the .xlsx file: only UTF-8 text is accepted")
        }
        return text
    }

    private fun parseDocument(text: String) = try {
        newBuilder().parse(InputSource(StringReader(text))).documentElement
    } catch (e: SAXException) {
        throw ImportException("Unreadable XML in the .xlsx file: ${e.message}")
    }

    private fun newBuilder(): DocumentBuilder {
        val factory = DocumentBuilderFactory.newInstance()
        if (xmlParserTakesSecurityFeatures) {
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true)
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
            factory.setFeature("http://xml.org/sax/features/external-general-entities", false)
            factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false)
            factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false)
            factory.isXIncludeAware = false
        }
        return factory.newDocumentBuilder()
    }

    private fun elements(root: Element, tag: String): List<Element> {
        val nodes = root.getElementsByTagName(tag)
        return List(nodes.length) { nodes.item(it) as Element }
    }

    private fun children(parent: Element, tag: String): List<Element> {
        val result = ArrayList<Element>()
        var node: Node? = parent.firstChild
        while (node != null) {
            if (node is Element && node.tagName == tag) result += node
            node = node.nextSibling
        }
        return result
    }

    // Rich text splits a string into runs; phonetic hints (rPh) are not part of the text.
    private fun sharedStrings(root: Element): List<String> = elements(root, "si").map(::richText)

    private fun richText(element: Element): String = buildString {
        fun walk(node: Node) {
            var child: Node? = node.firstChild
            while (child != null) {
                if (child is Element) {
                    when (child.tagName) {
                        "t" -> append(child.textContent)
                        "rPh" -> Unit
                        else -> walk(child)
                    }
                }
                child = child.nextSibling
            }
        }
        walk(element)
    }

    private fun rows(sheet: Element, strings: List<String>, sheetName: String, budget: CellBudget): List<List<Cell>> {
        val byRow = HashMap<Int, List<Cell>>()
        var lastRowNumber = 0
        var maxRow = 0
        for (row in elements(sheet, "row")) {
            val rawRow = row.getAttribute("r").trim()
            val rowNumber = if (rawRow.isEmpty()) lastRowNumber + 1 else rawRow.toIntOrNull()
                ?: throw ImportException("$sheetName has a bad row reference '$rawRow'")
            if (rowNumber < 1) throw ImportException("$sheetName has a bad row reference '$rawRow'")
            if (rowNumber > MAX_ROWS) throw ImportException("$sheetName has a row beyond row $MAX_ROWS")
            if (byRow.containsKey(rowNumber)) throw ImportException("$sheetName has more than one row $rowNumber")
            lastRowNumber = rowNumber
            val cells = ArrayList<Cell>()
            val seenColumns = HashSet<Int>()
            var nextColumn = 0
            for (c in children(row, "c")) {
                val rawCell = c.getAttribute("r").trim()
                val column = if (rawCell.isEmpty()) nextColumn else columnIndex(rawCell)
                    ?: throw ImportException("$sheetName row $rowNumber: bad cell reference '$rawCell'")
                if (column >= MAX_COLUMNS) throw ImportException("$sheetName has a cell beyond column $MAX_COLUMNS")
                if (!seenColumns.add(column)) throw ImportException("$sheetName row $rowNumber: cell ${columnLetters(column)} appears twice")
                while (cells.size <= column) cells += Cell.BLANK
                if (++budget.used > MAX_CELLS) throw ImportException("The workbook has more than $MAX_CELLS cells")
                val ref = if (rawCell.isNotEmpty()) rawCell else "${columnLetters(column)}$rowNumber"
                cells[column] = cell(c, strings, sheetName, ref)
                nextColumn = maxOf(nextColumn, column + 1)
            }
            byRow[rowNumber] = cells
            if (rowNumber > maxRow) maxRow = rowNumber
        }
        return ArrayList<List<Cell>>(maxRow).apply {
            for (rowNumber in 1..maxRow) add(byRow[rowNumber] ?: emptyList())
        }
    }

    private fun cell(c: Element, strings: List<String>, sheetName: String, ref: String): Cell {
        val value = cellValue(c, strings, sheetName, ref)
        val formula = children(c, "f").firstOrNull()?.textContent?.takeIf { it.isNotBlank() }
        return if (formula == null) value else value.withFormula(formula)
    }

    private fun cellValue(c: Element, strings: List<String>, sheetName: String, ref: String): Cell {
        val type = c.getAttribute("t")
        val v = children(c, "v").firstOrNull()?.textContent
        return when (type) {
            "s" -> Cell.text(strings.getOrNull(v?.trim()?.toIntOrNull() ?: -1) ?: throw ImportException("$sheetName $ref: bad shared string index '$v'"))
            "inlineStr" -> Cell.text(children(c, "is").firstOrNull()?.let(::richText))
            "str" -> Cell.text(v)
            "b" -> Cell.number(v?.trim()?.toFiniteDoubleOrNull())
            "e" -> Cell.BLANK
            "d" -> {
                val raw = v?.trim()
                Cell.text(if (raw != null && raw.length > 10 && (raw[10] == 'T' || raw[10] == 't')) raw.substring(0, 10) else raw)
            }
            else -> if (v.isNullOrBlank()) Cell.BLANK else Cell.number(v.trim().toFiniteDoubleOrNull() ?: throw ImportException("$sheetName $ref: '$v' is not a number"))
        }
    }

    private fun columnLetters(index: Int): String {
        var n = index
        val letters = StringBuilder()
        do {
            letters.append('A' + n % 26)
            n = n / 26 - 1
        } while (n >= 0)
        return letters.reverse().toString()
    }

    /** `A` is 0, `B` is 1, `AA` is 26; null when [ref] is not an A1-style reference. */
    private fun columnIndex(ref: String): Int? {
        var index = 0
        var i = 0
        while (i < ref.length && ref[i].isLetter()) {
            val ch = ref[i].uppercaseChar()
            if (ch < 'A' || ch > 'Z') return null
            if (index > MAX_COLUMNS) return MAX_COLUMNS
            index = index * 26 + (ch - 'A' + 1)
            i++
        }
        if (i == 0) return null
        for (j in i until ref.length) if (!ref[j].isDigit()) return null
        return if (index > MAX_COLUMNS) MAX_COLUMNS else index - 1
    }
}
