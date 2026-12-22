package com.campus.schedule.core

import java.nio.charset.Charset
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.math.abs

enum class ImportFormat(val label: String) {
    WAKEUP_BACKUP("WakeUp 5行备份"),
    CSV("CSV 课表"),
    ICS("ICS 日历"),
}

data class ImportedScheduleCourses(
    val format: ImportFormat,
    val edits: List<CourseEdit>,
    val suggestedStartDate: String? = null,
    val suggestedMaxWeek: Int? = null,
    val suggestedNodes: Int? = null,
    val inferredTimeDetails: List<TimeDetail>? = null,
    val calendarSource: String? = null,
)

object CampusImporters {

    const val CSV_TEMPLATE = "\uFEFF课程名称,星期,开始节数,结束节数,老师,地点,周数\n" +
        "高等数学,1,1,2,张三,A101,1-16\n" +
        "线性代数,3,3,4,李四,B202,1-15单\n"

    /** 自动识别文件字节编码（UTF-8 / UTF-8 BOM / GBK），防止 Excel 导出的中文 CSV 乱码。 */
    fun decodeSmartText(bytes: ByteArray): String {
        if (bytes.size >= 3 &&
            bytes[0] == 0xEF.toByte() &&
            bytes[1] == 0xBB.toByte() &&
            bytes[2] == 0xBF.toByte()
        ) {
            return String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
        }
        val utf8 = String(bytes, Charsets.UTF_8)
        val hasReplacement = utf8.contains('\uFFFD')
        val looksLikeHeader = utf8.contains("课程名称") ||
            utf8.contains("BEGIN:VCALENDAR") ||
            utf8.trimStart().startsWith("{")
        if (!hasReplacement && looksLikeHeader) return utf8
        val gbk = runCatching { String(bytes, Charset.forName("GBK")) }.getOrNull()
        if (gbk != null && (hasReplacement || gbk.contains("课程名称"))) {
            return gbk
        }
        return utf8
    }

    /** 检测是否误粘贴了 WakeUp 在线分享口令。 */
    fun isWakeUpShareCodeText(text: String): Boolean {
        val t = text.trim()
        return t.contains("分享口令为「") ||
            t.contains("这是来自「WakeUp课程表」的课表分享") ||
            Regex("^[0-9a-fA-F]{32}$").matches(t)
    }

    /** 判断文本属于哪种格式。 */
    fun detectFormat(text: String): ImportFormat? {
        val trimmed = text.trimStart('\uFEFF', ' ', '\t', '\r', '\n')
        if (trimmed.contains("BEGIN:VCALENDAR", ignoreCase = true) ||
            trimmed.contains("BEGIN:VEVENT", ignoreCase = true)
        ) {
            return ImportFormat.ICS
        }
        val nonEmptyLines = trimmed.lines().filter { it.isNotBlank() }
        if (nonEmptyLines.size >= 5 && nonEmptyLines[0].trimStart().startsWith("{")) {
            return ImportFormat.WAKEUP_BACKUP
        }
        if (nonEmptyLines.isNotEmpty()) {
            val first = nonEmptyLines[0]
            if (first.contains("课程名称") || first.contains("开始节数") ||
                parseCsvLine(first, detectCsvDelimiter(trimmed)).size >= 7
            ) {
                return ImportFormat.CSV
            }
        }
        return null
    }

    // ==================== CSV 导入与导出 ====================

    fun exportToCsv(courses: List<CourseBean>): String {
        val sb = StringBuilder()
        sb.append("\uFEFF课程名称,星期,开始节数,结束节数,老师,地点,周数\n")
        for (c in courses) {
            val endNode = c.startNode + c.step - 1
            val weekSpec = WeekMerge.formatSegmentSpec(c.startWeek, c.endWeek, c.type)
            val cols = listOf(
                c.courseName,
                c.day.toString(),
                c.startNode.toString(),
                endNode.toString(),
                c.teacher,
                c.room,
                weekSpec,
            )
            sb.append(cols.joinToString(",") { escapeCsvCell(it) }).append("\n")
        }
        return sb.toString()
    }

    fun importCsv(rawText: String, tableId: Int): Result<ImportedScheduleCourses> = runCatching {
        val text = rawText.trimStart('\uFEFF')
        val delimiter = detectCsvDelimiter(text)
        val rows = parseCsvRows(text, delimiter).filter { row -> row.any { it.isNotBlank() } }
        require(rows.isNotEmpty()) { "CSV 文件是空的" }

        val firstRow = rows.first().map { it.trim() }
        val hasHeader = firstRow.any { it.contains("课程") || it.contains("星期") || it.contains("节数") }
        val startIdx = if (hasHeader) 1 else 0

        var colName = 0
        var colDay = 1
        var colStart = 2
        var colEnd = 3
        var colTeacher = 4
        var colRoom = 5
        var colWeeks = 6
        var colNote = 7

        if (hasHeader) {
            firstRow.forEachIndexed { idx, h ->
                when {
                    h.contains("课程") -> colName = idx
                    h.contains("星期") || h == "周几" -> colDay = idx
                    h.contains("开始节") -> colStart = idx
                    h.contains("结束节") -> colEnd = idx
                    h.contains("老师") || h.contains("教师") -> colTeacher = idx
                    h.contains("地点") || h.contains("教室") -> colRoom = idx
                    h.contains("周数") || h.contains("周次") -> colWeeks = idx
                    h.contains("备注") -> colNote = idx
                }
            }
        }

        val edits = mutableListOf<CourseEdit>()
        var maxWeekSeen = 0
        var maxNodeSeen = 0

        for (r in startIdx until rows.size) {
            val row = rows[r]
            fun cell(idx: Int): String = row.getOrNull(idx)?.trim().orEmpty()
            val name = cell(colName)
            if (name.isEmpty()) continue

            val day = parseWeekday(cell(colDay))
                ?: throw IllegalArgumentException("第 ${r + 1} 行星期格式不对：「${cell(colDay)}」")
            val startNode = cell(colStart).toIntOrNull()
                ?: throw IllegalArgumentException("第 ${r + 1} 行开始节数不是数字：「${cell(colStart)}」")
            val endNode = cell(colEnd).toIntOrNull() ?: startNode
            require(startNode in 1..20 && endNode in startNode..20) {
                "第 ${r + 1} 行节数超出范围（$startNode-$endNode）"
            }

            val teacher = cell(colTeacher)
            val room = cell(colRoom)
            val weeksRaw = cell(colWeeks)
            val weeks = WeekMerge.parseWeeksSpec(weeksRaw)
            require(weeks.isNotEmpty()) { "第 ${r + 1} 行周数格式不对：「$weeksRaw」" }
            maxWeekSeen = maxOf(maxWeekSeen, weeks.max())
            maxNodeSeen = maxOf(maxNodeSeen, endNode)
            val note = cell(colNote)

            edits.add(
                CourseEdit(
                    courseName = name,
                    day = day,
                    startNode = startNode,
                    endNode = endNode,
                    startWeek = weeks.first(),
                    endWeek = weeks.last(),
                    weekList = weeks,
                    tableId = tableId,
                    teacher = teacher,
                    room = room,
                    note = note,
                )
            )
        }

        require(edits.isNotEmpty()) { "没有从 CSV 里读到有效课程，请确认按模板填写（课程名称,星期,开始节数,结束节数,老师,地点,周数）" }
        ImportedScheduleCourses(
            format = ImportFormat.CSV,
            edits = edits,
            suggestedMaxWeek = maxWeekSeen.takeIf { it > 0 },
            suggestedNodes = maxNodeSeen.takeIf { it > 0 },
        )
    }

    private fun detectCsvDelimiter(text: String): Char {
        val firstLine = text.lineSequence().firstOrNull { it.isNotBlank() } ?: return ','
        return when {
            firstLine.contains("课程名称;星期") -> ';'
            firstLine.contains("课程名称\t星期") -> '\t'
            firstLine.count { it == ',' } >= 3 -> ','
            firstLine.count { it == ';' } >= 3 -> ';'
            firstLine.count { it == '\t' } >= 3 -> '\t'
            else -> ','
        }
    }

    private fun parseCsvRows(text: String, delimiter: Char): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        val currentRow = mutableListOf<String>()
        val cell = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < text.length) {
            val ch = text[i]
            if (inQuotes) {
                if (ch == '"') {
                    if (i + 1 < text.length && text[i + 1] == '"') {
                        cell.append('"')
                        i += 2
                        continue
                    } else {
                        inQuotes = false
                    }
                } else {
                    cell.append(ch)
                }
            } else {
                when (ch) {
                    '"' -> inQuotes = true
                    delimiter -> {
                        currentRow.add(cell.toString())
                        cell.setLength(0)
                    }
                    '\r' -> {
                        if (i + 1 < text.length && text[i + 1] == '\n') i++
                        currentRow.add(cell.toString())
                        cell.setLength(0)
                        rows.add(currentRow.toList())
                        currentRow.clear()
                    }
                    '\n' -> {
                        currentRow.add(cell.toString())
                        cell.setLength(0)
                        rows.add(currentRow.toList())
                        currentRow.clear()
                    }
                    else -> cell.append(ch)
                }
            }
            i++
        }
        if (cell.isNotEmpty() || currentRow.isNotEmpty()) {
            currentRow.add(cell.toString())
            rows.add(currentRow.toList())
        }
        return rows
    }

    private fun parseCsvLine(line: String, delimiter: Char): List<String> =
        parseCsvRows(line, delimiter).firstOrNull().orEmpty()

    private fun escapeCsvCell(value: String): String =
        if (value.contains(',') || value.contains('"') || value.contains('\n')) {
            "\"" + value.replace("\"", "\"\"") + "\""
        } else value

    internal fun parseWeekday(raw: String): Int? {
        val s = raw.trim()
        s.toIntOrNull()?.takeIf { it in 1..7 }?.let { return it }
        val clean = s.removePrefix("星期").removePrefix("周").trim()
        return when (clean) {
            "1", "一", "Mon", "MON" -> 1
            "2", "二", "Tue", "TUE" -> 2
            "3", "三", "Wed", "WED" -> 3
            "4", "四", "Thu", "THU" -> 4
            "5", "五", "Fri", "FRI" -> 5
            "6", "六", "Sat", "SAT" -> 6
            "7", "日", "天", "Sun", "SUN" -> 7
            else -> null
        }
    }

    // ==================== ICS (.ics / iCalendar) 导入 ====================

    private data class RawIcsEvent(
        val summary: String,
        val dtStart: LocalDateTime,
        val dtEnd: LocalDateTime?,
        val location: String,
        val description: String,
        val rrule: String?,
        val excluded: Set<LocalDate>,
    )

    private data class EventGroupKey(
        val name: String,
        val day: Int,
        val startNode: Int,
        val endNode: Int,
        val room: String,
        val teacher: String,
        val note: String,
        val ownTime: Boolean,
        val startTime: String,
        val endTime: String,
    )

    fun importIcs(
        rawText: String,
        table: TableCompat,
        timeDetails: List<TimeDetail>,
        zoneId: ZoneId = ZoneId.systemDefault(),
        alignStartDateToEarliestWeek: Boolean = true,
    ): Result<ImportedScheduleCourses> = runCatching {
        val unfolded = unfoldIcsLines(rawText.trimStart('\uFEFF'))
        val rawEvents = parseIcsEvents(unfolded, zoneId)
        require(rawEvents.isNotEmpty()) { "ICS 日历里没有找到带时间的课程事件（VEVENT）" }

        // 先从带有“第X-Y节”描述的事件里反推学校真实的作息时间表！
        val timeTableId = timeDetails.firstOrNull()?.timeTable ?: table.timeTable.takeIf { it > 0 } ?: 1
        val (effectiveTimeDetails, maxNodeInIcs) = inferBellScheduleFromIcs(
            rawEvents = rawEvents,
            existingTimes = timeDetails,
            timeTableId = timeTableId,
            baseNodes = table.nodes,
        )

        // 展开所有事件的发生日期（精确比较完整日期+时间，避免 UNTIL 凌晨 0 点多算 1 周）
        val occurrences = mutableListOf<Pair<RawIcsEvent, LocalDate>>()
        for (ev in rawEvents) {
            val dates = expandRecurrenceDates(ev.dtStart, ev.rrule, zoneId)
            for (d in dates) {
                if (d in ev.excluded) continue
                require(occurrences.size < 12000) { "日历事件过多，请按学期导出" }
                occurrences.add(ev to d)
            }
        }
        require(occurrences.isNotEmpty()) { "没有解析到有效的上课日期" }

        // 计算开学基准日：
        // 若需要对齐（新建/覆盖导入、或原开学日不是周一导致同一周内跨周、或事件落在当前范围外），
        // 自动对齐到最早课程所在那一周的周一作为第 1 周！
        val currentStart = CampusDate.parse(table.startDate)
        val allDates = occurrences.map { (_, d) -> CampusDate(d.year, d.monthValue, d.dayOfMonth) }
        val earliest = allDates.min()
        val earliestMonday = earliest.addDays(-(earliest.weekday() - 1).toLong())

        val canReuseCurrentStart = !alignStartDateToEarliestWeek &&
            currentStart != null &&
            
            allDates.all { d ->
                val w = TimeUtils.weekOfLocal(currentStart, d)
                w in 1..30
            }

        require(alignStartDateToEarliestWeek || canReuseCurrentStart) { "课程不在当前学期，追加已取消，请核对开学日" }
        val effectiveStart: CampusDate
        val suggestedStartDate: String?
        if (canReuseCurrentStart) {
            effectiveStart = currentStart
            suggestedStartDate = null
        } else {
            effectiveStart = earliestMonday
            suggestedStartDate = "${earliestMonday.y}-${earliestMonday.m}-${earliestMonday.d}"
        }

        val effectiveNodes = maxOf(table.nodes, maxNodeInIcs).coerceIn(1, 20)
        val grouped = linkedMapOf<EventGroupKey, MutableList<Int>>()
        var maxWeekSeen = 0

        for ((ev, occDate) in occurrences) {
            val campusDate = CampusDate(occDate.year, occDate.monthValue, occDate.dayOfMonth)
            val week = TimeUtils.weekOfLocal(effectiveStart, campusDate)
            if (week < 1 || week > 30) continue
            maxWeekSeen = maxOf(maxWeekSeen, week)

            val day = campusDate.weekday()
            val startHhmm = String.format("%02d:%02d", ev.dtStart.hour, ev.dtStart.minute)
            val endDt = ev.dtEnd ?: ev.dtStart.plusMinutes(SchoolBells.MINUTES.toLong())
            val endHhmm = String.format("%02d:%02d", endDt.hour, endDt.minute)

            val (room, teacher, note, descNodes) = extractMetaFromIcs(ev.location, ev.description)
            val (startNode, endNode, ownTime) = resolveNodes(
                descNodes = descNodes,
                startHhmm = startHhmm,
                endHhmm = endHhmm,
                timeDetails = effectiveTimeDetails,
                maxNodes = effectiveNodes,
            )

            val key = EventGroupKey(
                name = ev.summary,
                day = day,
                startNode = startNode,
                endNode = endNode,
                room = room,
                teacher = teacher,
                note = note,
                ownTime = ownTime,
                startTime = if (ownTime) startHhmm else "",
                endTime = if (ownTime) endHhmm else "",
            )
            grouped.getOrPut(key) { mutableListOf() }.add(week)
        }

        val edits = grouped.map { (k, weeks) ->
            val sorted = weeks.distinct().sorted()
            CourseEdit(
                courseName = k.name,
                day = k.day,
                startNode = k.startNode,
                endNode = k.endNode,
                startWeek = sorted.first(),
                endWeek = sorted.last(),
                weekList = sorted,
                tableId = table.id,
                room = k.room,
                teacher = k.teacher,
                note = k.note,
                ownTime = k.ownTime,
                startTime = k.startTime,
                endTime = k.endTime,
            )
        }

        require(edits.isNotEmpty()) { "ICS 事件日期超出 1~30 周范围，请先在课表设置中核对开学日期" }
        ImportedScheduleCourses(
            format = ImportFormat.ICS,
            edits = edits,
            suggestedStartDate = suggestedStartDate,
            suggestedMaxWeek = maxWeekSeen.takeIf { it > 0 },
            suggestedNodes = effectiveNodes,
            inferredTimeDetails = if (alignStartDateToEarliestWeek) effectiveTimeDetails else null,
        )
    }

    /**
     * 从 ICS 事件中的（开始节次 -> 开始时间）与（结束节次 -> 结束时间）反推真实作息表。
     * 即使某节只知道开始时间或只知道结束时间，也会根据相邻节次/单节时长自动补齐。
     */
    private fun inferBellScheduleFromIcs(
        rawEvents: List<RawIcsEvent>,
        existingTimes: List<TimeDetail>,
        timeTableId: Int,
        baseNodes: Int,
    ): Pair<List<TimeDetail>, Int> {
        val observedStarts = mutableMapOf<Int, MutableMap<Int, Int>>() // node -> (minutes -> count)
        val observedEnds = mutableMapOf<Int, MutableMap<Int, Int>>()
        var maxNode = baseNodes

        for (ev in rawEvents) {
            val descNodes = extractNodeRange(ev.description) ?: continue
            val (sNode, eNode) = descNodes
            if (sNode !in 1..20 || eNode !in sNode..20) continue
            maxNode = maxOf(maxNode, eNode)
            val startMin = ev.dtStart.hour * 60 + ev.dtStart.minute
            observedStarts.getOrPut(sNode) { mutableMapOf() }.merge(startMin, 1, Int::plus)
            val endDt = ev.dtEnd
            if (endDt != null) {
                val endMin = endDt.hour * 60 + endDt.minute
                observedEnds.getOrPut(eNode) { mutableMapOf() }.merge(endMin, 1, Int::plus)
            }
        }

        if (observedStarts.isEmpty() && observedEnds.isEmpty()) {
            return existingTimes to maxNode
        }

        val startByNode = observedStarts.mapValues { (_, counts) ->
            counts.maxByOrNull { it.value }!!.key
        }.toMutableMap()
        val endByNode = observedEnds.mapValues { (_, counts) ->
            counts.maxByOrNull { it.value }!!.key
        }.toMutableMap()

        // 估算单节课时（优先用已知同节起止差，否则用常见 2 节连堂差减去 10 分钟课间除以 2，默认 40 分钟）
        val directDurations = mutableListOf<Int>()
        for (n in 1..maxNode) {
            val s = startByNode[n]
            val e = endByNode[n]
            if (s != null && e != null && e - s in 25..65) {
                directDurations.add(e - s)
            }
        }
        val pairDurations = mutableListOf<Int>()
        if (directDurations.isEmpty()) {
            for (n in 1 until maxNode) {
                val s = startByNode[n]
                val e = endByNode[n + 1]
                if (s != null && e != null && e - s in 70..120) {
                    val est = (e - s - 10) / 2
                    if (est in 30..60) pairDurations.add(est)
                }
            }
        }
        val lessonLen = (directDurations.ifEmpty { pairDurations }).let { list ->
            if (list.isEmpty()) SchoolBells.MINUTES else list.sorted()[list.size / 2]
        }

        // 用估算单节时长补齐缺失的开始或结束时间
        for (n in 1..maxNode) {
            val s = startByNode[n]
            val e = endByNode[n]
            if (s != null && e == null) {
                val nextStart = startByNode[n + 1]
                endByNode[n] = if (nextStart != null && nextStart - s in (lessonLen + 1)..(lessonLen + 20)) {
                    s + lessonLen
                } else {
                    s + lessonLen
                }
            } else if (s == null && e != null) {
                startByNode[n] = (e - lessonLen).coerceAtLeast(0)
            }
        }

        val existingMap = existingTimes.associateBy { it.node }
        val result = (1..maxNode).map { n ->
            val old = existingMap[n]
            val sMin = startByNode[n]
            val eMin = endByNode[n]
            val startStr = sMin?.let { formatMinutes(it) } ?: old?.startTime ?: SchoolBells.start(n)
            val endStr = eMin?.let { formatMinutes(it) } ?: old?.endTime ?: SchoolBells.end(n)
            TimeDetail(node = n, startTime = startStr, endTime = endStr, timeTable = timeTableId)
        }
        return result to maxNode
    }

    private fun formatMinutes(total: Int): String {
        val wrapped = Math.floorMod(total, 24 * 60)
        return String.format("%02d:%02d", wrapped / 60, wrapped % 60)
    }

    private fun unfoldIcsLines(text: String): List<String> {
        val raw = text.replace("\r\n", "\n").replace("\r", "\n").split("\n")
        val out = mutableListOf<String>()
        for (line in raw) {
            if ((line.startsWith(" ") || line.startsWith("\t")) && out.isNotEmpty()) {
                out[out.lastIndex] = out.last() + line.substring(1)
            } else {
                out.add(line)
            }
        }
        return out
    }

    private fun parseIcsEvents(lines: List<String>, zoneId: ZoneId): List<RawIcsEvent> {
        val events = mutableListOf<RawIcsEvent>()
        var inEvent = false
        var inAlarm = false
        var summary = ""
        var dtStart: LocalDateTime? = null
        var dtEnd: LocalDateTime? = null
        var location = ""
        var description = ""
        var rrule: String? = null
        val excluded = mutableSetOf<LocalDate>()

        for (line in lines) {
            val trimmed = line.trim()
            if (trimmed.equals("BEGIN:VEVENT", ignoreCase = true)) {
                inEvent = true
                inAlarm = false
                summary = ""
                dtStart = null
                dtEnd = null
                location = ""
                description = ""
                rrule = null
                excluded.clear()
                continue
            }
            if (trimmed.equals("END:VEVENT", ignoreCase = true)) {
                if (inEvent && summary.isNotBlank()) {
                    dtStart?.let { start ->
                        events.add(RawIcsEvent(summary, start, dtEnd, location, description, rrule, excluded.toSet()))
                    }
                }
                inEvent = false
                inAlarm = false
                continue
            }
            if (!inEvent) continue
            if (trimmed.equals("BEGIN:VALARM", ignoreCase = true)) {
                inAlarm = true
                continue
            }
            if (trimmed.equals("END:VALARM", ignoreCase = true)) {
                inAlarm = false
                continue
            }
            if (inAlarm) continue

            val colonIdx = line.indexOf(':')
            if (colonIdx <= 0) continue
            val propPart = line.substring(0, colonIdx)
            val valuePart = line.substring(colonIdx + 1)
            val propName = propPart.substringBefore(';').uppercase()
            val params = propPart.substringAfter(';', "")

            when (propName) {
                "SUMMARY" -> summary = unescapeIcsText(valuePart).trim()
                "LOCATION" -> location = unescapeIcsText(valuePart).trim()
                "DESCRIPTION" -> description = unescapeIcsText(valuePart)
                "EXDATE" -> valuePart.split(',').forEach { raw ->
                    excluded += parseIcsDateTime(raw.trim(), params, zoneId)?.toLocalDate()
                        ?: LocalDate.parse(raw.trim(), java.time.format.DateTimeFormatter.BASIC_ISO_DATE)
                }
                "RECURRENCE-ID", "RDATE" -> error("此日历包含特殊调课规则，请改用备份文件")
                "RRULE" -> rrule = valuePart.trim()
                "DTSTART" -> dtStart = parseIcsDateTime(valuePart.trim(), params, zoneId)
                "DTEND" -> dtEnd = parseIcsDateTime(valuePart.trim(), params, zoneId)
            }
        }
        return events
    }

    private fun unescapeIcsText(s: String): String = s
        .replace("\\n", "\n")
        .replace("\\N", "\n")
        .replace("\\,", ",")
        .replace("\\;", ";")
        .replace("\\\\", "\\")

    private fun parseIcsDateTime(value: String, params: String, defaultZone: ZoneId): LocalDateTime? {
        if (params.contains("VALUE=DATE", ignoreCase = true) && !value.contains('T')) {
            return null // 跳过全天事件
        }
        val clean = value.trim()
        val m = Regex("^(\\d{4})(\\d{2})(\\d{2})T(\\d{2})(\\d{2})(\\d{2})(Z)?$").matchEntire(clean)
            ?: return null
        val y = m.groupValues[1].toInt()
        val mo = m.groupValues[2].toInt()
        val d = m.groupValues[3].toInt()
        val h = m.groupValues[4].toInt()
        val mi = m.groupValues[5].toInt()
        val s = m.groupValues[6].toInt()
        val isUtc = m.groupValues[7] == "Z"
        return runCatching {
            val ldt = LocalDateTime.of(y, mo, d, h, mi, s)
            val tz = params.split(';').firstOrNull { it.startsWith("TZID=", true) }
                ?.substringAfter('=')?.trim('"')?.trimStart('/')
            if (!isUtc && tz != null) {
                ZonedDateTime.of(ldt, ZoneId.of(tz)).withZoneSameInstant(defaultZone).toLocalDateTime()
            } else if (isUtc) {
                ZonedDateTime.of(ldt, ZoneId.of("UTC")).withZoneSameInstant(defaultZone).toLocalDateTime()
            } else {
                ldt
            }
        }.getOrNull()
    }

    /** 按 RFC 5545 精确比较 LocalDateTime，防止 UNTIL=YYYYMMDDT160000Z（次日 00:00）多算 1 周。 */
    private fun expandRecurrenceDates(
        startDateTime: LocalDateTime,
        rrule: String?,
        zoneId: ZoneId,
    ): List<LocalDate> {
        if (rrule.isNullOrBlank()) return listOf(startDateTime.toLocalDate())
        val map = rrule.split(';').mapNotNull { part ->
            val kv = part.split('=', limit = 2)
            if (kv.size == 2) kv[0].trim().uppercase() to kv[1].trim() else null
        }.toMap()
        val freq = map["FREQ"]?.uppercase()
        require(freq == "WEEKLY" && map.keys.all { it in setOf("FREQ","INTERVAL","COUNT","UNTIL","BYDAY","WKST") }) { "暂不支持此日历重复规则，请改用备份文件" }
        require(map["WKST"] == null || map["WKST"] == "MO") { "暂只支持周一开始的重复规则" }
        val codes = listOf("MO","TU","WE","TH","FR","SA","SU")
        val days = map["BYDAY"]?.split(',')?.map { codes.indexOf(it).also { d -> require(d >= 0) } + 1 }
            ?.distinct()?.sorted() ?: listOf(startDateTime.dayOfWeek.value)
        val interval = (map["INTERVAL"]?.toIntOrNull() ?: 1).also { require(it in 1..30) }
        val count = map["COUNT"]?.toIntOrNull()?.coerceIn(1, 210)
        val untilDateTime = map["UNTIL"]?.let { parseIcsUntilDateTime(it, zoneId) }

        val out = mutableListOf<LocalDate>()
        val monday = startDateTime.minusDays(startDateTime.dayOfWeek.value - 1L)
        for (week in 0 until 30 step interval) {
            for (day in days) {
                val cur = monday.plusWeeks(week.toLong()).plusDays(day - 1L)
                if (cur < startDateTime) continue
                if (count != null && out.size >= count || untilDateTime != null && cur > untilDateTime) return out
                out.add(cur.toLocalDate())
            }
        }
        return out
    }

    private fun parseIcsUntilDateTime(raw: String, zoneId: ZoneId): LocalDateTime? {
        val clean = raw.trim()
        parseIcsDateTime(clean, "", zoneId)?.let { return it }
        val m = Regex("^(\\d{4})(\\d{2})(\\d{2})$").matchEntire(clean) ?: return null
        return runCatching {
            LocalDateTime.of(
                LocalDate.of(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt()),
                LocalTime.of(23, 59, 59),
            )
        }.getOrNull()
    }

    private fun extractNodeRange(description: String): Pair<Int, Int>? {
        val nodeMatch = Regex("第\\s*(\\d+)\\s*(?:[-~到至]\\s*(\\d+))?\\s*节").find(description)
        return nodeMatch?.let { m ->
            val a = m.groupValues[1].toIntOrNull()
            val b = m.groupValues[2].toIntOrNull() ?: a
            if (a != null && b != null && a >= 1 && b >= a) a to b else null
        }
    }

    private data class IcsMeta(
        val room: String,
        val teacher: String,
        val note: String,
        val descNodes: Pair<Int, Int>?,
    )

    private fun cleanTrailingPunctuation(s: String): String =
        s.trim().trimEnd(';', '；', ',', '，').trim()

    private fun extractMetaFromIcs(location: String, description: String): IcsMeta {
        val descNodes = extractNodeRange(description)
        // 保留空行位置，防止“第7 - 8节\n\n袁柠;”里空教室行被跳过导致老师被填进教室
        val rawLines = description.replace("\r\n", "\n").replace("\r", "\n").split("\n").map { it.trim() }
        if (descNodes != null && rawLines.isNotEmpty() && rawLines[0].contains("节")) {
            val room = cleanTrailingPunctuation(rawLines.getOrNull(1).orEmpty())
            val teacher = cleanTrailingPunctuation(rawLines.getOrNull(2).orEmpty())
            val note = rawLines.drop(3).filter { it.isNotBlank() }.joinToString(" ").trim()
            return IcsMeta(room, teacher, note, descNodes)
        }

        return IcsMeta(
            room = cleanTrailingPunctuation(location),
            teacher = "",
            note = description.trim().replace("\n", " "),
            descNodes = descNodes,
        )
    }

    private fun resolveNodes(
        descNodes: Pair<Int, Int>?,
        startHhmm: String,
        endHhmm: String,
        timeDetails: List<TimeDetail>,
        maxNodes: Int,
    ): Triple<Int, Int, Boolean> {
        val cap = maxNodes.coerceIn(1, 20)
        val startMin = TimeUtils.parseHhmm(startHhmm)
        val endMin = TimeUtils.parseHhmm(endHhmm)

        if (descNodes != null) {
            val s = descNodes.first.coerceIn(1, cap)
            val e = descNodes.second.coerceIn(s, cap)
            // 如果推断出的作息表仍然和这门课的真实时间不一致，则保留这门课自己的精确时间
            val tdStart = timeDetails.find { it.node == s }?.startTime
            val tdEnd = timeDetails.find { it.node == e }?.endTime
            val mismatch = (tdStart != null && tdStart != startHhmm) || (tdEnd != null && tdEnd != endHhmm)
            return Triple(s, e, mismatch)
        }
        if (startMin != null && endMin != null && timeDetails.isNotEmpty()) {
            val bestStart = timeDetails.minByOrNull { td ->
                abs((TimeUtils.parseHhmm(td.startTime) ?: 0) - startMin)
            }
            val bestEnd = timeDetails.minByOrNull { td ->
                abs((TimeUtils.parseHhmm(td.endTime) ?: 0) - endMin)
            }
            if (bestStart != null && bestEnd != null) {
                val startDiff = abs((TimeUtils.parseHhmm(bestStart.startTime) ?: 0) - startMin)
                val endDiff = abs((TimeUtils.parseHhmm(bestEnd.endTime) ?: 0) - endMin)
                val s = bestStart.node.coerceIn(1, cap)
                val e = bestEnd.node.coerceIn(s, cap)
                val ownTime = startDiff > 5 || endDiff > 5
                return Triple(s, e, ownTime)
            }
        }
        return Triple(1, 2.coerceAtMost(cap), true)
    }
}
