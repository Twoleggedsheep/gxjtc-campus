package com.campus.schedule.core

import com.campus.schedule.portal.AisPortalClient
import org.junit.Assert.*
import org.junit.Test
import org.json.JSONArray
import org.json.JSONObject
import java.nio.file.Files
import java.time.ZoneId

class SchoolRegressionTest {
    private val data = CampusStore.createDefaultAppData()
    private val math = CourseEdit(courseName = "高数", weekList = (1..16).toList(), room = "A", note = "保留")
    private val local = CampusStore.addCourse(data, math)
    private val imported = ImportedScheduleCourses(ImportFormat.CSV, listOf(math.copy(room = "B"), math.copy(day = 3, note = "")))

    @Test fun calendarRoundTrip() {
        for (d in 1..7) for (week in 0..30) for (day in 1..7) {
            val start = "2026-09-0" + d
            val date = CampusDate.parse(TimeUtils.dateOfWeekDay(start, week, day))!!
            assertEquals(week, TimeUtils.weekOf(start, date))
            assertEquals(day, date.weekday())
        }
    }

    @Test fun endMinuteExcluded() {
        assertTrue(TimeUtils.isInClass(480,480,525))
        assertFalse(TimeUtils.isInClass(525,480,525))
    }

    @Test fun hugeRangeRejected() {
        assertTrue(WeekMerge.parseWeeksSpec("1-2147483647").isEmpty())
        assertTrue(WeekMerge.parseWeeksSpec("0,2").isEmpty())
    }

    @Test fun preserveLocalEditsAndMergeOnce() {
        val review = ScheduleReview.compare(local, imported, "26-27-1")
        assertEquals(16, review.conflicts)
        val result = review.merge()
        assertEquals("保留", result.courses.single().note)
        assertEquals("A", result.details.first().room)
        assertEquals(2, result.details.size)
        assertEquals(result, ScheduleReview.compare(result, imported, "26-27-1").merge())
    }

    @Test fun noAdjacentSemesterFallback() {
        assertEquals(listOf("26-27-1"), AisPortalClient.pickCandidateSemesters(listOf("25-26-2"),CampusDate(2026,10,1)))
    }

    @Test fun crossTableIdCollision() {
        val combined = local.copy(courses = local.courses + local.courses.single().copy(tableId = 2, courseName = "其他"),
            details = local.details + local.details.single().copy(tableId = 2),
            tables = local.tables + local.tables.single().copy(id = 2), selectedTable = 2)
        assertEquals(2, CampusStore.activeTable(AppData.fromJson(combined.toJson())).id)
        assertEquals("高数", CampusStore.listCourses(combined, 1).single().courseName)
        assertEquals("高数", CampusStore.deleteCourse(combined, 1).courses.single().courseName)
    }

    @Test fun backupAppendRestoreAndBellTimes() {
        val backup = CampusBackup.importRows(CampusStore.exportActiveTable(local,1)).getOrThrow()
        val changed = backup.copy(timeTable = backup.timeTable.copy(id = 8),
            timeDetails = listOf(backup.timeDetails.first().copy(timeTable = 8, startTime = "08:30")))
        val appended = CampusStore.applyBackup(local, changed, false)
        assertEquals(2, appended.courses.map { it.id }.distinct().size)
        assertEquals("08:40", CampusStore.effectiveTimeDetails(appended,1).first().startTime)
        val restored = CampusStore.applyBackup(appended,changed,true)
        assertEquals(1,restored.courses.size)
        assertEquals("08:30", CampusStore.effectiveTimeDetails(restored,1).first().startTime)
    }

    @Test fun invalidDeleteKeepsCourse() {
        assertEquals(local,CampusStore.deleteDetailThisWeek(local,0,17))
        assertEquals(local,CampusStore.updateDetailAndBase(local,0,math.copy(id=99)))
    }

    @Test fun previousVersionSurvivesCorruption() {
        val dir = Files.createTempDirectory("campus-test").toFile()
        val file = dir.resolve("test.json")
        try {
            CampusStore.save(file,local)
            CampusStore.save(file,data)
            file.writeText("{")
            assertEquals(local,CampusStore.loadOrInit(file))
            CampusStore.save(file,data)
            assertEquals(local,CampusStore.readValid(dir.resolve("test.json.previous")))
        } finally { dir.listFiles()?.forEach { it.delete() }; dir.delete() }
    }

    @Test fun accountChangeDropsPrivateCache() {
        val before = CampusExtras(themeId="forest",account="A",dormRoomId="room",unreadNoticeCount=4,lastGradesSyncAt="old")
        assertEquals(before, before.forAccount("A"))
        val after = before.forAccount("B")
        assertEquals("B",after.account)
        assertEquals("",after.dormRoomId)
        assertEquals(0, after.unreadNoticeCount)
        assertEquals("",after.lastGradesSyncAt)
        assertEquals("forest", after.themeId)
        assertEquals(after, CampusExtras.fromJson(after.toJson()))
    }

    @Test fun workflowPagesMustBeComplete() {
        val first = JSONArray().apply { repeat(25) { put(JSONObject().put("id",it)) } }
        assertNull(AisPortalClient.loadWorkflows { first })
        assertNull(AisPortalClient.loadWorkflows { if (it == 0) first else null })
        assertEquals(26,AisPortalClient.loadWorkflows { if (it==0) first else JSONArray().put(JSONObject()) }!!.length())
    }

    @Test fun retainOverOneHundredGrades() {
        val matrix = JSONArray().apply { repeat(123) { i ->
            put(JSONArray().apply { repeat(10) { put(if (it==5) "课程" + i else "90") } })
        } }
        assertEquals(123, AisPortalClient.parseAisGradesMatrix(matrix).size)
    }

    @Test fun icsMultipleDaysWithException() {
        val raw = """
            BEGIN:VCALENDAR
            BEGIN:VEVENT
            SUMMARY:英语
            DTSTART;TZID=Asia/Shanghai:20260907T080000
            DTEND;TZID=Asia/Shanghai:20260907T084500
            RRULE:FREQ=WEEKLY;COUNT=4;BYDAY=MO,WE
            EXDATE;TZID=Asia/Shanghai:20260909T080000
            END:VEVENT
            END:VCALENDAR
        """.trimIndent()
        val result = CampusImporters.importIcs(raw,data.tables.first(),data.timeDetails,ZoneId.of("Asia/Shanghai")).getOrThrow()
        assertEquals(listOf(1,2),result.edits.single { it.day == 1 }.weekList)
        assertEquals(listOf(2),result.edits.single { it.day == 3 }.weekList)
    }

    @Test fun layoutAdaptsToSpaceAndConflict() {
        assertEquals(ScheduleLayout.LIST,DisplayPolicy.layout(320,1f,false))
        assertEquals(ScheduleLayout.GRID,DisplayPolicy.layout(360,1f,false))
        assertEquals(ScheduleLayout.LIST,DisplayPolicy.layout(412,1.5f,false))
        assertEquals(ScheduleLayout.SPLIT,DisplayPolicy.layout(840,1f,false))
        assertEquals(ScheduleLayout.LIST,DisplayPolicy.layout(840,1f,true))
        assertTrue(DisplayPolicy.overlaps(listOf(CourseBean(),CourseBean(startNode = 2))))
        assertFalse(DisplayPolicy.overlaps(listOf(CourseBean(),CourseBean(startNode = 3))))
    }
    @Test fun widgetFallback() {
        assertFalse(DisplayPolicy.widgetGrid(110,110,1f,12,true))
        assertTrue(DisplayPolicy.widgetGrid(320,350,1f,12,true))
        assertFalse(DisplayPolicy.widgetGrid(320,350,1f,12,false))
        assertTrue(DisplayPolicy.widgetGrid(360,600,1f,20,false))
        assertFalse(DisplayPolicy.widgetGrid(360,600,2f,20,false))
    }

    @Test fun tableCreationKeepsFirstSchedule() {
        val next = CampusStore.newTable(local)
        val id = CampusStore.activeTable(next).id
        assertNotEquals(1,id)
        assertTrue(CampusStore.listCourses(next,id).isEmpty())
        assertEquals("高数",CampusStore.listCourses(next,1).single().courseName)
        assertNotEquals(next.tables.first().timeTable,next.tables.last().timeTable)
        assertEquals(id,CampusStore.activeTable(AppData.fromJson(next.toJson())).id)
    }

    @Test fun oddWeeksWithEvenEndRemainValid() {
        val odd = local.copy(details = listOf(local.details.single().copy(type = 1, endWeek = 16)))
        val after = CampusStore.deleteDetailThisWeek(odd,0,15)
        assertEquals(13,after.details.single().endWeek)
        assertEquals(1,after.details.single().type)
    }

    @Test fun editTwentyPeriodsAndRejectOverlap() {
        val lines = (1..20).joinToString("\n") { it.toString() + ":00-" + it + ":45" }
        val bells = CampusStore.parseTimes(lines,20,1)
        assertEquals("13:00", bells[12].startTime)
        assertEquals("20:45", bells.last().endTime)
        assertTrue(runCatching { CampusStore.parseTimes("08:00-08:45\n08:30-09:00",2,1) }.isFailure)
    }

    @Test fun editSharedBellDoesNotChangeOtherTable() {
        val shared = local.copy(tables = local.tables + local.tables.single().copy(id = 2))
        val edited = CampusStore.setTimes(shared,2,listOf(TimeDetail(startTime = "07:30")))
        assertEquals("08:40",CampusStore.effectiveTimeDetails(edited,1).first().startTime)
        assertEquals("07:30",CampusStore.effectiveTimeDetails(edited,2).first().startTime)
    }

    private val expectedSchool = listOf(
        "08:40-09:20", "09:30-10:10", "10:30-11:10", "11:20-12:00",
        "14:30-15:10", "15:20-16:00", "16:10-16:50", "17:00-17:40",
        "18:20-19:00", "19:10-19:50", "20:00-20:40", "20:50-21:30"
    )

    @Test fun schoolTimesOnFreshAndNewTable() {
        val both = CampusStore.newTable(data)
        both.tables.forEach { table ->
            val times = CampusStore.effectiveTimeDetails(both, table.id)
            assertEquals(expectedSchool, times.map { it.startTime + "-" + it.endTime })
            assertEquals("08:40" to "10:10", CampusStore.courseTimeRange(CourseBean(step = 2), times))
            val backup = CampusBackup.importRows(CampusStore.exportActiveTable(both,table.id)).getOrThrow()
            assertEquals(40, backup.timeTable.courseLen)
            assertEquals(times, backup.timeDetails)
        }
    }

    private fun oldBells(): AppData {
        val times = CampusStore.parseTimes(listOf(
            "08:00-08:45","08:55-09:40","10:00-10:45","10:55-11:40",
            "14:00-14:45","14:55-15:40","16:00-16:45","16:55-17:40",
            "18:30-19:15","19:25-20:10","20:20-21:05","21:15-22:00"
        ).joinToString("\n"),12,1)
        return local.copy(timeTables = listOf(TimeTableCompat(courseLen=45)), timeDetails = times)
    }

    @Test fun migrateOnlyExactLegacyDefaults() {
        val old = oldBells()
        val second = CampusStore.newTable(old)
        val custom = CampusStore.setTimes(second,2,old.timeDetails.map {
            if (it.node == 1) it.copy(startTime = "07:55") else it
        }).let { x -> x.copy(timeTables = x.timeTables.map { it.copy(courseLen = 45) }) }
        val file = Files.createTempFile("campus-bells", ".json").toFile()
        try {
            file.writeText(custom.toJson().apply { remove("bellRevision") }.toString())
            val result = CampusStore.loadOrInit(file)
            assertEquals(expectedSchool,CampusStore.effectiveTimeDetails(result,1).map { it.startTime+"-"+it.endTime })
            assertEquals(CampusStore.effectiveTimeDetails(custom,2),CampusStore.effectiveTimeDetails(result,2))
            assertEquals(custom.courses,result.courses)
            assertEquals(custom.details,result.details)
            assertEquals(custom.selectedTable,result.selectedTable)
            assertEquals(40,result.timeTables.first().courseLen)
        } finally { file.delete() }
    }

    @Test fun intentionalEightOClockScheduleSurvivesReload() {
        val old = oldBells()
        val file = Files.createTempFile("campus-manual", ".json").toFile()
        try {
            file.writeText(old.toJson().toString())
            assertEquals(old,CampusStore.readValid(file))
        } finally { file.delete() }
    }

    @Test fun semesterMatchesWeekFifteenScreenshot() {
        val known = SchoolCalendar.suggest(imported,"26-27-1")
        assertEquals("2026-08-31", known.suggestedStartDate)
        assertEquals("2026-12-07",TimeUtils.dateOfWeekDay(known.suggestedStartDate!!,15,1))
        assertEquals(17,TimeUtils.weekOf(known.suggestedStartDate!!,CampusDate(2026,12,23)))
    }

    @Test fun datedWeeksAreIndependentOfFirstCourse() {
        val week = SchoolCalendar.suggest(imported, page="第15周（2026年12月7日 - 12月13日）")
        assertEquals("2026-08-31",week.suggestedStartDate)
        val explicit = SchoolCalendar.suggest(imported,"26-27-1",page="开学日期：2026-09-09")
        assertEquals("2026-09-07",explicit.suggestedStartDate)
        val current = SchoolCalendar.suggest(imported,"26-27-1",page="当前教学周：第17周",today=java.time.LocalDate.of(2026,12,23))
        assertEquals("2026-08-31",current.suggestedStartDate)
    }

    @Test fun calendarRejectsAmbiguousDatesAndDifferentTerms() {
        assertNull(SchoolCalendar.suggest(imported,"26-27-2",page="第1周-第16周 高数").suggestedStartDate)
        assertNull(SchoolCalendar.suggest(imported,"26-27-2",page="开学日期：2026-08-31").suggestedStartDate)
        assertNull(SchoolCalendar.suggest(imported,"26-27-2",page="开学日期：2027-02-22 开学日期：2027-03-01").suggestedStartDate)
        assertEquals("2027-02-22",SchoolCalendar.suggest(imported,"26-27-2",metadata=JSONObject().put("semester_start_date","2027-02-24")).suggestedStartDate)
    }

    @Test fun identicalCoursesCanSyncOnlyDate() {
        val origin = CampusStore.updateTableConfig(local,1,"我的课表","2026-09-07",20,12)
        val same = imported.copy(edits = listOf(math))
        val dated = SchoolCalendar.suggest(same,"26-27-1")
        val diff = ScheduleReview.compare(origin,dated,"26-27-1")
        assertTrue(diff.additions.isEmpty() && diff.dateChanged)
        assertNotEquals(ScheduleReview.compare(origin,same,"26-27-1").signature,diff.signature)
        val merged = diff.merge(dated.suggestedStartDate)
        assertEquals(origin.details,merged.details)
        assertEquals(origin.courses,merged.courses)
        assertEquals(origin.timeDetails,merged.timeDetails)
        assertEquals("2026-08-31",CampusStore.activeTable(merged).startDate)
        assertFalse(ScheduleReview.compare(merged,dated,"26-27-1").dateChanged)
    }
}
