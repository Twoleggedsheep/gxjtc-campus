package com.campus.schedule.portal

import android.webkit.CookieManager
import com.campus.schedule.core.SemesterRules
import com.campus.schedule.core.CampusDate
import com.campus.schedule.core.CourseEdit
import com.campus.schedule.core.GradeRecord
import com.campus.schedule.core.ImportFormat
import com.campus.schedule.core.ImportedScheduleCourses
import com.campus.schedule.core.LeaveRecord
import com.campus.schedule.core.RepairRecord
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class AisSyncResult(
    val needsLogin: Boolean = false,
    val semesterUsed: String = "",
    val account: String = "",
    val gradesChecked: Boolean = false,
    val countsChecked: Boolean = false,
    val unavailable: Boolean = false,
    val schedule: ImportedScheduleCourses? = null,
    val grades: List<GradeRecord> = emptyList(),
    val leaves: List<LeaveRecord> = emptyList(),
    val repairs: List<RepairRecord> = emptyList(),
    val workflowChecked: Boolean = false,
    val pendingWorkflowCount: Int = 0,
    val unreadNoticeCount: Int = 0,
)

/**
 * 广西交通职业技术学院一站式服务平台（ais.gxjtc.edu.cn）原生数据客户端：
 * 复用用户在 Campus 内置浏览器正常登录后的 Cookie，直调 `/api/current` 与 `/api/ais/query`，
 * 拉取整学期完整课表（`gxjzy:jw:get_timetables`）与全部成绩（`gxjzy:jw:get_scores_gly`）。
 * 绝不绕过任何登录或验证码门禁：Cookie 失效时立即返回 `needsLogin = true`。
 */
object AisPortalClient {

    private const val BASE_URL = "https://ais.gxjtc.edu.cn"
    private const val USER_AGENT =
        "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

    suspend fun fetchTimetableAndGrades(
        tableId: Int,
        pageText: String = "",
        onProgress: (String) -> Unit = {},
    ): AisSyncResult = withContext(Dispatchers.IO) {
        val cookie = readAisCookie()
        if (cookie.isBlank()) {
            return@withContext AisSyncResult(needsLogin = true)
        }

        // 1. 校验登录状态并获取当前学号（注意：学校接口把 identity 包在 data.identity 下！）
        val currentJson = httpGetJson("$BASE_URL/api/current", cookie)
            ?: return@withContext AisSyncResult(unavailable = true)
        val staffId = extractStaffId(currentJson)
        if (staffId.isBlank()) {
            return@withContext AisSyncResult(needsLogin = true)
        }

        // 仅取本学期。学期未排课时不能退回上一学期。
        onProgress("正在读取本学期课表...")
        val profile = currentJson.optJSONObject("data")
        val candidates = pickCandidateSemesters(emptyList(), CampusDate.today(), profile)

        // 3. 按候选学期依次尝试拉取完整 13×8 学期课表矩阵
        var schedule: ImportedScheduleCourses? = null
        var usedSemester = ""
        for (sem in candidates) {
            val mat = queryAis(
                cookie = cookie,
                name = "gxjzy:jw:get_timetables",
                args = JSONObject().put("current_semester", sem),
            )
            val meta = mat as? JSONObject
            if (!matchesSemester(meta, sem)) continue
            val rows = mat as? JSONArray ?: meta?.optJSONArray("timetables") ?: meta?.optJSONArray("rows")
            if (rows != null) {
                val parsed = parseAisTimetableMatrix(rows, tableId)
                if (parsed != null && parsed.edits.isNotEmpty()) {
                    schedule = com.campus.schedule.core.SchoolCalendar.suggest(
                        parsed, sem, pageText, meta ?: profile
                    )
                    usedSemester = sem
                    break
                }
            }
        }

        // 4. 拉取全部课程成绩
        onProgress("正在读取课程成绩...")
        val scoresRaw = queryAis(
            cookie = cookie,
            name = "gxjzy:jw:get_scores_gly",
            args = JSONObject().put("student_id", staffId),
        )
        val grades = if (scoresRaw is JSONArray) parseAisGradesMatrix(scoresRaw) else emptyList()

        // 5. 拉取「我的申请」流程列表（实时同步学生请假 + 网络报修处理进度）及待办/未读数
        onProgress("正在同步请假与网络报修进度...")
        val processesArr = loadWorkflows { offset ->
            val body = JSONObject().put("is_creator", "yes").put("limit", 25).put("offset", offset)
            httpPostJson("$BASE_URL/api/ais/ebpm/list", cookie, body.toString())
                ?.optJSONObject("data")?.optJSONArray("processes")
        }
        val (leaves, repairs) = processesArr?.let(::parseEbpmProcesses) ?: (emptyList<LeaveRecord>() to emptyList())

        val meResp = httpGetJson("$BASE_URL/api/ais/me", cookie)
        val meData = meResp?.optJSONObject("data")
        val pendingCount = meData?.optInt("pending_workflow_count", 0) ?: 0
        val unreadCount = meData?.optInt("unread_count", 0) ?: 0

        AisSyncResult(
            needsLogin = false,
            semesterUsed = usedSemester,
            schedule = schedule,
            grades = grades,
            leaves = leaves,
            repairs = repairs,
            workflowChecked = processesArr != null,
            account = staffId,
            countsChecked = meData?.has("pending_workflow_count") == true && meData.has("unread_count"),
            gradesChecked = scoresRaw is JSONArray && (scoresRaw.length() == 0 || grades.isNotEmpty()),
            pendingWorkflowCount = pendingCount,
            unreadNoticeCount = unreadCount,
        )
    }

    internal fun loadWorkflows(page: (Int) -> JSONArray?): JSONArray? {
        val rows = JSONArray()
        val seen = hashSetOf<String>()
        repeat(40) {
            val batch = page(rows.length()) ?: return null
            if (batch.length() == 0) return rows
            if (!seen.add(batch.toString())) return null
            for (i in 0 until batch.length()) rows.put(batch.optJSONObject(i) ?: return null)
            if (batch.length() < 25) return rows
        }
        return null
    }

    private fun readAisCookie(): String = runCatching {
        val cm = CookieManager.getInstance()
        val candidates = listOf(
            cm.getCookie("$BASE_URL/api/current").orEmpty(),
            cm.getCookie("$BASE_URL/ais/home").orEmpty(),
            cm.getCookie(BASE_URL).orEmpty(),
        )
        // 合并不同路径下可能存在的全部 Cookie 键值对（去重保留最长）
        val map = linkedMapOf<String, String>()
        for (raw in candidates) {
            raw.split(';').forEach { part ->
                val idx = part.indexOf('=')
                if (idx > 0) {
                    val k = part.substring(0, idx).trim()
                    val v = part.substring(idx + 1).trim()
                    if (k.isNotBlank()) map[k] = v
                }
            }
        }
        map.entries.joinToString("; ") { "${it.key}=${it.value}" }
    }.getOrDefault("")

    /** 兼容学校 `/api/current` 真实结构 `data.identity.claims.staff_id` 及兜底字段。 */
    internal fun extractStaffId(currentJson: JSONObject): String {
        val dataObj = currentJson.optJSONObject("data")
        val identity = dataObj?.optJSONObject("identity")
            ?: currentJson.optJSONObject("identity")
        val claims = identity?.optJSONObject("claims")
            ?: dataObj?.optJSONObject("claims")
            ?: currentJson.optJSONObject("claims")

        return listOf(
            claims?.optString("staff_id", "").orEmpty(),
            claims?.optString("unique_id", "").orEmpty(),
            identity?.optString("name", "").orEmpty(),
        ).firstOrNull { it.isNotBlank() && it != "null" }?.trim().orEmpty()
    }

    private suspend fun queryAis(cookie: String, name: String, args: JSONObject): Any? {
        val body = JSONObject().put("name", name).put("args", args).toString()
        val first = httpPostJson("$BASE_URL/api/ais/query", cookie, body) ?: return null
        extractReadyResult(first)?.let { return it }

        val uuid = first.optJSONObject("data")?.optString("uuid", "").orEmpty()
            .ifBlank { first.optString("uuid", "") }
        if (uuid.isBlank()) return null

        val encodedUuid = URLEncoder.encode(uuid, "UTF-8")
        repeat(10) {
            delay(1_200L)
            val polled = httpPostJson("$BASE_URL/api/ais/query?uuid=$encodedUuid", cookie, "{}")
                ?: return@repeat
            extractReadyResult(polled)?.let { return it }
            val code = polled.optString("code", "")
            val status = polled.optString("status", "")
            if (code.isNotBlank() && code != "TaskNotReady" && status == "error") {
                return null
            }
        }
        return null
    }

    private fun extractReadyResult(resp: JSONObject): Any? {
        val code = resp.optString("code", "")
        if (code == "TaskNotReady") return null
        val data = resp.optJSONObject("data") ?: return null
        if (!data.has("result") || data.isNull("result")) return null
        return data.get("result")
    }

    private fun httpGetJson(urlStr: String, cookie: String): JSONObject? = runCatching {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            instanceFollowRedirects = false
            connectTimeout = 6_000
            readTimeout = 8_000
            setRequestProperty("Cookie", cookie)
            setRequestProperty("Accept", "application/json, text/plain, */*")
            setRequestProperty("Referer", "$BASE_URL/ais/home")
            setRequestProperty("User-Agent", USER_AGENT)
        }
        try {
            if (conn.responseCode !in 200..299) return@runCatching null
            val text = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }.trim()
            if (!text.startsWith("{")) return@runCatching null
            JSONObject(text)
        } finally {
            conn.disconnect()
        }
    }.getOrNull()

    private fun httpPostJson(urlStr: String, cookie: String, jsonBody: String): JSONObject? = runCatching {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            instanceFollowRedirects = false
            connectTimeout = 6_000
            readTimeout = 10_000
            doOutput = true
            setRequestProperty("Cookie", cookie)
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            setRequestProperty("Accept", "application/json, text/plain, */*")
            setRequestProperty("Origin", BASE_URL)
            setRequestProperty("Referer", "$BASE_URL/ais/workflow_details_jw?id=jiaowu/1")
            setRequestProperty("User-Agent", USER_AGENT)
        }
        try {
            conn.outputStream.use { it.write(jsonBody.toByteArray(Charsets.UTF_8)) }
            if (conn.responseCode !in 200..299) return@runCatching null
            val text = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }.trim()
            if (!text.startsWith("{")) return@runCatching null
            JSONObject(text)
        } finally {
            conn.disconnect()
        }
    }.getOrNull()

    /** 根据当前日期推算广西交职院学期编号（格式 `YY-YY-1/2`），并构造优先尝试列表。 */
    internal fun pickCandidateSemesters(available: List<String>, today: CampusDate,
                                       profile: JSONObject? = null): List<String> {
        val declared = profile?.let {
            SemesterRules.canonical(it.optString("current_semester", it.optString("currentSemester", "")))
        }
        val expected = declared ?: SemesterRules.code(today)
        return listOf(available.firstOrNull { it == expected } ?: expected)
    }

    internal fun matchesSemester(meta: JSONObject?, expected: String): Boolean {
        if (meta == null) return true
        return listOf("semester", "current_semester", "currentSemester").all { key ->
            val reported = SemesterRules.canonical(meta.optString(key, ""))
            reported == null || reported == expected
        }
    }

    private data class SlotEntry(
        val day: Int,
        val node: Int,
        val courseName: String,
        val teacher: String,
        val room: String,
        val startWeek: Int,
        val endWeek: Int,
    )

    /**
     * 解析广西交职院 `gxjzy:jw:get_timetables` 返回的 13×8 二维字符串数组：
     * - row 0..12 对应第 1..13 节
     * - col 1..7 对应周一..周日
     * - 单元格格式：`<课程名> <教师> <教室> <起始周>-<结束周>`（多门课用 `/` 分隔）
     * 自动合并连续节次（例如 9, 10, 11, 12 合并为 9-12 节）与多周段。
     */
    internal fun parseAisTimetableMatrix(matrix: JSONArray, tableId: Int): ImportedScheduleCourses? {
        val slots = mutableListOf<SlotEntry>()
        for (r in 0 until matrix.length()) {
            val row = matrix.optJSONArray(r) ?: continue
            val node = row.optString(0, "").trim().toIntOrNull() ?: (r + 1)
            if (node !in 1..20) continue
            for (day in 1..7) {
                val cell = row.optString(day, "").trim()
                if (cell.isBlank()) continue
                parseAisCell(cell).forEach { parsed ->
                    slots.add(
                        SlotEntry(
                            day = day,
                            node = node,
                            courseName = parsed.courseName,
                            teacher = parsed.teacher,
                            room = parsed.room,
                            startWeek = parsed.startWeek,
                            endWeek = parsed.endWeek,
                        )
                    )
                }
            }
        }
        if (slots.isEmpty()) return null

        // 1. 同一天同一课程+老师+教室+周次段，把连续节次合并成连堂课（如 1-2节、9-12节）
        data class NodeKey(
            val day: Int,
            val courseName: String,
            val teacher: String,
            val room: String,
            val startWeek: Int,
            val endWeek: Int,
        )

        data class MergedBlock(
            val day: Int,
            val startNode: Int,
            val endNode: Int,
            val courseName: String,
            val teacher: String,
            val room: String,
            val startWeek: Int,
            val endWeek: Int,
        )

        val blocks = mutableListOf<MergedBlock>()
        val groupedByKey = slots.groupBy {
            NodeKey(it.day, it.courseName, it.teacher, it.room, it.startWeek, it.endWeek)
        }
        for ((k, list) in groupedByKey) {
            val sortedNodes = list.map { it.node }.distinct().sorted()
            var runStart = sortedNodes.first()
            var runPrev = runStart
            for (i in 1 until sortedNodes.size) {
                val n = sortedNodes[i]
                if (n == runPrev + 1) {
                    runPrev = n
                } else {
                    blocks.add(MergedBlock(k.day, runStart, runPrev, k.courseName, k.teacher, k.room, k.startWeek, k.endWeek))
                    runStart = n
                    runPrev = n
                }
            }
            blocks.add(MergedBlock(k.day, runStart, runPrev, k.courseName, k.teacher, k.room, k.startWeek, k.endWeek))
        }

        // 2. 同一天、同节次、同课程+老师+教室，把多个周次段（如 1-8 和 10-16）合为同一条 CourseEdit
        data class WeekMergeKey(
            val day: Int,
            val startNode: Int,
            val endNode: Int,
            val courseName: String,
            val teacher: String,
            val room: String,
        )

        val edits = blocks.groupBy {
            WeekMergeKey(it.day, it.startNode, it.endNode, it.courseName, it.teacher, it.room)
        }.map { (k, segs) ->
            val allWeeks = segs.flatMap { (it.startWeek..it.endWeek).toList() }
                .filter { it in 1..30 }
                .distinct()
                .sorted()
                .ifEmpty { (1..16).toList() }
            CourseEdit(
                courseName = k.courseName,
                day = k.day,
                startNode = k.startNode,
                endNode = k.endNode,
                startWeek = allWeeks.first(),
                endWeek = allWeeks.last(),
                weekList = allWeeks,
                tableId = tableId,
                room = k.room,
                teacher = k.teacher,
            )
        }.sortedWith(compareBy<CourseEdit> { it.day }.thenBy { it.startNode }.thenBy { it.startWeek })

        val maxWeek = edits.maxOfOrNull { it.endWeek }?.coerceIn(1, 30)
        val maxNode = edits.maxOfOrNull { it.endNode }?.coerceIn(1, 20)
        return ImportedScheduleCourses(
            format = ImportFormat.CSV,
            edits = edits,
            suggestedMaxWeek = maxWeek,
            suggestedNodes = maxNode,
        )
    }

    private data class ParsedCellItem(
        val courseName: String,
        val teacher: String,
        val room: String,
        val startWeek: Int,
        val endWeek: Int,
    )

    private fun parseAisCell(cell: String): List<ParsedCellItem> {
        // 先按周次范围后的 `/` 或换行拆分多个课程（避免误拆教室名中的斜杠）
        val pieces = cell
            .replace("\r\n", "\n")
            .split(Regex("(?<=\\d-\\d{1,2})\\s*[/,]\\s*|\\n+"))
            .map { it.trim().trimEnd('/', ',') }
            .filter { it.isNotBlank() }

        val out = mutableListOf<ParsedCellItem>()
        // 学生端标准格式：<课程名> <教师> <教室> <起始周>-<结束周>
        val studentRegex = Regex("^(.+?)\\s+(\\S+)\\s+(.+?)\\s+(\\d{1,2})-(\\d{1,2})[,/\\s]*$")
        // 兜底：无教室格式 <课程名> <教师> <起始周>-<结束周>
        val noRoomRegex = Regex("^(.+?)\\s+(\\S+)\\s+(\\d{1,2})-(\\d{1,2})[,/\\s]*$")

        for (piece in pieces) {
            val m1 = studentRegex.matchEntire(piece)
            if (m1 != null) {
                val sw = m1.groupValues[4].toIntOrNull() ?: continue
                val ew = m1.groupValues[5].toIntOrNull() ?: continue
                if (sw in 1..30 && ew in sw..30) {
                    out.add(
                        ParsedCellItem(
                            courseName = m1.groupValues[1].trim(),
                            teacher = m1.groupValues[2].trim(),
                            room = m1.groupValues[3].trim(),
                            startWeek = sw,
                            endWeek = ew,
                        )
                    )
                    continue
                }
            }
            val m2 = noRoomRegex.matchEntire(piece)
            if (m2 != null) {
                val sw = m2.groupValues[3].toIntOrNull() ?: continue
                val ew = m2.groupValues[4].toIntOrNull() ?: continue
                if (sw in 1..30 && ew in sw..30) {
                    out.add(
                        ParsedCellItem(
                            courseName = m2.groupValues[1].trim(),
                            teacher = m2.groupValues[2].trim(),
                            room = "",
                            startWeek = sw,
                            endWeek = ew,
                        )
                    )
                }
            }
        }
        return out
    }

    /**
     * 解析广西交职院 `gxjzy:jw:get_scores_gly` 返回的 13 列成绩数组：
     * `[班级, 学号, 姓名, 课程类型, 学期, 课程名称, 类别, 学时, 学分, 成绩, 考试性质, 绩点, 课程代码]`
     */
    internal fun parseAisGradesMatrix(matrix: JSONArray): List<GradeRecord> {
        val out = mutableListOf<GradeRecord>()
        for (i in 0 until matrix.length()) {
            val row = matrix.optJSONArray(i) ?: continue
            if (row.length() < 10) continue
            val term = row.optString(4, "").trim()
            val courseName = row.optString(5, "").trim()
            val credit = row.optString(8, "").trim()
            val score = row.optString(9, "").trim()
            val gpa = if (row.length() > 11) row.optString(11, "").trim() else ""

            if (courseName.isBlank() || score.isBlank()) continue
            if (courseName == "课程名称" || score == "成绩") continue

            out.add(
                GradeRecord(
                    courseName = courseName,
                    score = score,
                    credit = credit,
                    term = term,
                    gpa = gpa,
                )
            )
        }
        // 最新学期排在最前面
        return out.distinct()
            .sortedByDescending { it.term }

    }

    /**
     * 解析一站式 `/api/ais/ebpm/list` 返回的流程列表：
     * 自动分类为「学生请假」与「网络报修」记录，提取真实实时审批/处理状态。
     */
    internal fun parseEbpmProcesses(processes: JSONArray): Pair<List<LeaveRecord>, List<RepairRecord>> {
        val leaves = mutableListOf<LeaveRecord>()
        val repairs = mutableListOf<RepairRecord>()

        for (i in 0 until processes.length()) {
            val item = processes.optJSONObject(i) ?: continue
            val name = item.optString("name", "").trim()
            val extType = item.optString("external_type", "").uppercase()
            val rawStatus = item.optString("status", "").uppercase()
            val createdAt = item.optString("created_at", "").trim().take(16).replace('T', ' ')
            val attrs = item.optJSONObject("attributes")

            val stepState = attrs?.optJSONArray("steps")?.let { arr ->
                if (arr.length() > 0) arr.optJSONObject(arr.length() - 1)?.optString("state_name", "").orEmpty() else ""
            }.orEmpty().trim()
            val statusDesc = attrs?.optString("status_desc", "").orEmpty().trim()
            val resultType = attrs?.optString("result_type", "").orEmpty().lowercase()

            val displayStatus = when {
                statusDesc.isNotBlank() -> statusDesc
                stepState.isNotBlank() -> stepState
                resultType == "approved" -> "已通过"
                resultType == "rejected" -> "已驳回"
                resultType == "closed" -> "已关闭"
                rawStatus == "PENDING" -> "待审批"
                rawStatus == "RUNNING" -> "处理中"
                rawStatus == "DONE" -> "已完成"
                else -> rawStatus.ifBlank { "进行中" }
            }

            val isRepair = extType.contains("NBX") || name.contains("报修") || name.contains("维修")
            val isLeave = !isRepair && (extType.contains("TONGDA_OA") || extType.contains("DELEGATED_PROCESS") || name.contains("请假"))

            when {
                isRepair -> repairs.add(
                    RepairRecord(
                        title = name.ifBlank { "网络报修" },
                        status = displayStatus,
                        timeRange = createdAt,
                    )
                )
                isLeave -> leaves.add(
                    LeaveRecord(
                        title = name.ifBlank { "学生请假" },
                        status = displayStatus,
                        timeRange = createdAt,
                    )
                )
            }
        }
        return leaves to repairs
    }
}
