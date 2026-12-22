package com.campus.schedule.core

import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class StudyTask(
    val id: Long,
    val title: String,
    val courseName: String = "",
    val dueDate: String = "",
    val done: Boolean = false,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("title", title)
        put("courseName", courseName)
        put("dueDate", dueDate)
        put("done", done)
    }

    companion object {
        fun fromJson(obj: JSONObject): StudyTask = StudyTask(
            id = obj.optLong("id", 0L),
            title = obj.optString("title", ""),
            courseName = obj.optString("courseName", ""),
            dueDate = obj.optString("dueDate", ""),
            done = obj.optBoolean("done", false),
        )
    }
}

data class PowerReading(
    val dateLabel: String, // 例如 "12-22"
    val value: Float,      // 剩余度数或金额（支持负数，例如 -12.5）
    val unit: String = "度",
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("dateLabel", dateLabel)
        put("value", value.toDouble())
        put("unit", unit)
    }

    companion object {
        fun fromJson(obj: JSONObject): PowerReading = PowerReading(
            dateLabel = obj.optString("dateLabel", ""),
            value = obj.optDouble("value", 0.0).toFloat(),
            unit = obj.optString("unit", "度"),
        )
    }
}

data class ParsedDormPower(
    val remaining: Float,
    val unit: String = "度",
    val used: Float? = null,
    val roomCode: String = "",
    val meterTime: String = "",
)

data class GradeRecord(
    val courseName: String,
    val score: String,
    val credit: String = "",
    val term: String = "",
    val gpa: String = "",
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("courseName", courseName)
        put("score", score)
        put("credit", credit)
        put("term", term)
        put("gpa", gpa)
    }

    companion object {
        fun fromJson(obj: JSONObject): GradeRecord = GradeRecord(
            courseName = obj.optString("courseName", ""),
            score = obj.optString("score", ""),
            credit = obj.optString("credit", ""),
            term = obj.optString("term", ""),
            gpa = obj.optString("gpa", ""),
        )
    }
}

data class LeaveRecord(
    val title: String,
    val status: String,
    val timeRange: String = "",
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("title", title)
        put("status", status)
        put("timeRange", timeRange)
    }

    companion object {
        fun fromJson(obj: JSONObject): LeaveRecord = LeaveRecord(
            title = obj.optString("title", ""),
            status = obj.optString("status", ""),
            timeRange = obj.optString("timeRange", ""),
        )
    }
}

data class RepairRecord(
    val title: String,
    val status: String,
    val timeRange: String = "",
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("title", title)
        put("status", status)
        put("timeRange", timeRange)
    }

    companion object {
        fun fromJson(obj: JSONObject): RepairRecord = RepairRecord(
            title = obj.optString("title", ""),
            status = obj.optString("status", ""),
            timeRange = obj.optString("timeRange", ""),
        )
    }
}

data class CampusExtras(
    val account: String = "",
    val themeId: String = "ocean",
    val dormRoom: String = "",
    // 广西交职院电费查询系统（dfcx.gxjzy.com）精准绑定参数，绑定一次后免登录秒查
    val dormSchoolId: String = "",
    val dormApartId: String = "",
    val dormFloorId: String = "",
    val dormRoomId: String = "",
    val lastPowerUsed: Float? = null,
    val lastPowerMeterTime: String = "",
    val powerHistory: List<PowerReading> = emptyList(),
    val tasks: List<StudyTask> = emptyList(),
    val grades: List<GradeRecord> = emptyList(),
    val leaves: List<LeaveRecord> = emptyList(),
    val repairs: List<RepairRecord> = emptyList(),
    val pendingWorkflowCount: Int = 0,
    val unreadNoticeCount: Int = 0,
    val autoSyncOnLaunch: Boolean = true,
    val lastPowerSyncAt: String = "",
    val lastGradesSyncAt: String = "",
    val lastLeaveSyncAt: String = "",
    val lastRepairSyncAt: String = "",
    val lastFullSyncAt: String = "",
    val lastPowerUrl: String = "",
    val lastScheduleUrl: String = "",
    val lastGradesUrl: String = "",
    val lastLeaveUrl: String = "",
) {
    fun withoutPortal() = CampusExtras(themeId = themeId, tasks = tasks, autoSyncOnLaunch = autoSyncOnLaunch)

    fun forAccount(id: String): CampusExtras = when {
        id.isBlank() || id == account -> this
        account.isBlank() && grades.isEmpty() && leaves.isEmpty() && repairs.isEmpty() &&
            lastGradesSyncAt.isBlank() && lastLeaveSyncAt.isBlank() -> copy(account = id)
        else -> withoutPortal().copy(account = id)
    }

    val hasBoundDorm: Boolean
        get() = dormSchoolId.isNotBlank() && dormApartId.isNotBlank() &&
            dormFloorId.isNotBlank() && dormRoomId.isNotBlank()

    fun toJson(): JSONObject = JSONObject().apply {
        put("account", account)
        put("themeId", themeId)
        put("dormRoom", dormRoom)
        put("dormSchoolId", dormSchoolId)
        put("dormApartId", dormApartId)
        put("dormFloorId", dormFloorId)
        put("dormRoomId", dormRoomId)
        if (lastPowerUsed != null) put("lastPowerUsed", lastPowerUsed.toDouble())
        put("lastPowerMeterTime", lastPowerMeterTime)
        put("powerHistory", JSONArray().apply { powerHistory.forEach { put(it.toJson()) } })
        put("tasks", JSONArray().apply { tasks.forEach { put(it.toJson()) } })
        put("grades", JSONArray().apply { grades.forEach { put(it.toJson()) } })
        put("leaves", JSONArray().apply { leaves.forEach { put(it.toJson()) } })
        put("repairs", JSONArray().apply { repairs.forEach { put(it.toJson()) } })
        put("pendingWorkflowCount", pendingWorkflowCount)
        put("unreadNoticeCount", unreadNoticeCount)
        put("autoSyncOnLaunch", autoSyncOnLaunch)
        put("lastPowerSyncAt", lastPowerSyncAt)
        put("lastGradesSyncAt", lastGradesSyncAt)
        put("lastLeaveSyncAt", lastLeaveSyncAt)
        put("lastRepairSyncAt", lastRepairSyncAt)
        put("lastFullSyncAt", lastFullSyncAt)
        put("lastPowerUrl", lastPowerUrl)
        put("lastScheduleUrl", lastScheduleUrl)
        put("lastGradesUrl", lastGradesUrl)
        put("lastLeaveUrl", lastLeaveUrl)
    }

    companion object {
        fun fromJson(obj: JSONObject): CampusExtras = CampusExtras(
            account = obj.optString("account", ""),
            themeId = obj.optString("themeId", "ocean"),
            dormRoom = obj.optString("dormRoom", ""),
            dormSchoolId = obj.optString("dormSchoolId", ""),
            dormApartId = obj.optString("dormApartId", ""),
            dormFloorId = obj.optString("dormFloorId", ""),
            dormRoomId = obj.optString("dormRoomId", ""),
            lastPowerUsed = if (obj.has("lastPowerUsed") && !obj.isNull("lastPowerUsed")) {
                obj.optDouble("lastPowerUsed").toFloat()
            } else null,
            lastPowerMeterTime = obj.optString("lastPowerMeterTime", ""),
            powerHistory = obj.optJSONArray("powerHistory").toList(PowerReading::fromJson),
            tasks = obj.optJSONArray("tasks").toList(StudyTask::fromJson),
            grades = obj.optJSONArray("grades").toList(GradeRecord::fromJson),
            leaves = obj.optJSONArray("leaves").toList(LeaveRecord::fromJson),
            repairs = obj.optJSONArray("repairs").toList(RepairRecord::fromJson),
            pendingWorkflowCount = obj.optInt("pendingWorkflowCount", 0),
            unreadNoticeCount = obj.optInt("unreadNoticeCount", 0),
            autoSyncOnLaunch = obj.optBoolean("autoSyncOnLaunch", true),
            lastPowerSyncAt = obj.optString("lastPowerSyncAt", ""),
            lastGradesSyncAt = obj.optString("lastGradesSyncAt", ""),
            lastLeaveSyncAt = obj.optString("lastLeaveSyncAt", ""),
            lastRepairSyncAt = obj.optString("lastRepairSyncAt", ""),
            lastFullSyncAt = obj.optString("lastFullSyncAt", ""),
            lastPowerUrl = obj.optString("lastPowerUrl", ""),
            lastScheduleUrl = obj.optString("lastScheduleUrl", ""),
            lastGradesUrl = obj.optString("lastGradesUrl", ""),
            lastLeaveUrl = obj.optString("lastLeaveUrl", ""),
        )
    }
}

object CampusExtrasStore {
    private fun decode(text: String) = CampusExtras.fromJson(JSONObject(text).also { require(it.has("tasks")) })

    fun load(file: File): CampusExtras = SafeJson.read(file, ::decode) ?: CampusExtras()

    fun save(file: File, extras: CampusExtras) {
        SafeJson.write(file, extras.toJson().toString()) { decode(it) }
    }

    /** 记录一条宿舍电量，同日覆盖更新，最多保留最近 30 条；若切换了宿舍则自动重置旧宿舍趋势线。 */
    fun recordPower(
        extras: CampusExtras,
        dateLabel: String,
        value: Float,
        unit: String,
        room: String = extras.dormRoom,
        syncStamp: String = extras.lastPowerSyncAt,
        pageUrl: String = extras.lastPowerUrl,
        used: Float? = extras.lastPowerUsed,
        meterTime: String = extras.lastPowerMeterTime,
    ): CampusExtras {
        val cleanRoom = room.trim().ifBlank { extras.dormRoom }
        val switchedRoom = cleanRoom.isNotBlank() && extras.dormRoom.isNotBlank() && cleanRoom != extras.dormRoom
        val baseHistory = if (switchedRoom) emptyList() else extras.powerHistory
        val cleaned = baseHistory.filterNot { it.dateLabel == dateLabel } +
            PowerReading(dateLabel = dateLabel, value = value, unit = unit)
        return extras.copy(
            dormRoom = cleanRoom,
            powerHistory = cleaned.takeLast(30),
            lastPowerUsed = used ?: extras.lastPowerUsed,
            lastPowerMeterTime = meterTime.ifBlank { extras.lastPowerMeterTime },
            lastPowerSyncAt = syncStamp.ifBlank { extras.lastPowerSyncAt },
            lastPowerUrl = pageUrl.ifBlank { extras.lastPowerUrl },
        )
    }

    /**
     * 精准解析宿舍剩余电量/电费（兼容 dfcx.gxjzy.com 拆行排版 `剩余\n电量\n-5869.85 度`）：
     * - 支持负数电量；
     * - 绝不把「使用电量 / 累计用电」误当成剩余电量！
     */
    fun extractDormPowerDetails(text: String): ParsedDormPower? {
        val normalized = text
            .replace("\r", "\n")
            .replace('\u00A0', ' ')

        // 1. 优先匹配「剩余 电量 / 可用 电量 / 余电 / 剩余度数」（允许标签两字之间有换行或空格，支持负号）
        val remainingPatterns = listOf(
            Regex("(?:总\\s*剩\\s*余\\s*电\\s*量|剩\\s*余\\s*电\\s*量|可\\s*用\\s*电\\s*量|当\\s*前\\s*电\\s*量|余\\s*电|剩\\s*余\\s*度\\s*数|可\\s*用\\s*度\\s*数)[：:\\s]*(-?[0-9]+(?:\\.[0-9]+)?)\\s*(度|kWh|KWH)?") to "度",
            Regex("(?:剩\\s*余\\s*电\\s*费|电\\s*费\\s*余\\s*额|账\\s*户\\s*余\\s*额|当\\s*前\\s*余\\s*额|剩\\s*余\\s*金\\s*额|购\\s*电\\s*余\\s*额)[：:\\s]*(-?[0-9]+(?:\\.[0-9]+)?)\\s*(元|度)?") to "元",
        )

        var remainingVal: Float? = null
        var unit = "度"
        for ((regex, defaultUnit) in remainingPatterns) {
            val m = regex.find(normalized) ?: continue
            val v = m.groupValues[1].toFloatOrNull() ?: continue
            if (v in -99999f..99999f) {
                remainingVal = v
                val rawUnit = m.groupValues.getOrNull(2).orEmpty()
                unit = when {
                    rawUnit.equals("kWh", ignoreCase = true) || rawUnit == "度" -> "度"
                    rawUnit == "元" -> "元"
                    else -> defaultUnit
                }
                break
            }
        }
        val finalRemaining = remainingVal ?: return null

        val usedVal = Regex("(?:使\\s*用\\s*电\\s*量|累\\s*计\\s*用\\s*电|已\\s*用\\s*电\\s*量)[：:\\s]*(-?[0-9]+(?:\\.[0-9]+)?)")
            .find(normalized)?.groupValues?.get(1)?.toFloatOrNull()

        val roomCode = Regex("(?:房\\s*间\\s*编\\s*号|房\\s*间\\s*号|宿\\s*舍\\s*号)[：:\\s]*([A-Za-z0-9\\-_]{2,20})")
            .find(normalized)?.groupValues?.get(1)?.trim().orEmpty()

        val meterTime = Regex("(?:抄\\s*表\\s*时\\s*间|更\\s*新\\s*时\\s*间)[：:\\s]*(\\d{4}[/\\-]\\d{1,2}[/\\-]\\d{1,2}(?:\\s+\\d{1,2}:\\d{2}(?::\\d{2})?)?)")
            .find(normalized)?.groupValues?.get(1)?.trim().orEmpty()

        return ParsedDormPower(
            remaining = finalRemaining,
            unit = unit,
            used = usedVal,
            roomCode = roomCode,
            meterTime = meterTime,
        )
    }

    /** 兼容旧调用：仅返回 (剩余数值, 单位)。 */
    fun extractPowerFromPageText(text: String): Pair<Float, String>? =
        extractDormPowerDetails(text)?.let { it.remaining to it.unit }
}
