package com.campus.schedule.portal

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.EventNote
import androidx.compose.material.icons.automirrored.filled.FactCheck
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.RateReview
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.campus.schedule.CampusUiState

@Composable
fun CampusServicesView(
    state: CampusUiState,
    onOneClickFetch: () -> Unit,
    onOpenService: (PortalService) -> Unit,
    onClearCookies: () -> Unit,
) {
    val latestPower = state.extras.powerHistory.lastOrNull()
    val gradesCount = state.extras.grades.size
    val latestLeave = state.extras.leaves.firstOrNull()
    val latestRepair = state.extras.repairs.firstOrNull()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // 顶部一站式平台英雄卡 + 一键全量抓取按钮
        item {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.primary),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Default.AccountBalance,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = CampusPortalCatalog.SCHOOL_NAME,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                            val noticeSuffix = buildList {
                                if (state.extras.pendingWorkflowCount > 0) add("待办 ${state.extras.pendingWorkflowCount}")
                                if (state.extras.unreadNoticeCount > 0) add("未读 ${state.extras.unreadNoticeCount}")
                            }.joinToString(" · ").takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty()
                            Text(
                                text = state.autoFetchStatus
                                    ?: state.extras.lastFullSyncAt.takeIf { it.isNotBlank() }?.let { "上次全量同步：$it$noticeSuffix" }
                                    ?: state.lastSyncLabel?.let { "上次同步课表：$it" }
                                    ?: "登录一次，全量实时同步课表、成绩、电量、请假与报修",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Button(
                            onClick = onOneClickFetch,
                            enabled = !state.isAutoFetching,
                            modifier = Modifier.weight(1f).height(44.dp),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            if (state.isAutoFetching) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                )
                                Spacer(Modifier.width(6.dp))
                                Text("同步中...", fontWeight = FontWeight.SemiBold)
                            } else {
                                Icon(Icons.Default.Sync, contentDescription = null, modifier = Modifier.size(17.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("一键全量抓取", fontWeight = FontWeight.SemiBold)
                            }
                        }
                        OutlinedButton(
                            onClick = { onOpenService(CampusPortalCatalog.HOME_SERVICE) },
                            modifier = Modifier.weight(1f).height(44.dp),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Icon(Icons.Default.Public, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (state.needsPortalLogin) "先登录一站式" else "一站式首页")
                        }
                    }
                }
            }
        }

        // 核心 6 项高频服务（2×3 整齐网格，含网络报修）
        item {
            Text(
                text = "常用校园服务（自动实时同步）",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }

        item {
            val primary = CampusPortalCatalog.PRIMARY_SERVICES
            val gradesSubtitle = if (gradesCount > 0) {
                "已同步 $gradesCount 门 · ${state.extras.lastGradesSyncAt.ifBlank { "点此查看" }}"
            } else {
                primary[0].subtitle
            }
            val powerSubtitle = if (latestPower != null) {
                val roomPrefix = state.extras.dormRoom.takeIf { it.isNotBlank() }?.let { "$it · " }.orEmpty()
                "${roomPrefix}余 ${latestPower.value}${latestPower.unit}"
            } else {
                primary[1].subtitle
            }
            val leaveSubtitle = if (latestLeave != null) {
                "最新：${latestLeave.status} · ${latestLeave.timeRange.ifBlank { latestLeave.title }}"
            } else {
                primary[2].subtitle
            }
            val repairSubtitle = if (latestRepair != null) {
                "最新：${latestRepair.status} · ${latestRepair.timeRange.ifBlank { latestRepair.title }}"
            } else {
                primary[3].subtitle
            }
            val scheduleSubtitle = state.lastSyncLabel?.let { "已同步 · $it" } ?: primary[5].subtitle

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    PrimaryServiceCard(
                        title = primary[0].title,
                        subtitle = gradesSubtitle,
                        icon = Icons.Default.Assessment,
                        iconBg = Color(0xFFDBEAFE),
                        iconFg = Color(0xFF1D4ED8),
                        modifier = Modifier.weight(1f),
                        onClick = { onOpenService(primary[0]) },
                    )
                    PrimaryServiceCard(
                        title = primary[1].title,
                        subtitle = powerSubtitle,
                        icon = Icons.Default.Bolt,
                        iconBg = Color(0xFFFEF3C7),
                        iconFg = Color(0xFFB45309),
                        modifier = Modifier.weight(1f),
                        onClick = { onOpenService(primary[1]) },
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    PrimaryServiceCard(
                        title = primary[2].title,
                        subtitle = leaveSubtitle,
                        icon = Icons.AutoMirrored.Filled.EventNote,
                        iconBg = Color(0xFFD1FAE5),
                        iconFg = Color(0xFF047857),
                        modifier = Modifier.weight(1f),
                        onClick = { onOpenService(primary[2]) },
                    )
                    PrimaryServiceCard(
                        title = primary[3].title,
                        subtitle = repairSubtitle,
                        icon = Icons.Default.Build,
                        iconBg = Color(0xFFFFEDD5),
                        iconFg = Color(0xFFC2410C),
                        modifier = Modifier.weight(1f),
                        onClick = { onOpenService(primary[3]) },
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    PrimaryServiceCard(
                        title = primary[4].title,
                        subtitle = primary[4].subtitle,
                        icon = Icons.Default.School,
                        iconBg = Color(0xFFEDE9FE),
                        iconFg = Color(0xFF6D28D9),
                        modifier = Modifier.weight(1f),
                        onClick = { onOpenService(primary[4]) },
                    )
                    PrimaryServiceCard(
                        title = primary[5].title,
                        subtitle = scheduleSubtitle,
                        icon = Icons.Default.CalendarMonth,
                        iconBg = Color(0xFFCFFAFE),
                        iconFg = Color(0xFF0E7490),
                        modifier = Modifier.weight(1f),
                        onClick = { onOpenService(primary[5]) },
                    )
                }
            }
        }

        // 更多校内应用
        item {
            Text(
                text = "更多校内应用",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp, start = 4.dp),
            )
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                CampusPortalCatalog.EXTRA_SERVICES.forEach { svc ->
                    val icon = when (svc.id) {
                        "repair_web" -> Icons.Default.Build
                        "course_select" -> Icons.AutoMirrored.Filled.MenuBook
                        "attendance" -> Icons.AutoMirrored.Filled.FactCheck
                        else -> Icons.Default.RateReview
                    }
                    ExtraServiceRow(
                        service = svc,
                        icon = icon,
                        onClick = { onOpenService(svc) },
                    )
                }
            }
        }

        // 登录会话清理
        item {
            Box(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                TextButton(onClick = onClearCookies) {
                    Icon(
                        imageVector = Icons.Default.CleaningServices,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("切换账号 / 清除校园登录缓存", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
private fun PrimaryServiceCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    iconBg: Color,
    iconFg: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(iconBg),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconFg,
                    modifier = Modifier.size(22.dp),
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun ExtraServiceRow(
    service: PortalService,
    icon: ImageVector,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = service.title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = service.subtitle,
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
