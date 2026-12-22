package com.campus.schedule.core

import com.campus.schedule.portal.AisPortalClient
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class SemesterSwitchTest {
    private val account = "student-A"
    private val edit = CourseEdit(courseName = "旧课", weekList = (1..16).toList(), note = "自己的笔记")
    private val base = CampusStore.createDefaultAppData()
    private val fall = CampusStore.addCourse(base.copy(tables = listOf(base.tables.single().copy(
        startDate = "2026-08-31", showSat = false, itemTextSize = 18, widgetItemHeight = 128))), edit)
    private val spring = ImportedScheduleCourses(ImportFormat.CSV,
        listOf(edit.copy(courseName = "新课", note = "")), suggestedStartDate = "2027-02-24")
    private fun plan(data: AppData = fall) =
        SemesterSwitch.detect(data, spring, "26-27-2", account) as SemesterSwitch

    @Test fun upgradeWithoutIndexArchiveAndReopen() {
        val legacy = fall.toJson().apply { remove("semesters") }
        val before = AppData.fromJson(legacy)
        val decision = plan(before)
        assertTrue(before.semesters.isEmpty())
        assertEquals(1, before.tables.size)
        assertEquals("2027-02-22", decision.suggested)
        val updated = decision.apply(decision.suggested!!)
        val after = AppData.fromJson(JSONObject(updated.toJson().toString()))
        val active = CampusStore.activeTable(after)
        assertEquals(2, after.tables.size)
        assertEquals(2, active.id)
        assertEquals(1, TimeUtils.weekOf(active.startDate, CampusDate(2027, 2, 28)))
        assertEquals(2, TimeUtils.weekOf(active.startDate, CampusDate(2027, 3, 1)))
        assertEquals(before.tables.single(), after.tables.first())
        assertEquals(before.details, after.details.filter { it.tableId == 1 })
        assertEquals(before.courses, after.courses.filter { it.tableId == 1 })
        assertEquals("新课", after.courses.single { it.tableId == 2 }.courseName)
        assertEquals("08:40", CampusStore.effectiveTimeDetails(after, 2).first().startTime)
        assertTrue(after.semesters.single { it.tableId == 1 }.archived)
        assertFalse(after.semesters.single { it.tableId == 2 }.archived)
        assertFalse(after.toJson().toString().contains(account))
        assertFalse(CampusStore.exportActiveTable(after, 2).contains(decision.owner))
    }

    @Test fun copySettingsAndIsolateClocks() {
        val custom = fall.timeDetails.map { if (it.node == 1) it.copy(startTime = "08:35") else it }
        val after = plan(CampusStore.setTimes(fall, 1, custom)).apply("2027-02-22")
        val active = CampusStore.activeTable(after)
        assertFalse(active.showSat)
        assertEquals(18, active.itemTextSize)
        assertEquals(128, active.widgetItemHeight)
        assertNotEquals(fall.tables.single().timeTable, active.timeTable)
        assertEquals("08:35", CampusStore.effectiveTimeDetails(after, 2).first().startTime)
        val edited = CampusStore.setTimes(after, 2, fall.timeDetails)
        assertEquals(custom, CampusStore.effectiveTimeDetails(edited, 1))
        assertEquals("08:40", CampusStore.effectiveTimeDetails(edited, 2).first().startTime)
    }

    @Test fun sameTermAndRevisitDoNotCreateDuplicates() {
        val active = plan().apply("2027-02-22")
        assertSame(SemesterDecision.Same, SemesterSwitch.detect(active, spring, "2026-2027-2", account))
        val viewingOld = active.copy(selectedTable = 1)
        val reuse = plan(viewingOld)
        assertEquals(2, reuse.target?.id)
        assertFalse(reuse.shouldOffer(false, null, "2027-02-23"))
        assertTrue(reuse.shouldOffer(true, null, "2027-02-23"))
        assertEquals(active, reuse.apply(""))
    }

    @Test fun noBlindSwitchOnEmptyOrOlderData() {
        assertSame(SemesterDecision.Same, SemesterSwitch.detect(base, spring, "26-27-2", account))
        assertSame(SemesterDecision.Skip, SemesterSwitch.detect(fall, spring.copy(edits = emptyList()), "26-27-2", account))
        assertSame(SemesterDecision.Skip, SemesterSwitch.detect(fall, spring, "25-26-2", account))
        assertSame(SemesterDecision.Skip, SemesterSwitch.detect(fall, spring, "26-29-2", account))
        assertSame(SemesterDecision.Skip, SemesterSwitch.detect(fall, spring, "26-27-2", ""))
        assertSame(SemesterDecision.Skip, SemesterSwitch.detect(plan().apply("2027-03-01"), spring, "26-27-1", account))
    }

    @Test fun invalidCalendarRequiresDateFromNewSemester() {
        val missing = SemesterSwitch.detect(fall, spring.copy(suggestedStartDate = "2026-08-31"),
            "26-27-2", account) as SemesterSwitch
        assertNull(missing.suggested)
        for (invalid in listOf("", "2026-08-31", "2027-02-29", "2027-09-06"))
            assertTrue(runCatching { missing.apply(invalid) }.isFailure)
        assertEquals("2027-03-01", CampusStore.activeTable(missing.apply("2027-03-04")).startDate)
    }

    @Test fun deferTodayButAllowManualRetry() {
        val pending = plan()
        val deferred = pending.deferKey + "/2027-02-23"
        assertFalse(pending.shouldOffer(false, deferred, "2027-02-23"))
        assertTrue(pending.shouldOffer(true, deferred, "2027-02-23"))
        assertTrue(pending.shouldOffer(false, deferred, "2027-02-24"))
        assertEquals(fall, pending.original)
    }

    @Test fun rollOverToNextSchoolYear() {
        assertEquals("26-27-1", SemesterRules.code(CampusDate(2027, 1, 30)))
        assertEquals("26-27-2", SemesterRules.code(CampusDate(2027, 2, 1)))
        assertEquals("27-28-1", SemesterRules.code(CampusDate(2027, 8, 1)))
        val next = SemesterSwitch.detect(plan().apply("2027-02-22"), spring, "27-28-1", account) as SemesterSwitch
        assertNull(next.suggested)
        val result = next.apply("2027-09-01")
        assertEquals("2027-08-30", CampusStore.activeTable(result).startDate)
        assertEquals(2, result.semesters.count { it.archived })
    }

    @Test fun separateAccountsEvenForSameSemester() {
        val bound = SemesterRules.bind(fall, "26-27-1", account)
        val other = SemesterSwitch.detect(bound, spring, "26-27-1", "student-B") as SemesterSwitch
        assertTrue(other.differentAccount)
        assertNull(other.target)
        val result = other.apply("2026-08-31")
        assertEquals(2, result.semesters.map { it.owner }.distinct().size)
        assertFalse(result.semesters.first().archived)
        assertEquals(1, (SemesterSwitch.detect(result, spring, "26-27-1", account) as SemesterSwitch).target?.id)
    }

    @Test fun upgradeKeepsOriginalAccountAcrossLogins() {
        val linked = SemesterRules.identifyLegacy(fall, account)
        assertEquals("26-27-1", linked.semesters.single().code)
        assertEquals(fall, linked.copy(semesters = emptyList()))
        assertSame(linked, SemesterRules.identifyLegacy(linked, "student-B"))
        assertSame(base, SemesterRules.identifyLegacy(base, account))
        assertSame(fall, SemesterRules.identifyLegacy(fall, ""))
        val second = SemesterSwitch.detect(linked, spring, "26-27-1", "student-B") as SemesterSwitch
        assertTrue(second.differentAccount)
        assertEquals("26-27-2", plan(linked).code)
    }

    @Test fun preferDeclaredSemesterAndRejectStaleResponse() {
        val current = JSONObject().put("current_semester", "2026-2027-2")
        assertEquals(listOf("26-27-2"), AisPortalClient.pickCandidateSemesters(
            listOf("26-27-1"), CampusDate(2027, 1, 31), current))
        assertFalse(AisPortalClient.matchesSemester(JSONObject().put("semester","26-27-1"), "26-27-2"))
        assertTrue(AisPortalClient.matchesSemester(current, "26-27-2"))
        assertTrue(AisPortalClient.matchesSemester(null, "26-27-2"))
    }

    @Test fun ambiguousPageDoesNotSelectTerm() {
        assertNull(SchoolCalendar.pageSemester("26-27-1 26-27-2"))
        assertEquals("26-27-2", SchoolCalendar.pageSemester("2026-2027学年第二学期"))
    }
}
