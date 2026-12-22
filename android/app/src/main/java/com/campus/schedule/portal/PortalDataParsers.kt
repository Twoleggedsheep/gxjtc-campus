package com.campus.schedule.portal

import com.campus.schedule.core.CampusExtrasStore
import com.campus.schedule.core.GradeRecord
import com.campus.schedule.core.ImportedScheduleCourses
import com.campus.schedule.core.LeaveRecord
import org.json.JSONArray
import org.json.JSONObject

data class PageSnapshot(
    val url: String,
    val title: String,
    val text: String,
    val tables: List<List<List<String>>>,
)

/**
 * 校园网页统一快照抓取与解析器：
 * 一次注入 JS 同时提取页面 URL、标题、正文文本和全部表格（含同源 iframe），
 * 用于「网页自动捕获」与「后台静默一键抓取」。
 */
object PortalDataParsers {

    val EXTRACT_PAGE_SNAPSHOT_JS: String = """
        (function() {
            function extractDoc(doc, tablesOut, textsOut) {
                if (!doc) return;
                try {
                    if (doc.body) {
                        var bodyTxt = (doc.body.innerText || doc.body.textContent || '')
                            .replace(/\r/g, '')
                            .replace(/\u00A0/g, ' ')
                            .trim();
                        if (bodyTxt) textsOut.push(bodyTxt.slice(0, 15000));
                    }
                    var tables = doc.querySelectorAll('table');
                    for (var t = 0; t < tables.length; t++) {
                        var tbl = tables[t];
                        var trs = tbl.querySelectorAll('tr');
                        if (trs.length < 2) continue;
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
                        if (matrix.length >= 2) {
                            tablesOut.push(matrix);
                        }
                    }
                    var frames = doc.querySelectorAll('iframe, frame');
                    for (var f = 0; f < frames.length; f++) {
                        try {
                            var subDoc = frames[f].contentDocument || (frames[f].contentWindow && frames[f].contentWindow.document);
                            extractDoc(subDoc, tablesOut, textsOut);
                        } catch (e) {}
                    }
                } catch (e) {}
            }
            var tables = [];
            var texts = [];
            extractDoc(document, tables, texts);
            var mergedText = texts.join('\n').slice(0, 28000);
            return JSON.stringify({
                url: location.href || '',
                title: document.title || '',
                text: mergedText,
                tables: tables
            });
        })();
    """.trimIndent()

    fun parseSnapshotJson(rawJsResult: String): PageSnapshot? {
        if (rawJsResult.isBlank() || rawJsResult == "null") return null
        return runCatching {
            val jsonStr = WebScheduleParser.unwrapEvaluateJavascriptString(rawJsResult)
            val root = JSONObject(jsonStr)
            val tablesArr = root.optJSONArray("tables") ?: JSONArray()
            val tables = List(tablesArr.length()) { t ->
                val rowsArr = tablesArr.optJSONArray(t) ?: JSONArray()
                List(rowsArr.length()) { r ->
                    val colsArr = rowsArr.optJSONArray(r) ?: JSONArray()
                    List(colsArr.length()) { c -> colsArr.optString(c, "").trim() }
                }
            }
            PageSnapshot(
                url = root.optString("url", ""),
                title = root.optString("title", ""),
                text = root.optString("text", ""),
                tables = tables,
            )
        }.getOrNull()
    }

    /** 判断当前页面是否跳到了统一身份认证 / 登录门禁页（用于提醒用户正常登录一次，绝不绕过门禁）。 */
    fun looksLikeLoginPage(snapshot: PageSnapshot): Boolean {
        val u = snapshot.url.lowercase()
        val t = snapshot.title
        val body = snapshot.text
        if (u.contains("/cas/login") || u.contains("authserver") || u.contains("/login.aspx") || (u.contains("ids.") && u.contains("login"))) {
            return true
        }
        val titleHit = t.contains("统一身份认证") || t.contains("用户登录") || t.contains("系统登录") || t.equals("登录", ignoreCase = true)
        val bodySignals = listOf("统一身份认证", "请输入学号", "请输入用户名", "请输入密码", "忘记密码", "扫码登录", "登录超时", "请重新登录")
        val bodyHitCount = bodySignals.count { body.contains(it) }
        return titleHit || bodyHitCount >= 2
    }

    /** 从快照中解析课表。 */
    fun parseScheduleFromSnapshot(snapshot: PageSnapshot, tableId: Int): ImportedScheduleCourses? {
        var best = emptyList<com.campus.schedule.core.CourseEdit>()
        for (rows in snapshot.tables) {
            if (rows.size < 3) continue
            val parsed = WebScheduleParser.parseSingleTable(rows, tableId)
            if (parsed.size > best.size) {
                best = parsed
            }
        }
        if (best.isEmpty()) return null
        val courses = ImportedScheduleCourses(
            format = com.campus.schedule.core.ImportFormat.CSV,
            edits = best,
            suggestedMaxWeek = best.maxOfOrNull { it.endWeek }?.coerceIn(1, 30),
            suggestedNodes = best.maxOfOrNull { it.endNode }?.coerceIn(1, 20),
        )
        return com.campus.schedule.core.SchoolCalendar.suggest(courses, page = snapshot.text)
    }

    /** 从快照中解析宿舍剩余电量/电费。 */
    fun parsePowerFromSnapshot(snapshot: PageSnapshot): Pair<Float, String>? {
        CampusExtrasStore.extractPowerFromPageText(snapshot.text)?.let { return it }
        for (rows in snapshot.tables) {
            val flat = rows.joinToString("\n") { it.joinToString(" ") }
            CampusExtrasStore.extractPowerFromPageText(flat)?.let { return it }
        }
        return null
    }

    /** 从快照表格中解析课程成绩（兼容青果教务与一站式「我的成绩」常见表头）。 */
    fun parseGradesFromSnapshot(snapshot: PageSnapshot): List<GradeRecord> {
        val best = mutableListOf<GradeRecord>()
        for (rows in snapshot.tables) {
            if (rows.size < 2) continue
            var headerIdx = -1
            var nameCol = -1
            var scoreCol = -1
            var creditCol = -1
            var termCol = -1
            var gpaCol = -1

            for (r in 0 until minOf(rows.size, 4)) {
                val hdr = rows[r].map { it.replace(" ", "") }
                val nCol = hdr.indexOfFirst { it.contains("课程名") || it == "课程" || it.contains("科目") }
                val sCol = hdr.indexOfFirst {
                    it.contains("总评") || it.contains("最终成绩") || it == "成绩" || it.contains("课程成绩") || it.contains("得分") || it.contains("分数")
                }
                if (nCol >= 0 && sCol >= 0) {
                    headerIdx = r
                    nameCol = nCol
                    scoreCol = sCol
                    creditCol = hdr.indexOfFirst { it.contains("学分") }
                    termCol = hdr.indexOfFirst { it.contains("学期") || it.contains("学年") }
                    gpaCol = hdr.indexOfFirst { it.contains("绩点") || it.equals("GPA", true) }
                    break
                }
            }
            if (headerIdx < 0) continue

            val found = mutableListOf<GradeRecord>()
            for (r in (headerIdx + 1) until rows.size) {
                val row = rows[r]
                val name = row.getOrNull(nameCol)?.trim().orEmpty()
                    .replace(Regex("^\\[[^\\]]+\\]\\s*"), "")
                val score = row.getOrNull(scoreCol)?.trim().orEmpty()
                if (name.length < 2 || score.isBlank()) continue
                if (name.contains("合计") || name.contains("平均") || name.contains("总计")) continue
                if (!looksLikeScore(score)) continue

                found.add(
                    GradeRecord(
                        courseName = name,
                        score = score,
                        credit = if (creditCol >= 0) row.getOrNull(creditCol)?.trim().orEmpty() else "",
                        term = if (termCol >= 0) row.getOrNull(termCol)?.trim().orEmpty() else "",
                        gpa = if (gpaCol >= 0) row.getOrNull(gpaCol)?.trim().orEmpty() else "",
                    )
                )
            }
            if (found.size > best.size) {
                best.clear()
                best.addAll(found)
            }
        }
        return best.distinctBy { it.courseName to it.term }.take(80)
    }

    /** 从快照表格或正文中解析学生请假审批记录。 */
    fun parseLeavesFromSnapshot(snapshot: PageSnapshot): List<LeaveRecord> {
        val statusWords = listOf("已通过", "审批通过", "已同意", "已完结", "已结束", "已销假", "审批中", "待审批", "待审核", "处理中", "已驳回", "未通过", "已撤销", "草稿")
        val results = mutableListOf<LeaveRecord>()

        // 1. 优先从表格里找请假列表
        for (rows in snapshot.tables) {
            if (rows.size < 2) continue
            val hdr = rows.first().map { it.replace(" ", "") }
            val hasLeaveTableSignal = hdr.any {
                it.contains("请假") || it.contains("事由") || it.contains("审批") || it.contains("状态") || it.contains("流程")
            }
            if (!hasLeaveTableSignal) continue

            val titleCol = hdr.indexOfFirst { it.contains("类型") || it.contains("事由") || it.contains("标题") || it.contains("请假") }
            val statusCol = hdr.indexOfFirst { it.contains("状态") || it.contains("进度") || it.contains("结果") || it.contains("步骤") }
            val timeCol = hdr.indexOfFirst { it.contains("时间") || it.contains("日期") || it.contains("开始") }

            for (r in 1 until rows.size) {
                val row = rows[r]
                val joined = row.joinToString(" ")
                val matchedStatus = (if (statusCol >= 0) row.getOrNull(statusCol)?.trim().orEmpty() else "")
                    .ifBlank { statusWords.firstOrNull { joined.contains(it) }.orEmpty() }
                if (matchedStatus.isBlank()) continue

                val rawTitle = (if (titleCol >= 0) row.getOrNull(titleCol)?.trim().orEmpty() else "")
                    .ifBlank { row.firstOrNull { it.length in 2..30 && it != matchedStatus }.orEmpty() }
                    .ifBlank { "学生请假" }
                val rawTime = if (timeCol >= 0) row.getOrNull(timeCol)?.trim().orEmpty() else {
                    Regex("20\\d{2}[-/.]\\d{1,2}[-/.]\\d{1,2}").find(joined)?.value.orEmpty()
                }
                results.add(LeaveRecord(title = rawTitle, status = matchedStatus, timeRange = rawTime))
            }
        }

        // 2. 兜底：若页面是卡片式列表（非 <table>），按行匹配含请假+审批状态词的段落
        if (results.isEmpty()) {
            val lines = snapshot.text.lines().map { it.trim() }.filter { it.length in 4..80 }
            for (i in lines.indices) {
                val line = lines[i]
                if (!line.contains("请假") && !line.contains("事假") && !line.contains("病假")) continue
                val window = lines.subList(i, minOf(lines.size, i + 4)).joinToString(" ")
                val st = statusWords.firstOrNull { window.contains(it) } ?: continue
                val dateMatch = Regex("20\\d{2}[-/.]\\d{1,2}[-/.]\\d{1,2}").find(window)?.value.orEmpty()
                results.add(LeaveRecord(title = line.take(24), status = st, timeRange = dateMatch))
            }
        }

        return results.distinctBy { listOf(it.title, it.status, it.timeRange) }.take(20)
    }

    private fun looksLikeScore(s: String): Boolean {
        if (s.toFloatOrNull() != null) return true
        val grades = listOf("优秀", "良好", "中等", "及格", "不及格", "合格", "不合格", "通过", "未通过", "优", "良", "中", "差", "A", "B", "C", "D", "F")
        return grades.any { s.equals(it, ignoreCase = true) || s.startsWith(it, ignoreCase = true) }
    }
}
