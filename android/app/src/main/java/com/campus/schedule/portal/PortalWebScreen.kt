package com.campus.schedule.portal

import android.annotation.SuppressLint
import android.os.Message
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.campus.schedule.core.CampusExtrasStore
import com.campus.schedule.core.GradeRecord
import com.campus.schedule.core.ImportedScheduleCourses
import com.campus.schedule.core.LeaveRecord
import com.campus.schedule.core.ParsedDormPower
import com.campus.schedule.core.RepairRecord
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject

private const val DESKTOP_UA =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"

/**
 * 专门给 `dfcx.gxjzy.com` 使用的轻量 JS：
 * 1. 在用户选择公寓/楼层/房间下拉框时，自动把最新的 SchoolID/Apartid/Floorid/Roomid 存进 window.__campusDormSel；
 * 2. 返回当前选中的 4 个宿舍 ID（即使点击查询后 `#SearchInfo` 替换成结果页也能保住 ID 完成永久绑定！）。
 */
private val CAPTURE_DORM_SELECTION_JS = """
    (function() {
        try {
            var schEl = document.getElementById('MSchoolID');
            var bldEl = document.getElementById('BuildingID');
            var flrEl = document.getElementById('FloorListID');
            var rmEl  = document.getElementById('RoomListID');
            if (schEl && bldEl && flrEl && rmEl) {
                var sch = schEl.getAttribute('title') || '';
                var bld = bldEl.value || '';
                var flr = flrEl.value || '';
                var rm  = rmEl.value || '';
                var rmName = (rmEl.options && rmEl.selectedIndex >= 0) ? rmEl.options[rmEl.selectedIndex].text : '';
                if (sch && bld && flr && rm) {
                    window.__campusDormSel = { schoolId: sch, apartId: bld, floorId: flr, roomId: rm, roomName: rmName };
                }
            }
            if (!window.__campusDormHooked && typeof window.Roomcheck === 'function') {
                window.__campusDormHooked = true;
                var orig = window.Roomcheck;
                window.Roomcheck = function(apath) {
                    try {
                        var s = document.getElementById('MSchoolID');
                        var b = document.getElementById('BuildingID');
                        var f = document.getElementById('FloorListID');
                        var r = document.getElementById('RoomListID');
                        if (s && b && f && r) {
                            window.__campusDormSel = {
                                schoolId: s.getAttribute('title') || '',
                                apartId: b.value || '',
                                floorId: f.value || '',
                                roomId: r.value || '',
                                roomName: (r.options && r.selectedIndex >= 0) ? r.options[r.selectedIndex].text : ''
                            };
                        }
                    } catch (e) {}
                    return orig.apply(this, arguments);
                };
            }
            return JSON.stringify(window.__campusDormSel || {});
        } catch (e) {
            return '{}';
        }
    })();
""".trimIndent()

data class DormBindingIds(
    val schoolId: String = "",
    val apartId: String = "",
    val floorId: String = "",
    val roomId: String = "",
    val roomName: String = "",
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PortalWebScreen(
    service: PortalService,
    currentStart: String,
    tableId: Int,
    onClose: () -> Unit,
    onDateConfirmed: (String) -> Unit,
    onSyncConfirmed: (ImportedScheduleCourses, Boolean, String, String) -> Unit,
    onSemester: (ImportedScheduleCourses, String, String, Boolean) -> Boolean,
    onDormPowerCaptured: (ParsedDormPower, DormBindingIds, Boolean) -> Unit = { _, _, _ -> },
    onGradesCaptured: (List<GradeRecord>, String) -> Unit = { _, _ -> },
    onLeavesCaptured: (List<LeaveRecord>, String) -> Unit = { _, _ -> },
    onRepairsCaptured: (List<RepairRecord>) -> Unit = {},
    savedPage: android.os.Bundle?,
    onSavePage: (android.os.Bundle) -> Unit,
    onAccount: (String) -> Unit,
    onPortalLoggedIn: () -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var pageTitle by remember { mutableStateOf(service.title) }
    var loadProgress by remember { mutableIntStateOf(0) }
    var desktopMode by rememberSaveable { mutableStateOf(service.preferDesktopMode) }
    var pendingSyncResult by remember { mutableStateOf<Triple<ImportedScheduleCourses, String, String>?>(null) }
    var syncErrorMsg by remember { mutableStateOf<String?>(null) }
    var isFetchingAisApi by remember { mutableStateOf(false) }

    // 网页自动捕获状态
    var lastAutoPowerSig by remember { mutableStateOf<String?>(null) }
    var lastAutoGradesSig by remember { mutableStateOf<String?>(null) }
    var aisApiSucceededInSession by remember { mutableStateOf(false) }
    var latestDormBinding by remember { mutableStateOf(DormBindingIds()) }
    var canGoBack by remember { mutableStateOf(false) }
    var pageLoadCounter by remember { mutableIntStateOf(0) }

    fun tryFetchFullAisApi(isManualTrigger: Boolean, pageText: String) {
        if (isFetchingAisApi) return
        isFetchingAisApi = true
        scope.launch {
            try {
                runCatching { CookieManager.getInstance().flush() }
                val res = AisPortalClient.fetchTimetableAndGrades(tableId, pageText = pageText)
                if (!res.needsLogin && res.account.isNotBlank()) {
                    onAccount(res.account)
                    aisApiSucceededInSession = true
                    onPortalLoggedIn()
                    if (res.grades.isNotEmpty()) {
                        val gSig = "${res.grades.size}-${res.grades.first().courseName}"
                        if (gSig != lastAutoGradesSig) {
                            lastAutoGradesSig = gSig
                            onGradesCaptured(res.grades, "https://ais.gxjtc.edu.cn/ais/workflow_details_jw?id=jiaowu/12")
                        }
                    }
                    if (res.leaves.isNotEmpty()) {
                        onLeavesCaptured(res.leaves, "https://ais.gxjtc.edu.cn/ais/workflow_detail?external_type=delegated_process&flow_id=TONGDA_OA:bpm/60")
                    }
                    if (res.repairs.isNotEmpty()) {
                        onRepairsCaptured(res.repairs)
                    }
                    if (res.schedule != null && res.schedule.edits.isNotEmpty()) {
                        val handled = onSemester(res.schedule, res.semesterUsed, res.account, isManualTrigger)
                        if (isManualTrigger) {
                            if (handled) onClose()
                            else pendingSyncResult = Triple(res.schedule,
                                "https://ais.gxjtc.edu.cn/ais/workflow_details_jw?id=jiaowu/1", res.semesterUsed)
                        }
                    } else if (isManualTrigger) {
                        syncErrorMsg = "未从一站式接口获取到本学期课表，请确认已选中学期或稍后重试。"
                    }
                } else if (isManualTrigger && res.unavailable) {
                    syncErrorMsg = "校园服务暂时不可用，请检查网络稍后再试。"
                } else if (isManualTrigger) {
                    syncErrorMsg = "请先完成学校统一身份认证登录，再点「同步当前页课表」哦！"
                }
            } finally {
                isFetchingAisApi = false
            }
        }
    }

    fun inspectCurrentPage(isManualTrigger: Boolean) {
        val wv = webViewRef ?: return
        val origin = android.net.Uri.parse(wv.url ?: return)
        if (origin.scheme != "https" || origin.host !in setOf("ais.gxjtc.edu.cn", "dfcx.gxjzy.com",
                "jw.gxjzy.com", "xsxk.gxjzy.com")) return

        // 在电费页面上持续追踪用户选中的 4 个宿舍 ID
        if (origin.host == "dfcx.gxjzy.com") {
            wv.evaluateJavascript(CAPTURE_DORM_SELECTION_JS) { rawSel ->
                runCatching {
                    val str = WebScheduleParser.unwrapEvaluateJavascriptString(rawSel.orEmpty())
                    val obj = JSONObject(str)
                    val s = obj.optString("schoolId", "")
                    val a = obj.optString("apartId", "")
                    val f = obj.optString("floorId", "")
                    val r = obj.optString("roomId", "")
                    val rn = obj.optString("roomName", "")
                    if (s.isNotBlank() && a.isNotBlank() && f.isNotBlank() && r.isNotBlank()) {
                        latestDormBinding = DormBindingIds(s, a, f, r, rn)
                    }
                }
            }
        }

        wv.evaluateJavascript(PortalDataParsers.EXTRACT_PAGE_SNAPSHOT_JS) { raw ->
            val snap = PortalDataParsers.parseSnapshotJson(raw.orEmpty())
            if (snap == null) {
                if (isManualTrigger) syncErrorMsg = "页面尚未加载完成，请稍等片刻再试。"
                return@evaluateJavascript
            }
            if (PortalDataParsers.looksLikeLoginPage(snap)) {
                if (isManualTrigger) syncErrorMsg = "当前还在登录页，请先完成校园账号登录再同步哦。"
                return@evaluateJavascript
            }

            // 1. 宿舍电量精准捕获（仅识别「剩余电量」，支持负值，同时记住 4 个宿舍 ID）
            if (android.net.Uri.parse(snap.url).host == "dfcx.gxjzy.com") {
                val power = CampusExtrasStore.extractDormPowerDetails(snap.text)
                if (power != null) {
                    val sig = "${power.roomCode}-${power.remaining}-${power.unit}-${power.meterTime}"
                    if (isManualTrigger || sig != lastAutoPowerSig) {
                        lastAutoPowerSig = sig
                        onDormPowerCaptured(power, latestDormBinding, !isManualTrigger)
                    }
                    if (isManualTrigger) onClose()
                    return@evaluateJavascript
                } else if (isManualTrigger && service.id == "dorm_power") {
                    syncErrorMsg = "还没看到「剩余电量」结果，请先选好校区、公寓、楼层和房间点「查询」（查出结果后会自动绑定并记录）。"
                    return@evaluateJavascript
                }
                return@evaluateJavascript
            }

            // 2. 如果当前在一站式域名（ais.gxjtc.edu.cn），优先直调官方整学期接口！
            //    注意：未登录前不锁死标志，等用户从 authserver 登录跳回 ais.gxjtc.edu.cn 后立即自动拉取！
            val onAisHost = android.net.Uri.parse(snap.url).host == "ais.gxjtc.edu.cn"
            if (onAisHost && (isManualTrigger || (!aisApiSucceededInSession && (service.id == "my_schedule" || service.id == "grades" || service.id == "home" || service.id == "student_leave" || service.id == "network_repair")))) {
                tryFetchFullAisApi(isManualTrigger = isManualTrigger, pageText = snap.text)
                if (isManualTrigger) return@evaluateJavascript
            }

            // 个人记录只接受已确认账号的接口响应，网页局部列表不能覆盖完整缓存。
            // 5. 非一站式域名（如青果教务 jw.gxjzy.com / 选课系统）的网页表格课表兜底
            if (!onAisHost && isManualTrigger && service.enableScheduleSync) {
                val imported = PortalDataParsers.parseScheduleFromSnapshot(snap, tableId)
                if (imported != null) {
                    val code = com.campus.schedule.core.SchoolCalendar.pageSemester(snap.text).orEmpty()
                    if (onSemester(imported, code, "", true)) onClose()
                    else pendingSyncResult = Triple(imported, snap.url, code)
                } else {
                    syncErrorMsg = "当前页面还没检测到课表表格。请先完成登录并点进「我的课表」或教务个人课表页面哦！"
                }
            }
        }
    }

    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(pageLoadCounter) {
        if (pageLoadCounter > 0) {
            repeat(5) { attempt ->
                delay(if (attempt == 0) 650L else 2200L)
                if (lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED) && loadProgress >= 90) {
                    inspectCurrentPage(isManualTrigger = false)
                }
                if (aisApiSucceededInSession || lastAutoPowerSig != null) return@LaunchedEffect
            }
        }
    }

    BackHandler {
        val wv = webViewRef
        if (wv != null && wv.canGoBack()) {
            wv.goBack()
        } else {
            onClose()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { CookieManager.getInstance().flush() }
            webViewRef?.let { view ->
                runCatching {
                    val bundle = android.os.Bundle()
                    if (view.saveState(bundle) != null) onSavePage(bundle)
                }
                view.destroy()
            }
            webViewRef = null
        }
    }

    Scaffold(
        topBar = {
            Column {
                TopAppBar(
                    navigationIcon = {
                        IconButton(onClick = onClose) {
                            Icon(Icons.Default.Close, contentDescription = "关闭")
                        }
                    },
                    title = {
                        Text(
                            text = pageTitle.ifBlank { service.title },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            fontWeight = FontWeight.SemiBold,
                        )
                    },
                    actions = {
                        if (canGoBack || !service.enableScheduleSync) {
                            IconButton(onClick = { webViewRef?.takeIf { it.canGoBack() }?.goBack() }) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "后退")
                            }
                        }
                        IconButton(onClick = {
                            desktopMode = !desktopMode
                            webViewRef?.let { wv ->
                                applyUserAgent(wv, desktopMode)
                                wv.reload()
                            }
                        }) {
                            Icon(
                                imageVector = if (desktopMode) Icons.Default.Computer else Icons.Default.PhoneAndroid,
                                contentDescription = if (desktopMode) "当前电脑版" else "当前手机版",
                            )
                        }
                        IconButton(onClick = { webViewRef?.reload() }) {
                            Icon(Icons.Default.Refresh, contentDescription = "刷新")
                        }
                        if (service.enableScheduleSync) {
                            val syncLabel = if (isFetchingAisApi) "正在获取课表" else "同步整学期课表"
                            val ready = webViewRef != null && !isFetchingAisApi && loadProgress !in 1..99
                            TooltipBox(
                                positionProvider = TooltipDefaults.rememberPlainTooltipPositionProvider(),
                                tooltip = { PlainTooltip { Text(syncLabel) } },
                                state = rememberTooltipState(),
                            ) {
                                IconButton(
                                    enabled = ready,
                                    onClick = { inspectCurrentPage(isManualTrigger = true) },
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Sync,
                                        contentDescription = syncLabel,
                                        modifier = Modifier.size(22.dp),
                                        tint = if (ready) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
                                    )
                                }
                            }
                        }
                    },
                )
                AnimatedVisibility(visible = loadProgress in 1..99 || isFetchingAisApi) {
                    if (isFetchingAisApi) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(2.5.dp))
                    } else {
                        LinearProgressIndicator(
                            progress = { loadProgress / 100f },
                            modifier = Modifier.fillMaxWidth().height(2.5.dp),
                        )
                    }
                }
            }
        },
        floatingActionButton = {
            if (service.id == "dorm_power") {
                ExtendedFloatingActionButton(
                    onClick = { inspectCurrentPage(isManualTrigger = true) },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.navigationBarsPadding(),
                    icon = { Icon(Icons.Default.Bolt, contentDescription = null) },
                    text = { Text("绑定宿舍并记录电量", fontWeight = FontWeight.SemiBold) },
                )
            }
        },
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    runCatching { createConfiguredWebView(
                        context = ctx,
                        initialUrl = service.url,
                        savedPage = savedPage,
                        desktopMode = desktopMode,
                        onTitleChanged = { if (it.isNotBlank()) pageTitle = it },
                        onProgressChanged = { loadProgress = it },
                        onPageLoaded = {
                            canGoBack = webViewRef?.canGoBack() == true
                            pageLoadCounter++
                        },
                    ).also { webViewRef = it } }.getOrElse {
                        android.widget.TextView(ctx).apply {
                            text = "系统网页组件不可用，请启用或更新 Android System WebView。离线课表仍可使用。"
                            gravity = android.view.Gravity.CENTER
                        }
                    }
                },
            )
        }
    }

    pendingSyncResult?.let { (imported, pageUrl, semester) ->
        var start by rememberSaveable(imported.suggestedStartDate, currentStart) {
            mutableStateOf(imported.suggestedStartDate ?: currentStart)
        }
        val validStart = com.campus.schedule.core.CampusDate.parse(start) != null
        val sampleNames = imported.edits.map { it.courseName }.distinct().take(6).joinToString("、")
        AlertDialog(
            onDismissRequest = { pendingSyncResult = null },
            title = { Text("已获取整学期课表") },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    imported.calendarSource?.let { Text(it + " · 第一周周一 " + imported.suggestedStartDate) }
                    if (currentStart.isNotBlank()) Text("原开学日 " + currentStart)
                    androidx.compose.material3.OutlinedTextField(value = start, onValueChange = { start = it },
                        label = { Text("第一周日期（年-月-日）") }, singleLine = true)
                    if (currentStart.isNotBlank()) {
                        TextButton(enabled = validStart && start != currentStart, onClick = {
                            onDateConfirmed(start)
                            pendingSyncResult = null
                            onClose()
                        }) { Text("只同步日期，保留全部课程") }
                    }
                    Text("共识别到 ${imported.edits.size} 条课程安排：")
                    Text(
                        text = sampleNames + if (imported.edits.map { it.courseName }.distinct().size > 6) " 等" else "",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = "覆盖会替换当前课表，包括手动课程。追加会保留原课程。两者都使用上方日期。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                Button(enabled = validStart, onClick = {
                    onSyncConfirmed(imported.copy(suggestedStartDate = start), true, pageUrl, semester)
                    pendingSyncResult = null
                    onClose()
                }) {
                    Text("覆盖同步")
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(enabled = validStart, onClick = {
                        onSyncConfirmed(imported.copy(suggestedStartDate = start), false, pageUrl, semester)
                        pendingSyncResult = null
                        onClose()
                    }) {
                        Text("追加同步")
                    }
                    TextButton(onClick = { pendingSyncResult = null }) {
                        Text("取消")
                    }
                }
            },
        )
    }

    syncErrorMsg?.let { msg ->
        AlertDialog(
            onDismissRequest = { syncErrorMsg = null },
            title = { Text("抓取提示") },
            text = { Text(msg) },
            confirmButton = {
                Button(onClick = { syncErrorMsg = null }) { Text("知道了") }
            },
        )
    }
}

@SuppressLint("SetJavaScriptEnabled")
private fun createConfiguredWebView(
    context: android.content.Context,
    initialUrl: String,
    savedPage: android.os.Bundle?,
    desktopMode: Boolean,
    onTitleChanged: (String) -> Unit,
    onProgressChanged: (Int) -> Unit,
    onPageLoaded: () -> Unit,
): WebView = WebView(context).apply {
    layoutParams = ViewGroup.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.MATCH_PARENT,
    )
    val cookieManager = CookieManager.getInstance()
    cookieManager.setAcceptCookie(true)
    cookieManager.setAcceptThirdPartyCookies(this, true)

    settings.apply {
        javaScriptEnabled = true
        domStorageEnabled = true
        databaseEnabled = true
        useWideViewPort = true
        loadWithOverviewMode = true
        setSupportZoom(true)
        builtInZoomControls = true
        displayZoomControls = false
        javaScriptCanOpenWindowsAutomatically = true
        setSupportMultipleWindows(true)
        mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
    }
    applyUserAgent(this, desktopMode)

    webViewClient = object : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            val url = request.url?.toString().orEmpty()
            return !(url.startsWith("http://") || url.startsWith("https://"))
        }

        override fun onPageFinished(view: WebView?, url: String?) {
            super.onPageFinished(view, url)
            runCatching { CookieManager.getInstance().flush() }
            view?.title?.let(onTitleChanged)
            onPageLoaded()
        }
    }

    webChromeClient = object : WebChromeClient() {
        override fun onReceivedTitle(view: WebView?, title: String?) {
            if (!title.isNullOrBlank()) onTitleChanged(title)
        }

        override fun onProgressChanged(view: WebView?, newProgress: Int) {
            onProgressChanged(newProgress)
        }

        override fun onCreateWindow(
            view: WebView?,
            isDialog: Boolean,
            isUserGesture: Boolean,
            resultMsg: Message?,
        ): Boolean {
            val targetUrl = view?.hitTestResult?.extra
            if (!targetUrl.isNullOrBlank() && (targetUrl.startsWith("http://") || targetUrl.startsWith("https://"))) {
                view.loadUrl(targetUrl)
                return false
            }
            val tempWebView = WebView(context).apply {
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(v: WebView, req: WebResourceRequest): Boolean {
                        val u = req.url?.toString().orEmpty()
                        if (u.startsWith("http://") || u.startsWith("https://")) {
                            view?.loadUrl(u)
                        }
                        destroy()
                        return true
                    }
                }
            }
            val transport = resultMsg?.obj as? WebView.WebViewTransport
            transport?.webView = tempWebView
            resultMsg?.sendToTarget()
            return true
        }
    }

    if (savedPage == null || restoreState(savedPage) == null) loadUrl(initialUrl)
}

private fun applyUserAgent(webView: WebView, desktopMode: Boolean) {
    if (desktopMode) {
        webView.settings.userAgentString = DESKTOP_UA
    } else {
        webView.settings.userAgentString = WebSettings.getDefaultUserAgent(webView.context)
    }
}

fun clearPortalCookies(onDone: () -> Unit) {
    android.webkit.WebStorage.getInstance().deleteAllData()
    val cm = CookieManager.getInstance()
    cm.removeAllCookies {
        cm.flush()
        onDone()
    }
}
