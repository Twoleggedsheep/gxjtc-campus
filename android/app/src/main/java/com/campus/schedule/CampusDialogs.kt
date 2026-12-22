package com.campus.schedule

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.campus.schedule.core.CampusDate
import com.campus.schedule.core.CampusStore
import com.campus.schedule.core.CourseBean
import com.campus.schedule.core.CourseEdit
import com.campus.schedule.core.TableCompat
import com.campus.schedule.core.TimeDetail
import com.campus.schedule.core.WeekMerge

private val DAY_LABELS = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CourseDetailSheet(
    course: CourseBean,
    selectedWeek: Int,
    timeDetails: List<TimeDetail>,
    onDismiss: () -> Unit,
    onEdit: () -> Unit,
    onDeleteThisWeek: () -> Unit,
    onDeleteAll: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val (startClock, endClock) = CampusStore.courseTimeRange(course, timeDetails)
    val endNode = course.startNode + course.step - 1
    val weekText = WeekMerge.formatSegment(course.startWeek, course.endWeek, course.type)
    val dayText = DAY_LABELS.getOrElse(course.day - 1) { "周${course.day}" }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 22.dp)
                .padding(bottom = 22.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = course.courseName.ifBlank { "未命名课程" },
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
            )

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    DetailInfoRow("上课时间", "$dayText 第${course.startNode}-${endNode}节（$startClock - $endClock）")
                    DetailInfoRow("上课周次", weekText)
                    if (course.room.isNotBlank()) DetailInfoRow("上课教室", course.room)
                    if (course.teacher.isNotBlank()) DetailInfoRow("授课老师", course.teacher)
                    if (course.credit > 0f) DetailInfoRow("课程学分", "${course.credit}")
                    if (course.note.isNotBlank()) DetailInfoRow("课程备注", course.note)
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (course.inWeek(selectedWeek) && course.detailIndex >= 0) {
                    OutlinedButton(
                        onClick = onDeleteThisWeek,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("仅删第${selectedWeek}周")
                    }
                }
                OutlinedButton(
                    onClick = onDeleteAll,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    ),
                ) {
                    Text("删整门课")
                }
            }

            Button(
                onClick = onEdit,
                modifier = Modifier.fillMaxWidth().height(48.dp),
                shape = RoundedCornerShape(14.dp),
            ) {
                Text("编辑这门课程", fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun DetailInfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(64.dp),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
fun CourseEditorDialog(
    initialCourse: CourseBean? = null,
    defaultDay: Int = 1,
    defaultStartNode: Int = 1,
    maxWeek: Int = 20,
    maxNodes: Int = 12,
    onDismiss: () -> Unit,
    onSave: (CourseEdit) -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(initialCourse?.courseName ?: "") }
    var day by rememberSaveable { mutableIntStateOf(initialCourse?.day ?: defaultDay) }
    var startNodeText by rememberSaveable { mutableStateOf((initialCourse?.startNode ?: defaultStartNode).toString()) }
    var endNodeText by rememberSaveable {
        val defaultEnd = if (initialCourse != null) {
            initialCourse.startNode + initialCourse.step - 1
        } else {
            (defaultStartNode + 1).coerceAtMost(maxNodes)
        }
        mutableStateOf(defaultEnd.toString())
    }
    var weeksText by rememberSaveable {
        val initWeeks = if (initialCourse != null) {
            WeekMerge.formatSegmentSpec(initialCourse.startWeek, initialCourse.endWeek, initialCourse.type)
        } else {
            "1-${minOf(16, maxWeek)}"
        }
        mutableStateOf(initWeeks)
    }
    var room by rememberSaveable { mutableStateOf(initialCourse?.room ?: "") }
    var teacher by rememberSaveable { mutableStateOf(initialCourse?.teacher ?: "") }
    var note by rememberSaveable { mutableStateOf(initialCourse?.note ?: "") }
    var errorMsg by rememberSaveable { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initialCourse == null) "添加课程" else "编辑课程") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it; errorMsg = null },
                    label = { Text("课程名称 *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                Text("星期", style = MaterialTheme.typography.labelMedium)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    for (d in 1..7) {
                        FilterChip(
                            selected = day == d,
                            onClick = { day = d },
                            label = { Text(DAY_LABELS[d - 1].removePrefix("周")) },
                        )
                    }
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = startNodeText,
                        onValueChange = { startNodeText = it.filter(Char::isDigit); errorMsg = null },
                        label = { Text("开始节次") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = endNodeText,
                        onValueChange = { endNodeText = it.filter(Char::isDigit); errorMsg = null },
                        label = { Text("结束节次") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                }

                OutlinedTextField(
                    value = weeksText,
                    onValueChange = { weeksText = it; errorMsg = null },
                    label = { Text("周次（如 1-16、1-15单、2-16双、1,3,5）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = room,
                        onValueChange = { room = it },
                        label = { Text("教室") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = teacher,
                        onValueChange = { teacher = it },
                        label = { Text("老师") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                }

                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("备注") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                if (errorMsg != null) {
                    Text(
                        text = errorMsg!!,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                val trimmedName = name.trim()
                val sNode = startNodeText.toIntOrNull()
                val eNode = endNodeText.toIntOrNull()
                val weeks = WeekMerge.parseWeeksSpec(weeksText).takeIf { list -> list.all { it in 1..maxWeek } }.orEmpty()
                when {
                    trimmedName.isEmpty() -> errorMsg = "请填写课程名称"
                    sNode == null || eNode == null || sNode < 1 || eNode < sNode || eNode > maxNodes ->
                        errorMsg = "节次需在 1~$maxNodes 且结束节次不小于开始节次"
                    weeks.isEmpty() -> errorMsg = "周次必须在 1 到 $maxWeek 之间"
                    else -> {
                        onSave(
                            CourseEdit(
                                id = initialCourse?.id ?: 0,
                                day = day,
                                room = room.trim(),
                                teacher = teacher.trim(),
                                startNode = sNode,
                                endNode = eNode,
                                startWeek = weeks.first(),
                                endWeek = weeks.last(),
                                weekList = weeks,
                                type = 0,
                                tableId = initialCourse?.tableId ?: 1,
                                level = initialCourse?.level ?: 0,
                                ownTime = initialCourse?.ownTime ?: false,
                                startTime = initialCourse?.startTime ?: "",
                                endTime = initialCourse?.endTime ?: "",
                                courseNote = initialCourse?.courseNote ?: "",
                                courseName = trimmedName,
                                color = initialCourse?.color ?: "",
                                note = note.trim(),
                                credit = initialCourse?.credit ?: 0f,
                                weekNotes = initialCourse?.weekNotes ?: emptyMap(),
                                source = initialCourse?.source ?: 0,
                                label = initialCourse?.label ?: 4,
                            )
                        )
                    }
                }
            }) {
                Text("保存")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

@Composable
fun TableSettingsDialog(
    table: TableCompat,
    onDismiss: () -> Unit,
    timeDetails: List<TimeDetail>,
    onSave: (String, String, Int, Int, List<TimeDetail>?) -> Unit,
    onPinTodayWidget: () -> Unit,
    onPinWeekWidget: () -> Unit,
) {
    var tableName by rememberSaveable { mutableStateOf(table.tableName) }
    var startDate by rememberSaveable { mutableStateOf(table.startDate) }
    var maxWeekText by rememberSaveable { mutableStateOf(table.maxWeek.toString()) }
    var editClocks by rememberSaveable { mutableStateOf(false) }
    var clockText by rememberSaveable {
        mutableStateOf((1..table.nodes.coerceIn(1,20)).joinToString("\n") { node ->
            timeDetails.find { it.node == node }?.let { it.startTime + "-" + it.endTime } ?: "--:-----:--"
        })
    }
    var nodesText by rememberSaveable { mutableStateOf(table.nodes.toString()) }
    var errorMsg by rememberSaveable { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("课表设置") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = tableName,
                    onValueChange = { tableName = it },
                    label = { Text("课表名称") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = startDate,
                    onValueChange = { startDate = it; errorMsg = null },
                    label = { Text("开学日期（如 2026-9-7）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = maxWeekText,
                        onValueChange = { maxWeekText = it.filter(Char::isDigit); errorMsg = null },
                        label = { Text("总周数") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = nodesText,
                        onValueChange = { nodesText = it.filter(Char::isDigit); errorMsg = null },
                        label = { Text("每日节数") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                }

                TextButton(onClick = { editClocks = !editClocks; errorMsg = null }) {
                    Text(if (editClocks) "取消修改作息" else "编辑每节上课和下课时间")
                }
                if (editClocks) {
                    TextButton(onClick = {
                        val periods = com.campus.schedule.core.SchoolBells.periods
                        val count = nodesText.toIntOrNull()?.coerceIn(1, 20) ?: table.nodes
                        val extra = clockText.lines().drop(periods.size)
                        clockText = (periods.take(count).map { it.first + "-" + it.second } +
                            extra.take((count - periods.size).coerceAtLeast(0))).joinToString("\n")
                        errorMsg = null
                    }) { Text("使用学校默认作息（08:40 开课）") }
                    OutlinedTextField(value = clockText, onValueChange = { clockText = it; errorMsg = null },
                        label = { Text("每节一行，例如 08:40-09:20") },
                        minLines = 3, maxLines = 6, modifier = Modifier.fillMaxWidth())
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                Text(
                    text = "桌面小组件（一键添加）",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold,
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = onPinTodayWidget,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Text("加今日课表")
                    }
                    OutlinedButton(
                        onClick = onPinWeekWidget,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Text("加本周课表")
                    }
                }
                Text(
                    text = "如未弹出确认框，请长按桌面空白处，在小组件列表找到 Campus。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                if (errorMsg != null) {
                    Text(errorMsg!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                val parsedDate = CampusDate.parse(startDate)
                val maxW = maxWeekText.toIntOrNull()
                val nodes = nodesText.toIntOrNull()
                when {
                    parsedDate == null -> errorMsg = "日期格式不对，请用 年-月-日（如 2026-9-7）"
                    maxW == null || maxW !in 1..30 -> errorMsg = "总周数需在 1~30 之间"
                    nodes == null || nodes !in 1..20 -> errorMsg = "每日节数需在 1~20 之间"
                    !editClocks && nodes > table.nodes && nodes > timeDetails.size -> {
                        editClocks = true
                        errorMsg = "请补充新增节次的上课时间"
                    }
                    else -> {
                        val clocks = if (editClocks) runCatching {
                            CampusStore.parseTimes(clockText, nodes, table.timeTable)
                        }.getOrElse { errorMsg = it.message; return@Button } else null
                        onSave(tableName, startDate.trim(), maxW, nodes, clocks)
                    }
                }
            }) {
                Text("保存")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackupSheet(
    onDismiss: () -> Unit,
    onImportFile: (replaceExisting: Boolean) -> Unit,
    onExportWakeUpFile: () -> Unit,
    onExportCsvFile: () -> Unit,
    onCopyBackupText: () -> Unit,
    onImportPastedText: suspend (String, Boolean) -> String?,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedMode by rememberSaveable { mutableIntStateOf(0) } // 0=导入, 1=导出
    var replaceExisting by rememberSaveable { mutableStateOf(false) }
    var showPasteArea by rememberSaveable { mutableStateOf(false) }
    val importScope = rememberCoroutineScope()
    var importing by remember { mutableStateOf(false) }
    var pasteText by remember { mutableStateOf("") }
    var errorMsg by rememberSaveable { mutableStateOf<String?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = "课表导入与导出",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )

            // 极简双段切换条：导入 | 导出
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    SegmentTabButton(
                        title = "导入课表",
                        selected = selectedMode == 0,
                        modifier = Modifier.weight(1f),
                        onClick = { selectedMode = 0 },
                    )
                    SegmentTabButton(
                        title = "导出课表",
                        selected = selectedMode == 1,
                        modifier = Modifier.weight(1f),
                        onClick = { selectedMode = 1 },
                    )
                }
            }

            AnimatedContent(
                targetState = selectedMode,
                transitionSpec = { fadeIn(tween(150)) togetherWith fadeOut(tween(110)) },
                label = "backupMode",
            ) { mode ->
                if (mode == 0) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Button(
                            onClick = { onImportFile(replaceExisting) },
                            modifier = Modifier.fillMaxWidth().height(52.dp),
                            shape = RoundedCornerShape(14.dp),
                        ) {
                            Icon(Icons.Default.FileOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("选择文件导入", fontWeight = FontWeight.SemiBold)
                        }

                        Text(
                            text = "自动识别 .wakeup_schedule、.ics 日历与 .csv 表格",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )

                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { replaceExisting = !replaceExisting }
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "导入前清空当前课表",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium,
                                    )
                                    Text(
                                        text = "开启为覆盖导入，关闭为追加导入",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Switch(
                                    checked = replaceExisting,
                                    onCheckedChange = { replaceExisting = it },
                                )
                            }
                        }

                        // 可折叠粘贴导入区（平时隐藏保持清爽）
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { showPasteArea = !showPasteArea }
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            Icons.Default.Description,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            text = "从文本粘贴导入",
                                            style = MaterialTheme.typography.bodyMedium,
                                        )
                                    }
                                    Icon(
                                        imageVector = if (showPasteArea) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }

                                AnimatedVisibility(
                                    visible = showPasteArea,
                                    enter = expandVertically() + fadeIn(),
                                    exit = shrinkVertically() + fadeOut(),
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp)
                                            .padding(bottom = 14.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        OutlinedTextField(
                                            value = pasteText,
                                            onValueChange = { pasteText = it; errorMsg = null },
                                            placeholder = { Text("粘贴 5 行备份、ICS 或 CSV 内容") },
                                            minLines = 3,
                                            maxLines = 5,
                                            modifier = Modifier.fillMaxWidth(),
                                            shape = RoundedCornerShape(12.dp),
                                        )
                                        if (errorMsg != null) {
                                            Text(
                                                text = errorMsg!!,
                                                color = MaterialTheme.colorScheme.error,
                                                style = MaterialTheme.typography.bodySmall,
                                            )
                                        }
                                        Button(
                                            onClick = {
                                                importing = true
                                                importScope.launch {
                                                    val err = onImportPastedText(pasteText, replaceExisting)
                                                    importing = false
                                                    if (err == null) onDismiss() else errorMsg = err
                                                }
                                            },
                                            enabled = !importing && pasteText.isNotBlank(),
                                            modifier = Modifier.fillMaxWidth(),
                                            shape = RoundedCornerShape(12.dp),
                                        ) {
                                            Text("开始解析导入")
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        ExportActionRow(
                            icon = Icons.Default.SaveAlt,
                            title = "导出 WakeUp 备份文件",
                            subtitle = "生成 .wakeup_schedule，可完整导回 WakeUp",
                            onClick = onExportWakeUpFile,
                        )
                        ExportActionRow(
                            icon = Icons.Default.TableChart,
                            title = "导出 CSV 课表 / 模板",
                            subtitle = "可用 Excel 打开编辑（空课表自动导出模板）",
                            onClick = onExportCsvFile,
                        )
                        ExportActionRow(
                            icon = Icons.Default.ContentCopy,
                            title = "复制 5 行备份到剪贴板",
                            subtitle = "方便直接粘贴发送给其他设备",
                            onClick = onCopyBackupText,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SegmentTabButton(
    title: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (selected) MaterialTheme.colorScheme.surface else Color.Transparent,
        tonalElevation = if (selected) 2.dp else 0.dp,
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
    ) {
        Box(
            modifier = Modifier.fillMaxWidth().padding(vertical = 9.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ExportActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(20.dp),
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(
                imageVector = Icons.Default.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
