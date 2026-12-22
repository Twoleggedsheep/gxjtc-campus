package com.campus.schedule.core

enum class ScheduleLayout { LIST, GRID, SPLIT }

object DisplayPolicy {
    fun overlaps(courses: List<CourseBean>): Boolean = courses.groupBy { it.day }.values.any { day ->
        day.sortedBy { it.startNode }.zipWithNext().any { (a, b) -> a.startNode + a.step > b.startNode }
    }

    fun layout(width: Int, fontScale: Float, overlap: Boolean) = when {
        overlap || width < 350 || fontScale >= 1.3f -> ScheduleLayout.LIST
        width >= 840 -> ScheduleLayout.SPLIT
        else -> ScheduleLayout.GRID
    }

    fun widgetGrid(width: Int, height: Int, scale: Float, nodes: Int, modern: Boolean) =
        width >= 285 && scale <= 1.25f && height >= 84 + nodes * (if (modern) 20 else 24)
}
