package com.campus.schedule.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CampusCoreTest {

    @Test
    fun weekdayMatchesCalendar() {
        assertEquals(5, CampusDate.fromYmd(2026, 12, 18)!!.weekday())
        assertEquals(3, CampusDate.fromYmd(2026, 9, 2)!!.weekday())
        assertEquals(4, CampusDate.fromYmd(1970, 1, 1)!!.weekday())
    }

    @Test
    fun weekStartsOnMonday() {
        val start = CampusDate.fromYmd(2026, 9, 2)!!
        assertEquals(1, TimeUtils.weekOfLocal(start, CampusDate.fromYmd(2026, 9, 2)!!))
        assertEquals(2, TimeUtils.weekOfLocal(start, CampusDate.fromYmd(2026, 9, 7)!!))
        assertEquals(3, TimeUtils.weekOfLocal(start, CampusDate.fromYmd(2026, 9, 14)!!))
        assertEquals(1, TimeUtils.weekOfLocal(start, CampusDate.fromYmd(2026, 9, 1)!!))
        assertEquals(3, TimeUtils.weekOfLocal(start, CampusDate.fromYmd(2026, 9, 16)!!))
        assertEquals(16, TimeUtils.weekOfLocal(start, CampusDate.fromYmd(2026, 12, 18)!!))
    }

    @Test
    fun dateOfWeekDayRoundtrip() {
        assertEquals("2026-09-02", TimeUtils.dateOfWeekDay("2026-9-2", 1, 3))
        assertEquals("2026-08-31", TimeUtils.dateOfWeekDay("2026-9-2", 1, 1))
        assertEquals("2026-09-07", TimeUtils.dateOfWeekDay("2026-9-2", 2, 1))
        assertEquals("2026-12-18", TimeUtils.dateOfWeekDay("2026-9-2", 16, 5))
    }

    @Test
    fun mergeWeeksRules() {
        assertEquals(listOf(WeekSegment(1, 4, 0)), WeekMerge.mergeWeeks(listOf(1, 2, 3, 4)))
        assertEquals(listOf(WeekSegment(1, 5, 1)), WeekMerge.mergeWeeks(listOf(1, 3, 5)))
        assertEquals(listOf(WeekSegment(2, 6, 2)), WeekMerge.mergeWeeks(listOf(2, 4, 6)))
        assertEquals(
            listOf(WeekSegment(1, 2, 0), WeekSegment(4, 6, 2), WeekSegment(9, 9, 0)),
            WeekMerge.mergeWeeks(listOf(1, 2, 4, 6, 9)),
        )
    }

    @Test
    fun deleteDetailThisWeekSplitsCorrectly() {
        var data = CampusStore.createDefaultAppData()
        data = CampusStore.addCourse(
            data,
            CourseEdit(
                courseName = "高等数学",
                day = 1,
                startNode = 1,
                endNode = 2,
                weekList = (1..16).toList(),
                tableId = 1,
            ),
        )
        // 删除中间周 -> 拆为 1-4 和 6-16
        data = CampusStore.deleteDetailThisWeek(data, 0, 5)
        assertEquals(2, data.details.size)
        assertEquals(1 to 4, data.details[0].startWeek to data.details[0].endWeek)
        assertEquals(6 to 16, data.details[1].startWeek to data.details[1].endWeek)
    }

    @Test
    fun backupRoundtripCompatibleWithWakeUp() {
        val tt = TimeTableCompat(id = 1, name = "默认")
        val td = listOf(TimeDetail(node = 1, startTime = "08:00", endTime = "08:45", timeTable = 1))
        val table = TableCompat(id = 1, tableName = "我的课表", timeTable = 1)
        val bases = listOf(CourseBase(id = 1, courseName = "高数", color = "#FF0000", tableId = 1, credit = 4f))
        val details = listOf(
            CourseDetail(id = 1, day = 1, room = "A101", teacher = "张三", startNode = 1, step = 2, startWeek = 1, endWeek = 16, type = 0, tableId = 1, label = 4)
        )
        val exported = CampusBackup.exportRows(tt, td, table, bases, details)
        val lines = exported.lines()
        assertEquals(5, lines.size)
        assertTrue(lines[2].contains("\"timeTable\":0"))

        val imported = CampusBackup.importRows(exported).getOrThrow()
        assertEquals(tt, imported.timeTable)
        assertEquals(td, imported.timeDetails)
        assertEquals(0, imported.table.timeTable)
        assertEquals(bases, imported.bases)
        assertEquals(4, imported.details[0].label)
    }

    @Test
    fun missingLabelDefaultsToFour() {
        val raw = """
            {"id":1,"name":"默认","sameLen":true,"courseLen":45,"sameBreakLen":false,"theBreakLen":10}
            [{"node":1,"startTime":"08:00","endTime":"08:45","timeTable":1}]
            {"id":1,"tableName":"测试","startDate":"2026-9-2","maxWeek":20,"nodes":12,"timeTable":0}
            [{"id":1,"courseName":"线代","color":"#2563EB","tableId":1,"note":"","credit":3.0}]
            [{"id":1,"day":2,"room":"B201","teacher":"李四","startNode":3,"step":2,"startWeek":1,"endWeek":8,"type":0,"tableId":1}]
        """.trimIndent()
        val imported = CampusBackup.importRows(raw).getOrThrow()
        assertEquals(4, imported.details.first().label)
    }
}
