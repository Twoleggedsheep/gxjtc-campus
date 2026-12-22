package com.campus.schedule.portal

import com.campus.schedule.core.CampusExtras
import com.campus.schedule.core.CampusExtrasStore
import com.campus.schedule.core.GradeRecord
import com.campus.schedule.core.LeaveRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class PortalDataParsersTest {

    @Test
    fun parseGradesTableExtractCorrectly() {
        val snap = PageSnapshot(
            url = "https://ais.gxjtc.edu.cn/ais/workflow_details_jw?id=jiaowu/12",
            title = "我的成绩",
            text = "成绩查询",
            tables = listOf(
                listOf(
                    listOf("学期", "课程名称", "学分", "总评成绩", "绩点"),
                    listOf("2025-2026-1", "[0101]高等数学", "4.0", "92", "4.2"),
                    listOf("2025-2026-1", "大学体育", "1.0", "优秀", "4.5"),
                    listOf("合计", "平均学分绩点", "5.0", "90", "4.3"),
                )
            ),
        )
        val grades = PortalDataParsers.parseGradesFromSnapshot(snap)
        assertEquals(2, grades.size)
        assertEquals("高等数学", grades[0].courseName)
        assertEquals("92", grades[0].score)
        assertEquals("4.0", grades[0].credit)
        assertEquals("大学体育", grades[1].courseName)
        assertEquals("优秀", grades[1].score)
    }

    @Test
    fun parseLeavesTableAndLoginDetection() {
        val leaveSnap = PageSnapshot(
            url = "https://ais.gxjtc.edu.cn/ais/workflow_detail?flow_id=TONGDA_OA:bpm/60",
            title = "学生请假",
            text = "请假记录",
            tables = listOf(
                listOf(
                    listOf("请假类型", "开始时间", "审批状态"),
                    listOf("病假（校医院复查）", "2026-12-20", "已通过"),
                )
            ),
        )
        assertFalse(PortalDataParsers.looksLikeLoginPage(leaveSnap))
        val leaves = PortalDataParsers.parseLeavesFromSnapshot(leaveSnap)
        assertEquals(1, leaves.size)
        assertEquals("已通过", leaves[0].status)
        assertEquals("2026-12-20", leaves[0].timeRange)

        val loginSnap = PageSnapshot(
            url = "https://ids.gxjtc.edu.cn/authserver/login?service=https://ais.gxjtc.edu.cn",
            title = "统一身份认证",
            text = "统一身份认证 请输入学号 请输入密码",
            tables = emptyList(),
        )
        assertTrue(PortalDataParsers.looksLikeLoginPage(loginSnap))
    }

    @Test
    fun extrasPersistGradesLeavesAndAutoSync() {
        val tmp = File.createTempFile("campus_extras_v31_", ".json")
        try {
            val orig = CampusExtras(
                themeId = "forest",
                autoSyncOnLaunch = false,
                grades = listOf(GradeRecord("计算机网络", "89", "3.0", "2026-1", "3.9")),
                leaves = listOf(LeaveRecord("事假", "审批中", "2026-12-23")),
                lastFullSyncAt = "12-22 21:55",
            )
            CampusExtrasStore.save(tmp, orig)
            val loaded = CampusExtrasStore.load(tmp)
            assertEquals(false, loaded.autoSyncOnLaunch)
            assertEquals(1, loaded.grades.size)
            assertEquals("计算机网络", loaded.grades[0].courseName)
            assertEquals(1, loaded.leaves.size)
            assertEquals("审批中", loaded.leaves[0].status)
            assertEquals("12-22 21:55", loaded.lastFullSyncAt)
        } finally {
            tmp.delete()
        }
    }
}
