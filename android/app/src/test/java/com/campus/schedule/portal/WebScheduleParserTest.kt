package com.campus.schedule.portal

import org.junit.Assert.assertEquals
import org.junit.Test

class WebScheduleParserTest {

    @Test
    fun parsesKingosoftStyleHtmlTableJson() {
        val payload = """
            {
              "url": "https://jw.gxjzy.com/xsxk/xskb.aspx",
              "title": "个人课表",
              "tables": [
                {
                  "rows": [
                    ["节次", "星期一", "星期二", "星期三", "星期四", "星期五", "星期六", "星期日"],
                    ["1-2节", "计算机网络基础\n宫文浩 [1-14周] 第2-4节\nKA509", "", "思想道德与法治\n韦幼玲 [1-10周]\nKA305", "", "", "", ""],
                    ["5-6节", "", "程序设计基础\n宫文浩 [1-14周] 5-7节\nKA219机房", "", "信息技术\n黄耀明 [1-15单周]\nKA219机房", "", "", ""]
                  ]
                }
              ]
            }
        """.trimIndent()

        val result = WebScheduleParser.parseExtractedJson(payload, tableId = 1).getOrThrow()
        assertEquals(4, result.edits.size)

        val net = result.edits.first { it.courseName == "计算机网络基础" }
        assertEquals(1, net.day)
        assertEquals(2, net.startNode)
        assertEquals(4, net.endNode)
        assertEquals((1..14).toList(), net.weekList)
        assertEquals("KA509", net.room)
        assertEquals("宫文浩", net.teacher)

        val info = result.edits.first { it.courseName == "信息技术" }
        assertEquals(4, info.day)
        assertEquals(5, info.startNode)
        assertEquals(6, info.endNode)
        assertEquals(listOf(1, 3, 5, 7, 9, 11, 13, 15), info.weekList)
    }

    @Test
    fun unwrapsEvaluateJavascriptQuotedResult() {
        val quoted = "\"{\\\"tables\\\":[{\\\"rows\\\":[[\\\"节次\\\",\\\"周一\\\",\\\"周二\\\",\\\"周三\\\",\\\"周四\\\",\\\"周五\\\"],[\\\"1-2节\\\",\\\"高数\\\\n张三 [1-16周] A101\\\",\\\"\\\",\\\"\\\",\\\"\\\",\\\"\\\"],[\\\"3-4节\\\",\\\"\\\",\\\"\\\",\\\"\\\",\\\"\\\",\\\"\\\"]]}]}\""
        val result = WebScheduleParser.parseExtractedJson(quoted, tableId = 1).getOrThrow()
        assertEquals(1, result.edits.size)
        assertEquals("高数", result.edits.first().courseName)
        assertEquals("A101", result.edits.first().room)
        assertEquals("张三", result.edits.first().teacher)
    }
}
