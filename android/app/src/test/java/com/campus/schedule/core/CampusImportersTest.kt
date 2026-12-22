package com.campus.schedule.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.Charset
import java.time.ZoneId

class CampusImportersTest {

    @Test
    fun detectsWakeUpShareCodeText() {
        val shareMsg = "这是来自「WakeUp课程表」的课表分享，30分钟内有效哦~分享口令为「5e4ea849bc264236b97288913a57557f」"
        assertTrue(CampusImporters.isWakeUpShareCodeText(shareMsg))
        assertTrue(CampusImporters.isWakeUpShareCodeText("5e4ea849bc264236b97288913a57557f"))
    }

    @Test
    fun importsWakeUpCsvAndGbkEncoding() {
        val csv = """
            课程名称,星期,开始节数,结束节数,老师,地点,周数
            高等数学,1,1,2,张三,A101,1-16
            线性代数,周三,3,4,李四,B202,"1-7单,9"
            大学英语,5,5,6,王五,C303,2-8双
        """.trimIndent()
        val gbkBytes = csv.toByteArray(Charset.forName("GBK"))
        val decoded = CampusImporters.decodeSmartText(gbkBytes)
        val imported = CampusImporters.importCsv(decoded, tableId = 1).getOrThrow()

        assertEquals(ImportFormat.CSV, imported.format)
        assertEquals(3, imported.edits.size)
        assertEquals("高等数学", imported.edits[0].courseName)
        assertEquals(1, imported.edits[0].day)
        assertEquals((1..16).toList(), imported.edits[0].weekList)
        assertEquals(3, imported.edits[1].day)
        assertEquals(listOf(1, 3, 5, 7, 9), imported.edits[1].weekList)
        assertEquals(listOf(2, 4, 6, 8), imported.edits[2].weekList)
    }

    @Test
    fun importsRealSchoolWakeUpIcsWithExactTimesAndUntil() {
        val ics = """
            BEGIN:VCALENDAR
            VERSION:2.0
            PRODID:-//YZune//WakeUpSchedule//EN
            BEGIN:VEVENT
            SUMMARY:体育与职业体能（基础初阶）
            DTSTART;TZID=/Asia/Shanghai:20260907T161000
            DTEND;TZID=/Asia/Shanghai:20260907T174000
            RRULE:FREQ=WEEKLY;UNTIL=20261213T160000Z;INTERVAL=1
            LOCATION: 袁柠\;
            DESCRIPTION:第7 - 8节\n\n袁柠\;
            BEGIN:VALARM
            ACTION:DISPLAY
            TRIGGER;RELATED=START:-PT20M
            DESCRIPTION:体育与职业体能（基础初阶）@\n
            END:VALARM
            END:VEVENT
            BEGIN:VEVENT
            SUMMARY:计算机网络基础
            DTSTART;TZID=/Asia/Shanghai:20260907T093000
            DTEND;TZID=/Asia/Shanghai:20260907T120000
            RRULE:FREQ=WEEKLY;UNTIL=20261213T160000Z;INTERVAL=1
            LOCATION:KA509 宫文浩\;
            DESCRIPTION:第2 - 4节\nKA509\n宫文浩\;
            END:VEVENT
            BEGIN:VEVENT
            SUMMARY:毛泽东思想和中国特色社会主义理论体系概论
            DTSTART;TZID=/Asia/Shanghai:20260910T084000
            DTEND;TZID=/Asia/Shanghai:20260910T101000
            RRULE:FREQ=WEEKLY;UNTIL=20261104T160000Z;INTERVAL=1
            LOCATION:KA403 卢晓薇
            DESCRIPTION:第1 - 2节\nKA403\n卢晓薇
            END:VEVENT
            BEGIN:VEVENT
            SUMMARY:程序设计基础
            DTSTART;TZID=/Asia/Shanghai:20260908T143000
            DTEND;TZID=/Asia/Shanghai:20260908T165000
            RRULE:FREQ=WEEKLY;UNTIL=20261214T160000Z;INTERVAL=1
            LOCATION:KA219机房 宫文浩\;
            DESCRIPTION:第5 - 7节\nKA219机房\n宫文浩\;
            END:VEVENT
            BEGIN:VEVENT
            SUMMARY:大学生安全教育
            DTSTART;TZID=/Asia/Shanghai:20261010T093000
            DTEND;TZID=/Asia/Shanghai:20261010T151000
            RRULE:FREQ=WEEKLY;UNTIL=20261016T160000Z;INTERVAL=1
            LOCATION:KA106 黄燕
            DESCRIPTION:第2 - 5节\nKA106\n黄燕
            END:VEVENT
            END:VCALENDAR
        """.trimIndent()

        var data = CampusStore.createDefaultAppData()
        val table = data.tables.first().copy(startDate = "2026-9-2") // 模拟旧默认非周一开学日
        val times = CampusStore.effectiveTimeDetails(data, table.id)
        val imported = CampusImporters.importIcs(
            rawText = ics,
            table = table,
            timeDetails = times,
            zoneId = ZoneId.of("Asia/Shanghai"),
            alignStartDateToEarliestWeek = true,
        ).getOrThrow()

        // 1. 开学日自动对齐到最早周的周一 2026-9-7
        assertEquals("2026-9-7", imported.suggestedStartDate)

        // 2. 自动反推出学校真实作息时间
        data = CampusStore.applyImportedCourses(data, table.id, imported, replaceExisting = true)
        val updatedTimes = CampusStore.effectiveTimeDetails(data, table.id)
        val byNode = updatedTimes.associateBy { it.node }
        assertEquals("08:40" to "09:20", byNode[1]!!.startTime to byNode[1]!!.endTime)
        assertEquals("09:30" to "10:10", byNode[2]!!.startTime to byNode[2]!!.endTime)
        assertEquals("14:30" to "15:10", byNode[5]!!.startTime to byNode[5]!!.endTime)
        assertEquals("16:10" to "16:50", byNode[7]!!.startTime to byNode[7]!!.endTime)
        assertEquals("17:00" to "17:40", byNode[8]!!.startTime to byNode[8]!!.endTime)

        // 3. 体育课：空教室不应把老师挤到教室里，且 UNTIL=20261213T160000Z(次日00:00) 应为 1-14 周而非 1-15 周
        val pe = imported.edits.first { it.courseName.startsWith("体育") }
        assertEquals("", pe.room)
        assertEquals("袁柠", pe.teacher)
        assertEquals((1..14).toList(), pe.weekList)

        // 4. 大学生安全教育：单周（第5周，不会多算第6周）
        val safety = imported.edits.first { it.courseName == "大学生安全教育" }
        assertEquals(listOf(5), safety.weekList)

        // 5. 展示时间完全对齐 ICS 原始时间
        val allCourses = CampusStore.listCourses(data, table.id)
        val peCourse = allCourses.first { it.courseName.startsWith("体育") }
        assertEquals("16:10" to "17:40", CampusStore.courseTimeRange(peCourse, updatedTimes))
        val netCourse = allCourses.first { it.courseName == "计算机网络基础" }
        assertEquals("09:30" to "12:00", CampusStore.courseTimeRange(netCourse, updatedTimes))
    }

    @Test
    fun importsExpandedIcsEventsAndMergesOddWeeks() {
        val ics = """
            BEGIN:VCALENDAR
            VERSION:2.0
            BEGIN:VEVENT
            SUMMARY:物理实验
            DTSTART:20260909T140000
            DTEND:20260909T154000
            LOCATION:实验楼302
            END:VEVENT
            BEGIN:VEVENT
            SUMMARY:物理实验
            DTSTART:20260923T140000
            DTEND:20260923T154000
            LOCATION:实验楼302
            END:VEVENT
            BEGIN:VEVENT
            SUMMARY:物理实验
            DTSTART:20261007T140000
            DTEND:20261007T154000
            LOCATION:实验楼302
            END:VEVENT
            END:VCALENDAR
        """.trimIndent()

        val data = CampusStore.createDefaultAppData()
        val table = data.tables.first() // startDate = 2026-9-7 (周一)
        val times = CampusStore.effectiveTimeDetails(data, table.id)
        val imported = CampusImporters.importIcs(ics, table, times, ZoneId.of("Asia/Shanghai")).getOrThrow()

        assertEquals(1, imported.edits.size)
        val edit = imported.edits.first()
        assertEquals("物理实验", edit.courseName)
        assertEquals(3, edit.day) // 周三
        assertEquals(5, edit.startNode) // 14:00 对应第5节
        assertEquals(6, edit.endNode)   // 15:40 对应第6节
        assertEquals(listOf(1, 3, 5), edit.weekList)
        val details = WeekMerge.expandEditToDetails(edit)
        assertEquals(1, details.size)
        assertEquals(1, details[0].type) // 合并成 1-5 单周！
    }
}
