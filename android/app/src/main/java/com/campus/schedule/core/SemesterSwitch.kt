package com.campus.schedule.core

import org.json.JSONObject
import java.util.Locale
import java.security.MessageDigest

// 本地学期索引独立于 WakeUp 五行备份，不把账号标识写入导出文件。
data class SemesterLink(val tableId: Int, val code: String, val owner: String, val archived: Boolean) {
    fun json(): JSONObject = JSONObject().put("table", tableId).put("code", code)
        .put("owner", owner).put("archived", archived)

    companion object {
        fun parse(json: JSONObject) = SemesterLink(json.getInt("table"), json.getString("code"),
            json.getString("owner"), json.optBoolean("archived", false))
    }
}

object SemesterRules {
    fun code(date: CampusDate): String {
        val year = if (date.m >= 8) date.y else date.y - 1
        return String.format(Locale.ROOT, "%02d-%02d-%d", year % 100, (year + 1) % 100,
            if (date.m >= 8 || date.m == 1) 1 else 2)
    }

    fun canonical(raw: String): String? {
        val m = Regex("""(?:20)?([0-9]{2})[-/](?:20)?([0-9]{2})[-/]([12])""").matchEntire(raw.trim()) ?: return null
        if ((m.groupValues[1].toInt() + 1) % 100 != m.groupValues[2].toInt()) return null
        return m.groupValues.drop(1).joinToString("-")
    }

    fun label(code: String) = "20" + code.take(2) + "–20" + code.substring(3,5) +
        (if (code.endsWith("1")) " 第一学期" else " 第二学期")

    fun firstMonday(code: String, date: String): String? {
        val day = CampusDate.parse(date)?.takeIf { it.y in 2000..2100 } ?: return null
        val monday = day.addDays(1L - day.weekday())
        val year = 2000 + (code.take(2).toIntOrNull() ?: return null)
        val fits = if (code.endsWith("-1")) monday.y == year && monday.m in 8..10
            else monday.y == year + 1 && monday.m in 1..4
        return if (fits) monday.format() else null
    }

    fun owner(account: String): String = MessageDigest.getInstance("SHA-256")
        .digest(("Campus/semester/" + account.trim()).toByteArray())
        .joinToString("") { "%02x".format(it) }

    // 旧版只有当前账号和课表日期。仅在内存中补齐当前非空表，随下次正常保存落盘。
    fun identifyLegacy(data: AppData, account: String): AppData {
        if (account.isBlank() || data.semesters.isNotEmpty()) return data
        val active = CampusStore.activeTable(data)
        if (data.details.none { it.tableId == active.id }) return data
        val start = CampusDate.parse(active.startDate) ?: return data
        return bind(data, code(start), account)
    }

    fun bind(data: AppData, semester: String, account: String): AppData {
        val code = canonical(semester) ?: return data
        if (account.isBlank()) return data
        val table = CampusStore.activeTable(data)
        val owner = owner(account)
        val link = SemesterLink(table.id, code, owner, false)
        if (data.semesters.any { it.tableId == table.id || it.owner == owner && it.code == code }) return data
        return data.copy(semesters = data.semesters.filterNot { it.tableId == table.id } + link)
    }
}

sealed interface SemesterDecision {
    object Same : SemesterDecision
    object Skip : SemesterDecision
}

/** 候选方案仅保存在内存，确认时再一次性保存课表、作息、归档标记与当前表。 */
class SemesterSwitch private constructor(
    val original: AppData,
    val incoming: ImportedScheduleCourses,
    val code: String,
    val owner: String,
    val previousCode: String,
    val target: TableCompat?,
    val differentAccount: Boolean,
) : SemesterDecision {
    val previous = CampusStore.activeTable(original)
    val title = SemesterRules.label(code)
    val suggested = incoming.suggestedStartDate?.let { SemesterRules.firstMonday(code, it) }
    val deferKey = owner + "/" + previous.id + "/" + code

    fun shouldOffer(manual: Boolean, deferred: String?, today: String): Boolean =
        manual || target == null && deferred != deferKey + "/" + today

    fun apply(date: String): AppData {
        if (target != null) return original.copy(selectedTable = target.id)
        val first = requireNotNull(SemesterRules.firstMonday(code, date))
        val fresh = CampusStore.newTable(original)
        val blank = CampusStore.activeTable(fresh)
        val table = previous.copy(id = blank.id, tableName = title, startDate = first,
            timeTable = blank.timeTable, updateTime = 0L, tid = "")
        val times = CampusStore.effectiveTimeDetails(original, previous.id)
        val clock = original.timeTables.find { it.id == times.firstOrNull()?.timeTable }
        val newClock = (clock ?: fresh.timeTables.last()).copy(id = blank.timeTable, name = title + "作息")
        val links = original.semesters.toMutableList()
        val prior = links.find { it.tableId == previous.id }
        if (!differentAccount && previousCode < code && original.details.any { it.tableId == previous.id }) {
            links.removeAll { it.tableId == previous.id }
            links.add(prior?.copy(archived = true) ?: SemesterLink(previous.id, previousCode, owner, true))
        }
        links.replaceAll { if (it.owner == owner && it.code < code) it.copy(archived = true) else it }
        links.add(SemesterLink(table.id, code, owner, false))
        val prepared = fresh.copy(
            tables = original.tables + table,
            timeTables = original.timeTables + newClock,
            timeDetails = if (times.isEmpty()) fresh.timeDetails else
                original.timeDetails + times.map { it.copy(timeTable = newClock.id) },
            semesters = links,
        )
        return CampusStore.applyImportedCourses(prepared, table.id,
            incoming.copy(suggestedStartDate = first, inferredTimeDetails = null), false)
    }

    companion object {
        fun detect(data: AppData, incoming: ImportedScheduleCourses, semester: String, account: String,
                   accountChanged: Boolean = false): SemesterDecision {
            val code = SemesterRules.canonical(semester) ?: return SemesterDecision.Skip
            if (account.isBlank() || incoming.edits.isEmpty()) return SemesterDecision.Skip
            val owner = SemesterRules.owner(account)
            val previous = CampusStore.activeTable(data)
            val prior = data.semesters.find { it.tableId == previous.id }
            val other = prior?.let { it.owner != owner } ?: accountChanged
            val old = prior?.code ?: CampusDate.parse(previous.startDate)?.let(SemesterRules::code) ?: code
            val linked = data.semesters.firstOrNull { it.code == code && it.owner == owner }
            // 学校仍返回历史学期时，绝不能走同学期合并，也不倒退到旧表。
            if (data.semesters.any { it.owner == owner && it.code > code }) return SemesterDecision.Skip
            if (linked?.tableId == previous.id) return SemesterDecision.Same
            val existing = data.tables.find { it.id == linked?.tableId }
            if (existing == null && !other) {
                if (prior == null && data.details.none { it.tableId == previous.id }) return SemesterDecision.Same
                if (old > code) return SemesterDecision.Skip
                if (old == code) return SemesterDecision.Same
            }
            return SemesterSwitch(data, incoming, code, owner, old, existing, other)
        }
    }
}
