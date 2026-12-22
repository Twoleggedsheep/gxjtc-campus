package com.campus.schedule.core

/** 按实际周次比较，不依赖列表顺序或学校内部 ID。 */
data class ScheduleReview(
    val original: AppData,
    val incoming: ImportedScheduleCourses,
    val semester: String,
    val additions: List<CourseEdit>,
    val conflicts: Int,
    val localOnly: Int,
    val signature: String,
) {
    val dateChanged: Boolean get() = incoming.suggestedStartDate?.let {
        CampusDate.parse(it) != CampusDate.parse(CampusStore.activeTable(original).startDate)
    } ?: false

    fun merge(start: String? = null): AppData {
        val table = CampusStore.activeTable(original)
        require(start == null || CampusDate.parse(start) != null)
        if (additions.isEmpty()) {
            return if (start == null) original else CampusStore.updateTableConfig(original, table.id,
                table.tableName, start, table.maxWeek, table.nodes)
        }
        return CampusStore.applyImportedCourses(original, table.id,
            incoming.copy(edits = additions, suggestedStartDate = start, inferredTimeDetails = null), false)
    }

    companion object {
        private data class Slot(val week: Int, val day: Int, val name: String, val start: Int, val end: Int,
                                val teacher: String, val room: String)
        fun compare(data: AppData, incoming: ImportedScheduleCourses, semester: String): ScheduleReview {
            val table = CampusStore.activeTable(data)
            val local = CampusStore.listCourses(data, table.id).flatMap { c ->
                (1..30).filter { c.inWeek(it) }.map {
                    Slot(it, c.day, c.courseName, c.startNode, c.startNode + c.step - 1, c.teacher, c.room)
                }
            }.toSet()
            val remote = mutableSetOf<Slot>()
            val occupied = local.toMutableSet()
            var conflicts = 0
            val additions = incoming.edits.mapNotNull { edit ->
                val weeks = edit.weekList.ifEmpty { (edit.startWeek..edit.endWeek).toList() }.filter { week ->
                    val s = Slot(week,edit.day,edit.courseName,edit.startNode,edit.endNode,edit.teacher,edit.room)
                    if (!remote.add(s) || s in local) return@filter false
                    val conflict = occupied.any { it.week == week && it.day == s.day &&
                        (it.name == s.name || it.start <= s.end && s.start <= it.end) }
                    if (conflict) conflicts++ else occupied.add(s)
                    !conflict
                }
                if (weeks.isEmpty()) null else edit.copy(weekList = weeks, startWeek = weeks.first(), endWeek = weeks.last())
            }
            val key = listOf(table.id, semester, incoming.suggestedStartDate, remote.map { it.toString() }.sorted()).toString()
            val signature = java.security.MessageDigest.getInstance("SHA-256").digest(key.toByteArray())
                .joinToString("") { "%02x".format(it) }
            return ScheduleReview(data, incoming, semester, additions, conflicts, (local - remote).size, signature)
        }
    }
}
