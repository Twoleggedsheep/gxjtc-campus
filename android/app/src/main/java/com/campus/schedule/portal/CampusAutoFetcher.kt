package com.campus.schedule.portal

import android.annotation.SuppressLint
import android.content.Context
import android.webkit.CookieManager
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import com.campus.schedule.core.CampusExtras
import com.campus.schedule.core.GradeRecord
import com.campus.schedule.core.ImportedScheduleCourses
import com.campus.schedule.core.LeaveRecord
import com.campus.schedule.core.ParsedDormPower
import com.campus.schedule.core.RepairRecord
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

data class AutoFetchBatchResult(
    val power: ParsedDormPower? = null,
    val dormNotBound: Boolean = false,
    val schedule: ImportedScheduleCourses? = null,
    val semesterUsed: String = "",
    val account: String = "",
    val gradesChecked: Boolean = false,
    val countsChecked: Boolean = false,
    val unavailable: Boolean = false,
    val grades: List<GradeRecord> = emptyList(),
    val leaves: List<LeaveRecord> = emptyList(),
    val repairs: List<RepairRecord> = emptyList(),
    val workflowChecked: Boolean = false,
    val pendingWorkflowCount: Int = 0,
    val unreadNoticeCount: Int = 0,
    val needsPortalLogin: Boolean = false,
)

/**
 * 实时全量同步调度器（v3.3 全官方接口直连版）：
 * 1. 宿舍电量：`DormPowerClient` 免登录 HTTP 秒查（0.2s），精准取 `剩余电量`（支持负值）与抄表时间；
 * 2. 一站式全量：`AisPortalClient` 直调官方接口一次同步 整学期课表 + 全部成绩 + 请假进度 + 网络报修进度 + 待办未读数；
 * 3. 防 412 兜底：若直连遇到网关临时 412 或 Cookie 未齐，自动用离屏 Chromium WebView 刷一次一站式首页会话后重试。
 */
object CampusAutoFetcher {

    private const val PAGE_LOAD_TIMEOUT_MS = 6_500L

    suspend fun fetchAll(
        context: Context,
        tableId: Int,
        extras: CampusExtras,
        onProgress: (String) -> Unit,
    ): AutoFetchBatchResult = coroutineScope {
        // 1. 并行：免登录秒查已绑定的宿舍电量
        val powerDeferred = async {
            if (extras.hasBoundDorm) {
                DormPowerClient.fetchBoundDorm(
                    schoolId = extras.dormSchoolId,
                    apartId = extras.dormApartId,
                    floorId = extras.dormFloorId,
                    roomId = extras.dormRoomId,
                )
            } else {
                null
            }
        }

        // 2. 直调一站式官方接口同步 整学期课表 + 全部成绩 + 请假与网络报修进度
        onProgress("正在实时同步：课表、成绩、请假与报修...")
        var aisResult = AisPortalClient.fetchTimetableAndGrades(
            tableId = tableId,
            onProgress = onProgress,
        )

        // 若直连被网关临时 412 拦截或 Cookie 尚未刷齐，用轻量离屏 WebView 访问一次一站式首页刷新会话后重试
        if (aisResult.needsLogin) {
            val homeSnap = fetchSinglePageWithOffscreenWebView(
                context = context,
                url = CampusPortalCatalog.HOME_URL,
                predicate = {
                    it.url.contains("ais.gxjtc.edu.cn/ais", ignoreCase = true) &&
                        !PortalDataParsers.looksLikeLoginPage(it)
                },
            )
            if (homeSnap != null &&
                homeSnap.url.contains("ais.gxjtc.edu.cn", ignoreCase = true) &&
                !PortalDataParsers.looksLikeLoginPage(homeSnap)
            ) {
                onProgress("已恢复校园会话，正在全量同步...")
                aisResult = AisPortalClient.fetchTimetableAndGrades(
                    tableId = tableId,
                    onProgress = onProgress,
                )
            }
        }

        val powerResult = powerDeferred.await()

        AutoFetchBatchResult(
            power = powerResult,
            dormNotBound = !extras.hasBoundDorm,
            schedule = aisResult.schedule,
            semesterUsed = aisResult.semesterUsed,
            account = aisResult.account,
            gradesChecked = aisResult.gradesChecked,
            countsChecked = aisResult.countsChecked,
            unavailable = aisResult.unavailable,
            grades = aisResult.grades,
            leaves = aisResult.leaves,
            repairs = aisResult.repairs,
            workflowChecked = aisResult.workflowChecked,
            pendingWorkflowCount = aisResult.pendingWorkflowCount,
            unreadNoticeCount = aisResult.unreadNoticeCount,
            needsPortalLogin = aisResult.needsLogin,
        )
    }

    @SuppressLint("SetJavaScriptEnabled")
    private suspend fun fetchSinglePageWithOffscreenWebView(
        context: Context,
        url: String,
        predicate: (PageSnapshot) -> Boolean,
    ): PageSnapshot? = withContext(Dispatchers.Main) {
        val webView = WebView(context.applicationContext).apply {
            val cm = CookieManager.getInstance()
            cm.setAcceptCookie(true)
            cm.setAcceptThirdPartyCookies(this, true)
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                databaseEnabled = true
                loadsImagesAutomatically = false
                blockNetworkImage = true
                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            }
        }

        try {
            val loaded = CompletableDeferred<Boolean>()
            webView.webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                    val u = request.url?.toString().orEmpty()
                    return !(u.startsWith("http://") || u.startsWith("https://"))
                }

                override fun onPageFinished(view: WebView?, finishedUrl: String?) {
                    if (!loaded.isCompleted && finishedUrl != null && finishedUrl != "about:blank") {
                        loaded.complete(true)
                    }
                }

                override fun onReceivedError(
                    view: WebView?,
                    request: WebResourceRequest?,
                    error: WebResourceError?,
                ) {
                    if (request?.isForMainFrame == true && !loaded.isCompleted) {
                        loaded.complete(false)
                    }
                }
            }

            webView.loadUrl(url)
            withTimeoutOrNull(PAGE_LOAD_TIMEOUT_MS) { loaded.await() }

            var latest: PageSnapshot? = null
            for (attempt in 0 until 3) {
                delay(if (attempt == 0) 500L else 850L)
                val snap = evaluateSnapshot(webView) ?: continue
                latest = snap
                if (PortalDataParsers.looksLikeLoginPage(snap) || predicate(snap)) {
                    return@withContext snap
                }
            }
            latest
        } finally {
            runCatching { CookieManager.getInstance().flush() }
            runCatching {
                webView.stopLoading()
                webView.webViewClient = WebViewClient()
                webView.loadUrl("about:blank")
                webView.destroy()
            }
        }
    }

    private suspend fun evaluateSnapshot(webView: WebView): PageSnapshot? =
        withTimeoutOrNull(2_500L) {
            suspendCancellableCoroutine { cont ->
                webView.evaluateJavascript(PortalDataParsers.EXTRACT_PAGE_SNAPSHOT_JS) { raw ->
                    if (cont.isActive) {
                        cont.resume(PortalDataParsers.parseSnapshotJson(raw.orEmpty()))
                    }
                }
            }
        }
}
