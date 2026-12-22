package com.campus.schedule.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CampusExtrasTest {

    @Test
    fun extractsDormPowerFromChinesePageText() {
        assertEquals(42.5f to "度", CampusExtrasStore.extractPowerFromPageText("当前房间：5栋302 剩余电量：42.5度"))
        assertEquals(36.8f to "元", CampusExtrasStore.extractPowerFromPageText("电费余额 36.80元 请及时充值"))
        assertEquals(18.2f to "度", CampusExtrasStore.extractPowerFromPageText("可用电量 18.2 kWh"))

        // 绝不把「使用电量」误当成剩余电量
        assertNull(CampusExtrasStore.extractPowerFromPageText("使用\n电量\n5995.05 度"))

        // 广西交职院 dfcx.gxjzy.com 真实拆行 + 负余额格式
        val realDfcxText = """
            房间
            编号
            B1101
            使用
            电量
            5995.05 度
            剩余
            电量
            -5869.85 度
            抄表
            时间
            2026/12/22 15:09:42
        """.trimIndent()
        val detail = CampusExtrasStore.extractDormPowerDetails(realDfcxText)!!
        assertEquals(-5869.85f, detail.remaining, 0.001f)
        assertEquals("度", detail.unit)
        assertEquals(5995.05f, detail.used!!, 0.001f)
        assertEquals("B1101", detail.roomCode)
        assertEquals("2026/12/22 15:09:42", detail.meterTime)
    }

    @Test
    fun recordsPowerHistoryAndDeduplicatesSameDay() {
        var extras = CampusExtras()
        extras = CampusExtrasStore.recordPower(extras, "12-20", 50f, "度", "5-302")
        extras = CampusExtrasStore.recordPower(extras, "12-21", 46f, "度")
        extras = CampusExtrasStore.recordPower(extras, "12-21", 45.5f, "度")
        assertEquals("5-302", extras.dormRoom)
        assertEquals(2, extras.powerHistory.size)
        assertEquals(45.5f, extras.powerHistory.last().value, 0.01f)

        // 更换宿舍自动清空旧宿舍趋势线
        extras = CampusExtrasStore.recordPower(extras, "12-22", 32.1f, "度", "B1101")
        assertEquals("B1101", extras.dormRoom)
        assertEquals(1, extras.powerHistory.size)
        assertEquals(32.1f, extras.powerHistory.first().value, 0.01f)
    }

    @Test
    fun parsesOpenMeteoWeather() {
        val sample = """
            {
              "current": { "temperature_2m": 18.4, "weather_code": 61 },
              "daily": { "temperature_2m_max": [21.2], "temperature_2m_min": [13.6] }
            }
        """.trimIndent()
        val info = CampusWeather.parseOpenMeteo(sample)
        assertEquals(18, info.tempC)
        assertEquals(14, info.minC)
        assertEquals(21, info.maxC)
        assertEquals("有雨", info.summary)
    }
}
