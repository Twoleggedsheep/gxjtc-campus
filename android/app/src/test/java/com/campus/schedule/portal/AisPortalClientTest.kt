package com.campus.schedule.portal

import com.campus.schedule.core.CampusDate
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class AisPortalClientTest {

    @Test
    fun parsesRealDfcxHtmlAccurately() {
        val html = """
            <div class="container">
              <div class="row">
                <div class="col-xs-4"><h4 style="color:#1C9DC2;">房间</h4><h4>编号</h4></div>
                <div class="col-xs-5"><label class="infolab"> B1101 </label></div>
              </div>
              <div class="row">
                <div class="col-xs-4"><h4>使用</h4><h4>电量</h4></div>
                <div class="col-xs-5"><label class="infolab"> 5995.05 度 </label></div>
              </div>
              <div class="row info">
                <div class="col-xs-4"><h4>剩余</h4><h4>电量</h4></div>
                <div class="col-xs-5"><label class="infolab"> 38.65 度 </label></div>
              </div>
              <div class="row info">
                <div class="col-xs-4"><h4>抄表</h4><h4>时间</h4></div>
                <div class="col-xs-5"><label class="infolab"> 2026/12/22 15:09:42 </label></div>
              </div>
            </div>
        """.trimIndent()
        val parsed = DormPowerClient.parseRoomInfoHtml(html)
        assertNotNull(parsed)
        assertEquals("B1101", parsed!!.roomCode)
        assertEquals(38.65f, parsed.remaining, 0.001f)
        assertEquals(5995.05f, parsed.used!!, 0.001f)
        assertEquals("2026/12/22 15:09:42", parsed.meterTime)
    }

    @Test
    fun parsesAisFullSemesterTimetableMatrix() {
        // 模拟 gxjzy:jw:get_timetables 返回的 13×8 完整学期矩阵
        val matrix = JSONArray()
        for (p in 1..13) {
            val row = JSONArray()
            row.put(p.toString())
            for (d in 1..7) {
                val cell = when {
                    d == 1 && (p == 1 || p == 2) -> "高等数学 张三 教学楼A201 1-8/高等数学 张三 教学楼A201 10-16"
                    d == 3 && p in 9..12 -> "军事理论（一） 王子健 KB204 17-17"
                    d == 5 && (p == 3 || p == 4) -> "大学体育 李四 操场 1-16/形势与政策 王五 报告厅 5-8"
                    else -> ""
                }
                row.put(cell)
            }
            matrix.put(row)
        }

        val imported = AisPortalClient.parseAisTimetableMatrix(matrix, tableId = 1)
        assertNotNull(imported)
        assertEquals(4, imported!!.edits.size)

        val math = imported.edits.first { it.courseName == "高等数学" }
        assertEquals(1, math.day)
        assertEquals(1, math.startNode)
        assertEquals(2, math.endNode)
        assertEquals("教学楼A201", math.room)
        assertEquals("张三", math.teacher)
        assertEquals((1..8).toList() + (10..16).toList(), math.weekList)

        val mil = imported.edits.first { it.courseName == "军事理论（一）" }
        assertEquals(3, mil.day)
        assertEquals(9, mil.startNode)
        assertEquals(12, mil.endNode)
        assertEquals(listOf(17), mil.weekList)
        assertEquals("KB204", mil.room)
        assertEquals("王子健", mil.teacher)
    }

    @Test
    fun parsesAisGradesMatrixAndPicksSemester() {
        val matrix = JSONArray().apply {
            put(JSONArray(listOf("24计网1班", "2024001", "小明", "必修", "25-26-1", "高等数学", "公共课", "64", "4.0", "91", "正常", "4.1", "MATH01")))
            put(JSONArray(listOf("24计网1班", "2024001", "小明", "必修", "25-26-2", "计算机网络", "专业课", "48", "3.0", "88", "正常", "3.8", "NET01")))
        }
        val grades = AisPortalClient.parseAisGradesMatrix(matrix)
        assertEquals(2, grades.size)
        // 最新学期排前面
        assertEquals("计算机网络", grades[0].courseName)
        assertEquals("88", grades[0].score)
        assertEquals("3.0", grades[0].credit)
        assertEquals("3.8", grades[0].gpa)

        val pickedFall = AisPortalClient.pickCandidateSemesters(
            listOf("27-28-2", "27-28-1", "26-27-1", "25-26-2"),
            CampusDate(2026, 12, 22),
        )
        assertEquals("26-27-1", pickedFall.first())

        val pickedSpring = AisPortalClient.pickCandidateSemesters(
            listOf("26-27-2", "26-27-1", "25-26-2"),
            CampusDate(2027, 3, 10),
        )
        assertEquals("26-27-2", pickedSpring.first())
    }

    @Test
    fun extractsStaffIdFromRealNestedApiCurrentResponse() {
        val realCurrentResp = JSONObject(
            """
            {
              "code": "0",
              "status": "success",
              "data": {
                "identity": {
                  "account_id": 12345,
                  "name": "2024001",
                  "claims": {
                    "fullname": "测试同学",
                    "staff_id": "2024001",
                    "school_identity": "student"
                  }
                }
              }
            }
            """.trimIndent()
        )
        assertEquals("2024001", AisPortalClient.extractStaffId(realCurrentResp))
    }

    @Test
    fun parsesEbpmProcessesIntoLeavesAndNetworkRepairs() {
        val arr = JSONArray(
            """
            [
              {
                "id": 101,
                "name": "网络报修",
                "status": "RUNNING",
                "external_type": "CUSTOM_WORKFLOW:GXJZY_NBX",
                "created_at": "2026-12-22T18:30:00Z",
                "attributes": {
                  "steps": [
                    { "state_name": "已派单维修中" }
                  ]
                }
              },
              {
                "id": 102,
                "name": "学生请假",
                "status": "DONE",
                "external_type": "DELEGATED_PROCESS",
                "created_at": "2026-12-20T09:00:00Z",
                "attributes": {
                  "result_type": "approved"
                }
              }
            ]
            """.trimIndent()
        )
        val (leaves, repairs) = AisPortalClient.parseEbpmProcesses(arr)
        assertEquals(1, leaves.size)
        assertEquals("学生请假", leaves[0].title)
        assertEquals("已通过", leaves[0].status)
        assertEquals(1, repairs.size)
        assertEquals("网络报修", repairs[0].title)
        assertEquals("已派单维修中", repairs[0].status)
    }
}
