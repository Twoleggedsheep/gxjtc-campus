package com.campus.schedule.core

import org.json.JSONArray
import org.json.JSONObject

data class ImportedBackup(
    val timeTable: TimeTableCompat,
    val timeDetails: List<TimeDetail>,
    val table: TableCompat,
    val bases: List<CourseBase>,
    val details: List<CourseDetail>,
)

/** 完整兼容 WakeUp 6.4.0 的 5 行 JSON 课表备份导入导出。 */
object CampusBackup {

    fun exportRows(
        timeTable: TimeTableCompat,
        timeDetails: List<TimeDetail>,
        table: TableCompat,
        bases: List<CourseBase>,
        details: List<CourseDetail>,
    ): String {
        val compatTable = table.copy(timeTable = 0) // 原版 getTableCompat 固定写 0
        val line1 = timeTable.toJson().toString()
        val line2 = JSONArray().apply { timeDetails.forEach { put(it.toJson()) } }.toString()
        val line3 = compatTable.toJson().toString()
        val line4 = JSONArray().apply { bases.forEach { put(it.toJson()) } }.toString()
        val line5 = JSONArray().apply { details.forEach { put(it.toJson()) } }.toString()
        return listOf(line1, line2, line3, line4, line5).joinToString("\n")
    }

    fun importRows(text: String): Result<ImportedBackup> = runCatching {
        val lines = text.lines().filter { it.trim().isNotEmpty() }
        require(lines.size >= 5) { "备份行数不足：需要 5 行，实际 ${lines.size} 行" }
        val timeTable = TimeTableCompat.fromJson(JSONObject(lines[0]))
        val timeDetails = JSONArray(lines[1]).toList(TimeDetail::fromJson)
        val table = TableCompat.fromJson(JSONObject(lines[2]))
        val bases = JSONArray(lines[3]).toList(CourseBase::fromJson)
        val details = JSONArray(lines[4]).toList(CourseDetail::fromJson)
        require(table.maxWeek in 1..30 && table.nodes in 1..20 && CampusDate.parse(table.startDate) != null) { "备份学期设置无效" }
        val ids = bases.map { it.id }.toSet()
        require(details.size <= 12000 && ids.size == bases.size && details.all {
            it.id in ids && it.day in 1..7 && it.startNode in 1..table.nodes &&
            it.step in 1..(table.nodes - it.startNode + 1) && it.startWeek in 1..table.maxWeek &&
            it.endWeek in it.startWeek..table.maxWeek && it.type in 0..2
        }) { "备份课程或周次不完整，取消导入" }
        ImportedBackup(timeTable, timeDetails, table, bases, details)
    }
}
