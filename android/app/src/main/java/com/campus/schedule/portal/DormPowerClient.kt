package com.campus.schedule.portal

import com.campus.schedule.core.CampusExtrasStore
import com.campus.schedule.core.ParsedDormPower
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * 广西交通职业技术学院公寓电费（dfcx.gxjzy.com）原生免登录直连客户端。
 * 绑定一次宿舍（SchoolID / Apartid / Floorid / Roomid）后，即可在 0.2s 内精准直查真实剩余电量。
 */
object DormPowerClient {

    private const val ENDPOINT = "https://dfcx.gxjzy.com/RoomSelect/GetRoomInfo"

    suspend fun fetchBoundDorm(
        schoolId: String,
        apartId: String,
        floorId: String,
        roomId: String,
    ): ParsedDormPower? = withContext(Dispatchers.IO) {
        if (schoolId.isBlank() || apartId.isBlank() || floorId.isBlank() || roomId.isBlank()) {
            return@withContext null
        }
        runCatching {
            val formBody = listOf(
                "SchoolID" to schoolId,
                "Apartid" to apartId,
                "Floorid" to floorId,
                "Roomid" to roomId,
            ).joinToString("&") { (k, v) ->
                "${URLEncoder.encode(k, "UTF-8")}=${URLEncoder.encode(v, "UTF-8")}"
            }

            val conn = (URL(ENDPOINT).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 6_000
                readTimeout = 7_000
                doOutput = true
                setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
                setRequestProperty("X-Requested-With", "XMLHttpRequest")
                setRequestProperty("Referer", "https://dfcx.gxjzy.com/")
                setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 Chrome/126.0 Mobile Safari/537.36")
            }
            try {
                conn.outputStream.use { it.write(formBody.toByteArray(Charsets.UTF_8)) }
                if (conn.responseCode !in 200..299) return@runCatching null
                val html = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                parseRoomInfoHtml(html)
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }

    /** 解析 `/RoomSelect/GetRoomInfo` 返回的 HTML 片段，剥离标签后用精准规则提取剩余电量、累计用电、房间号与抄表时间。 */
    internal fun parseRoomInfoHtml(html: String): ParsedDormPower? {
        val plain = html
            .replace(Regex("<script[\\s\\S]*?</script>", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("<style[\\s\\S]*?</style>", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("<[^>]+>"), "\n")
            .replace("&nbsp;", " ")
        return CampusExtrasStore.extractDormPowerDetails(plain)
    }
}
