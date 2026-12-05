package com.example.data.service

import android.content.Context
import android.net.Uri
import android.util.Xml
import com.example.data.model.EmailStatus
import com.example.data.model.Lead
import org.xmlpull.v1.XmlPullParser
import java.io.BufferedReader
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.io.InputStreamReader
import java.util.zip.ZipInputStream

data class ParsedImportResult(
    val leads: List<Lead>,
    val duplicateCount: Int,
    val invalidEmailCount: Int,
    val warnings: List<String> = emptyList()
)

object LeadParser {

    private val EMAIL_REGEX = Regex(
        "^[A-Za-z0-9._%+\\-]+@[A-Za-z0-9.\\-]+\\.[A-Za-z]{2,}$"
    )

    fun isValidEmail(email: String): Boolean {
        val cleaned = email.trim()
        return cleaned.length in 5..254 &&
            !cleaned.contains('\r') &&
            !cleaned.contains('\n') &&
            EMAIL_REGEX.matches(cleaned)
    }

    fun normalizeEmail(email: String): String = email.trim().lowercase()

    fun parseUri(
        context: Context,
        uri: Uri,
        fileNameHint: String,
        existingEmails: Set<String>
    ): ParsedImportResult {
        val lowerName = fileNameHint.lowercase()
        val mimeType = context.contentResolver.getType(uri).orEmpty().lowercase()
        return context.contentResolver.openInputStream(uri)?.use { stream ->
            if (lowerName.endsWith(".xlsx") || mimeType.contains("spreadsheetml")) {
                val rows = readXlsxRows(stream)
                rowsToImportResult(rows, existingEmails)
            } else {
                val content = BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).readText()
                parseRawText(content, existingEmails)
            }
        } ?: ParsedImportResult(emptyList(), 0, 0, listOf("Could not open selected file."))
    }

    fun parseRawText(raw: String, existingEmails: Set<String>): ParsedImportResult {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) {
            return ParsedImportResult(emptyList(), 0, 0, listOf("No lead data provided."))
        }

        // Detect key-value block format (e.g. "Business Name: ABC Restaurant\nEmail: abc@example.com")
        val lines = trimmed.lines()
        val keyValueHits = lines.count { line ->
            val colonIdx = line.indexOf(':')
            colonIdx in 2..25 && line.substring(0, colonIdx).lowercase().let { key ->
                key.contains("business") || key.contains("name") || key.contains("email") ||
                    key.contains("location") || key.contains("category") || key.contains("phone") ||
                    key.contains("website") || key.contains("address")
            }
        }

        if (keyValueHits >= 2 && !lines.first().contains(',')) {
            return parseKeyValueBlocks(lines, existingEmails)
        }

        // Otherwise parse as CSV or TSV table
        val delimiter = detectDelimiter(lines.first())
        val rows = parseDelimitedRows(trimmed, delimiter)
        return rowsToImportResult(rows, existingEmails)
    }

    private fun parseKeyValueBlocks(
        lines: List<String>,
        existingEmails: Set<String>
    ): ParsedImportResult {
        val rawLeads = mutableListOf<Lead>()
        var businessName = ""
        var email = ""
        var phone = ""
        var website = ""
        var address = ""
        var location = ""
        var category = ""

        fun flushCurrent() {
            if (businessName.isNotBlank() || email.isNotBlank()) {
                rawLeads.add(
                    Lead(
                        businessName = businessName.ifBlank { email.substringBefore('@') },
                        email = normalizeEmail(email),
                        phone = phone.trim(),
                        website = website.trim(),
                        address = address.trim(),
                        location = location.trim(),
                        category = category.trim()
                    )
                )
            }
            businessName = ""
            email = ""
            phone = ""
            website = ""
            address = ""
            location = ""
            category = ""
        }

        for (rawLine in lines) {
            val line = rawLine.trim()
            if (line.isBlank() || line == "---") {
                flushCurrent()
                continue
            }
            val colonIdx = line.indexOf(':')
            if (colonIdx <= 0) continue
            val key = line.substring(0, colonIdx).trim().lowercase()
            val value = line.substring(colonIdx + 1).trim()
            when {
                key.contains("business") || key == "company" || key == "name" -> {
                    if (businessName.isNotBlank()) flushCurrent()
                    businessName = value
                }
                key.contains("email") || key == "mail" -> email = value
                key.contains("phone") || key.contains("mobile") || key.contains("tel") -> phone = value
                key.contains("web") || key.contains("url") || key.contains("site") -> website = value
                key.contains("address") || key.contains("street") -> address = value
                key.contains("location") || key.contains("city") || key.contains("region") -> location = value
                key.contains("category") || key.contains("industry") || key.contains("type") -> category = value
            }
        }
        flushCurrent()

        return finalizeLeads(rawLeads, existingEmails)
    }

    private fun detectDelimiter(firstLine: String): Char {
        val tabs = firstLine.count { it == '\t' }
        val commas = firstLine.count { it == ',' }
        val semis = firstLine.count { it == ';' }
        return when {
            tabs > commas && tabs > semis -> '\t'
            semis > commas -> ';'
            else -> ','
        }
    }

    private fun parseDelimitedRows(text: String, delimiter: Char): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        val currentRow = mutableListOf<String>()
        val cell = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < text.length) {
            val c = text[i]
            when {
                c == '"' -> {
                    if (inQuotes && i + 1 < text.length && text[i + 1] == '"') {
                        cell.append('"')
                        i++
                    } else {
                        inQuotes = !inQuotes
                    }
                }
                c == delimiter && !inQuotes -> {
                    currentRow.add(cell.toString().trim())
                    cell.clear()
                }
                (c == '\n' || c == '\r') && !inQuotes -> {
                    if (c == '\r' && i + 1 < text.length && text[i + 1] == '\n') i++
                    currentRow.add(cell.toString().trim())
                    cell.clear()
                    if (currentRow.any { it.isNotBlank() }) {
                        rows.add(currentRow.toList())
                    }
                    currentRow.clear()
                }
                else -> cell.append(c)
            }
            i++
        }
        if (cell.isNotEmpty() || currentRow.isNotEmpty()) {
            currentRow.add(cell.toString().trim())
            if (currentRow.any { it.isNotBlank() }) {
                rows.add(currentRow.toList())
            }
        }
        return rows
    }

    private fun rowsToImportResult(
        rows: List<List<String>>,
        existingEmails: Set<String>
    ): ParsedImportResult {
        if (rows.isEmpty()) {
            return ParsedImportResult(emptyList(), 0, 0, listOf("File contains no rows."))
        }

        val firstRowLower = rows.first().map { it.trim().lowercase() }
        val hasHeader = firstRowLower.any {
            it.contains("business") || it.contains("company") || it == "name" ||
                it.contains("email") || it.contains("category") || it.contains("location")
        }

        val nameIdx: Int
        val emailIdx: Int
        val phoneIdx: Int
        val websiteIdx: Int
        val addressIdx: Int
        val locationIdx: Int
        val categoryIdx: Int
        val dataRows: List<List<String>>

        if (hasHeader) {
            nameIdx = firstRowLower.indexOfFirst { it.contains("business") || it.contains("company") || it == "name" }
            emailIdx = firstRowLower.indexOfFirst { it.contains("email") || it == "mail" }
            phoneIdx = firstRowLower.indexOfFirst { it.contains("phone") || it.contains("mobile") || it.contains("tel") }
            websiteIdx = firstRowLower.indexOfFirst { it.contains("web") || it.contains("url") || it.contains("site") }
            addressIdx = firstRowLower.indexOfFirst { it.contains("address") || it.contains("street") }
            locationIdx = firstRowLower.indexOfFirst { it.contains("location") || it.contains("city") || it.contains("state") }
            categoryIdx = firstRowLower.indexOfFirst { it.contains("category") || it.contains("industry") || it.contains("niche") }
            dataRows = rows.drop(1)
        } else {
            // Default positional order: Business Name, Email, Location, Category, Phone, Website, Address
            nameIdx = 0
            emailIdx = 1
            locationIdx = 2
            categoryIdx = 3
            phoneIdx = 4
            websiteIdx = 5
            addressIdx = 6
            dataRows = rows
        }

        val parsed = dataRows.mapNotNull { row ->
            fun col(idx: Int): String = if (idx in row.indices) row[idx].trim() else ""
            val name = col(if (nameIdx >= 0) nameIdx else 0)
            var email = col(emailIdx)
            if (email.isBlank()) {
                email = row.firstOrNull { it.contains("@") && it.contains(".") }.orEmpty().trim()
            }
            if (name.isBlank() && email.isBlank()) return@mapNotNull null

            Lead(
                businessName = name.ifBlank { email.substringBefore('@') },
                email = normalizeEmail(email),
                phone = col(phoneIdx),
                website = col(websiteIdx),
                address = col(addressIdx),
                location = col(locationIdx),
                category = col(categoryIdx)
            )
        }

        return finalizeLeads(parsed, existingEmails)
    }

    private fun finalizeLeads(
        rawLeads: List<Lead>,
        existingEmails: Set<String>
    ): ParsedImportResult {
        val seenEmails = existingEmails.map { normalizeEmail(it) }.filter { it.isNotBlank() }.toMutableSet()
        var dupCount = 0
        var invalidCount = 0
        val warnings = mutableListOf<String>()

        val processed = rawLeads.map { lead ->
            val normalized = normalizeEmail(lead.email)
            val validEmail = normalized.isNotBlank() && isValidEmail(normalized)
            if (normalized.isNotBlank() && !validEmail) {
                invalidCount++
            }
            val isDuplicate = normalized.isNotBlank() && !seenEmails.add(normalized)
            if (isDuplicate) dupCount++

            lead.copy(
                businessName = lead.businessName.trim().take(200),
                email = normalized.take(254),
                duplicateFlag = isDuplicate,
                duplicateOfEmail = if (isDuplicate) normalized else "",
                emailStatus = if (isDuplicate) EmailStatus.DUPLICATE.name else EmailStatus.PENDING.name
            )
        }

        if (dupCount > 0) {
            warnings.add("$dupCount duplicate email(s) flagged and blocked from sending.")
        }
        if (invalidCount > 0) {
            warnings.add("$invalidCount lead(s) have invalid email syntax and will be skipped when sending.")
        }

        return ParsedImportResult(
            leads = processed,
            duplicateCount = dupCount,
            invalidEmailCount = invalidCount,
            warnings = warnings
        )
    }

    /**
     * Native lightweight OOXML (.xlsx) workbook reader using built-in ZipInputStream + XmlPullParser.
     */
    private fun readXlsxRows(inputStream: InputStream): List<List<String>> {
        val sharedStrings = mutableListOf<String>()
        var sheetXmlBytes: ByteArray? = null
        var sharedStringsBytes: ByteArray? = null

        ZipInputStream(inputStream).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                val name = entry.name.lowercase()
                when {
                    name == "xl/sharedstrings.xml" -> sharedStringsBytes = zip.readBytes()
                    name == "xl/worksheets/sheet1.xml" -> sheetXmlBytes = zip.readBytes()
                    sheetXmlBytes == null && name.startsWith("xl/worksheets/sheet") && name.endsWith(".xml") -> {
                        sheetXmlBytes = zip.readBytes()
                    }
                }
                zip.closeEntry()
                entry = zip.nextEntry
            }
        }

        sharedStringsBytes?.let { bytes ->
            val parser = Xml.newPullParser()
            parser.setInput(ByteArrayInputStream(bytes), "UTF-8")
            var event = parser.eventType
            var insideSi = false
            val sb = StringBuilder()
            while (event != XmlPullParser.END_DOCUMENT) {
                when (event) {
                    XmlPullParser.START_TAG -> {
                        if (parser.name == "si") {
                            insideSi = true
                            sb.clear()
                        } else if (insideSi && parser.name == "t") {
                            sb.append(parser.nextText())
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        if (parser.name == "si") {
                            sharedStrings.add(sb.toString())
                            insideSi = false
                        }
                    }
                }
                event = parser.next()
            }
        }

        val sheetBytes = sheetXmlBytes ?: return emptyList()
        val rows = mutableListOf<List<String>>()
        val parser = Xml.newPullParser()
        parser.setInput(ByteArrayInputStream(sheetBytes), "UTF-8")
        var event = parser.eventType
        var currentRow = mutableListOf<Pair<Int, String>>()
        var currentCellType = ""
        var currentColIdx = 0

        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (parser.name) {
                        "row" -> currentRow = mutableListOf()
                        "c" -> {
                            currentCellType = parser.getAttributeValue(null, "t").orEmpty()
                            val ref = parser.getAttributeValue(null, "r").orEmpty()
                            currentColIdx = columnRefToIndex(ref, currentRow.size)
                        }
                        "v" -> {
                            val rawVal = parser.nextText()
                            val value = if (currentCellType == "s") {
                                rawVal.toIntOrNull()?.let { sharedStrings.getOrNull(it) }.orEmpty()
                            } else {
                                rawVal
                            }
                            currentRow.add(currentColIdx to value.trim())
                        }
                        "t" -> {
                            if (currentCellType == "inlineStr") {
                                currentRow.add(currentColIdx to parser.nextText().trim())
                            }
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    if (parser.name == "row" && currentRow.isNotEmpty()) {
                        val maxCol = currentRow.maxOf { it.first }
                        val dense = MutableList(maxCol + 1) { "" }
                        currentRow.forEach { (col, text) ->
                            if (col in dense.indices) dense[col] = text
                        }
                        if (dense.any { it.isNotBlank() }) {
                            rows.add(dense)
                        }
                    }
                }
            }
            event = parser.next()
        }
        return rows
    }

    private fun columnRefToIndex(ref: String, fallback: Int): Int {
        val letters = ref.takeWhile { it.isLetter() }.uppercase()
        if (letters.isEmpty()) return fallback
        var idx = 0
        for (ch in letters) {
            idx = idx * 26 + (ch - 'A' + 1)
        }
        return (idx - 1).coerceAtLeast(0)
    }
}
