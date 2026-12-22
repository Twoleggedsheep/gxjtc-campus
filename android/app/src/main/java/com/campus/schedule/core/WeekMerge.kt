package com.campus.schedule.core

data class WeekSegment(
    val startWeek: Int,
    val endWeek: Int,
    /** 0=全周 1=单周 2=双周 */
    val type: Int,
)

object WeekMerge {
    /** 排序去重后按连续段 / 单双周段合并，与 Rust 版及 WakeUp 6.4.0 一致。 */
    fun mergeWeeks(input: List<Int>): List<WeekSegment> {
        val weeks = input.distinct().sorted()
        val out = mutableListOf<WeekSegment>()
        var i = 0
        while (i < weeks.size) {
            val start = weeks[i]
            var end = start
            var j = i + 1
            while (j < weeks.size && weeks[j] == end + 1) {
                end = weeks[j]
                j++
            }
            if (j - i >= 2) {
                out.add(WeekSegment(start, end, 0))
                i = j
                continue
            }
            var altEnd = start
            var k = i + 1
            while (k < weeks.size && weeks[k] == altEnd + 2) {
                altEnd = weeks[k]
                k++
            }
            if (k - i >= 2) {
                val ty = if (start % 2 == 0) 2 else 1
                out.add(WeekSegment(start, altEnd, ty))
                i = k
                continue
            }
            out.add(WeekSegment(start, start, 0))
            i++
        }
        return out
    }

    /** 解析如 "1-16", "1,3,5,7", "1-15单", "2-16双", "1-4,8-12" 的周次字符串。 */
    fun parseWeeksSpec(spec: String): List<Int> {
        val result = mutableListOf<Int>()
        for (raw in spec.split(',', '，', '、', ' ')) {
            val p = raw.trim().replace("周", "")
            if (p.isEmpty()) continue
            val oddOnly = p.endsWith("单")
            val evenOnly = p.endsWith("双")
            val clean = p.removeSuffix("单").removeSuffix("双").trim()
            if ('-' in clean) {
                val parts = clean.split('-', limit = 2)
                val a = parts[0].trim().toIntOrNull() ?: return emptyList()
                val b = parts[1].trim().toIntOrNull() ?: return emptyList()
                val lo = minOf(a, b)
                val hi = maxOf(a, b)
                if (lo < 1 || hi > 30) return emptyList()
                for (w in lo..hi) {
                    if (oddOnly && w % 2 == 0) continue
                    if (evenOnly && w % 2 != 0) continue
                    result.add(w)
                }
            } else {
                val w = clean.toIntOrNull() ?: return emptyList()
                if (w !in 1..30) return emptyList()
                result.add(w)
            }
        }
        return result.distinct().sorted()
    }

    fun expandEditToDetails(edit: CourseEdit): List<CourseDetail> {
        val segments = if (edit.weekList.isEmpty()) {
            listOf(WeekSegment(edit.startWeek, edit.endWeek, edit.type))
        } else {
            mergeWeeks(edit.weekList)
        }
        val step = (edit.endNode - edit.startNode + 1).coerceAtLeast(1)
        return segments.map { s ->
            CourseDetail(
                id = edit.id,
                day = edit.day,
                room = edit.room,
                teacher = edit.teacher,
                startNode = edit.startNode,
                step = step,
                startWeek = s.startWeek,
                endWeek = s.endWeek,
                type = s.type,
                tableId = edit.tableId,
                level = edit.level,
                ownTime = edit.ownTime,
                startTime = edit.startTime,
                endTime = edit.endTime,
                courseNote = edit.courseNote,
                weekNotes = edit.weekNotes,
                source = edit.source,
                label = edit.label,
            )
        }
    }

    fun formatSegment(startWeek: Int, endWeek: Int, type: Int): String = when (type) {
        1 -> "${startWeek}-${endWeek}单周"
        2 -> "${startWeek}-${endWeek}双周"
        else -> if (startWeek == endWeek) "第${startWeek}周" else "${startWeek}-${endWeek}周"
    }

    fun formatSegmentSpec(startWeek: Int, endWeek: Int, type: Int): String = when (type) {
        1 -> "${startWeek}-${endWeek}单"
        2 -> "${startWeek}-${endWeek}双"
        else -> if (startWeek == endWeek) "$startWeek" else "${startWeek}-${endWeek}"
    }
}
