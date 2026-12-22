package com.campus.schedule.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.EventNote
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CheckCircleOutline
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.campus.schedule.CampusUiState
import com.campus.schedule.core.CampusStore
import com.campus.schedule.core.CampusWeatherInfo
import com.campus.schedule.core.CourseBean
import com.campus.schedule.core.PowerReading
import com.campus.schedule.core.TimeDetail
import com.campus.schedule.core.TimeUtils
import com.campus.schedule.core.WeekMerge

private val WEEKDAY_CN = listOf("一", "二", "三", "四", "五", "六", "日")
private val CARD_PALETTE = listOf(
    Color(0xFFDBEAFE) to Color(0xFF1E3A8A),
    Color(0xFFD1FAE5) to Color(0xFF065F46),
    Color(0xFFFEF3C7) to Color(0xFF92400E),
    Color(0xFFFCE7F3) to Color(0xFF9D174D),
    Color(0xFFEDE9FE) to Color(0xFF5B21B6),
    Color(0xFFCFFAFE) to Color(0xFF155E75),
    Color(0xFFFFEDD5) to Color(0xFF9A3412),
    Color(0xFFE0E7FF) to Color(0xFF3730A3),
)

@Composable
fun TodayCockpitView(
    state: CampusUiState,
    nowMinutes: Int,
    weather: CampusWeatherInfo?,
    onCourseClick: (CourseBean) -> Unit,
    onOneClickFetch: () -> Unit,
    onOpenPortalLogin: () -> Unit,
    onOpenDormPower: () -> Unit,
    onOpenStudyTasks: () -> Unit,
    onOpenLeavePage: () -> Unit,
    onOpenNetworkRepair: () -> Unit = {},
) {
    val todayCourses = state.todayCourses
    val tomorrowCourses = state.tomorrowCourses
    val timeDetails = state.timeDetails
    val weekdayText = "周" + WEEKDAY_CN.getOrElse(state.today.weekday() - 1) { "" }

    val activeCourse = todayCourses.firstOrNull { c ->
        val (s, e) = CampusStore.courseTimeRange(c, timeDetails)
        val sm = TimeUtils.parseHhmm(s)
        val em = TimeUtils.parseHhmm(e)
        sm != null && em != null && TimeUtils.isInClass(nowMinutes, sm, em)
    }
    val nextCourse = todayCourses.firstOrNull { c ->
        val (s, _) = CampusStore.courseTimeRange(c, timeDetails)
        val sm = TimeUtils.parseHhmm(s)
        sm != null && nowMinutes < sm
    }

    val pendingTaskCount = state.extras.tasks.count { !it.done }
    val powerHistory = state.extras.powerHistory
    val latestPower = powerHistory.lastOrNull()
    val grades = state.extras.grades
    val latestLeave = state.extras.leaves.firstOrNull()
    val latestRepair = state.extras.repairs.firstOrNull()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // 1. 顶部倒计时英雄卡
        item {
            CountdownHeroCard(
                dateText = "${state.today.m}月${state.today.d}日 $weekdayText · 第 ${state.currentWeek} 周",
                activeCourse = activeCourse,
                nextCourse = nextCourse,
                todayTotal = todayCourses.size,
                tomorrowTotal = tomorrowCourses.size,
                nowMinutes = nowMinutes,
                timeDetails = timeDetails,
                onClickCourse = onCourseClick,
            )
        }

        // 2. 实时抓取状态条 + 「一键抓取」按钮
        item {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = state.autoFetchStatus ?: "校园实时数据同步",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = when {
                                    state.isAutoFetching -> "实时同步天气、电量、课表、成绩、请假与报修"
                                    state.extras.lastFullSyncAt.isNotBlank() -> "上次全量同步：${state.extras.lastFullSyncAt} · 切回自动刷新"
                                    else -> "点右侧按钮一键同步天气、电量、课表、成绩、报修"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Button(
                            onClick = onOneClickFetch,
                            enabled = !state.isAutoFetching,
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        ) {
                            if (state.isAutoFetching) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                )
                                Spacer(Modifier.width(6.dp))
                                Text("抓取中", style = MaterialTheme.typography.labelMedium)
                            } else {
                                Icon(Icons.Default.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(5.dp))
                                Text("一键抓取", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    // 6 项全量实时同步状态一览
                    val syncItems = listOf("天气","电量","课表","成绩","请假","报修").map { it to (it in state.fresh) }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        syncItems.forEach { (label, synced) ->
                            Text(
                                text = if (synced) "$label✓" else "$label·",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (synced) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (synced) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                            )
                        }
                    }

                    if (state.needsPortalLogin && !state.isAutoFetching) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "一站式登录态已过期，登一次即可自动静默抓取",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(
                                onClick = onOpenPortalLogin,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            ) {
                                Text("去登录", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }

        // 3. 南宁校园天气与上课建议条
        if (weather != null) {
            item {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Default.WbSunny,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = "南宁 ${weather.tempC}°C ${weather.summary}（${weather.minC}°~${weather.maxC}°）· ${weather.advice}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }

        // 4. 校园简报双卡：宿舍电量趋势 + 学习待办
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(16.dp))
                        .clickable(onClick = onOpenDormPower),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Bolt,
                                contentDescription = null,
                                tint = Color(0xFFD97706),
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = state.extras.dormRoom.takeIf { it.isNotBlank() }?.let { "宿舍 · $it" } ?: "宿舍剩余电量",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (latestPower != null) {
                            Text(
                                text = "${formatPower(latestPower.value)} ${latestPower.unit}",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = if (latestPower.value < 10f) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                            )
                            if (powerHistory.size >= 2) {
                                MiniPowerSparkline(
                                    readings = powerHistory.takeLast(7),
                                    lineColor = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.fillMaxWidth().height(24.dp),
                                )
                            } else {
                                val subText = when {
                                    state.extras.lastPowerMeterTime.isNotBlank() ->
                                        "抄表 ${state.extras.lastPowerMeterTime.substringAfter('/').take(11)}"
                                    state.extras.hasBoundDorm ->
                                        "已绑定 · 一键自动秒查"
                                    else ->
                                        "点此选一次房间自动绑定"
                                }
                                Text(
                                    text = subText,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        } else {
                            Text(
                                text = "未绑定宿舍",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = "点此选一次宿舍即可免登录秒查",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(16.dp))
                        .clickable(onClick = onOpenStudyTasks),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.CheckCircleOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = "学习待办",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Text(
                            text = if (pendingTaskCount == 0) "全部完成" else "$pendingTaskCount 项待办",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                        )
                        val firstPending = state.extras.tasks.firstOrNull { !it.done }
                        Text(
                            text = firstPending?.title ?: "点此添加作业或复习计划",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }

        // 5. 若已同步成绩、请假或网络报修进度，直接展示在驾驶舱
        if (grades.isNotEmpty() || latestLeave != null || latestRepair != null) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (grades.isNotEmpty() || latestLeave != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            if (grades.isNotEmpty()) {
                                val numericScores = grades.mapNotNull { it.score.toFloatOrNull() }
                                val avgText = if (numericScores.isNotEmpty()) {
                                    String.format("均分 %.1f", numericScores.average())
                                } else {
                                    "共 ${grades.size} 门"
                                }
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable(onClick = onOpenStudyTasks),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Assessment,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "成绩 · ${grades.size} 门",
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.SemiBold,
                                            )
                                            Text(
                                                text = avgText,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                }
                            }
                            if (latestLeave != null) {
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable(onClick = onOpenLeavePage),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.EventNote,
                                            contentDescription = null,
                                            tint = Color(0xFF059669),
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "请假 · ${latestLeave.status}",
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Text(
                                                text = latestLeave.timeRange.ifBlank { latestLeave.title },
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (latestRepair != null) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable(onClick = onOpenNetworkRepair),
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Build,
                                    contentDescription = null,
                                    tint = Color(0xFFC2410C),
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "网络报修 · ${latestRepair.status}",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = listOfNotNull(
                                            latestRepair.title.takeIf { it.isNotBlank() },
                                            latestRepair.timeRange.takeIf { it.isNotBlank() },
                                        ).joinToString(" · "),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 6. 今日全部课程
        if (todayCourses.isNotEmpty()) {
            item {
                Text(
                    text = "今日课程（共 ${todayCourses.size} 节）",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp, start = 4.dp),
                )
            }
            items(todayCourses, key = { "today-${it.id}-${it.detailIndex}" }) { course ->
                val (startClock, endClock) = CampusStore.courseTimeRange(course, timeDetails)
                val sMin = TimeUtils.parseHhmm(startClock)
                val eMin = TimeUtils.parseHhmm(endClock)
                val status = when {
                    sMin != null && eMin != null && TimeUtils.isInClass(nowMinutes, sMin, eMin) -> "正在上课"
                    sMin != null && nowMinutes < sMin -> "即将上课"
                    eMin != null && nowMinutes >= eMin -> "已结束"
                    else -> null
                }
                DashboardCourseCard(
                    course = course,
                    timeDetails = timeDetails,
                    showWeekday = false,
                    statusBadge = status,
                    onClick = { onCourseClick(course) },
                )
            }
        }

        // 7. 明日课表预告
        item {
            val tomorrowDate = state.today.addDays(1)
            val tmDayChar = WEEKDAY_CN.getOrElse(tomorrowDate.weekday() - 1) { "" }
            Text(
                text = "明日预告 · ${tomorrowDate.m}月${tomorrowDate.d}日 周$tmDayChar（${tomorrowCourses.size} 节）",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp, start = 4.dp),
            )
        }
        if (tomorrowCourses.isEmpty()) {
            item {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "明天没有课，可以睡个懒觉或自由安排 ✨",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
        } else {
            items(tomorrowCourses, key = { "tm-${it.id}-${it.detailIndex}" }) { course ->
                DashboardCourseCard(
                    course = course,
                    timeDetails = timeDetails,
                    showWeekday = false,
                    statusBadge = null,
                    onClick = { onCourseClick(course) },
                )
            }
        }
    }
}

@Composable
private fun CountdownHeroCard(
    dateText: String,
    activeCourse: CourseBean?,
    nextCourse: CourseBean?,
    todayTotal: Int,
    tomorrowTotal: Int,
    nowMinutes: Int,
    timeDetails: List<TimeDetail>,
    onClickCourse: (CourseBean) -> Unit,
) {
    val targetCourse = activeCourse ?: nextCourse
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .clickable(enabled = targetCourse != null) { targetCourse?.let(onClickCourse) },
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Schedule,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = dateText,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                )
            }

            when {
                activeCourse != null -> {
                    val (s, e) = CampusStore.courseTimeRange(activeCourse, timeDetails)
                    val sm = TimeUtils.parseHhmm(s) ?: nowMinutes
                    val em = TimeUtils.parseHhmm(e) ?: (nowMinutes + com.campus.schedule.core.SchoolBells.MINUTES)
                    val leftMin = (em - nowMinutes).coerceAtLeast(0)
                    val progress = if (em > sm) ((nowMinutes - sm).toFloat() / (em - sm)).coerceIn(0f, 1f) else 0f

                    Text(
                        text = "正在上课 · ${activeCourse.courseName}",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "距离下课还有 ${formatDuration(leftMin)}  |  $s-$e" +
                            if (activeCourse.room.isNotBlank()) " · @${activeCourse.room}" else "",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.9f),
                    )
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                    )
                }

                nextCourse != null -> {
                    val (s, e) = CampusStore.courseTimeRange(nextCourse, timeDetails)
                    val sm = TimeUtils.parseHhmm(s) ?: nowMinutes
                    val waitMin = (sm - nowMinutes).coerceAtLeast(0)

                    Text(
                        text = "下一节 · ${nextCourse.courseName}",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "距离上课还有 ${formatDuration(waitMin)}  |  $s-$e" +
                            if (nextCourse.room.isNotBlank()) " · @${nextCourse.room}" else "",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.9f),
                    )
                }

                todayTotal > 0 -> {
                    Text(
                        text = "今日课程已全部结束 🎉",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    Text(
                        text = if (tomorrowTotal > 0) "今天上了 $todayTotal 节课，明天还有 $tomorrowTotal 节课" else "今天上了 $todayTotal 节课，明天没有课",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                    )
                }

                else -> {
                    Text(
                        text = "今天没有课 ✨",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    Text(
                        text = if (tomorrowTotal > 0) "好好放松或自习吧，明天有 $tomorrowTotal 节课" else "今明两天都没有课，自由安排吧！",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                    )
                }
            }
        }
    }
}

@Composable
private fun MiniPowerSparkline(
    readings: List<PowerReading>,
    lineColor: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        if (readings.size < 2) return@Canvas
        val minVal = readings.minOf { it.value }
        val maxVal = readings.maxOf { it.value }
        val span = (maxVal - minVal).takeIf { it > 0.01f } ?: 1f
        val stepX = size.width / (readings.size - 1).toFloat()
        val path = Path()
        readings.forEachIndexed { idx, r ->
            val x = idx * stepX
            val normY = (r.value - minVal) / span
            val y = size.height - normY * (size.height - 6f) - 3f
            if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
            drawCircle(color = lineColor, radius = 3.2f, center = Offset(x, y))
        }
        drawPath(path = path, color = lineColor, style = Stroke(width = 3f, cap = StrokeCap.Round))
    }
}

@Composable
fun DashboardCourseCard(
    course: CourseBean,
    timeDetails: List<TimeDetail>,
    showWeekday: Boolean,
    statusBadge: String?,
    onClick: () -> Unit,
) {
    val (startClock, endClock) = CampusStore.courseTimeRange(course, timeDetails)
    val endNode = course.startNode + course.step - 1
    val weekText = WeekMerge.formatSegment(course.startWeek, course.endWeek, course.type)
    val dayPrefix = if (showWeekday) "周${WEEKDAY_CN.getOrElse(course.day - 1) { "" }} · " else ""
    val (accentBg, accentFg) = CARD_PALETTE[Math.floorMod(course.id, CARD_PALETTE.size)]

    Card(
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .width(5.dp)
                    .height(46.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(accentFg)
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = course.courseName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (statusBadge != null) {
                        val badgeColor = when (statusBadge) {
                            "正在上课" -> MaterialTheme.colorScheme.primary
                            "即将上课" -> MaterialTheme.colorScheme.tertiary
                            else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                        }
                        Text(
                            text = statusBadge,
                            style = MaterialTheme.typography.labelSmall,
                            color = badgeColor,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
                Text(
                    text = "${dayPrefix}第${course.startNode}-${endNode}节 ($startClock-$endClock) · $weekText",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                val meta = listOfNotNull(
                    course.room.takeIf { it.isNotBlank() }?.let { "教室 $it" },
                    course.teacher.takeIf { it.isNotBlank() }?.let { "老师 $it" },
                ).joinToString("  |  ")
                if (meta.isNotBlank()) {
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(accentBg)
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Text(
                    text = "${course.startNode}-${endNode}节",
                    color = accentFg,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

private fun formatDuration(minutes: Int): String = when {
    minutes < 60 -> "$minutes 分钟"
    minutes % 60 == 0 -> "${minutes / 60} 小时"
    else -> "${minutes / 60} 小时 ${minutes % 60} 分钟"
}

private fun formatPower(v: Float): String =
    String.format("%.2f", v).trimEnd('0').trimEnd('.')
