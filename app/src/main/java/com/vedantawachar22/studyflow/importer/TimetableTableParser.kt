package com.vedantawachar22.studyflow.importer

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Xml
import com.vedantawachar22.studyflow.data.ParsedClassRow
import com.vedantawachar22.studyflow.data.StudyTime
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.util.Locale
import java.util.zip.ZipInputStream
import kotlin.math.roundToInt

data class TimetableImportResult(
    val fileName: String,
    val rows: List<ParsedClassRow>,
    val warnings: List<String> = emptyList()
)

object TimetableTableParser {

    private val SKIP_CELL_TOKENS = setOf(
        "break", "short break", "sb", "lunch", "lunch break", "lb",
        "recess", "free", "-", "--", "—", "n/a", "na", "nil", "blank", "holiday"
    )

    private val DAY_PATTERNS = listOf(
        Regex("""\b(monday|mon)\b""", RegexOption.IGNORE_CASE) to 1,
        Regex("""\b(tuesday|tues|tue)\b""", RegexOption.IGNORE_CASE) to 2,
        Regex("""\b(wednesday|wed)\b""", RegexOption.IGNORE_CASE) to 3,
        Regex("""\b(thursday|thurs|thur|thu)\b""", RegexOption.IGNORE_CASE) to 4,
        Regex("""\b(friday|fri)\b""", RegexOption.IGNORE_CASE) to 5,
        Regex("""\b(saturday|sat)\b""", RegexOption.IGNORE_CASE) to 6,
        Regex("""\b(sunday|sun)\b""", RegexOption.IGNORE_CASE) to 7
    )

    fun parseFromUri(context: Context, uri: Uri): TimetableImportResult {
        val fileName = resolveFileName(context, uri) ?: "timetable"
        val lowerName = fileName.lowercase(Locale.ROOT)
        val mime = context.contentResolver.getType(uri)?.lowercase(Locale.ROOT).orEmpty()

        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: return TimetableImportResult(fileName, emptyList(), listOf("Could not open the selected file."))

        if (bytes.isEmpty()) {
            return TimetableImportResult(fileName, emptyList(), listOf("The selected file is empty."))
        }

        val isZip = bytes.size >= 4 && bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte()
        val grid: List<List<String>> = when {
            lowerName.endsWith(".xlsx") || isZip -> {
                val parsed = parseXlsx(ByteArrayInputStream(bytes))
                if (parsed.isEmpty()) {
                    return TimetableImportResult(
                        fileName,
                        emptyList(),
                        listOf("No readable worksheet rows found in $fileName.")
                    )
                }
                parsed
            }
            lowerName.endsWith(".tsv") || mime.contains("tab-separated") ->
                parseDelimited(bytes.decodeToString(), '\t')
            lowerName.endsWith(".csv") || mime.contains("csv") || mime.contains("text") ->
                parseDelimited(bytes.decodeToString(), detectDelimiter(bytes.decodeToString()))
            else -> {
                if (lowerName.endsWith(".xls")) {
                    return TimetableImportResult(
                        fileName,
                        emptyList(),
                        listOf("Legacy .xls format is not supported. Please save as .xlsx or .csv and try again.")
                    )
                }
                // Try delimited text as fallback
                parseDelimited(bytes.decodeToString(), detectDelimiter(bytes.decodeToString()))
            }
        }

        return extractClassesFromGrid(fileName, grid)
    }

    /**
     * Parses pasted text / table directly (supports CSV, TSV, or pipe-separated tables).
     */
    fun parseFromRawTable(text: String, sourceName: String = "Pasted Table"): TimetableImportResult {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) {
            return TimetableImportResult(sourceName, emptyList(), listOf("Table text is empty."))
        }
        val delimiter = detectDelimiter(trimmed)
        val grid = parseDelimited(trimmed, delimiter)
        return extractClassesFromGrid(sourceName, grid)
    }

    private fun resolveFileName(context: Context, uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull() ?: uri.lastPathSegment
    }

    // ---- XLSX (pure ZIP + XmlPullParser, zero external deps) ----

    private fun parseXlsx(input: InputStream): List<List<String>> {
        var sharedStringsBytes: ByteArray? = null
        val sheetEntries = mutableListOf<Pair<String, ByteArray>>()

        ZipInputStream(input).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                val name = entry.name
                when {
                    name.equals("xl/sharedStrings.xml", ignoreCase = true) -> {
                        sharedStringsBytes = zip.readBytes()
                    }
                    name.startsWith("xl/worksheets/sheet", ignoreCase = true) && name.endsWith(".xml", ignoreCase = true) -> {
                        sheetEntries.add(name to zip.readBytes())
                    }
                }
                zip.closeEntry()
                entry = zip.nextEntry
            }
        }

        val sharedStrings = sharedStringsBytes?.let { parseSharedStrings(it) } ?: emptyList()
        val firstSheet = sheetEntries.minByOrNull { it.first }?.second ?: return emptyList()
        return parseWorksheet(firstSheet, sharedStrings)
    }

    private fun parseSharedStrings(xmlBytes: ByteArray): List<String> {
        val result = mutableListOf<String>()
        val parser = Xml.newPullParser()
        parser.setInput(ByteArrayInputStream(xmlBytes), "UTF-8")

        var inSi = false
        var inT = false
        val current = StringBuilder()

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> when (parser.name) {
                    "si" -> {
                        inSi = true
                        current.setLength(0)
                    }
                    "t" -> if (inSi) inT = true
                }
                XmlPullParser.TEXT -> if (inSi && inT) current.append(parser.text)
                XmlPullParser.END_TAG -> when (parser.name) {
                    "t" -> inT = false
                    "si" -> {
                        result.add(current.toString())
                        inSi = false
                    }
                }
            }
            event = parser.next()
        }
        return result
    }

    private fun parseWorksheet(xmlBytes: ByteArray, sharedStrings: List<String>): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        val parser = Xml.newPullParser()
        parser.setInput(ByteArrayInputStream(xmlBytes), "UTF-8")

        var currentRow = mutableMapOf<Int, String>()
        var currentColIndex = 0
        var cellType: String? = null
        var inValue = false
        var inInlineT = false
        val valueBuilder = StringBuilder()

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> when (parser.name) {
                    "row" -> {
                        currentRow = mutableMapOf()
                        currentColIndex = 0
                    }
                    "c" -> {
                        val ref = parser.getAttributeValue(null, "r")
                        currentColIndex = ref?.let { columnIndexFromRef(it) } ?: currentColIndex
                        cellType = parser.getAttributeValue(null, "t")
                        valueBuilder.setLength(0)
                    }
                    "v" -> inValue = true
                    "t" -> if (cellType == "inlineStr") inInlineT = true
                }
                XmlPullParser.TEXT -> {
                    if (inValue || inInlineT) valueBuilder.append(parser.text)
                }
                XmlPullParser.END_TAG -> when (parser.name) {
                    "v" -> inValue = false
                    "t" -> inInlineT = false
                    "c" -> {
                        val raw = valueBuilder.toString().trim()
                        val resolved = when (cellType) {
                            "s" -> raw.toIntOrNull()?.let { idx -> sharedStrings.getOrNull(idx) } ?: ""
                            "inlineStr", "str", "b" -> raw
                            else -> raw // numeric or empty (Excel time serial handled later)
                        }
                        if (resolved.isNotEmpty()) {
                            currentRow[currentColIndex] = resolved.trim()
                        }
                        currentColIndex += 1
                    }
                    "row" -> {
                        if (currentRow.isNotEmpty()) {
                            val maxCol = currentRow.keys.maxOrNull() ?: -1
                            val rowList = (0..maxCol).map { currentRow[it].orEmpty() }
                            rows.add(rowList)
                        }
                    }
                }
            }
            event = parser.next()
        }
        return rows
    }

    private fun columnIndexFromRef(cellRef: String): Int {
        var col = 0
        for (ch in cellRef) {
            if (ch.isLetter()) {
                col = col * 26 + (ch.uppercaseChar() - 'A' + 1)
            } else {
                break
            }
        }
        return (col - 1).coerceAtLeast(0)
    }

    // ---- Delimited CSV / TSV ----

    private fun detectDelimiter(text: String): Char {
        val sampleLines = text.lineSequence().filter { it.isNotBlank() }.take(5).toList()
        if (sampleLines.isEmpty()) return ','
        val tabCount = sampleLines.sumOf { line -> line.count { it == '\t' } }
        val pipeCount = sampleLines.sumOf { line -> line.count { it == '|' } }
        val commaCount = sampleLines.sumOf { line -> line.count { it == ',' } }
        return when {
            tabCount >= commaCount && tabCount >= pipeCount && tabCount > 0 -> '\t'
            pipeCount > commaCount && pipeCount > 0 -> '|'
            else -> ','
        }
    }

    private fun parseDelimited(text: String, delimiter: Char): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        val cleaned = text.removePrefix("\uFEFF")
        val row = mutableListOf<String>()
        val field = StringBuilder()
        var inQuotes = false
        var i = 0

        while (i < cleaned.length) {
            val ch = cleaned[i]
            when {
                ch == '"' -> {
                    if (inQuotes && i + 1 < cleaned.length && cleaned[i + 1] == '"') {
                        field.append('"')
                        i += 1
                    } else {
                        inQuotes = !inQuotes
                    }
                }
                ch == delimiter && !inQuotes -> {
                    row.add(field.toString().trim())
                    field.setLength(0)
                }
                (ch == '\n' || ch == '\r') && !inQuotes -> {
                    if (ch == '\r' && i + 1 < cleaned.length && cleaned[i + 1] == '\n') i += 1
                    row.add(field.toString().trim())
                    field.setLength(0)
                    if (row.any { it.isNotEmpty() }) {
                        rows.add(row.toList())
                    }
                    row.clear()
                }
                else -> field.append(ch)
            }
            i += 1
        }
        row.add(field.toString().trim())
        if (row.any { it.isNotEmpty() }) {
            rows.add(row.toList())
        }
        return rows
    }

    // ---- Smart Table & Grid Extraction ----

    private fun extractClassesFromGrid(fileName: String, grid: List<List<String>>): TimetableImportResult {
        if (grid.isEmpty()) {
            return TimetableImportResult(fileName, emptyList(), listOf("No rows found in $fileName."))
        }

        // Strategy 1: Row-based table with headers (Subject, Day, Start Time, End Time, Room, Batch)
        val rowBased = tryParseRowBased(grid)
        if (rowBased.isNotEmpty()) {
            return TimetableImportResult(fileName, rowBased)
        }

        // Strategy 2: Matrix where first row has time slots and first column has days
        val daysInRows = tryParseDaysAsRowsMatrix(grid)
        if (daysInRows.isNotEmpty()) {
            return TimetableImportResult(fileName, daysInRows)
        }

        // Strategy 3: Matrix where first row has days and first column has time slots
        val daysInCols = tryParseDaysAsColumnsMatrix(grid)
        if (daysInCols.isNotEmpty()) {
            return TimetableImportResult(fileName, daysInCols)
        }

        return TimetableImportResult(
            fileName = fileName,
            rows = emptyList(),
            warnings = listOf(
                "Could not detect class columns or timetable grid. " +
                    "Use headers like: Subject, Day, Start Time, End Time, Room, Batch — " +
                    "or a grid with Days and Time Slots (e.g. 09:00-10:00)."
            )
        )
    }

    private fun tryParseRowBased(grid: List<List<String>>): List<ParsedClassRow> {
        val headerIdx = grid.indexOfFirst { row ->
            val joined = row.joinToString(" ").lowercase(Locale.ROOT)
            (joined.contains("subject") || joined.contains("course") || joined.contains("class")) &&
                (joined.contains("day") || joined.contains("time") || joined.contains("start"))
        }
        if (headerIdx == -1) return emptyList()

        val headers = grid[headerIdx].map { it.lowercase(Locale.ROOT).trim() }
        fun findCol(vararg keywords: String): Int =
            headers.indexOfFirst { h -> keywords.any { kw -> h.contains(kw) } }

        val subjectCol = findCol("subject", "course", "class", "title", "name")
        val dayCol = findCol("day", "weekday")
        val startCol = findCol("start", "from", "time", "slot")
        val endCol = findCol("end", "to")
        val roomCol = findCol("room", "location", "venue", "lab", "hall")
        val batchCol = findCol("batch", "group", "section", "div")

        if (subjectCol == -1 || dayCol == -1 || startCol == -1) return emptyList()

        val results = mutableListOf<ParsedClassRow>()
        for (r in (headerIdx + 1) until grid.size) {
            val row = grid[r]
            val subject = row.getOrNull(subjectCol)?.trim().orEmpty()
            if (subject.isEmpty() || shouldSkipCell(subject)) continue

            val days = parseDays(row.getOrNull(dayCol).orEmpty())
            if (days.isEmpty()) continue

            val rawStart = row.getOrNull(startCol).orEmpty()
            val rawEnd = if (endCol != -1 && endCol != startCol) row.getOrNull(endCol).orEmpty() else ""

            val (startTime, parsedEnd) = parseTimeOrRange(rawStart)
            if (startTime == null) continue
            val endTime = parseSingleTime(rawEnd) ?: parsedEnd

            val room = if (roomCol != -1) row.getOrNull(roomCol).orEmpty().trim() else ""
            val batch = if (batchCol != -1) row.getOrNull(batchCol).orEmpty().trim() else ""

            for (day in days) {
                results.add(
                    ParsedClassRow(
                        key = "r${r}_d${day}_$startTime",
                        dayOfWeek = day,
                        startTime = startTime,
                        endTime = endTime,
                        subject = subject,
                        room = room,
                        batch = batch
                    )
                )
            }
        }
        return results
    }

    private fun tryParseDaysAsRowsMatrix(grid: List<List<String>>): List<ParsedClassRow> {
        val headerRowIdx = grid.indexOfFirst { row ->
            row.count { parseTimeOrRange(it).first != null } >= 2
        }
        if (headerRowIdx == -1) return emptyList()

        val headerRow = grid[headerRowIdx]
        val slotCols = headerRow.mapIndexedNotNull { idx, cell ->
            val (s, e) = parseTimeOrRange(cell)
            if (s != null) Triple(idx, s, e) else null
        }
        if (slotCols.isEmpty()) return emptyList()

        val results = mutableListOf<ParsedClassRow>()
        for (r in (headerRowIdx + 1) until grid.size) {
            val row = grid[r]
            val day = parseDays(row.getOrNull(0).orEmpty()).firstOrNull() ?: continue
            for ((colIdx, start, end) in slotCols) {
                val cellText = row.getOrNull(colIdx)?.trim().orEmpty()
                if (cellText.isEmpty() || shouldSkipCell(cellText)) continue
                val (subject, room, batch) = splitCellDetails(cellText)
                if (subject.isBlank()) continue
                results.add(
                    ParsedClassRow(
                        key = "m1_r${r}_c${colIdx}_d$day",
                        dayOfWeek = day,
                        startTime = start,
                        endTime = end,
                        subject = subject,
                        room = room,
                        batch = batch
                    )
                )
            }
        }
        return results
    }

    private fun tryParseDaysAsColumnsMatrix(grid: List<List<String>>): List<ParsedClassRow> {
        val headerRowIdx = grid.indexOfFirst { row ->
            row.count { parseDays(it).isNotEmpty() } >= 2
        }
        if (headerRowIdx == -1) return emptyList()

        val headerRow = grid[headerRowIdx]
        val dayCols = headerRow.mapIndexedNotNull { idx, cell ->
            val day = parseDays(cell).firstOrNull()
            if (day != null) idx to day else null
        }
        if (dayCols.isEmpty()) return emptyList()

        val results = mutableListOf<ParsedClassRow>()
        for (r in (headerRowIdx + 1) until grid.size) {
            val row = grid[r]
            val (start, end) = parseTimeOrRange(row.getOrNull(0).orEmpty())
            if (start == null) continue
            for ((colIdx, day) in dayCols) {
                val cellText = row.getOrNull(colIdx)?.trim().orEmpty()
                if (cellText.isEmpty() || shouldSkipCell(cellText)) continue
                val (subject, room, batch) = splitCellDetails(cellText)
                if (subject.isBlank()) continue
                results.add(
                    ParsedClassRow(
                        key = "m2_r${r}_c${colIdx}_d$day",
                        dayOfWeek = day,
                        startTime = start,
                        endTime = end,
                        subject = subject,
                        room = room,
                        batch = batch
                    )
                )
            }
        }
        return results
    }

    private fun shouldSkipCell(text: String): Boolean {
        val norm = text.trim().lowercase(Locale.ROOT)
        return norm in SKIP_CELL_TOKENS || norm == "short break" || norm == "lunch break"
    }

    private fun splitCellDetails(raw: String): Triple<String, String, String> {
        val normalized = raw.replace("\r\n", "\n").replace('\r', '\n').trim()
        val parts = normalized.split(Regex("""[\n|]+""")).map { it.trim() }.filter { it.isNotEmpty() }
        val subject = parts.firstOrNull() ?: normalized
        var room = ""
        var batch = ""
        val batchRegex = Regex("""\b(?:batch|bat|b)\s*[-:]?\s*([A-D](?:\s*,\s*[A-D])*)\b""", RegexOption.IGNORE_CASE)
        batchRegex.find(normalized)?.let { batch = it.groupValues[1].uppercase(Locale.ROOT).replace(" ", "") }
        if (parts.size >= 2) {
            room = parts.drop(1).firstOrNull { !it.contains("batch", ignoreCase = true) }.orEmpty()
        }
        return Triple(subject, room, batch)
    }

    private fun parseDays(raw: String): List<Int> {
        if (raw.isBlank()) return emptyList()
        val lower = raw.lowercase(Locale.ROOT)
        if (lower.contains("daily") || lower.contains("all days")) return listOf(1, 2, 3, 4, 5, 6, 7)
        if (lower.contains("mon-fri") || lower.contains("mon to fri") || lower.contains("weekday")) {
            return listOf(1, 2, 3, 4, 5)
        }
        if (lower.contains("mon-sat") || lower.contains("mon to sat")) {
            return listOf(1, 2, 3, 4, 5, 6)
        }
        val matched = mutableListOf<Int>()
        for ((regex, dayNum) in DAY_PATTERNS) {
            if (regex.containsMatchIn(raw)) matched.add(dayNum)
        }
        return matched.distinct().sorted()
    }

    private fun parseTimeOrRange(raw: String): Pair<String?, String?> {
        val cleaned = raw.trim()
        if (cleaned.isEmpty()) return null to null

        // Check range separated by "-", "–", "—", or "to"
        val rangeParts = cleaned.split(Regex("""\s*(?:[-–—]|\bto\b)\s*""", RegexOption.IGNORE_CASE))
        if (rangeParts.size == 2) {
            val start = parseSingleTime(rangeParts[0])
            val end = parseSingleTime(rangeParts[1])
            if (start != null) return start to end
        }
        return parseSingleTime(cleaned) to null
    }

    private fun parseSingleTime(raw: String): String? {
        val cleaned = raw.trim()
        if (cleaned.isEmpty()) return null

        // 1. Excel serial numeric time (e.g., 0.375 = 09:00, or 45123.375)
        val numeric = cleaned.toDoubleOrNull()
        if (numeric != null && numeric >= 0.0) {
            val fraction = numeric - kotlin.math.floor(numeric)
            if (fraction > 0.0 && fraction < 1.0) {
                val totalMinutes = (fraction * 24.0 * 60.0).roundToInt() % (24 * 60)
                return StudyTime.formatTime24(totalMinutes / 60, totalMinutes % 60)
            }
        }

        // 2. Standard HH:mm or H:mm with optional AM/PM (also accepts dot like 9.30 AM)
        val regex = Regex("""^(\d{1,2})[:.](\d{2})(?:\s*([AaPp][Mm]))?$""")
        val m = regex.matchEntire(cleaned) ?: return null
        var hour = m.groupValues[1].toIntOrNull() ?: return null
        val minute = m.groupValues[2].toIntOrNull() ?: return null
        val ampm = m.groupValues[3].uppercase(Locale.ROOT)
        if (minute !in 0..59) return null
        if (ampm.isNotEmpty()) {
            if (hour !in 1..12) return null
            if (ampm == "PM" && hour < 12) hour += 12
            if (ampm == "AM" && hour == 12) hour = 0
        } else if (hour !in 0..23) {
            return null
        }
        return StudyTime.formatTime24(hour, minute)
    }
}
