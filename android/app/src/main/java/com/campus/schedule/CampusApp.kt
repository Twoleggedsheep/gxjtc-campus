package com.campus.schedule

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.HapticFeedbackConstants
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalDensity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.campus.schedule.core.DisplayPolicy
import com.campus.schedule.core.ScheduleLayout
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerSnapDistance
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Today
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.campus.schedule.core.AppUpdater
import com.campus.schedule.core.CampusImporters
import com.campus.schedule.core.CampusStore
import com.campus.schedule.core.CourseBean
import com.campus.schedule.core.TimeDetail
import com.campus.schedule.core.TimeUtils
import com.campus.schedule.portal.CampusPortalCatalog
import com.campus.schedule.portal.CampusServicesView
import com.campus.schedule.portal.PortalService
import com.campus.schedule.portal.PortalWebScreen
import com.campus.schedule.portal.clearPortalCookies
import com.campus.schedule.ui.CampusSettingsView
import com.campus.schedule.ui.CampusStudyView
import com.campus.schedule.ui.TodayCockpitView
import com.campus.schedule.widget.CampusWidgetUpdater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import java.time.LocalTime

private val WEEKDAY_SHORT = listOf("一", "二", "三", "四", "五", "六", "日")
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CampusApp(viewModel: CampusViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()

    fun crispTick() {
        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
    }

    // 仿 newclass 5 栏导航：0=今日, 1=课表, 2=学习, 3=校园, 4=设置
    var currentTab by rememberSaveable { mutableIntStateOf(0) }
    var activePortalService by viewModel.portal
    var showWeekPicker by rememberSaveable { mutableStateOf(false) }
    var inspectWeek by rememberSaveable { mutableIntStateOf(0) }
    var confirmClear by remember { mutableStateOf(false) }
    var confirmUndo by remember { mutableStateOf(false) }
    var inspectingCourse by viewModel.inspection
    var editingCourse by viewModel.editor
    var showAddDialog by rememberSaveable { mutableStateOf(false) }
    var addDefaultDay by rememberSaveable { mutableIntStateOf(1) }
    var addDefaultNode by rememberSaveable { mutableIntStateOf(1) }
    var showSettingsDialog by rememberSaveable { mutableStateOf(false) }
    var showBackupDialog by rememberSaveable { mutableStateOf(false) }
    var pendingReplaceOnImport by rememberSaveable { mutableStateOf(false) }

    val maxWeek = state.activeTable.maxWeek.coerceIn(1, 30)
    val initialPage = (state.selectedWeek - 1).coerceIn(0, maxWeek - 1)
    val pagerState = rememberPagerState(initialPage = initialPage) { maxWeek }
    val sharedVerticalScroll = rememberScrollState()

    val liveDisplayWeek by remember(pagerState, maxWeek) {
        derivedStateOf { (pagerState.currentPage + 1).coerceIn(1, maxWeek) }
    }

    val coursesByWeekAndDay = remember(state.data, state.activeTable.id, maxWeek) {
        val all = CampusStore.listCourses(state.data, state.activeTable.id)
        (1..maxWeek).associateWith { w ->
            val wType = if (w % 2 == 0) 2 else 1
            all.filter { c -> c.inWeek(w) && (c.type == 0 || c.type == wType) }
                .sortedBy { it.startNode }
                .groupBy { it.day }
        }
    }

    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }
            .distinctUntilChanged()
            .drop(1)
            .collect { page ->
                crispTick()
                viewModel.selectWeek(page + 1)
            }
    }

    LaunchedEffect(state.selectedWeek, maxWeek) {
        val targetPage = (state.selectedWeek - 1).coerceIn(0, maxWeek - 1)
        if (pagerState.settledPage != targetPage && !pagerState.isScrollInProgress) {
            pagerState.animateScrollToPage(
                page = targetPage,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMedium,
                ),
            )
        }
    }

    var nowMinutes by remember { mutableIntStateOf(currentMinuteOfDay()) }
    val timeLifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(timeLifecycle) {
        timeLifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                delay(60_000L - System.currentTimeMillis() % 60_000L)
                viewModel.refreshDate()
                nowMinutes = currentMinuteOfDay()
            }
        }
    }
    // 从后台切回前台且距离上次同步超过 5 分钟时，自动静默刷新全部实时数据
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                nowMinutes = currentMinuteOfDay()
                viewModel.refreshDate()
                viewModel.triggerAutoFetchIfStale()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val openDocLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            val replace = pendingReplaceOnImport
            scope.launch {
                runCatching {
                    val content = withContext(Dispatchers.IO) {
                        val bytes = java.io.ByteArrayOutputStream()
                        val block = ByteArray(16384)
                        context.contentResolver.openInputStream(uri)?.use { source ->
                            while (true) {
                                val count = source.read(block)
                                if (count < 0) break
                                require(bytes.size() + count <= 4 * 1024 * 1024) { "课表文件超过 4 MB" }
                                bytes.write(block, 0, count)
                            }
                        } ?: error("无法读取文件")
                        CampusImporters.decodeSmartText(bytes.toByteArray())
                    }
                    viewModel.importAuto(content, replace).getOrThrow()
                }.onSuccess { showBackupDialog = false }
                    .onFailure { Toast.makeText(context, it.message ?: "导入失败", Toast.LENGTH_LONG).show() }
            }
        }
    }

    fun exportDocument(uri: Uri, csv: Boolean) {
        scope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    val text = if (csv) viewModel.exportCsvText() else viewModel.exportBackupText()
                    context.contentResolver.openOutputStream(uri)?.use { out -> out.write(text.toByteArray()) }
                        ?: error("无法创建输出文件")
                }
            }.onSuccess {
                Toast.makeText(context, "课表导出成功", Toast.LENGTH_SHORT).show()
                showBackupDialog = false
            }.onFailure {
                Toast.makeText(context, it.message ?: "导出失败", Toast.LENGTH_LONG).show()
            }
        }
    }

    val createWakeUpDocLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain")
    ) { it?.let { uri -> exportDocument(uri, false) } }

    val createCsvDocLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv")
    ) { it?.let { uri -> exportDocument(uri, true) } }

    LaunchedEffect(state.toastMessage) {
        val msg = state.toastMessage
        if (msg != null) {
            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            viewModel.clearMessage()
        }
    }

    fun smoothJumpToWeek(week: Int) {
        val target = (week - 1).coerceIn(0, maxWeek - 1)
        scope.launch {
            pagerState.animateScrollToPage(
                page = target,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMedium,
                ),
            )
        }
        viewModel.selectWeek(target + 1)
    }

    fun pinWidget(name: String, runner: () -> Boolean) {
        crispTick()
        val ok = runner()
        val tip = if (ok) {
            "已向桌面发起添加「$name」小组件"
        } else {
            "请长按桌面空白处，在小组件或小部件列表中找到 Campus"
        }
        Toast.makeText(context, tip, Toast.LENGTH_LONG).show()
    }

    activePortalService?.let { svc ->
        PortalWebScreen(
            service = svc,
            currentStart = if (state.allCourses.isEmpty()) "" else state.activeTable.startDate,
            tableId = state.activeTable.id,
            onClose = { activePortalService = null; viewModel.portalState = null },
            savedPage = viewModel.portalState,
            onSavePage = { if (activePortalService != null) viewModel.portalState = it },
            onDateConfirmed = { date ->
                val table = state.activeTable
                viewModel.updateTableSettings(table.tableName, date, table.maxWeek, table.nodes, null)
                currentTab = 1
            },
            onSemester = viewModel::routePortalSchedule,
            onSyncConfirmed = { imported, replaceExisting, pageUrl, semester ->
                viewModel.applySyncedWebCourses(imported, replaceExisting, pageUrl, semester)
                currentTab = 1
            },
            onDormPowerCaptured = { power, binding, silent ->
                viewModel.bindDormAndRecordPower(power, binding, silent = silent)
            },
            onGradesCaptured = { grades, pageUrl ->
                viewModel.recordCapturedGrades(grades, pageUrl = pageUrl, silent = true)
            },
            onLeavesCaptured = { leaves, pageUrl ->
                viewModel.recordCapturedLeaves(leaves, pageUrl = pageUrl, silent = true)
            },
            onRepairsCaptured = { repairs ->
                viewModel.recordCapturedRepairs(repairs, silent = true)
            },
            onAccount = viewModel::verifyAccount,
            onPortalLoggedIn = { viewModel.markPortalLoggedIn() },
        )
        return
    }

    Scaffold(
        topBar = {
            Column {
                TopAppBar(
                    title = {
                        Column(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable(enabled = currentTab == 1) {
                                    crispTick()
                                    showWeekPicker = !showWeekPicker
                                }
                                .padding(horizontal = 4.dp, vertical = 2.dp)
                        ) {
                            when (currentTab) {
                                1 -> {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        AnimatedContent(
                                            targetState = liveDisplayWeek,
                                            transitionSpec = {
                                                fadeIn(tween(140)) togetherWith fadeOut(tween(110))
                                            },
                                            label = "weekTitle",
                                        ) { w ->
                                            Text(
                                                text = "第 $w 周",
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                            )
                                        }
                                        Icon(
                                            imageVector = if (showWeekPicker) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                            contentDescription = "选择周次",
                                            modifier = Modifier.size(20.dp),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    val sub = if (state.currentWeek in 1..maxWeek) {
                                        "${state.activeTable.tableName} · 当前第 ${state.currentWeek} 周"
                                    } else {
                                        state.activeTable.tableName
                                    }
                                    Text(
                                        text = sub,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                0 -> Text("Campus · 今日", fontWeight = FontWeight.Bold)
                                2 -> Text("学习", fontWeight = FontWeight.Bold)
                                3 -> Text("校园服务", fontWeight = FontWeight.Bold)
                                else -> Text("设置", fontWeight = FontWeight.Bold)
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                    ),
                    actions = {
                        val realWeek = state.currentWeek.coerceIn(1, maxWeek)
                        AnimatedVisibility(
                            visible = currentTab == 1 && liveDisplayWeek != realWeek,
                            enter = fadeIn(tween(150)),
                            exit = fadeOut(tween(120)),
                        ) {
                            TextButton(onClick = {
                                crispTick()
                                smoothJumpToWeek(realWeek)
                                showWeekPicker = false
                            }) {
                                Text("回本周", fontWeight = FontWeight.SemiBold)
                            }
                        }
                        if (currentTab == 0 || currentTab == 3) {
                            IconButton(
                                onClick = {
                                    crispTick()
                                    viewModel.triggerAutoFetch(isManual = true)
                                },
                                enabled = !state.isAutoFetching,
                            ) {
                                if (state.isAutoFetching) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                    )
                                } else {
                                    Icon(Icons.Default.Sync, contentDescription = "一键抓取")
                                }
                            }
                        }
                        if (currentTab == 0 || currentTab == 1) {
                            IconButton(onClick = { showBackupDialog = true }) {
                                Icon(Icons.Default.SwapHoriz, contentDescription = "导入导出")
                            }
                        }
                    },
                )

                AnimatedVisibility(
                    visible = currentTab == 1 && showWeekPicker,
                    enter = expandVertically(spring(stiffness = Spring.StiffnessMedium)) + fadeIn(),
                    exit = shrinkVertically(spring(stiffness = Spring.StiffnessMedium)) + fadeOut(),
                ) {
                    WeekQuickPickerStrip(
                        maxWeek = maxWeek,
                        selectedWeek = liveDisplayWeek,
                        currentWeek = state.currentWeek,
                        onPickWeek = { w ->
                            crispTick()
                            smoothJumpToWeek(w)
                            showWeekPicker = false
                        },
                    )
                }
            }
        },
        floatingActionButton = {
            if (currentTab == 1) {
                FloatingActionButton(
                    onClick = {
                        crispTick()
                        addDefaultDay = state.today.weekday()
                        addDefaultNode = 1
                        showAddDialog = true
                    },
                    shape = RoundedCornerShape(16.dp),
                ) {
                    Icon(Icons.Default.Add, contentDescription = "添加课程")
                }
            }
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = currentTab == 0,
                    onClick = {
                        if (currentTab != 0) crispTick()
                        currentTab = 0
                        showWeekPicker = false
                    },
                    icon = { Icon(Icons.Default.Today, contentDescription = "今日") },
                    label = { Text("今日") },
                )
                NavigationBarItem(
                    selected = currentTab == 1,
                    onClick = {
                        if (currentTab != 1) crispTick()
                        currentTab = 1
                    },
                    icon = { Icon(Icons.Default.CalendarMonth, contentDescription = "课表") },
                    label = { Text("课表") },
                )
                NavigationBarItem(
                    selected = currentTab == 2,
                    onClick = {
                        if (currentTab != 2) crispTick()
                        currentTab = 2
                        showWeekPicker = false
                    },
                    icon = { Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = "学习") },
                    label = { Text("学习") },
                )
                NavigationBarItem(
                    selected = currentTab == 3,
                    onClick = {
                        if (currentTab != 3) crispTick()
                        currentTab = 3
                        showWeekPicker = false
                    },
                    icon = { Icon(Icons.Default.AccountBalance, contentDescription = "校园") },
                    label = { Text("校园") },
                )
                NavigationBarItem(
                    selected = currentTab == 4,
                    onClick = {
                        if (currentTab != 4) crispTick()
                        currentTab = 4
                        showWeekPicker = false
                    },
                    icon = { Icon(Icons.Default.Settings, contentDescription = "设置") },
                    label = { Text("设置") },
                )
            }
        },
    ) { padding ->
        Crossfade(
            targetState = currentTab,
            animationSpec = tween(durationMillis = 160),
            modifier = Modifier.fillMaxSize().padding(padding),
            label = "mainTab",
        ) { tab ->
            when (tab) {
                0 -> TodayCockpitView(
                    state = state,
                    nowMinutes = nowMinutes,
                    weather = state.weather,
                    onCourseClick = {
                        crispTick()
                        inspectWeek = if (it.day == state.today.weekday()) state.currentWeek else
                            TimeUtils.weekOf(state.activeTable.startDate, state.today.addDays(1))
                        inspectingCourse = it
                    },
                    onOneClickFetch = {
                        crispTick()
                        viewModel.triggerAutoFetch(isManual = true)
                    },
                    onOpenPortalLogin = {
                        crispTick()
                        activePortalService = CampusPortalCatalog.HOME_SERVICE
                    },
                    onOpenDormPower = {
                        crispTick()
                        activePortalService = CampusPortalCatalog.PRIMARY_SERVICES.first { it.id == "dorm_power" }
                    },
                    onOpenStudyTasks = {
                        crispTick()
                        currentTab = 2
                    },
                    onOpenLeavePage = {
                        crispTick()
                        activePortalService = CampusPortalCatalog.PRIMARY_SERVICES.first { it.id == "student_leave" }
                    },
                    onOpenNetworkRepair = {
                        crispTick()
                        activePortalService = CampusPortalCatalog.NETWORK_REPAIR_SERVICE
                    },
                )
                1 -> WeekSchedulePager(
                    state = state,
                    pagerState = pagerState,
                    sharedVerticalScroll = sharedVerticalScroll,
                    coursesByWeekAndDay = coursesByWeekAndDay,
                    nowMinutes = nowMinutes,
                    onPrevWeek = {
                        if (pagerState.currentPage > 0) {
                            crispTick()
                            smoothJumpToWeek(pagerState.currentPage)
                        }
                    },
                    onNextWeek = {
                        if (pagerState.currentPage < maxWeek - 1) {
                            crispTick()
                            smoothJumpToWeek(pagerState.currentPage + 2)
                        }
                    },
                    onCourseClick = { course ->
                        crispTick()
                        inspectWeek = liveDisplayWeek
                        inspectingCourse = course
                    },
                    onConfirmQuickAdd = { day, node ->
                        crispTick()
                        addDefaultDay = day
                        addDefaultNode = node
                        showAddDialog = true
                    },
                )
                2 -> CampusStudyView(
                    state = state,
                    onAddTask = { title, course, due -> viewModel.addStudyTask(title, course, due) },
                    onToggleTask = {
                        crispTick()
                        viewModel.toggleStudyTask(it)
                    },
                    onDeleteTask = { viewModel.deleteStudyTask(it) },
                    onCourseClick = { inspectWeek = 0; inspectingCourse = it },
                    onOpenGradesPage = {
                        crispTick()
                        activePortalService = CampusPortalCatalog.PRIMARY_SERVICES.first { it.id == "grades" }
                    },
                )
                3 -> CampusServicesView(
                    state = state,
                    onOneClickFetch = {
                        crispTick()
                        viewModel.triggerAutoFetch(isManual = true)
                    },
                    onOpenService = { svc ->
                        crispTick()
                        activePortalService = svc
                    },
                    onClearCookies = { confirmClear = true },
                )
                4 -> CampusSettingsView(
                    state = state,
                    onSelectTable = { viewModel.selectTable(it); if (it == null) showSettingsDialog = true },
                    onUndo = { confirmUndo = true },
                    onSelectTheme = {
                        crispTick()
                        viewModel.selectTheme(it)
                    },
                    onToggleAutoSyncOnLaunch = {
                        crispTick()
                        viewModel.setAutoSyncOnLaunch(it)
                    },
                    onOneClickFetch = {
                        crispTick()
                        viewModel.triggerAutoFetch(isManual = true)
                    },
                    onOpenTableSettings = { showSettingsDialog = true },
                    onOpenBackupSheet = { showBackupDialog = true },
                    onPinTodayWidget = { pinWidget("今日课表") { CampusWidgetUpdater.requestPinTodayWidget(context) } },
                    onPinWeekWidget = { pinWidget("本周课表") { CampusWidgetUpdater.requestPinWeekWidget(context) } },
                    onPinNextClassWidget = { pinWidget("下一节") { CampusWidgetUpdater.requestPinNextClassWidget(context) } },
                    onRecordPowerManual = { v, u, r -> viewModel.recordPowerReading(v, u, r) },
                    onClearCookies = { confirmClear = true },
                    onCheckUpdate = {
                        crispTick()
                        if (state.update.available != null) viewModel.openUpdateDialog()
                        else viewModel.checkAppUpdate(manual = true)
                    },
                )
            }
        }
    }

    if (confirmClear || confirmUndo) {
        val clear = confirmClear
        val dismiss = { confirmClear = false; confirmUndo = false }
        AlertDialog(onDismissRequest = dismiss,
            title = { Text(if (clear) "退出校园账号？" else "恢复上一版课表？") },
            text = { Text(if (clear) "将清除登录状态、成绩、流程和宿舍缓存。个人课表和待办仍保留在本机。" else "将恢复上一次保存前的课程和学期设置，待办不受影响。") },
            confirmButton = { TextButton(onClick = {
                dismiss()
                if (clear) {
                    viewModel.clearPortal()
                    runCatching { clearPortalCookies { viewModel.stopPortalSync() } }
                        .onFailure { Toast.makeText(context,"网页缓存清理失败，请检查系统 WebView",Toast.LENGTH_LONG).show() }
                } else viewModel.undoSchedule()
            }) { Text(if (clear) "退出并清除" else "恢复") } },
            dismissButton = { TextButton(onClick = dismiss) { Text("取消") } })
    }
    val canReview = !showAddDialog && !showBackupDialog && !showSettingsDialog &&
        !confirmClear && !confirmUndo && editingCourse == null && inspectingCourse == null

    fun launchApkInstall(apkFile: java.io.File) {
        if (!apkFile.isFile) {
            Toast.makeText(context, "安装包缓存已清理，请重新下载", Toast.LENGTH_SHORT).show()
            return
        }
        if (!AppUpdater.canRequestPackageInstalls(context)) {
            Toast.makeText(context, "请先允许 Campus 安装应用更新，授权后返回点击「立即安装」", Toast.LENGTH_LONG).show()
            runCatching { context.startActivity(AppUpdater.buildInstallPermissionIntent(context)) }
                .onFailure { Toast.makeText(context, "无法打开安装权限设置，请在系统设置中开启", Toast.LENGTH_LONG).show() }
            return
        }
        runCatching { context.startActivity(AppUpdater.buildInstallApkIntent(context, apkFile)) }
            .onFailure { Toast.makeText(context, "无法启动安装程序，请改用浏览器下载安装", Toast.LENGTH_LONG).show() }
    }

    fun openExternalUrl(url: String) {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.onFailure {
            Toast.makeText(context, "无法打开浏览器", Toast.LENGTH_SHORT).show()
        }
    }

    val upd = state.update
    val updateRelease = upd.available
    if (upd.showDialog && updateRelease != null &&
        (upd.isManualDialog || upd.downloading || (canReview && state.semesterSwitch == null && state.review == null))
    ) {
        val readyFile = upd.readyApkPath?.let { java.io.File(it) }?.takeIf { it.isFile }
        val sizeText = AppUpdater.formatBytes(updateRelease.apkSizeBytes)
        AlertDialog(
            onDismissRequest = {
                if (!upd.downloading) viewModel.dismissUpdateDialog(neverRemind = false)
            },
            title = { Text("发现新版本 ${updateRelease.tagName}") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = buildString {
                            append("当前 v${BuildConfig.VERSION_NAME} → 最新 v${updateRelease.versionName}")
                            if (sizeText.isNotBlank()) append(" · $sizeText")
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = updateRelease.notes.ifBlank { "包含功能优化与问题修复。" },
                        style = MaterialTheme.typography.bodySmall,
                    )
                    if (upd.downloading) {
                        val hasTotal = upd.totalBytes > 0L
                        val progress = if (hasTotal) (upd.downloadedBytes.toFloat() / upd.totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
                        if (hasTotal) {
                            LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                        } else {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                        val pct = if (hasTotal) " (${(progress * 100).toInt()}%)" else ""
                        Text(
                            text = "正在下载安装包… ${AppUpdater.formatBytes(upd.downloadedBytes)}" +
                                (if (hasTotal) " / ${AppUpdater.formatBytes(upd.totalBytes)}" else "") + pct,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else if (readyFile != null) {
                        Text(
                            text = "安装包已下载完成并通过校验，点击下方「立即安装」即可覆盖更新，课表与数据会保留。",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    if (!upd.error.isNullOrBlank()) {
                        Text(
                            text = upd.error,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    OutlinedButton(
                        onClick = { openExternalUrl(updateRelease.htmlUrl) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("在浏览器打开 GitHub 下载页", style = MaterialTheme.typography.labelMedium)
                    }
                    if (!upd.downloading) {
                        if (!upd.autoRemindMuted) {
                            OutlinedButton(
                                onClick = { viewModel.dismissUpdateDialog(neverRemind = true) },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text("不再提醒", style = MaterialTheme.typography.labelMedium)
                            }
                        } else {
                            TextButton(
                                onClick = { viewModel.restoreAutoUpdateReminders() },
                                modifier = Modifier.align(Alignment.End),
                            ) {
                                Text("恢复自动更新提醒", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                when {
                    upd.downloading -> TextButton(onClick = { viewModel.cancelUpdateDownload() }) { Text("取消下载") }
                    readyFile != null -> TextButton(onClick = { launchApkInstall(readyFile) }) { Text("立即安装") }
                    updateRelease.apkUrl != null -> TextButton(onClick = {
                        viewModel.startUpdateDownload { file -> launchApkInstall(file) }
                    }) { Text("一键更新") }
                    else -> TextButton(onClick = { openExternalUrl(updateRelease.htmlUrl) }) { Text("前往下载") }
                }
            },
            dismissButton = {
                if (!upd.downloading) {
                    TextButton(onClick = { viewModel.dismissUpdateDialog(neverRemind = false) }) { Text("稍后再说") }
                }
            },
        )
    }

    state.semesterSwitch?.takeIf { canReview }?.let { plan ->
        val later = { viewModel.deferSemester(plan) }
        var start by rememberSaveable(plan.deferKey, plan.suggested) { mutableStateOf(plan.suggested.orEmpty()) }
        val monday = com.campus.schedule.core.SemesterRules.firstMonday(plan.code, start)
        AlertDialog(
            onDismissRequest = later,
            title = { Text(when {
                plan.target != null -> "切换到已有课表？"
                plan.differentAccount -> "为当前账号新建课表？"
                else -> "发现新学期课表"
            }) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
                    Text(plan.title, color = MaterialTheme.colorScheme.primary)
                    if (plan.target != null) {
                        Text("本机已有「" + plan.target.tableName + "」，将直接打开这张课表，保留你改过的课程和日期。")
                    } else {
                        val names = plan.incoming.edits.map { it.courseName }.distinct()
                        Text("共 " + names.size + " 门课，" + plan.incoming.edits.size + " 条安排")
                        Text(names.take(4).joinToString("、") + if (names.size > 4) " 等" else "")
                        Text(if (plan.differentAccount) "保留原账号的课表，单独创建新课表。"
                            else "「" + plan.previous.tableName + "」将归档，可在设置里随时切回。新课表沿用当前作息和显示设置。")
                        Text(if (plan.suggested == null) "学校未提供明确的开学日，请填写第一周内的任意一天。"
                            else (plan.incoming.calendarSource ?: "学校课表") + "提供了第一周日期，请核对。")
                        androidx.compose.material3.OutlinedTextField(value = start,
                            onValueChange = { start = it }, singleLine = true,
                            isError = start.isNotBlank() && monday == null,
                            label = { Text("第一周日期（年-月-日）") })
                        if (monday != null) Text("第一周从 " + monday + "（周一）开始")
                        else if (start.isNotBlank()) Text("请检查日期是否属于该学期的开学时间。", color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            confirmButton = {
                TextButton(enabled = plan.target != null || monday != null, onClick = {
                    if (viewModel.acceptSemester(plan, start)) {
                        showWeekPicker = false
                        currentTab = 1
                    }
                }) { Text("确认切换") }
            },
            dismissButton = { TextButton(onClick = later) { Text("稍后再说") } }
        )
    }
    state.review?.takeIf { canReview && state.semesterSwitch == null }?.let { diff ->
        val keep = { viewModel.resolveReview(diff, false) }
        val emptyTable = state.allCourses.isEmpty()
        val suggested = diff.incoming.suggestedStartDate
        var termStart by rememberSaveable(diff.signature) {
            mutableStateOf(suggested ?: if (emptyTable) "" else state.activeTable.startDate)
        }
        val validTerm = com.campus.schedule.core.CampusDate.parse(termStart) != null
        AlertDialog(onDismissRequest = keep,
            title = { Text("核对 " + diff.semester + " 学期课表") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (emptyTable || diff.dateChanged) {
                        if (suggested != null) {
                            Text((diff.incoming.calendarSource ?: "课表") + " · 第一周周一 " + suggested)
                            if (!emptyTable) Text("原开学日 " + state.activeTable.startDate + "，确认后所有课程将按新日期计算周次。")
                        } else Text("未识别到校历，请填写本学期第一周的日期。")
                        androidx.compose.material3.OutlinedTextField(value = termStart,
                            onValueChange = { termStart = it }, singleLine = true, label = { Text("开学日（年-月-日）") })
                    } else Text("本地开学日 " + state.activeTable.startDate + "，请先确认校历。仅补充无冲突课程。")
                    Text("可补充 " + diff.additions.size + " 条，冲突 " + diff.conflicts + " 次，本地独有 " + diff.localOnly + " 次。")
                    diff.additions.forEach { Text("周" + it.day + " 第" + it.startNode + "节 · " + it.courseName + " " + it.room) }
                    Text("已有课程不删除。需要整表替换时请前往校园 → 我的课表。")
                }
            },
            confirmButton = { TextButton(onClick = { viewModel.resolveReview(diff, true, termStart) }, enabled = validTerm && (diff.additions.isNotEmpty() ||
                com.campus.schedule.core.CampusDate.parse(termStart) != com.campus.schedule.core.CampusDate.parse(state.activeTable.startDate))) {
                    Text(when {
                        diff.additions.isEmpty() -> "只同步日期"
                        diff.dateChanged -> "同步日期和新课"
                        else -> "补充新课"
                    })
                } },
            dismissButton = { TextButton(onClick = keep) { Text("保留本地") } })
    }

    inspectingCourse?.let { course ->
        CourseDetailSheet(
            course = course,
            selectedWeek = inspectWeek,
            timeDetails = state.timeDetails,
            onDismiss = { inspectingCourse = null },
            onEdit = {
                editingCourse = course
                inspectingCourse = null
            },
            onDeleteThisWeek = {
                viewModel.deleteCourseThisWeek(course, inspectWeek)
                inspectingCourse = null
            },
            onDeleteAll = {
                viewModel.deleteCourseAll(course)
                inspectingCourse = null
            },
        )
    }

    if (showAddDialog) {
        CourseEditorDialog(
            initialCourse = null,
            defaultDay = addDefaultDay,
            defaultStartNode = addDefaultNode,
            maxWeek = state.activeTable.maxWeek,
            maxNodes = state.activeTable.nodes,
            onDismiss = { showAddDialog = false },
            onSave = { edit ->
                viewModel.addCourse(edit)
                showAddDialog = false
            },
        )
    }

    editingCourse?.let { target ->
        CourseEditorDialog(
            initialCourse = target,
            maxWeek = state.activeTable.maxWeek,
            maxNodes = state.activeTable.nodes,
            onDismiss = { editingCourse = null },
            onSave = { edit ->
                viewModel.updateCourse(target, edit)
                editingCourse = null
            },
        )
    }

    if (showSettingsDialog) {
        TableSettingsDialog(
            table = state.activeTable,
            onDismiss = { showSettingsDialog = false },
            timeDetails = state.timeDetails,
            onSave = { name, startDate, maxWeekNew, nodes, clocks ->
                viewModel.updateTableSettings(name, startDate, maxWeekNew, nodes, clocks)
                showSettingsDialog = false
            },
            onPinTodayWidget = { pinWidget("今日课表") { CampusWidgetUpdater.requestPinTodayWidget(context) } },
            onPinWeekWidget = { pinWidget("本周课表") { CampusWidgetUpdater.requestPinWeekWidget(context) } },
        )
    }

    if (showBackupDialog) {
        BackupSheet(
            onDismiss = { showBackupDialog = false },
            onImportFile = { replace ->
                pendingReplaceOnImport = replace
                openDocLauncher.launch(arrayOf("*/*"))
            },
            onExportWakeUpFile = {
                createWakeUpDocLauncher.launch("Campus-${state.activeTable.tableName}.wakeup_schedule")
            },
            onExportCsvFile = {
                createCsvDocLauncher.launch("Campus-${state.activeTable.tableName}.csv")
            },
            onCopyBackupText = {
                val text = viewModel.exportBackupText()
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("Campus 课表备份", text))
                Toast.makeText(context, "已复制 5 行 WakeUp 兼容备份到剪贴板", Toast.LENGTH_SHORT).show()
            },
            onImportPastedText = { pasted, replace ->
                viewModel.importAuto(pasted, replace).exceptionOrNull()?.message
            },
        )
    }
}

@Composable
private fun WeekQuickPickerStrip(
    maxWeek: Int,
    selectedWeek: Int,
    currentWeek: Int,
    onPickWeek: (Int) -> Unit,
) {
    val listState = rememberLazyListState()
    LaunchedEffect(selectedWeek) {
        listState.animateScrollToItem((selectedWeek - 3).coerceAtLeast(0))
    }
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        modifier = Modifier.fillMaxWidth(),
    ) {
        LazyRow(
            state = listState,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items((1..maxWeek).toList()) { w ->
                val isSelected = w == selectedWeek
                val isCurrent = w == currentWeek
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = when {
                        isSelected -> MaterialTheme.colorScheme.primary
                        isCurrent -> MaterialTheme.colorScheme.primaryContainer
                        else -> MaterialTheme.colorScheme.surface
                    },
                    modifier = Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .clickable { onPickWeek(w) },
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = "第${w}周",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (isSelected || isCurrent) FontWeight.Bold else FontWeight.Normal,
                            color = when {
                                isSelected -> MaterialTheme.colorScheme.onPrimary
                                isCurrent -> MaterialTheme.colorScheme.onPrimaryContainer
                                else -> MaterialTheme.colorScheme.onSurface
                            },
                        )
                        if (isCurrent) {
                            Spacer(Modifier.height(2.dp))
                            Box(
                                modifier = Modifier
                                    .size(4.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (isSelected) MaterialTheme.colorScheme.onPrimary
                                        else MaterialTheme.colorScheme.primary
                                    )
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WeekSchedulePager(
    state: CampusUiState,
    pagerState: PagerState,
    sharedVerticalScroll: ScrollState,
    coursesByWeekAndDay: Map<Int, Map<Int, List<CourseBean>>>,
    nowMinutes: Int,
    onPrevWeek: () -> Unit,
    onNextWeek: () -> Unit,
    onCourseClick: (CourseBean) -> Unit,
    onConfirmQuickAdd: (Int, Int) -> Unit,
) {
    val flingBehavior = PagerDefaults.flingBehavior(
        state = pagerState,
        pagerSnapDistance = PagerSnapDistance.atMost(1),
        snapPositionalThreshold = 0.35f,
        snapAnimationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
    )

    var armedEmptySlot by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    LaunchedEffect(pagerState.currentPage, pagerState.isScrollInProgress) {
        if (pagerState.isScrollInProgress && armedEmptySlot != null) {
            armedEmptySlot = null
        }
    }

    HorizontalPager(
        state = pagerState,
        modifier = Modifier.fillMaxSize(),
        flingBehavior = flingBehavior,
        beyondViewportPageCount = 0,
        key = { page -> page },
    ) { page ->
        val week = page + 1
        val days = coursesByWeekAndDay[week].orEmpty()
        val courses = remember(days) { days.toSortedMap().values.flatten() }
        val conflict = remember(courses) { DisplayPolicy.overlaps(courses) }
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val mode = DisplayPolicy.layout(maxWidth.value.toInt(), LocalDensity.current.fontScale, conflict)
            Row(Modifier.fillMaxSize()) {
                if (mode != ScheduleLayout.LIST) Box(Modifier.weight(1f)) {
                    WeekSchedulePage(
                        state = state,
                        week = week,
                        dayMap = coursesByWeekAndDay[week].orEmpty(),
                        sharedVerticalScroll = sharedVerticalScroll,
                        nowMinutes = nowMinutes,
                        armedSlot = if (pagerState.currentPage == page) armedEmptySlot else null,
                        onPrevWeek = onPrevWeek,
                        onNextWeek = onNextWeek,
                        onCourseClick = {
                            armedEmptySlot = null
                            onCourseClick(it)
                        },
                        onEmptyCellTap = { day, node ->
                            val target = day to node
                            if (armedEmptySlot == target) {
                                armedEmptySlot = null
                                onConfirmQuickAdd(day, node)
                            } else {
                                armedEmptySlot = target
                            }
                        },
                    )
                }
                if (mode != ScheduleLayout.GRID) {
                    val size = if (mode == ScheduleLayout.SPLIT) Modifier.width(292.dp) else Modifier.fillMaxWidth()
                    LazyColumn(modifier = size.fillMaxHeight(), contentPadding = PaddingValues(12.dp,8.dp,12.dp,96.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        item {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                TextButton(onClick = onPrevWeek, enabled = week > 1) { Text("上周") }
                                Text("第 " + week + " 周", Modifier.weight(1f), fontWeight = FontWeight.Bold)
                                TextButton(onClick = onNextWeek, enabled = week < pagerState.pageCount) { Text("下周") }
                            }
                            if (conflict) Text("本周有重叠课程，已展开全部安排", color = MaterialTheme.colorScheme.error)
                            if (courses.isEmpty()) Text("本周暂无课程")
                        }
                        items(courses, key = { it.detailIndex }) { c ->
                            val times = CampusStore.courseTimeRange(c, state.timeDetails)
                            Surface(onClick = { onCourseClick(c) }, shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(12.dp)) {
                                    Text("周" + WEEKDAY_SHORT.getOrElse(c.day - 1) { "?" } + "  " + times.first + " – " + times.second,
                                        style = MaterialTheme.typography.labelMedium)
                                    Text(c.courseName, fontWeight = FontWeight.Bold)
                                    Text(listOf(c.room,c.teacher).filter { it.isNotBlank() }.joinToString(" · "),
                                        style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WeekSchedulePage(
    state: CampusUiState,
    week: Int,
    dayMap: Map<Int, List<CourseBean>>,
    sharedVerticalScroll: ScrollState,
    nowMinutes: Int,
    armedSlot: Pair<Int, Int>?,
    onPrevWeek: () -> Unit,
    onNextWeek: () -> Unit,
    onCourseClick: (CourseBean) -> Unit,
    onEmptyCellTap: (Int, Int) -> Unit,
) {
    val weekDays = remember(state.activeTable.startDate, week) {
        TimeUtils.weekDays(state.activeTable.startDate, week)
    }
    val nodes = state.activeTable.nodes.coerceIn(1, 20)
    val rowHeight = 56.dp
    val timeColWidth = 42.dp
    val timeDetails = state.timeDetails

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier.width(timeColWidth),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onPrevWeek, modifier = Modifier.width(21.dp).height(32.dp)) {
                    Icon(Icons.Default.ChevronLeft, contentDescription = "上一周")
                }
                IconButton(onClick = onNextWeek, modifier = Modifier.width(21.dp).height(32.dp)) {
                    Icon(Icons.Default.ChevronRight, contentDescription = "下一周")
                }
            }
            weekDays.forEachIndexed { idx, (_, month, dayOfMonth) ->
                val isToday = week == state.currentWeek &&
                    state.today.m == month && state.today.d == dayOfMonth
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 2.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (isToday) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                        .padding(vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = WEEKDAY_SHORT[idx],
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (isToday) FontWeight.Bold else FontWeight.Medium,
                        color = if (isToday) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "$month/$dayOfMonth",
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = 10.sp,
                        color = if (isToday) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

        Box(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(sharedVerticalScroll)
        ) {
            val totalHeight = rowHeight * nodes
            Row(modifier = Modifier.fillMaxWidth().height(totalHeight)) {
                Column(modifier = Modifier.width(timeColWidth).fillMaxHeight()) {
                    for (node in 1..nodes) {
                        val td = timeDetails.find { it.node == node }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(rowHeight)
                                .border(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Text(
                                text = "$node",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            if (td != null) {
                                Text(
                                    text = td.startTime,
                                    fontSize = 9.sp,
                                    lineHeight = 10.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = td.endTime,
                                    fontSize = 9.sp,
                                    lineHeight = 10.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                                )
                            }
                        }
                    }
                }

                for (day in 1..7) {
                    val dayCourses = dayMap[day].orEmpty()
                    val isTodayCol = week == state.currentWeek && day == state.today.weekday()
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .background(
                                if (isTodayCol) MaterialTheme.colorScheme.primary.copy(alpha = 0.035f)
                                else Color.Transparent
                            )
                    ) {
                        Column(modifier = Modifier.fillMaxSize()) {
                            for (node in 1..nodes) {
                                val isArmed = armedSlot == (day to node)
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(rowHeight)
                                        .border(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))
                                        .clickable { onEmptyCellTap(day, node) },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (isArmed) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .padding(3.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f)),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Add,
                                                contentDescription = "点击添加课程",
                                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                                modifier = Modifier.size(20.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        dayCourses.forEach { course ->
                            val startIdx = (course.startNode - 1).coerceIn(0, nodes - 1)
                            val span = course.step.coerceIn(1, nodes - startIdx)
                            val (bg, fg) = CARD_PALETTE[Math.floorMod(course.id, CARD_PALETTE.size)]
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = bg,
                                tonalElevation = 1.dp,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .offset(y = rowHeight * startIdx)
                                    .height(rowHeight * span)
                                    .padding(1.5.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onCourseClick(course) },
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 4.5.dp, vertical = 4.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Text(
                                        text = course.courseName,
                                        color = fg,
                                        fontSize = 11.sp,
                                        lineHeight = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (course.room.isNotBlank()) {
                                        Text(
                                            text = "@${course.room}",
                                            color = fg.copy(alpha = 0.85f),
                                            fontSize = 10.sp,
                                            lineHeight = 12.sp,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    if (course.teacher.isNotBlank() && span >= 2) {
                                        Text(
                                            text = course.teacher,
                                            color = fg.copy(alpha = 0.72f),
                                            fontSize = 9.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }

                        if (isTodayCol) {
                            val indicatorOffset = computeNowLineOffset(nowMinutes, timeDetails, nodes, rowHeight)
                            if (indicatorOffset != null) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .offset(y = indicatorOffset - 3.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(6.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.error)
                                    )
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(1.5.dp)
                                            .background(MaterialTheme.colorScheme.error.copy(alpha = 0.85f))
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun computeNowLineOffset(
    nowMinutes: Int,
    timeDetails: List<TimeDetail>,
    nodes: Int,
    rowHeight: Dp,
): Dp? {
    val valid = timeDetails.filter { it.node in 1..nodes }.sortedBy { it.node }
    if (valid.isEmpty()) return null
    for (i in valid.indices) {
        val td = valid[i]
        val s = TimeUtils.parseHhmm(td.startTime) ?: continue
        val e = TimeUtils.parseHhmm(td.endTime) ?: continue
        if (TimeUtils.isInClass(nowMinutes, s, e)) {
            val frac = if (e > s) (nowMinutes - s).toFloat() / (e - s).toFloat() else 0f
            return rowHeight * ((td.node - 1) + frac)
        }
        val next = valid.getOrNull(i + 1)
        if (next != null) {
            val nextS = TimeUtils.parseHhmm(next.startTime) ?: continue
            if (nowMinutes in e until nextS) {
                return rowHeight * td.node
            }
        }
    }
    return null
}

private fun currentMinuteOfDay(): Int {
    val now = LocalTime.now()
    return now.hour * 60 + now.minute
}
