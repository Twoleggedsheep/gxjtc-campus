package com.campus.schedule.portal

import com.campus.schedule.core.CourseEdit
import com.campus.schedule.core.ImportFormat
import com.campus.schedule.core.ImportedScheduleCourses
import com.campus.schedule.core.WeekMerge
import org.json.JSONArray
import org.json.JSONObject

/**
 * 网页课表抽取与解析器：
 * 1. 通过注入 JS 递归遍历主文档与所有同源 iframe/frame，提取所有 <table> 的规范二维网格（自动展开 rowSpan/colSpan）。
 * 2. 在 Kotlin 端识别星期表头（周一~周日）与节次列，解析青果教务（jw.gxjzy.com）及一站式「我的课表」中的课程块。
 */
object WebScheduleParser {

    /** 注入 WebView 执行的轻量 JS，返回包含所有表格二维矩阵的 JSON 字符串。 */
    val EXTRACT_TABLES_JS: String = """
        (function() {
            function extractFromDoc(doc, out) {
                if (!doc) return;
                try {
                    var tables = doc.querySelectorAll('table');
                    for (var t = 0; t < tables.length; t++) {
                        var tbl = tables[t];
                        var trs = tbl.querySelectorAll('tr');
                        if (trs.length < 3) continue;
                        var matrix = [];
                        var occupied = {};
                        for (var r = 0; r < trs.length; r++) {
                            var rowArr = [];
                            var cells = trs[r].children;
                            var cIdx = 0;
                            for (var j = 0; j < cells.length; j++) {
                                var cell = cells[j];
                                if (cell.tagName !== 'TD' && cell.tagName !== 'TH') continue;
                                while (occupied[r + ',' + cIdx]) {
                                    rowArr.push('');
                                    cIdx++;
                                }
                                var rs = parseInt(cell.getAttribute('rowspan') || '1', 10) || 1;
                                var cs = parseInt(cell.getAttribute('colspan') || '1', 10) || 1;
                                var raw = (cell.innerText || cell.textContent || '')
                                    .replace(/\r/g, '')
                                    .replace(/\u00A0/g, ' ')
                                    .trim();
                                rowArr.push(raw);
                                for (var dr = 0; dr < rs; dr++) {
                                    for (var dc = 0; dc < cs; dc++) {
                                        if (dr === 0 && dc === 0) continue;
                                        occupied[(r + dr) + ',' + (cIdx + dc)] = true;
                                    }
                                }
                                cIdx++;
                            }
                            while (occupied[r + ',' + cIdx]) {
                                rowArr.push('');
                                cIdx++;
                            }
                            if (rowArr.length > 0) matrix.push(rowArr);
                        }
                        if (matrix.length >= 3) {
                            out.push({ rows: matrix });
                        }
                    }
                    var frames = doc.querySelectorAll('iframe, frame');
                    for (var f = 0; f < frames.length; f++) {
                        try {
                            var subDoc = frames[f].contentDocument || (frames[f].contentWindow && frames[f].contentWindow.document);
                            extractFromDoc(subDoc, out);
                        } catch (e) {}
                    }
                } catch (e) {}
            }
            var result = [];
            extractFromDoc(document, result);
            return JSON.stringify({ url: location.href, title: document.title, tables: result });
        })();
    """.trimIndent()

    fun parseExtractedJson(rawJsResult: String, tableId: Int): Result<ImportedScheduleCourses> = runCatching {
        val jsonStr = unwrapEvaluateJavascriptString(rawJsResult)
        val root = JSONObject(jsonStr)
        val tablesArr = root.optJSONArray("tables") ?: JSONArray()

        val allEdits = mutableListOf<CourseEdit>()
        for (i in 0 until tablesArr.length()) {
            val tblObj = tablesArr.optJSONObject(i) ?: continue
            val rowsArr = tblObj.optJSONArray("rows") ?: continue
            val rows = List(rowsArr.length()) { r ->
                val rArr = rowsArr.optJSONArray(r) ?: JSONArray()
                List(rArr.length()) { c -> rArr.optString(c, "").trim() }
            }
            val parsed = parseSingleTable(rows, tableId)
            if (parsed.size > allEdits.size) {
                allEdits.clear()
                allEdits.addAll(parsed)
            }
        }

        require(allEdits.isNotEmpty()) {
            "当前页面还没检测到课表表格。请先完成登录并点进「我的课表」或教务「学期理论课表 / 个人课表」页面后再点同步哦！"
        }

        val maxWeek = allEdits.maxOfOrNull { it.endWeek }?.coerceIn(1, 30)
        val maxNode = allEdits.maxOfOrNull { it.endNode }?.coerceIn(1, 20)
        ImportedScheduleCourses(
            format = ImportFormat.CSV,
            edits = allEdits,
            suggestedMaxWeek = maxWeek,
            suggestedNodes = maxNode,
        )
    }

    /** `WebView.evaluateJavascript` 会把返回的字符串再用双引号包裹并转义，这里做规范解包。 */
    internal fun unwrapEvaluateJavascriptString(raw: String): String {
        val t = raw.trim()
        if (t.startsWith("\"") && t.endsWith("\"") && t.length >= 2) {
            return JSONObject("{\"v\":$t}").getString("v")
        }
        return t
    }

    internal fun parseSingleTable(rows: List<List<String>>, tableId: Int): List<CourseEdit> {
        // 1. 查找包含星期一~星期五/日的表头行
        var headerRowIdx = -1
        var dayColMap = mapOf<Int, Int>() // colIdx -> day(1..7)
        for (r in 0 until minOf(rows.size, 6)) {
            val map = detectDayColumns(rows[r])
            if (map.size >= 5) {
                headerRowIdx = r
                dayColMap = map
                break
            }
        }
        if (headerRowIdx < 0) return emptyList()

        val edits = mutableListOf<CourseEdit>()
        var fallbackNodeCounter = 0

        for (r in (headerRowIdx + 1) until rows.size) {
            val row = rows[r]
            if (row.all { it.isBlank() }) continue

            // 仅从第一个星期列之前的左侧标签列推断该行节次（避免把周一的课程文字混进节次标签）
            val firstDayCol = (dayColMap.keys.minOrNull() ?: 1).coerceAtLeast(1)
            val rowLabel = row.take(firstDayCol).joinToString(" ")
            val rowNodeRange = parseRowNodeRange(rowLabel)
            if (rowNodeRange == null) {
                // 跳过备注/汇总行
                if (rowLabel.contains("注") || rowLabel.contains("说明") || rowLabel.contains("合计")) continue
            }
            val defaultNodes = rowNodeRange ?: run {
                fallbackNodeCounter++
                val s = (fallbackNodeCounter * 2 - 1).coerceIn(1, 12)
                s to (s + 1).coerceAtMost(12)
            }

            for ((colIdx, day) in dayColMap) {
                val cellText = row.getOrNull(colIdx)?.trim().orEmpty()
                if (cellText.length < 2) continue
                val cellCourses = parseCellCourses(
                    cellText = cellText,
                    day = day,
                    defaultStartNode = defaultNodes.first,
                    defaultEndNode = defaultNodes.second,
                    tableId = tableId,
                )
                edits.addAll(cellCourses)
            }
        }

        return edits.distinctBy {
            listOf(it.courseName, it.day, it.startNode, it.endNode, it.weekList, it.room, it.teacher)
        }
    }

    private fun detectDayColumns(row: List<String>): Map<Int, Int> {
        val map = linkedMapOf<Int, Int>()
        row.forEachIndexed { idx, raw ->
            val s = raw.replace(" ", "")
            val day = when {
                s.contains("星期一") || s.contains("周一") || s.equals("Mon", true) -> 1
                s.contains("星期二") || s.contains("周二") || s.equals("Tue", true) -> 2
                s.contains("星期三") || s.contains("周三") || s.equals("Wed", true) -> 3
                s.contains("星期四") || s.contains("周四") || s.equals("Thu", true) -> 4
                s.contains("星期五") || s.contains("周五") || s.equals("Fri", true) -> 5
                s.contains("星期六") || s.contains("周六") || s.equals("Sat", true) -> 6
                s.contains("星期日") || s.contains("星期天") || s.contains("周日") || s.contains("周天") || s.equals("Sun", true) -> 7
                else -> null
            }
            if (day != null && day !in map.values) {
                map[idx] = day
            }
        }
        return map
    }

    internal fun parseRowNodeRange(label: String): Pair<Int, Int>? {
        val s = label.replace(" ", "")
        // 匹配 "1-2节" / "01-02" / "第1-2节" / "1,2节"
        Regex("(\\d{1,2})\\s*[-~至到,]\\s*(\\d{1,2})").find(s)?.let { m ->
            val a = m.groupValues[1].toIntOrNull()
            val b = m.groupValues[2].toIntOrNull()
            if (a != null && b != null && a in 1..20 && b in a..20) return a to b
        }
        // 匹配大节："第一大节" / "第1大节" / "一"
        val bigMap = mapOf(
            "第一" to (1 to 2), "第1大" to (1 to 2), "一" to (1 to 2),
            "第二" to (3 to 4), "第2大" to (3 to 4), "二" to (3 to 4),
            "第三" to (5 to 6), "第3大" to (5 to 6), "三" to (5 to 6),
            "第四" to (7 to 8), "第4大" to (7 to 8), "四" to (7 to 8),
            "第五" to (9 to 10), "第5大" to (9 to 10), "五" to (9 to 10),
            "第六" to (11 to 12), "第6大" to (11 to 12), "六" to (11 to 12),
        )
        for ((k, v) in bigMap) {
            if (s.contains(k) && (s.contains("节") || s == k)) return v
        }
        // 匹配单节："第1节" / "1"
        Regex("第?(\\d{1,2})节?").find(s)?.let { m ->
            val n = m.groupValues[1].toIntOrNull()
            if (n != null && n in 1..20) return n to n
        }
        return null
    }

    internal fun parseCellCourses(
        cellText: String,
        day: Int,
        defaultStartNode: Int,
        defaultEndNode: Int,
        tableId: Int,
    ): List<CourseEdit> {
        // 先按双空行或分隔线拆出同一个格子里的多门课程
        val blocks = cellText
            .replace("\r\n", "\n")
            .split(Regex("\\n\\s*\\n+|[-—]{4,}"))
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        val out = mutableListOf<CourseEdit>()
        for (block in blocks) {
            val lines = block.lines().map { it.trim() }.filter { it.isNotEmpty() }
            if (lines.isEmpty()) continue

            // 若一个块内有多行周次（同一格子塞了两门课没有空行），按周次行切分
            val subBlocks = splitPackedCourses(lines)
            for (subLines in subBlocks) {
                parseSingleCourseBlock(subLines, day, defaultStartNode, defaultEndNode, tableId)?.let {
                    out.add(it)
                }
            }
        }
        return out
    }

    private fun splitPackedCourses(lines: List<String>): List<List<String>> {
        if (lines.size <= 3) return listOf(lines)
        val weekLineIndices = lines.indices.filter { idx -> WEEK_REGEX.containsMatchIn(lines[idx]) }
        if (weekLineIndices.size <= 1) return listOf(lines)

        // 把每一门课按周次锚点切分（课程名通常在周次行的上一行）
        val groups = mutableListOf<List<String>>()
        var start = 0
        for (i in 1 until weekLineIndices.size) {
            val nextWeekIdx = weekLineIndices[i]
            val cut = (nextWeekIdx - 1).coerceAtLeast(start + 1)
            if (cut > start) {
                groups.add(lines.subList(start, cut))
                start = cut
            }
        }
        if (start < lines.size) {
            groups.add(lines.subList(start, lines.size))
        }
        return groups.ifEmpty { listOf(lines) }
    }

    private fun parseSingleCourseBlock(
        lines: List<String>,
        day: Int,
        defaultStartNode: Int,
        defaultEndNode: Int,
        tableId: Int,
    ): CourseEdit? {
        val joined = lines.joinToString("\n")
        val rawName = lines.first()
            .replace(Regex("^\\[[^\\]]+\\]\\s*"), "") // 去掉课程编号前缀如 [010203]
            .replace(Regex("[（(][^）)]*学分[^）)]*[)）]"), "")
            .trim()
        if (rawName.isBlank() || rawName.length > 60) return null

        // 解析周次（支持 [1-16周]、1-14(单)、2-16双周、1,3,5-8周 等）
        val weeks = extractWeeksFromBlock(joined).ifEmpty { (1..16).toList() }

        // 解析节次覆盖（如 [1-2节] / 第2-4节 / (3-4节)）
        val nodeOverride = extractNodeOverride(joined)
        val sNode = (nodeOverride?.first ?: defaultStartNode).coerceIn(1, 20)
        val eNode = (nodeOverride?.second ?: defaultEndNode).coerceIn(sNode, 20)

        // 提取教室与老师
        var room = ""
        var teacher = ""
        val remainingLines = lines.drop(1)
        for (line in remainingLines) {
            // 跳过纯周次/节次行，但也尝试提取同行附带的教室与老师（如 "张三 [1-16周] KA509"）
            val cleaned = line
                .replace(WEEK_TOKEN_STRIP_REGEX, " ")
                .replace(NODE_TOKEN_STRIP_REGEX, " ")
                .replace(Regex("[\\[\\]【】()（）]"), " ")
                .trim()
            if (cleaned.isEmpty()) continue

            val tokens = cleaned.split(Regex("\\s+")).filter { it.isNotBlank() }
            for (tok in tokens) {
                val t = tok.trimEnd(';', '；', ',', '，')
                if (t.isBlank()) continue
                when {
                    t.startsWith("节次:") || t.startsWith("节次：") -> Unit
                    t.startsWith("教室:") || t.startsWith("教室：") || t.startsWith("地点:") || t.startsWith("地点：") ->
                        room = t.substringAfter(':').substringAfter('：').trim()
                    t.startsWith("教师:") || t.startsWith("教师：") || t.startsWith("老师:") || t.startsWith("老师：") ->
                        teacher = t.substringAfter(':').substringAfter('：').trim()
                    looksLikeRoom(t) && room.isBlank() -> room = t
                    looksLikeTeacherName(t) && teacher.isBlank() -> teacher = t
                    room.isBlank() -> room = t
                    teacher.isBlank() -> teacher = t
                }
            }
        }

        return CourseEdit(
            courseName = rawName,
            day = day,
            startNode = sNode,
            endNode = eNode,
            startWeek = weeks.first(),
            endWeek = weeks.last(),
            weekList = weeks,
            tableId = tableId,
            room = room,
            teacher = teacher,
        )
    }

    private val WEEK_REGEX = Regex("(\\d{1,2}(?:-\\d{1,2})?(?:[,、]\\d{1,2}(?:-\\d{1,2})?)*)\\s*(?:[（(]?([单双])周?[)）]?|周)")
    private val WEEK_TOKEN_STRIP_REGEX = Regex("\\[?\\d{1,2}(?:-\\d{1,2})?(?:[,、]\\d{1,2}(?:-\\d{1,2})?)*\\s*(?:[（(]?[单双]周?[)）]?|周)\\]?")
    private val NODE_TOKEN_STRIP_REGEX = Regex("(?:节次[：:]\\s*\\d{1,2}\\s*[-~至到,]\\s*\\d{1,2}\\s*节?|第?\\s*\\d{1,2}\\s*[-~至到,]\\s*\\d{1,2}\\s*节)")

    private fun extractWeeksFromBlock(text: String): List<Int> {
        val weeks = mutableListOf<Int>()
        for (m in WEEK_REGEX.findAll(text)) {
            val rangePart = m.groupValues[1]
            val parity = m.groupValues[2]
            val suffix = if (parity == "单" || parity == "双") parity else ""
            val spec = rangePart.split(',', '、').joinToString(",") { seg ->
                if (suffix.isNotEmpty() && seg.contains('-')) "$seg$suffix" else seg
            }
            weeks.addAll(WeekMerge.parseWeeksSpec(spec))
        }
        return weeks.filter { it in 1..30 }.distinct().sorted()
    }

    private fun extractNodeOverride(text: String): Pair<Int, Int>? {
        val m = Regex("(?:节次[：:]\\s*(\\d{1,2})\\s*[-~至到,]\\s*(\\d{1,2})|第?\\s*(\\d{1,2})\\s*[-~至到,]\\s*(\\d{1,2})\\s*节)").find(text)
            ?: return null
        val a = (m.groupValues[1].ifBlank { m.groupValues[3] }).toIntOrNull() ?: return null
        val b = (m.groupValues[2].ifBlank { m.groupValues[4] }).toIntOrNull() ?: return null
        return if (a in 1..20 && b in a..20) a to b else null
    }

    private fun looksLikeRoom(s: String): Boolean =
        Regex("[A-Za-z0-9]").containsMatchIn(s) ||
            s.contains("楼") || s.contains("室") || s.contains("机房") ||
            s.contains("场") || s.contains("馆") || s.contains("实训")

    private fun looksLikeTeacherName(s: String): Boolean =
        s.length in 2..4 && s.all { it in '\u4E00'..'\u9FA5' }
}
