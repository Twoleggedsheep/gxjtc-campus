package com.campus.schedule.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.roundToInt

data class CampusWeatherInfo(
    val tempC: Int,
    val minC: Int,
    val maxC: Int,
    val summary: String,
    val advice: String,
)

/** 广西交通职业技术学院（南宁）轻量实时天气（Open-Meteo 开放接口，无追踪零广告）。 */
object CampusWeather {
    // 广西南宁坐标（22.8170°N, 108.3665°E）
    private const val API_URL =
        "https://api.open-meteo.com/v1/forecast?latitude=22.817&longitude=108.367&current=temperature_2m,weather_code&daily=temperature_2m_max,temperature_2m_min&timezone=Asia%2FShanghai&forecast_days=1"

    suspend fun fetchNanningWeather(): CampusWeatherInfo? = withContext(Dispatchers.IO) {
        runCatching {
            val conn = (URL(API_URL).openConnection() as HttpURLConnection).apply {
                connectTimeout = 5000
                readTimeout = 5000
                requestMethod = "GET"
            }
            try {
                if (conn.responseCode != 200) return@runCatching null
                val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                parseOpenMeteo(body)
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }

    internal fun parseOpenMeteo(jsonText: String): CampusWeatherInfo {
        val root = JSONObject(jsonText)
        val cur = root.getJSONObject("current")
        val temp = cur.getDouble("temperature_2m").roundToInt()
        val code = cur.getInt("weather_code")
        val daily = root.getJSONObject("daily")
        val maxT = daily.getJSONArray("temperature_2m_max").getDouble(0).roundToInt()
        val minT = daily.getJSONArray("temperature_2m_min").getDouble(0).roundToInt()

        val (summary, isRainy) = when (code) {
            0 -> "晴朗" to false
            1, 2 -> "多云" to false
            3 -> "阴天" to false
            45, 48 -> "有雾" to false
            51, 53, 55, 61, 63, 65, 80, 81, 82 -> "有雨" to true
            95, 96, 99 -> "雷阵雨" to true
            else -> "多云" to false
        }
        val advice = when {
            isRainy -> "南宁有雨，出门上课记得带伞"
            temp >= 30 -> "天气偏热，注意防晒多喝水"
            temp <= 14 -> "气温偏凉，去教室多加件外套"
            else -> "体感舒适，祝今天上课顺利"
        }
        return CampusWeatherInfo(temp, minT, maxT, summary, advice)
    }
}
