package com.campus.schedule.core

import org.json.JSONObject
import java.io.File

object CampusStore {

    val DEFAULT_COLORS = listOf(
        "#2563EB", "#0891B2", "#059669", "#D97706",
        "#DC2626", "#7C3AED", "#DB2777", "#4F46E5",
    )

    private val oldTimes = listOf(
            "08:00" to "08:45", "08:55" to "09:40", "10:00" to "10:45", "10:55" to "11:40",
            "14:00" to "14:45", "14:55" to "15:40", "16:00" to "16:45", "16:55" to "17:40",
            "18:30" to "19:15", "19:25" to "20:10", "20:20" to "21:05", "21:15" to "22:00",
    )

    // Only migrate full, untouched legacy timetables in local storage.
    private fun upgradeBells(data: AppData): AppData {
        val byId = data.timeDetails.groupBy { it.timeTable }
        val legacy = data.timeTables.filter { tt ->
            tt.name == "默认作息" && tt.courseLen == 45 &&
                byId[tt.id]?.sortedBy { it.node }?.map { it.node to (it.startTime to it.endTime) } ==
                    oldTimes.mapIndexed { i, range -> i + 1 to range }
        }.map { it.id }.toSet()
        if (legacy.isEmpty()) return data
        return data.copy(
            timeTables = data.timeTables.map { if (it.id in legacy) it.copy(courseLen = SchoolBells.MINUTES) else it },
            timeDetails = data.timeDetails.map {
                if (it.timeTable in legacy) TimeDetail(node = it.node, timeTable = it.timeTable) else it
            },
        )
    }

    fun createDefaultAppData(): AppData {
        val defaultTimes = SchoolBells.periods.indices.map { TimeDetail(node = it + 1) }
        return AppData(
            courses = emptyList(),
            details = emptyList(),
            timeTables = listOf(TimeTableCompat(id = 1, name = "默认作息")),
            timeDetails = defaultTimes,
            tables = listOf(
                TableCompat(
                    id = 1,
                    tableName = "我的课表",
                    startDate = CampusDate.today().let { it.addDays(1L - it.weekday()).format() },
                    maxWeek = 20,
                    nodes = 12,
                    timeTable = 1,
                )
            ),
        )
    }

    private fun decode(text: String): AppData {
        val json = JSONObject(text)
        require(json.has("courses") && json.has("details"))
        val data = AppData.fromJson(json).also { require(it.tables.isNotEmpty()) }
        return if (json.has("bellRevision")) data else upgradeBells(data)
    }
    fun readValid(file: File) = SafeJson.read(file, ::decode)
    fun loadOrInit(file: File): AppData = SafeJson.read(file, ::decode) ?: createDefaultAppData()

    fun save(file: File, data: AppData) {
        SafeJson.write(file, data.toJson().toString()) { decode(it) }
    }

    fun activeTable(data: AppData, tableId: Int? = data.selectedTable): TableCompat {
        if (tableId != null) {
            data.tables.find { it.id == tableId }?.let { return it }
        }
        return data.tables.firstOrNull() ?: createDefaultAppData().tables.first()
    }

    fun listCourses(data: AppData, tableId: Int): List<CourseBean> {
        val baseMap = data.courses.filter { it.tableId == tableId }.associateBy { it.id }
        return data.details.mapIndexedNotNull { idx, d ->
            if (d.tableId != tableId) return@mapIndexedNotNull null
            val base = baseMap[d.id] ?: CourseBase(id = d.id, tableId = tableId)
            mergeCourse(base, d, detailIndex = idx)
        }
    }

    fun coursesForWeek(data: AppData, tableId: Int, week: Int): List<CourseBean> {
        val weekType = if (week % 2 == 0) 2 else 1
        return listCourses(data, tableId)
            .filter { c -> c.inWeek(week) && (c.type == 0 || c.type == weekType) }
            .sortedWith(compareBy<CourseBean> { it.day }.thenBy { it.startNode })
    }

    fun coursesForDay(data: AppData, tableId: Int, day: Int, week: Int): List<CourseBean> =
        coursesForWeek(data, tableId, week).filter { it.day == day }.sortedBy { it.startNode }

    fun effectiveTimeDetails(data: AppData, tableId: Int): List<TimeDetail> {
        val ttId = data.tables.find { it.id == tableId }?.timeTable ?: 0
        val resolved = if (ttId > 0 && data.timeDetails.any { it.timeTable == ttId }) {
            ttId
        } else {
            data.timeTables.firstOrNull()?.id
                ?: data.timeDetails.firstOrNull()?.timeTable
                ?: 1
        }
        return data.timeDetails.filter { it.timeTable == resolved }.sortedBy { it.node }
    }

    fun courseTimeRange(course: CourseBean, timeDetails: List<TimeDetail>): Pair<String, String> {
        if (course.ownTime && course.startTime.isNotBlank() && course.endTime.isNotBlank()) {
            return course.startTime to course.endTime
        }
        val start = timeDetails.find { it.node == course.startNode }?.startTime ?: "--:--"
        val endNode = course.startNode + course.step - 1
        val end = timeDetails.find { it.node == endNode }?.endTime ?: "--:--"
        return start to end
    }

    fun nextCourseId(data: AppData): Int = (data.courses.maxOfOrNull { it.id } ?: 0) + 1

    fun addCourse(data: AppData, edit: CourseEdit): AppData {
        val id = if (edit.id > 0) edit.id else nextCourseId(data)
        val color = edit.color.ifBlank { DEFAULT_COLORS[(id - 1).coerceAtLeast(0) % DEFAULT_COLORS.size] }
        val base = CourseBase(
            id = id,
            courseName = edit.courseName.trim(),
            color = color,
            tableId = edit.tableId,
            note = edit.note.trim(),
            credit = edit.credit,
        )
        val newDetails = WeekMerge.expandEditToDetails(edit.copy(id = id, color = color))
        val updatedCourses = if (data.courses.any { it.tableId == edit.tableId && it.id == id })
            data.courses else data.courses + base
        return data.copy(
            courses = updatedCourses,
            details = data.details + newDetails,
        )
    }

    fun updateDetailAndBase(
        data: AppData,
        detailIndex: Int,
        edit: CourseEdit,
    ): AppData {
        if (detailIndex !in data.details.indices) return data
        if (data.details[detailIndex].let { it.tableId != edit.tableId || it.id != edit.id }) return data
        val base = CourseBase(
            id = edit.id,
            courseName = edit.courseName.trim(),
            color = edit.color.ifBlank { "#2563EB" },
            tableId = edit.tableId,
            note = edit.note.trim(),
            credit = edit.credit,
        )
        val updatedCourses = data.courses.filterNot { it.tableId == edit.tableId && it.id == edit.id } + base
        val expanded = WeekMerge.expandEditToDetails(edit)
        val newDetails = data.details.toMutableList()
        newDetails.removeAt(detailIndex)
        newDetails.addAll(detailIndex, expanded)
        return data.copy(courses = updatedCourses, details = newDetails)
    }

    /** 按实际周列表删除，兼容单双周的非对齐边界。 */
    fun deleteDetailThisWeek(data: AppData, detailIndex: Int, week: Int): AppData {
        if (detailIndex !in data.details.indices) return data
        val list = data.details.toMutableList()
        val d = list[detailIndex]
        if (week !in d.startWeek..d.endWeek || (d.type != 0 && d.type != 2 - week % 2)) return data
        val remaining = (d.startWeek..d.endWeek).filter {
            it != week && (d.type == 0 || d.type == 2 - it % 2)
        }
        list.removeAt(detailIndex)
        list.addAll(detailIndex, WeekMerge.mergeWeeks(remaining).map {
            d.copy(startWeek = it.startWeek, endWeek = it.endWeek, type = it.type)
        })
        val bases = if (list.any { it.id == d.id && it.tableId == d.tableId }) data.courses
            else data.courses.filterNot { it.id == d.id && it.tableId == d.tableId }
        return data.copy(courses = bases, details = list)
    }

    fun deleteCourse(data: AppData, courseId: Int, tableId: Int = activeTable(data).id): AppData = data.copy(
        courses = data.courses.filterNot { it.id == courseId && it.tableId == tableId },
        details = data.details.filterNot { it.id == courseId && it.tableId == tableId },
    )

    fun updateTableConfig(
        data: AppData,
        tableId: Int,
        tableName: String,
        startDate: String,
        maxWeek: Int,
        nodes: Int,
    ): AppData {
        val updatedTables = data.tables.map { t ->
            if (t.id == tableId) {
                t.copy(
                    tableName = tableName.trim().ifBlank { "我的课表" },
                    startDate = startDate.trim(),
                    maxWeek = maxWeek.coerceIn(1, 30),
                    nodes = nodes.coerceIn(1, 20),
                )
            } else t
        }
        return data.copy(tables = updatedTables)
    }

    fun parseTimes(text: String, nodes: Int, timeTable: Int): List<TimeDetail> {
        val lines = text.lines().map { it.trim() }.filter { it.isNotBlank() }
        require(lines.size == nodes) { "请按节次填写 " + nodes + " 行时间" }
        var lastEnd = 0
        fun clock(minutes: Int) = String.format(java.util.Locale.ROOT, "%02d:%02d", minutes / 60, minutes % 60)
        return lines.mapIndexed { index, line ->
            val parts = line.replace('：', ':').replace('–', '-').split('-')
            val start = parts.firstOrNull()?.trim()?.let(TimeUtils::parseHhmm)
            val end = parts.getOrNull(1)?.trim()?.let(TimeUtils::parseHhmm)
            require(parts.size == 2 && start != null && end != null && start >= lastEnd && end > start) {
                "第 " + (index + 1) + " 节时间无效或重叠，请按 08:40-09:20 填写"
            }
            lastEnd = end
            TimeDetail(index + 1, clock(start), clock(end), timeTable)
        }
    }

    fun setTimes(data: AppData, tableId: Int, times: List<TimeDetail>): AppData {
        val table = activeTable(data, tableId)
        val shared = table.timeTable <= 0 || data.tables.any { it.id != tableId &&
            (it.timeTable == table.timeTable || it.timeTable == 0) }
        val id = if (shared) (data.timeTables.maxOfOrNull { it.id } ?: 0) + 1 else table.timeTable
        val clocks = if (data.timeTables.any { it.id == id }) data.timeTables else
            data.timeTables + TimeTableCompat(id = id, name = table.tableName + "作息")
        val schoolHours = times.isNotEmpty() && times.all {
            SchoolBells.periods.getOrNull(it.node - 1) == (it.startTime to it.endTime)
        }
        return data.copy(timeTables = clocks.map {
            if (schoolHours && it.id == id) it.copy(courseLen = SchoolBells.MINUTES, sameLen = true, sameBreakLen = false) else it
        },
            tables = data.tables.map { if (it.id == tableId) it.copy(timeTable = id) else it },
            timeDetails = data.timeDetails.filterNot { it.timeTable == id } + times.map { it.copy(timeTable = id) })
    }

    fun newTable(data: AppData): AppData {
        val fresh = createDefaultAppData()
        val id = (data.tables.maxOfOrNull { it.id } ?: 0) + 1
        val tt = (data.timeTables.maxOfOrNull { it.id } ?: 0) + 1
        return data.copy(selectedTable = id,
            tables = data.tables + fresh.tables.single().copy(id = id, tableName = "课表 " + id, timeTable = tt),
            timeTables = data.timeTables + fresh.timeTables.single().copy(id = tt),
            timeDetails = data.timeDetails + fresh.timeDetails.map { it.copy(timeTable = tt) })
    }

    fun applyBackup(data: AppData, backup: ImportedBackup, replace: Boolean = true): AppData {
        val table = activeTable(data)
        val id = table.id
        val restore = replace || data.details.none { it.tableId == id }
        val ttId = (data.timeTables.maxOfOrNull { it.id } ?: 0) + 1
        val ids = backup.bases.mapIndexed { i, b -> b.id to (nextCourseId(data) + i) }.toMap()
        val incoming = backup.bases.map { it.copy(tableId = id, id = ids.getValue(it.id)) }
        val details = backup.details.map { it.copy(tableId = id, id = ids.getValue(it.id)) }
        val newTable = if (restore) backup.table.copy(id = id, timeTable = ttId) else table.copy(
            maxWeek = maxOf(table.maxWeek, backup.table.maxWeek),
            nodes = maxOf(table.nodes, backup.table.nodes)
        )
        val others = data.tables.filterNot { it.id == id }
        val retired = if (restore && others.none { it.timeTable == table.timeTable || it.timeTable == 0 }) table.timeTable else null
        return data.copy(
            selectedTable = id,
            semesters = if (restore) data.semesters.filterNot { it.tableId == id } else data.semesters,
            tables = data.tables.map { if (it.id == id) newTable else it },
            courses = data.courses.filterNot { restore && it.tableId == id } + incoming,
            details = data.details.filterNot { restore && it.tableId == id } + details,
            timeTables = if (!restore) data.timeTables else data.timeTables.filterNot { it.id == retired } + backup.timeTable.copy(id = ttId),
            timeDetails = if (!restore) data.timeDetails else data.timeDetails.filterNot { it.timeTable == retired } + backup.timeDetails.map { it.copy(timeTable = ttId) }
        )
    }

    fun applyImportedCourses(
        data: AppData,
        tableId: Int,
        imported: ImportedScheduleCourses,
        replaceExisting: Boolean,
    ): AppData {
        var cur = if (replaceExisting) {
            data.copy(
                courses = data.courses.filterNot { it.tableId == tableId },
                details = data.details.filterNot { it.tableId == tableId },
            )
        } else {
            data
        }
        val table = activeTable(cur, tableId)
        val newStart = imported.suggestedStartDate ?: table.startDate
        val newMaxWeek = maxOf(table.maxWeek, imported.suggestedMaxWeek ?: table.maxWeek).coerceIn(1, 30)
        val newNodes = maxOf(table.nodes, imported.suggestedNodes ?: table.nodes).coerceIn(1, 20)
        if (newStart != table.startDate || newMaxWeek != table.maxWeek || newNodes != table.nodes) {
            cur = updateTableConfig(cur, table.id, table.tableName, newStart, newMaxWeek, newNodes)
        }
        val inferredTimes = imported.inferredTimeDetails
        if (!inferredTimes.isNullOrEmpty()) {
            cur = setTimes(cur, tableId, inferredTimes)
        }
        val bases = cur.courses.toMutableList()
        val details = cur.details.toMutableList()
        val names = bases.filter { it.tableId == tableId }.associateBy { it.courseName }.toMutableMap()
        var next = nextCourseId(cur)
        for (edit in imported.edits) {
            val name = edit.courseName.trim()
            val base = names.getOrPut(name) {
                val id = next++
                CourseBase(id = id, tableId = tableId, courseName = name, note = edit.note.trim(),
                    credit = edit.credit, color = DEFAULT_COLORS[(id - 1).coerceAtLeast(0) % DEFAULT_COLORS.size])
                    .also { bases.add(it) }
            }
            details.addAll(WeekMerge.expandEditToDetails(edit.copy(id = base.id, tableId = tableId, color = base.color)))
        }
        cur = cur.copy(courses = bases, details = details)
        return cur
    }

    fun exportActiveTable(data: AppData, tableId: Int): String {
        val table = activeTable(data, tableId)
        val tt = data.timeTables.find { it.id == table.timeTable }
            ?: data.timeTables.firstOrNull()
            ?: TimeTableCompat()
        val times = effectiveTimeDetails(data, table.id)
        val bases = data.courses.filter { it.tableId == table.id }
        val details = data.details.filter { it.tableId == table.id }
        return CampusBackup.exportRows(tt, times, table, bases, details)
    }
}
