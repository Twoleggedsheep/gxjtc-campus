package com.campus.schedule.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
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
import com.campus.schedule.BuildConfig
import com.campus.schedule.CampusUiState

@Composable
fun CampusSettingsView(
    state: CampusUiState,
    onSelectTable: (Int?) -> Unit,
    onUndo: () -> Unit,
    onSelectTheme: (String) -> Unit,
    onToggleAutoSyncOnLaunch: (Boolean) -> Unit,
    onOneClickFetch: () -> Unit,
    onOpenTableSettings: () -> Unit,
    onOpenBackupSheet: () -> Unit,
    onPinTodayWidget: () -> Unit,
    onPinWeekWidget: () -> Unit,
    onPinNextClassWidget: () -> Unit,
    onRecordPowerManual: (Float, String, String) -> Unit,
    onClearCookies: () -> Unit,
    onCheckUpdate: () -> Unit,
) {
    var pickTable by remember { mutableStateOf(false) }
    var showPowerDialog by remember { mutableStateOf(false) }

    if (pickTable) AlertDialog(
        onDismissRequest = { pickTable = false },
        title = { Text("我的课表") },
        text = {
            LazyColumn {
                items(state.data.tables.size) { index ->
                    val table = state.data.tables[index]
                    TextButton(onClick = { pickTable = false; onSelectTable(table.id) }) {
                        Text((if (table.id == state.activeTable.id) "✓ " else "") + table.tableName + " · " + table.startDate +
                            if (state.data.semesters.any { it.tableId == table.id && it.archived }) "（已归档）" else "")
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { pickTable = false; onSelectTable(null) }) { Text("新建空白课表") } },
        dismissButton = { TextButton(onClick = { pickTable = false }) { Text("关闭") } }
    )
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // 1. 6 套主题色切换（仿 newclass 个性化）
        item {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = "主题配色（浅色 / OLED 暗黑自动跟随系统）",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        CampusThemes.ALL.forEach { preset ->
                            val selected = preset.id == state.extras.themeId
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onSelectTheme(preset.id) }
                                    .padding(4.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .background(preset.swatch)
                                        .then(
                                            if (selected) Modifier.border(2.5.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                                            else Modifier
                                        ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (selected) {
                                        Icon(
                                            imageVector = Icons.Default.Check,
                                            contentDescription = "当前主题",
                                            tint = Color.White,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                                Text(
                                    text = preset.name,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                )
                            }
                        }
                    }
                }
            }
        }

        // 2. 实时抓取与课表数据
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.48f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Default.Sync,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(21.dp),
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("打开软件自动实时刷新", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                            Text(
                                text = "启动时刷新校园数据，发现新学期后提醒你确认切换",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = state.extras.autoSyncOnLaunch,
                            onCheckedChange = onToggleAutoSyncOnLaunch,
                        )
                    }
                }
                SettingsRowCard(
                    icon = Icons.Default.Sync,
                    title = if (state.isAutoFetching) "正在一键抓取中..." else "立即一键抓取全部校园数据",
                    subtitle = state.extras.lastFullSyncAt.takeIf { it.isNotBlank() }?.let { "上次抓取：$it" }
                        ?: "同步天气、宿舍电量、课表、成绩、请假进度",
                    onClick = { if (!state.isAutoFetching) onOneClickFetch() },
                )
                SettingsRowCard(
                    icon = Icons.Default.CalendarMonth,
                    title = "切换或新建课表",
                    subtitle = "当前使用 " + state.activeTable.tableName + "，桌面组件同步切换",
                    onClick = { pickTable = true },
                )
                SettingsRowCard(
                    icon = Icons.Default.CalendarMonth,
                    title = "课表与开学日期设置",
                    subtitle = "${state.activeTable.tableName} · 开学 ${state.activeTable.startDate} · 共 ${state.activeTable.maxWeek} 周",
                    onClick = onOpenTableSettings,
                )
                SettingsRowCard(
                    icon = Icons.Default.SwapHoriz,
                    title = "课表导入与导出",
                    subtitle = "支持 WakeUp 备份、.ics 日历与 .csv 表格",
                    onClick = onOpenBackupSheet,
                )
                SettingsRowCard(
                    icon = Icons.Default.SwapHoriz,
                    title = "恢复上一版课表",
                    subtitle = "撤销最近一次课程或学期变更",
                    onClick = onUndo,
                )
                SettingsRowCard(
                    icon = Icons.Default.Bolt,
                    title = "手动记录宿舍电量",
                    subtitle = state.extras.powerHistory.lastOrNull()?.let {
                        "最近：${it.value}${it.unit}（${it.dateLabel}），首页自动绘趋势折线"
                    } ?: "记一笔剩余电量，首页自动展示变化趋势",
                    onClick = { showPowerDialog = true },
                )
            }
        }

        // 3. 桌面小组件中心（3 款）
        item {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Widgets,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "桌面小组件（2×2 起步，放到桌面可自由拉大）",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = onPinNextClassWidget,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 10.dp),
                        ) {
                            Text("下一节", style = MaterialTheme.typography.labelMedium)
                        }
                        OutlinedButton(
                            onClick = onPinTodayWidget,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 10.dp),
                        ) {
                            Text("今日课表", style = MaterialTheme.typography.labelMedium)
                        }
                        OutlinedButton(
                            onClick = onPinWeekWidget,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 10.dp),
                        ) {
                            Text("本周课表", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                    Text(
                        text = "如果无法直接添加，请长按桌面空白处，打开小组件列表，找到 Campus。部分桌面也可双指捏合进入编辑模式。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        // 4. 登录缓存与版本信息
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SettingsRowCard(
                    icon = Icons.Default.CleaningServices,
                    title = "退出并清除校园数据",
                    subtitle = "清除成绩、宿舍和流程缓存，保留课表和待办",
                    onClick = onClearCookies,
                )
                SettingsRowCard(
                    icon = Icons.Default.SystemUpdate,
                    title = when {
                        state.update.checking -> "正在检查 GitHub 最新版本..."
                        state.update.available != null -> "发现新版本 ${state.update.available.tagName}"
                        else -> "检查应用更新"
                    },
                    subtitle = when {
                        state.update.available != null -> "当前 v${BuildConfig.VERSION_NAME} · 点此一键下载更新"
                        state.update.autoRemindMuted -> "当前 v${BuildConfig.VERSION_NAME} · 自动提醒已关闭，点此手动检查"
                        else -> "当前 v${BuildConfig.VERSION_NAME} · 从 GitHub 检查最新版"
                    },
                    onClick = { if (!state.update.checking) onCheckUpdate() },
                )
                Text(
                    text = "Campus v${BuildConfig.VERSION_NAME} · 广西交职院 · 校园版",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp, start = 6.dp, bottom = 16.dp),
                )
            }
        }
    }

    if (showPowerDialog) {
        ManualPowerDialog(
            initialRoom = state.extras.dormRoom,
            onDismiss = { showPowerDialog = false },
            onSave = { value, unit, room ->
                onRecordPowerManual(value, unit, room)
                showPowerDialog = false
            },
        )
    }
}

@Composable
private fun SettingsRowCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.48f),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(21.dp),
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(text = title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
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

@Composable
private fun ManualPowerDialog(
    initialRoom: String,
    onDismiss: () -> Unit,
    onSave: (Float, String, String) -> Unit,
) {
    var room by remember { mutableStateOf(initialRoom) }
    var valueText by remember { mutableStateOf("") }
    var unit by remember { mutableStateOf("度") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("记录宿舍电量") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = room,
                    onValueChange = { room = it },
                    label = { Text("宿舍号（可选，如 5栋302）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = valueText,
                    onValueChange = { valueText = it.filter { c -> c.isDigit() || c == '.' } },
                    label = { Text("当前剩余电量 / 余额 *") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { unit = "度" },
                        modifier = Modifier.weight(1f),
                    ) { Text(if (unit == "度") "✓ 度（kWh）" else "度（kWh）") }
                    OutlinedButton(
                        onClick = { unit = "元" },
                        modifier = Modifier.weight(1f),
                    ) { Text(if (unit == "元") "✓ 元" else "元") }
                }
            }
        },
        confirmButton = {
            val parsed = valueText.toFloatOrNull()
            Button(
                onClick = { if (parsed != null) onSave(parsed, unit, room) },
                enabled = parsed != null,
            ) { Text("保存") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}
