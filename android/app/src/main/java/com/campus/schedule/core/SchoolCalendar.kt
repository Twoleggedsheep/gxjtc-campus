package com.campus.schedule.core

import java.time.LocalDate
import org.json.JSONObject

/** 只使用有明确周次的日历锚点，不从第一门课推断开学日。 */
object SchoolCalendar {
    private val known = mapOf("26-27-1" to "2026-08-31")
    private val date = """(20\d{2})[-./年](\d{1,2})[-./月](\d{1,2})日?(?!\d)"""
    private val start = Regex("""(?:开学日期?|开学时间|学期开始日期|第一周周一|第1周周一)\s*[:：]?\s*""" + date)
    private val week = Regex("""第\s*(\d{1,2})\s*(?:教学)?周\s*[（(:：]?\s*""" + date)
    private val current = Regex("""(?:当前教学周|当前周次|本周为|今天是|当前为)\s*[:：]?\s*第?\s*(\d{1,2})\s*(?:教学)?周""")
    private val termCode = Regex("""(?<!\d)(?:20)?(\d{2})[-—/](?:20)?(\d{2})[-—/]([12])(?!\d)""")
    private val chineseTerm = Regex("""20(\d{2})[-—/]20(\d{2})\s*学年\s*第?\s*([一二12])\s*学期""")

    private fun monday(d: LocalDate, n: Int = 1) =
        d.minusDays(d.dayOfWeek.value - 1L).minusWeeks(n - 1L)

    private fun parse(m: MatchResult, offset: Int): LocalDate? = runCatching {
        LocalDate.of(m.groupValues[offset].toInt(), m.groupValues[offset+1].toInt(), m.groupValues[offset+2].toInt())
    }.getOrNull()

    private fun matches(d: LocalDate, term: String): Boolean {
        if (term.isBlank()) return true
        if (!termCode.matches(term)) return false
        val year = 2000 + term.take(2).toInt()
        return if (term.endsWith("-1")) d.year == year && d.monthValue in 8..10
            else d.year == year + 1 && d.monthValue in 1..3
    }

    private fun pageCodes(page: String) =
        (termCode.findAll(page) + chineseTerm.findAll(page)).mapNotNull { m ->
            SemesterRules.canonical(m.groupValues.drop(1).joinToString("-").replace("一","1").replace("二","2"))
        }.toSet()

    fun pageSemester(page: String): String? = pageCodes(page).singleOrNull()

    fun suggest(schedule: ImportedScheduleCourses, semester: String = "", page: String = "",
                metadata: JSONObject? = null, today: LocalDate = LocalDate.now()): ImportedScheduleCourses {
        val codes = pageCodes(page)
        val term = semester.ifBlank { codes.singleOrNull().orEmpty() }
        val candidates = mutableSetOf<LocalDate>()
        val values = metadata?.optString("semester", "").orEmpty()
        if (metadata != null && (values.isBlank() || SemesterRules.canonical(values) == term)) {
            for (key in listOf("semester_start_date","semesterStartDate","first_week_start","firstWeekStart","term_start_date")) {
                val raw = metadata.optString(key, "").substringBefore('T').substringBefore(' ')
                Regex(date).matchEntire(raw)?.let { parse(it,1) }?.let { candidates += monday(it) }
            }
        }
        if (codes.isEmpty() || codes.singleOrNull() == term) {
            start.findAll(page).forEach { m -> parse(m,1)?.let { candidates += monday(it) } }
            week.findAll(page).forEach { m ->
                val n = m.groupValues[1].toInt()
                val d = parse(m,2)
                if (n in 1..30 && d != null && d.dayOfWeek.value == 1) candidates += monday(d,n)
            }
            current.findAll(page).forEach { m ->
                val n = m.groupValues[1].toInt()
                if (n in 1..30 && term.isNotBlank()) candidates += monday(today,n)
            }
        }
        val valid = candidates.filter { matches(it,term) }
        if (valid.size > 1) return schedule
        val inferred = valid.singleOrNull()
        val fallback = known[term]
        val value = inferred?.toString() ?: fallback ?: return schedule
        return schedule.copy(suggestedStartDate = value,
            calendarSource = if (inferred != null) "学校课表" else "本学期校历参考")
    }
}
