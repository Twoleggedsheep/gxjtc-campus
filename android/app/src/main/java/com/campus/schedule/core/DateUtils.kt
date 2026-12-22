package com.campus.schedule.core

import java.time.LocalDate

data class CampusDate(val y: Int, val m: Int, val d: Int) : Comparable<CampusDate> {

    fun daysFromEpoch(): Long {
        val yr = y.toLong() - if (m <= 2) 1L else 0L
        val era = (if (yr >= 0) yr else yr - 399L) / 400L
        val yoe = yr - era * 400L
        val doy = (153L * (m + if (m > 2) -3 else 9) + 2L) / 5L + d - 1L
        val doe = yoe * 365L + yoe / 4L - yoe / 100L + doy
        return era * 146097L + doe - 719468L
    }

    /** 星期几：周一=1 … 周日=7 */
    fun weekday(): Int {
        val rem = Math.floorMod(daysFromEpoch() + 3L, 7L)
        return (rem + 1L).toInt()
    }

    fun addDays(n: Long): CampusDate = fromDaysFromEpoch(daysFromEpoch() + n)

    fun format(): String = String.format("%04d-%02d-%02d", y, m, d)

    override fun compareTo(other: CampusDate): Int =
        daysFromEpoch().compareTo(other.daysFromEpoch())

    companion object {
        private fun isLeap(y: Int): Boolean = (y % 4 == 0 && y % 100 != 0) || y % 400 == 0

        private fun daysInMonth(y: Int, m: Int): Int = when (m) {
            1, 3, 5, 7, 8, 10, 12 -> 31
            4, 6, 9, 11 -> 30
            2 -> if (isLeap(y)) 29 else 28
            else -> 0
        }

        fun fromYmd(y: Int, m: Int, d: Int): CampusDate? {
            if (m !in 1..12) return null
            val dim = daysInMonth(y, m)
            if (d !in 1..dim) return null
            return CampusDate(y, m, d)
        }

        fun parse(s: String): CampusDate? {
            val parts = s.trim().split('-', '/')
            if (parts.size != 3) return null
            val y = parts[0].trim().toIntOrNull() ?: return null
            val m = parts[1].trim().toIntOrNull() ?: return null
            val d = parts[2].trim().toIntOrNull() ?: return null
            return fromYmd(y, m, d)
        }

        fun fromDaysFromEpoch(zIn: Long): CampusDate {
            val z = zIn + 719468L
            val era = (if (z >= 0) z else z - 146096L) / 146097L
            val doe = z - era * 146097L
            val yoe = (doe - doe / 1460L + doe / 36524L - doe / 146096L) / 365L
            val y0 = yoe + era * 400L
            val doy = doe - (365L * yoe + yoe / 4L - yoe / 100L)
            val mp = (5L * doy + 2L) / 153L
            val d = doy - (153L * mp + 2L) / 5L + 1L
            val m = mp + if (mp < 10L) 3L else -9L
            val y = y0 + if (m <= 2L) 1L else 0L
            return CampusDate(y.toInt(), m.toInt(), d.toInt())
        }

        fun daysBetween(a: CampusDate, b: CampusDate): Long =
            b.daysFromEpoch() - a.daysFromEpoch()

        fun today(): CampusDate {
            val now = LocalDate.now()
            return CampusDate(now.year, now.monthValue, now.dayOfMonth)
        }
    }
}

object TimeUtils {
    // 周一为周首，和 dateOfWeekDay、weekDays 互为逆运算。
    fun weekOfLocal(start: CampusDate, date: CampusDate): Int {
        val monday = start.addDays(1L - start.weekday())
        return Math.floorDiv(CampusDate.daysBetween(monday, date), 7L).toInt() + 1
    }

    fun isInClass(now: Int, start: Int, end: Int) = now in start until end

    fun weekOf(startDate: String, date: CampusDate): Int {
        val start = CampusDate.parse(startDate) ?: return 0
        return weekOfLocal(start, date)
    }

    fun dateOfWeekDay(startDate: String, week: Int, day: Int): String {
        val start = CampusDate.parse(startDate) ?: CampusDate(2026, 9, 2)
        val w2 = start.weekday()
        val target = start.addDays(((week - 1) * 7 + (day - w2)).toLong())
        return target.format()
    }

    /** 返回某周 7 天的 (weekday, month, day)，周一开头。 */
    fun weekDays(startDate: String, week: Int): List<Triple<Int, Int, Int>> {
        val start = CampusDate.parse(startDate) ?: CampusDate(2026, 9, 2)
        val w2 = start.weekday()
        val base = start.addDays(((week - 1) * 7 - w2 + 1).toLong())
        return (0 until 7).map { i ->
            val d = base.addDays(i.toLong())
            Triple(d.weekday(), d.m, d.d)
        }
    }

    fun parseHhmm(s: String): Int? {
        val parts = s.trim().split(':')
        if (parts.size != 2) return null
        val h = parts[0].toIntOrNull() ?: return null
        val m = parts[1].toIntOrNull() ?: return null
        if (h !in 0..23 || m !in 0..59) return null
        return h * 60 + m
    }

    fun addMinutesHhmm(s: String, add: Int): String {
        val total = parseHhmm(s) ?: return s
        val wrapped = Math.floorMod(total + add, 24 * 60)
        return String.format("%02d:%02d", wrapped / 60, wrapped % 60)
    }

    fun validTimeRange(start: String, end: String): Boolean {
        val a = parseHhmm(start) ?: return false
        val b = parseHhmm(end) ?: return false
        return a < b
    }
}
