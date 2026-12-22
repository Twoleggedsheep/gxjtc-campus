package com.campus.schedule.core

import org.json.JSONArray
import org.json.JSONObject

const val DEFAULT_LABEL = 4

data class CourseBase(
    val id: Int = 0,
    val courseName: String = "",
    val color: String = "#2563EB",
    val tableId: Int = 1,
    val note: String = "",
    val credit: Float = 0f,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("courseName", courseName)
        put("color", color)
        put("tableId", tableId)
        put("note", note)
        put("credit", credit.toDouble())
    }

    companion object {
        fun fromJson(obj: JSONObject): CourseBase = CourseBase(
            id = obj.optInt("id", 0),
            courseName = obj.optString("courseName", ""),
            color = obj.optString("color", "#2563EB"),
            tableId = obj.optInt("tableId", 1),
            note = obj.optString("note", ""),
            credit = obj.optDouble("credit", 0.0).toFloat(),
        )
    }
}

data class CourseDetail(
    val id: Int = 0,
    val day: Int = 1,
    val room: String = "",
    val teacher: String = "",
    val startNode: Int = 1,
    val step: Int = 2,
    val startWeek: Int = 1,
    val endWeek: Int = 16,
    /** 0=全周 1=单周 2=双周 */
    val type: Int = 0,
    val tableId: Int = 1,
    val level: Int = 0,
    val ownTime: Boolean = false,
    val startTime: String = "",
    val endTime: String = "",
    val courseNote: String = "",
    val weekNotes: Map<String, String> = emptyMap(),
    val source: Int = 0,
    val label: Int = DEFAULT_LABEL,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("day", day)
        put("room", room)
        put("teacher", teacher)
        put("startNode", startNode)
        put("step", step)
        put("startWeek", startWeek)
        put("endWeek", endWeek)
        put("type", type)
        put("tableId", tableId)
        put("level", level)
        put("ownTime", ownTime)
        put("startTime", startTime)
        put("endTime", endTime)
        put("courseNote", courseNote)
        put("weekNotes", JSONObject().apply {
            weekNotes.forEach { (k, v) -> put(k, v) }
        })
        put("source", source)
        put("label", label)
    }

    companion object {
        fun fromJson(obj: JSONObject): CourseDetail {
            val wn = mutableMapOf<String, String>()
            val wnObj = obj.optJSONObject("weekNotes")
            if (wnObj != null) {
                val keys = wnObj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    wn[k] = wnObj.optString(k, "")
                }
            }
            val labelVal = if (!obj.has("label") || obj.isNull("label")) {
                DEFAULT_LABEL
            } else {
                obj.optInt("label", DEFAULT_LABEL)
            }
            return CourseDetail(
                id = obj.optInt("id", 0),
                day = obj.optInt("day", 1),
                room = obj.optString("room", ""),
                teacher = obj.optString("teacher", ""),
                startNode = obj.optInt("startNode", 1),
                step = obj.optInt("step", 1),
                startWeek = obj.optInt("startWeek", 1),
                endWeek = obj.optInt("endWeek", 1),
                type = obj.optInt("type", 0),
                tableId = obj.optInt("tableId", 1),
                level = obj.optInt("level", 0),
                ownTime = obj.optBoolean("ownTime", false),
                startTime = obj.optString("startTime", ""),
                endTime = obj.optString("endTime", ""),
                courseNote = obj.optString("courseNote", ""),
                weekNotes = wn,
                source = obj.optInt("source", 0),
                label = labelVal,
            )
        }
    }
}

data class CourseEdit(
    val id: Int = 0,
    val day: Int = 1,
    val room: String = "",
    val teacher: String = "",
    val startNode: Int = 1,
    val endNode: Int = 2,
    val startWeek: Int = 1,
    val endWeek: Int = 16,
    val weekList: List<Int> = emptyList(),
    val type: Int = 0,
    val tableId: Int = 1,
    val level: Int = 0,
    val ownTime: Boolean = false,
    val startTime: String = "",
    val endTime: String = "",
    val courseNote: String = "",
    val courseName: String = "",
    val color: String = "#2563EB",
    val note: String = "",
    val credit: Float = 0f,
    val weekNotes: Map<String, String> = emptyMap(),
    val source: Int = 0,
    val label: Int = DEFAULT_LABEL,
)

object SchoolBells {
    const val MINUTES = 40
    val periods = listOf(
        "08:40" to "09:20", "09:30" to "10:10", "10:30" to "11:10", "11:20" to "12:00",
        "14:30" to "15:10", "15:20" to "16:00", "16:10" to "16:50", "17:00" to "17:40",
        "18:20" to "19:00", "19:10" to "19:50", "20:00" to "20:40", "20:50" to "21:30",
    )
    fun start(node: Int) = periods.getOrNull(node - 1)?.first ?: "--:--"
    fun end(node: Int) = periods.getOrNull(node - 1)?.second ?: "--:--"
}

data class TimeDetail(
    val node: Int = 1,
    val startTime: String = SchoolBells.start(node),
    val endTime: String = SchoolBells.end(node),
    val timeTable: Int = 1,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("node", node)
        put("startTime", startTime)
        put("endTime", endTime)
        put("timeTable", timeTable)
    }

    companion object {
        fun fromJson(obj: JSONObject): TimeDetail = TimeDetail(
            node = obj.optInt("node", 1),
            startTime = obj.optString("startTime", SchoolBells.start(obj.optInt("node", 1))),
            endTime = obj.optString("endTime", SchoolBells.end(obj.optInt("node", 1))),
            timeTable = obj.optInt("timeTable", 1),
        )
    }
}

data class TimeTableCompat(
    val id: Int = 1,
    val name: String = "默认作息",
    val sameLen: Boolean = true,
    val courseLen: Int = SchoolBells.MINUTES,
    val sameBreakLen: Boolean = false,
    val theBreakLen: Int = 10,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("sameLen", sameLen)
        put("courseLen", courseLen)
        put("sameBreakLen", sameBreakLen)
        put("theBreakLen", theBreakLen)
    }

    companion object {
        fun fromJson(obj: JSONObject): TimeTableCompat = TimeTableCompat(
            id = obj.optInt("id", 1),
            name = obj.optString("name", "默认作息"),
            sameLen = obj.optBoolean("sameLen", true),
            courseLen = obj.optInt("courseLen", SchoolBells.MINUTES),
            sameBreakLen = obj.optBoolean("sameBreakLen", false),
            theBreakLen = obj.optInt("theBreakLen", 10),
        )
    }
}

data class TableCompat(
    val id: Int = 1,
    val tableName: String = "我的课表",
    val school: String = "",
    val startDate: String = "2026-9-2",
    val maxWeek: Int = 20,
    val nodes: Int = 12,
    val showTime: Boolean = true,
    val showSat: Boolean = true,
    val showSun: Boolean = true,
    val showOtherWeekCourse: Boolean = true,
    val sundayFirst: Boolean = false,
    val background: String = "",
    val tid: String = "",
    val type: Int = 0,
    val timeTable: Int = 1,
    val itemHeight: Int = 100,
    val itemAlpha: Int = 200,
    val itemTextSize: Int = 16,
    val textColor: Int = 0,
    val courseTextColor: Int = -1,
    val strokeColor: Int = -3355444,
    val widgetItemHeight: Int = 100,
    val widgetItemAlpha: Int = 200,
    val widgetItemTextSize: Int = 16,
    val widgetTextColor: Int = 0,
    val widgetCourseTextColor: Int = -1,
    val widgetStrokeColor: Int = -3355444,
    val updateTime: Long = 0L,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("tableName", tableName)
        put("school", school)
        put("startDate", startDate)
        put("maxWeek", maxWeek)
        put("nodes", nodes)
        put("showTime", showTime)
        put("showSat", showSat)
        put("showSun", showSun)
        put("showOtherWeekCourse", showOtherWeekCourse)
        put("sundayFirst", sundayFirst)
        put("background", background)
        put("tid", tid)
        put("type", type)
        put("timeTable", timeTable)
        put("itemHeight", itemHeight)
        put("itemAlpha", itemAlpha)
        put("itemTextSize", itemTextSize)
        put("textColor", textColor)
        put("courseTextColor", courseTextColor)
        put("strokeColor", strokeColor)
        put("widgetItemHeight", widgetItemHeight)
        put("widgetItemAlpha", widgetItemAlpha)
        put("widgetItemTextSize", widgetItemTextSize)
        put("widgetTextColor", widgetTextColor)
        put("widgetCourseTextColor", widgetCourseTextColor)
        put("widgetStrokeColor", widgetStrokeColor)
        put("updateTime", updateTime)
    }

    companion object {
        fun fromJson(obj: JSONObject): TableCompat = TableCompat(
            id = obj.optInt("id", 0),
            tableName = obj.optString("tableName", "未命名"),
            school = obj.optString("school", ""),
            startDate = obj.optString("startDate", "2026-9-2"),
            maxWeek = obj.optInt("maxWeek", 20),
            nodes = obj.optInt("nodes", 12),
            showTime = obj.optBoolean("showTime", true),
            showSat = obj.optBoolean("showSat", true),
            showSun = obj.optBoolean("showSun", true),
            showOtherWeekCourse = obj.optBoolean("showOtherWeekCourse", true),
            sundayFirst = obj.optBoolean("sundayFirst", false),
            background = obj.optString("background", ""),
            tid = obj.optString("tid", ""),
            type = obj.optInt("type", 0),
            timeTable = obj.optInt("timeTable", 0),
            itemHeight = obj.optInt("itemHeight", 100),
            itemAlpha = obj.optInt("itemAlpha", 200),
            itemTextSize = obj.optInt("itemTextSize", 16),
            textColor = obj.optInt("textColor", 0),
            courseTextColor = obj.optInt("courseTextColor", -1),
            strokeColor = obj.optInt("strokeColor", -3355444),
            widgetItemHeight = obj.optInt("widgetItemHeight", 100),
            widgetItemAlpha = obj.optInt("widgetItemAlpha", 200),
            widgetItemTextSize = obj.optInt("widgetItemTextSize", 16),
            widgetTextColor = obj.optInt("widgetTextColor", 0),
            widgetCourseTextColor = obj.optInt("widgetCourseTextColor", -1),
            widgetStrokeColor = obj.optInt("widgetStrokeColor", -3355444),
            updateTime = obj.optLong("updateTime", 0L),
        )
    }
}

data class CourseBean(
    val detailIndex: Int = -1,
    val id: Int = 0,
    val color: String = "#2563EB",
    val courseName: String = "",
    val courseNote: String = "",
    val credit: Float = 0f,
    val day: Int = 1,
    val endTime: String = "",
    val endWeek: Int = 16,
    val label: Int = DEFAULT_LABEL,
    val level: Int = 0,
    val note: String = "",
    val ownTime: Boolean = false,
    val room: String = "",
    val source: Int = 0,
    val startNode: Int = 1,
    val startTime: String = "",
    val startWeek: Int = 1,
    val step: Int = 2,
    val tableId: Int = 1,
    val teacher: String = "",
    val type: Int = 0,
    val weekNotes: Map<String, String> = emptyMap(),
) {
    fun inWeek(week: Int): Boolean {
        if (startWeek > week || endWeek < week) return false
        return when (type) {
            1 -> week % 2 == 1 || (week == startWeek && week == endWeek)
            2 -> week % 2 == 0 || (week == startWeek && week == endWeek)
            else -> true
        }
    }
}

fun mergeCourse(base: CourseBase, detail: CourseDetail, detailIndex: Int = -1): CourseBean =
    CourseBean(
        detailIndex = detailIndex,
        id = detail.id,
        color = base.color,
        courseName = base.courseName,
        courseNote = detail.courseNote,
        credit = base.credit,
        day = detail.day,
        endTime = detail.endTime,
        endWeek = detail.endWeek,
        label = detail.label,
        level = detail.level,
        note = base.note,
        ownTime = detail.ownTime,
        room = detail.room,
        source = detail.source,
        startNode = detail.startNode,
        startTime = detail.startTime,
        startWeek = detail.startWeek,
        step = detail.step,
        tableId = detail.tableId,
        teacher = detail.teacher,
        type = detail.type,
        weekNotes = detail.weekNotes,
    )

data class AppData(
    val courses: List<CourseBase> = emptyList(),
    val details: List<CourseDetail> = emptyList(),
    val timeTables: List<TimeTableCompat> = emptyList(),
    val timeDetails: List<TimeDetail> = emptyList(),
    val tables: List<TableCompat> = emptyList(),
    val selectedTable: Int? = null,
    val semesters: List<SemesterLink> = emptyList(),
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("courses", JSONArray().apply { courses.forEach { put(it.toJson()) } })
        put("details", JSONArray().apply { details.forEach { put(it.toJson()) } })
        put("time_tables", JSONArray().apply { timeTables.forEach { put(it.toJson()) } })
        put("time_details", JSONArray().apply { timeDetails.forEach { put(it.toJson()) } })
        put("bellRevision", 1)
        put("semesters", JSONArray().apply { semesters.forEach { put(it.json()) } })
        put("selectedTable", selectedTable)
        put("tables", JSONArray().apply { tables.forEach { put(it.toJson()) } })
    }

    companion object {
        fun fromJson(obj: JSONObject): AppData {
            val courses = obj.optJSONArray("courses").toList(CourseBase::fromJson)
            val details = obj.optJSONArray("details").toList(CourseDetail::fromJson)
            val timeTables = (obj.optJSONArray("time_tables") ?: obj.optJSONArray("timeTables"))
                .toList(TimeTableCompat::fromJson)
            val timeDetails = (obj.optJSONArray("time_details") ?: obj.optJSONArray("timeDetails"))
                .toList(TimeDetail::fromJson)
            val tables = obj.optJSONArray("tables").toList(TableCompat::fromJson)
            val links = obj.optJSONArray("semesters").toList(SemesterLink::parse)
                .filter { link -> tables.any { it.id == link.tableId } }.distinctBy { it.tableId }
            return AppData(courses, details, timeTables, timeDetails, tables,
                if (obj.has("selectedTable")) obj.getInt("selectedTable") else null, links)
        }
    }
}

internal fun <T> JSONArray?.toList(mapper: (JSONObject) -> T): List<T> {
    if (this == null) return emptyList()
    return List(length()) { i -> mapper(getJSONObject(i)) }
}
